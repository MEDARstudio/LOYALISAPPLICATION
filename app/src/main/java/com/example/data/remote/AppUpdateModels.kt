package com.example.data.remote

import org.json.JSONObject
import java.net.URI

/**
 * Configuration publique du contrôleur de mises à jour GitHub (aucun secret ici).
 *
 * Après avoir connecté votre dépôt GitHub public (ou dépôt dédié aux Releases),
 * renseignez l'URL brute de `update.json`, par exemple :
 *   https://raw.githubusercontent.com/VOTRE_COMPTE/loyalis-trans-releases/main/update.json
 *
 * Tant que cette URL est vide ou que `enabled` vaut `false` dans `update.json`,
 * aucune notification de mise à jour n'est affichée aux utilisateurs.
 */
object AppUpdateConfig {
    const val DEFAULT_UPDATE_JSON_URL: String =
        "https://raw.githubusercontent.com/MEDARstudio/LOYALISAPPLICATION/main/update.json"
    const val AUTO_CHECK_INTERVAL_MS: Long = 12L * 60L * 60L * 1000L // 12 heures
    const val DISMISS_SNOOZE_MS: Long = 24L * 60L * 60L * 1000L // 24 heures
    const val MAX_MANIFEST_BYTES: Int = 256 * 1024 // 256 Ko
    const val MAX_MESSAGE_LENGTH: Int = 800
}

data class RemoteUpdateManifest(
    val enabled: Boolean,
    val channel: String,
    val applicationId: String,
    val latestVersionCode: Int,
    val latestVersionName: String,
    val minSdk: Int,
    val forceUpdate: Boolean,
    val publishedAt: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val sha256: String,
    val message: String
) {
    val preferredLaunchUrl: String
        get() = downloadUrl.ifBlank { releasePageUrl }

    val shortSha256: String
        get() = if (sha256.length >= 16) "${sha256.take(8)}…${sha256.takeLast(8)}" else sha256
}

sealed class UpdateCheckResult {
    data class UpdateAvailable(val manifest: RemoteUpdateManifest) : UpdateCheckResult()
    data class UpToDate(val currentVersionName: String, val currentVersionCode: Int) : UpdateCheckResult()
    data object Disabled : UpdateCheckResult()
    data object NotConfigured : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object UpdateSecurityValidator {
    private val ALLOWED_CONFIG_HOSTS = setOf(
        "raw.githubusercontent.com",
        "gist.githubusercontent.com",
        "github.com"
    )

    private val ALLOWED_DOWNLOAD_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "raw.githubusercontent.com"
    )

    private val SHA256_REGEX = Regex("^[a-fA-F0-9]{64}$")

    fun isValidConfigUrl(rawUrl: String): Boolean {
        return isValidHttpsAllowlistedUrl(rawUrl, ALLOWED_CONFIG_HOSTS)
    }

    fun isValidDownloadUrl(rawUrl: String): Boolean {
        return isValidHttpsAllowlistedUrl(rawUrl, ALLOWED_DOWNLOAD_HOSTS)
    }

    fun isValidSha256(hash: String): Boolean {
        return hash.isEmpty() || SHA256_REGEX.matches(hash)
    }

    private fun isValidHttpsAllowlistedUrl(rawUrl: String, allowedHosts: Set<String>): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 2048) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme != "https") return false
            if (uri.userInfo != null) return false
            val port = uri.port
            if (port != -1 && port != 443) return false
            val host = uri.host?.lowercase() ?: return false
            if (host !in allowedHosts) return false
            !uri.rawPath.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Analyse et valide strictement le fichier `update.json` distant.
     * Bloque automatiquement les versions dev/test, les liens non-HTTPS ou hors GitHub,
     * les APK destinés à un autre applicationId, ou les versions incompatibles.
     */
    fun parseAndValidateManifest(
        jsonBody: String,
        expectedApplicationId: String,
        currentVersionCode: Int,
        currentVersionName: String,
        currentSdkInt: Int
    ): UpdateCheckResult {
        if (jsonBody.isBlank()) {
            return UpdateCheckResult.Error("Fichier de mise à jour vide.")
        }

        val root = try {
            JSONObject(jsonBody)
        } catch (_: Exception) {
            return UpdateCheckResult.Error("Format de configuration de mise à jour invalide.")
        }

        val enabled = root.optBoolean("enabled", false)
        if (!enabled) {
            return UpdateCheckResult.Disabled
        }

        // Ne jamais notifier les utilisateurs pour des versions de dev/test/beta
        val channel = root.optString("channel", "stable").trim().lowercase()
        val isTestFlag = root.optBoolean("isTest", false) || root.optBoolean("prerelease", false)
        if (channel != "stable" || isTestFlag) {
            return UpdateCheckResult.Disabled
        }

        val remoteAppId = root.optString("applicationId", "").trim()
        if (remoteAppId.isNotEmpty() && remoteAppId != expectedApplicationId) {
            return UpdateCheckResult.Error("Identifiant d'application incompatible ($remoteAppId).")
        }

        val latestVersionCode = root.optInt("latestVersionCode", -1)
        val latestVersionName = root.optString("latestVersionName", "").trim()
        if (latestVersionCode <= 0 || latestVersionName.isEmpty()) {
            return UpdateCheckResult.Error("Numéro de version distant invalide.")
        }

        if (latestVersionCode <= currentVersionCode) {
            return UpdateCheckResult.UpToDate(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode
            )
        }

        val minSdk = root.optInt("minSdk", 24).coerceAtLeast(1)
        if (currentSdkInt < minSdk) {
            return UpdateCheckResult.Error(
                "Cette mise à jour nécessite Android API $minSdk ou supérieur."
            )
        }

        val downloadUrl = root.optString("downloadUrl", "").trim()
        val releasePageUrl = root.optString("releasePageUrl", "").trim()
        val validDownload = downloadUrl.takeIf { isValidDownloadUrl(it) }.orEmpty()
        val validReleasePage = releasePageUrl.takeIf { isValidDownloadUrl(it) }.orEmpty()

        if (validDownload.isEmpty() && validReleasePage.isEmpty()) {
            return UpdateCheckResult.Error("Lien de téléchargement GitHub absent ou non sécurisé.")
        }

        val sha256 = root.optString("sha256", "").trim().lowercase()
        if (!isValidSha256(sha256)) {
            return UpdateCheckResult.Error("Empreinte d'intégrité SHA-256 invalide.")
        }

        val rawMessage = root.optString("message", "").trim()
        val safeMessage = rawMessage.take(AppUpdateConfig.MAX_MESSAGE_LENGTH)
        val publishedAt = root.optString("publishedAt", "").trim().take(40)
        val forceUpdate = root.optBoolean("forceUpdate", false)

        return UpdateCheckResult.UpdateAvailable(
            RemoteUpdateManifest(
                enabled = true,
                channel = channel,
                applicationId = remoteAppId.ifEmpty { expectedApplicationId },
                latestVersionCode = latestVersionCode,
                latestVersionName = latestVersionName,
                minSdk = minSdk,
                forceUpdate = forceUpdate,
                publishedAt = publishedAt,
                downloadUrl = validDownload,
                releasePageUrl = validReleasePage,
                sha256 = sha256,
                message = safeMessage
            )
        )
    }
}
