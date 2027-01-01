package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.NationalTransfer
import com.example.data.model.Voucher
import com.example.ui.theme.NationalPurple
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Dialogue rapide permettant à tout utilisateur (même sur le bon créé par un autre agent)
 * d'ajouter un Transport Externe National (Étape 2 : hub/siège → ville éloignée).
 */
@Composable
fun NationalTransferDialog(
    voucher: Voucher,
    carrierSuggestions: List<String>,
    citySuggestions: List<String>,
    canEditLocked: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (carrierName: String, destinationCity: String, costEur: Double, notes: String) -> Unit
) {
    val isLockedForCurrent = voucher.nationalTransferId.isNotBlank() && !canEditLocked

    var carrierName by remember(voucher.id) { mutableStateOf(voucher.nationalCarrierName) }
    var destinationCity by remember(voucher.id) {
        mutableStateOf(voucher.nationalDestinationCity.ifBlank { voucher.destinationCity })
    }
    var costText by remember(voucher.id) {
        mutableStateOf(
            if (voucher.nationalTransferCostEur > 0.0) {
                voucher.nationalTransferCostEur.toString()
            } else ""
        )
    }
    var notes by remember(voucher.id) { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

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
        unfocusedLabelColor = TextSecondary,
        cursorColor = NationalPurple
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
                    imageVector = Icons.Default.LocalShipping,
                    contentDescription = null,
                    tint = NationalPurple,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = "Transport Externe National",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = TextPrimary
                    )
                    Text(
                        text = "Bon #${voucher.trackingNumber} • ${voucher.totalColis} colis • ${voucher.totalWeightKg} kg",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = SafetyOrange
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
                if (voucher.isExternalTransport && voucher.externalCarrierName.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianDarkest,
                        border = BorderStroke(1.dp, ObsidianSurface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "ÉTAPE 1 (INTERNATIONAL — CONSERVÉE INTACTE)",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary
                            )
                            Text(
                                text = voucher.externalCarrierName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                    }
                }

                if (voucher.nationalTransferId.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = NationalPurple.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, NationalPurple.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isLockedForCurrent) Icons.Default.Lock else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = NationalPurple,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isLockedForCurrent) {
                                    "Archivé sous ${voucher.nationalTransferId}. Seul l'administrateur peut le modifier."
                                } else {
                                    "Transfert actuel : ${voucher.nationalTransferId} (${NationalTransfer.statusLabel(NationalTransfer.STATUS_VALIDATED)})"
                                },
                                fontSize = 11.5.sp,
                                color = TextPrimary
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = carrierName,
                    onValueChange = {
                        carrierName = it
                        errorMsg = null
                    },
                    label = { Text("Transporteur national (ex: CTM, Ghazala...)") },
                    leadingIcon = { Icon(Icons.Default.LocalShipping, contentDescription = null, tint = NationalPurple) },
                    enabled = !isLockedForCurrent,
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("national_transfer_carrier_input")
                )

                if (!isLockedForCurrent && filteredCarriers.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        filteredCarriers.forEach { name ->
                            SuggestionChip(
                                onClick = {
                                    carrierName = name
                                    errorMsg = null
                                },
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
                    label = { Text("Ville de destination finale") },
                    leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null, tint = NationalPurple) },
                    enabled = !isLockedForCurrent,
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("national_transfer_city_input")
                )

                if (!isLockedForCurrent && filteredCities.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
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

                OutlinedTextField(
                    value = costText,
                    onValueChange = {
                        costText = it.replace(',', '.')
                        errorMsg = null
                    },
                    label = { Text("Prix du transfert (€)") },
                    enabled = !isLockedForCurrent,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("national_transfer_cost_input")
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Note / Réf. bordereau (optionnel)") },
                    enabled = !isLockedForCurrent,
                    maxLines = 2,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("national_transfer_notes_input")
                )

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg!!,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = RoseDanger
                    )
                }
            }
        },
        confirmButton = {
            if (!isLockedForCurrent) {
                Button(
                    onClick = {
                        val cleanCarrier = carrierName.trim()
                        if (cleanCarrier.isBlank()) {
                            errorMsg = "Veuillez saisir le nom du transporteur national."
                            return@Button
                        }
                        val rawCost = costText.replace(" ", "").replace("\u00A0", "").replace("\u202F", "").replace(',', '.').trim()
                        val parsedCost = rawCost.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
                        if (parsedCost < 0.0) {
                            errorMsg = "Le prix ne peut pas être négatif."
                            return@Button
                        }
                        onConfirm(cleanCarrier, destinationCity.trim(), parsedCost, notes.trim())
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NationalPurple),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("national_transfer_confirm_button")
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Valider & Archiver", fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isLockedForCurrent) "Fermer" else "Annuler", color = TextPrimary)
            }
        }
    )
}
