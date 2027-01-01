package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import com.example.data.model.Voucher
import com.example.ui.viewmodel.StatsPeriod
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsDashboardScreen(
    viewModel: VoucherViewModel,
    modifier: Modifier = Modifier
) {
    val vouchers by viewModel.statsFilteredVouchers.collectAsState()
    val statusVouchers by viewModel.periodFilteredAllVouchers.collectAsState()
    val selectedPeriod by viewModel.statsPeriod.collectAsState()
    val customStart by viewModel.statsCustomStartDate.collectAsState()
    val customEnd by viewModel.statsCustomEndDate.collectAsState()
    val currentSession by viewModel.currentSession.collectAsState()
    val isPersonalStatsOnly = currentSession?.isRegularUser == true
    val accountDisplayName = currentSession?.name?.trim()?.takeIf { it.isNotBlank() }
        ?: currentSession?.username?.trim()?.takeIf { it.isNotBlank() }
        ?: "mon compte"

    // Exclure les bons annulés des KPI financiers, colis, destinations et transporteurs
    val activeVouchers = vouchers.filter { Voucher.normalizeStatus(it.status) != "ANNULE" }

    // Financial KPIs (tout converti en EUR : 10 DH = 1 € — strictement personnels pour USER)
    val totalRevenue = activeVouchers.sumOf { it.totalPriceEur }
    val totalCollected = activeVouchers.sumOf { it.advanceAmountEur }
    val totalRemaining = activeVouchers.sumOf { it.remainingAmountEur }
    val totalExternalCost = activeVouchers.filter { it.isExternalTransport }.sumOf { it.externalCostEur }
    val netMargin = totalRevenue - totalExternalCost

    // Physical KPIs (scope financier pour rester cohérent avec les KPI ci-dessus)
    val totalWeightKg = activeVouchers.sumOf { it.totalWeightKg }
    val totalPackages = activeVouchers.sumOf { it.totalColis }

    // Physical KPIs pour la répartition par statut (toujours sur tous les bons actifs pour tous les profils)
    val activeStatusVouchers = statusVouchers.filter { Voucher.normalizeStatus(it.status) != "ANNULE" }
    val statusTotalPackages = activeStatusVouchers.sumOf { it.totalColis }
    val statusTotalWeightKg = activeStatusVouchers.sumOf { it.totalWeightKg }

    // Breakdown by destination (nombre de bons, total colis réel, recettes en EUR)
    val destinationBreakdown = activeVouchers.groupBy { it.destinationCity }
        .mapValues { (_, list) ->
            Triple(
                list.size,
                list.sumOf { it.totalColis },
                list.sumOf { it.totalPriceEur }
            )
        }
        .toList()
        .sortedWith(compareByDescending<Pair<String, Triple<Int, Int, Double>>> { it.second.second }.thenByDescending { it.second.first })

    // Breakdown by status (tous les bons, y compris ANNULE, visible par tous les profils)
    val statusBreakdown = statusVouchers.groupBy { Voucher.normalizeStatus(it.status) }
        .mapValues { it.value.size }

    // Breakdown by external carrier (scope financier strictement respecté pour USER)
    data class CarrierBreakdownRow(
        val name: String,
        val voucherCount: Int,
        val colisCount: Int,
        val revenueEur: Double,
        val externalCostEur: Double
    ) {
        val netMarginEur: Double get() = revenueEur - externalCostEur
    }
    val carrierBreakdown = activeVouchers
        .filter { it.isExternalTransport || it.externalCarrierName.isNotBlank() }
        .groupBy { it.externalCarrierName.trim().ifBlank { "Transporteur non précisé" } }
        .entries
        .groupBy { com.example.data.model.SavedCarrier.normalizeKey(it.key) }
        .values
        .map { grouped ->
            val displayName = grouped.maxByOrNull { it.value.size }?.key ?: "Autre"
            val list = grouped.flatMap { it.value }
            CarrierBreakdownRow(
                name = displayName,
                voucherCount = list.size,
                colisCount = list.sumOf { it.totalColis },
                revenueEur = list.sumOf { it.totalPriceEur },
                externalCostEur = list.sumOf { it.externalCostEur }
            )
        }
        .sortedWith(compareByDescending<CarrierBreakdownRow> { it.voucherCount }.thenByDescending { it.externalCostEur })

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("stats_dashboard_screen"),
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.BarChart, contentDescription = null, tint = SafetyOrange)
                        Column {
                            Text(
                                text = if (isPersonalStatsOnly) {
                                    "Statistiques & Rentabilité de \"$accountDisplayName\""
                                } else {
                                    "Statistiques & Rentabilité"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isPersonalStatsOnly) 14.5.sp else 17.sp,
                                color = TextPrimary,
                                maxLines = 2,
                                lineHeight = 18.sp,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isPersonalStatsOnly) {
                                Text(
                                    text = "Chiffres financiers personnels uniquement",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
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
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            // Period Filter Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(14.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DateRange, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Période d'Analyse :",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(SafetyOrange.copy(alpha = 0.15f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${vouchers.size} bon(s)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = SafetyOrange
                            )
                        }
                    }

                    // Period Selection Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatsPeriod.values().forEach { period ->
                            val isSelected = selectedPeriod == period
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.statsPeriod.value = period },
                                label = { Text(period.label, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SafetyOrange,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    // Custom Date Range Inputs (responsive stacked on narrow phones)
                    if (selectedPeriod == StatsPeriod.CUSTOM) {
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            if (maxWidth < 360.dp) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = customStart,
                                        onValueChange = { viewModel.statsCustomStartDate.value = it },
                                        label = { Text("Date Début (AAAA-MM-JJ)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = customEnd,
                                        onValueChange = { viewModel.statsCustomEndDate.value = it },
                                        label = { Text("Date Fin (AAAA-MM-JJ)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = customStart,
                                        onValueChange = { viewModel.statsCustomStartDate.value = it },
                                        label = { Text("Date Début (AAAA-MM-JJ)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = customEnd,
                                        onValueChange = { viewModel.statsCustomEndDate.value = it },
                                        label = { Text("Date Fin (AAAA-MM-JJ)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // Net Margin Highlight Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SafetyOrange))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(EmeraldSuccess.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.TrendingUp, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isPersonalStatsOnly) "MARGE NETTE — $accountDisplayName (€)" else "MARGE NETTE (BÉNÉFICE €)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = Formatters.formatEuro(netMargin),
                                    fontWeight = FontWeight.Black,
                                    fontSize = 22.sp,
                                    color = EmeraldSuccess
                                )
                                Text(
                                    text = "Tous les montants sont en Euro (€)",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = ObsidianSurface)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Chiffre d'Affaires", fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                            Text(Formatters.formatEuro(totalRevenue), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary, maxLines = 1)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text("Sous-Traitance", fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                            Text("-${Formatters.formatEuro(totalExternalCost)}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RoseDanger, maxLines = 1)
                        }
                    }
                }
            }

            // Financial Breakdown Rows
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(
                    title = "Montants Encaissés",
                    value = Formatters.formatEuro(totalCollected),
                    icon = Icons.Default.AttachMoney,
                    color = EmeraldSuccess,
                    modifier = Modifier.weight(1f)
                )

                StatCard(
                    title = "Reste à Recouvrer",
                    value = Formatters.formatEuro(totalRemaining),
                    icon = Icons.Default.AttachMoney,
                    color = RoseDanger,
                    modifier = Modifier.weight(1f)
                )
            }

            // Volume & Cargo Physical Stats
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(
                    title = "Poids Total Transporté",
                    value = String.format(java.util.Locale.FRENCH, "%.1f kg", totalWeightKg),
                    icon = Icons.Default.Scale,
                    color = SafetyOrange,
                    modifier = Modifier.weight(1f)
                )

                StatCard(
                    title = "Nombre Total Colis",
                    value = "$totalPackages colis",
                    icon = Icons.Default.Inventory2,
                    color = Color(0xFF38BDF8),
                    modifier = Modifier.weight(1f)
                )
            }

            // Breakdown by Status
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
                    Text(
                        text = "Répartition par Statut d'Acheminement — Tous les bons",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "${statusVouchers.size} bon(s) • $statusTotalPackages colis • ${String.format(java.util.Locale.FRENCH, "%.1f", statusTotalWeightKg)} kg",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    listOf(
                        "EN_ATTENTE" to ("En attente" to AmberWarning),
                        "EN_TRANSIT" to ("En transit" to SafetyOrange),
                        "ARRIVE_AGENCE" to ("Arrivé en agence" to Color(0xFF38BDF8)),
                        "LIVRE" to ("Livré" to EmeraldSuccess),
                        "ANNULE" to ("Annulé" to RoseDanger)
                    ).forEach { (key, pair) ->
                        val (label, color) = pair
                        val count = statusBreakdown[key] ?: 0
                        val percent = if (statusVouchers.isNotEmpty()) (count.toFloat() / statusVouchers.size) else 0f

                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(label, fontSize = 11.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("$count (${(percent * 100).toInt()}%)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(ObsidianDarkest)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(if (count > 0) percent.coerceIn(0.02f, 1f) else 0f)
                                        .height(5.dp)
                                        .background(color)
                                )
                            }
                        }
                    }
                }
            }

            // Breakdown by Destination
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
                    Text(
                        text = if (isPersonalStatsOnly) "Mes Destinations & Recettes" else "Top Villes de Destination & Recettes",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = TextPrimary
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    if (destinationBreakdown.isEmpty()) {
                        Text("Aucune expédition enregistrée", fontSize = 12.sp, color = TextSecondary)
                    } else {
                        destinationBreakdown.forEach { (city, data) ->
                            val (voucherCount, colisCount, ca) = data
                            val bonLabel = if (voucherCount > 1) "bons" else "bon"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.AltRoute, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column {
                                        Text(city, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = "$voucherCount $bonLabel ($colisCount colis)",
                                            fontSize = 11.sp,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = Formatters.formatEuro(ca),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldSuccess,
                                    maxLines = 1
                                )
                            }
                            HorizontalDivider(color = ObsidianSurface)
                        }
                    }
                }
            }

            // Répartition par Transporteur Externe (sous-traitance)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stats_external_carriers_card"),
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
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.LocalShipping, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(16.dp))
                            Text(
                                text = if (isPersonalStatsOnly) "Mes Transporteurs Externes" else "Répartition par Transporteur Externe",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = TextPrimary
                            )
                        }
                        if (carrierBreakdown.isNotEmpty()) {
                            Text(
                                text = "${carrierBreakdown.sumOf { it.voucherCount }} bon(s)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = SafetyOrange
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (carrierBreakdown.isEmpty()) {
                        Text(
                            text = "Aucun bon confié à un transporteur externe sur cette période.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    } else {
                        carrierBreakdown.forEach { row ->
                            val bonLabel = if (row.voucherCount > 1) "bons" else "bon"
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = row.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${row.voucherCount} $bonLabel • ${row.colisCount} colis",
                                            fontSize = 11.sp,
                                            color = TextSecondary
                                        )
                                    }
                                    Text(
                                        text = "Payé : ${Formatters.formatEuro(row.externalCostEur)}",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = RoseDanger
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "CA : ${Formatters.formatEuro(row.revenueEur)}",
                                        fontSize = 10.5.sp,
                                        color = TextSecondary
                                    )
                                    Text(
                                        text = "Marge nette : ${Formatters.formatEuro(row.netMarginEur)}",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (row.netMarginEur >= 0) EmeraldSuccess else RoseDanger
                                    )
                                }
                            }
                            HorizontalDivider(color = ObsidianSurface)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }
}

@Composable
private fun StatCard(
    title: String,
    value: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        shape = RoundedCornerShape(14.dp),
        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = title,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                fontWeight = FontWeight.Black,
                fontSize = 15.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
