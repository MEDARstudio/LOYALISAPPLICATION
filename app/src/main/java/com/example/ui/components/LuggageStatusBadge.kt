package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.VoucherItem
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

enum class LuggageStatus(
    val code: String,
    val labelFr: String,
    val labelEn: String,
    val icon: ImageVector,
    val color: Color
) {
    PENDING(
        code = "PENDING",
        labelFr = "En attente",
        labelEn = "Pending",
        icon = Icons.Default.HourglassTop,
        color = AmberWarning
    ),
    LOADED(
        code = "LOADED",
        labelFr = "Chargé",
        labelEn = "Loaded",
        icon = Icons.Default.LocalShipping,
        color = Color(0xFF38BDF8) // Sky blue
    ),
    DELIVERED(
        code = "DELIVERED",
        labelFr = "Livré",
        labelEn = "Delivered",
        icon = Icons.Default.CheckCircle,
        color = EmeraldSuccess
    );

    companion object {
        fun fromString(statusStr: String): LuggageStatus {
            val upper = statusStr.trim().uppercase()
            return when {
                upper in listOf("DELIVERED", "LIVRE", "LIVRÉ") -> DELIVERED
                upper in listOf("LOADED", "CHARGE", "CHARGÉ", "EN_TRANSIT", "ARRIVE_AGENCE") -> LOADED
                else -> PENDING
            }
        }
    }
}

/**
 * Visual status badge for individual luggage bond items.
 * Displays distinctive colors and iconography for Pending, Loaded, and Delivered states.
 */
@Composable
fun LuggageStatusBadge(
    status: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    isCompact: Boolean = false,
    showEnglishSubtext: Boolean = true
) {
    val luggageStatus = LuggageStatus.fromString(status)
    val baseColor = luggageStatus.color

    val shape = RoundedCornerShape(8.dp)
    val clickModifier = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else Modifier

    Surface(
        modifier = modifier
            .then(clickModifier)
            .testTag("luggage_status_badge_${luggageStatus.code.lowercase()}"),
        shape = shape,
        color = baseColor.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, baseColor.copy(alpha = 0.55f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 4.dp else 5.dp),
            modifier = Modifier.padding(
                horizontal = if (isCompact) 6.dp else 8.dp,
                vertical = if (isCompact) 2.dp else 4.dp
            )
        ) {
            Icon(
                imageVector = luggageStatus.icon,
                contentDescription = luggageStatus.labelFr,
                tint = baseColor,
                modifier = Modifier.size(if (isCompact) 11.dp else 13.dp)
            )

            Text(
                text = if (showEnglishSubtext && !isCompact) {
                    "${luggageStatus.labelFr} • ${luggageStatus.labelEn}"
                } else {
                    luggageStatus.labelFr
                },
                fontSize = if (isCompact) 9.5.sp else 11.sp,
                fontWeight = FontWeight.Bold,
                color = baseColor,
                maxLines = 1
            )
        }
    }
}

/**
 * Quick interactive dialog to change the status of a specific luggage item.
 */
@Composable
fun LuggageStatusSelectorDialog(
    item: VoucherItem,
    currentStatus: String,
    onStatusSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.LocalShipping,
                    contentDescription = null,
                    tint = SafetyOrange,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Suivi Bagage / Colis",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Article : ${item.quantity}x ${item.nature} (${if (item.weightKg > 0) "${item.weightKg} kg" else "Poids non précisé"})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    text = "Sélectionnez le nouveau statut d'acheminement de ce colis :",
                    fontSize = 11.5.sp,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(4.dp))

                LuggageStatus.values().forEach { st ->
                    val isSelected = LuggageStatus.fromString(currentStatus) == st
                    Surface(
                        onClick = { onStatusSelected(st.code) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) st.color.copy(alpha = 0.2f) else ObsidianElevated,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) st.color else ObsidianSurface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(st.color.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = st.icon,
                                        contentDescription = null,
                                        tint = st.color,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "${st.labelFr} (${st.labelEn})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (isSelected) st.color else TextPrimary
                                    )
                                    Text(
                                        text = when (st) {
                                            LuggageStatus.PENDING -> "Colis enregistré en agence de départ"
                                            LuggageStatus.LOADED -> "Chargé dans le véhicule / En acheminement"
                                            LuggageStatus.DELIVERED -> "Remis au destinataire final"
                                        },
                                        fontSize = 10.sp,
                                        color = TextSecondary
                                    )
                                }
                            }

                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Sélectionné",
                                    tint = st.color,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Fermer", color = TextSecondary)
            }
        },
        containerColor = ObsidianCard
    )
}
