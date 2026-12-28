package com.example.ui.screens

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.ContactsContract
import com.example.data.model.DepartureGroup
import java.util.Calendar
import java.util.Locale
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import com.example.data.model.SavedCity
import com.example.data.model.Voucher
import androidx.compose.ui.platform.LocalContext
import java.io.File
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.ui.viewmodel.VoucherViewModel
import com.example.util.Formatters
import com.example.util.PhotoStorageHelper
import org.json.JSONArray
import java.util.UUID

data class FormParcelItem(
    val id: String = UUID.randomUUID().toString(),
    var quantityStr: String = "1",
    var nature: String = "Carton",
    var weightStr: String = "",
    var priceStr: String = "",
    var status: String = "PENDING"
) {
    val quantity: Int
        get() = (quantityStr.toIntOrNull() ?: 1).coerceAtLeast(1)
    val weightKg: Double
        get() = weightStr.toDoubleOrNull() ?: 0.0
    val price: Double
        get() = priceStr.toDoubleOrNull() ?: 0.0
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoucherFormScreen(
    viewModel: VoucherViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val config by viewModel.agencyConfig.collectAsState()
    val editingVoucher by viewModel.editingVoucher.collectAsState()
    val lastDepCity by viewModel.lastDepartureCity.collectAsState()
    val activeOriginFilter by viewModel.filterOriginCountry.collectAsState()
    val savedCarriers by viewModel.savedCarriers.collectAsState()
    val allVouchersForCarriers by viewModel.rawVouchers.collectAsState()
    val context = LocalContext.current

    val carrierOptions = remember(savedCarriers, allVouchersForCarriers) {
        val byKey = linkedMapOf<String, Pair<String, String>>()
        savedCarriers.forEach { c ->
            val clean = c.name.trim()
            if (clean.isNotBlank()) {
                val key = com.example.data.model.SavedCarrier.normalizeKey(clean)
                byKey[key] = clean to c.phone.trim()
            }
        }
        allVouchersForCarriers.forEach { v ->
            val clean = v.externalCarrierName.trim()
            if (v.isExternalTransport && clean.isNotBlank()) {
                val key = com.example.data.model.SavedCarrier.normalizeKey(clean)
                val existing = byKey[key]
                if (existing == null) {
                    byKey[key] = clean to v.externalCarrierPhone.trim()
                } else if (existing.second.isBlank() && v.externalCarrierPhone.isNotBlank()) {
                    byKey[key] = existing.first to v.externalCarrierPhone.trim()
                }
            }
        }
        byKey.values.sortedBy { it.first.lowercase() }
    }

    val isEditMode = editingVoucher != null
    val canEditAmounts = editingVoucher?.let { viewModel.canViewVoucherAmounts(it) } ?: true

    // 1. Numéro de bon & Paramètres
    var isManualTracking by remember(editingVoucher) { mutableStateOf(isEditMode) }
    var manualTrackingNumber by remember(editingVoucher) { mutableStateOf(editingVoucher?.trackingNumber ?: "") }
    var voucherDate by remember(editingVoucher) {
        mutableStateOf(
            if (editingVoucher != null) DepartureGroup.normalizeIsoDate(editingVoucher!!.date)
            else ""
        )
    }
    var showTrackingSettingsDialog by remember { mutableStateOf(false) }
    var dialogPrefix by remember(config) { mutableStateOf(config.trackingPrefix) }
    var dialogSequence by remember(config) { mutableStateOf(config.lastSequenceNumber.toString()) }

    val autoTrackingPreview = remember(config) {
        val nextSeq = config.lastSequenceNumber
        "${config.trackingPrefix}${String.format(java.util.Locale.US, "%06d", nextSeq)}"
    }

    // 2. Trajet : pays d'origine (Maroc / France) + mémorisation automatique de la ville de départ
    var selectedOriginCountry by remember(editingVoucher, activeOriginFilter, lastDepCity, config.agencyCity) {
        val initial = when {
            editingVoucher != null -> editingVoucher!!.originCountry
            activeOriginFilter == Voucher.ORIGIN_FRANCE || activeOriginFilter == Voucher.ORIGIN_MAROC -> activeOriginFilter
            lastDepCity.isNotBlank() -> Voucher.resolveOriginCountry(lastDepCity)
            else -> Voucher.resolveOriginCountry(config.agencyCity)
        }
        mutableStateOf(initial)
    }
    var departureCity by remember(editingVoucher, lastDepCity, config.agencyCity, activeOriginFilter) {
        val initialDep = when {
            editingVoucher != null && editingVoucher!!.departureCity.isNotBlank() -> editingVoucher!!.departureCity
            activeOriginFilter == Voucher.ORIGIN_FRANCE -> {
                if (lastDepCity.isNotBlank() && Voucher.resolveOriginCountry(lastDepCity) == Voucher.ORIGIN_FRANCE) lastDepCity
                else "Paris"
            }
            activeOriginFilter == Voucher.ORIGIN_MAROC -> {
                if (lastDepCity.isNotBlank() && Voucher.resolveOriginCountry(lastDepCity) == Voucher.ORIGIN_MAROC) lastDepCity
                else if (config.agencyCity.isNotBlank() && Voucher.resolveOriginCountry(config.agencyCity) == Voucher.ORIGIN_MAROC) config.agencyCity
                else "Casablanca"
            }
            else -> lastDepCity.ifBlank { config.agencyCity.ifBlank { "Casablanca" } }
        }
        mutableStateOf(initialDep)
    }
    var destinationCity by remember(editingVoucher) {
        mutableStateOf(editingVoucher?.destinationCity ?: "Casablanca")
    }

    val defaultPhonePrefix = if (selectedOriginCountry == Voucher.ORIGIN_FRANCE) "+33 " else "+212 "

    // 3. Expéditeur
    var senderName by remember(editingVoucher) { mutableStateOf(editingVoucher?.senderName ?: "") }
    var senderCin by remember(editingVoucher) { mutableStateOf(editingVoucher?.senderCin ?: "") }
    var pickupCin by remember(editingVoucher) { mutableStateOf(editingVoucher?.pickupCin ?: "") }
    var senderPhone by remember(editingVoucher) { mutableStateOf(editingVoucher?.senderPhone?.ifBlank { defaultPhonePrefix } ?: defaultPhonePrefix) }
    var senderAddress by remember(editingVoucher) { mutableStateOf(editingVoucher?.senderAddress ?: "") }

    // 4. Destinataire
    var recipientName by remember(editingVoucher) { mutableStateOf(editingVoucher?.recipientName ?: "") }
    var recipientPhone by remember(editingVoucher) { mutableStateOf(editingVoucher?.recipientPhone?.ifBlank { "+212 " } ?: "+212 ") }
    var recipientAddress by remember(editingVoucher) { mutableStateOf(editingVoucher?.recipientAddress ?: "") }
    var isSamePersonAsSender by remember { mutableStateOf(false) }

    fun readPickedContact(data: Intent?): Pair<String, String>? {
        val uri = data?.data ?: return null
        return try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
            )
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val rawNumber = cursor.getString(0).orEmpty().trim().replace(Regex("\\s+"), " ")
                    val rawName = cursor.getString(1).orEmpty().trim()
                    if (rawNumber.isNotBlank()) rawNumber to rawName else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    val senderContactPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked = readPickedContact(result.data)
            if (picked != null) {
                senderPhone = picked.first
                if (isSamePersonAsSender) recipientPhone = picked.first
                if (senderName.isBlank() && picked.second.isNotBlank()) {
                    senderName = picked.second
                    if (isSamePersonAsSender) recipientName = picked.second
                }
            } else {
                viewModel.showToast("Aucun numéro trouvé pour ce contact.")
            }
        }
    }

    val recipientContactPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked = readPickedContact(result.data)
            if (picked != null) {
                recipientPhone = picked.first
                if (isSamePersonAsSender && picked.first != senderPhone) {
                    isSamePersonAsSender = false
                }
                if (recipientName.isBlank() && picked.second.isNotBlank()) {
                    recipientName = picked.second
                }
            } else {
                viewModel.showToast("Aucun numéro trouvé pour ce contact.")
            }
        }
    }

    fun launchContactPicker(isSender: Boolean) {
        try {
            val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
            if (isSender) senderContactPicker.launch(intent) else recipientContactPicker.launch(intent)
        } catch (_: Exception) {
            viewModel.showToast("Impossible d'ouvrir les contacts sur cet appareil.")
        }
    }

    // 5. Colis, Poids & Tarification (100% Euro € uniquement)
    val selectedCurrency = Voucher.CURRENCY_EUR
    val currencySymbol = "€"
    val ratePerKg = 2.0
    var totalWeightStr by remember(editingVoucher) {
        mutableStateOf(
            if (editingVoucher != null && editingVoucher!!.totalWeightKg > 0) {
                editingVoucher!!.totalWeightKg.toString()
            } else ""
        )
    }
    var totalPriceStr by remember(editingVoucher) {
        mutableStateOf(
            if (editingVoucher != null && editingVoucher!!.totalPriceEur > 0) {
                editingVoucher!!.totalPriceEur.toString()
            } else ""
        )
    }
    var isPriceManuallyEdited by remember(editingVoucher) { mutableStateOf(isEditMode) }
    var isWeightManuallyEdited by remember(editingVoucher) { mutableStateOf(isEditMode) }

    val parcels = remember(editingVoucher) {
        val list = mutableStateListOf<FormParcelItem>()
        if (editingVoucher != null) {
            val parsed = editingVoucher!!.parseItems()
            if (parsed.isNotEmpty()) {
                parsed.forEach { item ->
                    list.add(
                        FormParcelItem(
                            id = item.id,
                            quantityStr = item.quantity.toString(),
                            nature = item.nature,
                            weightStr = if (item.weightKg > 0.0) item.weightKg.toString() else "",
                            priceStr = if (item.price > 0.0) {
                                val itemEur = if (editingVoucher?.isLegacyDh == true) {
                                    Voucher.roundCurrency(item.price / Voucher.DH_PER_EURO)
                                } else item.price
                                itemEur.toString()
                            } else "",
                            status = item.status
                        )
                    )
                }
            } else {
                list.add(FormParcelItem(quantityStr = "1", nature = "Carton"))
            }
        } else {
            list.add(FormParcelItem(quantityStr = "1", nature = "Carton"))
        }
        list
    }

    // Helper pour calculer et reporter automatiquement les poids et prix des colis dans les totaux
    fun syncTotalsFromParcels(forceWeight: Boolean = false, forcePrice: Boolean = false) {
        val filledWeights = parcels.mapNotNull { it.weightStr.toDoubleOrNull() }.filter { it > 0.0 }
        val filledPrices = parcels.mapNotNull { it.priceStr.toDoubleOrNull() }.filter { it > 0.0 }

        val sumW = filledWeights.sum()
        val sumP = filledPrices.sum()

        if (sumW > 0.0 && (!isWeightManuallyEdited || forceWeight)) {
            totalWeightStr = if (sumW % 1.0 == 0.0) sumW.toLong().toString() else sumW.toString()
        }

        if (sumP > 0.0 && (!isPriceManuallyEdited || forcePrice)) {
            totalPriceStr = if (sumP % 1.0 == 0.0) sumP.toLong().toString() else sumP.toString()
        } else if (sumW > 0.0 && (!isPriceManuallyEdited || forcePrice)) {
            val autoP = sumW * ratePerKg
            totalPriceStr = if (autoP % 1.0 == 0.0) autoP.toLong().toString() else autoP.toString()
        }
    }

    // Dynamic calculations
    val totalColis: Int = parcels.sumOf { it.quantity }.coerceAtLeast(1)
    val totalWeight: Double = totalWeightStr.toDoubleOrNull() ?: 0.0
    val autoCalculatedPrice: Double = totalWeight * ratePerKg
    val totalPrice: Double = if (totalPriceStr.isNotBlank()) {
        totalPriceStr.toDoubleOrNull() ?: autoCalculatedPrice
    } else {
        autoCalculatedPrice
    }

    // 6. Règlement
    var paymentStatus by remember(editingVoucher) { mutableStateOf(editingVoucher?.paymentStatus ?: "PAYE") }
    var paymentMethod by remember(editingVoucher) { mutableStateOf(editingVoucher?.paymentMethod ?: "ESPECES") }
    var advanceAmountStr by remember(editingVoucher) {
        mutableStateOf(
            if (editingVoucher != null && editingVoucher!!.advanceAmountEur > 0) editingVoucher!!.advanceAmountEur.toString() else ""
        )
    }

    val advanceAmount = when (paymentStatus) {
        "PAYE" -> totalPrice
        "NON_PAYE" -> 0.0
        else -> advanceAmountStr.toDoubleOrNull() ?: 0.0
    }
    val remainingAmount = (totalPrice - advanceAmount).coerceAtLeast(0.0)

    // Remarque / Consigne particulière (Facultatif mais très visible)
    var remarks by remember(editingVoucher) { mutableStateOf(editingVoucher?.remarks ?: "") }

    // 7. Photos Smartphone (Bon Réel manuscrit & Colis)
    var bonReelCaptured by remember(editingVoucher) { mutableStateOf(editingVoucher?.bonReelPhotoUri != null) }
    var bonReelPhotoPath by remember(editingVoucher) { mutableStateOf<String?>(editingVoucher?.bonReelPhotoUri) }
    val parcelPhotoPaths = remember(editingVoucher) {
        val list = mutableStateListOf<String>()
        if (editingVoucher != null && editingVoucher!!.casePhotosJson.isNotBlank()) {
            try {
                val arr = org.json.JSONArray(editingVoucher!!.casePhotosJson)
                for (i in 0 until arr.length()) {
                    list.add(arr.getString(i))
                }
            } catch (_: Exception) {}
        }
        list
    }

    // Camera launcher for real handwritten voucher (stockage permanent)
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            val saved = PhotoStorageHelper.saveBitmap(context, bitmap, "bon_reel")
            if (saved != null) {
                bonReelPhotoPath = saved
                bonReelCaptured = true
                viewModel.showToast("Photo du Bon Réel enregistrée !")
            } else {
                viewModel.showToast("Erreur lors de l'enregistrement de la photo.")
            }
        }
    }

    // Gallery launcher for real handwritten voucher
    val bonReelGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val saved = PhotoStorageHelper.copyUriToInternalStorage(context, uri, "bon_reel")
            if (saved != null) {
                bonReelPhotoPath = saved
                bonReelCaptured = true
                viewModel.showToast("Photo du Bon Réel chargée depuis la galerie !")
            } else {
                viewModel.showToast("Impossible de charger la photo sélectionnée.")
            }
        }
    }

    // Camera launcher for parcel photos (stockage permanent)
    val parcelCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            val saved = PhotoStorageHelper.saveBitmap(context, bitmap, "colis")
            if (saved != null) {
                parcelPhotoPaths.add(saved)
                viewModel.showToast("Photo colis #${parcelPhotoPaths.size} ajoutée !")
            } else {
                viewModel.showToast("Erreur lors de l'enregistrement de la photo.")
            }
        }
    }

    // Gallery launcher for multiple parcel photos
    val parcelGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            var count = 0
            uris.forEach { uri ->
                val saved = PhotoStorageHelper.copyUriToInternalStorage(context, uri, "colis")
                if (saved != null) {
                    parcelPhotoPaths.add(saved)
                    count++
                }
            }
            if (count > 0) {
                viewModel.showToast("$count photo(s) colis chargée(s) depuis la galerie !")
            }
        }
    }

    // 8. Sous-traitance externe
    var isExternalTransport by remember(editingVoucher) { mutableStateOf(editingVoucher?.isExternalTransport ?: false) }
    var externalCarrierName by remember(editingVoucher) {
        mutableStateOf(if (editingVoucher?.isExternalTransport == true) editingVoucher!!.externalCarrierName else "")
    }
    var externalCarrierPhone by remember(editingVoucher) {
        mutableStateOf(if (editingVoucher?.isExternalTransport == true) editingVoucher!!.externalCarrierPhone else "")
    }
    var externalCarrierVoucherRef by remember(editingVoucher) {
        mutableStateOf(if (editingVoucher?.isExternalTransport == true) editingVoucher!!.externalCarrierVoucherRef else "")
    }
    var externalCostStr by remember(editingVoucher) {
        mutableStateOf(
            if (editingVoucher?.isExternalTransport == true && editingVoucher!!.externalCostEur > 0) editingVoucher!!.externalCostEur.toString() else ""
        )
    }

    var validationError by remember { mutableStateOf<String?>(null) }

    val allDbCities by viewModel.allCities.collectAsState()
    val destinationCities = remember(allDbCities) {
        if (allDbCities.isNotEmpty()) allDbCities.map { it.name }
        else listOf("Casablanca", "Marrakech", "Rabat", "Tanger", "Agadir", "Fès", "Meknès", "Oujda", "Laâyoune")
    }

    // Détection automatique de toute modification pour afficher le bouton flottant "Enregistrer"
    fun currentFormSignature(): String {
        val parcelsSig = parcels.joinToString("|") {
            "${it.quantityStr}~${it.nature}~${it.weightStr}~${it.priceStr}~${it.status}"
        }
        return listOf(
            isManualTracking.toString(),
            manualTrackingNumber,
            voucherDate,
            departureCity,
            destinationCity,
            senderName,
            senderCin,
            senderPhone,
            senderAddress,
            recipientName,
            recipientPhone,
            recipientAddress,
            totalWeightStr,
            totalPriceStr,
            selectedCurrency,
            parcelsSig,
            paymentStatus,
            paymentMethod,
            advanceAmountStr,
            remarks,
            pickupCin,
            bonReelPhotoPath.orEmpty(),
            parcelPhotoPaths.joinToString(","),
            isExternalTransport.toString(),
            externalCarrierName,
            externalCarrierPhone,
            externalCarrierVoucherRef,
            externalCostStr
        ).joinToString("##")
    }
    val initialFormSignature = remember(editingVoucher) { currentFormSignature() }
    val hasChanges = currentFormSignature() != initialFormSignature

    fun saveVoucherAction() {
        validationError = null
        val extCost = if (isExternalTransport) (externalCostStr.toDoubleOrNull() ?: 0.0) else 0.0
        val extCarrierName = if (isExternalTransport) externalCarrierName.trim() else ""
        val extCarrierPhone = if (isExternalTransport) externalCarrierPhone.trim() else ""
        val extCarrierRef = if (isExternalTransport) externalCarrierVoucherRef.trim() else ""

        val rawSafeDep = departureCity.trim().ifBlank {
            if (selectedOriginCountry == Voucher.ORIGIN_FRANCE) "Paris"
            else lastDepCity.ifBlank { config.agencyCity.ifBlank { "Casablanca" } }
        }
        val safeDep = Voucher.tagCityWithOriginIfUnknown(rawSafeDep, selectedOriginCountry)
        val safeDest = destinationCity.trim().ifBlank { "Casablanca" }
        val safeSender = senderName.trim().ifBlank { "Expéditeur" }
        val safeSenderPhone = senderPhone.trim()
        val safeRecipient = recipientName.trim().ifBlank { "Destinataire" }
        val safeRecipientPhone = recipientPhone.trim()

        val finalItems: List<VoucherItem> = parcels.map { p ->
            val lineQty = p.quantity
            val proportion = if (totalColis > 0) lineQty.toDouble() / totalColis else (1.0 / parcels.size)
            val lineWeight = if (p.weightKg > 0.0) {
                p.weightKg
            } else if (totalWeight > 0.0) {
                Math.round(totalWeight * proportion * 10.0) / 10.0
            } else 0.0

            val linePrice = if (p.price > 0.0) {
                p.price
            } else if (totalPrice > 0.0) {
                Math.round(totalPrice * proportion * 100.0) / 100.0
            } else 0.0

            VoucherItem(
                id = p.id,
                nature = p.nature.ifBlank { "Colis" },
                weightKg = lineWeight,
                quantity = lineQty,
                price = linePrice,
                status = p.status
            )
        }

        if (isEditMode && editingVoucher != null) {
            viewModel.updateVoucherFull(
                existingId = editingVoucher!!.id,
                manualTrackingNumber = if (isManualTracking && manualTrackingNumber.isNotBlank()) manualTrackingNumber else null,
                departureCity = safeDep,
                destinationCity = safeDest,
                senderName = safeSender,
                senderCin = senderCin,
                senderPhone = safeSenderPhone,
                senderAddress = senderAddress,
                recipientName = safeRecipient,
                recipientPhone = safeRecipientPhone,
                recipientAddress = recipientAddress,
                isStudent = false,
                items = if (canEditAmounts) finalItems else editingVoucher!!.parseItems(),
                totalPrice = if (canEditAmounts) totalPrice else editingVoucher!!.totalPrice,
                paymentStatus = if (canEditAmounts) paymentStatus else editingVoucher!!.paymentStatus,
                advanceAmount = if (canEditAmounts) advanceAmount else editingVoucher!!.advanceAmount,
                paymentMethod = if (canEditAmounts) paymentMethod else editingVoucher!!.paymentMethod,
                bonReelPhotoUri = bonReelPhotoPath,
                casePhotosJson = JSONArray(parcelPhotoPaths).toString(),
                isExternalTransport = isExternalTransport,
                externalCarrierName = extCarrierName,
                externalCarrierPhone = extCarrierPhone,
                externalCarrierVoucherRef = extCarrierRef,
                externalCost = extCost,
                remarks = remarks,
                totalColisOverride = totalColis,
                totalWeightKgOverride = totalWeight,
                pickupCin = pickupCin,
                currency = selectedCurrency,
                voucherDate = voucherDate.ifBlank { null },
                onSuccess = {
                    viewModel.clearEditingVoucher()
                    onNavigateBack()
                }
            )
        } else {
            viewModel.createVoucher(
                manualTrackingNumber = if (isManualTracking && manualTrackingNumber.isNotBlank()) manualTrackingNumber else null,
                departureCity = safeDep,
                destinationCity = safeDest,
                senderName = safeSender,
                senderCin = senderCin,
                senderPhone = safeSenderPhone,
                senderAddress = senderAddress,
                recipientName = safeRecipient,
                recipientPhone = safeRecipientPhone,
                recipientAddress = recipientAddress,
                isStudent = false,
                items = finalItems,
                totalPrice = totalPrice,
                paymentStatus = paymentStatus,
                advanceAmount = advanceAmount,
                paymentMethod = paymentMethod,
                bonReelPhotoUri = bonReelPhotoPath,
                casePhotosJson = JSONArray(parcelPhotoPaths).toString(),
                isExternalTransport = isExternalTransport,
                externalCarrierName = extCarrierName,
                externalCarrierPhone = extCarrierPhone,
                externalCarrierVoucherRef = extCarrierRef,
                externalCost = extCost,
                remarks = remarks,
                totalColisOverride = totalColis,
                totalWeightKgOverride = totalWeight,
                pickupCin = pickupCin,
                currency = selectedCurrency,
                voucherDate = voucherDate.ifBlank { null },
                onSuccess = {
                    onNavigateBack()
                }
            )
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("voucher_form_screen"),
        contentWindowInsets = WindowInsets(0.dp),
        floatingActionButtonPosition = FabPosition.End,
        floatingActionButton = {
            AnimatedVisibility(
                visible = hasChanges,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                ExtendedFloatingActionButton(
                    onClick = { saveVoucherAction() },
                    containerColor = SafetyOrange,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Default.Save, contentDescription = "Enregistrer") },
                    text = { Text("Enregistrer", fontWeight = FontWeight.Bold, maxLines = 1) },
                    modifier = Modifier.testTag("floating_save_voucher_button")
                )
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isEditMode) "✏️ Modifier le Bon #${editingVoucher!!.trackingNumber}" else "Nouveau Bon d'Expédition",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isEditMode) {
                            Text(
                                text = "Créé par : ${editingVoucher!!.creatorDisplayName}",
                                fontSize = 11.sp,
                                color = SafetyOrange,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (isEditMode) {
                            viewModel.clearEditingVoucher()
                        }
                        onNavigateBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = TextPrimary)
                    }
                },
                actions = {
                    if (isEditMode) {
                        IconButton(onClick = {
                            viewModel.clearEditingVoucher()
                            onNavigateBack()
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Annuler modification", tint = TextSecondary)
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
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            // Validation Error Box
            if (validationError != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = RoseDanger.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = RoseDanger)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = validationError ?: "", color = RoseDanger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 1. Identifiant du Bon & Trajet
            ObsidianSectionCard(title = "1. Numéro & Trajet", icon = Icons.Default.AltRoute) {
                val activeTrackingDisplay = if (isManualTracking && manualTrackingNumber.isNotBlank()) {
                    manualTrackingNumber
                } else {
                    autoTrackingPreview
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianDarkest)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = if (isManualTracking) "N° DE BON (MANUEL) :" else "N° DE BON (AUTOMATIQUE) :",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary
                            )
                            Text(
                                text = activeTrackingDisplay,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = SafetyOrange
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isManualTracking) "Personnalisé" else "Auto",
                                fontSize = 11.sp,
                                color = if (isManualTracking) SafetyOrange else TextSecondary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Switch(
                                checked = isManualTracking,
                                onCheckedChange = { checked ->
                                    isManualTracking = checked
                                    if (checked && manualTrackingNumber.isBlank()) {
                                        manualTrackingNumber = autoTrackingPreview
                                    }
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = SafetyOrange)
                            )
                        }
                    }
                }

                if (isManualTracking) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manualTrackingNumber,
                        onValueChange = { manualTrackingNumber = it },
                        label = { Text("Modifier le N° de bon pour cette expédition") },
                        placeholder = { Text(autoTrackingPreview) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_tracking_input")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Date du bon (Facultatif — par défaut aujourd'hui)
                Surface(
                    onClick = {
                        val baseIso = voucherDate.ifBlank { DepartureGroup.todayIso() }
                        val cal = Calendar.getInstance()
                        val parts = baseIso.split("-")
                        if (parts.size == 3) {
                            val y = parts[0].toIntOrNull()
                            val m = parts[1].toIntOrNull()
                            val d = parts[2].toIntOrNull()
                            if (y != null && m != null && d != null && m in 1..12 && d in 1..31) {
                                cal.set(y, m - 1, d)
                            }
                        }
                        DatePickerDialog(
                            context,
                            { _, year, month, dayOfMonth ->
                                voucherDate = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth)
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianDarkest,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (voucherDate.isNotBlank()) SafetyOrange.copy(alpha = 0.6f) else ObsidianSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("voucher_form_date_picker")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DateRange,
                                contentDescription = "Date du bon",
                                tint = if (voucherDate.isNotBlank()) SafetyOrange else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "Date du bon (facultatif)",
                                    fontSize = 10.sp,
                                    color = TextSecondary
                                )
                                Text(
                                    text = if (voucherDate.isNotBlank()) {
                                        DepartureGroup.formatDisplayDate(voucherDate)
                                    } else {
                                        "Aujourd'hui (${DepartureGroup.formatDisplayDate(DepartureGroup.todayIso())})"
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                            }
                        }
                        if (voucherDate.isNotBlank() && !isEditMode) {
                            IconButton(
                                onClick = { voucherDate = "" },
                                modifier = Modifier.testTag("voucher_form_date_clear")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Réinitialiser la date",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Quick link to edit prefix/counter settings
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showTrackingSettingsDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(15.dp))
                    Text(
                        text = "Paramètres N° Suivi (Préfixe: ${config.trackingPrefix}, Compteur: ${config.lastSequenceNumber})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SafetyOrange
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Pays de création / départ du bon (Maroc / France)
                Text(
                    text = "Pays de départ (classement Maroc / France) :",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isMarocSelected = selectedOriginCountry == Voucher.ORIGIN_MAROC
                    val isFranceSelected = selectedOriginCountry == Voucher.ORIGIN_FRANCE

                    Surface(
                        onClick = {
                            selectedOriginCountry = Voucher.ORIGIN_MAROC
                            val trimmedPhone = senderPhone.trim()
                            if (trimmedPhone.isEmpty() || trimmedPhone == "+33") {
                                senderPhone = "+212 "
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isMarocSelected) EmeraldSuccess.copy(alpha = 0.2f) else ObsidianDarkest,
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isMarocSelected) 1.5.dp else 1.dp,
                            color = if (isMarocSelected) EmeraldSuccess else ObsidianSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("form_origin_maroc_button")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                            Text(
                                text = "🇲🇦 Départ Maroc",
                                fontSize = 12.sp,
                                fontWeight = if (isMarocSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isMarocSelected) EmeraldSuccess else TextSecondary
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            selectedOriginCountry = Voucher.ORIGIN_FRANCE
                            val trimmedPhone = senderPhone.trim()
                            if (trimmedPhone.isEmpty() || trimmedPhone == "+212") {
                                senderPhone = "+33 "
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isFranceSelected) FranceBlue.copy(alpha = 0.2f) else ObsidianDarkest,
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isFranceSelected) 1.5.dp else 1.dp,
                            color = if (isFranceSelected) FranceBlue else ObsidianSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("form_origin_france_button")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                            Text(
                                text = "🇫🇷 Départ France",
                                fontSize = 12.sp,
                                fontWeight = if (isFranceSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isFranceSelected) FranceBlue else TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                val quickDepartureCities = if (selectedOriginCountry == Voucher.ORIGIN_FRANCE) {
                    Voucher.FRENCH_CITIES_PRESET
                } else {
                    Voucher.MOROCCAN_CITIES_PRESET
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val accent = if (selectedOriginCountry == Voucher.ORIGIN_FRANCE) FranceBlue else EmeraldSuccess
                    quickDepartureCities.forEach { city ->
                        val isCitySelected = departureCity.trim().equals(city, ignoreCase = true)
                        FilterChip(
                            selected = isCitySelected,
                            onClick = { departureCity = city },
                            label = { Text(city, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent,
                                selectedLabelColor = Color.White,
                                containerColor = ObsidianDarkest,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                borderColor = if (isCitySelected) accent else ObsidianSurface,
                                enabled = true,
                                selected = isCitySelected
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Smart Typo Matching for Departure & Destination
                val departureMatch = remember(departureCity, destinationCities) {
                    val clean = departureCity.trim()
                    if (clean.length >= 2) {
                        val norm = SavedCity.normalize(clean)
                        destinationCities.firstOrNull { SavedCity.normalize(it) == norm || (clean.length >= 3 && SavedCity.normalize(it).startsWith(norm)) }
                    } else null
                }

                val destinationMatch = remember(destinationCity, destinationCities) {
                    val clean = destinationCity.trim()
                    if (clean.length >= 2) {
                        val norm = SavedCity.normalize(clean)
                        destinationCities.firstOrNull { SavedCity.normalize(it) == norm || (clean.length >= 3 && SavedCity.normalize(it).startsWith(norm)) }
                    } else null
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        OutlinedTextField(
                            value = departureCity,
                            onValueChange = { departureCity = it },
                            label = { Text("Ville de Départ *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (departureMatch != null && !departureMatch.equals(departureCity.trim(), ignoreCase = false)) {
                            Spacer(modifier = Modifier.height(4.dp))
                            FilterChip(
                                selected = false,
                                onClick = { departureCity = departureMatch },
                                label = { Text("Corriger: $departureMatch", fontSize = 10.sp, color = EmeraldSuccess) },
                                colors = FilterChipDefaults.filterChipColors(containerColor = ObsidianSurface)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        OutlinedTextField(
                            value = destinationCity,
                            onValueChange = { destinationCity = it },
                            label = { Text("Ville d'Arrivée *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (destinationMatch != null && !destinationMatch.equals(destinationCity.trim(), ignoreCase = false)) {
                            Spacer(modifier = Modifier.height(4.dp))
                            FilterChip(
                                selected = false,
                                onClick = { destinationCity = destinationMatch },
                                label = { Text("Corriger: $destinationMatch", fontSize = 10.sp, color = EmeraldSuccess) },
                                colors = FilterChipDefaults.filterChipColors(containerColor = ObsidianSurface)
                            )
                        } else if (destinationCity.isNotBlank() && !destinationCities.any { it.equals(destinationCity.trim(), ignoreCase = true) }) {
                            Spacer(modifier = Modifier.height(4.dp))
                            FilterChip(
                                selected = true,
                                onClick = { viewModel.addCity(destinationCity.trim()) },
                                label = { Text("+ Enregistrer \"${destinationCity.trim()}\"", fontSize = 10.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SafetyOrange.copy(alpha = 0.2f),
                                    selectedLabelColor = SafetyOrange
                                )
                            )
                        }
                    }
                }

                // Quick destination buttons from saved cities
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Choisir parmi vos villes d'expédition enregistrées :",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    destinationCities.forEach { city ->
                        FilterChip(
                            selected = destinationCity.equals(city, ignoreCase = true),
                            onClick = { destinationCity = city },
                            label = { Text(city, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SafetyOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            // 2. Expéditeur
            ObsidianSectionCard(title = "2. Coordonnées Expéditeur", icon = Icons.Default.Person) {
                OutlinedTextField(
                    value = senderName,
                    onValueChange = {
                        senderName = it
                        if (isSamePersonAsSender) recipientName = it
                    },
                    label = { Text("Nom complet Expéditeur") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = senderCin,
                    onValueChange = { senderCin = it },
                    label = { Text("N° CIN Expéditeur (facultatif)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = senderPhone,
                    onValueChange = {
                        senderPhone = it
                        if (isSamePersonAsSender) recipientPhone = it
                    },
                    label = { Text("Téléphone Expéditeur") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = { launchContactPicker(isSender = true) },
                            modifier = Modifier.testTag("pick_sender_contact_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Contacts,
                                contentDescription = "Importer le numéro expéditeur depuis les contacts",
                                tint = SafetyOrange,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = senderAddress,
                    onValueChange = {
                        senderAddress = it
                        if (isSamePersonAsSender) recipientAddress = it
                    },
                    label = { Text("Adresse Expéditeur (facultatif)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 3. Destinataire
            ObsidianSectionCard(title = "3. Coordonnées Destinataire", icon = Icons.Default.LocationOn) {
                // Option "Lui-même" (Expéditeur = Destinataire)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianDarkest)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "L'expéditeur est le destinataire ?",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Recopie automatiquement les coordonnées de l'expéditeur",
                            fontSize = 10.sp,
                            color = TextSecondary
                        )
                    }
                    FilterChip(
                        selected = isSamePersonAsSender,
                        onClick = {
                            val nextVal = !isSamePersonAsSender
                            isSamePersonAsSender = nextVal
                            if (nextVal) {
                                recipientName = senderName
                                recipientPhone = senderPhone
                                recipientAddress = senderAddress
                            }
                        },
                        label = {
                            Text(
                                text = if (isSamePersonAsSender) "✓ Lui-même (Actif)" else "👤 Option Lui-même",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SafetyOrange,
                            selectedLabelColor = Color.White,
                            containerColor = ObsidianElevated,
                            labelColor = SafetyOrange
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = recipientName,
                    onValueChange = {
                        recipientName = it
                        if (isSamePersonAsSender && it != senderName) {
                            isSamePersonAsSender = false
                        }
                    },
                    label = { Text("Nom complet Destinataire") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = recipientPhone,
                    onValueChange = {
                        recipientPhone = it
                        if (isSamePersonAsSender && it != senderPhone) {
                            isSamePersonAsSender = false
                        }
                    },
                    label = { Text("Téléphone Destinataire") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = { launchContactPicker(isSender = false) },
                            modifier = Modifier.testTag("pick_recipient_contact_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Contacts,
                                contentDescription = "Importer le numéro destinataire depuis les contacts",
                                tint = SafetyOrange,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = recipientAddress,
                    onValueChange = {
                        recipientAddress = it
                        if (isSamePersonAsSender && it != senderAddress) {
                            isSamePersonAsSender = false
                        }
                    },
                    label = { Text("Adresse de Livraison en ville (facultatif)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 4. Colis & Tarification (Mode Rapide Global & Mode Détaillé)
            ObsidianSectionCard(
                title = "4. Colis, Poids & Tarification",
                icon = Icons.Default.Luggage
            ) {
                Text(
                    text = "1. Types et descriptions des colis de l'envoi :",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "Indiquez le nombre et le nom de chaque colis (ex: 3 Cartons, 2 Sacs rouges et verts, 1 Matelas...). Vous pouvez ajouter autant de types de colis que vous voulez.",
                    fontSize = 10.5.sp,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Liste dynamique des types de colis
                parcels.forEachIndexed { index, parcel ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        colors = CardDefaults.cardColors(containerColor = ObsidianElevated),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianSurface)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(SafetyOrange.copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SafetyOrange
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${parcel.quantity}x ${parcel.nature.ifBlank { "Colis" }}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = TextPrimary
                                    )
                                }

                                if (parcels.size > 1) {
                                    IconButton(
                                        onClick = {
                                            parcels.removeAt(index)
                                            syncTotalsFromParcels()
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Supprimer cette ligne",
                                            tint = RoseDanger,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Ligne Quantité adaptative (- [Nb] +)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Bouton - pour la quantité
                                OutlinedButton(
                                    onClick = {
                                        val q = parcel.quantity
                                        if (q > 1) {
                                            parcels[index] = parcel.copy(quantityStr = (q - 1).toString())
                                        }
                                    },
                                    modifier = Modifier.size(40.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                                ) {
                                    Text("-", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
                                }

                                // Champ Nombre libre (permet de taper directement 1, 2, 3, 10, etc.)
                                OutlinedTextField(
                                    value = parcel.quantityStr,
                                    onValueChange = { qInput ->
                                        parcels[index] = parcel.copy(quantityStr = qInput.filter { it.isDigit() })
                                    },
                                    label = { Text("Quantité", fontSize = 10.sp) },
                                    placeholder = { Text("1") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.width(72.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = SafetyOrange,
                                        unfocusedBorderColor = ObsidianSurface
                                    )
                                )

                                // Bouton + pour la quantité
                                OutlinedButton(
                                    onClick = {
                                        val q = parcel.quantity
                                        parcels[index] = parcel.copy(quantityStr = (q + 1).toString())
                                    },
                                    modifier = Modifier.size(40.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                                ) {
                                    Text("+", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
                                }

                                Spacer(modifier = Modifier.width(4.dp))

                                Text(
                                    text = "colis de ce type",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Champ Nom / Nature du colis (100% pleine largeur, texte libre)
                            OutlinedTextField(
                                value = parcel.nature,
                                onValueChange = { newNat ->
                                    parcels[index] = parcel.copy(nature = newNat)
                                },
                                label = { Text("Nom / Nature du colis *", fontSize = 11.5.sp) },
                                placeholder = { Text("Ex: Cartons, Sacs rouges et verts, Matelas...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = SafetyOrange,
                                    unfocusedBorderColor = ObsidianSurface
                                )
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            // Puces raccourcis rapides pour le nom
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("Cartons", "Sacs", "Valises", "Matelas", "Caisses", "Effets persos", "Meubles", "Électro").forEach { chip ->
                                    FilterChip(
                                        selected = parcel.nature.equals(chip, ignoreCase = true),
                                        onClick = {
                                            parcels[index] = parcel.copy(nature = chip)
                                        },
                                        label = { Text(chip, fontSize = 10.5.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = SafetyOrange.copy(alpha = 0.25f),
                                            selectedLabelColor = SafetyOrange,
                                            containerColor = ObsidianDarkest,
                                            labelColor = TextSecondary
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Poids et Prix indicatifs pour ce type de colis (Facultatifs / Standart vide)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = parcel.weightStr,
                                    onValueChange = { wInput ->
                                        val lineW = wInput.toDoubleOrNull() ?: 0.0
                                        val autoPrice = if (lineW > 0.0) {
                                            val p = lineW * ratePerKg
                                            if (p % 1.0 == 0.0) p.toLong().toString() else p.toString()
                                        } else ""
                                        parcels[index] = parcel.copy(
                                            weightStr = wInput,
                                            priceStr = autoPrice
                                        )
                                        syncTotalsFromParcels()
                                    },
                                    label = { Text("Poids ce type (kg) (opt.)", fontSize = 10.5.sp) },
                                    placeholder = { Text("Ex: 10", fontSize = 10.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = SafetyOrange,
                                        unfocusedBorderColor = ObsidianSurface
                                    )
                                )

                                OutlinedTextField(
                                    value = parcel.priceStr,
                                    onValueChange = { pInput ->
                                        parcels[index] = parcel.copy(priceStr = pInput)
                                        syncTotalsFromParcels()
                                    },
                                    label = { Text("Prix ce type (€) (opt.)", fontSize = 10.5.sp) },
                                    placeholder = { Text("Auto (2 €/kg)", fontSize = 9.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = SafetyOrange,
                                        unfocusedBorderColor = ObsidianSurface
                                    )
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Statut individuel du colis (En attente, Chargé, Livré)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Statut colis :",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextSecondary
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    listOf(
                                        Triple("PENDING", "En attente", AmberWarning),
                                        Triple("LOADED", "Chargé", Color(0xFF38BDF8)),
                                        Triple("DELIVERED", "Livré", EmeraldSuccess)
                                    ).forEach { (statusCode, statusLabel, statusColor) ->
                                        val isSelected = (parcel.status.uppercase() == statusCode)
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = {
                                                parcels[index] = parcel.copy(status = statusCode)
                                            },
                                            label = {
                                                Text(
                                                    text = statusLabel,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = statusColor.copy(alpha = 0.22f),
                                                selectedLabelColor = statusColor,
                                                containerColor = ObsidianDarkest,
                                                labelColor = TextSecondary
                                            ),
                                            border = FilterChipDefaults.filterChipBorder(
                                                enabled = true,
                                                selected = isSelected,
                                                borderColor = if (isSelected) statusColor else ObsidianSurface
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Bouton pour ajouter un autre type de colis
                Button(
                    onClick = {
                        parcels.add(FormParcelItem(quantityStr = "1", nature = "Colis"))
                        syncTotalsFromParcels()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_parcel_type_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianElevated),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("+ Ajouter un autre type de colis (Sac, Matelas...)", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Badge récapitulatif total colis
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianDarkest)
                        .border(1.dp, ObsidianSurface, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("📦 Total colis de l'envoi :", fontSize = 11.5.sp, color = TextSecondary)
                        Text(
                            text = "$totalColis colis (${parcels.joinToString(" + ") { "${it.quantity} ${it.nature.ifBlank { "Colis" }}" }})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = SafetyOrange
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // ==============================================================
                // GROS CADRE ULTRA-VISIBLE : POIDS TOTAL & PRIX TOTAL DE LA BALANCE
                // ==============================================================
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SafetyOrange.copy(alpha = 0.1f))
                        .border(1.5.dp, SafetyOrange, RoundedCornerShape(12.dp))
                        .padding(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(SafetyOrange)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "⚖️ POIDS TOTAL & PRIX GLOBAL (BALANCE)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                color = SafetyOrange
                            )
                        }

                        Text(
                            text = "Pesez l'ensemble des colis sur votre balance et tapez le poids total ci-dessous :",
                            fontSize = 10.5.sp,
                            color = TextSecondary
                        )

                        // Champ 1 : Poids Total (kg)
                        OutlinedTextField(
                            value = totalWeightStr,
                            onValueChange = { wStr ->
                                totalWeightStr = wStr
                                isWeightManuallyEdited = wStr.isNotBlank()
                                if (!isPriceManuallyEdited) {
                                    val w = wStr.toDoubleOrNull() ?: 0.0
                                    val autoP = w * ratePerKg
                                    totalPriceStr = if (autoP > 0) {
                                        if (autoP % 1.0 == 0.0) autoP.toLong().toString() else autoP.toString()
                                    } else ""
                                }
                            },
                            label = { Text("POIDS TOTAL DE LA BALANCE (kg) *", fontWeight = FontWeight.Bold) },
                            placeholder = { Text("Ex: 45") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("total_weight_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SafetyOrange,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedLabelColor = SafetyOrange
                            )
                        )

                        // Prix total en Euro (€) uniquement
                        OutlinedTextField(
                            value = totalPriceStr,
                            onValueChange = { pStr ->
                                totalPriceStr = pStr
                                isPriceManuallyEdited = pStr.isNotBlank()
                            },
                            label = { Text("PRIX TOTAL À FACTURER (€) *", fontWeight = FontWeight.Bold) },
                            placeholder = { Text("Calculé auto ou saisie libre (ex: 30)") },
                            supportingText = if (totalPrice > 0.0) {
                                {
                                    Text(
                                        text = "Devise unique : Euro (€)",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = EmeraldSuccess
                                    )
                                }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("total_price_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = EmeraldSuccess,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedLabelColor = EmeraldSuccess
                            )
                        )

                        // Boutons forfaits rapides en Euro (€)
                        val quickForfaits = listOf("5", "10", "15", "20", "25", "30", "40", "50", "60", "100")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickForfaits.forEach { forfait ->
                                FilterChip(
                                    selected = totalPriceStr == forfait,
                                    onClick = {
                                        totalPriceStr = forfait
                                        isPriceManuallyEdited = true
                                    },
                                    label = { Text("$forfait €", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = EmeraldSuccess,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }

                        // Récapitulatif et bouton de réalignement sur les colis
                        val filledWeightsSum = parcels.mapNotNull { it.weightStr.toDoubleOrNull() }.filter { it > 0.0 }.sum()
                        val filledPricesSum = parcels.mapNotNull { it.priceStr.toDoubleOrNull() }.filter { it > 0.0 }.sum()

                        if (filledWeightsSum > 0.0 || filledPricesSum > 0.0) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ObsidianDarkest)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Somme des colis : ${if (filledWeightsSum % 1.0 == 0.0) filledWeightsSum.toLong() else filledWeightsSum} kg • ${if (filledPricesSum % 1.0 == 0.0) filledPricesSum.toLong() else filledPricesSum} $currencySymbol",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        isWeightManuallyEdited = false
                                        isPriceManuallyEdited = false
                                        syncTotalsFromParcels(forceWeight = true, forcePrice = true)
                                    },
                                    label = { Text("🔄 Réaligner", fontSize = 10.sp, color = SafetyOrange) },
                                    colors = FilterChipDefaults.filterChipColors(containerColor = ObsidianSurface)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // ==============================================================
                // ENCADRÉ RÉCAPITULATIF FINAL AVANT FACTURATION (TRÈS VISIBLE)
                // ==============================================================
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianDarkest)
                        .border(1.5.dp, ObsidianSurface, RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "RÉSUMÉ EXPÉDITION POUR LE BON :",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "$totalColis colis (${parcels.joinToString(" + ") { "${it.quantity} ${it.nature.ifBlank { "Colis" }}" }}) • ${if (totalWeight % 1.0 == 0.0) totalWeight.toLong() else totalWeight} kg au total",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }

                        if (canEditAmounts) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "MONTANT TOTAL :",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SafetyOrange
                                )
                                Text(
                                    text = Formatters.formatCurrency(totalPrice, selectedCurrency),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = EmeraldSuccess
                                )
                            }
                        }
                    }
                }
            }

            // 5. Facturation & Statut du Règlement
            ObsidianSectionCard(title = "5. Facturation & Règlement", icon = Icons.Default.Payments) {
                if (!canEditAmounts) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(ObsidianDarkest)
                            .padding(14.dp)
                    ) {
                        Text(
                            text = editingVoucher?.paymentStatus?.ifBlank { "PAYE" } ?: "PAYE",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = EmeraldSuccess
                        )
                    }
                } else {
                // Big Final Total Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(ObsidianDarkest)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("PRIX TOTAL FINAL :", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                            val isManualPrice = totalPriceStr.isNotBlank() && isPriceManuallyEdited
                            Text(
                                text = if (isManualPrice) "Prix global saisi / négocié (EUR)" else "Calculé selon le tarif (2 €/kg)",
                                fontSize = 10.sp,
                                color = if (isManualPrice) SafetyOrange else EmeraldSuccess
                            )
                        }
                        Text(
                            text = Formatters.formatCurrency(totalPrice, selectedCurrency),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = SafetyOrange
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text("Statut du Règlement :", fontSize = 12.sp, color = TextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("PAYE" to "Payé", "AVANCE" to "Avance", "NON_PAYE" to "Non Payé").forEach { (key, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clickable { paymentStatus = key }
                                .padding(end = 12.dp)
                        ) {
                            RadioButton(selected = paymentStatus == key, onClick = { paymentStatus = key })
                            Text(label, fontSize = 12.sp, color = TextPrimary)
                        }
                    }
                }

                if (paymentStatus == "AVANCE") {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = advanceAmountStr,
                        onValueChange = { advanceAmountStr = it },
                        label = { Text("Montant de l'avance reçue (€) *") },
                        placeholder = { Text("Ex: 10") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Calculated Reste à Payer Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (remainingAmount > 0) RoseDanger.copy(alpha = 0.15f) else EmeraldSuccess.copy(alpha = 0.15f))
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("RESTE À RECOUVRER :", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TextPrimary)
                        Text(
                            text = Formatters.formatCurrency(remainingAmount, selectedCurrency),
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp,
                            color = if (remainingAmount > 0) RoseDanger else EmeraldSuccess
                        )
                    }
                }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text("Mode de Paiement :", fontSize = 12.sp, color = TextSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("ESPECES", "CHEQUE", "VIREMENT", "A_LA_LIVRAISON").forEach { m ->
                        FilterChip(
                            selected = paymentMethod == m,
                            onClick = { paymentMethod = m },
                            label = { Text(m.replace("_", " "), fontSize = 10.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SafetyOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            // 6. Prise / Chargement de Photos Smartphone (Bon Réel & Colis)
            ObsidianSectionCard(title = "6. Photos & Preuves Smartphone", icon = Icons.Default.CameraAlt) {
                Text(
                    text = "Prenez en photo ou chargez depuis la galerie (même plus tard si les colis ne sont pas encore présents).",
                    fontSize = 11.sp,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text("Bon réel manuscrit", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { cameraLauncher.launch() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (bonReelCaptured) EmeraldSuccess else SafetyOrange)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (bonReelCaptured) "Reprendre ✓" else "Caméra",
                            fontSize = 11.sp,
                            color = TextPrimary
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            bonReelGalleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("form_bon_reel_gallery_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (bonReelCaptured) EmeraldSuccess else SafetyOrange)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Galerie",
                            fontSize = 11.sp,
                            color = TextPrimary
                        )
                    }
                }

                if (!bonReelPhotoPath.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FormPhotoThumbnail(
                        path = bonReelPhotoPath!!,
                        contentDescription = "Aperçu Bon Réel",
                        onRemove = {
                            bonReelPhotoPath = null
                            bonReelCaptured = false
                        }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = ObsidianSurface, thickness = 1.dp)
                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = if (parcelPhotoPaths.isNotEmpty()) "Photos des colis (${parcelPhotoPaths.size})" else "Photos des colis (facultatif)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { parcelCameraLauncher.launch() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = AmberWarning)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Photo Colis", fontSize = 11.sp, color = TextPrimary)
                    }
                    OutlinedButton(
                        onClick = {
                            parcelGalleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("form_parcel_gallery_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp), tint = AmberWarning)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Charger Galerie", fontSize = 11.sp, color = TextPrimary)
                    }
                }

                if (parcelPhotoPaths.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        parcelPhotoPaths.forEachIndexed { idx, path ->
                            FormPhotoThumbnail(
                                path = path,
                                contentDescription = "Photo colis ${idx + 1}",
                                onRemove = { parcelPhotoPaths.removeAt(idx) }
                            )
                        }
                    }
                }
            }

            // 7. Volet Sous-traitance Externe
            ObsidianSectionCard(title = "7. Sous-traitance / Transporteur Tiers", icon = Icons.Default.Business) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Expédition Sous-Traitée", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text("CTM, Ghazala Messagerie, SDTM...", fontSize = 10.sp, color = TextSecondary)
                    }
                    Switch(
                        checked = isExternalTransport,
                        onCheckedChange = { enabled ->
                            isExternalTransport = enabled
                            if (!enabled) {
                                externalCarrierName = ""
                                externalCarrierPhone = ""
                                externalCarrierVoucherRef = ""
                                externalCostStr = ""
                            }
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = SafetyOrange)
                    )
                }

                if (isExternalTransport) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val matchingCarriers = remember(carrierOptions, externalCarrierName) {
                        val q = externalCarrierName.trim().lowercase()
                        if (q.isBlank()) carrierOptions
                        else carrierOptions.filter { it.first.lowercase().contains(q) }
                    }
                    val isNewCarrierName = remember(carrierOptions, externalCarrierName) {
                        val clean = externalCarrierName.trim()
                        clean.isNotBlank() && carrierOptions.none {
                            com.example.data.model.SavedCarrier.normalizeKey(it.first) ==
                                com.example.data.model.SavedCarrier.normalizeKey(clean)
                        }
                    }

                    OutlinedTextField(
                        value = externalCarrierName,
                        onValueChange = { externalCarrierName = it },
                        label = { Text("Nom du transporteur externe") },
                        placeholder = { Text("Rechercher ou saisir un nouveau transporteur...") },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(18.dp))
                        },
                        trailingIcon = {
                            if (externalCarrierName.isNotBlank()) {
                                IconButton(onClick = { externalCarrierName = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Effacer", tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("external_carrier_name_input")
                    )

                    if (matchingCarriers.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (externalCarrierName.isBlank()) {
                                "Transporteurs enregistrés (${matchingCarriers.size}) :"
                            } else {
                                "Suggestions correspondantes (${matchingCarriers.size}) :"
                            },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            matchingCarriers.take(12).forEach { (name, phone) ->
                                val selected = com.example.data.model.SavedCarrier.normalizeKey(externalCarrierName) ==
                                    com.example.data.model.SavedCarrier.normalizeKey(name)
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        externalCarrierName = name
                                        if (phone.isNotBlank() && externalCarrierPhone.isBlank()) {
                                            externalCarrierPhone = phone
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = name,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ObsidianDarkest,
                                        labelColor = TextPrimary,
                                        selectedContainerColor = SafetyOrange,
                                        selectedLabelColor = Color.White
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }

                    if (isNewCarrierName) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "✓ Nouveau transporteur : « ${externalCarrierName.trim()} » sera enregistré automatiquement dans votre liste.",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = EmeraldSuccess
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = externalCarrierVoucherRef,
                            onValueChange = { externalCarrierVoucherRef = it },
                            label = { Text("Réf Récépissé Tiers") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )

                        OutlinedTextField(
                            value = externalCostStr,
                            onValueChange = { externalCostStr = it },
                            label = { Text("Coût payé ($currencySymbol)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Raccourci rapide : tarif sous-traitance 1 kg = 1 € et transporteur France par défaut
                    if (totalWeight > 0.0 || selectedOriginCountry == Voucher.ORIGIN_FRANCE) {
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (selectedOriginCountry == Voucher.ORIGIN_FRANCE) {
                                FilterChip(
                                    selected = com.example.data.model.SavedCarrier.normalizeKey(externalCarrierName) ==
                                        com.example.data.model.SavedCarrier.normalizeKey(DepartureGroup.DEFAULT_FRANCE_CARRIER),
                                    onClick = {
                                        externalCarrierName = DepartureGroup.DEFAULT_FRANCE_CARRIER
                                        if (totalWeight > 0.0) {
                                            val calc = Voucher.roundCurrency(totalWeight * DepartureGroup.DEFAULT_FRANCE_RATE_PER_KG)
                                            externalCostStr = if (calc % 1.0 == 0.0) calc.toInt().toString() else calc.toString()
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = "Ali Oubaha (1 kg = 1 €)",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("chip_ali_oubaha_france")
                                )
                            }
                            if (totalWeight > 0.0) {
                                val suggestedCost = Voucher.roundCurrency(totalWeight * DepartureGroup.DEFAULT_FRANCE_RATE_PER_KG)
                                val suggestedText = if (suggestedCost % 1.0 == 0.0) suggestedCost.toInt().toString() else suggestedCost.toString()
                                FilterChip(
                                    selected = externalCostStr == suggestedText,
                                    onClick = { externalCostStr = suggestedText },
                                    label = {
                                        Text(
                                            text = "Calculer 1 kg = 1 € ($suggestedText €)",
                                            fontSize = 11.sp
                                        )
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("chip_rate_1kg_1eur")
                                )
                            }
                        }
                    }
                }
            }

            // 8. Remarque & Consignes Particulières (Facultatif mais très visible)
            ObsidianSectionCard(
                title = "8. Remarque & Consigne Spéciale (Facultatif)",
                icon = Icons.Default.PushPin
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Facultatif : Notez toute consigne particulière pour ce bon (ex: garder le bagage jusqu'à l'arrivée du client, colis fragile, client prévenu...). Dès qu'une remarque est notée, elle apparaîtra avec un bandeau ambré et une icône très visibles lors du défilement des bons et clients.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )

                    // Suggestions rapides pour remplir en un clic
                    Text(
                        text = "💡 Suggestions rapides (cliquez pour insérer) :",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AmberWarning
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "📌 Garder le bagage jusqu'à l'arrivée du client",
                            "⚠️ Colis très fragile - Ne pas empiler",
                            "📞 Appeler le destinataire avant livraison",
                            "⏳ Conserver à l'agence 48h max",
                            "🔒 Remettre uniquement sur présentation CIN"
                        ).forEach { suggestion ->
                            val cleanText = suggestion.substringAfter(" ")
                            val isSelected = remarks.contains(cleanText)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    remarks = if (remarks.isBlank()) {
                                        cleanText
                                    } else if (!remarks.contains(cleanText)) {
                                        "$remarks - $cleanText"
                                    } else {
                                        remarks
                                    }
                                },
                                label = {
                                    Text(suggestion, fontSize = 10.5.sp)
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianDarkest,
                                    labelColor = TextPrimary,
                                    selectedContainerColor = AmberWarning.copy(alpha = 0.22f),
                                    selectedLabelColor = AmberWarning
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = if (isSelected) AmberWarning else ObsidianSurface
                                )
                            )
                        }
                    }

                    // Champ de texte libre multi-lignes pour la remarque
                    OutlinedTextField(
                        value = remarks,
                        onValueChange = { remarks = it },
                        label = { Text("Texte libre de la remarque / consigne", fontWeight = FontWeight.SemiBold) },
                        placeholder = { Text("Ex: Garder le bagage à l'agence jusqu'à l'arrivée du client vendredi...") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voucher_remarks_input"),
                        minLines = 3,
                        maxLines = 5,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AmberWarning,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedLabelColor = AmberWarning,
                            cursorColor = AmberWarning
                        )
                    )

                    // Aperçu en direct du bandeau ultra-visible tel qu'il apparaîtra lors du défilement
                    if (remarks.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(AmberWarning.copy(alpha = 0.16f))
                                .border(1.5.dp, AmberWarning, RoundedCornerShape(10.dp))
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.PushPin,
                                        contentDescription = null,
                                        tint = AmberWarning,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "APERÇU DU BANDEAU VISIBLE DANS LA LISTE :",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = AmberWarning
                                    )
                                }
                                Text(
                                    text = remarks,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Champ CIN au retrait (visible surtout lors de la modification ou récupération des colis)
            if (isEditMode) {
                OutlinedTextField(
                    value = pickupCin,
                    onValueChange = { pickupCin = it.uppercase() },
                    label = { Text("N° CIN Retrait (si colis récupéré)") },
                    placeholder = { Text("Ex : AB123456") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_pickup_cin_input")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Submit Button
            Button(
                onClick = { saveVoucherAction() },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("submit_voucher_button"),
                colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(if (isEditMode) Icons.Default.Edit else Icons.Default.Check, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isEditMode) "Enregistrer les Modifications du Bon" else "Enregistrer le Bon (ou Brouillon rapide)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(84.dp))
            }
        }
    }

    if (showTrackingSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showTrackingSettingsDialog = false },
            title = {
                Text(
                    text = "Paramètres du N° de Suivi",
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Modifiez le préfixe ou le compteur de départ pour la numérotation automatique :",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )

                    OutlinedTextField(
                        value = dialogPrefix,
                        onValueChange = { dialogPrefix = it.uppercase() },
                        label = { Text("Préfixe (ex: LT-, LOY-)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = dialogSequence,
                        onValueChange = { dialogSequence = it.filter { char -> char.isDigit() } },
                        label = { Text("Prochain Numéro") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    val previewNum = dialogSequence.toLongOrNull() ?: 1001L
                    Text(
                        text = "Aperçu : $dialogPrefix${String.format(java.util.Locale.US, "%06d", previewNum)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SafetyOrange
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val seq = dialogSequence.toLongOrNull() ?: 1001L
                        viewModel.updateTrackingSettings(dialogPrefix, seq)
                        showTrackingSettingsDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange)
                ) {
                    Text("Enregistrer")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showTrackingSettingsDialog = false }) {
                    Text("Annuler")
                }
            }
        )
    }
}

@Composable
private fun ObsidianSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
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
                Icon(icon, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(18.dp))
                Text(text = title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
            }
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = ObsidianSurface)
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun FormPhotoThumbnail(
    path: String,
    contentDescription: String,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val model: Any = remember(path) {
        if (PhotoStorageHelper.isRemoteUrl(path)) path else File(path)
    }
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianDarkest)
            .border(1.dp, ObsidianElevated, RoundedCornerShape(10.dp))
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
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(3.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(RoseDanger.copy(alpha = 0.92f))
                .clickable { onRemove() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = "Retirer",
                tint = Color.White,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}
