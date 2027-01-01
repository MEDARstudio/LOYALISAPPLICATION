package com.example.ui.screens

import android.app.DatePickerDialog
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.NationalTransfer
import com.example.data.model.Voucher
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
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

@Composable
fun TransfersContent(
    viewModel: VoucherViewModel,
    showCreateDialog: Boolean,
    onDismissCreateDialog: () -> Unit,
    onOpenCreateDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val transfers by viewModel.nationalTransfers.collectAsState()
    val allVouchers by viewModel.rawVouchers.collectAsState()
    val savedCarriers by viewModel.savedCarriers.collectAsState()
    val allCities by viewModel.allCities.collectAsState()
    val currentSession by viewModel.currentSession.collectAsState()
    val isAdmin = currentSession?.isAdmin == true

    val carrierSuggestions = remember(savedCarriers, transfers, allVouchers) {
        val seen = LinkedHashSet<String>()
        savedCarriers.forEach { if (it.name.isNotBlank()) seen.add(it.name.trim()) }
        transfers.forEach { if (it.carrierName.isNotBlank()) seen.add(it.carrierName.trim()) }
        allVouchers.forEach { if (it.nationalCarrierName.isNotBlank()) seen.add(it.nationalCarrierName.trim()) }
        seen.toList().sortedBy { it.lowercase(Locale.FRANCE) }
    }

    val citySuggestions = remember(allCities, allVouchers) {
        val seen = LinkedHashSet<String>()
        allCities.forEach { if (it.name.isNotBlank()) seen.add(it.name.trim()) }
        Voucher.MOROCCAN_CITIES_PRESET.forEach { seen.add(it) }
        allVouchers.forEach { if (it.destinationCity.isNotBlank()) seen.add(it.destinationCity.trim()) }
        seen.toList().sortedBy { it.lowercase(Locale.FRANCE) }
    }

    var statusFilter by remember { mutableStateOf("TOUS") }
    var searchQuery by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var editingTransfer by remember { mutableStateOf<NationalTransfer?>(null) }
    var deleteTarget by remember { mutableStateOf<NationalTransfer?>(null) }

    val filteredTransfers = remember(transfers, statusFilter, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.FRANCE)
        val qTrackKey = if (q.any { it.isDigit() }) Voucher.trackingMatchKey(q) else ""
        transfers.filter { trf ->
            val matchStatus = statusFilter == "TOUS" || trf.normalizedStatus == statusFilter
            if (!matchStatus) return@filter false
            if (q.isBlank()) return@filter true
            trf.transferCode.lowercase(Locale.FRANCE).contains(q) ||
                trf.carrierName.lowercase(Locale.FRANCE).contains(q) ||
                trf.destinationCity.lowercase(Locale.FRANCE).contains(q) ||
                trf.notes.lowercase(Locale.FRANCE).contains(q) ||
                trf.trackingNumbers.any { trk ->
                    trk.lowercase(Locale.FRANCE).contains(q) ||
                        (qTrackKey.isNotBlank() && Voucher.trackingMatchKey(trk) == qTrackKey)
                }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Filtres de statut
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianCard)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "TOUS" to "Tous (${transfers.size})",
                NationalTransfer.STATUS_DRAFT to "Brouillons (${transfers.count { it.isDraft }})",
                NationalTransfer.STATUS_VALIDATED to "Validés (${transfers.count { it.isValidated }})",
                NationalTransfer.STATUS_ARCHIVED to "Archivés (${transfers.count { it.isArchived }})"
            ).forEach { (key, label) ->
                val selected = statusFilter == key
                val chipColor = when (key) {
                    NationalTransfer.STATUS_DRAFT -> AmberWarning
                    NationalTransfer.STATUS_VALIDATED -> EmeraldSuccess
                    NationalTransfer.STATUS_ARCHIVED -> NationalPurple
                    else -> SafetyOrange
                }
                FilterChip(
                    selected = selected,
                    onClick = { statusFilter = key },
                    label = { Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = ObsidianDarkest,
                        labelColor = TextSecondary,
                        selectedContainerColor = chipColor,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("transfer_filter_$key")
                )
            }
        }

        // Barre de recherche (TRF-XXXXXX, transporteur, destination, N° bon 6 chiffres)
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Rechercher TRF-000001, transporteur, ville ou bon (ex: 120)...", fontSize = 12.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Rechercher", tint = NationalPurple) },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Effacer", tint = TextSecondary)
                    }
                }
            },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = NationalPurple,
                unfocusedBorderColor = ObsidianSurface,
                focusedContainerColor = ObsidianCard,
                unfocusedContainerColor = ObsidianCard,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .testTag("transfers_search_input")
        )

        if (filteredTransfers.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, ObsidianSurface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocalShipping,
                            contentDescription = null,
                            tint = NationalPurple,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Aucun transfert national",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = TextPrimary
                        )
                        Text(
                            text = "Regroupez les bons arrivés au siège à réexpédier vers d'autres villes. Le total de colis et de poids est calculé automatiquement.",
                            fontSize = 12.5.sp,
                            color = TextSecondary
                        )
                        Button(
                            onClick = onOpenCreateDialog,
                            colors = ButtonDefaults.buttonColors(containerColor = NationalPurple),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("empty_create_transfer_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = Color.White)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Créer un transfert", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredTransfers, key = { it.id }) { transfer ->
                    val linkedVouchers = remember(transfer, allVouchers) { transfer.resolveVouchers(allVouchers) }
                    val canModify = isAdmin || !transfer.isLockedForNonAdmin
                    TransferCard(
                        transfer = transfer,
                        linkedVouchers = linkedVouchers,
                        canModify = canModify,
                        isAdmin = isAdmin,
                        isExpanded = expandedId == transfer.id,
                        onToggleExpand = {
                            expandedId = if (expandedId == transfer.id) null else transfer.id
                        },
                        onEdit = { editingTransfer = transfer },
                        onValidate = {
                            viewModel.saveOrValidateNationalTransfer(
                                existingId = transfer.id,
                                carrierName = transfer.carrierName,
                                destinationCity = transfer.destinationCity,
                                transferDate = transfer.transferDate,
                                totalCostEur = transfer.totalCostEur,
                                selectedVouchers = linkedVouchers,
                                notes = transfer.notes,
                                validate = true
                            )
                        },
                        onArchive = { viewModel.archiveNationalTransfer(transfer.id) },
                        onDelete = { deleteTarget = transfer }
                    )
                }
            }
        }
    }

    if (showCreateDialog || editingTransfer != null) {
        val target = editingTransfer
        TransferEditorDialog(
            existing = target,
            allVouchers = allVouchers,
            carrierSuggestions = carrierSuggestions,
            citySuggestions = citySuggestions,
            onDismiss = {
                editingTransfer = null
                onDismissCreateDialog()
            },
            onSave = { carrier, dest, dateIso, costEur, selected, notes, validate ->
                viewModel.saveOrValidateNationalTransfer(
                    existingId = target?.id,
                    carrierName = carrier,
                    destinationCity = dest,
                    transferDate = dateIso,
                    totalCostEur = costEur,
                    selectedVouchers = selected,
                    notes = notes,
                    validate = validate
                ) { ok ->
                    if (ok) {
                        editingTransfer = null
                        onDismissCreateDialog()
                    }
                }
            }
        )
    }

    if (deleteTarget != null) {
        val trf = deleteTarget!!
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = ObsidianCard,
            title = { Text("Supprimer ce transfert ?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Le transfert ${trf.displayCode} sera supprimé. Les bons clients resteront intacts (leurs infos de transport national seront retirées).",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteNationalTransfer(trf.id)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseDanger),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Supprimer", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { deleteTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Annuler", color = TextPrimary)
                }
            }
        )
    }
}

