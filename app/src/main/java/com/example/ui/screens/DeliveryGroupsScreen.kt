package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DeliveryGroup
import com.example.data.model.Voucher
import com.example.data.remote.PublicAccount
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun defaultGroupName(): String {
    val dateStr = SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date())
    return "Tournée du $dateStr"
}

@Composable
fun DeliveryGroupsQuickStrip(
    groups: List<DeliveryGroup>,
    allVouchers: List<Voucher>,
    onOpenGroup: (DeliveryGroup) -> Unit,
    onCreateNewGroup: () -> Unit,
    canCreateGroup: Boolean = true,
    currentUserId: String = "",
    modifier: Modifier = Modifier
) {
    if (groups.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.FolderSpecial, contentDescription = null, tint = FranceBlue, modifier = Modifier.size(15.dp))
                Text(
                    text = "Groupes de livraison (${groups.size})",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
            if (canCreateGroup) {
                TextButton(
                    onClick = onCreateNewGroup,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("quick_strip_new_group_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = FranceBlue, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Nouveau", fontSize = 11.sp, color = FranceBlue, fontWeight = FontWeight.Bold)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            groups.forEach { group ->
                val resolved = remember(group, allVouchers) { group.resolveVouchers(allVouchers) }
                val total = resolved.size
                val delivered = resolved.count { Voucher.normalizeStatus(it.status) == "LIVRE" }
                val remaining = total - delivered
                val progress = if (total > 0) delivered.toFloat() / total.toFloat() else 0f
                val done = total > 0 && remaining == 0

                Surface(
                    onClick = { onOpenGroup(group) },
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianCard,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (done) EmeraldSuccess.copy(alpha = 0.65f) else FranceBlue.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .width(188.dp)
                        .heightIn(min = 68.dp)
                        .testTag("delivery_group_chip_${group.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = group.name,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (done) "Terminé" else "$remaining rest.",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (done) EmeraldSuccess else SafetyOrange
                            )
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                            color = if (done) EmeraldSuccess else FranceBlue,
                            trackColor = ObsidianSurface
                        )
                        val isRecipient = currentUserId.isNotBlank() && group.sharedToUserId.equals(currentUserId, ignoreCase = true)
                        Text(
                            text = buildString {
                                append("$delivered livré(s) / $total bon(s)")
                                if (isRecipient && group.sentByName.isNotBlank()) append(" • De ${group.sentByName}")
                                else if (!isRecipient && group.sharedToName.isNotBlank()) append(" • Vers ${group.sharedToName}")
                                else if (group.sentByName.isNotBlank()) append(" • De ${group.sentByName}")
                            },
                            fontSize = 10.sp,
                            color = if (isRecipient && group.sentByName.isNotBlank()) FranceBlue else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CreateDeliveryGroupDialog(
    preselectedVouchers: List<Voucher>,
    allVouchers: List<Voucher>,
    onConfirm: (name: String, selected: List<Voucher>) -> Unit,
    onDismiss: () -> Unit
) {
    var groupName by remember { mutableStateOf(defaultGroupName()) }
    var search by remember { mutableStateOf("") }
    var chosenIds by remember {
        mutableStateOf(preselectedVouchers.map { it.id }.toSet())
    }
    val pickerCandidates = remember(allVouchers, search) {
        val activeFirst = DeliveryGroup.sortVouchersForDelivery(allVouchers)
        if (search.isBlank()) activeFirst
        else activeFirst.filter {
            it.trackingNumber.contains(search, ignoreCase = true) ||
                it.recipientName.contains(search, ignoreCase = true) ||
                it.senderName.contains(search, ignoreCase = true) ||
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
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(18.dp),
            color = ObsidianCard,
            border = BorderStroke(1.dp, FranceBlue.copy(alpha = 0.5f))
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.FolderSpecial, contentDescription = null, tint = FranceBlue, modifier = Modifier.size(22.dp))
                        Text("Créer un groupe", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer", tint = TextSecondary)
                    }
                }

                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Nom du groupe", fontSize = 12.sp) },
                    placeholder = { Text("Ex : Tournée Casa Matin", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("create_group_name_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FranceBlue,
                        unfocusedBorderColor = ObsidianSurface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )

                Text(
                    text = "Bons sélectionnés : ${chosenIds.size}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (chosenIds.isEmpty()) AmberWarning else EmeraldSuccess
                )

                if (preselectedVouchers.isNotEmpty() && chosenIds.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        allVouchers.filter { chosenIds.contains(it.id) }.forEach { v ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = SafetyOrange.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, SafetyOrange.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "#${v.trackingNumber}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SafetyOrange,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Rechercher un code, ville ou nom...", fontSize = 12.sp, color = TextSecondary) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = FranceBlue, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (search.isNotBlank()) {
                            IconButton(onClick = { search = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Effacer", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("create_group_search_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FranceBlue,
                        unfocusedBorderColor = ObsidianSurface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(pickerCandidates, key = { it.id }) { v ->
                        val checked = chosenIds.contains(v.id)
                        Surface(
                            onClick = {
                                chosenIds = if (checked) chosenIds - v.id else chosenIds + v.id
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (checked) FranceBlue.copy(alpha = 0.14f) else ObsidianElevated,
                            border = BorderStroke(1.dp, if (checked) FranceBlue else ObsidianSurface),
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
                                    colors = CheckboxDefaults.colors(checkedColor = FranceBlue)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "#${v.trackingNumber}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = SafetyOrange
                                        )
                                        Text(
                                            text = "${v.departureCity} → ${v.destinationCity}",
                                            fontSize = 11.sp,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "${v.recipientName.ifBlank { v.senderName }} • ${v.totalColis} colis",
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Annuler", color = TextSecondary)
                    }
                    Button(
                        onClick = {
                            val selected = allVouchers.filter { chosenIds.contains(it.id) }
                            onConfirm(groupName, selected)
                        },
                        enabled = chosenIds.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = FranceBlue),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("confirm_create_group_button")
                    ) {
                        Icon(Icons.Default.FolderSpecial, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Créer (${chosenIds.size})", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
fun DeliveryGroupsListDialog(
    groups: List<DeliveryGroup>,
    allVouchers: List<Voucher>,
    onSelectGroup: (DeliveryGroup) -> Unit,
    onCreateNewGroup: () -> Unit,
    onDeleteGroup: (DeliveryGroup) -> Unit,
    onDismiss: () -> Unit,
    canCreateGroup: Boolean = true,
    currentUserId: String = "",
    canSendGroup: Boolean = false,
    eligibleAccounts: List<PublicAccount> = emptyList(),
    isLoadingEligibleAccounts: Boolean = false,
    eligibleAccountsError: String? = null,
    onLoadEligibleAccounts: () -> Unit = {},
    onSendGroupToAccount: (DeliveryGroup, PublicAccount) -> Unit = { _, _ -> }
) {
    var groupToSend by remember { mutableStateOf<DeliveryGroup?>(null) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 600.dp),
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.LocalShipping, contentDescription = null, tint = FranceBlue, modifier = Modifier.size(22.dp))
                        Text("Groupes de livraison", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer", tint = TextSecondary)
                    }
                }

                if (canCreateGroup) {
                    Button(
                        onClick = onCreateNewGroup,
                        colors = ButtonDefaults.buttonColors(containerColor = FranceBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("groups_dialog_new_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Créer un nouveau groupe", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }

                if (groups.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.FolderSpecial, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(40.dp))
                        Text("Aucun groupe pour le moment", fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(
                            "Sélectionnez des bons dans la liste ou cliquez sur Créer un nouveau groupe pour suivre vos livraisons.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(groups, key = { it.id }) { group ->
                            val resolved = remember(group, allVouchers) { group.resolveVouchers(allVouchers) }
                            val total = resolved.size
                            val delivered = resolved.count { Voucher.normalizeStatus(it.status) == "LIVRE" }
                            val remaining = total - delivered
                            val progress = if (total > 0) delivered.toFloat() / total.toFloat() else 0f
                            val done = total > 0 && remaining == 0

                            Surface(
                                onClick = { onSelectGroup(group) },
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianElevated,
                                border = BorderStroke(1.dp, if (done) EmeraldSuccess.copy(alpha = 0.5f) else ObsidianSurface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text(group.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        LinearProgressIndicator(
                                            progress = { progress },
                                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                            color = if (done) EmeraldSuccess else FranceBlue,
                                            trackColor = ObsidianSurface
                                        )
                                        Text(
                                            text = if (done) "Tous les $total bon(s) sont livrés !" else "$remaining restant(s) • $delivered livré(s) / $total bon(s)",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (done) EmeraldSuccess else TextSecondary
                                        )
                                        val isRecipient = currentUserId.isNotBlank() && group.sharedToUserId.equals(currentUserId, ignoreCase = true)
                                        if (group.sentByName.isNotBlank() || group.sharedToName.isNotBlank()) {
                                            Text(
                                                text = if (isRecipient && group.sentByName.isNotBlank()) {
                                                    "Reçu de ${group.sentByName}"
                                                } else if (!isRecipient && group.sharedToName.isNotBlank()) {
                                                    "Envoyé à ${group.sharedToName}"
                                                } else {
                                                    "Envoyé par ${group.sentByName}"
                                                },
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isRecipient) FranceBlue else EmeraldSuccess,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (canSendGroup) {
                                        IconButton(
                                            onClick = {
                                                groupToSend = group
                                                onLoadEligibleAccounts()
                                            },
                                            modifier = Modifier.testTag("send_group_btn_${group.id}")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.Send,
                                                contentDescription = "Envoyer à un compte",
                                                tint = FranceBlue,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteGroup(group) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Supprimer le groupe", tint = RoseDanger, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (groupToSend != null) {
        SendDeliveryGroupDialog(
            group = groupToSend!!,
            eligibleAccounts = eligibleAccounts,
            isLoading = isLoadingEligibleAccounts,
            errorMessage = eligibleAccountsError,
            onRefresh = onLoadEligibleAccounts,
            onSelectAccount = { target ->
                onSendGroupToAccount(groupToSend!!, target)
                groupToSend = null
            },
            onDismiss = { groupToSend = null }
        )
    }
}

@Composable
fun DeliveryGroupDetailDialog(
    group: DeliveryGroup,
    allVouchers: List<Voucher>,
    canViewAmounts: (Voucher) -> Boolean,
    onBack: () -> Unit,
    onMarkDelivered: (Voucher) -> Unit,
    onRestorePending: (Voucher) -> Unit,
    onOpenVoucherReceipt: (Voucher) -> Unit,
    onAddVouchers: (List<Voucher>) -> Unit,
    onRemoveVoucher: (Voucher) -> Unit,
    onRenameGroup: (String) -> Unit,
    onDeleteGroup: () -> Unit,
    currentUserId: String = "",
    canSendGroup: Boolean = false,
    eligibleAccounts: List<PublicAccount> = emptyList(),
    isLoadingEligibleAccounts: Boolean = false,
    eligibleAccountsError: String? = null,
    onLoadEligibleAccounts: () -> Unit = {},
    onSendGroupToAccount: (PublicAccount) -> Unit = {}
) {
    BackHandler { onBack() }

    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showSendDialog by remember { mutableStateOf(false) }

    val resolvedAll = remember(group, allVouchers) { group.resolveVouchers(allVouchers) }
    val totalCount = resolvedAll.size
    val deliveredCount = resolvedAll.count { Voucher.normalizeStatus(it.status) == "LIVRE" }
    val remainingCount = totalCount - deliveredCount
    val progress = if (totalCount > 0) deliveredCount.toFloat() / totalCount.toFloat() else 0f

    val filtered = remember(resolvedAll, searchQuery) {
        if (searchQuery.isBlank()) resolvedAll
        else resolvedAll.filter {
            it.trackingNumber.contains(searchQuery, ignoreCase = true) ||
                it.recipientName.contains(searchQuery, ignoreCase = true) ||
                it.senderName.contains(searchQuery, ignoreCase = true) ||
                it.destinationCity.contains(searchQuery, ignoreCase = true)
        }
    }
    val remainingList = remember(filtered) { filtered.filterNot { Voucher.normalizeStatus(it.status) == "LIVRE" } }
    val deliveredList = remember(filtered) { filtered.filter { Voucher.normalizeStatus(it.status) == "LIVRE" } }

    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianDarkest)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("delivery_group_detail_screen")
        ) {
            // Top bar
            Surface(color = ObsidianCard, tonalElevation = 4.dp) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("group_detail_back_btn")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = TextPrimary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = group.name,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (totalCount > 0 && remainingCount == 0) {
                                    "Tournée terminée • $deliveredCount/$totalCount livrés"
                                } else {
                                    "$remainingCount restant(s) • $deliveredCount livré(s) / $totalCount"
                                },
                                fontSize = 11.5.sp,
                                color = if (totalCount > 0 && remainingCount == 0) EmeraldSuccess else SafetyOrange,
                                fontWeight = FontWeight.SemiBold
                            )
                            val isRecipient = currentUserId.isNotBlank() && group.sharedToUserId.equals(currentUserId, ignoreCase = true)
                            if (group.sentByName.isNotBlank() || group.sharedToName.isNotBlank()) {
                                Text(
                                    text = if (isRecipient && group.sentByName.isNotBlank()) {
                                        "Reçu de ${group.sentByName}"
                                    } else if (!isRecipient && group.sharedToName.isNotBlank()) {
                                        "Envoyé à ${group.sharedToName}"
                                    } else {
                                        "Envoyé par ${group.sentByName}"
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRecipient) FranceBlue else EmeraldSuccess,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (canSendGroup) {
                            IconButton(
                                onClick = {
                                    showSendDialog = true
                                    onLoadEligibleAccounts()
                                },
                                modifier = Modifier.testTag("group_detail_send_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Envoyer à un compte", tint = FranceBlue, modifier = Modifier.size(20.dp))
                            }
                        }
                        IconButton(onClick = { showAddDialog = true }, modifier = Modifier.testTag("group_add_vouchers_btn")) {
                            Icon(Icons.Default.Add, contentDescription = "Ajouter des bons", tint = FranceBlue)
                        }
                        IconButton(onClick = { showRenameDialog = true }, modifier = Modifier.testTag("group_rename_btn")) {
                            Icon(Icons.Default.Edit, contentDescription = "Renommer", tint = TextSecondary, modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { showDeleteConfirm = true }, modifier = Modifier.testTag("group_delete_btn")) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Supprimer le groupe", tint = RoseDanger, modifier = Modifier.size(20.dp))
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (totalCount > 0 && remainingCount == 0) EmeraldSuccess else FranceBlue,
                        trackColor = ObsidianSurface
                    )
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Chercher un bon dans ce groupe...", fontSize = 12.sp, color = TextSecondary) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (searchQuery.isNotBlank()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Effacer", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("group_detail_search_input"),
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
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (resolvedAll.isEmpty()) {
                    item(key = "empty_group") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.LocalShipping, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(38.dp))
                                Text("Ce groupe est vide", fontWeight = FontWeight.Bold, color = TextPrimary)
                                Button(
                                    onClick = { showAddDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = FranceBlue),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ajouter des bons", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                if (remainingList.isNotEmpty()) {
                    item(key = "header_remaining") {
                        Text(
                            text = "À livrer (${remainingList.size})",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = SafetyOrange,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                        )
                    }
                    items(remainingList, key = { "rem_${it.id}" }) { voucher ->
                        GroupVoucherCard(
                            voucher = voucher,
                            isDelivered = false,
                            showAmounts = canViewAmounts(voucher),
                            onClick = { onOpenVoucherReceipt(voucher) },
                            onPrimaryAction = { onMarkDelivered(voucher) },
                            onRemoveFromGroup = { onRemoveVoucher(voucher) }
                        )
                    }
                }

                if (deliveredList.isNotEmpty()) {
                    item(key = "header_delivered") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (remainingList.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                HorizontalDivider(color = ObsidianSurface, thickness = 1.dp)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Livrés (${deliveredList.size}) — rangés en bas",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldSuccess
                                )
                            }
                        }
                    }
                    items(deliveredList, key = { "del_${it.id}" }) { voucher ->
                        GroupVoucherCard(
                            voucher = voucher,
                            isDelivered = true,
                            showAmounts = canViewAmounts(voucher),
                            onClick = { onOpenVoucherReceipt(voucher) },
                            onPrimaryAction = { onRestorePending(voucher) },
                            onRemoveFromGroup = { onRemoveVoucher(voucher) }
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    if (showAddDialog) {
        val available = remember(group, allVouchers) {
            allVouchers.filterNot { group.containsVoucher(it) }
        }
        CreateDeliveryGroupDialog(
            preselectedVouchers = emptyList(),
            allVouchers = available,
            onConfirm = { _, picked ->
                onAddVouchers(picked)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false }
        )
    }

    if (showRenameDialog) {
        var newName by remember { mutableStateOf(group.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = ObsidianCard,
            title = { Text("Renommer le groupe", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FranceBlue,
                        unfocusedBorderColor = ObsidianSurface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameGroup(newName)
                        showRenameDialog = false
                    },
                    enabled = newName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = FranceBlue)
                ) { Text("Enregistrer", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Annuler", color = TextSecondary) }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = ObsidianCard,
            title = { Text("Supprimer ce groupe ?", color = RoseDanger, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Le groupe « ${group.name} » sera supprimé, mais tous les bons restent enregistrés normalement dans l'application et sur Google Sheets.",
                    color = TextPrimary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteGroup()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseDanger)
                ) { Text("Supprimer", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Annuler", color = TextSecondary) }
            }
        )
    }

    if (showSendDialog) {
        SendDeliveryGroupDialog(
            group = group,
            eligibleAccounts = eligibleAccounts,
            isLoading = isLoadingEligibleAccounts,
            errorMessage = eligibleAccountsError,
            onRefresh = onLoadEligibleAccounts,
            onSelectAccount = { target ->
                onSendGroupToAccount(target)
                showSendDialog = false
            },
            onDismiss = { showSendDialog = false }
        )
    }
}

@Composable
private fun GroupVoucherCard(
    voucher: Voucher,
    isDelivered: Boolean,
    showAmounts: Boolean,
    onClick: () -> Unit,
    onPrimaryAction: () -> Unit,
    onRemoveFromGroup: () -> Unit
) {
    val payColor = when (voucher.paymentStatus) {
        "PAYE" -> EmeraldSuccess
        "AVANCE" -> AmberWarning
        else -> RoseDanger
    }
    val payLabel = when (voucher.paymentStatus) {
        "PAYE" -> if (showAmounts) "PAYÉ • ${Formatters.formatCurrency(voucher.totalPrice, voucher.displayCurrency)}" else "PAYÉ"
        "AVANCE" -> if (showAmounts) "RESTE ${Formatters.formatCurrency(voucher.remainingAmount, voucher.displayCurrency)}" else "AVANCE"
        else -> if (showAmounts) "À PAYER • ${Formatters.formatCurrency(voucher.remainingAmount, voucher.displayCurrency)}" else "NON PAYÉ"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isDelivered) 0.72f else 1f)
            .clickable { onClick() }
            .testTag("group_voucher_card_${voucher.trackingNumber}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = if (isDelivered) ObsidianElevated else ObsidianCard),
        border = BorderStroke(1.dp, if (isDelivered) EmeraldSuccess.copy(alpha = 0.4f) else ObsidianSurface)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (isDelivered) EmeraldSuccess else SafetyOrange)
                    )
                    Text(
                        text = "#${voucher.trackingNumber}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        color = if (isDelivered) EmeraldSuccess else SafetyOrange,
                        textDecoration = if (isDelivered) TextDecoration.LineThrough else TextDecoration.None
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = payColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, payColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = payLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = payColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    IconButton(onClick = onRemoveFromGroup) {
                        Icon(Icons.Default.Close, contentDescription = "Retirer du groupe", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${voucher.departureCity} → ${voucher.destinationCity} • ${voucher.totalColis} colis (${voucher.totalWeightKg} kg)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(voucher.recipientName.ifBlank { voucher.senderName })
                        if (voucher.recipientPhone.isNotBlank()) append(" • ${voucher.recipientPhone}")
                    },
                    fontSize = 11.5.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AnimatedVisibility(visible = !isDelivered) {
                Button(
                    onClick = onPrimaryAction,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("mark_group_voucher_delivered_${voucher.trackingNumber}")
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("MARQUER LIVRÉ", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, color = Color.White)
                }
            }

            AnimatedVisibility(visible = isDelivered) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("✓ Livré", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = EmeraldSuccess)
                    TextButton(
                        onClick = onPrimaryAction,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("restore_group_voucher_${voucher.trackingNumber}")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Remettre à livrer", fontSize = 11.sp, color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
fun SendDeliveryGroupDialog(
    group: DeliveryGroup,
    eligibleAccounts: List<PublicAccount>,
    isLoading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onSelectAccount: (PublicAccount) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 520.dp),
            shape = RoundedCornerShape(18.dp),
            color = ObsidianCard,
            border = BorderStroke(1.dp, FranceBlue.copy(alpha = 0.5f))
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = FranceBlue, modifier = Modifier.size(20.dp))
                        Column {
                            Text("Envoyer le groupe", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            Text(group.name, fontSize = 11.5.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer", tint = TextSecondary)
                    }
                }

                Text(
                    text = "Choisissez le compte actif qui recevra ce groupe pour le gérer :",
                    fontSize = 11.5.sp,
                    color = TextSecondary
                )

                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = FranceBlue, modifier = Modifier.size(30.dp))
                        }
                    }
                    !errorMessage.isNullOrBlank() -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(errorMessage, fontSize = 12.sp, color = RoseDanger)
                            OutlinedButton(
                                onClick = onRefresh,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Réessayer", color = FranceBlue, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    eligibleAccounts.isEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Aucun autre compte actif trouvé", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.sp)
                            Text(
                                "Vérifiez que le compte destinataire est bien au statut ACTIF sur Google Sheets.",
                                fontSize = 11.5.sp,
                                color = TextSecondary
                            )
                            OutlinedButton(
                                onClick = onRefresh,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Actualiser", color = FranceBlue)
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(eligibleAccounts, key = { it.userId }) { account ->
                                Surface(
                                    onClick = { onSelectAccount(account) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = ObsidianElevated,
                                    border = BorderStroke(1.dp, FranceBlue.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .testTag("send_group_target_${account.userId}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(FranceBlue.copy(alpha = 0.18f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = account.fullName.take(1).uppercase(),
                                                color = FranceBlue,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 14.sp
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(account.fullName, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = buildString {
                                                    if (account.agencyCity.isNotBlank()) append(account.agencyCity)
                                                    if (account.status.isNotBlank()) {
                                                        if (isNotEmpty()) append(" • ")
                                                        append(account.status)
                                                    }
                                                },
                                                fontSize = 11.sp,
                                                color = TextSecondary,
                                                maxLines = 1
                                            )
                                        }
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = FranceBlue, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
