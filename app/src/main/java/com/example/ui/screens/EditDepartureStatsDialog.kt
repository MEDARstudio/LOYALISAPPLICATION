package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DepartureGroup
import com.example.data.model.DepartureStats
import com.example.data.model.Voucher
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.FranceBlue
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.Formatters
import java.util.Locale

private fun formatEditableNumber(value: Double): String {
    return if (value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }
}

private fun parseEditableDouble(raw: String, fallback: Double = 0.0): Double {
    val clean = raw.trim().replace(" ", "").replace(',', '.')
    if (clean.isBlank()) return 0.0
    return clean.toDoubleOrNull()?.takeIf { it.isFinite() } ?: fallback
}

private fun parseEditableInt(raw: String, fallback: Int = 0): Int {
    val clean = raw.trim().replace(" ", "")
    if (clean.isBlank()) return 0
    return clean.toIntOrNull()?.coerceAtLeast(0) ?: fallback
}

@Composable
fun EditDepartureStatsDialog(
    departure: DepartureGroup,
    computedStats: DepartureStats,
    onSave: (
        overrideStats: DepartureStats?,
        carrierName: String,
        carrierTotalEur: Double,
        carrierPaidEur: Double
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val initialStats = remember(departure, computedStats) {
        departure.applyStatsOverride(computedStats)
    }
    var voucherCountText by remember(departure.id) { mutableStateOf(initialStats.voucherCount.toString()) }
    var totalPackagesText by remember(departure.id) { mutableStateOf(initialStats.totalPackages.toString()) }
    var totalWeightText by remember(departure.id) { mutableStateOf(formatEditableNumber(initialStats.totalWeightKg)) }
    var revenueText by remember(departure.id) { mutableStateOf(formatEditableNumber(initialStats.totalRevenueEur)) }
    var collectedText by remember(departure.id) { mutableStateOf(formatEditableNumber(initialStats.totalCollectedEur)) }
    var remainingText by remember(departure.id) { mutableStateOf(formatEditableNumber(initialStats.totalRemainingEur)) }
    var extCostText by remember(departure.id) { mutableStateOf(formatEditableNumber(initialStats.totalExternalCostEur)) }
    var netMarginText by remember(departure.id) { mutableStateOf(formatEditableNumber(initialStats.netMarginEur)) }

    var carrierNameText by remember(departure.id) { mutableStateOf(departure.carrierName) }
    var carrierTotalText by remember(departure.id) {
        mutableStateOf(if (departure.carrierTotalEur > 0.0) formatEditableNumber(departure.carrierTotalEur) else "")
    }
    var carrierPaidText by remember(departure.id) {
        mutableStateOf(if (departure.carrierPaidEur > 0.0) formatEditableNumber(departure.carrierPaidEur) else "")
    }

    val liveCarrierTotal = parseEditableDouble(carrierTotalText).coerceAtLeast(0.0)
    val liveCarrierPaid = parseEditableDouble(carrierPaidText).coerceAtLeast(0.0)
    val liveCarrierRemaining = Voucher.roundCurrency((liveCarrierTotal - liveCarrierPaid).coerceAtLeast(0.0))

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SafetyOrange,
        unfocusedBorderColor = ObsidianSurface,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedLabelColor = SafetyOrange,
        unfocusedLabelColor = TextSecondary,
        cursorColor = SafetyOrange
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = null,
                    tint = SafetyOrange,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Modifier les chiffres (Admin)",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Text(
                        text = departure.computeDisplayName(),
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (departure.hasStatsOverride) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = AmberWarning.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Ce départ utilise actuellement des chiffres modifiés manuellement par l'Admin.",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AmberWarning,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    Text(
                        text = "Réservé à l'Admin. Toute modification sera aussi enregistrée sur Google Sheets (feuille DEPARTS).",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = voucherCountText,
                        onValueChange = { voucherCountText = it },
                        label = { Text("Nb Bons", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).testTag("edit_stats_vouchers_input")
                    )
                    OutlinedTextField(
                        value = totalPackagesText,
                        onValueChange = { totalPackagesText = it },
                        label = { Text("Nb Colis", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).testTag("edit_stats_packages_input")
                    )
                }

                OutlinedTextField(
                    value = totalWeightText,
                    onValueChange = { totalWeightText = it },
                    label = { Text("Poids total (kg)", fontSize = 11.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("edit_stats_weight_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = revenueText,
                        onValueChange = { newVal ->
                            revenueText = newVal
                            val rev = parseEditableDouble(newVal)
                            val col = parseEditableDouble(collectedText)
                            val ext = parseEditableDouble(extCostText)
                            remainingText = formatEditableNumber((rev - col).coerceAtLeast(0.0))
                            netMarginText = formatEditableNumber(rev - ext)
                        },
                        label = { Text("CA Total (€)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).testTag("edit_stats_revenue_input")
                    )
                    OutlinedTextField(
                        value = collectedText,
                        onValueChange = { newVal ->
                            collectedText = newVal
                            val rev = parseEditableDouble(revenueText)
                            val col = parseEditableDouble(newVal)
                            remainingText = formatEditableNumber((rev - col).coerceAtLeast(0.0))
                        },
                        label = { Text("Encaissé (€)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).testTag("edit_stats_collected_input")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = remainingText,
                        onValueChange = { remainingText = it },
                        label = { Text("Reste (€)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).testTag("edit_stats_remaining_input")
                    )
                    OutlinedTextField(
                        value = extCostText,
                        onValueChange = { newVal ->
                            extCostText = newVal
                            val rev = parseEditableDouble(revenueText)
                            val ext = parseEditableDouble(newVal)
                            netMarginText = formatEditableNumber(rev - ext)
                        },
                        label = { Text("Sous-trait. (€)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).testTag("edit_stats_extcost_input")
                    )
                }

                OutlinedTextField(
                    value = netMarginText,
                    onValueChange = { netMarginText = it },
                    label = { Text("Marge nette (€)", fontSize = 11.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("edit_stats_margin_input")
                )

                HorizontalDivider(color = ObsidianSurface)
                Text(
                    text = "Transporteur du départ",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = FranceBlue
                )
                OutlinedTextField(
                    value = carrierNameText,
                    onValueChange = { carrierNameText = it },
                    label = { Text("Nom du transporteur", fontSize = 11.sp) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("edit_stats_carrier_name_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = carrierTotalText,
                        onValueChange = { carrierTotalText = it },
                        label = { Text("Prix total (€)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).testTag("edit_stats_carrier_total_input")
                    )
                    OutlinedTextField(
                        value = carrierPaidText,
                        onValueChange = { carrierPaidText = it },
                        label = { Text("Payé (€)", fontSize = 11.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f).testTag("edit_stats_carrier_paid_input")
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ObsidianElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Reste transporteur",
                            fontSize = 11.5.sp,
                            color = TextSecondary
                        )
                        Text(
                            text = Formatters.formatEuro(liveCarrierRemaining),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (liveCarrierRemaining <= Voucher.MONEY_EPSILON) EmeraldSuccess else AmberWarning
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                OutlinedButton(
                    onClick = {
                        onSave(
                            null,
                            carrierNameText.trim(),
                            liveCarrierTotal,
                            liveCarrierPaid
                        )
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, RoseDanger.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("edit_stats_reset_auto_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = FranceBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Recalculer automatiquement",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = FranceBlue
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val overrideStats = DepartureStats(
                        voucherCount = parseEditableInt(voucherCountText, initialStats.voucherCount),
                        totalPackages = parseEditableInt(totalPackagesText, initialStats.totalPackages),
                        totalWeightKg = parseEditableDouble(totalWeightText, initialStats.totalWeightKg).coerceAtLeast(0.0),
                        totalRevenueEur = Voucher.roundCurrency(parseEditableDouble(revenueText, initialStats.totalRevenueEur)),
                        totalCollectedEur = Voucher.roundCurrency(parseEditableDouble(collectedText, initialStats.totalCollectedEur)),
                        totalRemainingEur = Voucher.roundCurrency(parseEditableDouble(remainingText, initialStats.totalRemainingEur)),
                        totalExternalCostEur = Voucher.roundCurrency(parseEditableDouble(extCostText, initialStats.totalExternalCostEur)),
                        netMarginEur = Voucher.roundCurrency(parseEditableDouble(netMarginText, initialStats.netMarginEur)),
                        deliveredCount = computedStats.deliveredCount,
                        inTransitCount = computedStats.inTransitCount,
                        pendingCount = computedStats.pendingCount,
                        externalVouchersCount = computedStats.externalVouchersCount
                    )
                    onSave(
                        overrideStats,
                        carrierNameText.trim(),
                        liveCarrierTotal,
                        liveCarrierPaid
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("edit_stats_save_btn")
            ) {
                Text("Enregistrer", fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("edit_stats_cancel_btn")
            ) {
                Text("Annuler", color = TextSecondary)
            }
        }
    )
}