@Composable
private fun TransferCard(
    transfer: NationalTransfer,
    linkedVouchers: List<Voucher>,
    canModify: Boolean,
    isAdmin: Boolean,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onEdit: () -> Unit,
    onValidate: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    val badgeColor = when (transfer.normalizedStatus) {
        NationalTransfer.STATUS_VALIDATED -> EmeraldSuccess
        NationalTransfer.STATUS_ARCHIVED -> NationalPurple
        else -> AmberWarning
    }
    val displayCount = if (linkedVouchers.isNotEmpty()) linkedVouchers.size else transfer.voucherCount
    val displayColis = if (linkedVouchers.isNotEmpty()) linkedVouchers.sumOf { it.totalColis } else transfer.totalColis
    val displayWeight = if (linkedVouchers.isNotEmpty()) linkedVouchers.sumOf { it.totalWeightKg } else transfer.totalWeightKg

    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (transfer.isDraft) AmberWarning.copy(alpha = 0.5f) else ObsidianSurface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transfer_card_${transfer.displayCode}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = transfer.displayCode,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        color = if (transfer.isDraft) AmberWarning else NationalPurple
                    )
                    if (transfer.isLockedForNonAdmin) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Verrouillé",
                            tint = TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeColor.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = NationalTransfer.statusLabel(transfer.normalizedStatus),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = NationalTransfer.formatDisplayDate(transfer.transferDate),
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = transfer.carrierName.ifBlank { "Transporteur non défini" },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (transfer.destinationCity.isNotBlank()) {
                        Text(
                            text = "Destination : ${transfer.destinationCity}",
                            fontSize = 12.sp,
                            color = SafetyOrange,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    text = Formatters.formatEuro(transfer.totalCostEur),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    color = TextPrimary
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianDarkest)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TransferStatPill("Bons", "$displayCount")
                TransferStatPill("Colis", "$displayColis", SafetyOrange)
                TransferStatPill(
                    "Poids",
                    if (displayWeight % 1.0 == 0.0) "${displayWeight.toInt()} kg"
                    else String.format(Locale.US, "%.1f kg", displayWeight)
                )
            }

            if (transfer.notes.isNotBlank()) {
                Text(
                    text = "Note : ${transfer.notes}",
                    fontSize = 11.5.sp,
                    color = TextSecondary
                )
            }

            // Boutons d'actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = if (isExpanded) "Masquer bons" else "Voir bons ($displayCount)",
                        color = NationalPurple,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = NationalPurple,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (transfer.isDraft && linkedVouchers.isNotEmpty()) {
                        IconButton(onClick = onValidate, modifier = Modifier.testTag("validate_transfer_btn")) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Valider", tint = EmeraldSuccess)
                        }
                    }
                    if (isAdmin && transfer.isValidated) {
                        IconButton(onClick = onArchive, modifier = Modifier.testTag("archive_transfer_btn")) {
                            Icon(Icons.Default.Archive, contentDescription = "Archiver", tint = NationalPurple)
                        }
                    }
                    if (canModify) {
                        IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_transfer_btn")) {
                            Icon(Icons.Default.Edit, contentDescription = "Modifier", tint = SafetyOrange)
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_transfer_btn")) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Supprimer", tint = RoseDanger)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = ObsidianSurface)
                    if (linkedVouchers.isEmpty() && transfer.trackingNumbers.isEmpty()) {
                        Text("Aucun bon rattaché.", fontSize = 12.sp, color = TextSecondary)
                    } else if (linkedVouchers.isNotEmpty()) {
                        linkedVouchers.forEach { v ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ObsidianSurface.copy(alpha = 0.65f))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "#${v.trackingNumber} • ${v.recipientName}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${v.destinationCity} • ${v.totalColis} colis • ${v.totalWeightKg} kg",
                                        fontSize = 10.5.sp,
                                        color = TextSecondary
                                    )
                                }
                                if (v.nationalTransferCostEur > 0.0) {
                                    Text(
                                        text = Formatters.formatEuro(v.nationalTransferCostEur),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NationalPurple
                                    )
                                }
                            }
                        }
                    } else {
                        transfer.trackingNumbers.forEach { trk ->
                            Text(
                                text = "• Bon #$trk",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = TextPrimary
                            )
                        }
                    }
                    if (transfer.createdByName.isNotBlank()) {
                        Text(
                            text = "Créé par : ${transfer.createdByName}",
                            fontSize = 10.5.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferStatPill(label: String, value: String, valueColor: Color = TextPrimary) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.sp, color = TextSecondary)
        Text(value, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = valueColor)
    }
}

