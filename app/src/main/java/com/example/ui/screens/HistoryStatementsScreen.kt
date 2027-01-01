package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.data.model.AgencyConfig
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.model.Voucher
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
import com.example.util.CsvImportParseResult
import com.example.util.CsvVoucherImporter
import com.example.util.ExcelExporter
import com.example.util.Formatters
import com.example.util.PdfStatementExporter
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryStatementsScreen(
    viewModel: VoucherViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val rawVouchers by viewModel.rawVouchers.collectAsState()
    val config by viewModel.agencyConfig.collectAsState()
    val isSheetsSyncing by viewModel.isSheetsSyncing.collectAsState()
    val unsyncedCount by viewModel.unsyncedCount.collectAsState()
    val currentSession by viewModel.currentSession.collectAsState()
    val serverPingMessage by viewModel.serverPingMessage.collectAsState()
    val isTestingServer by viewModel.isTestingServer.collectAsState()

    val isAdmin = currentSession?.isAdmin == true
    var pendingCsvImport by remember { mutableStateOf<CsvImportParseResult?>(null) }
    var importAndSyncSheets by remember { mutableStateOf(false) }

    val csvFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val text = CsvVoucherImporter.readCsvText(context, uri)
                val existingNumbers = rawVouchers.map { it.trackingNumber }.toSet()
                val parsed = CsvVoucherImporter.parseCsvContent(
                    rawText = text,
                    existingTrackingNumbers = existingNumbers,
                    fallbackAuthorName = currentSession?.name?.ifBlank { "Administrateur" } ?: "Administrateur",
                    fallbackUserId = currentSession?.userId ?: ""
                )
                if (parsed.errorMessage != null) {
                    Toast.makeText(context, parsed.errorMessage, Toast.LENGTH_LONG).show()
                } else if (parsed.vouchers.isEmpty()) {
                    val msg = if (parsed.skippedDuplicates > 0) {
                        "Tous les bons de ce fichier existent déjà (${parsed.skippedDuplicates} doublon(s))."
                    } else {
                        "Aucun bon valide trouvé dans ce fichier CSV."
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                } else {
                    importAndSyncSheets = false
                    pendingCsvImport = parsed
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Erreur lecture CSV : ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // 0 = Par Mois, 1 = Par Période
    var filterModeTab by remember { mutableIntStateOf(0) }

    // Month Selector state
    val cal = remember { Calendar.getInstance() }
    var selectedYear by remember { mutableIntStateOf(cal.get(Calendar.YEAR)) }
    var selectedMonthZeroIndexed by remember { mutableIntStateOf(cal.get(Calendar.MONTH)) }

    // Custom Date Period state
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }
    var startDate by remember { mutableStateOf(today) }
    var endDate by remember { mutableStateOf(today) }

    var selectedDest by remember { mutableStateOf("TOUTES") }

    // Tracking Number Settings State (accessible à tous)
    var trackingPrefixInput by remember(config) { mutableStateOf(config.trackingPrefix) }
    var nextSequenceInput by remember(config) { mutableStateOf(config.lastSequenceNumber.toString()) }

    // Admin-only settings states
    var sheetsUrlInput by remember(config.googleSheetsUrl) { mutableStateOf(config.googleSheetsUrl) }

    var showClearDialog by remember { mutableStateOf(false) }

    // Month formatting
    val monthNames = remember {
        listOf("Janvier", "Février", "Mars", "Avril", "Mai", "Juin", "Juillet", "Août", "Septembre", "Octobre", "Novembre", "Décembre")
    }
    val currentMonthLabel = "${monthNames[selectedMonthZeroIndexed]} $selectedYear"
    val monthFilterPrefix = String.format(Locale.US, "%04d-%02d", selectedYear, selectedMonthZeroIndexed + 1)

    // Compute period title and filtered vouchers
    val (periodTitle, periodVouchers) = remember(
        filterModeTab,
        selectedYear,
        selectedMonthZeroIndexed,
        startDate,
        endDate,
        selectedDest,
        rawVouchers,
        currentSession
    ) {
        val scopedVouchers = if (currentSession?.isRegularUser == true) {
            rawVouchers.filter { it.isAttributedTo(currentSession) }
        } else {
            rawVouchers
        }
        if (filterModeTab == 0) {
            val title = "Mois de ${monthNames[selectedMonthZeroIndexed]} $selectedYear"
            val list = scopedVouchers.filter { v ->
                val matchMonth = v.date.startsWith(monthFilterPrefix)
                val matchDest = selectedDest == "TOUTES" || v.destinationCity.equals(selectedDest, ignoreCase = true)
                matchMonth && matchDest
            }
            Pair(title, list)
        } else {
            val title = if (startDate == endDate) "Journée du $startDate" else "Du $startDate au $endDate"
            val list = scopedVouchers.filter { v ->
                val matchDate = (startDate.isBlank() || v.date >= startDate) && (endDate.isBlank() || v.date <= endDate)
                val matchDest = selectedDest == "TOUTES" || v.destinationCity.equals(selectedDest, ignoreCase = true)
                matchDate && matchDest
            }
            Pair(title, list)
        }
    }

    val periodTotalCA = periodVouchers.sumOf { it.totalPriceEur }
    val periodTotalColis = periodVouchers.sumOf { it.totalColis }
    val periodTotalWeight = periodVouchers.sumOf { it.totalWeightKg }
    val periodTotalAvances = periodVouchers.sumOf { it.advanceAmountEur }
    val periodRemaining = periodVouchers.sumOf { it.remainingAmountEur }

    // Storage Access Framework Launcher for PDF
    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    PdfStatementExporter.generatePdfStatement(os, config, periodVouchers, periodTitle)
                }
                Toast.makeText(context, "Relevé PDF sauvegardé avec succès !", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Erreur sauvegarde PDF : ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // Storage Access Framework Launcher for Excel CSV
    val excelExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    ExcelExporter.writeExcelCsv(os, config, periodVouchers, periodTitle)
                }
                Toast.makeText(context, "Fichier Excel sauvegardé avec succès !", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Erreur sauvegarde Excel : ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val sanitizedPeriodForFilename = periodTitle.replace("[^a-zA-Z0-9_-]".toRegex(), "_")

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("history_statements_screen"),
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, tint = SafetyOrange)
                        Text(
                            text = "Relevés & Paramètres",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianCard)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianDarkest),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {

                // 1. CARTE DE SÉLECTION DU RELEVÉ (PAR MOIS OU PAR PÉRIODE)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.DateRange, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(18.dp))
                            Text(
                                text = "1. Période ou Mois du Relevé",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = TextPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Segmented Tab Row
                        TabRow(
                            selectedTabIndex = filterModeTab,
                            containerColor = ObsidianDarkest,
                            contentColor = SafetyOrange,
                            indicator = { tabPositions ->
                                TabRowDefaults.SecondaryIndicator(
                                    Modifier.tabIndicatorOffset(tabPositions[filterModeTab]),
                                    color = SafetyOrange
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                        ) {
                            Tab(
                                selected = filterModeTab == 0,
                                onClick = { filterModeTab = 0 },
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Text("Par Mois", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (filterModeTab == 0) FontWeight.Bold else FontWeight.Normal)
                                    }
                                }
                            )
                            Tab(
                                selected = filterModeTab == 1,
                                onClick = { filterModeTab = 1 },
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Text("Par Période", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (filterModeTab == 1) FontWeight.Bold else FontWeight.Normal)
                                    }
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (filterModeTab == 0) {
                            // Month Selector Controls
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ObsidianDarkest)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        if (selectedMonthZeroIndexed == 0) {
                                            selectedMonthZeroIndexed = 11
                                            selectedYear -= 1
                                        } else {
                                            selectedMonthZeroIndexed -= 1
                                        }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Mois précédent", tint = SafetyOrange)
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = currentMonthLabel,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Filtre: $monthFilterPrefix",
                                        fontSize = 10.sp,
                                        color = TextSecondary
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        if (selectedMonthZeroIndexed == 11) {
                                            selectedMonthZeroIndexed = 0
                                            selectedYear += 1
                                        } else {
                                            selectedMonthZeroIndexed += 1
                                        }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Mois suivant", tint = SafetyOrange)
                                }
                            }

                            // Quick chips for months
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = selectedMonthZeroIndexed == cal.get(Calendar.MONTH) && selectedYear == cal.get(Calendar.YEAR),
                                    onClick = {
                                        selectedMonthZeroIndexed = cal.get(Calendar.MONTH)
                                        selectedYear = cal.get(Calendar.YEAR)
                                    },
                                    label = { Text("Ce mois-ci", fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SafetyOrange.copy(alpha = 0.2f),
                                        selectedLabelColor = SafetyOrange
                                    )
                                )

                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val prevCal = Calendar.getInstance().apply { add(Calendar.MONTH, -1) }
                                        selectedMonthZeroIndexed = prevCal.get(Calendar.MONTH)
                                        selectedYear = prevCal.get(Calendar.YEAR)
                                    },
                                    label = { Text("Mois dernier", fontSize = 11.sp) }
                                )
                            }
                        } else {
                            // Custom Date Range Pickers
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = startDate,
                                    onValueChange = { startDate = it },
                                    label = { Text("Date Début (AAAA-MM-JJ)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = ObsidianDarkest,
                                        unfocusedContainerColor = ObsidianDarkest,
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary
                                    )
                                )

                                OutlinedTextField(
                                    value = endDate,
                                    onValueChange = { endDate = it },
                                    label = { Text("Date Fin (AAAA-MM-JJ)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = ObsidianDarkest,
                                        unfocusedContainerColor = ObsidianDarkest,
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary
                                    )
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = startDate == today && endDate == today,
                                    onClick = {
                                        startDate = today
                                        endDate = today
                                    },
                                    label = { Text("Aujourd'hui", fontSize = 11.sp, maxLines = 1) }
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val sevenDaysAgo = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(
                                            Date(System.currentTimeMillis() - 7L * 24 * 3600 * 1000)
                                        )
                                        startDate = sevenDaysAgo
                                        endDate = today
                                    },
                                    label = { Text("7 Derniers Jours", fontSize = 11.sp, maxLines = 1) }
                                )
                                FilterChip(
                                    selected = startDate.isBlank() && endDate.isBlank(),
                                    onClick = {
                                        startDate = ""
                                        endDate = ""
                                    },
                                    label = { Text("Tout l'Historique", fontSize = 11.sp, maxLines = 1) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = ObsidianSurface)
                        Spacer(modifier = Modifier.height(10.dp))

                        // Period Totals Summary
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(0.9f)) {
                                Text("Expéditions", fontSize = 10.5.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${periodVouchers.size} bons", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Column(modifier = Modifier.weight(1.2f)) {
                                Text("Volume Fret", fontSize = 10.5.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("$periodTotalColis colis • %.1f kg".format(periodTotalWeight), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                Text("Recettes (€)", fontSize = 10.5.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Formatters.formatEuro(periodTotalCA), fontWeight = FontWeight.Black, fontSize = 13.sp, color = EmeraldSuccess, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (periodRemaining > 0) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Encaissé : ${Formatters.formatEuro(periodTotalAvances)}", fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("Reste : ${Formatters.formatEuro(periodRemaining)}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RoseDanger, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // 2. EXPORTATION DU RELEVÉ EN PDF
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = RoseDanger, modifier = Modifier.size(20.dp))
                            Text(
                                text = "2. Exportation Relevé en PDF (.pdf)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = TextPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Générez un document PDF vectoriel A4 officiel avec logo Loyalis Trans, statistiques financières, tableau complet des expéditions et espace cachet/signature.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Bouton Enregistrer sous PDF
                            Button(
                                onClick = {
                                    pdfExportLauncher.launch("Releve_Loyalis_${sanitizedPeriodForFilename}.pdf")
                                },
                                modifier = Modifier
                                    .weight(1.1f)
                                    .heightIn(min = 44.dp)
                                    .testTag("export_pdf_button"),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = RoseDanger),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Enregistrer PDF", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            // Bouton Partager / Imprimer PDF
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        try {
                                            val tempFile = PdfStatementExporter.saveTempPdfFile(context, config, periodVouchers, periodTitle)
                                            val fileUri: Uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                tempFile
                                            )
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/pdf"
                                                putExtra(Intent.EXTRA_STREAM, fileUri)
                                                putExtra(Intent.EXTRA_SUBJECT, "Relevé Loyalis Trans - $periodTitle")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "Partager / Imprimer le Relevé PDF"))
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Erreur partage PDF : ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(0.9f)
                                    .heightIn(min = 44.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = TextSecondary)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Partager", fontSize = 11.5.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Quick Copy Text Statement
                        OutlinedButton(
                            onClick = {
                                val statement = buildMonthlyStatement(config, periodVouchers, startDate, endDate)
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Relevé Loyalis", statement))
                                Toast.makeText(context, "Résumé texte copié dans le presse-papiers !", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp), tint = TextSecondary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copier le Résumé Texte (WhatsApp / SMS)", fontSize = 11.sp, color = TextSecondary, textAlign = TextAlign.Center)
                        }
                    }
                }

                // 3. EXPORTATION EN FICHIER EXCEL (.CSV COMPATIBLE EXCEL)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(20.dp))
                            Text(
                                text = "3. Exportation en Fichier Excel (.csv / .xlsx)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = TextPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Exportez les données dans un fichier tableur universel avec encodage UTF-8 et séparateurs Excel. Vous pouvez choisir l'emplacement de sauvegarde (Téléchargements, Drive, Clé USB).",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Enregistrer sous Excel
                            Button(
                                onClick = {
                                    excelExportLauncher.launch("Export_Loyalis_${sanitizedPeriodForFilename}.csv")
                                },
                                modifier = Modifier
                                    .weight(1.1f)
                                    .heightIn(min = 44.dp)
                                    .testTag("export_excel_button"),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Enregistrer Excel", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            // Partager Excel
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        try {
                                            val tempFile = ExcelExporter.saveTempExcelFile(context, config, periodVouchers, periodTitle)
                                            val fileUri: Uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                tempFile
                                            )
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/csv"
                                                putExtra(Intent.EXTRA_STREAM, fileUri)
                                                putExtra(Intent.EXTRA_SUBJECT, "Tableur Excel Loyalis Trans - $periodTitle")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "Partager le Fichier Excel"))
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Erreur partage Excel : ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(0.9f)
                                    .heightIn(min = 44.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = TextSecondary)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Partager", fontSize = 11.5.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // 4. PARAMÈTRES MODIFICATION NUMÉRO DE SUIVI & COMPTEUR
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SafetyOrange.copy(alpha = 0.5f)))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(20.dp))
                            Text(
                                text = "4. Paramètres du Numéro de Suivi",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = TextPrimary
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Personnalisez le préfixe et le numéro de départ pour la génération automatique de vos bons. Vous pouvez également saisir manuellement le numéro lors de la création d'un bon.",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = trackingPrefixInput,
                                onValueChange = { trackingPrefixInput = it.uppercase() },
                                label = { Text("Préfixe (optionnel, vide = 000120)") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("tracking_prefix_input"),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = ObsidianDarkest,
                                    unfocusedContainerColor = ObsidianDarkest,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                )
                            )

                            OutlinedTextField(
                                value = nextSequenceInput,
                                onValueChange = { nextSequenceInput = it.filter { char -> char.isDigit() } },
                                label = { Text("Prochain N° Compteur") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("tracking_sequence_input"),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = ObsidianDarkest,
                                    unfocusedContainerColor = ObsidianDarkest,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Live preview badge
                        val previewSeq = nextSequenceInput.toLongOrNull() ?: 1001L
                        val previewFormatted = Voucher.formatTrackingNumber(trackingPrefixInput, previewSeq)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianDarkest)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Aperçu du prochain bon :", fontSize = 11.sp, color = TextSecondary)
                                Text(
                                    text = previewFormatted,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    color = SafetyOrange
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = {
                                val nextSeq = nextSequenceInput.toLongOrNull() ?: 1001L
                                viewModel.updateTrackingSettings(trackingPrefixInput, nextSeq)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_tracking_settings_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Enregistrer les Paramètres du N° de Suivi", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // SECTIONS RÉSERVÉES EXCLUSIVEMENT À L'ADMINISTRATEUR (Agadir)
                if (isAdmin) {
                    // 5. SYNCHRONISATION GOOGLE SHEETS (ADMIN UNIQUEMENT)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                        shape = RoundedCornerShape(14.dp),
                        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(EmeraldSuccess.copy(alpha = 0.5f)))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(20.dp))
                                Text(
                                    text = "5. Synchronisation Google Sheets (Admin)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = TextPrimary
                                )
                            }

                            val lastSheetsFormatted = if (config.lastSheetsSyncAt > 0L) {
                                SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date(config.lastSheetsSyncAt))
                            } else {
                                "Jamais synchronisé"
                            }
                            val adminCity = currentSession?.agencyCity?.ifBlank { config.agencyCity } ?: config.agencyCity
                            Text(
                                text = "ADMIN ($adminCity) • Dernière synchro : $lastSheetsFormatted • En attente : $unsyncedCount",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )

                            OutlinedTextField(
                                value = sheetsUrlInput,
                                onValueChange = { sheetsUrlInput = it },
                                label = { Text("URL Web App Google Apps Script (/exec)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sheets_url_input"),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = ObsidianDarkest,
                                    unfocusedContainerColor = ObsidianDarkest,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                )
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.updateGoogleSheetsUrl(sheetsUrlInput)
                                        viewModel.testServerConnection(sheetsUrlInput)
                                    },
                                    enabled = !isTestingServer,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("test_sheets_url_button"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = if (isTestingServer) "Test..." else "Tester & Sauver",
                                        fontSize = 12.sp,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Button(
                                    onClick = {
                                        viewModel.updateGoogleSheetsUrl(sheetsUrlInput)
                                        viewModel.syncGoogleSheetsNow(silent = false)
                                    },
                                    enabled = !isSheetsSyncing,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("sync_sheets_now_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    if (isSheetsSyncing) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Synchro...", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    } else {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Synchroniser", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }

                            if (!serverPingMessage.isNullOrBlank()) {
                                Text(
                                    text = serverPingMessage ?: "",
                                    fontSize = 11.sp,
                                    color = if (serverPingMessage!!.startsWith("Serveur connecté")) EmeraldSuccess else RoseDanger
                                )
                            }

                            var showConvertPricesDialog by remember { mutableStateOf(false) }
                            OutlinedButton(
                                onClick = { showConvertPricesDialog = true },
                                enabled = !isSheetsSyncing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("convert_dh_to_euro_button"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "Corriger anciens montants (÷ 10 → €)",
                                    fontSize = 11.5.sp,
                                    color = AmberWarning,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                            if (showConvertPricesDialog) {
                                AlertDialog(
                                    onDismissRequest = { showConvertPricesDialog = false },
                                    containerColor = ObsidianCard,
                                    title = {
                                        Text(
                                            text = "Normaliser les anciens montants en Euro (€)",
                                            color = AmberWarning,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp
                                        )
                                    },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = "Outil exceptionnel : divise par 10 d'anciens prix encore saisis dans l'ancienne unité (ex : 1000 → 100 €) et met à jour Google Sheets en Euro.",
                                                color = TextPrimary,
                                                fontSize = 12.sp
                                            )
                                            Button(
                                                onClick = {
                                                    showConvertPricesDialog = false
                                                    viewModel.convertAllPricesDhToEuro(forceAll = true)
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = AmberWarning),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("confirm_convert_all_dh_to_euro"),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    text = "Diviser TOUS les bons par 10 (→ €)",
                                                    color = ObsidianDarkest,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    showConvertPricesDialog = false
                                                    viewModel.convertAllPricesDhToEuro(forceAll = false)
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("confirm_convert_only_dh_to_euro"),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    text = "Convertir uniquement les anciens bons non-EUR (÷ 10)",
                                                    color = EmeraldSuccess,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    },
                                    confirmButton = {},
                                    dismissButton = {
                                        OutlinedButton(
                                            onClick = { showConvertPricesDialog = false },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Annuler", color = TextPrimary)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // 6. IMPORTER DES BONS ANCIENS (CSV • ADMIN UNIQUEMENT)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                        shape = RoundedCornerShape(14.dp),
                        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SafetyOrange.copy(alpha = 0.5f)))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.FileUpload, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(20.dp))
                                Text(
                                    text = "6. Importer des Bons Anciens (CSV • Admin)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Text(
                                text = "Chargez un fichier CSV exporté par Loyalis Trans (séparateur ';') pour récupérer d'anciens bons sans créer de doublons.",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )

                            Button(
                                onClick = {
                                    csvFilePickerLauncher.launch(
                                        arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "*/*")
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("admin_import_csv_button"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Charger un fichier CSV",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // 7. GESTION DE LA MÉMOIRE & VIDAGE DU TÉLÉPHONE (ADMIN UNIQUEMENT)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                        shape = RoundedCornerShape(14.dp),
                        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(RoseDanger.copy(alpha = 0.3f)))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = RoseDanger, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "7. Réinitialisation Locale (Admin)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = RoseDanger
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = "Après avoir exporté vos relevés en PDF ou Excel, vous pouvez vider la mémoire locale de l'appareil.",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Button(
                                onClick = { showClearDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = RoseDanger),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.DeleteForever, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Vider le Téléphone (${rawVouchers.size} bons)", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // 8. MISES À JOUR À DISTANCE GITHUB (ADMIN UNIQUEMENT)
                    val configuredUpdateUrl by viewModel.configuredUpdateUrl.collectAsState()
                    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsState()
                    val updateStatusMessage by viewModel.updateStatusMessage.collectAsState()
                    var updateUrlInput by remember(configuredUpdateUrl) { mutableStateOf(configuredUpdateUrl) }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                        shape = RoundedCornerShape(14.dp),
                        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SafetyOrange.copy(alpha = 0.45f)))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(20.dp))
                                Text(
                                    text = "8. Mises à jour à distance (Admin)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Text(
                                text = "Version installée : v${BuildConfig.VERSION_NAME} • Contrôle via GitHub Releases (update.json).",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )

                            OutlinedTextField(
                                value = updateUrlInput,
                                onValueChange = { updateUrlInput = it },
                                label = { Text("URL HTTPS de update.json (GitHub)") },
                                placeholder = { Text("https://raw.githubusercontent.com/compte/depot/main/update.json") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_update_url_input")
                            )

                            if (!updateStatusMessage.isNullOrBlank()) {
                                Text(
                                    text = updateStatusMessage ?: "",
                                    fontSize = 11.sp,
                                    color = EmeraldSuccess,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.saveCustomUpdateUrl(updateUrlInput) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("admin_save_update_url_button"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Enregistrer", fontSize = 11.5.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Button(
                                    onClick = { viewModel.checkForAppUpdate(manual = true) },
                                    enabled = !isCheckingUpdate,
                                    colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("admin_check_update_button"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    if (isCheckingUpdate) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Vérifier", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }

    if (pendingCsvImport != null) {
        val parsed = pendingCsvImport!!
        AlertDialog(
            onDismissRequest = { pendingCsvImport = null },
            containerColor = ObsidianCard,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.FileUpload, contentDescription = null, tint = SafetyOrange)
                    Text(
                        text = "Confirmer l'import CSV",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${parsed.vouchers.size} bon(s) prêt(s) à importer",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldSuccess
                    )
                    Text(
                        text = "Total cumulé : ${Formatters.formatEuro(parsed.vouchers.sumOf { it.totalPriceEur })}",
                        fontSize = 12.sp,
                        color = TextPrimary
                    )
                    if (parsed.metadataManager.isNotBlank()) {
                        Text(
                            text = "Responsable détecté : ${parsed.metadataManager}",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                    if (parsed.skippedDuplicates > 0) {
                        Text(
                            text = "${parsed.skippedDuplicates} doublon(s) déjà présent(s) ignoré(s).",
                            fontSize = 11.sp,
                            color = SafetyOrange
                        )
                    }
                    if (parsed.skippedInvalid > 0) {
                        Text(
                            text = "${parsed.skippedInvalid} ligne(s) vide(s)/invalide(s) ignorée(s).",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }

                    HorizontalDivider(color = ObsidianSurface)

                    parsed.vouchers.take(3).forEach { v ->
                        Text(
                            text = "• #${v.trackingNumber} — ${v.departureCity} ➔ ${v.destinationCity} (${Formatters.formatCurrency(v.totalPrice, v.currency)})",
                            fontSize = 11.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (parsed.vouchers.size > 3) {
                        Text(
                            text = "... et ${parsed.vouchers.size - 3} autre(s) bon(s)",
                            fontSize = 10.5.sp,
                            color = TextSecondary
                        )
                    }

                    HorizontalDivider(color = ObsidianSurface)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Synchroniser vers Google Sheets",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Laissez désactivé pour les anciens bons locaux.",
                                fontSize = 10.sp,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = importAndSyncSheets,
                            onCheckedChange = { importAndSyncSheets = it }
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toImport = parsed.vouchers
                        val shouldSync = importAndSyncSheets
                        pendingCsvImport = null
                        viewModel.importCsvVouchers(toImport, shouldSync)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Importer (${parsed.vouchers.size})", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingCsvImport = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Annuler", color = TextSecondary)
                }
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Vider la base locale ?", color = RoseDanger, fontWeight = FontWeight.Bold) },
            text = { Text("Toutes les expéditions locales seront effacées. Assurez-vous d'avoir exporté votre relevé en PDF ou Excel avant d'effacer. Le téléphone sera entièrement vide et prêt à l'emploi.", color = TextPrimary) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearDatabase()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseDanger)
                ) {
                    Text("Oui, Tout Effacer")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearDialog = false }) {
                    Text("Annuler", color = TextPrimary)
                }
            }
        )
    }
}

private fun buildMonthlyStatement(config: AgencyConfig, vouchers: List<Voucher>, start: String, end: String): String {
    val activeVouchers = vouchers.filter { Voucher.normalizeStatus(it.status) != "ANNULE" }
    val visibleVouchers = activeVouchers.filter { !it.amountsHidden }
    val totalCA = visibleVouchers.sumOf { it.totalPriceEur }
    val totalCollected = visibleVouchers.sumOf { it.advanceAmountEur }
    val totalRemaining = visibleVouchers.sumOf { it.remainingAmountEur }
    val totalColis = activeVouchers.sumOf { it.totalColis }
    val totalWeight = activeVouchers.sumOf { it.totalWeightKg }
    val agency = config.agencyName.ifBlank { "LOYALIS TRANS" }
    val phone = config.agencyPhone.ifBlank { "+212 781-612019" }
    val email = config.managerEmail.ifBlank { "loyalistrans@gmail.com" }
    val address = config.agencyAddress.ifBlank { "Quartier Al-Oussra Lot. Marbouha, Rue 7 N°16, Aïn Chock, Casablanca" }

    val sb = StringBuilder()
    sb.append("====================================================\n")
    sb.append("          $agency           \n")
    sb.append("  Tél: $phone • Email: $email\n")
    sb.append("  $address\n")
    sb.append("====================================================\n")
    sb.append("Agence Émettrice : $agency\n")
    sb.append("Période : $start au $end\n")
    sb.append("Nombre total d'expéditions actives : ${activeVouchers.size} bons (${vouchers.size} total)\n")
    sb.append(String.format(Locale.FRENCH, "Volume fret : %d colis | %.1f kg\n", totalColis, totalWeight))
    sb.append("Devise officielle : EUR (€)\n")
    sb.append("----------------------------------------------------\n")
    sb.append("CHIFFRE D'AFFAIRES BRUT : ${Formatters.formatEuro(totalCA)}\n")
    sb.append("TOTAL ENCAISSÉ          : ${Formatters.formatEuro(totalCollected)}\n")
    sb.append("TOTAL À RECOUVRER       : ${Formatters.formatEuro(totalRemaining)}\n")
    sb.append("----------------------------------------------------\n")
    sb.append("DÉTAIL CHRONOLOGIQUE DES EXPÉDITIONS :\n")
    vouchers.forEachIndexed { i, v ->
        sb.append("${i + 1}. [#${v.trackingNumber}] ${v.date} : ${v.departureCity} -> ${v.destinationCity}\n")
        sb.append("   ${v.senderName} -> ${v.recipientName} (${v.totalColis} colis, ${v.totalWeightKg} kg)\n")
        val pricePart = if (v.amountsHidden) "" else "Prix: ${Formatters.formatEuro(v.totalPriceEur)} "
        sb.append("   $pricePart[${v.paymentStatus}]\n")
    }
    sb.append("====================================================\n")
    sb.append("Cachet & Signature Direction $agency\n")
    return sb.toString()
}
