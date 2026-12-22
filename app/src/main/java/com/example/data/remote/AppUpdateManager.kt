package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Gestionnaire de mises à jour distantes basé sur GitHub Releases + `update.json`.
 *
 * Conforme au Google Play Creator Program :
 * - N'utilise ni `REQUEST_INSTALL_PACKAGES`, ni `PackageInstaller`, ni `ACTION_INSTALL_PACKAGE`.
 * - Vérifie strictement l'URL HTTPS (domaines GitHub autorisés uniquement) et la compatibilité
 *   de la version avant d'ouvrir le lien officiel via `Intent.ACTION_VIEW`.
 * - Android vérifie automatiquement la signature officielle et préserve toutes les données locales.
 */
class AppUpdateManager(
    context: Context,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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
        } catch (e: IOException) {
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

        val parsed = UpdateSecurityValidator.parseAndValidateManifest(
            jsonBody = bodyText,
            expectedApplicationId = BuildConfig.APPLICATION_ID,
            currentVersionCode = BuildConfig.VERSION_CODE,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentSdkInt = Build.VERSION.SDK_INT
        )

        if (!manual && parsed is UpdateCheckResult.UpdateAvailable && !shouldDisplayPrompt(parsed.manifest, nowMs)) {
            return@withContext UpdateCheckResult.Disabled
        }

        parsed
    }

    private fun fetchTextWithSafeRedirects(initialUrl: String, maxRedirects: Int): String {
        var currentUrl = initialUrl
        repeat(maxRedirects + 1) { hop ->
            if (!UpdateSecurityValidator.isValidConfigUrl(currentUrl)) {
                throw SecurityException("Hôte de mise à jour non autorisé.")
            }
            val request = Request.Builder()
                .url(currentUrl)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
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
     * Ouvre le téléchargement officiel GitHub Releases dans le navigateur / gestionnaire système
     * via une intention sans permission sensible (`Intent.ACTION_VIEW`).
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

        private fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }
    }
}
