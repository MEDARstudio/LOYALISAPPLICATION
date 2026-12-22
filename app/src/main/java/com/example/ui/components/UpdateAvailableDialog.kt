package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.remote.RemoteUpdateManifest
import com.example.data.remote.UpdateDownloadState
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun UpdateAvailableDialog(
    manifest: RemoteUpdateManifest,
    downloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    onUpdateClick: () -> Unit,
    onOpenSettingsClick: () -> Unit = {},
    onBrowserFallbackClick: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val isBusy = downloadState is UpdateDownloadState.Downloading || downloadState is UpdateDownloadState.Verifying

    AlertDialog(
        onDismissRequest = {
            if (!manifest.forceUpdate && !isBusy) onDismiss()
        },
        containerColor = ObsidianCard,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SafetyOrange.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = "Mise à jour disponible",
                        tint = SafetyOrange,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = when (downloadState) {
                            is UpdateDownloadState.Downloading -> "Téléchargement…"
                            is UpdateDownloadState.Verifying -> "Vérification…"
                            is UpdateDownloadState.ReadyToInstall -> "Prête à installer"
                            is UpdateDownloadState.AwaitingInstallPermission -> "Autorisation requise"
                            else -> "Mise à jour disponible"
                        },
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Version ${manifest.latestVersionName} (build ${manifest.latestVersionCode})",
                        color = SafetyOrange,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Version actuelle : ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                    color = TextSecondary,
                    fontSize = 11.5.sp
                )

                when (downloadState) {
                    is UpdateDownloadState.Downloading -> {
                        Surface(
                            color = ObsidianDarkest,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SafetyOrange.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val pct = downloadState.progressPercent
                                if (pct != null) {
                                    LinearProgressIndicator(
                                        progress = { pct / 100f },
                                        color = SafetyOrange,
                                        trackColor = ObsidianSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = SafetyOrange,
                                        trackColor = ObsidianSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (pct != null) "$pct %" else "En cours…",
                                        color = SafetyOrange,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = formatDownloadBytes(downloadState.downloadedBytes, downloadState.totalBytes),
                                        color = TextSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    text = "Ne fermez pas l'application : l'installation va s'ouvrir automatiquement.",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    is UpdateDownloadState.Verifying -> {
                        Surface(
                            color = ObsidianDarkest,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LinearProgressIndicator(
                                    color = EmeraldSuccess,
                                    trackColor = ObsidianSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                                Text(
                                    text = "Vérification de sécurité SHA-256 en cours…",
                                    color = EmeraldSuccess,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    is UpdateDownloadState.ReadyToInstall -> {
                        Surface(
                            color = EmeraldSuccess.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Fichier vérifié ! Appuyez sur « Installer maintenant » (si la fenêtre Android ne s'est pas ouverte toute seule), puis validez.",
                                    color = TextPrimary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    is UpdateDownloadState.AwaitingInstallPermission -> {
                        Surface(
                            color = AmberWarning.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = null,
                                    tint = AmberWarning,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Une seule fois sur ce téléphone :\n1. Activez « Autoriser cette source »\n2. Revenez ici : l'installation démarre automatiquement !",
                                    color = TextPrimary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    is UpdateDownloadState.Error -> {
                        Surface(
                            color = RoseDanger.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, RoseDanger.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = RoseDanger,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = downloadState.message,
                                    color = TextPrimary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        TextButton(
                            onClick = onBrowserFallbackClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Télécharger via le navigateur",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    is UpdateDownloadState.Idle -> {
                        if (manifest.publishedAt.isNotBlank()) {
                            Text(
                                text = "Publiée le : ${manifest.publishedAt.take(10)}",
                                color = TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }

                        if (manifest.message.isNotBlank()) {
                            Surface(
                                color = ObsidianDarkest,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ObsidianSurface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = manifest.message,
                                    color = TextPrimary,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Surface(
                            color = EmeraldSuccess.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "Téléchargement direct dans l'application. Vos bons et données restent conservés.",
                                        color = EmeraldSuccess,
                                        fontSize = 11.sp
                                    )
                                    if (manifest.sha256.isNotBlank()) {
                                        Text(
                                            text = "SHA-256 : ${manifest.shortSha256}",
                                            color = TextSecondary,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!isBusy) {
                Button(
                    onClick = {
                        when (downloadState) {
                            is UpdateDownloadState.AwaitingInstallPermission -> onOpenSettingsClick()
                            else -> onUpdateClick()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when (downloadState) {
                            is UpdateDownloadState.ReadyToInstall -> EmeraldSuccess
                            else -> SafetyOrange
                        }
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("update_dialog_confirm_button")
                ) {
                    Text(
                        text = when (downloadState) {
                            is UpdateDownloadState.ReadyToInstall -> "Installer maintenant"
                            is UpdateDownloadState.AwaitingInstallPermission -> "Ouvrir les réglages"
                            is UpdateDownloadState.Error -> "Réessayer"
                            else -> "Mettre à jour"
                        },
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        },
        dismissButton = {
            if (!manifest.forceUpdate && !isBusy) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("update_dialog_later_button")
                ) {
                    Text(
                        text = "Plus tard",
                        color = TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    )
}

private fun formatDownloadBytes(downloaded: Long, total: Long): String {
    val dlMb = downloaded / (1024.0 * 1024.0)
    return if (total > 0L) {
        val totMb = total / (1024.0 * 1024.0)
        String.format(Locale.FRANCE, "%.1f / %.1f Mo", dlMb, totMb)
    } else {
        String.format(Locale.FRANCE, "%.1f Mo", dlMb)
    }
}
