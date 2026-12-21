package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Voucher
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun PickupCinDialog(
    voucher: Voucher,
    defaultMarkDelivered: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (pickupCin: String, markDelivered: Boolean) -> Unit
) {
    var cinInput by remember(voucher.id, voucher.pickupCin) {
        mutableStateOf(voucher.pickupCin)
    }
    var markDelivered by remember(voucher.id, defaultMarkDelivered) {
        mutableStateOf(defaultMarkDelivered || voucher.status != "LIVRE")
    }
    var showEmptyHint by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 460.dp)
                .clip(RoundedCornerShape(18.dp))
                .testTag("pickup_cin_dialog"),
            color = ObsidianCard,
            tonalElevation = 8.dp,
            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(EmeraldSuccess.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Badge,
                                contentDescription = "CIN retrait",
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "CIN au Retrait du Colis",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Bon #${voucher.trackingNumber} • ${voucher.totalColis} colis",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = SafetyOrange
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Fermer",
                            tint = TextSecondary
                        )
                    }
                }

                // Rappel expéditeur / destinataire
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianDarkest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = SafetyOrange,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Expéditeur : ${voucher.senderName}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (voucher.senderCin.isNotBlank()) {
                            Text(
                                text = "CIN expéditeur enregistrée : ${voucher.senderCin}",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }

                // Bouton rapide pour reprendre la CIN de l'expéditeur si c'est lui qui récupère ses colis
                if (voucher.senderCin.isNotBlank()) {
                    FilterChip(
                        selected = cinInput.trim().equals(voucher.senderCin.trim(), ignoreCase = true),
                        onClick = {
                            cinInput = voucher.senderCin.trim().uppercase()
                            showEmptyHint = false
                        },
                        label = {
                            Text(
                                text = "Même CIN que l'expéditeur (${voucher.senderCin.trim().uppercase()})",
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ObsidianSurface,
                            labelColor = TextPrimary,
                            selectedContainerColor = EmeraldSuccess.copy(alpha = 0.2f),
                            selectedLabelColor = EmeraldSuccess
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = cinInput.trim().equals(voucher.senderCin.trim(), ignoreCase = true),
                            borderColor = EmeraldSuccess.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.testTag("pickup_cin_use_sender_chip")
                    )
                }

                OutlinedTextField(
                    value = cinInput,
                    onValueChange = {
                        cinInput = it.uppercase()
                        if (it.isNotBlank()) showEmptyHint = false
                    },
                    label = { Text("N° CIN de la personne qui récupère") },
                    placeholder = { Text("Ex : AB123456") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Badge,
                            contentDescription = null,
                            tint = EmeraldSuccess
                        )
                    },
                    trailingIcon = {
                        if (cinInput.isNotEmpty()) {
                            IconButton(onClick = { cinInput = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Effacer",
                                    tint = TextSecondary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldSuccess,
                        focusedLabelColor = EmeraldSuccess,
                        cursorColor = EmeraldSuccess,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pickup_cin_input")
                )

                if (showEmptyHint) {
                    Text(
                        text = "Saisissez le numéro de CIN avant de valider, ou utilisez « Livrer sans CIN ».",
                        fontSize = 11.sp,
                        color = SafetyOrange
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = markDelivered,
                        onCheckedChange = { markDelivered = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = EmeraldSuccess,
                            uncheckedColor = TextSecondary
                        ),
                        modifier = Modifier.testTag("pickup_cin_mark_delivered_checkbox")
                    )
                    Text(
                        text = "Marquer le bon et tous les colis comme LIVRÉS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                }

                Button(
                    onClick = {
                        val clean = cinInput.trim().uppercase()
                        if (clean.isBlank()) {
                            showEmptyHint = true
                        } else {
                            onConfirm(clean, markDelivered)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("confirm_pickup_cin_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (markDelivered) "Valider Retrait & Synchroniser" else "Enregistrer CIN & Synchroniser",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (defaultMarkDelivered && voucher.status != "LIVRE") {
                    OutlinedButton(
                        onClick = { onConfirm(cinInput.trim().uppercase(), true) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("deliver_without_cin_button")
                    ) {
                        Text(
                            text = "Marquer Livré sans saisir la CIN",
                            fontSize = 12.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Annuler", color = TextPrimary)
                    }
                }
            }
        }
    }
}