@Composable
private fun TransferEditorDialog(
    existing: NationalTransfer?,
    allVouchers: List<Voucher>,
    carrierSuggestions: List<String>,
    citySuggestions: List<String>,
    onDismiss: () -> Unit,
    onSave: (
        carrierName: String,
        destinationCity: String,
        dateIso: String,
        costEur: Double,
        selectedVouchers: List<Voucher>,
        notes: String,
        validate: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    var carrierName by remember { mutableStateOf(existing?.carrierName ?: "") }
    var destinationCity by remember { mutableStateOf(existing?.destinationCity ?: "") }
    var transferDate by remember { mutableStateOf(existing?.transferDate ?: NationalTransfer.todayIso()) }
    var totalCostText by remember {
        mutableStateOf(
            if ((existing?.totalCostEur ?: 0.0) > 0.0) existing!!.totalCostEur.toString() else ""
        )
    }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var voucherSearch by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val initialSelectedIds = remember(existing, allVouchers) {
        if (existing == null) emptySet()
        else existing.resolveVouchers(allVouchers).map { it.id }.toSet()
    }
    var selectedIds by remember { mutableStateOf(initialSelectedIds) }

    val selectedVouchers = remember(allVouchers, selectedIds) {
        allVouchers.filter { it.id in selectedIds }.sortedBy { it.trackingNumber }
    }
    val (autoCount, autoColis, autoWeight) = remember(selectedVouchers) {
        NationalTransfer.computeTotals(selectedVouchers)
    }

    val filteredVouchers = remember(allVouchers, voucherSearch, selectedIds) {
        val q = voucherSearch.trim().lowercase(Locale.FRANCE)
        val qTrackKey = if (q.any { it.isDigit() }) Voucher.trackingMatchKey(q) else ""
        allVouchers
            .filter { v ->
                if (q.isBlank()) true
                else {
                    v.trackingNumber.lowercase(Locale.FRANCE).contains(q) ||
                        (qTrackKey.isNotBlank() && Voucher.trackingMatchKey(v.trackingNumber) == qTrackKey) ||
                        v.destinationCity.lowercase(Locale.FRANCE).contains(q) ||
                        v.recipientName.lowercase(Locale.FRANCE).contains(q)
                }
            }
            .sortedWith(
                compareByDescending<Voucher> { it.id in selectedIds }
                    .thenByDescending { it.trackingNumber }
            )
    }

    val filteredCarriers = remember(carrierName, carrierSuggestions) {
        val q = carrierName.trim().lowercase()
        val list = if (q.isBlank()) carrierSuggestions else carrierSuggestions.filter { it.lowercase().contains(q) }
        list.filter { !it.equals(carrierName.trim(), ignoreCase = true) }.take(6)
    }
    val filteredCities = remember(destinationCity, citySuggestions) {
        val q = destinationCity.trim().lowercase()
        val list = if (q.isBlank()) citySuggestions else citySuggestions.filter { it.lowercase().contains(q) }
        list.filter { !it.equals(destinationCity.trim(), ignoreCase = true) }.take(6)
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = NationalPurple,
        unfocusedBorderColor = ObsidianElevated,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedLabelColor = NationalPurple,
        unfocusedLabelColor = TextSecondary
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = ObsidianCard,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .heightIn(max = 760.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianSurface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (existing == null) "Nouveau Transfert National" else "Modifier ${existing.displayCode}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            color = TextPrimary
                        )
                        Text(
                            text = "Étape 2 • Siège vers ville éloignée",
                            fontSize = 11.sp,
                            color = NationalPurple
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer", tint = TextSecondary)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Résumé automatique (nb bons, total colis, poids total)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NationalPurple.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, NationalPurple.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TransferStatPill("Bons choisis", "$autoCount")
                            TransferStatPill("Total Colis", "$autoColis", SafetyOrange)
                            TransferStatPill("Poids total", "${autoWeight} kg")
                        }
                    }

                    OutlinedTextField(
                        value = carrierName,
                        onValueChange = { carrierName = it; errorMsg = null },
                        label = { Text("Transporteur national") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("transfer_editor_carrier_input")
                    )
                    if (filteredCarriers.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            filteredCarriers.forEach { name ->
                                SuggestionChip(
                                    onClick = { carrierName = name; errorMsg = null },
                                    label = { Text(name, fontSize = 11.sp, color = TextPrimary) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(containerColor = ObsidianSurface),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = destinationCity,
                        onValueChange = { destinationCity = it },
                        label = { Text("Ville de destination") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("transfer_editor_city_input")
                    )
                    if (filteredCities.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            filteredCities.forEach { city ->
                                SuggestionChip(
                                    onClick = { destinationCity = city },
                                    label = { Text(city, fontSize = 11.sp, color = TextPrimary) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(containerColor = ObsidianSurface),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = totalCostText,
                            onValueChange = { totalCostText = it.replace(',', '.') },
                            label = { Text("Prix total (€)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = fieldColors,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("transfer_editor_cost_input")
                        )
                        Surface(
                            onClick = {
                                val cal = Calendar.getInstance()
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        transferDate = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                                    },
                                    cal.get(Calendar.YEAR),
                                    cal.get(Calendar.MONTH),
                                    cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianElevated,
                            border = BorderStroke(1.dp, NationalPurple.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Date", fontSize = 10.sp, color = TextSecondary)
                                    Text(
                                        NationalTransfer.formatDisplayDate(transferDate),
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                }
                                Icon(Icons.Default.DateRange, contentDescription = null, tint = NationalPurple, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes / Remarque (optionnel)") },
                        maxLines = 2,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider(color = ObsidianSurface)

                    Text(
                        text = "Sélectionner les bons à transférer ($autoCount sélectionné(s))",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = TextPrimary
                    )

                    OutlinedTextField(
                        value = voucherSearch,
                        onValueChange = { voucherSearch = it },
                        placeholder = { Text("Chercher N° bon (ex: 120 → 000120), ville ou client...", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SafetyOrange) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("transfer_editor_voucher_search")
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        filteredVouchers.take(40).forEach { v ->
                            val isChecked = v.id in selectedIds
                            Surface(
                                color = if (isChecked) NationalPurple.copy(alpha = 0.16f) else ObsidianDarkest,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (isChecked) NationalPurple else ObsidianSurface),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedIds = if (isChecked) selectedIds - v.id else selectedIds + v.id
                                        errorMsg = null
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selectedIds = if (checked) selectedIds + v.id else selectedIds - v.id
                                            errorMsg = null
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = NationalPurple)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "#${v.trackingNumber} • ${v.destinationCity}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "${v.recipientName} • ${v.totalColis} colis • ${v.totalWeightKg} kg",
                                            fontSize = 10.5.sp,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (v.nationalTransferId.isNotBlank() && v.nationalTransferId != existing?.transferCode) {
                                        Text(
                                            text = v.nationalTransferId,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AmberWarning
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, fontSize = 12.sp, color = RoseDanger, fontWeight = FontWeight.Bold)
                    }
                }

                // Boutons de sauvegarde / validation
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianSurface)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isAlreadyLocked = existing?.isLockedForNonAdmin == true
                    if (!isAlreadyLocked) {
                        OutlinedButton(
                            onClick = {
                                if (carrierName.isBlank()) {
                                    errorMsg = "Veuillez saisir le nom du transporteur."
                                    return@OutlinedButton
                                }
                                if (selectedVouchers.isEmpty()) {
                                    errorMsg = "Sélectionnez au moins un bon."
                                    return@OutlinedButton
                                }
                                val cost = totalCostText.replace(" ", "").replace("\u00A0", "").replace("\u202F", "").replace(',', '.').trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
                                onSave(carrierName, destinationCity, transferDate, cost, selectedVouchers, notes, false)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("save_transfer_draft_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Brouillon", color = TextPrimary, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    Button(
                        onClick = {
                            if (carrierName.isBlank()) {
                                errorMsg = "Veuillez saisir le nom du transporteur."
                                return@Button
                            }
                            if (selectedVouchers.isEmpty()) {
                                errorMsg = "Sélectionnez au moins un bon."
                                return@Button
                            }
                            val cost = totalCostText.replace(" ", "").replace("\u00A0", "").replace("\u202F", "").replace(',', '.').trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
                            onSave(carrierName, destinationCity, transferDate, cost, selectedVouchers, notes, true)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NationalPurple),
                        modifier = Modifier
                            .weight(1.3f)
                            .heightIn(min = 48.dp)
                            .testTag("validate_transfer_submit_btn"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isAlreadyLocked) "Enregistrer" else "Valider (TRF)",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
