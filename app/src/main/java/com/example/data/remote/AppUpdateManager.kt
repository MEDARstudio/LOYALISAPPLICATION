package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed class UpdateDownloadState {
    data object Idle : UpdateDownloadState()
    data class Downloading(
        val progressPercent: Int?,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateDownloadState()
    data object Verifying : UpdateDownloadState()
    data class ReadyToInstall(val apkFile: File, val versionCode: Int) : UpdateDownloadState()
    data class AwaitingInstallPermission(val apkFile: File, val versionCode: Int) : UpdateDownloadState()
    data class Error(val message: String) : UpdateDownloadState()
}

/**
 * Gestionnaire de mises à jour distantes basé sur GitHub Releases + `update.json`.
 *
 * Prend en charge :
 * - Vérification sécurisée de `update.json` (HTTPS GitHub uniquement, sans cache).
 * - Téléchargement intégré de l'APK avec progression en direct et vérification SHA-256.
 * - Lancement automatique de l'installateur officiel Android (conserve 100% des données locales).
 * - Ouverture du lien navigateur en solution de secours si nécessaire.
 */
class AppUpdateManager(
    context: Context,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val updatesDir: File
        get() = File(appContext.cacheDir, UPDATES_FOLDER).apply { if (!exists()) mkdirs() }

    fun getConfiguredUpdateUrl(): String {
        val custom = prefs.getString(KEY_CUSTOM_UPDATE_URL, "").orEmpty().trim()
        return if (custom.isNotEmpty()) custom else AppUpdateConfig.DEFAULT_UPDATE_JSON_URL.trim()
    }

    fun saveCustomUpdateUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(KEY_CUSTOM_UPDATE_URL).apply()
            return true
        }
        if (!UpdateSecurityValidator.isValidConfigUrl(trimmed)) {
            return false
        }
        prefs.edit().putString(KEY_CUSTOM_UPDATE_URL, trimmed).apply()
        return true
    }

    fun getLastCheckTimestamp(): Long = prefs.getLong(KEY_LAST_CHECK_AT, 0L)

    fun shouldRunPeriodicCheck(nowMs: Long = System.currentTimeMillis()): Boolean {
        val url = getConfiguredUpdateUrl()
        if (url.isEmpty()) return false
        val last = getLastCheckTimestamp()
        return (nowMs - last) >= AppUpdateConfig.AUTO_CHECK_INTERVAL_MS
    }

    fun shouldDisplayPrompt(manifest: RemoteUpdateManifest, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (manifest.forceUpdate) return true
        val dismissedVersion = prefs.getInt(KEY_DISMISSED_VERSION_CODE, -1)
        val dismissedAt = prefs.getLong(KEY_DISMISSED_AT, 0L)
        if (dismissedVersion == manifest.latestVersionCode &&
            (nowMs - dismissedAt) < AppUpdateConfig.DISMISS_SNOOZE_MS
        ) {
            return false
        }
        return true
    }

    fun dismissVersionPrompt(versionCode: Int, nowMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putInt(KEY_DISMISSED_VERSION_CODE, versionCode)
            .putLong(KEY_DISMISSED_AT, nowMs)
            .apply()
    }

    /** Supprime les anciens APK de mise à jour déjà installés pour libérer l'espace disque. */
    fun cleanupOldUpdateFiles(currentVersionCode: Int = BuildConfig.VERSION_CODE) {
        try {
            val dir = File(appContext.cacheDir, UPDATES_FOLDER)
            if (!dir.exists()) return
            dir.listFiles()?.forEach { file ->
                val name = file.name
                val match = Regex("""loyalis-update-v(\d+)\.apk""").find(name)
                val fileVc = match?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (name.endsWith(".part") || (fileVc != null && fileVc <= currentVersionCode)) {
                    file.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    fun getCachedVerifiedApk(versionCode: Int): File? {
        val f = File(updatesDir, "loyalis-update-v$versionCode.apk")
        return if (f.exists() && f.length() > 100_000L) f else null
    }

    suspend fun checkForUpdate(
        manual: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val configUrl = getConfiguredUpdateUrl()
        if (configUrl.isEmpty()) {
            return@withContext UpdateCheckResult.NotConfigured
        }
        if (!UpdateSecurityValidator.isValidConfigUrl(configUrl)) {
            return@withContext UpdateCheckResult.Error(
                "URL de mise à jour invalide. Utilisez une URL HTTPS GitHub (raw.githubusercontent.com)."
            )
        }
        if (!manual && !shouldRunPeriodicCheck(nowMs)) {
            return@withContext UpdateCheckResult.Disabled
        }

        prefs.edit().putLong(KEY_LAST_CHECK_AT, nowMs).apply()

        val bodyText = try {
            fetchTextWithSafeRedirects(configUrl, maxRedirects = 3)
        } catch (_: IOException) {
            return@withContext UpdateCheckResult.Error(
                "Impossible de contacter le serveur de mises à jour. Vérifiez votre connexion Internet."
            )
        } catch (e: SecurityException) {
            return@withContext UpdateCheckResult.Error(e.message ?: "Redirection non autorisée.")
        } catch (_: Exception) {
            return@withContext UpdateCheckResult.Error(
                "Erreur inattendue lors de la vérification des mises à jour."
            )
        }

        UpdateSecurityValidator.parseAndValidateManifest(
            jsonBody = bodyText,
            expectedApplicationId = BuildConfig.APPLICATION_ID,
            currentVersionCode = BuildConfig.VERSION_CODE,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentSdkInt = Build.VERSION.SDK_INT
        )
    }

    /**
     * Télécharge l'APK officiel depuis GitHub Releases directement dans le cache privé de l'application,
     * vérifie strictement son empreinte SHA-256 à la volée, puis retourne le fichier prêt à installer.
     */
    suspend fun downloadAndVerifyApk(
        manifest: RemoteUpdateManifest,
        onProgress: (UpdateDownloadState) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val downloadUrl = manifest.downloadUrl.trim()
        if (downloadUrl.isEmpty() || !UpdateSecurityValidator.isValidDownloadUrl(downloadUrl)) {
            return@withContext Result.failure(
                SecurityException("Lien de téléchargement APK absent ou non sécurisé.")
            )
        }

        val finalFile = File(updatesDir, "loyalis-update-v${manifest.latestVersionCode}.apk")
        val partFile = File(updatesDir, "loyalis-update-v${manifest.latestVersionCode}.apk.part")

        // Nettoyer les anciens fichiers avant un nouveau téléchargement
        try {
            updatesDir.listFiles()?.forEach { f ->
                if (f.name != finalFile.name) f.delete()
            }
        } catch (_: Exception) {
        }

        val expectedSha = manifest.sha256.trim()
        if (!expectedSha.matches(Regex("^[a-fA-F0-9]{64}$"))) {
            return@withContext Result.failure(
                SecurityException("Empreinte de sécurité SHA-256 manquante ou invalide pour cette mise à jour.")
            )
        }

        // Si déjà téléchargé et vérifié auparavant, vérifier rapidement son SHA-256
        if (finalFile.exists() && finalFile.length() > 100_000L) {
            val existingHash = computeFileSha256(finalFile)
            if (existingHash.equals(expectedSha, ignoreCase = true)) {
                return@withContext Result.success(finalFile)
            } else {
                finalFile.delete()
            }
        }

        try {
            var currentUrl = downloadUrl
            var hop = 0
            val maxRedirects = 6
            val downloadClient = downloadHttpClient()

            while (hop <= maxRedirects) {
                if (!UpdateSecurityValidator.isValidDownloadUrl(currentUrl)) {
                    throw SecurityException("Hôte de téléchargement non autorisé.")
                }

                val request = Request.Builder()
                    .url(currentUrl)
                    .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()

                downloadClient.newCall(request).execute().use { response ->
                    if (response.isRedirect) {
                        if (hop >= maxRedirects) {
                            throw IOException("Trop de redirections lors du téléchargement.")
                        }
                        val location = response.header("Location").orEmpty().trim()
                        if (!UpdateSecurityValidator.isValidDownloadUrl(location)) {
                            throw SecurityException("Redirection vers une URL non autorisée.")
                        }
                        currentUrl = location
                        hop++
                        return@use
                    }

                    if (!response.isSuccessful) {
                        throw IOException("Échec du téléchargement (HTTP ${response.code}).")
                    }

                    val body = response.body ?: throw IOException("Réponse vide du serveur.")
                    val totalBytes = body.contentLength()
                    val digest = MessageDigest.getInstance("SHA-256")
                    var downloadedBytes = 0L
                    var lastReportedPercent = -1
                    var lastReportedAtMs = 0L

                    onProgress(UpdateDownloadState.Downloading(0, 0L, totalBytes))

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                downloadedBytes += read

                                if (downloadedBytes > MAX_APK_BYTES) {
                                    throw IOException("Fichier APK trop volumineux.")
                                }

                                val now = System.currentTimeMillis()
                                val pct = if (totalBytes > 0L) {
                                    ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                } else null

                                val shouldReport = (pct != null && pct != lastReportedPercent) ||
                                    (now - lastReportedAtMs >= 180L)
                                if (shouldReport) {
                                    lastReportedPercent = pct ?: -1
                                    lastReportedAtMs = now
                                    onProgress(UpdateDownloadState.Downloading(pct, downloadedBytes, totalBytes))
                                }
                            }
                            output.flush()
                        }
                    }

                    onProgress(UpdateDownloadState.Verifying)

                    val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualSha256.equals(expectedSha, ignoreCase = true)) {
                        partFile.delete()
                        throw SecurityException(
                            "Vérification de sécurité échouée (empreinte SHA-256 incorrecte)."
                        )
                    }

                    if (finalFile.exists()) finalFile.delete()
                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }
                    return@withContext Result.success(finalFile)
                }
            }
            Result.failure(IOException("Trop de redirections lors du téléchargement."))
        } catch (e: Exception) {
            partFile.delete()
            Result.failure(e)
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        } else {
            true
        }
    }

    /**
     * Lance l'installateur système Android avec le fichier APK téléchargé et vérifié.
     * Retourne `true` si l'installateur a été lancé, `false` si une erreur est survenue.
     */
    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        return try {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fetchTextWithSafeRedirects(initialUrl: String, maxRedirects: Int): String {
        val cacheBustedUrl = if (initialUrl.contains("raw.githubusercontent.com", ignoreCase = true) && !initialUrl.contains("?")) {
            "$initialUrl?t=${System.currentTimeMillis()}"
        } else {
            initialUrl
        }
        var currentUrl = cacheBustedUrl
        repeat(maxRedirects + 1) { hop ->
            if (!UpdateSecurityValidator.isValidConfigUrl(currentUrl)) {
                throw SecurityException("Hôte de mise à jour non autorisé.")
            }
            val request = Request.Builder()
                .url(currentUrl)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .header("Pragma", "no-cache")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isRedirect) {
                    if (hop >= maxRedirects) {
                        throw IOException("Trop de redirections.")
                    }
                    val location = response.header("Location").orEmpty().trim()
                    if (!UpdateSecurityValidator.isValidConfigUrl(location)) {
                        throw SecurityException("Redirection vers une URL non autorisée.")
                    }
                    currentUrl = location
                    return@use
                }

                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}")
                }

                val body = response.body ?: throw IOException("Réponse vide.")
                val source = body.source()
                source.request((AppUpdateConfig.MAX_MANIFEST_BYTES + 1).toLong())
                if (source.buffer.size > AppUpdateConfig.MAX_MANIFEST_BYTES) {
                    throw IOException("Fichier de mise à jour trop volumineux.")
                }
                return body.string()
            }
        }
        throw IOException("Échec de la récupération.")
    }

    /**
     * Solution de secours : ouvre le lien officiel GitHub Releases dans le navigateur.
     */
    fun launchOfficialDownload(context: Context, manifest: RemoteUpdateManifest): Boolean {
        val targetUrl = manifest.preferredLaunchUrl
        if (!UpdateSecurityValidator.isValidDownloadUrl(targetUrl)) {
            return false
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val PREFS_NAME = "loyalis_app_update_prefs"
        private const val KEY_CUSTOM_UPDATE_URL = "custom_update_json_url"
        private const val KEY_LAST_CHECK_AT = "last_update_check_at"
        private const val KEY_DISMISSED_VERSION_CODE = "dismissed_version_code"
        private const val KEY_DISMISSED_AT = "dismissed_at"
        private const val UPDATES_FOLDER = "updates"
        private const val MAX_APK_BYTES = 180L * 1024L * 1024L // 180 Mo max

        private fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }

        private fun downloadHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }
    }
}
