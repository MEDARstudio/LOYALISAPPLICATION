package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Voucher
import com.example.data.model.VoucherItem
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
import com.example.util.Formatters

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun VoucherCard(
    voucher: Voucher,
    currency: String,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    canDelete: Boolean,
    canValidate: Boolean,
    canEdit: Boolean = true,
    canSeeAmounts: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onStatusClick: () -> Unit,
    onValidateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onEditClick: (() -> Unit)? = null,
    onPickupCinClick: (() -> Unit)? = null,
    onItemStatusChange: ((VoucherItem, String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val statusColor = when (voucher.status) {
        "LIVRE" -> EmeraldSuccess
        "ARRIVE_AGENCE" -> Color(0xFF38BDF8) // Sky Blue
        "EN_TRANSIT" -> SafetyOrange
        "ANNULE" -> RoseDanger
        else -> AmberWarning // EN_ATTENTE
    }

    val paymentColor = when (voucher.paymentStatus) {
        "PAYE" -> EmeraldSuccess
        "AVANCE" -> AmberWarning
        else -> RoseDanger // NON_PAYE
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) SafetyOrange else ObsidianSurface,
                shape = RoundedCornerShape(14.dp)
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("voucher_card_${voucher.trackingNumber}"),
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Header Row: wraps cleanly on narrow phones so badges never squash or collide
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isMultiSelectMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onClick() },
                        colors = CheckboxDefaults.colors(
                            checkedColor = SafetyOrange,
                            checkmarkColor = Color.White
                        ),
                        modifier = Modifier
                            .size(24.dp)
                            .align(Alignment.CenterVertically)
                    )
                }

                // Tracking Number Box
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ObsidianSurface)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "#${voucher.trackingNumber}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black,
                        fontSize = 12.sp,
                        color = SafetyOrange,
                        maxLines = 1
                    )
                }

                Text(
                    text = voucher.date,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )

                val originBadgeColor = if (voucher.isCreatedInFrance) FranceBlue else EmeraldSuccess
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .clip(RoundedCornerShape(8.dp))
                        .background(originBadgeColor.copy(alpha = 0.16f))
                        .border(1.dp, originBadgeColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("voucher_origin_badge_${voucher.trackingNumber}")
                ) {
                    Text(
                        text = "${voucher.originFlag} ${voucher.originLabel}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        color = originBadgeColor,
                        maxLines = 1
                    )
                }

                val (syncLabel, syncColor) = when (voucher.syncStatus) {
                    Voucher.SYNC_STATUS_SYNCED -> "Sheets v${voucher.version}" to EmeraldSuccess
                    Voucher.SYNC_STATUS_PENDING_CREATE,
                    Voucher.SYNC_STATUS_PENDING_UPDATE,
                    Voucher.SYNC_STATUS_PENDING_DELETE -> "En attente" to AmberWarning
                    Voucher.SYNC_STATUS_CONFLICT -> "Conflit" to RoseDanger
                    Voucher.SYNC_STATUS_ERROR -> "Erreur sync" to RoseDanger
                    else -> "Local" to TextSecondary
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .clip(RoundedCornerShape(10.dp))
                        .background(syncColor.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = syncLabel,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        color = syncColor,
                        maxLines = 1
                    )
                }

                if (voucher.isValidated) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .clip(RoundedCornerShape(12.dp))
                            .background(EmeraldSuccess.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Validé", fontWeight = FontWeight.Bold, fontSize = 10.sp, color = EmeraldSuccess, maxLines = 1)
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SafetyOrange.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.HourglassTop, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("En attente", fontWeight = FontWeight.Bold, fontSize = 10.sp, color = SafetyOrange, maxLines = 1)
                        }
                    }
                }

                if (voucher.remarks.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .clip(RoundedCornerShape(6.dp))
                            .background(AmberWarning.copy(alpha = 0.22f))
                            .border(1.dp, AmberWarning, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = null,
                                tint = AmberWarning,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "REMARQUE",
                                fontWeight = FontWeight.Black,
                                fontSize = 9.sp,
                                color = AmberWarning,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if ((voucher.syncStatus == Voucher.SYNC_STATUS_ERROR || voucher.syncStatus == Voucher.SYNC_STATUS_CONFLICT) && voucher.syncError.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(RoseDanger.copy(alpha = 0.14f))
                        .border(1.dp, RoseDanger.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = voucher.syncError,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = RoseDanger,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Itinerary: Departure ➔ Destination
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(ObsidianDarkest)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "${voucher.originFlag} ${voucher.departureCity}",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = SafetyOrange
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = voucher.destinationCity,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = SafetyOrange,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Delivery Status Pill (Clickable directly to change status if authorized)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(statusColor.copy(alpha = 0.18f))
                        .then(if (canEdit) Modifier.clickable(onClick = onStatusClick) else Modifier)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("voucher_status_pill_${voucher.trackingNumber}")
                ) {
                    Text(
                        text = voucher.status.replace("_", " "),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Créateur du bon (visible pour suivi Admin et agents)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "Créé par : ",
                    fontSize = 10.5.sp,
                    color = TextSecondary
                )
                Text(
                    text = voucher.creatorDisplayName,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (voucher.pickupCin.isNotBlank() && !(canEdit && onPickupCinClick != null)) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Badge,
                        contentDescription = "CIN retrait",
                        tint = EmeraldSuccess,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "CIN Retrait : ${voucher.pickupCin}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldSuccess,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Parties: Expéditeur & Destinataire
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Expéditeur", fontSize = 10.sp, color = TextSecondary)
                    Text(
                        text = voucher.senderName,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(text = voucher.senderPhone, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End
                ) {
                    Text("Destinataire", fontSize = 10.sp, color = TextSecondary)
                    Text(
                        text = voucher.recipientName,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(text = voucher.recipientPhone, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
                }
            }

            // Remarque & Consigne Spéciale (Très visible avec fond et contour ambrés)
            if (voucher.remarks.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(AmberWarning.copy(alpha = 0.16f))
                        .border(1.5.dp, AmberWarning, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(AmberWarning.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = null,
                                tint = AmberWarning,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "REMARQUE / CONSIGNE :",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                color = AmberWarning
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = voucher.remarks,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = ObsidianSurface)
            Spacer(modifier = Modifier.height(8.dp))

            // Items & Price Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Colis count & weight
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(
                        imageVector = Icons.Default.Inventory2,
                        contentDescription = null,
                        tint = SafetyOrange,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${voucher.totalColis} colis • ${voucher.totalWeightKg} kg",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }

                // Sub-contracting badge if external
                if (voucher.isExternalTransport) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(ObsidianElevated)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AltRoute, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(11.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(voucher.externalCarrierName.ifBlank { "Sous-traité" }, fontSize = 9.sp, color = AmberWarning, maxLines = 1)
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Price & Payment Status
                Column(horizontalAlignment = Alignment.End) {
                    if (canSeeAmounts) {
                        Text(
                            text = Formatters.formatEuro(voucher.totalPriceEur),
                            fontWeight = FontWeight.Black,
                            fontSize = 14.sp,
                            color = TextPrimary
                        )
                    } else {
                        Text(
                            text = "Confidentiel",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = voucher.paymentStatus,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = paymentColor
                        )
                        if (canSeeAmounts && voucher.remainingAmount > 0) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "(-${Formatters.formatCurrency(voucher.remainingAmount, voucher.currency)})",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = RoseDanger
                            )
                        }
                    }
                }
            }

            // Luggage Items with Visual Status Badges (Pending, Loaded, Delivered)
            val items = remember(voucher.itemsJson) { voucher.parseItems() }
            var itemForStatusDialog by remember { mutableStateOf<VoucherItem?>(null) }

            if (items.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianDarkest)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items.forEach { itm ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Luggage,
                                    contentDescription = null,
                                    tint = SafetyOrange,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "${itm.quantity}x ${itm.nature}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (itm.weightKg > 0) {
                                    Text(
                                        text = "(${itm.weightKg} kg)",
                                        fontSize = 10.sp,
                                        color = TextSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            // Visual status badge for this luggage bond item
                            LuggageStatusBadge(
                                status = itm.status,
                                isCompact = true,
                                showEnglishSubtext = false,
                                onClick = if (canEdit) ({ itemForStatusDialog = itm }) else ({})
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            var showBarcodeDialog by remember { mutableStateOf(false) }

            // Action Buttons: Quick CIN button + 2 clean, spacious rows
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (canEdit && onPickupCinClick != null) {
                    val hasPickupCin = voucher.pickupCin.isNotBlank()
                    val cinAccent = if (hasPickupCin) EmeraldSuccess else SafetyOrange
                    OutlinedButton(
                        onClick = onPickupCinClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("card_pickup_cin_button_${voucher.trackingNumber}"),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            containerColor = cinAccent.copy(alpha = if (hasPickupCin) 0.12f else 0.08f)
                        ),
                        border = androidx.compose.foundation.BorderStroke(1.dp, cinAccent.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Badge,
                                    contentDescription = "CIN de récupération",
                                    tint = cinAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (hasPickupCin) "CIN Retrait : ${voucher.pickupCin}" else "CIN de récupération",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasPickupCin) EmeraldSuccess else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = if (hasPickupCin) "Modifier" else "Saisir",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = cinAccent
                            )
                        }
                    }
                }

                // Row 1: Primary actions for all vouchers (Reçu, QR, Statut)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onClick,
                        modifier = Modifier
                            .weight(1.1f)
                            .heightIn(min = 40.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(13.dp), tint = SafetyOrange)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reçu", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = { showBarcodeDialog = true },
                        modifier = Modifier
                            .weight(0.9f)
                            .heightIn(min = 40.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(imageVector = Icons.Default.QrCodeScanner, contentDescription = "QR Code", modifier = Modifier.size(13.dp), tint = SafetyOrange)
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("QR", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }

                    if (canEdit) {
                        OutlinedButton(
                            onClick = onStatusClick,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Statut", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // Row 2: Secondary / Contextual actions (Éditer, Valider, Supprimer)
                val hasSecondaryActions = (canEdit && !voucher.isValidated && canValidate) || (canEdit && onEditClick != null) || canDelete
                if (hasSecondaryActions) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canEdit && !voucher.isValidated && canValidate) {
                            OutlinedButton(
                                onClick = onValidateClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(13.dp), tint = EmeraldSuccess)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Valider", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = EmeraldSuccess, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (canEdit && onEditClick != null) {
                            OutlinedButton(
                                onClick = onEditClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(imageVector = Icons.Default.Edit, contentDescription = "Modifier", modifier = Modifier.size(12.dp), tint = SafetyOrange)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Modifier", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (canDelete) {
                            IconButton(
                                onClick = onDeleteClick
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Supprimer", tint = RoseDanger, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            if (showBarcodeDialog) {
                BarcodeDialog(
                    voucher = voucher,
                    onDismiss = { showBarcodeDialog = false }
                )
            }

            if (itemForStatusDialog != null) {
                LuggageStatusSelectorDialog(
                    item = itemForStatusDialog!!,
                    currentStatus = itemForStatusDialog!!.status,
                    onStatusSelected = { newStatus ->
                        onItemStatusChange?.invoke(itemForStatusDialog!!, newStatus)
                        itemForStatusDialog = null
                    },
                    onDismiss = { itemForStatusDialog = null }
                )
            }
        }
    }
}
