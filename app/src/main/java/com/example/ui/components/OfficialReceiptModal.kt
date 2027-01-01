package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.model.AgencyConfig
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
import com.example.util.Formatters
import com.example.util.PhotoStorageHelper
import com.example.util.VoucherImageFormat
import com.example.util.VoucherShareHelper
import java.io.File
import org.json.JSONArray

/**
 * 4 modes d'affichage demandés par le client :
 * 1. Bon Application (mode interactif d'origine, affiché en premier au clic sur un bon)
 * 2. Ticket Thermique (58mm / 80mm pour rouleaux de caisse)
 * 3. Bon Standard (format carte commerciale haute qualité)
 * 4. Format A4 (document A4 officiel complet)
 */
enum class VoucherReceiptTab(val label: String, val shortDesc: String) {
    APP_BON("📱 Bon Application", "Affichage interactif complet"),
    TICKET("🧾 Petit Ticket", "Rouleau thermique 58/80mm"),
    STANDARD("📋 Bon Standard", "Carte commerciale HD"),
    A4("📄 Format A4", "Document officiel A4")
}

@Composable
fun OfficialReceiptModal(
    voucher: Voucher,
    config: AgencyConfig,
    onDismiss: () -> Unit,
    onEditVoucher: ((Voucher) -> Unit)? = null,
    onUpdatePhotos: ((bonReelPhotoUri: String?, casePhotosJson: String) -> Unit)? = null,
    onSavePickupCin: ((pickupCin: String, markDelivered: Boolean) -> Unit)? = null,
    onAssignNationalTransfer: (() -> Unit)? = null,
    canSeeAmounts: Boolean = true
) {
    val context = LocalContext.current
    val items = voucher.parseItems()

    // Par défaut : l'application s'ouvre sur le "Bon Application" natif au premier clic !
    var currentTab by remember { mutableStateOf(VoucherReceiptTab.APP_BON) }
    var showShareChoiceDialog by remember { mutableStateOf(false) }
    var showPickupCinDialog by remember { mutableStateOf(false) }
    var phoneChoiceTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var fullScreenPhotoPath by remember { mutableStateOf<String?>(null) }

    // Bitmaps générés paresseusement selon le besoin
    val ticketBitmap: Bitmap? = remember(currentTab, voucher, canSeeAmounts) {
        if (currentTab == VoucherReceiptTab.TICKET) {
            VoucherShareHelper.generateReceiptTicketBitmap(context, voucher, config, canSeeAmounts)
        } else null
    }
    val standardBitmap: Bitmap? = remember(currentTab, voucher, canSeeAmounts) {
        if (currentTab == VoucherReceiptTab.STANDARD) {
            VoucherShareHelper.generateStandardBonBitmap(context, voucher, config, canSeeAmounts)
        } else null
    }
    val a4Bitmap: Bitmap? = remember(currentTab, voucher, canSeeAmounts) {
        if (currentTab == VoucherReceiptTab.A4) {
            VoucherShareHelper.generateA4DocumentBitmap(context, voucher, config, canSeeAmounts)
        } else null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.95f)
                .clip(RoundedCornerShape(18.dp))
                .testTag("official_receipt_modal"),
            color = ObsidianCard,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
            ) {
                // ==========================================
                // 1. EN-TÊTE FIXE DU MODAL
                // ==========================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.logo_app),
                            contentDescription = "Logo Loyalis Trans",
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Fit
                        )
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "LOYALIS",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 15.sp,
                                    color = TextPrimary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "TRANS",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 15.sp,
                                    color = SafetyOrange
                                )
                            }
                            Text(
                                text = "Bon N° ${voucher.trackingNumber}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = SafetyOrange
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer", tint = TextSecondary)
                    }
                }

                // ==========================================
                // 2. SÉLECTEUR FIXE DES 4 VERSIONS (ONGLETS)
                // ==========================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VoucherReceiptTab.values().forEach { tab ->
                        val isSelected = currentTab == tab
                        FilterChip(
                            selected = isSelected,
                            onClick = { currentTab = tab },
                            label = {
                                Text(
                                    text = tab.label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SafetyOrange,
                                selectedLabelColor = Color.White,
                                containerColor = ObsidianElevated,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }

                HorizontalDivider(color = ObsidianSurface, thickness = 1.dp)

                // ==========================================
                // 3. ZONE PRINCIPALE DÉFILABLE (INCLUANT LE BON ET LES 4 BOUTONS)
                // Tout défile ensemble : le bon, le code-barres et les 4 boutons en dessous
                // ==========================================
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianDarkest)
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(12.dp)
                ) {
                    when (currentTab) {
                        // VUE 1 : BON D'APPLICATION NATIF (Interactivité, clarté, 100% lisible)
                        VoucherReceiptTab.APP_BON -> {
                            NativeAppVoucherView(
                                voucher = voucher,
                                config = config,
                                items = items,
                                context = context,
                                onPhoneClick = { label, phone ->
                                    if (phone.isNotBlank()) {
                                        phoneChoiceTarget = label to phone
                                    } else {
                                        Toast.makeText(context, "Aucun numéro renseigné.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onUpdatePhotos = onUpdatePhotos,
                                onPreviewPhoto = { path -> fullScreenPhotoPath = path },
                                onOpenPickupCin = if (onSavePickupCin != null) ({ showPickupCinDialog = true }) else null,
                                canSeeAmounts = canSeeAmounts
                            )
                        }

                        // VUE 2 : PETIT TICKET THERMIQUE (58/80mm)
                        VoucherReceiptTab.TICKET -> {
                            ImagePreviewContainer(
                                bitmap = ticketBitmap,
                                label = "🧾 Petit Ticket Thermique (58mm / 80mm)",
                                hint = "Optimisé pour imprimantes à rouleau thermique et WhatsApp rapide"
                            )
                        }

                        // VUE 3 : BON STANDARD COMMERCIAL
                        VoucherReceiptTab.STANDARD -> {
                            ImagePreviewContainer(
                                bitmap = standardBitmap,
                                label = "📋 Bon Commercial Standard (Haute Résolution)",
                                hint = "Format carte commerciale avec en-tête et cachet officiel"
                            )
                        }

                        // VUE 4 : DOCUMENT A4 OFFICIEL
                        VoucherReceiptTab.A4 -> {
                            ImagePreviewContainer(
                                bitmap = a4Bitmap,
                                label = "📄 Document Officiel Format A4 (1240 x 1754 px)",
                                hint = "Format complet A4 avec détail des articles et cachet d'entreprise"
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // ==========================================
                    // 4. LES 4 BOUTONS D'ACTION DIRECTEMENT SOUS LE CODE-BARRES / LE BON
                    // Intégrés dans la page défilable : visibles à 100%, glissement fluide
                    // ==========================================
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianSurface)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "ACTIONS SUR CE BON :",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = SafetyOrange
                            )

                            // Ligne 1 : Partager & Galerie
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (currentTab == VoucherReceiptTab.APP_BON) {
                                            showShareChoiceDialog = true
                                        } else {
                                            val fmt = when (currentTab) {
                                                VoucherReceiptTab.TICKET -> VoucherImageFormat.TICKET_THERMIQUE
                                                VoucherReceiptTab.STANDARD -> VoucherImageFormat.BON_STANDARD
                                                VoucherReceiptTab.A4 -> VoucherImageFormat.DOCUMENT_A4
                                                else -> VoucherImageFormat.BON_STANDARD
                                            }
                                            VoucherShareHelper.shareVoucherImage(context, voucher, fmt, config)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .heightIn(min = 46.dp)
                                        .testTag("receipt_share_image_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366)),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (currentTab == VoucherReceiptTab.APP_BON) "Partager..." else "Partager",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        val bitmapToSave = when (currentTab) {
                                            VoucherReceiptTab.TICKET -> ticketBitmap ?: VoucherShareHelper.generateReceiptTicketBitmap(context, voucher, config)
                                            VoucherReceiptTab.STANDARD -> standardBitmap ?: VoucherShareHelper.generateStandardBonBitmap(context, voucher, config)
                                            VoucherReceiptTab.A4 -> a4Bitmap ?: VoucherShareHelper.generateA4DocumentBitmap(context, voucher, config)
                                            VoucherReceiptTab.APP_BON -> VoucherShareHelper.generateStandardBonBitmap(context, voucher, config)
                                        }
                                        val title = "Loyalis_${voucher.trackingNumber}_${currentTab.name.lowercase()}"
                                        val saved = VoucherShareHelper.saveBitmapToGallery(context, bitmapToSave, title)
                                        if (saved) {
                                            Toast.makeText(context, "Image enregistrée dans la Galerie !", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Erreur sauvegarde galerie.", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 46.dp)
                                        .testTag("receipt_save_image_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, SafetyOrange)
                                ) {
                                    Icon(Icons.Default.FileDownload, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Galerie",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Ligne 2 : PDF + Colis & Imprimer (sans texte)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val fmt = when (currentTab) {
                                            VoucherReceiptTab.TICKET -> VoucherImageFormat.TICKET_THERMIQUE
                                            VoucherReceiptTab.STANDARD -> VoucherImageFormat.BON_STANDARD
                                            VoucherReceiptTab.A4 -> VoucherImageFormat.DOCUMENT_A4
                                            VoucherReceiptTab.APP_BON -> VoucherImageFormat.BON_STANDARD
                                        }
                                        VoucherShareHelper.shareVoucherPdfWithParcelPhotos(context, voucher, config, fmt)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .testTag("receipt_share_pdf_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = RoseDanger),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "PDF + Colis",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        val fmt = when (currentTab) {
                                            VoucherReceiptTab.TICKET -> VoucherImageFormat.TICKET_THERMIQUE
                                            VoucherReceiptTab.STANDARD -> VoucherImageFormat.BON_STANDARD
                                            VoucherReceiptTab.A4 -> VoucherImageFormat.DOCUMENT_A4
                                            VoucherReceiptTab.APP_BON -> VoucherImageFormat.BON_STANDARD
                                        }
                                        VoucherShareHelper.shareVoucherImage(context, voucher, fmt, config)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .testTag("receipt_print_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, SafetyOrange)
                                ) {
                                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp), tint = SafetyOrange)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Imprimer HD",
                                        fontSize = 12.sp,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Ligne 3 : Modifier / Compléter le bon (réservé propriétaire / Super User / Admin)
                            if (onEditVoucher != null) {
                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onEditVoucher(voucher)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("receipt_edit_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, SafetyOrange.copy(alpha = 0.6f))
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = SafetyOrange)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Modifier / Compléter ce bon",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SafetyOrange,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Ligne 4 : Transport Externe National (Étape 2 — disponible même sur le bon d'un autre agent)
                            if (onAssignNationalTransfer != null) {
                                OutlinedButton(
                                    onClick = onAssignNationalTransfer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("receipt_national_transfer_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, NationalPurple.copy(alpha = 0.7f))
                                ) {
                                    Icon(Icons.Default.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp), tint = NationalPurple)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (voucher.hasNationalTransfer) {
                                            "Transport National (${voucher.nationalTransferId.ifBlank { voucher.nationalCarrierName }})"
                                        } else {
                                            "Ajouter Transport Externe National"
                                        },
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NationalPurple,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(48.dp))
                }
            }
        }
    }

    // Modal de choix du format digital haute qualité (images seules + photos des colis, sans texte ni bon manuscrit)
    if (showShareChoiceDialog) {
        val parcelPhotoCount = remember(voucher.casePhotosJson) {
            val nowMs = System.currentTimeMillis()
            PhotoStorageHelper.parseParcelPhotoPaths(voucher.casePhotosJson).count { path ->
                if (PhotoStorageHelper.isRemoteUrl(path)) {
                    true
                } else {
                    val f = File(path)
                    f.exists() && !PhotoStorageHelper.isParcelPhotoExpired(f, nowMs)
                }
            }
        }
        AlertDialog(
            onDismissRequest = { showShareChoiceDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = SafetyOrange)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Partager le Bon Digital (HD)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (parcelPhotoCount > 0) {
                            "Bon digital haute qualité + $parcelPhotoCount photo(s) des colis (sans photo du bon manuscrit ni texte)."
                        } else {
                            "Bon digital haute qualité seul (sans photo du bon manuscrit ni texte)."
                        },
                        fontSize = 12.sp,
                        color = TextSecondary
                    )

                    // Option 1 (Recommandée) : Bon Standard HD
                    Surface(
                        onClick = {
                            showShareChoiceDialog = false
                            VoucherShareHelper.shareVoucherImage(context, voucher, VoucherImageFormat.BON_STANDARD, config)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianSurface,
                        border = androidx.compose.foundation.BorderStroke(1.2.dp, SafetyOrange.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("📋 Bon Commercial Standard (HD • Recommandé)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SafetyOrange)
                            Text("Image haute qualité avec détails, QR code et cachet", fontSize = 10.sp, color = TextSecondary)
                        }
                    }

                    // Option 2 : Ticket Thermique HD
                    Surface(
                        onClick = {
                            showShareChoiceDialog = false
                            VoucherShareHelper.shareVoucherImage(context, voucher, VoucherImageFormat.TICKET_THERMIQUE, config)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianSurface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianElevated),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("🧾 Petit Ticket Thermique (HD)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                            Text("Format 58/80mm haute netteté pour WhatsApp ou rouleau", fontSize = 10.sp, color = TextSecondary)
                        }
                    }

                    // Option 3 : Format A4 HD
                    Surface(
                        onClick = {
                            showShareChoiceDialog = false
                            VoucherShareHelper.shareVoucherImage(context, voucher, VoucherImageFormat.DOCUMENT_A4, config)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianSurface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianElevated),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("📄 Document Format A4 (HD)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                            Text("Format A4 officiel haute résolution avec tableau d'articles", fontSize = 10.sp, color = TextSecondary)
                        }
                    }

                    // Option 4 : PDF complet (Bon Standard HD + Photos colis en pages suivantes)
                    Surface(
                        onClick = {
                            showShareChoiceDialog = false
                            VoucherShareHelper.shareVoucherPdfWithParcelPhotos(
                                context, voucher, config, VoucherImageFormat.BON_STANDARD
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianSurface,
                        border = androidx.compose.foundation.BorderStroke(1.2.dp, RoseDanger.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("share_dialog_pdf_option")
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("📕 Document PDF (Bon + Photos colis)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RoseDanger)
                            Text(
                                text = if (parcelPhotoCount > 0) {
                                    "1 fichier PDF : bon standard + $parcelPhotoCount page(s) photos colis"
                                } else {
                                    "1 fichier PDF haute qualité prêt à envoyer ou imprimer"
                                },
                                fontSize = 10.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                OutlinedButton(onClick = { showShareChoiceDialog = false }) {
                    Text("Annuler")
                }
            },
            containerColor = ObsidianCard
        )
    }

    // Choix Appel téléphonique normal ou WhatsApp (Expéditeur / Destinataire)
    if (phoneChoiceTarget != null) {
        val (targetLabel, targetPhone) = phoneChoiceTarget!!
        AlertDialog(
            onDismissRequest = { phoneChoiceTarget = null },
            title = {
                Text(
                    text = "Contacter $targetLabel",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = targetPhone,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = SafetyOrange
                    )
                    Surface(
                        onClick = {
                            phoneChoiceTarget = null
                            PhotoStorageHelper.launchWhatsAppCallOrChat(context, targetPhone, voucher.trackingNumber)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF25D366).copy(alpha = 0.16f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF25D366)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contact_whatsapp_option")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, tint = Color(0xFF25D366))
                            Column {
                                Text("WhatsApp", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF25D366))
                                Text("Appel ou message WhatsApp avec N° de suivi", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                    Surface(
                        onClick = {
                            phoneChoiceTarget = null
                            PhotoStorageHelper.launchPhoneCall(context, targetPhone)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = ObsidianSurface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contact_phone_option")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Phone, contentDescription = null, tint = EmeraldSuccess)
                            Column {
                                Text("Appel téléphonique normal", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                                Text("Ouvrir le clavier d'appel du téléphone", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                OutlinedButton(onClick = { phoneChoiceTarget = null }) {
                    Text("Annuler", color = TextPrimary)
                }
            },
            containerColor = ObsidianCard
        )
    }

    // Aperçu plein écran d'une photo jointe
    if (fullScreenPhotoPath != null) {
        val path = fullScreenPhotoPath!!
        val model: Any = if (PhotoStorageHelper.isRemoteUrl(path)) path else File(path)
        Dialog(
            onDismissRequest = { fullScreenPhotoPath = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { fullScreenPhotoPath = null }
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(model)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Aperçu photo du bon",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentScale = ContentScale.Fit
                )
                IconButton(
                    onClick = { fullScreenPhotoPath = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .background(ObsidianCard.copy(alpha = 0.8f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Fermer l'aperçu", tint = Color.White)
                }
            }
        }
    }

    // Saisie / modification de la CIN au retrait du colis
    if (showPickupCinDialog && onSavePickupCin != null) {
        PickupCinDialog(
            voucher = voucher,
            defaultMarkDelivered = Voucher.normalizeStatus(voucher.status) != "LIVRE",
            onDismiss = { showPickupCinDialog = false },
            onConfirm = { pickupCin, markDelivered ->
                onSavePickupCin(pickupCin, markDelivered)
                showPickupCinDialog = false
            }
        )
    }
}

/**
 * Composant affichant le Bon d'Application interactif d'origine :
 * Lisible, clair, structuré avec les cartes, le tableau de colis, le récapitulatif financier,
 * le code-barres scannable et le cachet de la société non déformé.
 */
@Composable
private fun NativeAppVoucherView(
    voucher: Voucher,
    config: AgencyConfig,
    items: List<com.example.data.model.VoucherItem>,
    context: Context,
    onPhoneClick: (label: String, phone: String) -> Unit,
    onUpdatePhotos: ((bonReelPhotoUri: String?, casePhotosJson: String) -> Unit)?,
    onPreviewPhoto: (String) -> Unit,
    onOpenPickupCin: (() -> Unit)?,
    canSeeAmounts: Boolean = true
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // En-tête Société
        Card(
            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo_app),
                        contentDescription = "Logo",
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("LOYALIS", fontWeight = FontWeight.Black, fontSize = 16.sp, color = TextPrimary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("TRANS", fontWeight = FontWeight.Black, fontSize = 16.sp, color = SafetyOrange)
                        }
                        Text("Transport de Marchandises & Messagerie Express", fontSize = 10.sp, color = TextSecondary)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = ObsidianSurface, thickness = 1.dp)
                Spacer(modifier = Modifier.height(6.dp))
                val receiptAddress = config.agencyAddress.ifBlank { "Quartier Al-Oussra Lotissement Marbouha, Rue 7 N°16, Aïn Chock, Casablanca" }
                val receiptPhone = config.agencyPhone.ifBlank { "+212 781-612019" }
                val receiptEmail = config.managerEmail.ifBlank { "loyalistrans@gmail.com" }
                Text("Siège Social : $receiptAddress", fontSize = 9.5.sp, color = TextSecondary)
                Text("Tél : $receiptPhone • Email : $receiptEmail", fontSize = 9.5.sp, color = SafetyOrange)
            }
        }

        // Bandeau Numéro de Suivi & Trajet
        Card(
            colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("N° DE SUIVI / BON", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                        Text(
                            text = voucher.trackingNumber,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = SafetyOrange
                        )
                    }

                    val receiptStatus = Voucher.normalizeStatus(voucher.status)
                    val receiptStatusColor = when (receiptStatus) {
                        "LIVRE" -> EmeraldSuccess
                        "ARRIVE_AGENCE" -> Color(0xFF38BDF8)
                        "EN_TRANSIT" -> SafetyOrange
                        "ANNULE" -> RoseDanger
                        else -> AmberWarning
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(receiptStatusColor.copy(alpha = 0.2f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = receiptStatus.replace("_", " "),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = receiptStatusColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("DÉPART", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                        Text(voucher.departureCity, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(16.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("DESTINATION", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                        Text(voucher.destinationCity, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text("Date d'émission : ${voucher.date} (${Formatters.formatDate(voucher.createdAt)})", fontSize = 10.sp, color = TextSecondary)
                Text(
                    text = "Créé par : ${voucher.creatorDisplayName}",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SafetyOrange
                )
            }
        }

        // Expéditeur & Destinataire
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Carte Expéditeur
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("EXPÉDITEUR", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
                    Text(voucher.senderName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
                    if (voucher.senderCin.isNotBlank()) {
                        Text("CIN: ${voucher.senderCin}", fontSize = 10.sp, color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    ContactPhoneChipRow(
                        phone = voucher.senderPhone,
                        testTag = "sender_contact_button",
                        onClick = { onPhoneClick("l'expéditeur (${voucher.senderName})", voucher.senderPhone) }
                    )
                    if (voucher.senderAddress.isNotBlank()) {
                        Text(voucher.senderAddress, fontSize = 9.sp, color = TextSecondary, maxLines = 1)
                    }
                }
            }

            // Carte Destinataire
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("DESTINATAIRE", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
                    Text(voucher.recipientName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
                    Text("Ville: ${voucher.destinationCity}", fontSize = 10.sp, color = TextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    ContactPhoneChipRow(
                        phone = voucher.recipientPhone,
                        testTag = "recipient_contact_button",
                        onClick = { onPhoneClick("le destinataire (${voucher.recipientName})", voucher.recipientPhone) }
                    )
                    if (voucher.recipientAddress.isNotBlank()) {
                        Text(voucher.recipientAddress, fontSize = 9.sp, color = TextSecondary, maxLines = 1)
                    }
                }
            }
        }

        // Remarque & Consigne Particulière (si renseignée)
        if (voucher.remarks.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = AmberWarning.copy(alpha = 0.16f)),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, AmberWarning),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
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
                            text = "REMARQUE / CONSIGNE PARTICULIÈRE :",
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

        // Tableau Détaillé des Colis / Articles
        Card(
            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Inventory2, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Détail des Colis & Articles", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                    Text("${voucher.totalColis} colis • ${voucher.totalWeightKg} kg", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = ObsidianSurface, thickness = 1.dp)
                Spacer(modifier = Modifier.height(6.dp))

                if (items.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("1x Colis Standard", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            Text("${voucher.totalWeightKg} kg", fontSize = 10.sp, color = TextSecondary)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (canSeeAmounts) Formatters.formatCurrency(voucher.totalPrice, voucher.currency) else "—",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (canSeeAmounts) TextPrimary else TextSecondary,
                            textAlign = TextAlign.End
                        )
                    }
                } else {
                    items.forEachIndexed { index, itm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${itm.quantity}x ${itm.nature}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = if (itm.weightKg > 0) "${itm.weightKg} kg" else "Poids non précisé",
                                    fontSize = 10.sp,
                                    color = TextSecondary
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Text(
                                text = if (canSeeAmounts) Formatters.formatCurrency(itm.price, voucher.currency) else "—",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (canSeeAmounts) TextPrimary else TextSecondary,
                                textAlign = TextAlign.End
                            )
                        }
                        if (index < items.size - 1) {
                            HorizontalDivider(color = ObsidianDarkest, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 2.dp))
                        }
                    }
                }
            }
        }

        // Récapitulatif Financier
        Card(
            colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (canSeeAmounts) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Total Facturé TTC :", fontSize = 12.sp, color = TextSecondary)
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Formatters.formatEuro(voucher.totalPriceEur), fontSize = 14.sp, fontWeight = FontWeight.Black, color = TextPrimary)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Avance versée :", fontSize = 11.sp, color = TextSecondary)
                        Text(Formatters.formatCurrency(voucher.advanceAmount, voucher.currency), fontSize = 12.sp, color = TextPrimary)
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(color = ObsidianElevated, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val hasBalance = voucher.hasRemainingBalance
                        Text("RESTE À PAYER :", fontSize = 12.sp, fontWeight = FontWeight.Black, color = if (hasBalance) RoseDanger else EmeraldSuccess)
                        Text(
                            text = if (hasBalance) Formatters.formatEuro(voucher.remainingAmountEur) else "Soldé (0 €)",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                            color = if (hasBalance) RoseDanger else EmeraldSuccess
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("Mode de règlement : ${voucher.paymentMethod} • Statut : ${Voucher.normalizePaymentStatus(voucher.paymentStatus)}", fontSize = 10.sp, color = TextSecondary)
            }
        }

        // Sous-traitance si externe (Étape 1 — Départ international)
        if (voucher.isExternalTransport) {
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("EXPÉDITION SOUS-TRAITÉE (ÉTAPE 1)", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
                    Text("Transporteur Tiers : ${voucher.externalCarrierName.ifBlank { "Sous-traité" }}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    if (voucher.externalCarrierVoucherRef.isNotBlank()) {
                        Text("Réf. Bordereau Tiers : ${voucher.externalCarrierVoucherRef}", fontSize = 10.sp, color = TextSecondary)
                    }
                }
            }
        }

        // Transport Externe National (Étape 2 — Siège vers ville éloignée)
        if (voucher.hasNationalTransfer) {
            Card(
                colors = CardDefaults.cardColors(containerColor = NationalPurple.copy(alpha = 0.14f)),
                border = androidx.compose.foundation.BorderStroke(1.dp, NationalPurple.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "TRANSPORT EXTERNE NATIONAL (ÉTAPE 2)",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = NationalPurple
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = voucher.nationalCarrierName.ifBlank { "Transporteur national" },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        if (voucher.nationalTransferId.isNotBlank()) {
                            Text(
                                text = voucher.nationalTransferId,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Black,
                                color = NationalPurple
                            )
                        }
                    }
                    if (voucher.nationalDestinationCity.isNotBlank()) {
                        Text(
                            text = "Destination : ${voucher.nationalDestinationCity}",
                            fontSize = 10.sp,
                            color = TextSecondary
                        )
                    }
                    if (canSeeAmounts && voucher.nationalTransferCostEur > 0.0) {
                        Text(
                            text = "Coût transfert : ${Formatters.formatEuro(voucher.nationalTransferCostEur)}",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NationalPurple
                        )
                    }
                }
            }
        }

        // Retrait / Récupération des colis (CIN du client)
        if (voucher.pickupCin.isNotBlank() || onOpenPickupCin != null) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (voucher.pickupCin.isNotBlank()) EmeraldSuccess.copy(alpha = 0.14f) else ObsidianCard
                ),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (voucher.pickupCin.isNotBlank()) EmeraldSuccess.copy(alpha = 0.55f) else ObsidianSurface
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Badge,
                            contentDescription = "CIN retrait",
                            tint = if (voucher.pickupCin.isNotBlank()) EmeraldSuccess else SafetyOrange,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "RETRAIT DES COLIS (CIN facultative)",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                color = if (voucher.pickupCin.isNotBlank()) EmeraldSuccess else TextSecondary
                            )
                            Text(
                                text = if (voucher.pickupCin.isNotBlank()) {
                                    "CIN : ${voucher.pickupCin}"
                                } else {
                                    "Aucune CIN renseignée (optionnel)"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (onOpenPickupCin != null) {
                        OutlinedButton(
                            onClick = onOpenPickupCin,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("receipt_pickup_cin_button"),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (voucher.pickupCin.isNotBlank()) "Modifier" else "Ajouter CIN",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (voucher.pickupCin.isNotBlank()) EmeraldSuccess else SafetyOrange,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Photos du Bon Réel & des Colis (chargement différé possible depuis Galerie ou Caméra)
        VoucherPhotosCard(
            voucher = voucher,
            context = context,
            onUpdatePhotos = onUpdatePhotos,
            onPreviewPhoto = onPreviewPhoto
        )

        // Code-barres scannable en agence et livraison
        Card(
            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("CODE-BARRES STANDARD (ISO 15417)", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                Spacer(modifier = Modifier.height(6.dp))
                LoyalisBarcodeView(
                    trackingNumber = voucher.trackingNumber,
                    height = 65.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ContactPhoneChipRow(
    phone: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = ObsidianSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.Phone, contentDescription = "Appel", tint = EmeraldSuccess, modifier = Modifier.size(12.dp))
                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "WhatsApp", tint = Color(0xFF25D366), modifier = Modifier.size(12.dp))
                Text(
                    text = phone.ifBlank { "Non renseigné" },
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = EmeraldSuccess,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Appeler / WhatsApp",
                fontSize = 9.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VoucherPhotosCard(
    voucher: Voucher,
    context: Context,
    onUpdatePhotos: ((bonReelPhotoUri: String?, casePhotosJson: String) -> Unit)?,
    onPreviewPhoto: (String) -> Unit
) {
    val parcelPhotos = remember(voucher.casePhotosJson) {
        val list = mutableListOf<String>()
        if (voucher.casePhotosJson.isNotBlank()) {
            try {
                val arr = JSONArray(voucher.casePhotosJson)
                for (i in 0 until arr.length()) {
                    val p = arr.optString(i)
                    if (p.isNotBlank()) list.add(p)
                }
            } catch (_: Exception) {}
        }
        list
    }

    val bonReelCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null && onUpdatePhotos != null) {
            val savedPath = PhotoStorageHelper.saveBitmap(context, bitmap, "bon_reel")
            if (savedPath != null) {
                onUpdatePhotos(savedPath, JSONArray(parcelPhotos).toString())
            } else {
                Toast.makeText(context, "Erreur d'enregistrement de la photo.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val bonReelGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null && onUpdatePhotos != null) {
            val savedPath = PhotoStorageHelper.copyUriToInternalStorage(context, uri, "bon_reel")
            if (savedPath != null) {
                onUpdatePhotos(savedPath, JSONArray(parcelPhotos).toString())
            } else {
                Toast.makeText(context, "Impossible de charger la photo sélectionnée.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val parcelCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null && onUpdatePhotos != null) {
            val savedPath = PhotoStorageHelper.saveBitmap(context, bitmap, "colis")
            if (savedPath != null) {
                val updatedList = parcelPhotos + savedPath
                onUpdatePhotos(voucher.bonReelPhotoUri, JSONArray(updatedList).toString())
            } else {
                Toast.makeText(context, "Erreur d'enregistrement de la photo.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val parcelGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty() && onUpdatePhotos != null) {
            val added = uris.mapNotNull { PhotoStorageHelper.copyUriToInternalStorage(context, it, "colis") }
            if (added.isNotEmpty()) {
                val updatedList = parcelPhotos + added
                onUpdatePhotos(voucher.bonReelPhotoUri, JSONArray(updatedList).toString())
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(16.dp))
                    Text("Photos du Bon & Colis", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
                val count = (if (!voucher.bonReelPhotoUri.isNullOrBlank()) 1 else 0) + parcelPhotos.size
                Text("$count photo(s)", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
            }

            // Photo du Bon Réel
            Text("Bon réel manuscrit", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
            if (!voucher.bonReelPhotoUri.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LocalPhotoThumbnail(
                        path = voucher.bonReelPhotoUri,
                        contentDescription = "Photo du bon réel",
                        onPreview = { onPreviewPhoto(voucher.bonReelPhotoUri) },
                        onDelete = if (onUpdatePhotos != null) {
                            { onUpdatePhotos(null, JSONArray(parcelPhotos).toString()) }
                        } else null
                    )
                    if (onUpdatePhotos != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(
                                onClick = {
                                    bonReelGalleryLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(14.dp), tint = SafetyOrange)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Remplacer (Galerie)", fontSize = 10.5.sp, color = TextPrimary)
                            }
                        }
                    }
                }
            } else if (onUpdatePhotos != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { bonReelCameraLauncher.launch() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(14.dp), tint = SafetyOrange)
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Caméra", fontSize = 10.5.sp, color = TextPrimary)
                    }
                    OutlinedButton(
                        onClick = {
                            bonReelGalleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("receipt_bon_reel_gallery_btn"),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(14.dp), tint = SafetyOrange)
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Galerie", fontSize = 10.5.sp, color = TextPrimary)
                    }
                }
            } else {
                Text("Aucune photo du bon réel.", fontSize = 10.sp, color = TextSecondary)
            }

            HorizontalDivider(color = ObsidianSurface, thickness = 1.dp)

            // Photos des Colis
            Text(
                text = "Photos des colis (suppression auto après 90 jours)",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary
            )
            if (parcelPhotos.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    parcelPhotos.forEachIndexed { idx, path ->
                        LocalPhotoThumbnail(
                            path = path,
                            contentDescription = "Photo colis ${idx + 1}",
                            onPreview = { onPreviewPhoto(path) },
                            onDelete = if (onUpdatePhotos != null) {
                                {
                                    val updatedList = parcelPhotos.toMutableList().apply { removeAt(idx) }
                                    onUpdatePhotos(voucher.bonReelPhotoUri, JSONArray(updatedList).toString())
                                }
                            } else null
                        )
                    }
                }
            } else {
                Text("Aucune photo de colis ajoutée pour l'instant.", fontSize = 10.sp, color = TextSecondary)
            }

            if (onUpdatePhotos != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { parcelCameraLauncher.launch() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(14.dp), tint = AmberWarning)
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Photo colis", fontSize = 10.5.sp, color = TextPrimary)
                    }
                    OutlinedButton(
                        onClick = {
                            parcelGalleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("receipt_parcel_gallery_btn"),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(14.dp), tint = AmberWarning)
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Charger (Galerie)", fontSize = 10.5.sp, color = TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalPhotoThumbnail(
    path: String,
    contentDescription: String,
    onPreview: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val model: Any = remember(path) {
        if (PhotoStorageHelper.isRemoteUrl(path)) path else File(path)
    }
    Box(
        modifier = Modifier
            .size(78.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianSurface)
            .border(1.dp, ObsidianElevated, RoundedCornerShape(10.dp))
            .clickable { onPreview() }
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(model)
                .crossfade(true)
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (onDelete != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(RoseDanger.copy(alpha = 0.92f))
                    .clickable { onDelete() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Retirer photo",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

/**
 * Conteneur d'affichage d'aperçu d'image haute fidélité pour Ticket, Bon Standard et A4.
 */
@Composable
private fun ImagePreviewContainer(
    bitmap: Bitmap?,
    label: String,
    hint: String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = SafetyOrange,
            textAlign = TextAlign.Center
        )
        Text(
            text = hint,
            fontSize = 9.5.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = label,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.FillWidth
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Génération de l'aperçu en cours...", color = TextSecondary, fontSize = 12.sp)
            }
        }
    }
}
