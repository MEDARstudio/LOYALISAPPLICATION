package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.remote.UpdateDownloadState
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.VoucherViewModel
import com.example.util.NetworkStatus
import java.util.Locale

@Composable
fun ObsidianTopBar(
    viewModel: VoucherViewModel,
    modifier: Modifier = Modifier
) {
    val currentAgent by viewModel.currentAgent.collectAsState()
    val currentSession by viewModel.currentSession.collectAsState()
    val config by viewModel.agencyConfig.collectAsState()
    val networkStatus by viewModel.networkStatus.collectAsState()
    val allCities by viewModel.allCities.collectAsState()
    val isSheetsSyncing by viewModel.isSheetsSyncing.collectAsState()
    val unsyncedCount by viewModel.unsyncedCount.collectAsState()
    val savedUserName by viewModel.lastUserName.collectAsState()
    val savedAgencyCity by viewModel.lastAgencyCity.collectAsState()
    val savedLastUsername by viewModel.lastUsername.collectAsState()
    val authLoading by viewModel.authLoading.collectAsState()
    val authError by viewModel.authError.collectAsState()
    val availableUpdate by viewModel.availableUpdate.collectAsState()
    val updateDownloadState by viewModel.updateDownloadState.collectAsState()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsState()
    val context = LocalContext.current

    var showProfileDialog by remember { mutableStateOf(false) }
    var showAdminSwitchDialog by remember { mutableStateOf(false) }
    var showTrackingDialog by remember { mutableStateOf(false) }
    var inputPrefix by remember(config) { mutableStateOf(config.trackingPrefix) }
    var inputSeq by remember(config) { mutableStateOf(config.lastSequenceNumber.toString()) }
    var editName by remember(currentAgent) { mutableStateOf(currentAgent.name) }
    var editAgencyCity by remember(config, currentSession) {
        mutableStateOf(
            if (currentSession?.isAdmin == true) "Agadir"
            else currentSession?.agencyCity?.ifBlank { config.agencyCity } ?: config.agencyCity
        )
    }
    var editSheetsUrl by remember(config.googleSheetsUrl) { mutableStateOf(config.googleSheetsUrl) }
    var switchAdminUsername by remember(savedLastUsername) { mutableStateOf(savedLastUsername.ifBlank { "admin" }) }
    var switchAdminPin by remember { mutableStateOf("") }
    var switchAdminPinVisible by remember { mutableStateOf(false) }

    val isAdmin = currentSession?.isAdmin == true
    val roleLabel = if (isAdmin) "ADMIN" else "USER"
    val roleColor = if (isAdmin) SafetyOrange else EmeraldSuccess

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("obsidian_top_bar"),
        color = ObsidianCard,
        tonalElevation = 4.dp
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isWide = maxWidth >= 560.dp
            val isExtraCompact = maxWidth < 360.dp
            val isCompact = maxWidth < 400.dp
            val padH = when {
                isWide -> 18.dp
                isExtraCompact -> 10.dp
                else -> 12.dp
            }
            val topRightLabel = if (isAdmin) {
                "Administrateur"
            } else {
                currentAgent.name.ifBlank { "Profil" }
            }

            val syncTextColor = when {
                isSheetsSyncing -> SafetyOrange
                networkStatus != NetworkStatus.ONLINE -> RoseDanger
                unsyncedCount > 0 -> AmberWarning
                else -> EmeraldSuccess
            }
            val syncText = when {
                isSheetsSyncing -> "Synchronisation en cours..."
                networkStatus != NetworkStatus.ONLINE -> if (unsyncedCount > 0) "Hors ligne • $unsyncedCount en attente" else "Hors ligne"
                unsyncedCount == 1 -> "1 bon en attente de synchronisation"
                unsyncedCount > 1 -> "$unsyncedCount bons en attente de synchronisation"
                else -> "Synchronisé"
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                // Barre principale : Grand Logo + LOYALIS TRANS à gauche | Grand Profil à droite
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = padH, vertical = if (isWide) 12.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Marque agrandie — jamais tronquée
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.logo_app),
                            contentDescription = "LOYALIS TRANS Logo",
                            modifier = Modifier
                                .size(
                                    when {
                                        isWide -> 46.dp
                                        isExtraCompact -> 36.dp
                                        isCompact -> 40.dp
                                        else -> 44.dp
                                    }
                                )
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(modifier = Modifier.width(if (isExtraCompact) 6.dp else 10.dp))
                        Text(
                            text = androidx.compose.ui.text.buildAnnotatedString {
                                pushStyle(androidx.compose.ui.text.SpanStyle(color = TextPrimary, fontWeight = FontWeight.Black))
                                append("LOYALIS ")
                                pop()
                                pushStyle(androidx.compose.ui.text.SpanStyle(color = SafetyOrange, fontWeight = FontWeight.Black))
                                append("TRANS")
                                pop()
                            },
                            fontSize = when {
                                isWide -> 21.sp
                                isExtraCompact -> 16.sp
                                isCompact -> 17.sp
                                else -> 19.sp
                            },
                            letterSpacing = if (isWide) 0.5.sp else 0.2.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    // Actions droite : Cloche de notification mise à jour + Profil
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isExtraCompact) 4.dp else 6.dp)
                    ) {
                        val hasUpdate = availableUpdate != null
                        IconButton(
                            onClick = { viewModel.openUpdateDialogOrCheck() },
                            modifier = Modifier.testTag("topbar_update_notification_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isCheckingUpdate) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = SafetyOrange,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (hasUpdate) Icons.Default.NotificationsActive else Icons.Default.Notifications,
                                        contentDescription = if (hasUpdate) "Mise à jour disponible" else "Vérifier les mises à jour",
                                        tint = if (hasUpdate) SafetyOrange else TextSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                if (hasUpdate && !isCheckingUpdate) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 4.dp, y = (-3).dp)
                                            .size(15.dp)
                                            .clip(CircleShape)
                                            .background(RoseDanger),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "1",
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            lineHeight = 9.sp
                                        )
                                    }
                                }
                            }
                        }

                        // Bouton Profil agrandi et bien lisible
                        Surface(
                            onClick = { showProfileDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianSurface,
                            border = BorderStroke(1.2.dp, roleColor.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .widthIn(min = 48.dp, max = if (isWide) 200.dp else if (isExtraCompact) 118.dp else 148.dp)
                                .heightIn(min = if (isWide) 46.dp else 42.dp)
                                .testTag("profile_switcher_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (isExtraCompact) 4.dp else 6.dp),
                                modifier = Modifier.padding(
                                    horizontal = if (isExtraCompact) 8.dp else 10.dp,
                                    vertical = 8.dp
                                )
                            ) {
                                Box(contentAlignment = Alignment.BottomEnd) {
                                    Icon(
                                        imageVector = Icons.Default.AccountCircle,
                                        contentDescription = "Mon Profil",
                                        tint = roleColor,
                                        modifier = Modifier.size(if (isWide) 24.dp else 20.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(if (networkStatus == NetworkStatus.ONLINE) EmeraldSuccess else RoseDanger)
                                    )
                                }
                                Text(
                                    text = topRightLabel,
                                    fontSize = when {
                                        isWide -> 14.sp
                                        isExtraCompact -> 11.sp
                                        else -> 12.5.sp
                                    },
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Fine barre de statut de synchronisation — texte centré sous la première barre
                HorizontalDivider(
                    color = ObsidianSurface.copy(alpha = 0.6f),
                    thickness = 0.5.dp
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianDarkest.copy(alpha = 0.4f))
                        .clickable { viewModel.syncGoogleSheetsNow(silent = false) }
                        .padding(horizontal = padH, vertical = 6.dp)
                        .testTag("topbar_sync_sheets_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isSheetsSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                color = SafetyOrange,
                                strokeWidth = 1.8.dp
                            )
                        } else {
                            Icon(
                                imageVector = when {
                                    networkStatus != NetworkStatus.ONLINE -> Icons.Default.CloudOff
                                    unsyncedCount > 0 -> Icons.Default.CloudSync
                                    else -> Icons.Default.CloudDone
                                },
                                contentDescription = "Synchroniser Google Sheets",
                                tint = syncTextColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = syncText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = syncTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Bandeau persistant de mise à jour disponible (même après "Plus tard")
                AnimatedVisibility(visible = availableUpdate != null) {
                    val manifest = availableUpdate
                    if (manifest != null) {
                        Surface(
                            color = SafetyOrange.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.openUpdateDialogOrCheck() }
                                .testTag("topbar_update_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = padH, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SystemUpdate,
                                    contentDescription = null,
                                    tint = SafetyOrange,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    val bannerTitle = when (val dl = updateDownloadState) {
                                        is UpdateDownloadState.Downloading -> {
                                            val pct = dl.progressPercent
                                            if (pct != null) "Téléchargement : $pct %" else "Téléchargement en cours…"
                                        }
                                        is UpdateDownloadState.Verifying -> "Vérification de sécurité…"
                                        is UpdateDownloadState.ReadyToInstall -> "v${manifest.latestVersionName} prête à installer"
                                        is UpdateDownloadState.AwaitingInstallPermission -> "Autorisation requise"
                                        else -> "Mise à jour v${manifest.latestVersionName} disponible"
                                    }
                                    val bannerSub = when (updateDownloadState) {
                                        is UpdateDownloadState.Downloading, is UpdateDownloadState.Verifying -> "Restez dans l'application…"
                                        is UpdateDownloadState.ReadyToInstall -> "Appuyez pour lancer l'installation"
                                        else -> "Installation rapide • données conservées"
                                    }
                                    Text(
                                        text = bannerTitle,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = bannerSub,
                                        color = TextSecondary,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = { viewModel.startAppUpdateDownload(context) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (updateDownloadState is UpdateDownloadState.ReadyToInstall) EmeraldSuccess else SafetyOrange
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("topbar_update_apply_button")
                                ) {
                                    Text(
                                        text = when (updateDownloadState) {
                                            is UpdateDownloadState.Downloading, is UpdateDownloadState.Verifying -> "Voir"
                                            is UpdateDownloadState.ReadyToInstall -> "Installer"
                                            else -> "Mettre à jour"
                                        },
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Mon Profil & Changement de Session (sans liste de villes ni URL exposée aux utilisateurs)
    if (showProfileDialog) {
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            containerColor = ObsidianCard,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Person, contentDescription = null, tint = SafetyOrange)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Mon Profil & Session",
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        fontSize = 17.sp
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Carte Session Serveur
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ObsidianDarkest)
                            .padding(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Shield, contentDescription = null, tint = roleColor, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Rôle : $roleLabel",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black,
                                        color = roleColor
                                    )
                                }
                                Text(
                                    text = "ID: ${currentSession?.userId ?: "-"}",
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary
                                )
                            }
                            Text(
                                text = "Identifiant : ${currentSession?.username ?: currentAgent.username}",
                                fontSize = 11.5.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = if (isAdmin) "Accès complet : tous les bons et historique." else "Accès agent : uniquement vos propres bons.",
                                fontSize = 10.5.sp,
                                color = TextSecondary
                            )
                            if (!isAdmin) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(top = 2.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(13.dp))
                                    Text(
                                        text = "Compte enregistré sur ce téléphone",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = EmeraldSuccess
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Votre Nom") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = if (isAdmin) "Agadir" else editAgencyCity,
                        onValueChange = { if (!isAdmin) editAgencyCity = it },
                        label = { Text(if (isAdmin) "Ville Administrateur (fixe)" else "Ville de votre agence") },
                        enabled = !isAdmin,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isAdmin) {
                        OutlinedTextField(
                            value = editSheetsUrl,
                            onValueChange = { editSheetsUrl = it },
                            label = { Text("URL Apps Script (/exec)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider(color = ObsidianSurface)

                    // Paramètres du Numéro de Suivi (déplacé ici depuis la barre du haut)
                    val nextTrackingPreview = "${config.trackingPrefix}${String.format(Locale.US, "%06d", config.lastSequenceNumber)}"
                    Surface(
                        onClick = {
                            showProfileDialog = false
                            showTrackingDialog = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianDarkest,
                        border = BorderStroke(1.dp, SafetyOrange.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("profile_tracking_settings_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Paramètres N° Suivi",
                                tint = SafetyOrange,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Paramètres du N° de Suivi",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Prochain : $nextTrackingPreview",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = SafetyOrange,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = ObsidianSurface)

                    if (isAdmin && savedUserName.isNotBlank()) {
                        Button(
                            onClick = {
                                showProfileDialog = false
                                viewModel.switchBackToSavedUser()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("switch_to_saved_user_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Revenir à : $savedUserName${if (savedAgencyCity.isNotBlank()) " ($savedAgencyCity)" else ""}",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (!isAdmin) {
                        OutlinedButton(
                            onClick = {
                                showProfileDialog = false
                                viewModel.authError.value = null
                                switchAdminPin = ""
                                showAdminSwitchDialog = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("switch_to_admin_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, SafetyOrange.copy(alpha = 0.7f))
                        ) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Passer en Administrateur",
                                color = SafetyOrange,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            showProfileDialog = false
                            viewModel.logout()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("logout_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, RoseDanger.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = RoseDanger, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Se Déconnecter", color = RoseDanger, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveUserProfile(
                            name = editName,
                            agencyCity = if (isAdmin) "Agadir" else editAgencyCity,
                            cities = allCities.map { it.name }
                        )
                        if (isAdmin && editSheetsUrl.trim() != config.googleSheetsUrl) {
                            viewModel.updateGoogleSheetsUrl(editSheetsUrl)
                        }
                        showProfileDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Enregistrer")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showProfileDialog = false },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Annuler", color = TextSecondary)
                }
            }
        )
    }

    // Tracking Number Settings Dialog
    if (showTrackingDialog) {
        AlertDialog(
            onDismissRequest = { showTrackingDialog = false },
            title = {
                Text(
                    text = "Paramètres N° de Suivi & Agence",
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Configurez la numérotation automatique des bons d'expédition :",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )

                    OutlinedTextField(
                        value = inputPrefix,
                        onValueChange = { inputPrefix = it.uppercase() },
                        label = { Text("Préfixe (ex: LT-, LOY-, AG-)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = inputSeq,
                        onValueChange = { inputSeq = it.filter { char -> char.isDigit() } },
                        label = { Text("Prochain Numéro de Compteur") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    val previewSeq = inputSeq.toLongOrNull() ?: 1001L
                    val previewTracking = "$inputPrefix${String.format(Locale.US, "%06d", previewSeq)}"

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianDarkest)
                            .padding(10.dp)
                    ) {
                        Column {
                            Text("Aperçu du prochain bon :", fontSize = 10.sp, color = TextSecondary)
                            Text(
                                text = previewTracking,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = SafetyOrange
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val seq = inputSeq.toLongOrNull() ?: 1001L
                        viewModel.updateTrackingSettings(inputPrefix, seq)
                        showTrackingDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange)
                ) {
                    Text("Enregistrer")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showTrackingDialog = false }) {
                    Text("Annuler")
                }
            }
        )
    }

    // Dialog Basculer vers le Mode Administrateur sans perdre le profil utilisateur enregistré
    if (showAdminSwitchDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!authLoading) {
                    showAdminSwitchDialog = false
                    viewModel.authError.value = null
                }
            },
            containerColor = ObsidianCard,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = SafetyOrange)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Passer en Administrateur",
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        fontSize = 17.sp
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (savedUserName.isNotBlank()) {
                        Surface(
                            color = EmeraldSuccess.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Votre compte ($savedUserName) reste enregistré sur ce téléphone : vous pourrez y revenir en un clic.",
                                fontSize = 11.sp,
                                color = EmeraldSuccess,
                                modifier = Modifier.padding(9.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = switchAdminUsername,
                        onValueChange = {
                            switchAdminUsername = it
                            viewModel.authError.value = null
                        },
                        label = { Text("Identifiant Administrateur") },
                        placeholder = { Text("admin") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("switch_admin_username_input")
                    )

                    OutlinedTextField(
                        value = switchAdminPin,
                        onValueChange = { input ->
                            switchAdminPin = input.filter { it.isDigit() }.take(6)
                            viewModel.authError.value = null
                        },
                        label = { Text("Code Administrateur (6 chiffres)") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = SafetyOrange) },
                        trailingIcon = {
                            IconButton(onClick = { switchAdminPinVisible = !switchAdminPinVisible }) {
                                Icon(
                                    imageVector = if (switchAdminPinVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (switchAdminPinVisible) "Masquer le code" else "Afficher le code",
                                    tint = TextSecondary
                                )
                            }
                        },
                        visualTransformation = if (switchAdminPinVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("switch_admin_pin_input")
                    )

                    if (!authError.isNullOrBlank()) {
                        Text(
                            text = authError ?: "",
                            color = RoseDanger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.switchToAdmin(switchAdminUsername, switchAdminPin) {
                            showAdminSwitchDialog = false
                            switchAdminPin = ""
                        }
                    },
                    enabled = !authLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("switch_admin_confirm_button")
                ) {
                    if (authLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text("Connexion Admin", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showAdminSwitchDialog = false
                        viewModel.authError.value = null
                    },
                    enabled = !authLoading,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Annuler", color = TextSecondary)
                }
            }
        )
    }
}
