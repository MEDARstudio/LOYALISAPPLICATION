package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.Voucher
import com.example.ui.components.ObsidianTopBar
import com.example.ui.components.OfficialReceiptModal
import com.example.ui.components.PickupCinDialog
import com.example.ui.components.VoucherCard
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.FranceBlue
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.VoucherViewModel

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VouchersListScreen(
    viewModel: VoucherViewModel,
    onNavigateToNewVoucher: () -> Unit,
    onNavigateToDepartures: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val vouchers by viewModel.filteredVouchers.collectAsState()
    val rawVouchers by viewModel.rawVouchers.collectAsState()
    val config by viewModel.agencyConfig.collectAsState()
    val currentAgent by viewModel.currentAgent.collectAsState()
    val isSheetsSyncing by viewModel.isSheetsSyncing.collectAsState()
    val unsyncedCount by viewModel.unsyncedCount.collectAsState()
    val networkStatus by viewModel.networkStatus.collectAsState()

    val searchQuery by viewModel.searchQuery.collectAsState()
    val filterOrigin by viewModel.filterOriginCountry.collectAsState()
    val filterDelivery by viewModel.filterDeliveryStatus.collectAsState()
    val filterPayment by viewModel.filterPaymentStatus.collectAsState()
    val filterDest by viewModel.filterDestination.collectAsState()

    val selectedIds by viewModel.selectedVoucherIds.collectAsState()
    val isMultiSelect by viewModel.isMultiSelectMode.collectAsState()
    val canCreateGroup by viewModel.canCreateGroup.collectAsState()
    val canSendGroup by viewModel.canSendGroup.collectAsState()
    val deliveryGroups by viewModel.deliveryGroups.collectAsState()
    val activeDeliveryGroupId by viewModel.activeDeliveryGroupId.collectAsState()
    val groupEligibleAccounts by viewModel.groupEligibleAccounts.collectAsState()
    val isLoadingEligibleAccounts by viewModel.isLoadingEligibleAccounts.collectAsState()
    val groupEligibleAccountsError by viewModel.groupEligibleAccountsError.collectAsState()
    val departureGroups by viewModel.departureGroups.collectAsState()
    val currentSession by viewModel.currentSession.collectAsState()

    val activeVoucher by viewModel.activeVoucher.collectAsState()
    val showReceipt by viewModel.showReceiptDialog.collectAsState()

    var voucherForStatusModal by remember { mutableStateOf<Voucher?>(null) }
    var voucherForPickupCin by remember { mutableStateOf<Voucher?>(null) }
    var voucherForNationalTransfer by remember { mutableStateOf<Voucher?>(null) }
    var voucherToDelete by remember { mutableStateOf<Voucher?>(null) }
    var showBatchStatusDialog by remember { mutableStateOf(false) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }
    var showSyncDetailsDialog by remember { mutableStateOf(false) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showGroupsListDialog by remember { mutableStateOf(false) }
    var preselectedForGroup by remember { mutableStateOf<List<Voucher>>(emptyList()) }

    val listState = rememberLazyListState()
    val isSearchPinned by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 1 }
    }

    val isArchiveMode = Voucher.normalizeStatus(filterDelivery) == "LIVRE"

    val modeScopedVouchers = remember(rawVouchers, isArchiveMode) {
        rawVouchers.filter {
            if (isArchiveMode) Voucher.normalizeStatus(it.status) == "LIVRE"
            else Voucher.normalizeStatus(it.status) != "LIVRE"
        }
    }
    val modeAllCount = modeScopedVouchers.size
    val modeMarocCount = remember(modeScopedVouchers) {
        modeScopedVouchers.count { it.isCreatedInMaroc }
    }
    val modeFranceCount = remember(modeScopedVouchers) {
        modeScopedVouchers.count { it.isCreatedInFrance }
    }

    val originScopedVouchers = remember(rawVouchers, filterOrigin) {
        when (filterOrigin) {
            Voucher.ORIGIN_MAROC -> rawVouchers.filter { it.isCreatedInMaroc }
            Voucher.ORIGIN_FRANCE -> rawVouchers.filter { it.isCreatedInFrance }
            else -> rawVouchers
        }
    }
    val activeCount = remember(originScopedVouchers) {
        originScopedVouchers.count { Voucher.normalizeStatus(it.status) != "LIVRE" }
    }
    val archivedCount = remember(originScopedVouchers) {
        originScopedVouchers.count { Voucher.normalizeStatus(it.status) == "LIVRE" }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("vouchers_list_screen"),
        contentWindowInsets = WindowInsets(0.dp),
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNavigateToNewVoucher,
                containerColor = SafetyOrange,
                contentColor = Color.White,
                shape = CircleShape,
                modifier = Modifier.testTag("fab_new_voucher")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Nouveau Bon", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianDarkest),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Barre supérieure : défile vers le haut pour libérer tout l'écran
                item(key = "top_bar") {
                    ObsidianTopBar(viewModel = viewModel)
                }

                // 2. Barre de recherche épinglée en haut lors du défilement (+ barre multi-sélection si active)
                stickyHeader(key = "pinned_search_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ObsidianDarkest)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { viewModel.searchQuery.value = it },
                                placeholder = { Text("N° de suivi, expéditeur, destinataire, CIN, tel...", fontSize = 13.sp, color = TextSecondary) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SafetyOrange) },
                                trailingIcon = {
                                    if (searchQuery.isNotBlank()) {
                                        IconButton(onClick = { viewModel.searchQuery.value = "" }) {
                                            Icon(Icons.Default.Clear, contentDescription = "Effacer", tint = TextSecondary)
                                        }
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("search_voucher_input"),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = ObsidianCard,
                                    unfocusedContainerColor = ObsidianCard,
                                    focusedBorderColor = SafetyOrange,
                                    unfocusedBorderColor = ObsidianSurface,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                )
                            )
                        }

                        // Barre multi-sélection visible seulement pendant la sélection
                        AnimatedVisibility(visible = isMultiSelect || selectedIds.isNotEmpty()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                color = ObsidianCard,
                                shape = RoundedCornerShape(12.dp),
                                border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SafetyOrange))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(SafetyOrange.copy(alpha = 0.2f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "${selectedIds.size}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = SafetyOrange
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (selectedIds.isEmpty()) "Sélectionnez des bons" else "${selectedIds.size} bon(s) sélectionné(s)",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = TextPrimary
                                            )
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val allSelected = vouchers.isNotEmpty() && selectedIds.size == vouchers.size
                                            OutlinedButton(
                                                onClick = {
                                                    if (allSelected) viewModel.clearSelection() else viewModel.selectAllFiltered()
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                                modifier = Modifier.height(30.dp),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = if (allSelected) "Désélectionner tout" else "Tout (${vouchers.size})",
                                                    fontSize = 10.5.sp,
                                                    color = SafetyOrange
                                                )
                                            }

                                            IconButton(
                                                onClick = { viewModel.clearSelection() },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Fermer sélection", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (canCreateGroup && selectedIds.isNotEmpty()) {
                                            Button(
                                                onClick = {
                                                    preselectedForGroup = rawVouchers.filter { selectedIds.contains(it.id) }
                                                    showCreateGroupDialog = true
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = FranceBlue),
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .height(34.dp)
                                                    .testTag("batch_create_group_button")
                                            ) {
                                                Icon(Icons.Default.FolderSpecial, contentDescription = null, modifier = Modifier.size(13.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Créer groupe (${selectedIds.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }

                                        Button(
                                            onClick = { showBatchStatusDialog = true },
                                            enabled = selectedIds.isNotEmpty(),
                                            colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .height(34.dp)
                                                .testTag("batch_change_status_button")
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(13.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Changer Statut (${selectedIds.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }

                                        Button(
                                            onClick = { viewModel.batchMarkPaid() },
                                            enabled = selectedIds.isNotEmpty(),
                                            colors = ButtonDefaults.buttonColors(containerColor = ObsidianSurface),
                                            border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.6f)),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .height(34.dp)
                                                .testTag("batch_mark_paid_button")
                                        ) {
                                            Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(13.dp), tint = EmeraldSuccess)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Marquer Payé", fontSize = 11.sp, color = EmeraldSuccess, fontWeight = FontWeight.SemiBold)
                                        }

                                        if (currentAgent.canValidate) {
                                            Button(
                                                onClick = { viewModel.batchValidateSelected() },
                                                enabled = selectedIds.isNotEmpty(),
                                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .height(34.dp)
                                                    .testTag("batch_validate_button")
                                            ) {
                                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(13.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Valider", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }

                                        val deletableSelectedCount = selectedIds.count { id ->
                                            rawVouchers.firstOrNull { it.id == id }?.let { viewModel.canDeleteVoucher(it) } == true
                                        }
                                        if (deletableSelectedCount > 0) {
                                            Button(
                                                onClick = { showBatchDeleteDialog = true },
                                                colors = ButtonDefaults.buttonColors(containerColor = RoseDanger),
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .height(34.dp)
                                                    .testTag("batch_delete_button")
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(13.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Supprimer ($deletableSelectedCount)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isSearchPinned) {
                            HorizontalDivider(color = ObsidianSurface, thickness = 1.dp)
                        }
                    }
                }

                // 3. Onglets Actifs/Archives, filtres, bannière synchro et compteur : défilent sous la recherche
                item(key = "header_controls") {
                    Column(modifier = Modifier.fillMaxWidth()) {



            // Segmented Switcher: Tous / Maroc / France (origine de création du bon)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val originOptions = listOf(
                    Triple(Voucher.ORIGIN_ALL, "Tous ($modeAllCount)", SafetyOrange to "tab_origin_all"),
                    Triple(Voucher.ORIGIN_MAROC, "🇲🇦 Maroc ($modeMarocCount)", EmeraldSuccess to "tab_origin_maroc"),
                    Triple(Voucher.ORIGIN_FRANCE, "🇫🇷 France ($modeFranceCount)", FranceBlue to "tab_origin_france")
                )
                originOptions.forEach { (key, label, style) ->
                    val (accentColor, tag) = style
                    val isSelected = filterOrigin == key
                    Surface(
                        onClick = { viewModel.setOriginCountryFilter(key) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) accentColor.copy(alpha = 0.22f) else ObsidianCard,
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) accentColor else ObsidianSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag(tag)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (isSelected) accentColor else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Segmented Switcher: Actifs vs Archives (Livrés)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = {
                        if (isArchiveMode) {
                            viewModel.clearSelection()
                            viewModel.filterDeliveryStatus.value = "TOUS"
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (!isArchiveMode) SafetyOrange else ObsidianCard,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (!isArchiveMode) SafetyOrange else ObsidianSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("tab_active_vouchers")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Inventory2,
                            contentDescription = "Bons actifs",
                            tint = if (!isArchiveMode) Color.White else TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Actifs ($activeCount)",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (!isArchiveMode) Color.White else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    onClick = {
                        if (!isArchiveMode) {
                            viewModel.clearSelection()
                            viewModel.filterDeliveryStatus.value = "LIVRE"
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isArchiveMode) EmeraldSuccess.copy(alpha = 0.2f) else ObsidianCard,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (isArchiveMode) EmeraldSuccess else ObsidianSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("tab_archived_vouchers")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Archive,
                            contentDescription = "Archives livrées",
                            tint = if (isArchiveMode) EmeraldSuccess else TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Archives ($archivedCount)",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isArchiveMode) EmeraldSuccess else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (isArchiveMode) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = EmeraldSuccess.copy(alpha = 0.1f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Archive,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Bons livrés archivés — retirés de la liste principale pour rester concentré sur les nouveaux bons.",
                            fontSize = 11.sp,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Quick Filters Scrollable Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isArchiveMode) {
                    val statuses = listOf(
                        "TOUS" to "Tous ($activeCount)",
                        "EN_ATTENTE" to "En attente",
                        "EN_TRANSIT" to "En transit",
                        "ARRIVE_AGENCE" to "En agence"
                    )

                    statuses.forEach { (key, label) ->
                        val isSelected = filterDelivery == key
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.filterDeliveryStatus.value = key },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SafetyOrange,
                                selectedLabelColor = Color.White,
                                containerColor = ObsidianCard,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                borderColor = if (isSelected) SafetyOrange else ObsidianSurface,
                                enabled = true,
                                selected = isSelected
                            ),
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                }

                // Payment Filters
                val payments = listOf("PAYE" to "Payé", "AVANCE" to "Avance", "NON_PAYE" to "Non Payé")
                payments.forEach { (key, label) ->
                    val isSelected = filterPayment == key
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            viewModel.filterPaymentStatus.value = if (isSelected) "TOUS" else key
                        },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ObsidianSurface,
                            selectedLabelColor = EmeraldSuccess,
                            containerColor = ObsidianCard,
                            labelColor = TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor = if (isSelected) EmeraldSuccess else ObsidianSurface,
                            enabled = true,
                            selected = isSelected
                        ),
                        shape = RoundedCornerShape(16.dp)
                    )
                }

            }

            val stuckSyncVouchers = remember(rawVouchers) {
                rawVouchers.filter {
                    it.syncStatus == Voucher.SYNC_STATUS_ERROR || it.syncStatus == Voucher.SYNC_STATUS_CONFLICT
                }
            }
            val pendingOnlyCount = remember(rawVouchers) {
                rawVouchers.count {
                    it.syncStatus == Voucher.SYNC_STATUS_PENDING_CREATE ||
                        it.syncStatus == Voucher.SYNC_STATUS_PENDING_UPDATE ||
                        it.syncStatus == Voucher.SYNC_STATUS_PENDING_DELETE
                }
            }
            val syncErrorCount = remember(stuckSyncVouchers) {
                stuckSyncVouchers.count { it.syncStatus == Voucher.SYNC_STATUS_ERROR }
            }
            val syncConflictCount = remember(stuckSyncVouchers) {
                stuckSyncVouchers.count { it.syncStatus == Voucher.SYNC_STATUS_CONFLICT }
            }
            val sampleSyncError = remember(stuckSyncVouchers) {
                stuckSyncVouchers.firstOrNull { it.syncError.isNotBlank() }?.syncError.orEmpty()
            }

            // Bannière d'état Google Sheets / File d'attente hors-ligne
            AnimatedVisibility(
                visible = isSheetsSyncing || unsyncedCount > 0 || networkStatus == com.example.util.NetworkStatus.OFFLINE
            ) {
                val hasIssue = syncErrorCount > 0 || syncConflictCount > 0
                Surface(
                    onClick = {
                        if (hasIssue) showSyncDetailsDialog = true
                    },
                    enabled = hasIssue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .testTag("sync_status_banner"),
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianCard,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        when {
                            isSheetsSyncing -> SafetyOrange.copy(alpha = 0.6f)
                            hasIssue -> RoseDanger.copy(alpha = 0.65f)
                            unsyncedCount > 0 -> AmberWarning.copy(alpha = 0.6f)
                            else -> RoseDanger.copy(alpha = 0.5f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    isSheetsSyncing -> "Synchronisation Google Sheets en cours..."
                                    networkStatus == com.example.util.NetworkStatus.OFFLINE && unsyncedCount > 0 ->
                                        "Hors ligne • $unsyncedCount opération(s) en attente"
                                    networkStatus == com.example.util.NetworkStatus.OFFLINE ->
                                        "Mode hors ligne • Modifications conservées localement"
                                    syncErrorCount > 0 && syncConflictCount > 0 ->
                                        "$syncErrorCount erreur(s) • $syncConflictCount conflit(s) • $pendingOnlyCount en attente"
                                    syncErrorCount > 0 ->
                                        "$syncErrorCount erreur(s) de synchro" + if (pendingOnlyCount > 0) " • $pendingOnlyCount en attente" else ""
                                    syncConflictCount > 0 ->
                                        "$syncConflictCount conflit(s) de version/doublon" + if (pendingOnlyCount > 0) " • $pendingOnlyCount en attente" else ""
                                    else -> "$unsyncedCount bon(s) en attente de confirmation serveur"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    isSheetsSyncing -> SafetyOrange
                                    hasIssue -> RoseDanger
                                    unsyncedCount > 0 -> AmberWarning
                                    else -> RoseDanger
                                }
                            )
                            if (hasIssue && !isSheetsSyncing && sampleSyncError.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "$sampleSyncError (touchez pour détails)",
                                    fontSize = 10.sp,
                                    color = TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (networkStatus == com.example.util.NetworkStatus.ONLINE && !isSheetsSyncing) {
                            Spacer(modifier = Modifier.width(6.dp))
                            OutlinedButton(
                                onClick = {
                                    if (syncConflictCount > 0) {
                                        showSyncDetailsDialog = true
                                    } else {
                                        viewModel.syncGoogleSheetsNow(silent = false)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("sync_now_banner_button"),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = when {
                                        syncConflictCount > 0 -> "Résoudre"
                                        syncErrorCount > 0 -> "Réessayer"
                                        else -> "Synchroniser"
                                    },
                                    fontSize = 10.5.sp,
                                    color = if (hasIssue) RoseDanger else SafetyOrange,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }



            // Results count row + spacious actions row (never overflows on compact phones)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isArchiveMode) "Archives livrées (${vouchers.size})" else "Bons actifs (${vouchers.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isArchiveMode) EmeraldSuccess else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        onClick = { viewModel.syncGoogleSheetsNow(silent = false) },
                        shape = RoundedCornerShape(8.dp),
                        color = ObsidianCard,
                        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianSurface),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("refresh_vouchers_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Actualiser", tint = EmeraldSuccess, modifier = Modifier.size(15.dp))
                            Text(
                                text = "Actualiser",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = EmeraldSuccess
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canCreateGroup || deliveryGroups.isNotEmpty()) {
                        Surface(
                            onClick = { showGroupsListDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            color = FranceBlue.copy(alpha = 0.16f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, FranceBlue.copy(alpha = 0.75f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("open_groups_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.FolderSpecial, contentDescription = "Groupes", tint = FranceBlue, modifier = Modifier.size(16.dp))
                                Text(
                                    text = if (deliveryGroups.isEmpty()) "Groupes" else "Groupes (${deliveryGroups.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = FranceBlue
                                )
                            }
                        }
                    }

                    if (!isMultiSelect && selectedIds.isEmpty()) {
                        Surface(
                            onClick = { viewModel.isMultiSelectMode.value = true },
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianCard,
                            border = androidx.compose.foundation.BorderStroke(1.dp, SafetyOrange.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("enable_multi_select_header_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.SelectAll, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(16.dp))
                                Text(
                                    text = if (canCreateGroup) "Sélectionner / Créer groupe" else "Sélectionner",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SafetyOrange
                                )
                            }
                        }
                    } else {
                        val allSelected = vouchers.isNotEmpty() && selectedIds.size == vouchers.size
                        Surface(
                            onClick = {
                                if (allSelected) viewModel.clearSelection() else viewModel.selectAllFiltered()
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (allSelected) SafetyOrange.copy(alpha = 0.2f) else ObsidianSurface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (allSelected) SafetyOrange else ObsidianSurface),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("select_all_header_btn")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = if (allSelected) "Désélectionner tout" else "Tout sélectionner",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SafetyOrange
                                )
                            }
                        }

                        Surface(
                            onClick = { viewModel.clearSelection() },
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianSurface,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("cancel_select_header_btn")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Annuler",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
                    if (departureGroups.isNotEmpty()) {
                        ActiveDeparturesBanner(
                            departures = departureGroups,
                            allVouchers = rawVouchers,
                            isRegularUser = currentSession?.isRegularUser == true,
                            session = currentSession,
                            onOpenDeparturesTab = onNavigateToDepartures
                        )
                    }
                    if (deliveryGroups.isNotEmpty()) {
                        DeliveryGroupsQuickStrip(
                            groups = deliveryGroups,
                            allVouchers = rawVouchers,
                            onOpenGroup = { viewModel.openDeliveryGroup(it.id) },
                            onCreateNewGroup = {
                                preselectedForGroup = emptyList()
                                showCreateGroupDialog = true
                            },
                            canCreateGroup = canCreateGroup,
                            currentUserId = currentSession?.userId.orEmpty()
                        )
                    }
                    }
                } // Fin header_controls

                if (vouchers.isEmpty()) {
                    item(key = "empty_state") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 28.dp),
                            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = when {
                                        rawVouchers.isEmpty() -> "Aucun bon enregistré"
                                        filterOrigin == Voucher.ORIGIN_FRANCE && originScopedVouchers.isEmpty() -> "Aucun bon créé en France"
                                        filterOrigin == Voucher.ORIGIN_MAROC && originScopedVouchers.isEmpty() -> "Aucun bon créé au Maroc"
                                        isArchiveMode && archivedCount == 0 -> "Aucun bon archivé"
                                        !isArchiveMode && activeCount == 0 && archivedCount > 0 -> "Tous vos bons sont archivés"
                                        else -> "Aucun résultat pour cette recherche"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = TextPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = when {
                                        rawVouchers.isEmpty() -> "Le système est prêt pour de nouvelles expéditions hors-ligne ou en ligne."
                                        filterOrigin == Voucher.ORIGIN_FRANCE && originScopedVouchers.isEmpty() ->
                                            "Les bons avec départ France apparaîtront uniquement ici pour ne pas les mélanger avec le Maroc."
                                        filterOrigin == Voucher.ORIGIN_MAROC && originScopedVouchers.isEmpty() ->
                                            "Les bons avec départ Maroc apparaîtront uniquement ici pour ne pas les mélanger avec la France."
                                        isArchiveMode && archivedCount == 0 -> "Les bons marqués LIVRÉ sont automatiquement rangés ici."
                                        !isArchiveMode && activeCount == 0 && archivedCount > 0 -> "Vous avez $archivedCount bon(s) livré(s) dans les Archives."
                                        else -> "Modifiez vos filtres ou votre mot-clé de recherche."
                                    },
                                    fontSize = 12.sp,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                if (filterOrigin != Voucher.ORIGIN_ALL && originScopedVouchers.isEmpty() && rawVouchers.isNotEmpty()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { viewModel.setOriginCountryFilter(Voucher.ORIGIN_ALL) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag("empty_reset_origin_button")
                                        ) {
                                            Text("Voir tous (${rawVouchers.size})", color = SafetyOrange)
                                        }
                                        Button(
                                            onClick = onNavigateToNewVoucher,
                                            colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Nouveau")
                                        }
                                    }
                                } else if (!isArchiveMode && activeCount == 0 && archivedCount > 0) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { viewModel.filterDeliveryStatus.value = "LIVRE" },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Default.Archive, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Voir Archives", color = EmeraldSuccess)
                                        }
                                        Button(
                                            onClick = onNavigateToNewVoucher,
                                            colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Nouveau")
                                        }
                                    }
                                } else if (!isArchiveMode) {
                                    Button(
                                        onClick = onNavigateToNewVoucher,
                                        colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Créer un Bon")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(vouchers, key = { it.id }) { voucher ->
                        val isSelected = selectedIds.contains(voucher.id)
                        val canEditThis = viewModel.canEditVoucher(voucher)
                        val canUpdateStatusOrCinThis = viewModel.canUpdateStatusOrPickupCin(voucher)
                        val canDeleteThis = viewModel.canDeleteVoucher(voucher)
                        val canSeeAmountsThis = viewModel.canViewVoucherAmounts(voucher)
                        Box(modifier = Modifier.padding(horizontal = 14.dp)) {
                            VoucherCard(
                                voucher = voucher,
                                currency = config.currency,
                                isSelected = isSelected,
                            isMultiSelectMode = isMultiSelect || selectedIds.isNotEmpty(),
                            canDelete = canDeleteThis,
                            canValidate = currentAgent.canValidate,
                            canEdit = canEditThis,
                            canUpdateStatusOrCin = canUpdateStatusOrCinThis,
                            canSeeAmounts = canSeeAmountsThis,
                            onClick = {
                                if (isMultiSelect || selectedIds.isNotEmpty()) {
                                    viewModel.toggleSelectVoucher(voucher.id)
                                } else {
                                    viewModel.activeVoucher.value = voucher
                                    viewModel.showReceiptDialog.value = true
                                }
                            },
                            onLongClick = {
                                viewModel.toggleSelectVoucher(voucher.id)
                                viewModel.isMultiSelectMode.value = true
                            },
                            onStatusClick = {
                                voucherForStatusModal = voucher
                            },
                            onValidateClick = {
                                viewModel.validateVoucher(voucher)
                            },
                            onDeleteClick = {
                                voucherToDelete = voucher
                            },
                            onEditClick = if (canEditThis) {
                                {
                                    viewModel.startEditingVoucher(voucher)
                                    onNavigateToNewVoucher()
                                }
                            } else null,
                            onPickupCinClick = if (canUpdateStatusOrCinThis) {
                                { voucherForPickupCin = voucher }
                            } else null
                            )
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(76.dp))
                }
            }
        }
    }

    // Official Receipt Modal
    if (showReceipt && activeVoucher != null) {
        val currentActive = activeVoucher!!
        OfficialReceiptModal(
            voucher = currentActive,
            config = config,
            onDismiss = { viewModel.showReceiptDialog.value = false },
            onEditVoucher = if (viewModel.canEditVoucher(currentActive)) {
                { voucherToEdit ->
                    viewModel.startEditingVoucher(voucherToEdit)
                    onNavigateToNewVoucher()
                }
            } else null,
            onUpdatePhotos = { bonReelUri, casePhotosJson ->
                viewModel.updateVoucherPhotos(currentActive, bonReelUri, casePhotosJson)
            },
            onSavePickupCin = if (viewModel.canUpdateStatusOrPickupCin(currentActive)) {
                { pickupCin, markDelivered ->
                    viewModel.confirmPickupWithCin(currentActive, pickupCin, markDelivered)
                }
            } else null,
            onAssignNationalTransfer = { voucherForNationalTransfer = currentActive },
            canSeeAmounts = viewModel.canViewVoucherAmounts(currentActive)
        )
    }

    if (voucherForNationalTransfer != null) {
        val target = voucherForNationalTransfer!!
        val savedCarriers by viewModel.savedCarriers.collectAsState()
        val allCities by viewModel.allCities.collectAsState()
        val carrierNames = remember(savedCarriers) {
            savedCarriers.map { it.name.trim() }.filter { it.isNotBlank() }.distinct().sorted()
        }
        val cityNames = remember(allCities) {
            (allCities.map { it.name.trim() } + Voucher.MOROCCAN_CITIES_PRESET)
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
        }
        com.example.ui.components.NationalTransferDialog(
            voucher = target,
            carrierSuggestions = carrierNames,
            citySuggestions = cityNames,
            canEditLocked = currentSession?.isAdmin == true,
            onDismiss = { voucherForNationalTransfer = null },
            onConfirm = { carrier, dest, cost, notes ->
                viewModel.assignNationalTransferToVoucher(
                    voucher = target,
                    carrierName = carrier,
                    destinationCity = dest,
                    transferCostEur = cost,
                    notes = notes
                ) { ok ->
                    if (ok) voucherForNationalTransfer = null
                }
            }
        )
    }

    // Single Voucher Status & Payment Modal
    if (voucherForStatusModal != null) {
        val currentVoucher = voucherForStatusModal!!
        val canEditThis = viewModel.canEditVoucher(currentVoucher)
        val isPaid = currentVoucher.isPaid
        val canManagePayment = canEditThis && !isPaid
        val canSeeAmountsForModal = viewModel.canViewVoucherAmounts(currentVoucher)
        StatusDialog(
            currentStatus = currentVoucher.status,
            title = "Statut du Bon #${currentVoucher.trackingNumber}",
            subtitle = when {
                canManagePayment -> "Modifiez le statut d'acheminement (${currentVoucher.totalColis} colis) et le statut de paiement."
                !canEditThis -> "Modifiez le statut d'acheminement (${currentVoucher.totalColis} colis) ou saisissez la CIN retrait (facultatif)."
                else -> "Bon déjà payé — modifiez uniquement le statut d'acheminement (${currentVoucher.totalColis} colis)."
            },
            showPaymentSection = canManagePayment,
            showPaymentAmounts = canSeeAmountsForModal,
            currentPaymentStatus = currentVoucher.paymentStatus,
            currentAdvanceAmount = currentVoucher.advanceAmount,
            totalPrice = currentVoucher.totalPrice,
            currencyCode = currentVoucher.displayCurrency,
            onDismiss = { voucherForStatusModal = null },
            onSelect = { newStatus ->
                viewModel.updateVoucherStatus(currentVoucher, newStatus)
                voucherForStatusModal = null
            },
            onSaveCombined = { newStatus, newPayStatus, newAdvance ->
                viewModel.updateVoucherStatusAndPayment(
                    voucher = currentVoucher,
                    newStatus = newStatus,
                    newPaymentStatus = newPayStatus,
                    newAdvanceAmount = newAdvance,
                    updatePayment = canManagePayment
                )
                voucherForStatusModal = null
            },
            onOpenPickupCin = { pendingPayStatus, pendingAdvance ->
                if (canManagePayment) {
                    viewModel.updateVoucherStatusAndPayment(
                        voucher = currentVoucher,
                        newStatus = currentVoucher.status,
                        newPaymentStatus = pendingPayStatus,
                        newAdvanceAmount = pendingAdvance,
                        updatePayment = true
                    )
                }
                voucherForStatusModal = null
                voucherForPickupCin = currentVoucher
            }
        )
    }

    // Pickup CIN Dialog (opened from card button or when marking a voucher as LIVRE)
    if (voucherForPickupCin != null) {
        val target = voucherForPickupCin!!
        PickupCinDialog(
            voucher = target,
            defaultMarkDelivered = Voucher.normalizeStatus(target.status) != "LIVRE",
            onDismiss = { voucherForPickupCin = null },
            onConfirm = { pickupCin, markDelivered ->
                viewModel.confirmPickupWithCin(target, pickupCin, markDelivered)
                voucherForPickupCin = null
            }
        )
    }

    // Batch Status Modal (For multiple selected vouchers)
    if (showBatchStatusDialog) {
        StatusDialog(
            currentStatus = "EN_TRANSIT",
            title = "Changer le Statut de ${selectedIds.size} bon(s)",
            subtitle = "Le nouveau statut sera appliqué immédiatement à tous les ${selectedIds.size} bons sélectionnés ainsi qu'à tous leurs colis associés.",
            onDismiss = { showBatchStatusDialog = false },
            onSelect = { newStatus ->
                viewModel.batchChangeStatus(newStatus)
                showBatchStatusDialog = false
            }
        )
    }

    // Delete Confirmation Dialog
    if (voucherToDelete != null) {
        val isAdminUser = currentAgent.role.equals("ADMIN", ignoreCase = true)
        AlertDialog(
            onDismissRequest = { voucherToDelete = null },
            title = { Text("Confirmer la suppression", color = RoseDanger, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (isAdminUser) {
                        "Supprimer définitivement le bon #${voucherToDelete!!.trackingNumber} de l'application et de Google Sheets ?"
                    } else {
                        "Retirer le bon #${voucherToDelete!!.trackingNumber} de l'application ? Il restera conservé et affiché en rouge dans Google Sheets pour vérification par l'administrateur."
                    },
                    color = TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteVoucher(voucherToDelete!!)
                        voucherToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseDanger)
                ) {
                    Text("Supprimer")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { voucherToDelete = null }) {
                    Text("Annuler", color = TextPrimary)
                }
            }
        )
    }

    // Batch Delete Dialog
    if (showBatchDeleteDialog) {
        val isAdminUser = currentAgent.role.equals("ADMIN", ignoreCase = true)
        AlertDialog(
            onDismissRequest = { showBatchDeleteDialog = false },
            title = { Text("Supprimer la sélection ?", color = RoseDanger, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (isAdminUser) {
                        "Voulez-vous supprimer les ${selectedIds.size} bons sélectionnés de l'application ? Ils resteront affichés tout en rouge dans Google Sheets."
                    } else {
                        "Seuls vos propres bons seront retirés de l'application (les bons des autres utilisateurs ne seront pas supprimés). Les bons retirés resteront affichés tout en rouge dans Google Sheets pour l'administrateur."
                    },
                    color = TextPrimary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.batchDeleteSelected()
                        showBatchDeleteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseDanger)
                ) {
                    Text("Oui, Supprimer")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showBatchDeleteDialog = false }) {
                    Text("Annuler", color = TextPrimary)
                }
            }
        )
    }

    // Sync Error / Conflict Details Dialog
    if (showSyncDetailsDialog) {
        val stuckList = remember(rawVouchers) {
            rawVouchers.filter {
                it.syncStatus == Voucher.SYNC_STATUS_ERROR || it.syncStatus == Voucher.SYNC_STATUS_CONFLICT
            }
        }
        val hasConflictsOrErrors = stuckList.isNotEmpty()
        val hasDuplicateOrConflict = stuckList.any {
            it.syncStatus == Voucher.SYNC_STATUS_CONFLICT ||
                it.syncError.contains("doublon", ignoreCase = true) ||
                it.syncError.contains("existe déjà", ignoreCase = true) ||
                it.syncError.contains("DUPLICATE", ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showSyncDetailsDialog = false },
            containerColor = ObsidianCard,
            title = {
                Text(
                    text = "Détails de synchronisation (${stuckList.size})",
                    color = RoseDanger,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (stuckList.isEmpty()) {
                        Text("Aucune erreur active.", color = TextSecondary, fontSize = 12.sp)
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            stuckList.forEach { v ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ObsidianDarkest)
                                        .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${v.trackingNumber} • ${if (v.syncStatus == Voucher.SYNC_STATUS_CONFLICT) "Conflit / Doublon" else "Erreur"}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = if (v.syncStatus == Voucher.SYNC_STATUS_CONFLICT) AmberWarning else RoseDanger
                                        )
                                        if (v.senderName.isNotBlank() || v.recipientName.isNotBlank()) {
                                            val amountSuffix = if (viewModel.canViewVoucherAmounts(v)) {
                                                " • ${com.example.util.Formatters.formatCurrency(v.totalPrice, v.displayCurrency)}"
                                            } else {
                                                " • ${v.paymentStatus}"
                                            }
                                            Text(
                                                text = "${v.senderName.ifBlank { "?" }} → ${v.recipientName.ifBlank { "?" }}$amountSuffix",
                                                fontSize = 11.sp,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = v.syncError.ifBlank { "En attente de réponse serveur." },
                                            fontSize = 10.5.sp,
                                            color = TextSecondary
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.deleteLocalDuplicate(v) },
                                        modifier = Modifier.testTag("delete_local_duplicate_${v.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Supprimer ce doublon local",
                                            tint = RoseDanger,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (hasConflictsOrErrors) {
                        Spacer(modifier = Modifier.height(2.dp))
                        if (hasDuplicateOrConflict) {
                            Button(
                                onClick = {
                                    showSyncDetailsDialog = false
                                    viewModel.resolveDuplicatesWithNewTrackingNumbers()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AmberWarning),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("rename_duplicates_button"),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "Renommer doublons & envoyer",
                                    color = ObsidianDarkest,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                showSyncDetailsDialog = false
                                viewModel.resolveAllConflictsUseServer()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("align_with_sheets_button"),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Aligner avec Google Sheets",
                                color = EmeraldSuccess,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                        Text(
                            text = "• Renommer : garde vos bons différents avec un nouveau N° unique.\n• Aligner : remplace/nettoie les doublons avec la version Google Sheets.\n• Corbeille : retire seulement la copie locale (Sheets intact).",
                            fontSize = 10.sp,
                            color = TextSecondary,
                            lineHeight = 14.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSyncDetailsDialog = false
                        viewModel.syncGoogleSheetsNow(silent = false)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("retry_sync_dialog_button")
                ) {
                    Text("Réessayer l'envoi")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showSyncDetailsDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Fermer", color = TextPrimary)
                }
            }
        )
    }

    // ---------- Dialogues Groupes de Livraison (si activé sur Google Sheets) ----------
    if ((canCreateGroup || deliveryGroups.isNotEmpty()) && showGroupsListDialog) {
        DeliveryGroupsListDialog(
            groups = deliveryGroups,
            allVouchers = rawVouchers,
            onSelectGroup = { group ->
                showGroupsListDialog = false
                viewModel.openDeliveryGroup(group.id)
            },
            onCreateNewGroup = {
                showGroupsListDialog = false
                preselectedForGroup = emptyList()
                showCreateGroupDialog = true
            },
            onDeleteGroup = { group -> viewModel.deleteDeliveryGroup(group.id) },
            onDismiss = { showGroupsListDialog = false },
            canCreateGroup = canCreateGroup,
            currentUserId = currentSession?.userId.orEmpty(),
            canSendGroup = canSendGroup,
            eligibleAccounts = groupEligibleAccounts,
            isLoadingEligibleAccounts = isLoadingEligibleAccounts,
            eligibleAccountsError = groupEligibleAccountsError,
            onLoadEligibleAccounts = { viewModel.loadGroupEligibleAccounts() },
            onSendGroupToAccount = { group, target -> viewModel.sendDeliveryGroupToAccount(group, target) }
        )
    }

    if (canCreateGroup && showCreateGroupDialog) {
        CreateDeliveryGroupDialog(
            preselectedVouchers = preselectedForGroup,
            allVouchers = rawVouchers,
            onConfirm = { name, picked ->
                showCreateGroupDialog = false
                viewModel.createDeliveryGroup(name = name, vouchers = picked) { created ->
                    viewModel.openDeliveryGroup(created.id)
                }
            },
            onDismiss = { showCreateGroupDialog = false }
        )
    }

    val activeGroup = remember(activeDeliveryGroupId, deliveryGroups) {
        activeDeliveryGroupId?.let { id -> deliveryGroups.firstOrNull { it.id == id } }
    }
    if (activeGroup != null) {
        DeliveryGroupDetailDialog(
            group = activeGroup,
            allVouchers = rawVouchers,
            canViewAmounts = { viewModel.canViewVoucherAmounts(it) },
            onBack = { viewModel.closeDeliveryGroup() },
            onMarkDelivered = { voucher -> viewModel.updateVoucherStatus(voucher, "LIVRE") },
            onRestorePending = { voucher -> viewModel.updateVoucherStatus(voucher, "ARRIVE_AGENCE") },
            onOpenVoucherReceipt = { voucher ->
                viewModel.activeVoucher.value = voucher
                viewModel.showReceiptDialog.value = true
            },
            onAddVouchers = { picked -> viewModel.addVouchersToGroup(activeGroup.id, picked) },
            onRemoveVoucher = { voucher -> viewModel.removeVoucherFromGroup(activeGroup.id, voucher) },
            onRenameGroup = { newName -> viewModel.renameDeliveryGroup(activeGroup.id, newName) },
            onDeleteGroup = { viewModel.deleteDeliveryGroup(activeGroup.id) },
            currentUserId = currentSession?.userId.orEmpty(),
            canSendGroup = canSendGroup,
            eligibleAccounts = groupEligibleAccounts,
            isLoadingEligibleAccounts = isLoadingEligibleAccounts,
            eligibleAccountsError = groupEligibleAccountsError,
            onLoadEligibleAccounts = { viewModel.loadGroupEligibleAccounts() },
            onSendGroupToAccount = { target -> viewModel.sendDeliveryGroupToAccount(activeGroup, target) }
        )
    }
}

@Composable
private fun StatusDialog(
    currentStatus: String,
    title: String = "Mettre à jour le Statut",
    subtitle: String = "Cette action met à jour le statut du bon et de tous ses colis/bagages.",
    showPaymentSection: Boolean = false,
    showPaymentAmounts: Boolean = true,
    currentPaymentStatus: String = "NON_PAYE",
    currentAdvanceAmount: Double = 0.0,
    totalPrice: Double = 0.0,
    currencyCode: String = "EUR",
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onSaveCombined: ((newStatus: String, newPaymentStatus: String, newAdvanceAmount: Double) -> Unit)? = null,
    onOpenPickupCin: ((pendingPaymentStatus: String, pendingAdvanceAmount: Double) -> Unit)? = null
) {
    val isCombinedMode = onSaveCombined != null
    var selectedStatus by remember(currentStatus) { mutableStateOf(currentStatus) }
    var selectedPayStatus by remember(currentPaymentStatus) {
        mutableStateOf(
            when (currentPaymentStatus.uppercase()) {
                "PAYE" -> "PAYE"
                "AVANCE" -> "AVANCE"
                else -> "NON_PAYE"
            }
        )
    }
    var advanceInput by remember(currentAdvanceAmount, currentPaymentStatus) {
        mutableStateOf(
            if (currentAdvanceAmount > 0.0 && currentPaymentStatus.equals("AVANCE", ignoreCase = true)) {
                if (currentAdvanceAmount % 1.0 == 0.0) currentAdvanceAmount.toInt().toString()
                else currentAdvanceAmount.toString()
            } else ""
        )
    }

    val options = listOf(
        Triple("EN_ATTENTE", "En attente (au guichet de départ)", AmberWarning),
        Triple("EN_TRANSIT", "En transit (chargé dans le véhicule)", SafetyOrange),
        Triple("ARRIVE_AGENCE", "Arrivé en agence de destination", Color(0xFF38BDF8)),
        Triple("LIVRE", "Livré au client destinataire", EmeraldSuccess),
        Triple("ANNULE", "Annulé", RoseDanger)
    )

    val parsedAdvance = advanceInput
        .replace(" ", "")
        .replace("\u00A0", "")
        .replace("\u202F", "")
        .replace(",", ".")
        .trim()
        .toDoubleOrNull()
        ?.takeIf { it.isFinite() } ?: 0.0
    val clampedAdvance = parsedAdvance.coerceIn(0.0, totalPrice.coerceAtLeast(0.0))
    val computedRemaining = Voucher.roundCurrency((totalPrice - clampedAdvance).coerceAtLeast(0.0)).let {
        if (it <= Voucher.MONEY_EPSILON) 0.0 else it
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .widthIn(max = 480.dp)
                .clip(RoundedCornerShape(16.dp)),
            color = ObsidianCard,
            border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface))
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = ObsidianSurface)
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "STATUT D'ACHEMINEMENT",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))

                options.forEach { (statusKey, statusDesc, color) ->
                    val isSelected = selectedStatus == statusKey
                    Surface(
                        onClick = {
                            if (isCombinedMode) {
                                selectedStatus = statusKey
                            } else {
                                onSelect(statusKey)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) color.copy(alpha = 0.16f) else ObsidianDarkest,
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) color else ObsidianSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .testTag("status_option_${statusKey.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    if (isCombinedMode) selectedStatus = statusKey else onSelect(statusKey)
                                }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(
                                    text = statusKey.replace("_", " "),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (isSelected) color else TextPrimary
                                )
                                Text(text = statusDesc, fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                }

                if (showPaymentSection && isCombinedMode) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = ObsidianSurface)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Payments,
                                contentDescription = null,
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "STATUT DE PAIEMENT",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextSecondary
                            )
                        }
                        if (showPaymentAmounts) {
                            Text(
                                text = "Total : ${com.example.util.Formatters.formatCurrency(totalPrice, currencyCode)}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            Triple("PAYE", "Payé", EmeraldSuccess),
                            Triple("AVANCE", "Avance", AmberWarning),
                            Triple("NON_PAYE", "Non payé", RoseDanger)
                        ).forEach { (payKey, payLabel, payColor) ->
                            val isActive = selectedPayStatus == payKey
                            Surface(
                                onClick = { selectedPayStatus = payKey },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isActive) payColor.copy(alpha = 0.2f) else ObsidianDarkest,
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) payColor else ObsidianSurface
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("status_dialog_payment_${payKey.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                    Text(
                                        text = payLabel,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isActive) payColor else TextPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    if (selectedPayStatus == "AVANCE" && showPaymentAmounts) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = advanceInput,
                            onValueChange = { advanceInput = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                            label = { Text("Montant de l'avance ($currencyCode)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AmberWarning,
                                focusedLabelColor = AmberWarning,
                                cursorColor = AmberWarning,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("status_dialog_advance_input")
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Reste à payer : ${com.example.util.Formatters.formatCurrency(computedRemaining, currencyCode)}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (computedRemaining > Voucher.MONEY_EPSILON) RoseDanger else EmeraldSuccess
                        )
                    }
                }

                if (isCombinedMode && Voucher.normalizeStatus(selectedStatus) == "LIVRE" && onOpenPickupCin != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onOpenPickupCin(selectedPayStatus, clampedAdvance) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("status_dialog_add_cin_optional_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Badge,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Ajouter N° CIN (facultatif)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = EmeraldSuccess
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (isCombinedMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Annuler", color = TextPrimary)
                        }
                        Button(
                            onClick = {
                                val effectiveAdv = when (selectedPayStatus) {
                                    "PAYE" -> totalPrice
                                    "AVANCE" -> clampedAdvance
                                    else -> 0.0
                                }
                                onSaveCombined?.invoke(selectedStatus, selectedPayStatus, effectiveAdv)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = 48.dp)
                                .testTag("status_dialog_save_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Enregistrer", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Annuler", color = TextPrimary)
                    }
                }
            }
        }
    }
}
