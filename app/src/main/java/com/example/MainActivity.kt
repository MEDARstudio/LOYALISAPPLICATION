package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.remote.UpdateNotificationHelper
import com.example.ui.components.UpdateAvailableDialog
import com.example.ui.screens.DeparturesScreen
import com.example.ui.screens.HistoryStatementsScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StatsDashboardScreen
import com.example.ui.screens.TrackingScannerScreen
import com.example.ui.screens.VoucherFormScreen
import com.example.ui.screens.VouchersListScreen
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LoyalisTheme
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.VoucherViewModel

enum class MainTab(val title: String, val icon: ImageVector, val tag: String) {
    VOUCHERS("Bons", Icons.AutoMirrored.Filled.ReceiptLong, "tab_vouchers"),
    NEW_VOUCHER("Nouveau", Icons.Default.AddCircle, "tab_new_voucher"),
    SCANNER("Scanner", Icons.Default.QrCode, "tab_scanner"),
    DEPARTURES("Départs", Icons.Default.LocalShipping, "tab_departures"),
    STATS("Stats", Icons.Default.BarChart, "tab_stats"),
    STATEMENTS("Relevés", Icons.Default.History, "tab_statements")
}

class MainActivity : ComponentActivity() {

    private val viewModel: VoucherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleUpdateNotificationIntent(intent)
        setContent {
            LoyalisTheme {
                MainRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUpdateNotificationIntent(intent)
    }

    private fun handleUpdateNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(UpdateNotificationHelper.EXTRA_OPEN_UPDATE_DIALOG, false) == true) {
            val autoStart = intent.getBooleanExtra(UpdateNotificationHelper.EXTRA_AUTO_START_UPDATE, false)
            intent.removeExtra(UpdateNotificationHelper.EXTRA_OPEN_UPDATE_DIALOG)
            intent.removeExtra(UpdateNotificationHelper.EXTRA_AUTO_START_UPDATE)
            viewModel.handleNotificationOpenUpdate(autoStartDownload = autoStart)
        }
    }
}

@Composable
fun MainRoot(viewModel: VoucherViewModel) {
    var showSplash by remember { mutableStateOf(true) }
    val isAuthenticated by viewModel.isAuthenticated.collectAsState()

    if (showSplash) {
        SplashScreen(
            onSplashFinished = { showSplash = false }
        )
    } else if (!isAuthenticated) {
        LoginScreen(viewModel = viewModel)
    } else {
        LoyalisApp(viewModel = viewModel)
    }
}

