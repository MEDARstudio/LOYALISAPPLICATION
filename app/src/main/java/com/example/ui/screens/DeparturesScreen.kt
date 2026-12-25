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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import java.util.Locale

private fun formatWeightKg(kg: Double): String {
    return if (kg % 1.0 == 0.0) "${kg.toInt()} kg" else String.format(Locale.US, "%.1f kg", kg)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeparturesScreen(
    viewModel: VoucherViewModel,
    modifier: Modifier = Modifier
) {
    val departures by viewModel.departureGroups.collectAsState()
    val allVouchers by viewModel.rawVouchers.collectAsState()
    val currentSession by viewModel.currentSession.collectAsState()
    val isRegularUser = currentSession?.isRegularUser == true
    val canDeleteDeparture = currentSession?.isAdmin == true || currentSession?.isSuperUser == true

    var originFilter by remember { mutableStateOf("TOUS") } // TOUS | MAROC | FRANCE
    var showCreateDialog by remember { mutableStateOf(false) }
    var assignTargetDeparture by remember { mutableStateOf<DepartureGroup?>(null) }
    var closeConfirmDeparture by remember { mutableStateOf<DepartureGroup?>(null) }
    var deleteConfirmDeparture by remember { mutableStateOf<DepartureGroup?>(null) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    val filteredDepartures = remember(departures, originFilter) {
        when (originFilter) {
            DepartureGroup.ORIGIN_MAROC -> departures.filter { it.isMaroc }
            DepartureGroup.ORIGIN_FRANCE -> departures.filter { it.isFrance }
            else -> departures
        }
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
                            text = "Groupes de Départs",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = TextPrimary
                        )
                        Text(
                            text = "Placement auto par pays d'origine (Maroc / France)",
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
                onClick = { showCreateDialog = true },
                containerColor = SafetyOrange,
                contentColor = Color.White,
                modifier = Modifier.testTag("create_departure_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Nouveau départ")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Filtre pays d'origine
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
                        val physicalStats = remember(assignedVouchers) { DepartureStats.compute(assignedVouchers) }
                        val financialStats = remember(financialScopeVouchers) { DepartureStats.compute(financialScopeVouchers) }
                        val isExpanded = expandedId == dep.id

                        DepartureCard(
                            departure = dep,
                            assignedVouchers = assignedVouchers,
                            physicalStats = physicalStats,
                            financialStats = financialStats,
                            isPersonalFinancialOnly = isRegularUser,
                            canDelete = canDeleteDeparture,
                            isExpanded = isExpanded,
                            onToggleExpand = {
                                expandedId = if (isExpanded) null else dep.id
                            },
                            onAssignOldVouchers = { assignTargetDeparture = dep },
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

    if (showCreateDialog) {
        CreateDepartureDialog(
            onConfirm = { origin ->
                viewModel.createDepartureGroup(originCountry = origin)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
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

    if (closeConfirmDeparture != null) {
        val dep = closeConfirmDeparture!!
        val assigned = remember(dep, allVouchers) { dep.resolveVouchers(allVouchers) }
        val startIso = dep.earliestStartDate(assigned)
        val endIso = DepartureGroup.todayIso()
        val futureName = DepartureGroup.buildDepartureName(dep.originCountry, startIso, endIso, isOpen = false)
        val transitionCount = assigned.count {
            !it.status.equals("LIVRE", ignoreCase = true) &&
                !it.status.equals("ANNULE", ignoreCase = true) &&
                !it.status.equals("EN_TRANSIT", ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { closeConfirmDeparture = null },
            containerColor = ObsidianCard,
            title = {
                Text("Clôturer ce départ ?", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Le groupe va être renommé automatiquement en :",
                        fontSize = 12.5.sp,
                        color = TextSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = FranceBlue.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, FranceBlue.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = futureName,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = FranceBlue,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    Text(
                        text = "$transitionCount bon(s) non livré(s) passeront automatiquement au statut EN TRANSIT.",
                        fontSize = 12.sp,
                        color = TextPrimary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.finalizeDepartureGroup(dep.id)
                        closeConfirmDeparture = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FranceBlue),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_finalize_departure_btn")
                ) {
                    Text("Chargé / En transit", fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { closeConfirmDeparture = null }) {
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
    isPersonalFinancialOnly: Boolean,
    canDelete: Boolean,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onAssignOldVouchers: () -> Unit,
    onFinalize: () -> Unit,
    onReopen: () -> Unit,
    onDelete: () -> Unit,
    onRemoveVoucher: (Voucher) -> Unit
) {
    val originAccent = if (departure.isFrance) FranceBlue else EmeraldSuccess
    val statusColor = if (departure.isOpen) AmberWarning else FranceBlue
    val displayTitle = departure.computeDisplayName(assignedVouchers)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("departure_card_${departure.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        border = BorderStroke(1.dp, if (departure.isOpen) originAccent.copy(alpha = 0.55f) else ObsidianSurface)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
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
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = if (departure.isOpen) "OUVERT (auto)" else "CHARGÉ / EN TRANSIT",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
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
                }
                if (canDelete) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Supprimer le départ", tint = RoseDanger, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Stats grille
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianElevated)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isPersonalFinancialOnly) {
                    Text(
                        text = "Finances affichées : vos bons personnels uniquement",
                        fontSize = 10.sp,
                        color = TextSecondary
                    )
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
                        "Livrés / Transit",
                        "${physicalStats.deliveredCount} / ${physicalStats.inTransitCount}",
                        TextPrimary,
                        Modifier.weight(1f)
                    )
                }
            }

            // Actions principales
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
                    Text("Anciens bons", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = originAccent, maxLines = 1)
                }

                if (departure.isOpen) {
                    Button(
                        onClick = onFinalize,
                        colors = ButtonDefaults.buttonColors(containerColor = FranceBlue),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.25f).heightIn(min = 48.dp).testTag("departure_finalize_btn_${departure.id}")
                    ) {
                        Icon(Icons.Default.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Chargé / En transit", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                    }
                } else {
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

            // Toggle liste des bons inclus
            Surface(
                onClick = onToggleExpand,
                shape = RoundedCornerShape(10.dp),
                color = ObsidianDarkest,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isExpanded) "Masquer les bons (${assignedVouchers.size})" else "Voir les bons du départ (${assignedVouchers.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Icon(
                        if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = TextSecondary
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
                        assignedVouchers.forEach { v ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ObsidianElevated)
                                    .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "#${v.trackingNumber}",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = SafetyOrange
                                        )
                                        Text(
                                            text = v.status,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when (v.status) {
                                                "LIVRE" -> EmeraldSuccess
                                                "EN_TRANSIT" -> FranceBlue
                                                else -> AmberWarning
                                            }
                                        )
                                    }
                                    Text(
                                        text = "${v.departureCity} → ${v.destinationCity} • ${v.totalColis} colis • ${v.date}",
                                        fontSize = 11.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onRemoveVoucher(v) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Retirer du départ", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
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
        val opens = departures.filter { it.isOpen }
        if (opens.isNotEmpty()) opens else departures.take(2)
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
                val physStats = remember(assigned) { DepartureStats.compute(assigned) }
                val finStats = remember(finScope) { DepartureStats.compute(finScope) }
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
                                    .background(if (dep.isOpen) AmberWarning else FranceBlue)
                            )
                        }
                        Text(
                            text = "${physStats.voucherCount} bon(s) • ${physStats.totalPackages} colis • ${formatWeightKg(physStats.totalWeightKg)}",
                            fontSize = 10.5.sp,
                            color = TextSecondary,
                            maxLines = 1
                        )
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

@Composable
private fun CreateDepartureDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedOrigin by remember { mutableStateOf(DepartureGroup.ORIGIN_MAROC) }
    val previewName = DepartureGroup.buildDepartureName(
        originCountry = selectedOrigin,
        startIso = DepartureGroup.todayIso(),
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
                    text = "Choisissez le pays de départ. Les prochains bons créés depuis ce pays seront classés automatiquement ici.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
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
                onClick = { onConfirm(selectedOrigin) },
                colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_create_departure_btn")
            ) {
                Text("Créer le départ", fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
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
                        Text("Ajouter anciens bons (${departure.originLabel})", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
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
