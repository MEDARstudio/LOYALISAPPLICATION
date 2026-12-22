package com.example.data.remote

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Helper pour afficher une notification système Android lorsqu'une nouvelle version
 * officielle de Loyalis Trans est publiée sur GitHub Releases.
 *
 * Totalement conforme au Google Play Creator Program :
 * - Utilise uniquement `POST_NOTIFICATIONS` (permission standard Android 13+).
 * - Le bouton d'action "Mettre à jour" ouvre le lien HTTPS officiel GitHub via `Intent.ACTION_VIEW`.
 */
object UpdateNotificationHelper {

    const val CHANNEL_ID = "loyalis_app_updates"
    const val NOTIFICATION_ID = 4201
    const val EXTRA_OPEN_UPDATE_DIALOG = "com.example.extra.OPEN_UPDATE_DIALOG"
    const val EXTRA_AUTO_START_UPDATE = "com.example.extra.AUTO_START_UPDATE"

    private const val PREFS_NAME = "loyalis_update_notif_prefs"
    private const val KEY_LAST_NOTIFIED_VERSION_CODE = "last_notified_version_code"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Mises à jour Loyalis Trans",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alertes lorsqu'une nouvelle version officielle de l'application est disponible."
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasNotifiedVersion(context: Context, versionCode: Int): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_LAST_NOTIFIED_VERSION_CODE, -1) == versionCode
    }

    fun postUpdateAvailableNotification(
        context: Context,
        manifest: RemoteUpdateManifest,
        forceNotify: Boolean = false
    ): Boolean {
        val appContext = context.applicationContext
        if (!hasNotificationPermission(appContext)) return false
        if (!forceNotify && hasNotifiedVersion(appContext, manifest.latestVersionCode)) return false

        ensureChannel(appContext)

        val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE_DIALOG, true)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "Mise à jour disponible • v${manifest.latestVersionName}"
        val body = manifest.message.ifBlank {
            "Une nouvelle version de Loyalis Trans est prête à installer sans perdre vos données."
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_update_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)

        // Action directe "Mettre à jour" : lance directement le téléchargement intégré dans l'application
        if (UpdateSecurityValidator.isValidDownloadUrl(manifest.preferredLaunchUrl)) {
            val updateIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_UPDATE_DIALOG, true)
                putExtra(EXTRA_AUTO_START_UPDATE, true)
            }
            val updateActionPendingIntent = PendingIntent.getActivity(
                appContext,
                NOTIFICATION_ID + 1,
                updateIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                R.drawable.ic_update_notification,
                "Mettre à jour",
                updateActionPendingIntent
            )
        }

        return try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, builder.build())
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_LAST_NOTIFIED_VERSION_CODE, manifest.latestVersionCode)
                .apply()
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun cancelUpdateNotification(context: Context) {
        try {
            NotificationManagerCompat.from(context.applicationContext).cancel(NOTIFICATION_ID)
        } catch (_: Exception) {
        }
    }
}