@Composable
fun LoyalisApp(viewModel: VoucherViewModel) {
    var currentTab by remember { mutableStateOf(MainTab.VOUCHERS) }
    val snackbarHostState = remember { SnackbarHostState() }
    val toastMessage by viewModel.toastMessage.collectAsState()
    val pendingConflict by viewModel.pendingConflict.collectAsState()
    val availableUpdate by viewModel.availableUpdate.collectAsState()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsState()
    val updateDownloadState by viewModel.updateDownloadState.collectAsState()
    val currentSession by viewModel.currentSession.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Demande proprement la permission de notification système sur Android 13+ (une seule fois)
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val pending = viewModel.availableUpdate.value
            if (pending != null) {
                UpdateNotificationHelper.postUpdateAvailableNotification(
                    context = context,
                    manifest = pending,
                    forceNotify = false
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        UpdateNotificationHelper.ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val alreadyGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!alreadyGranted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Actualisation automatique à la reprise au premier plan (+ vérif mise à jour espacée de 5 min)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.syncGoogleSheetsNow(silent = true)
                viewModel.checkForAppUpdate(manual = false)
                viewModel.onResumeCheckPendingInstallPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Handle toast/snackbars
    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissToast()
        }
    }

    // Back button returns to Vouchers tab
    BackHandler(enabled = currentTab != MainTab.VOUCHERS) {
        currentTab = MainTab.VOUCHERS
    }

    if (showUpdateDialog && availableUpdate != null && pendingConflict == null) {
        UpdateAvailableDialog(
            manifest = availableUpdate!!,
            downloadState = updateDownloadState,
            onUpdateClick = { viewModel.startAppUpdateDownload(context) },
            onOpenSettingsClick = { viewModel.openInstallPermissionSettings(context) },
            onBrowserFallbackClick = { viewModel.openUpdateInBrowserFallback(context) },
            onDismiss = { viewModel.dismissUpdatePrompt() }
        )
    }

    if (pendingConflict != null) {
        val conflict = pendingConflict!!
        val srv = conflict.serverVoucher
        AlertDialog(
            onDismissRequest = { viewModel.dismissConflictDialog() },
            containerColor = ObsidianCard,
            title = {
                Text(
                    text = "Conflit de version détecté",
                    color = AmberWarning,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = conflict.message,
                        color = TextPrimary,
                        fontSize = 12.5.sp
                    )
                    val localInfo = if (conflict.localVoucher.canUserViewAmounts(currentSession)) {
                        "${conflict.localVoucher.status}, ${conflict.localVoucher.totalPrice} ${conflict.localVoucher.displayCurrency}"
                    } else {
                        "${conflict.localVoucher.status}, ${conflict.localVoucher.paymentStatus}"
                    }
                    Text(
                        text = "Local : Bon #${conflict.localVoucher.trackingNumber} • v${conflict.localVoucher.version} ($localInfo)",
                        color = TextSecondary,
                        fontSize = 11.5.sp
                    )
                    if (srv != null) {
                        val srvInfo = if (!srv.amountsHidden && srv.canUserViewAmounts(currentSession)) {
                            "${srv.status}, ${srv.totalPrice} ${srv.displayCurrency}"
                        } else {
                            "${srv.status}, ${srv.paymentStatus}"
                        }
                        Text(
                            text = "Serveur : Bon #${srv.trackingNumber} • v${srv.version} ($srvInfo)",
                            color = EmeraldSuccess,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.resolveConflictUseServer(conflict) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("conflict_keep_server_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Garder version serveur", fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.resolveConflictForceLocal(conflict) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("conflict_force_local_button"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Écraser avec ma version", color = SafetyOrange, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianDarkest,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = ObsidianCard,
                tonalElevation = 8.dp,
                modifier = Modifier.testTag("bottom_navigation_bar")
            ) {
                MainTab.values().forEach { tab ->
                    val isSelected = currentTab == tab
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { currentTab = tab },
                        alwaysShowLabel = true,
                        icon = {
                            Icon(imageVector = tab.icon, contentDescription = tab.title)
                        },
                        label = {
                            Text(
                                text = tab.title,
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = SafetyOrange,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary,
                            indicatorColor = SafetyOrange
                        ),
                        modifier = Modifier.testTag(tab.tag)
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = androidx.compose.ui.Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize(),
                contentAlignment = androidx.compose.ui.Alignment.TopCenter
            ) {
                Crossfade(targetState = currentTab, label = "tab_transition") { tab ->
                    when (tab) {
                        MainTab.VOUCHERS -> {
                            VouchersListScreen(
                                viewModel = viewModel,
                                onNavigateToNewVoucher = { currentTab = MainTab.NEW_VOUCHER },
                                onNavigateToDepartures = { currentTab = MainTab.DEPARTURES }
                            )
                        }
                        MainTab.NEW_VOUCHER -> {
                            VoucherFormScreen(
                                viewModel = viewModel,
                                onNavigateBack = { currentTab = MainTab.VOUCHERS }
                            )
                        }
                        MainTab.SCANNER -> {
                            TrackingScannerScreen(
                                viewModel = viewModel
                            )
                        }
                        MainTab.DEPARTURES -> {
                            DeparturesScreen(
                                viewModel = viewModel
                            )
                        }
                        MainTab.STATS -> {
                            StatsDashboardScreen(
                                viewModel = viewModel
                            )
                        }
                        MainTab.STATEMENTS -> {
                            HistoryStatementsScreen(
                                viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }
    }
}
