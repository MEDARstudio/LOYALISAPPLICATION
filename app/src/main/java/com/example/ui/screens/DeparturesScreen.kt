package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DepartureGroup
import com.example.data.model.DepartureStats
import com.example.data.model.Voucher
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.FranceBlue
import com.example.ui.theme.NationalPurple
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.VoucherViewModel
import com.example.util.Formatters
import java.util.Calendar
import java.util.Locale

private fun formatWeightKg(kg: Double): String {
    return if (kg % 1.0 == 0.0) "${kg.toInt()} kg" else String.format(Locale.US, "%.1f kg", kg)
}

private fun showIsoDatePicker(
    context: Context,
    initialIso: String,
    onPicked: (String) -> Unit
) {
    val cal = Calendar.getInstance()
    val parts = initialIso.trim().split("-")
    if (parts.size == 3) {
        val y = parts[0].toIntOrNull()
        val m = parts[1].toIntOrNull()
        val d = parts[2].toIntOrNull()
        if (y != null && m != null && d != null && m in 1..12 && d in 1..31) {
            cal.set(y, m - 1, d)
        }
    }
    DatePickerDialog(
        context,
        { _, year, month, dayOfMonth ->
            val iso = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth)
            onPicked(iso)
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH)
    ).show()
}

@Composable
private fun DepartureDateField(
    label: String,
    isoDate: String,
    accentColor: Color = SafetyOrange,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = ObsidianElevated,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 10.sp,
                    color = TextSecondary
                )
                Text(
                    text = DepartureGroup.formatDisplayDate(isoDate.ifBlank { DepartureGroup.todayIso() }),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
            Icon(
                imageVector = Icons.Default.DateRange,
                contentDescription = label,
                tint = accentColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeparturesScreen(
    viewModel: VoucherViewModel,
    modifier: Modifier = Modifier
) {
    val departures by viewModel.departureGroups.collectAsState()
    val allVouchers by viewModel.rawVouchers.collectAsState()
    val savedCarriers by viewModel.savedCarriers.collectAsState()
    val currentSession by viewModel.currentSession.collectAsState()
    val isRegularUser = currentSession?.isRegularUser == true
    val isMarocOnly = currentSession?.isMarocOnlyAgency == true
    val isAdmin = currentSession?.isAdmin == true
    val canDeleteDeparture = currentSession?.isAdmin == true || currentSession?.isSuperUser == true

    val carrierSuggestions = remember(savedCarriers, allVouchers) {
        val seen = LinkedHashSet<String>()
        savedCarriers.forEach { c ->
            val n = c.name.trim()
            if (n.isNotBlank()) seen.add(n)
        }
        allVouchers.forEach { v ->
            val n = v.externalCarrierName.trim()
            if (v.isExternalTransport && n.isNotBlank()) seen.add(n)
        }
        if (seen.none { it.equals(DepartureGroup.DEFAULT_FRANCE_CARRIER, ignoreCase = true) }) {
            seen.add(DepartureGroup.DEFAULT_FRANCE_CARRIER)
        }
        seen.toList().sortedBy { it.lowercase(Locale.FRANCE) }
    }

    var activeSection by remember { mutableStateOf("DEPARTS") } // DEPARTS | TRANSFERTS
    var showCreateTransferDialog by remember { mutableStateOf(false) }
    val nationalTransfers by viewModel.nationalTransfers.collectAsState()

    var originFilter by remember { mutableStateOf("TOUS") } // TOUS | MAROC | FRANCE
    var showCreateDialog by remember { mutableStateOf(false) }
    var assignTargetDeparture by remember { mutableStateOf<DepartureGroup?>(null) }
    var editDatesDeparture by remember { mutableStateOf<DepartureGroup?>(null) }
    var editStatsDeparture by remember { mutableStateOf<DepartureGroup?>(null) }
    var statusTargetDeparture by remember { mutableStateOf<DepartureGroup?>(null) }
    var closeConfirmDeparture by remember { mutableStateOf<DepartureGroup?>(null) }
    var deleteConfirmDeparture by remember { mutableStateOf<DepartureGroup?>(null) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    val filteredDepartures = remember(departures, originFilter, isMarocOnly) {
        val scoped = if (isMarocOnly) departures.filter { it.isMaroc } else departures
        val filtered = when {
            isMarocOnly -> scoped
            originFilter == DepartureGroup.ORIGIN_MAROC -> scoped.filter { it.isMaroc }
            originFilter == DepartureGroup.ORIGIN_FRANCE -> scoped.filter { it.isFrance }
            else -> scoped
        }
        DepartureGroup.sortForApp(filtered)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianDarkest,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (activeSection == "TRANSFERTS") "Transferts Nationaux" else "Groupes de Départs",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = TextPrimary
                        )
                        Text(
                            text = if (activeSection == "TRANSFERTS") {
                                "Étape 2 • Siège vers villes éloignées (TRF-000001)"
                            } else {
                                "Placement auto par pays d'origine (Maroc / France)"
                            },
                            fontSize = 11.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianCard)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (activeSection == "TRANSFERTS") showCreateTransferDialog = true
                    else showCreateDialog = true
                },
                containerColor = if (activeSection == "TRANSFERTS") NationalPurple else SafetyOrange,
                contentColor = Color.White,
                modifier = Modifier.testTag(
                    if (activeSection == "TRANSFERTS") "create_transfer_fab" else "create_departure_fab"
                )
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = if (activeSection == "TRANSFERTS") "Nouveau transfert" else "Nouveau départ"
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Sélecteur Départs (Étape 1) | Transferts Nationaux (Étape 2)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ObsidianCard)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val depSelected = activeSection == "DEPARTS"
                Surface(
                    onClick = { activeSection = "DEPARTS" },
                    shape = RoundedCornerShape(10.dp),
                    color = if (depSelected) SafetyOrange else ObsidianDarkest,
                    border = BorderStroke(1.dp, if (depSelected) SafetyOrange else ObsidianSurface),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("section_tab_departures")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(
                            text = "Départs (${filteredDepartures.size})",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (depSelected) Color.White else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val trfSelected = activeSection == "TRANSFERTS"
                Surface(
                    onClick = { activeSection = "TRANSFERTS" },
                    shape = RoundedCornerShape(10.dp),
                    color = if (trfSelected) NationalPurple else ObsidianDarkest,
                    border = BorderStroke(1.dp, if (trfSelected) NationalPurple else ObsidianSurface),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("section_tab_transfers")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(
                            text = "Transferts (${nationalTransfers.size})",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (trfSelected) Color.White else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (activeSection == "TRANSFERTS") {
                TransfersContent(
                    viewModel = viewModel,
                    showCreateDialog = showCreateTransferDialog,
                    onDismissCreateDialog = { showCreateTransferDialog = false },
                    onOpenCreateDialog = { showCreateTransferDialog = true }
                )
            } else {
            // Filtre pays d'origine (masqué pour agence Maroc uniquement comme Sofiane / Casablanca)
            if (isMarocOnly) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianCard)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = EmeraldSuccess.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = "AGENCE MAROC • ${filteredDepartures.size} départ(s)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldSuccess,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianCard)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "TOUS" to "Tous (${departures.size})",
                        DepartureGroup.ORIGIN_MAROC to "Maroc (${departures.count { it.isMaroc }})",
                        DepartureGroup.ORIGIN_FRANCE to "France (${departures.count { it.isFrance }})"
                    ).forEach { (key, label) ->
                        val selected = originFilter == key
                        val chipColor = when (key) {
                            DepartureGroup.ORIGIN_FRANCE -> FranceBlue
                            DepartureGroup.ORIGIN_MAROC -> EmeraldSuccess
                            else -> SafetyOrange
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { originFilter = key },
                            label = { Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianDarkest,
                                labelColor = TextSecondary,
                                selectedContainerColor = chipColor,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("departure_filter_$key")
                        )
                    }
                }
            }

            if (filteredDepartures.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, ObsidianSurface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Default.LocalShipping,
                                contentDescription = null,
                                tint = SafetyOrange,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "Aucun groupe de départ",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = "Créez un départ Maroc ou France. Chaque nouveau bon sera automatiquement placé dans le départ ouvert correspondant à son pays.",
                                fontSize = 12.5.sp,
                                color = TextSecondary
                            )
                            Button(
                                onClick = { showCreateDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("empty_create_departure_btn")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Créer un nouveau départ", fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredDepartures, key = { it.id }) { dep ->
                        val assignedVouchers = remember(dep, allVouchers) { dep.resolveVouchers(allVouchers) }
                        val financialScopeVouchers = remember(assignedVouchers, isRegularUser, currentSession) {
                            if (isRegularUser) assignedVouchers.filter { it.isAttributedTo(currentSession) }
                            else assignedVouchers
                        }
                        val computedPhysicalStats = remember(assignedVouchers) { DepartureStats.compute(assignedVouchers) }
                        val computedFinancialStats = remember(financialScopeVouchers) { DepartureStats.compute(financialScopeVouchers) }
                        val physicalStats = remember(dep, computedPhysicalStats) {
                            dep.applyStatsOverride(computedPhysicalStats)
                        }
                        val financialStats = remember(dep, computedFinancialStats, isRegularUser) {
                            if (isRegularUser) computedFinancialStats else dep.applyStatsOverride(computedFinancialStats)
                        }
                        val isExpanded = expandedId == dep.id

                        DepartureCard(
                            departure = dep,
                            assignedVouchers = assignedVouchers,
                            physicalStats = physicalStats,
                            financialStats = financialStats,
                            hideStats = isRegularUser,
                            isAdmin = isAdmin,
                            canDelete = canDeleteDeparture,
                            isExpanded = isExpanded,
                            onToggleExpand = {
                                expandedId = if (isExpanded) null else dep.id
                            },
                            onAssignOldVouchers = { assignTargetDeparture = dep },
                            onEditDates = { editDatesDeparture = dep },
                            onEditStats = { editStatsDeparture = dep },
                            onChangeStatus = { statusTargetDeparture = dep },
                            onFinalize = { closeConfirmDeparture = dep },
                            onReopen = { viewModel.reopenDepartureGroup(dep.id) },
                            onDelete = { deleteConfirmDeparture = dep },
                            onRemoveVoucher = { v -> viewModel.removeVoucherFromDeparture(dep.id, v) }
                        )
                    }
                }
            }
            }
        }
    }

    if (showCreateDialog) {
        CreateDepartureDialog(
            lockToMaroc = isMarocOnly,
            onConfirm = { origin, startDate ->
                viewModel.createDepartureGroup(originCountry = origin, startDate = startDate)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    if (editDatesDeparture != null) {
        val dep = editDatesDeparture!!
        val assigned = remember(dep, allVouchers) { dep.resolveVouchers(allVouchers) }
        EditDepartureDatesDialog(
            departure = dep,
            assignedVouchers = assigned,
            onConfirm = { newStart, newEnd ->
                viewModel.updateDepartureDates(
                    departureId = dep.id,
                    startDate = newStart,
                    endDate = if (dep.isOpen) null else newEnd
                )
                editDatesDeparture = null
            },
            onDismiss = { editDatesDeparture = null }
        )
    }

    if (editStatsDeparture != null && isAdmin) {
        val dep = editStatsDeparture!!
        val assigned = remember(dep, allVouchers) { dep.resolveVouchers(allVouchers) }
        val computedStats = remember(assigned) { DepartureStats.compute(assigned) }
        EditDepartureStatsDialog(
            departure = dep,
            computedStats = computedStats,
            onSave = { overrideStats, carrierName, carrierTotalEur, carrierPaidEur ->
                viewModel.updateDepartureStatsOverride(
                    departureId = dep.id,
                    overrideStats = overrideStats,
                    carrierName = carrierName,
                    carrierTotalEur = carrierTotalEur,
                    carrierPaidEur = carrierPaidEur
                )
                editStatsDeparture = null
            },
            onDismiss = { editStatsDeparture = null }
        )
    }

    if (assignTargetDeparture != null) {
        val dep = assignTargetDeparture!!
        val candidates = remember(dep, allVouchers) {
            allVouchers
                .filter { dep.matchesOrigin(it) && !dep.containsVoucher(it) }
                .sortedByDescending { it.createdAt }
        }
        AssignVouchersToDepartureDialog(
            departure = dep,
            candidates = candidates,
            onConfirm = { picked ->
                viewModel.assignVouchersToDeparture(dep.id, picked)
                assignTargetDeparture = null
            },
            onDismiss = { assignTargetDeparture = null }
        )
    }

    if (statusTargetDeparture != null && isAdmin) {
        val dep = statusTargetDeparture!!
        val assigned = remember(dep, allVouchers) { dep.resolveVouchers(allVouchers) }
        val effectiveStatus = remember(dep, assigned) { dep.resolveEffectiveStatus(assigned) }
        DepartureStatusDialog(
            departure = dep,
            currentStatus = effectiveStatus,
            deliveredCount = assigned.count { Voucher.normalizeStatus(it.status) == "LIVRE" },
            totalCount = assigned.size,
            onSelectStatus = { chosen ->
                if (dep.isOpen && chosen == DepartureGroup.STATUS_IN_TRANSIT) {
                    statusTargetDeparture = null
                    closeConfirmDeparture = dep
                } else {
                    viewModel.updateDepartureStatus(dep.id, chosen)
                    statusTargetDeparture = null
                }
            },
            onDismiss = { statusTargetDeparture = null }
        )
    }

    if (closeConfirmDeparture != null) {
        val dep = closeConfirmDeparture!!
        val context = LocalContext.current
        val assigned = remember(dep, allVouchers) { dep.resolveVouchers(allVouchers) }
        val defaultStart = remember(dep.id, assigned) {
            if (dep.startDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) dep.startDate
            else dep.earliestStartDate(assigned)
        }
        var selectedStart by remember(dep.id) { mutableStateOf(defaultStart) }
        var selectedEnd by remember(dep.id) { mutableStateOf(DepartureGroup.todayIso()) }
        var selectedCarrier by remember(dep.id) { mutableStateOf("") }
        var carrierTotalText by remember(dep.id) {
            mutableStateOf(
                if (dep.carrierTotalEur > 0.0) String.format(Locale.US, "%.2f", dep.carrierTotalEur).removeSuffix(".00") else ""
            )
        }
        var carrierPaidText by remember(dep.id) {
            mutableStateOf(
                if (dep.carrierPaidEur > 0.0) String.format(Locale.US, "%.2f", dep.carrierPaidEur).removeSuffix(".00") else ""
            )
        }
        val parsedCarrierTotal = carrierTotalText
            .replace(" ", "").replace("\u00A0", "").replace("\u202F", "").replace(',', '.').trim()
            .toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val parsedCarrierPaid = carrierPaidText
            .replace(" ", "").replace("\u00A0", "").replace("\u202F", "").replace(',', '.').trim()
            .toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val computedCarrierRemaining = Voucher.roundCurrency((parsedCarrierTotal - parsedCarrierPaid).coerceAtLeast(0.0))
        val filteredCarriers = remember(carrierSuggestions, selectedCarrier) {
            val q = selectedCarrier.trim()
            if (q.isBlank()) carrierSuggestions
            else carrierSuggestions.filter { it.contains(q, ignoreCase = true) }
                .ifEmpty { carrierSuggestions }
        }
        val effectiveEnd = if (selectedEnd < selectedStart) selectedStart else selectedEnd
        val futureName = DepartureGroup.buildDepartureName(
            dep.originCountry,
            selectedStart,
            effectiveEnd,
            isOpen = false
        )
        val nonCancelledCount = assigned.count { Voucher.normalizeStatus(it.status) != "ANNULE" }
        val transitionCount = assigned.count {
            val ns = Voucher.normalizeStatus(it.status)
            ns != "LIVRE" && ns != "ANNULE" && ns != "EN_TRANSIT"
        }
        AlertDialog(
            onDismissRequest = { closeConfirmDeparture = null },
            containerColor = ObsidianCard,
            title = {
                Text("Clôturer ce départ ?", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Ajustez les dates et choisissez le transporteur avant la clôture :",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DepartureDateField(
                            label = "Début",
                            isoDate = selectedStart,
                            accentColor = EmeraldSuccess,
                            testTag = "finalize_start_date_field",
                            onClick = {
                                showIsoDatePicker(context, selectedStart) { picked ->
                                    selectedStart = picked
                                    if (selectedEnd < picked) selectedEnd = picked
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        DepartureDateField(
                            label = "Fin (départ)",
                            isoDate = effectiveEnd,
                            accentColor = FranceBlue,
                            testTag = "finalize_end_date_field",
                            onClick = {
                                showIsoDatePicker(context, effectiveEnd) { picked ->
                                    selectedEnd = if (picked < selectedStart) selectedStart else picked
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Sélection / saisie du transporteur externe
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = selectedCarrier,
                            onValueChange = { selectedCarrier = it },
                            label = { Text("Transporteur externe", fontSize = 12.sp) },
                            placeholder = { Text("Choisir ou saisir un nom...", fontSize = 12.sp, color = TextSecondary) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.LocalShipping,
                                    contentDescription = null,
                                    tint = EmeraldSuccess,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = {
                                if (selectedCarrier.isNotBlank()) {
                                    IconButton(onClick = { selectedCarrier = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Effacer", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmeraldSuccess,
                                unfocusedBorderColor = ObsidianSurface,
                                focusedLabelColor = EmeraldSuccess,
                                cursorColor = EmeraldSuccess,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("finalize_carrier_input")
                        )
                        if (filteredCarriers.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                filteredCarriers.forEach { name ->
                                    val isChosen = selectedCarrier.trim().equals(name, ignoreCase = true)
                                    FilterChip(
                                        selected = isChosen,
                                        onClick = { selectedCarrier = name },
                                        label = {
                                            Text(
                                                text = name,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = ObsidianElevated,
                                            labelColor = TextPrimary,
                                            selectedContainerColor = EmeraldSuccess.copy(alpha = 0.24f),
                                            selectedLabelColor = EmeraldSuccess
                                        ),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isChosen) EmeraldSuccess else ObsidianSurface
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("finalize_carrier_chip_${name.lowercase(Locale.US).replace(" ", "_")}")
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (selectedCarrier.isNotBlank()) {
                                "Tous les $nonCancelledCount bon(s) actifs de ce départ seront marqués en transport externe avec « ${selectedCarrier.trim()} »."
                            } else {
                                "Vide par défaut : choisissez ou saisissez le transporteur pour l'appliquer automatiquement à tous les bons du départ."
                            },
                            fontSize = 11.sp,
                            color = if (selectedCarrier.isNotBlank()) EmeraldSuccess else TextSecondary
                        )
                    }

                    // Prix convenu avec le transporteur + paiement + reste à payer
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Règlement transporteur (€)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = carrierTotalText,
                                onValueChange = { raw ->
                                    carrierTotalText = raw.filter { it.isDigit() || it == '.' || it == ',' }
                                },
                                label = { Text("Prix convenu (€)", fontSize = 11.sp) },
                                placeholder = { Text("0.00", fontSize = 12.sp, color = TextSecondary) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = FranceBlue,
                                    unfocusedBorderColor = ObsidianSurface,
                                    focusedLabelColor = FranceBlue,
                                    cursorColor = FranceBlue,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("finalize_carrier_total_input")
                            )
                            OutlinedTextField(
                                value = carrierPaidText,
                                onValueChange = { raw ->
                                    carrierPaidText = raw.filter { it.isDigit() || it == '.' || it == ',' }
                                },
                                label = { Text("Payé (€)", fontSize = 11.sp) },
                                placeholder = { Text("0.00", fontSize = 12.sp, color = TextSecondary) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = EmeraldSuccess,
                                    unfocusedBorderColor = ObsidianSurface,
                                    focusedLabelColor = EmeraldSuccess,
                                    cursorColor = EmeraldSuccess,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("finalize_carrier_paid_input")
                            )
                        }
                        val hasAmounts = parsedCarrierTotal > 0.0 || parsedCarrierPaid > 0.0
                        val remColor = when {
                            hasAmounts && computedCarrierRemaining <= 0.0 -> EmeraldSuccess
                            computedCarrierRemaining > 0.0 -> AmberWarning
                            else -> TextSecondary
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = remColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, remColor.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth().testTag("finalize_carrier_remaining_box")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Reste à payer :",
                                    fontSize = 11.5.sp,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (hasAmounts && computedCarrierRemaining <= 0.0) {
                                        "Soldé (0,00 €)"
                                    } else {
                                        Formatters.formatEuro(computedCarrierRemaining)
                                    },
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = remColor
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = FranceBlue.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, FranceBlue.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text("Nouveau nom du groupe :", fontSize = 10.sp, color = TextSecondary)
                            Text(
                                text = futureName,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = FranceBlue
                            )
                        }
                    }
                    Text(
                        text = "$transitionCount bon(s) non livré(s) passeront automatiquement au statut EN TRANSIT. Ce groupe sera verrouillé (Admin uniquement) et un nouveau départ s'ouvrira automatiquement à la date du jour.",
                        fontSize = 12.sp,
                        color = TextPrimary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.finalizeDepartureGroup(
                            departureId = dep.id,
                            startDate = selectedStart,
                            endDate = effectiveEnd,
                            carrierName = selectedCarrier.trim(),
                            carrierTotalEur = parsedCarrierTotal,
                            carrierPaidEur = parsedCarrierPaid
                        )
                        closeConfirmDeparture = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FranceBlue),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_finalize_departure_btn")
                ) {
                    Text("Chargé / En transit", fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { closeConfirmDeparture = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Annuler", color = TextSecondary)
                }
            }
        )
    }

    if (deleteConfirmDeparture != null) {
        val dep = deleteConfirmDeparture!!
        AlertDialog(
            onDismissRequest = { deleteConfirmDeparture = null },
            containerColor = ObsidianCard,
            title = { Text("Supprimer ce départ ?", color = RoseDanger, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Le groupe « ${dep.computeDisplayName(dep.resolveVouchers(allVouchers))} » sera supprimé, mais tous les bons restent intacts.",
                    color = TextPrimary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteDepartureGroup(dep.id)
                        deleteConfirmDeparture = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseDanger)
                ) {
                    Text("Supprimer", fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmDeparture = null }) {
                    Text("Annuler", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun DepartureCard(
    departure: DepartureGroup,
    assignedVouchers: List<Voucher>,
    physicalStats: DepartureStats,
    financialStats: DepartureStats,
    hideStats: Boolean,
    isAdmin: Boolean,
    canDelete: Boolean,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onAssignOldVouchers: () -> Unit,
    onEditDates: () -> Unit,
    onEditStats: () -> Unit,
    onChangeStatus: () -> Unit,
    onFinalize: () -> Unit,
    onReopen: () -> Unit,
    onDelete: () -> Unit,
    onRemoveVoucher: (Voucher) -> Unit
) {
    val originAccent = if (departure.isFrance) FranceBlue else EmeraldSuccess
    val effectiveStatus = remember(departure, assignedVouchers) {
        departure.resolveEffectiveStatus(assignedVouchers)
    }
    val canEditThisDeparture = departure.isOpen || isAdmin
    val canDeleteThisDeparture = canDelete && canEditThisDeparture
    val totalCount = assignedVouchers.size
    val deliveredCount = remember(assignedVouchers) {
        assignedVouchers.count { Voucher.normalizeStatus(it.status) == "LIVRE" }
    }
    val undeliveredCount = (totalCount - deliveredCount).coerceAtLeast(0)
    val statusColor = departureStatusColor(effectiveStatus)
    val statusLabel = "${DepartureGroup.statusLabel(effectiveStatus)} ($deliveredCount / $totalCount)"
    val displayTitle = departure.computeDisplayName(assignedVouchers)
    var voucherSearch by remember(departure.id) { mutableStateOf("") }
    val displayedVouchers = remember(assignedVouchers, voucherSearch) {
        if (voucherSearch.isBlank()) assignedVouchers
        else assignedVouchers.filter {
            it.trackingNumber.contains(voucherSearch, ignoreCase = true) ||
                it.senderName.contains(voucherSearch, ignoreCase = true) ||
                it.recipientName.contains(voucherSearch, ignoreCase = true) ||
                it.destinationCity.contains(voucherSearch, ignoreCase = true)
        }
    }
    val undeliveredVouchers = remember(displayedVouchers) {
        displayedVouchers.filterNot { Voucher.normalizeStatus(it.status) == "LIVRE" }
    }
    val deliveredVouchers = remember(displayedVouchers) {
        displayedVouchers.filter { Voucher.normalizeStatus(it.status) == "LIVRE" }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("departure_card_${departure.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        border = BorderStroke(
            1.dp,
            when {
                departure.isOpen -> AmberWarning.copy(alpha = 0.65f)
                effectiveStatus == DepartureGroup.STATUS_DELIVERED -> EmeraldSuccess.copy(alpha = 0.45f)
                effectiveStatus == DepartureGroup.STATUS_ARRIVED -> SafetyOrange.copy(alpha = 0.45f)
                effectiveStatus == DepartureGroup.STATUS_CANCELLED -> RoseDanger.copy(alpha = 0.45f)
                else -> ObsidianSurface
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = originAccent.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, originAccent.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = departure.originLabel.uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = originAccent,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = statusColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f)),
                            modifier = Modifier.testTag("departure_status_badge_${departure.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (!departure.isOpen && !isAdmin) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "Verrouillé",
                                        tint = statusColor,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                                Text(
                                    text = statusLabel,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = statusColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Text(
                        text = displayTitle,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Text(
                        text = "${physicalStats.voucherCount} bon(s) • ${physicalStats.totalPackages} colis • ${formatWeightKg(physicalStats.totalWeightKg)}",
                        fontSize = 11.5.sp,
                        color = TextSecondary
                    )
                    if (departure.carrierName.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ObsidianElevated,
                            border = BorderStroke(1.dp, originAccent.copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("departure_carrier_badge_${departure.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LocalShipping,
                                    contentDescription = "Transporteur",
                                    tint = originAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Transporteur : ${departure.carrierName}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (departure.hasCarrierPaymentInfo) {
                        val rem = departure.carrierRemainingEur
                        val badgeColor = if (rem <= 0.0) EmeraldSuccess else AmberWarning
                        Text(
                            text = if (rem <= 0.0) {
                                "Transporteur soldé : ${Formatters.formatEuro(departure.carrierPaidEur)}"
                            } else {
                                "Payé : ${Formatters.formatEuro(departure.carrierPaidEur)} • Reste : ${Formatters.formatEuro(rem)}"
                            },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor
                        )
                    }
                }
                if (canEditThisDeparture) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isAdmin) {
                            IconButton(
                                onClick = onEditStats,
                                modifier = Modifier.testTag("departure_edit_stats_btn_${departure.id}")
                            ) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Modifier les chiffres du départ (Admin)",
                                    tint = SafetyOrange,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onEditDates,
                            modifier = Modifier.testTag("departure_edit_dates_btn_${departure.id}")
                        ) {
                            Icon(
                                Icons.Default.DateRange,
                                contentDescription = "Modifier les dates du départ",
                                tint = originAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (canDeleteThisDeparture) {
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("departure_delete_btn_${departure.id}")
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Supprimer le départ",
                                    tint = RoseDanger,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Stats grille (masquée pour le profil USER : accès simple aux regroupements et recherche)
            if (!hideStats) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianElevated)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (departure.hasStatsOverride) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = AmberWarning.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = "Chiffres modifiés (Admin)",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AmberWarning,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DepartureMetricBox("CA Total", Formatters.formatEuro(financialStats.totalRevenueEur), EmeraldSuccess, Modifier.weight(1f))
                        DepartureMetricBox("Encaissé", Formatters.formatEuro(financialStats.totalCollectedEur), FranceBlue, Modifier.weight(1f))
                        DepartureMetricBox("Reste", Formatters.formatEuro(financialStats.totalRemainingEur), AmberWarning, Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DepartureMetricBox("Sous-traitance", Formatters.formatEuro(financialStats.totalExternalCostEur), RoseDanger, Modifier.weight(1f))
                        DepartureMetricBox(
                            "Marge nette",
                            Formatters.formatEuro(financialStats.netMarginEur),
                            if (financialStats.netMarginEur >= 0) EmeraldSuccess else RoseDanger,
                            Modifier.weight(1f)
                        )
                        DepartureMetricBox(
                            "Livrés / Total",
                            "$deliveredCount / $totalCount",
                            EmeraldSuccess,
                            Modifier.weight(1f)
                        )
                    }
                }
            }

            // Actions principales (verrouillées pour non-Admin une fois le départ clôturé)
            if (canEditThisDeparture) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onAssignOldVouchers,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("departure_add_old_btn_${departure.id}")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = originAccent)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ajouter", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = originAccent, maxLines = 1)
                    }

                    if (departure.isOpen) {
                        Button(
                            onClick = onFinalize,
                            colors = ButtonDefaults.buttonColors(containerColor = FranceBlue),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1.3f).heightIn(min = 48.dp).testTag("departure_finalize_btn_${departure.id}")
                        ) {
                            Icon(Icons.Default.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Chargé / En transit", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                        }
                    } else if (isAdmin) {
                        OutlinedButton(
                            onClick = onChangeStatus,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.65f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("departure_change_status_btn_${departure.id}")
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp), tint = statusColor)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Statut", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = statusColor, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onReopen,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("departure_reopen_btn_${departure.id}")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp), tint = AmberWarning)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Réouvrir", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = AmberWarning, maxLines = 1)
                        }
                    }
                }
                if (isAdmin && departure.isOpen) {
                    OutlinedButton(
                        onClick = onChangeStatus,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("departure_change_status_btn_${departure.id}")
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp), tint = statusColor)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Changer le statut du départ", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = statusColor)
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianElevated,
                    border = BorderStroke(1.dp, ObsidianSurface),
                    modifier = Modifier.fillMaxWidth().testTag("departure_locked_banner_${departure.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Verrouillé",
                            tint = AmberWarning,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Départ clôturé et verrouillé • Modification réservée à l'Admin",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Bouton "Plus" pour voir les bons restants non livrés en haut et les bons livrés barrés en bas
            Surface(
                onClick = onToggleExpand,
                shape = RoundedCornerShape(10.dp),
                color = ObsidianDarkest,
                border = BorderStroke(1.dp, if (isExpanded) SafetyOrange.copy(alpha = 0.5f) else ObsidianSurface),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("departure_toggle_more_btn_${departure.id}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isExpanded) {
                            "Moins ($undeliveredCount restant(s) • $deliveredCount livré(s))"
                        } else {
                            "Plus ($undeliveredCount restant(s) • $deliveredCount/$totalCount livrés)"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isExpanded) SafetyOrange else TextPrimary
                    )
                    Icon(
                        if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) "Réduire" else "Plus",
                        tint = if (isExpanded) SafetyOrange else TextSecondary
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (assignedVouchers.isEmpty()) {
                        Text(
                            text = "Aucun bon dans ce départ pour le moment.",
                            fontSize = 12.sp,
                            color = TextSecondary,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        if (assignedVouchers.size > 3 || voucherSearch.isNotBlank()) {
                            OutlinedTextField(
                                value = voucherSearch,
                                onValueChange = { voucherSearch = it },
                                placeholder = { Text("Rechercher un bon dans ce départ...", fontSize = 11.5.sp, color = TextSecondary) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(17.dp)) },
                                trailingIcon = {
                                    if (voucherSearch.isNotBlank()) {
                                        IconButton(onClick = { voucherSearch = "" }) {
                                            Icon(Icons.Default.Clear, contentDescription = "Effacer", tint = TextSecondary, modifier = Modifier.size(17.dp))
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = ObsidianDarkest,
                                    unfocusedContainerColor = ObsidianDarkest,
                                    focusedBorderColor = SafetyOrange,
                                    unfocusedBorderColor = ObsidianSurface,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                )
                            )
                        }
                        if (displayedVouchers.isEmpty()) {
                            Text(
                                text = "Aucun bon trouvé pour « $voucherSearch ».",
                                fontSize = 12.sp,
                                color = TextSecondary,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        } else {
                            // 1. Bons restants non livrés en haut
                            if (undeliveredVouchers.isNotEmpty()) {
                                Text(
                                    text = "Restants non livrés (${undeliveredVouchers.size})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AmberWarning,
                                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                                )
                                undeliveredVouchers.forEach { v ->
                                    DepartureVoucherRow(
                                        voucher = v,
                                        isDelivered = false,
                                        canRemove = canEditThisDeparture,
                                        onRemove = { onRemoveVoucher(v) }
                                    )
                                }
                            }
                            // 2. Bons livrés en bas avec trait barré
                            if (deliveredVouchers.isNotEmpty()) {
                                if (undeliveredVouchers.isNotEmpty()) {
                                    HorizontalDivider(
                                        color = ObsidianSurface,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = "Livrés (${deliveredVouchers.size})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldSuccess,
                                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                                )
                                deliveredVouchers.forEach { v ->
                                    DepartureVoucherRow(
                                        voucher = v,
                                        isDelivered = true,
                                        canRemove = canEditThisDeparture,
                                        onRemove = { onRemoveVoucher(v) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun departureStatusColor(status: String): Color {
    return when (DepartureGroup.normalizeStatus(status)) {
        DepartureGroup.STATUS_OPEN -> AmberWarning
        DepartureGroup.STATUS_ARRIVED -> SafetyOrange
        DepartureGroup.STATUS_DELIVERED -> EmeraldSuccess
        DepartureGroup.STATUS_CANCELLED -> RoseDanger
        else -> FranceBlue
    }
}

@Composable
private fun DepartureVoucherRow(
    voucher: Voucher,
    isDelivered: Boolean,
    canRemove: Boolean,
    onRemove: () -> Unit
) {
    val strike = if (isDelivered) TextDecoration.LineThrough else TextDecoration.None
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isDelivered) ObsidianElevated.copy(alpha = 0.55f) else ObsidianElevated)
            .alpha(if (isDelivered) 0.72f else 1f)
            .padding(start = 10.dp, end = if (canRemove) 2.dp else 10.dp, top = 6.dp, bottom = 6.dp)
            .testTag("departure_voucher_row_${voucher.trackingNumber}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isDelivered) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Livré",
                tint = EmeraldSuccess,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "#${voucher.trackingNumber}",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = if (isDelivered) EmeraldSuccess else SafetyOrange,
                    textDecoration = strike
                )
                Text(
                    text = Voucher.normalizeStatus(voucher.status),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = when (Voucher.normalizeStatus(voucher.status)) {
                        "LIVRE" -> EmeraldSuccess
                        "ARRIVE_AGENCE" -> Color(0xFF38BDF8)
                        "EN_TRANSIT" -> SafetyOrange
                        "ANNULE" -> RoseDanger
                        else -> AmberWarning
                    }
                )
            }
            Text(
                text = "${voucher.departureCity} → ${voucher.destinationCity} • ${voucher.totalColis} colis • ${voucher.date}",
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = strike
            )
        }
        if (canRemove) {
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Close, contentDescription = "Retirer du départ", tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun DepartureStatusDialog(
    departure: DepartureGroup,
    currentStatus: String,
    deliveredCount: Int,
    totalCount: Int,
    onSelectStatus: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember(departure.id, currentStatus) { mutableStateOf(currentStatus) }
    val options = listOf(
        DepartureGroup.STATUS_OPEN to "Ouvert (reçoit les nouveaux bons automatiquement)",
        DepartureGroup.STATUS_IN_TRANSIT to "Chargé / En transit (force EN_TRANSIT sur les bons du départ)",
        DepartureGroup.STATUS_ARRIVED to "Arrivé en agence (force ARRIVE_AGENCE sur les bons du départ)",
        DepartureGroup.STATUS_DELIVERED to "Livré (force LIVRÉ sur tous les bons non annulés du départ)",
        DepartureGroup.STATUS_CANCELLED to "Annulé (force ANNULÉ sur les bons du départ)"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        title = {
            Column {
                Text(
                    text = "Statut du groupe départ",
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
                Text(
                    text = "${departure.computeDisplayName()} • ($deliveredCount / $totalCount livrés)",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (code, description) ->
                    val color = departureStatusColor(code)
                    val isSelected = selected == code
                    Surface(
                        onClick = { selected = code },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) color.copy(alpha = 0.16f) else ObsidianElevated,
                        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) color else ObsidianSurface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("departure_status_option_$code")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selected = code },
                                colors = RadioButtonDefaults.colors(selectedColor = color, unselectedColor = TextSecondary)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = DepartureGroup.statusLabel(code),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isSelected) color else TextPrimary
                                )
                                Text(
                                    text = description,
                                    fontSize = 10.5.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelectStatus(selected) },
                colors = ButtonDefaults.buttonColors(containerColor = departureStatusColor(selected)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_departure_status_btn")
            ) {
                Text("Valider", fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Annuler", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun DepartureMetricBox(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ObsidianCard)
            .padding(horizontal = 7.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 9.5.sp,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Bandeau compact affiché en HAUT de l'onglet Bons pour suivre en un coup d'œil
 * les départs ouverts (Maroc / France) et leurs chiffres clés.
 */
@Composable
fun ActiveDeparturesBanner(
    departures: List<DepartureGroup>,
    allVouchers: List<Voucher>,
    isRegularUser: Boolean,
    session: com.example.data.remote.UserSession?,
    onOpenDeparturesTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val openDepartures = remember(departures) {
        val sorted = DepartureGroup.sortForApp(departures)
        val opens = sorted.filter { it.isOpen }
        if (opens.isNotEmpty()) opens else sorted.take(2)
    }
    if (openDepartures.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.LocalShipping, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(15.dp))
                Text(
                    text = if (departures.any { it.isOpen }) "Départ(s) en cours" else "Derniers départs",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
            Text(
                text = "Voir tout →",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = SafetyOrange,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onOpenDeparturesTab() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("banner_open_departures_btn")
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            openDepartures.forEach { dep ->
                val assigned = remember(dep, allVouchers) { dep.resolveVouchers(allVouchers) }
                val finScope = remember(assigned, isRegularUser, session) {
                    if (isRegularUser) assigned.filter { it.isAttributedTo(session) } else assigned
                }
                val computedPhys = remember(assigned) { DepartureStats.compute(assigned) }
                val computedFin = remember(finScope) { DepartureStats.compute(finScope) }
                val physStats = remember(dep, computedPhys) { dep.applyStatsOverride(computedPhys) }
                val finStats = remember(dep, computedFin, isRegularUser) {
                    if (isRegularUser) computedFin else dep.applyStatsOverride(computedFin)
                }
                val accent = if (dep.isFrance) FranceBlue else EmeraldSuccess

                Surface(
                    onClick = onOpenDeparturesTab,
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .width(248.dp)
                        .testTag("banner_departure_card_${dep.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val effectiveSt = dep.resolveEffectiveStatus(assigned)
                        val bannerDelivered = assigned.count { Voucher.normalizeStatus(it.status) == "LIVRE" }
                        val bannerTotal = assigned.size
                        val bannerStColor = departureStatusColor(effectiveSt)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dep.computeDisplayName(assigned),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(bannerStColor)
                            )
                        }
                        Text(
                            text = "${DepartureGroup.statusLabel(effectiveSt)} ($bannerDelivered / $bannerTotal)",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = bannerStColor,
                            maxLines = 1
                        )
                        Text(
                            text = "${physStats.voucherCount} bon(s) • ${physStats.totalPackages} colis • ${formatWeightKg(physStats.totalWeightKg)}",
                            fontSize = 10.5.sp,
                            color = TextSecondary,
                            maxLines = 1
                        )
                        if (dep.carrierName.isNotBlank()) {
                            Text(
                                text = "Transporteur : ${dep.carrierName}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (dep.hasCarrierPaymentInfo) {
                            val rem = dep.carrierRemainingEur
                            Text(
                                text = if (rem <= 0.0) {
                                    "Payé : ${Formatters.formatEuro(dep.carrierPaidEur)} (soldé)"
                                } else {
                                    "Payé : ${Formatters.formatEuro(dep.carrierPaidEur)} • Reste : ${Formatters.formatEuro(rem)}"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (rem <= 0.0) EmeraldSuccess else AmberWarning,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!isRegularUser) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "CA: ${Formatters.formatEuro(finStats.totalRevenueEur)}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldSuccess
                                )
                                Text(
                                    text = "ST: ${Formatters.formatEuro(finStats.totalExternalCostEur)}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = RoseDanger
                                )
                                Text(
                                    text = "Net: ${Formatters.formatEuro(finStats.netMarginEur)}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (finStats.netMarginEur >= 0) FranceBlue else RoseDanger
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateDepartureDialog(
    lockToMaroc: Boolean = false,
    onConfirm: (originCountry: String, startDate: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedOrigin by remember { mutableStateOf(DepartureGroup.ORIGIN_MAROC) }
    var startDate by remember { mutableStateOf(DepartureGroup.todayIso()) }
    val effectiveOrigin = if (lockToMaroc) DepartureGroup.ORIGIN_MAROC else selectedOrigin
    val previewName = DepartureGroup.buildDepartureName(
        originCountry = effectiveOrigin,
        startIso = startDate,
        endIso = "",
        isOpen = true
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        title = { Text("Nouveau groupe de départ", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (lockToMaroc) {
                        "Choisissez la date de début pour ce départ Maroc. Vos prochains bons seront classés automatiquement ici."
                    } else {
                        "Choisissez le pays de départ et la date de début. Les prochains bons créés depuis ce pays seront classés automatiquement ici."
                    },
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                if (!lockToMaroc) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            DepartureGroup.ORIGIN_MAROC to "MAROC",
                            DepartureGroup.ORIGIN_FRANCE to "FRANCE"
                        ).forEach { (origin, label) ->
                            val active = selectedOrigin == origin
                            val color = if (origin == DepartureGroup.ORIGIN_FRANCE) FranceBlue else EmeraldSuccess
                            Surface(
                                onClick = { selectedOrigin = origin },
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) color.copy(alpha = 0.2f) else ObsidianElevated,
                                border = BorderStroke(if (active) 2.dp else 1.dp, if (active) color else ObsidianSurface),
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("pick_departure_origin_$origin")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.5.sp,
                                        color = if (active) color else TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
                DepartureDateField(
                    label = "Date de début du départ",
                    isoDate = startDate,
                    accentColor = if (selectedOrigin == DepartureGroup.ORIGIN_FRANCE) FranceBlue else EmeraldSuccess,
                    testTag = "create_departure_start_date_field",
                    onClick = {
                        showIsoDatePicker(context, startDate) { picked ->
                            startDate = picked
                        }
                    }
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Nom automatique :", fontSize = 10.sp, color = TextSecondary)
                        Text(previewName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(effectiveOrigin, startDate) },
                colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_create_departure_btn")
            ) {
                Text("Créer le départ", fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Annuler", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun EditDepartureDatesDialog(
    departure: DepartureGroup,
    assignedVouchers: List<Voucher>,
    onConfirm: (startDate: String, endDate: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val initialStart = remember(departure.id, assignedVouchers) {
        if (departure.startDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) departure.startDate
        else departure.earliestStartDate(assignedVouchers)
    }
    var startDate by remember(departure.id) { mutableStateOf(initialStart) }
    var endDate by remember(departure.id) {
        mutableStateOf(
            if (departure.endDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) departure.endDate
            else DepartureGroup.todayIso()
        )
    }
    val effectiveEnd = if (endDate < startDate) startDate else endDate
    val previewName = DepartureGroup.buildDepartureName(
        originCountry = departure.originCountry,
        startIso = startDate,
        endIso = if (departure.isOpen) "" else effectiveEnd,
        isOpen = departure.isOpen
    )
    val accent = if (departure.isFrance) FranceBlue else EmeraldSuccess

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        title = {
            Text(
                text = "Gérer les dates du départ",
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (departure.isOpen) {
                        "Modifiez la date de début. La date de fin sera définie lors du passage en « Chargé / En transit »."
                    } else {
                        "Modifiez les dates de début et de fin de ce départ (${departure.originLabel})."
                    },
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                DepartureDateField(
                    label = "Date de début",
                    isoDate = startDate,
                    accentColor = accent,
                    testTag = "edit_departure_start_date_field",
                    onClick = {
                        showIsoDatePicker(context, startDate) { picked ->
                            startDate = picked
                            if (endDate < picked) endDate = picked
                        }
                    }
                )
                if (!departure.isOpen) {
                    DepartureDateField(
                        label = "Date de fin (départ / transit)",
                        isoDate = effectiveEnd,
                        accentColor = FranceBlue,
                        testTag = "edit_departure_end_date_field",
                        onClick = {
                            showIsoDatePicker(context, effectiveEnd) { picked ->
                                endDate = if (picked < startDate) startDate else picked
                            }
                        }
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Nouveau nom affiché :", fontSize = 10.sp, color = TextSecondary)
                        Text(previewName, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = accent)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(startDate, if (departure.isOpen) "" else effectiveEnd) },
                colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_edit_departure_dates_btn")
            ) {
                Text("Enregistrer", fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Annuler", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun AssignVouchersToDepartureDialog(
    departure: DepartureGroup,
    candidates: List<Voucher>,
    onConfirm: (List<Voucher>) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    var chosenIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val filtered = remember(candidates, search) {
        if (search.isBlank()) candidates
        else candidates.filter {
            it.trackingNumber.contains(search, ignoreCase = true) ||
                it.senderName.contains(search, ignoreCase = true) ||
                it.recipientName.contains(search, ignoreCase = true) ||
                it.destinationCity.contains(search, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 620.dp),
            shape = RoundedCornerShape(18.dp),
            color = ObsidianCard,
            border = BorderStroke(1.dp, ObsidianSurface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ajouter des bons (${departure.originLabel})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(departure.name, fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer", tint = TextSecondary)
                    }
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Rechercher N° suivi, ville ou client...", fontSize = 12.sp, color = TextSecondary) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (search.isNotBlank()) {
                            IconButton(onClick = { search = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Effacer", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SafetyOrange,
                        unfocusedBorderColor = ObsidianSurface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )

                if (filtered.isEmpty()) {
                    Text(
                        text = "Aucun autre bon ${departure.originLabel} disponible à ajouter.",
                        fontSize = 12.5.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.id }) { v ->
                            val checked = chosenIds.contains(v.id)
                            Surface(
                                onClick = { chosenIds = if (checked) chosenIds - v.id else chosenIds + v.id },
                                shape = RoundedCornerShape(10.dp),
                                color = if (checked) SafetyOrange.copy(alpha = 0.14f) else ObsidianElevated,
                                border = BorderStroke(1.dp, if (checked) SafetyOrange else ObsidianSurface),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            chosenIds = if (isChecked) chosenIds + v.id else chosenIds - v.id
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = SafetyOrange)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "#${v.trackingNumber}",
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = SafetyOrange
                                            )
                                            Text(v.date, fontSize = 10.5.sp, color = TextSecondary)
                                        }
                                        Text(
                                            text = "${v.departureCity} → ${v.destinationCity} • ${v.recipientName.ifBlank { v.senderName }} (${v.totalColis} colis)",
                                            fontSize = 11.sp,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Annuler", color = TextSecondary)
                    }
                    Button(
                        onClick = { onConfirm(candidates.filter { chosenIds.contains(it.id) }) },
                        enabled = chosenIds.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                        modifier = Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("confirm_assign_departure_vouchers_btn")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ajouter (${chosenIds.size})", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }
}
