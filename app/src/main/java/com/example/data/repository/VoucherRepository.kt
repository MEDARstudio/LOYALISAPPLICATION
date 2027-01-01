package com.example.data.repository

import android.content.Context
import com.example.data.local.AgencyConfigDao
import com.example.data.local.AgentProfileDao
import com.example.data.local.DeliveryGroupDao
import com.example.data.local.DepartureGroupDao
import com.example.data.local.NationalTransferDao
import com.example.data.local.SavedCarrierDao
import com.example.data.local.SavedCityDao
import com.example.data.local.VoucherDao
import com.example.util.PhotoStorageHelper
import com.example.data.model.AgencyConfig
import com.example.data.model.AgentProfile
import com.example.data.model.AuditEntry
import com.example.data.model.DeliveryGroup
import com.example.data.model.DepartureGroup
import com.example.data.model.DepartureStats
import com.example.data.model.NationalTransfer
import com.example.data.model.SavedCarrier
import com.example.data.model.SavedCity
import com.example.data.model.Voucher
import com.example.data.model.VoucherItem
import com.example.data.remote.ApiResponse
import com.example.data.remote.GoogleSheetsApiClient
import com.example.data.remote.PublicAccount
import com.example.data.remote.ServerHistoryEntry
import com.example.data.remote.SessionManager
import com.example.data.remote.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

sealed class SyncOutcome {
    data class Confirmed(val message: String, val voucher: Voucher? = null) : SyncOutcome()
    data class QueuedOffline(val message: String, val voucher: Voucher? = null) : SyncOutcome()
    data class VersionConflict(val message: String, val localVoucher: Voucher, val serverVoucher: Voucher?) : SyncOutcome()
    data class Rejected(val code: String, val message: String) : SyncOutcome()
}

data class FullSyncSummary(
    val pushedCount: Int = 0,
    val pulledCount: Int = 0,
    val conflictCount: Int = 0,
    val errorCount: Int = 0,
    val autoResolvedCount: Int = 0,
    val message: String = "",
    val unauthorized: Boolean = false,
    val updatedSession: UserSession? = null
)

class VoucherRepository(
    private val voucherDao: VoucherDao,
    private val agentProfileDao: AgentProfileDao,
    private val agencyConfigDao: AgencyConfigDao,
    private val savedCityDao: SavedCityDao,
    private val apiClient: GoogleSheetsApiClient = GoogleSheetsApiClient(),
    private val sessionManager: SessionManager? = null,
    private val deliveryGroupDao: DeliveryGroupDao? = null,
    private val savedCarrierDao: SavedCarrierDao? = null,
    private val departureGroupDao: DepartureGroupDao? = null,
    private val nationalTransferDao: NationalTransferDao? = null
) {
    val allVouchers: Flow<List<Voucher>> = voucherDao.getAllVouchers()
    val allProfiles: Flow<List<AgentProfile>> = agentProfileDao.getAllProfiles()
    val agencyConfig: Flow<AgencyConfig?> = agencyConfigDao.getConfig()
    val allCities: Flow<List<SavedCity>> = savedCityDao.getAllCities()
    val unsyncedCount: Flow<Int> = voucherDao.observeUnsyncedCount()

    private val syncMutex = Mutex()
    private val trackingMutex = Mutex()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun initializeDefaults() = withContext(Dispatchers.IO) {
        // Aucun compte par défaut : tous les comptes sont créés manuellement depuis l'application
        // puis validés (rôle + statut ACTIF) par l'administrateur sur Google Sheets.

        // Initialize AgencyConfig if missing
        if (agencyConfigDao.getConfigSnapshot() == null) {
            agencyConfigDao.saveConfig(
                AgencyConfig(
                    agencyName = "LOYALIS Trans",
                    agentName = "",
                    activeUsername = "",
                    agencyCity = "Casablanca",
                    agencyPhone = "+212 781-612019",
                    managerEmail = "mmlprod.infos@gmail.com",
                    agencyAddress = "Quartier Al-Oussra Lotissement Marbouha, Rue 7 N°16, Aïn Chock, Casablanca",
                    trackingPrefix = "LT-",
                    googleSheetsUrl = AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL,
                    currency = "EUR"
                )
            )
        } else {
            val existing = agencyConfigDao.getConfigSnapshot()
            if (existing != null) {
                val updatedEmail = if (existing.managerEmail.isBlank() || existing.managerEmail == "loyalistrans@gmail.com") {
                    "mmlprod.infos@gmail.com"
                } else {
                    existing.managerEmail
                }
                val updatedUrl = existing.googleSheetsUrl.ifBlank { AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL }
                if (updatedEmail != existing.managerEmail || updatedUrl != existing.googleSheetsUrl || existing.currency != Voucher.CURRENCY_EUR) {
                    agencyConfigDao.saveConfig(
                        existing.copy(
                            managerEmail = updatedEmail,
                            googleSheetsUrl = updatedUrl,
                            currency = Voucher.CURRENCY_EUR
                        )
                    )
                }
            }
        }

        // Convert any lingering local legacy DH vouchers to Euro (€) silently (÷ 10)
        val legacyLocal = voucherDao.getAllVouchersIncludingDeletedSnapshot().filter { it.isLegacyDh }
        if (legacyLocal.isNotEmpty()) {
            for (v in legacyLocal) {
                val newTotal = Voucher.roundCurrency(v.totalPrice / Voucher.DH_PER_EURO)
                val newAdvanceRaw = Voucher.roundCurrency(v.advanceAmount / Voucher.DH_PER_EURO)
                val newRemainingRaw = if (v.remainingAmount > 0.0) {
                    Voucher.roundCurrency(v.remainingAmount / Voucher.DH_PER_EURO)
                } else {
                    maxOf(0.0, Voucher.roundCurrency(newTotal - newAdvanceRaw))
                }
                val (newAdvance, newRemaining, newPayStatus) = Voucher.reconcileFinancials(
                    totalPrice = newTotal,
                    advanceAmount = newAdvanceRaw,
                    paymentStatus = v.paymentStatus,
                    remainingAmount = newRemainingRaw
                )
                val newExternalCost = Voucher.roundCurrency(v.externalCost / Voucher.DH_PER_EURO)
                val newItems = v.parseItems().map { item ->
                    item.copy(price = Voucher.roundCurrency(item.price / Voucher.DH_PER_EURO))
                }
                voucherDao.updateVoucher(
                    v.copy(
                        totalPrice = newTotal,
                        advanceAmount = newAdvance,
                        remainingAmount = newRemaining,
                        paymentStatus = newPayStatus,
                        externalCost = newExternalCost,
                        itemsJson = Voucher.serializeItems(newItems),
                        currency = Voucher.CURRENCY_EUR
                    )
                )
            }
        }

        // Seed default Moroccan cities if empty
        if (savedCityDao.countCities() == 0) {
            val defaultCities = listOf(
                "Agadir", "Casablanca", "Marrakech", "Rabat", "Tanger", "Fès", "Meknès",
                "Oujda", "Laâyoune", "Dakhla", "Tétouan", "Kenitra", "Safi", "Mohammedia",
                "El Jadida", "Béni Mellal", "Nador", "Taroudant", "Tiznit", "Guelmim",
                "Errachidia", "Ouarzazate"
            ).map { SavedCity(name = it, normalizedName = SavedCity.normalize(it)) }
            savedCityDao.insertCities(defaultCities)
        }

        // Cleanup any legacy demo vouchers so the user starts completely clean
        val demoTracking = listOf("0000001", "0000002", "0000003", "0000004")
        demoTracking.forEach { num ->
            val demo = voucherDao.findByTrackingNumber(num)
            if (demo != null) {
                voucherDao.deleteVoucher(demo)
            }
        }

        // Normalize legacy tracking numbers to standard 6-digit format & repair/backfill sequence numbers
        val existingVouchers = voucherDao.getVouchersSnapshot()
        for (v in existingVouchers) {
            val normalizedTracking = Voucher.normalizeTrackingNumber(v.trackingNumber)
            val digits = normalizedTracking.filter { it.isDigit() }.toLongOrNull()
            val fixedSeq = if (digits != null && digits > 0 && v.sequenceNumber <= 1) digits else v.sequenceNumber
            if (normalizedTracking != v.trackingNumber || fixedSeq != v.sequenceNumber) {
                voucherDao.updateVoucher(v.copy(trackingNumber = normalizedTracking, sequenceNumber = fixedSeq))
            }
        }
        // Normalize trackingNumbersJson in delivery & departure groups
        deliveryGroupDao?.getAllGroupsSnapshot()?.forEach { g ->
            val normTracks = Voucher.normalizeTrackingListJson(g.trackingNumbersJson)
            if (normTracks != g.trackingNumbersJson) {
                deliveryGroupDao.updateGroup(g.copy(trackingNumbersJson = normTracks))
            }
        }
        departureGroupDao?.getAllDeparturesSnapshot()?.forEach { d ->
            val normTracks = Voucher.normalizeTrackingListJson(d.trackingNumbersJson)
            if (normTracks != d.trackingNumbersJson) {
                departureGroupDao.updateDeparture(d.copy(trackingNumbersJson = normTracks))
            }
        }
        nationalTransferDao?.getAllTransfersSnapshot()?.forEach { t ->
            val normTracks = Voucher.normalizeTrackingListJson(t.trackingNumbersJson)
            val normCode = NationalTransfer.normalizeTransferCode(t.transferCode)
            if (normTracks != t.trackingNumbersJson || normCode != t.transferCode) {
                nationalTransferDao.updateTransfer(t.copy(trackingNumbersJson = normTracks, transferCode = normCode))
            }
        }

        // Ensure agencyConfig.lastSequenceNumber is at least higher than existing vouchers
        val currentConfig = agencyConfigDao.getConfigSnapshot()
        if (currentConfig != null) {
            val maxSeq = voucherDao.getMaxSequenceNumber() ?: 0L
            val maxFromTracking = existingVouchers.maxOfOrNull { v ->
                val digits = v.trackingNumber.filter { it.isDigit() }.toLongOrNull() ?: 0L
                maxOf(v.sequenceNumber, digits)
            } ?: 0L
            val highest = maxOf(maxSeq, maxFromTracking)
            if (highest >= currentConfig.lastSequenceNumber) {
                agencyConfigDao.saveConfig(currentConfig.copy(lastSequenceNumber = highest + 1))
            }
        }
    }

    data class GeneratedTracking(
        val trackingNumber: String,
        val sequenceNumber: Long
    )

    suspend fun generateNextTrackingNumber(): GeneratedTracking = withContext(Dispatchers.IO) {
        trackingMutex.withLock {
            val config = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
            val maxFromDb = voucherDao.getMaxSequenceNumber() ?: 0L
            val allVouchers = voucherDao.getVouchersSnapshot()
            val maxFromTracking = allVouchers.maxOfOrNull { v ->
                val digits = v.trackingNumber.filter { it.isDigit() }.toLongOrNull() ?: 0L
                maxOf(v.sequenceNumber, digits)
            } ?: 0L

            val nextSeq = maxOf(config.lastSequenceNumber, maxFromDb + 1, maxFromTracking + 1)
            val prefix = config.trackingPrefix.trim()
            val generated = Voucher.formatTrackingNumber(prefix, nextSeq)

            // Advance sequence number in database configuration so future calls and UI advance immediately
            agencyConfigDao.saveConfig(config.copy(lastSequenceNumber = nextSeq + 1))

            GeneratedTracking(
                trackingNumber = generated,
                sequenceNumber = nextSeq
            )
        }
    }

    suspend fun getNextTrackingNumber(): String = withContext(Dispatchers.IO) {
        generateNextTrackingNumber().trackingNumber
    }

    suspend fun updateTrackingConfig(prefix: String, nextSequence: Long) = withContext(Dispatchers.IO) {
        val current = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
        agencyConfigDao.saveConfig(
            current.copy(
                trackingPrefix = prefix.trim().uppercase(Locale.ROOT),
                lastSequenceNumber = nextSequence
            )
        )
    }

    suspend fun updateAgencyConfig(updated: AgencyConfig) = withContext(Dispatchers.IO) {
        agencyConfigDao.saveConfig(updated)
    }

    suspend fun getLastDepartureCity(): String = withContext(Dispatchers.IO) {
        val cfg = agencyConfigDao.getConfigSnapshot()
        if (!cfg?.agencyCity.isNullOrBlank()) {
            cfg!!.agencyCity
        } else {
            val lastVoucher = voucherDao.getVouchersSnapshot().maxByOrNull { it.createdAt }
            lastVoucher?.departureCity ?: "Casablanca"
        }
    }

    suspend fun setLastDepartureCity(city: String) = withContext(Dispatchers.IO) {
        val clean = city.trim()
        if (clean.isNotBlank()) {
            val cfg = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
            agencyConfigDao.saveConfig(cfg.copy(agencyCity = clean))
        }
    }

    suspend fun getVoucherById(id: String): Voucher? = withContext(Dispatchers.IO) {
        voucherDao.getVouchersSnapshot().firstOrNull { it.id == id }
    }

    suspend fun insertVoucher(voucher: Voucher) = withContext(Dispatchers.IO) {
        voucherDao.insertVoucher(voucher)
        setLastDepartureCity(voucher.departureCity)
    }

    suspend fun updateVoucher(voucher: Voucher) = withContext(Dispatchers.IO) {
        voucherDao.updateVoucher(voucher)
        setLastDepartureCity(voucher.departureCity)
    }

    /**
     * Supprime automatiquement les images locales des bons afin de préserver le stockage :
     * - Bon LIVRÉ : images locales supprimées après 7 jours (depuis la date de mise à jour/livraison).
     * - Bon EN ATTENTE / EN TRANSIT / autre : images locales supprimées après 40 jours (depuis la création).
     * Supprime aussi les fichiers orphelins locaux de plus de 40 jours et le cache des reçus (> 7 jours).
     */
    suspend fun cleanupExpiredParcelPhotos(context: Context): Int = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        var deletedCount = 0
        val activeLocalPaths = mutableSetOf<String>()

        val vouchers = voucherDao.getVouchersSnapshot()
        vouchers.forEach { voucher ->
            val isDelivered = Voucher.normalizeStatus(voucher.status) == "LIVRE"
            val referenceMs = if (isDelivered) {
                if (voucher.updatedAt > 0L) voucher.updatedAt else voucher.createdAt
            } else {
                voucher.createdAt
            }
            val retentionMs = if (isDelivered) {
                PhotoStorageHelper.DELIVERED_PHOTO_RETENTION_MS
            } else {
                PhotoStorageHelper.UNDELIVERED_PHOTO_RETENTION_MS
            }
            val isExpired = referenceMs > 0L && (nowMs - referenceMs) >= retentionMs

            var updatedBonUri = voucher.bonReelPhotoUri
            var changed = false

            // 1. Photo du bon réel manuscrit
            val bonPath = voucher.bonReelPhotoUri?.trim()
            if (!bonPath.isNullOrBlank()) {
                if (!PhotoStorageHelper.isRemoteUrl(bonPath)) {
                    val file = File(bonPath)
                    if (isExpired) {
                        if (file.exists() && file.delete()) deletedCount++
                        updatedBonUri = null
                        changed = true
                    } else if (!file.exists()) {
                        updatedBonUri = null
                        changed = true
                    } else {
                        activeLocalPaths.add(file.absolutePath)
                    }
                } else if (isExpired) {
                    // Ne garder l'URL distante que si elle n'est pas expirée côté app
                    // (le nettoyage Drive est aussi assuré côté Google Apps Script).
                }
            }

            // 2. Photos des colis / litiges
            var updatedCaseJson = voucher.casePhotosJson
            if (voucher.casePhotosJson.isNotBlank() && voucher.casePhotosJson != "[]") {
                val paths = PhotoStorageHelper.parseParcelPhotoPaths(voucher.casePhotosJson)
                val kept = paths.filter { path ->
                    if (PhotoStorageHelper.isRemoteUrl(path)) {
                        true
                    } else {
                        val f = File(path)
                        if (isExpired) {
                            if (f.exists() && f.delete()) deletedCount++
                            false
                        } else if (!f.exists()) {
                            false
                        } else {
                            activeLocalPaths.add(f.absolutePath)
                            true
                        }
                    }
                }
                if (kept.size != paths.size) {
                    updatedCaseJson = JSONArray(kept).toString()
                    changed = true
                }
            }

            if (changed) {
                voucherDao.updateVoucher(
                    voucher.copy(
                        bonReelPhotoUri = updatedBonUri,
                        casePhotosJson = updatedCaseJson
                    )
                )
            }
        }

        // 3. Nettoyer les fichiers orphelins locaux (>= 40 jours) et reçus temporaires en cache (>= 7 jours)
        val orphanDeleted = PhotoStorageHelper.cleanupExpiredParcelPhotos(context, nowMs, activeLocalPaths)
        deletedCount + orphanDeleted.size
    }

    /**
     * Importe une liste de bons anciens depuis un CSV sans dupliquer les N° de suivi déjà présents.
     */
    suspend fun importVouchersFromCsv(
        vouchers: List<Voucher>,
        queueForSheetsSync: Boolean = false
    ): Int = withContext(Dispatchers.IO) {
        if (vouchers.isEmpty()) return@withContext 0
        val existingKeys = voucherDao.getVouchersSnapshot()
            .map { Voucher.trackingMatchKey(it.trackingNumber) }
            .filter { it.isNotBlank() }
            .toMutableSet()

        val toInsert = mutableListOf<Voucher>()
        vouchers.forEach { v ->
            val normalizedTracking = Voucher.normalizeTrackingNumber(v.trackingNumber)
            val key = Voucher.trackingMatchKey(normalizedTracking)
            if (key.isNotBlank() && existingKeys.add(key)) {
                val base = v.copy(trackingNumber = normalizedTracking)
                toInsert.add(
                    if (queueForSheetsSync) {
                        base.copy(
                            syncStatus = Voucher.SYNC_STATUS_PENDING_CREATE,
                            pendingRequestId = UUID.randomUUID().toString()
                        )
                    } else {
                        base.copy(syncStatus = Voucher.SYNC_STATUS_SYNCED)
                    }
                )
            }
        }
        if (toInsert.isNotEmpty()) {
            voucherDao.insertAll(toInsert)
        }
        toInsert.size
    }

    suspend fun deleteVoucherById(id: String) = withContext(Dispatchers.IO) {
        voucherDao.deleteVoucherById(id)
    }

    suspend fun deleteVouchersByIds(ids: List<String>) = withContext(Dispatchers.IO) {
        voucherDao.deleteVouchersByIds(ids)
    }

    suspend fun clearDatabase() = withContext(Dispatchers.IO) {
        voucherDao.clearAllVouchers()
    }

    suspend fun findByTrackingNumber(tracking: String): Voucher? = withContext(Dispatchers.IO) {
        val clean = Voucher.normalizeTrackingNumber(tracking)
        if (clean.isBlank()) return@withContext null
        val direct = voucherDao.findByTrackingNumber(clean)
            ?: voucherDao.findByTrackingNumber(tracking.trim())
        if (direct != null) return@withContext direct

        val targetKey = Voucher.trackingMatchKey(clean)
        val targetDigits = clean.filter { it.isDigit() }.trimStart('0').ifEmpty { "" }
        val snapshot = voucherDao.getVouchersSnapshot()
        snapshot.firstOrNull { v ->
            Voucher.trackingMatchKey(v.trackingNumber) == targetKey ||
            v.trackingNumber.equals(clean, ignoreCase = true) ||
            clean.endsWith(v.trackingNumber, ignoreCase = true) ||
            v.trackingNumber.endsWith(clean, ignoreCase = true) ||
            (targetDigits.isNotEmpty() && v.trackingNumber.filter { it.isDigit() }.trimStart('0') == targetDigits)
        }
    }

    private fun nextPendingSyncStatus(voucher: Voucher): String {
        return if (voucher.syncStatus == Voucher.SYNC_STATUS_PENDING_CREATE ||
            (voucher.syncStatus == Voucher.SYNC_STATUS_ERROR && voucher.serverCreatedAt.isBlank())
        ) {
            Voucher.SYNC_STATUS_PENDING_CREATE
        } else {
            Voucher.SYNC_STATUS_PENDING_UPDATE
        }
    }

    private fun normalizeTrackingKey(tracking: String): String =
        Voucher.trackingMatchKey(tracking)

    private fun isDuplicateSyncMessage(message: String): Boolean {
        val m = message.lowercase(Locale.ROOT)
        return m.contains("existe déjà") || m.contains("existe deja") || m.contains("doublon") || m.contains("duplicate_tracking")
    }

    private fun isSameVoucherContent(a: Voucher, b: Voucher): Boolean {
        val sameDate = a.date.trim() == b.date.trim() || a.date.isBlank() || b.date.isBlank()
        val samePrice = kotlin.math.abs(a.totalPrice - b.totalPrice) < 0.01
        val sameSender = a.senderName.trim().equals(b.senderName.trim(), ignoreCase = true)
        val sameRecipient = a.recipientName.trim().equals(b.recipientName.trim(), ignoreCase = true)
        val sameSenderPhone = a.senderPhone.filter { it.isDigit() }.let { ap ->
            val bp = b.senderPhone.filter { it.isDigit() }
            ap.isBlank() || bp.isBlank() || ap == bp
        }
        return sameDate && samePrice && sameSender && sameRecipient && sameSenderPhone
    }

    private fun mergePhotoFields(local: Voucher, server: Voucher): Pair<String?, String> {
        val srvBon = server.bonReelPhotoUri?.trim()
        val locBon = local.bonReelPhotoUri?.trim()
        val hasLocalPendingBon = !locBon.isNullOrBlank() &&
            !PhotoStorageHelper.isRemoteUrl(locBon) &&
            PhotoStorageHelper.photoExistsOrRemote(locBon)
        val mergedBon = when {
            PhotoStorageHelper.isRemoteUrl(srvBon) -> srvBon
            hasLocalPendingBon -> locBon
            else -> srvBon?.takeIf { it.isNotBlank() }
        }
        val srvCase = PhotoStorageHelper.parseParcelPhotoPaths(server.casePhotosJson)
            .filter { PhotoStorageHelper.isRemoteUrl(it) }
        val locPending = PhotoStorageHelper.parseParcelPhotoPaths(local.casePhotosJson)
            .filter { !PhotoStorageHelper.isRemoteUrl(it) && File(it).exists() }
        val mergedCase = PhotoStorageHelper.mergePhotoPaths(
            first = srvCase,
            second = locPending
        )
        return mergedBon to mergedCase
    }

    private fun mergeSyncedVoucherKeepingLocalExtras(target: Voucher, serverVoucher: Voucher): Voucher {
        val mergedHistory = if (
            target.parseHistory().any {
                it.actionType == "CREATION" && it.authorName.isNotBlank() && it.authorName != "Agent"
            }
        ) {
            target.historyJson
        } else {
            serverVoucher.historyJson
        }
        val (mergedBon, mergedCase) = mergePhotoFields(target, serverVoucher)
        return serverVoucher.copy(
            id = target.id,
            bonReelPhotoUri = mergedBon,
            casePhotosJson = mergedCase,
            historyJson = mergedHistory,
            syncStatus = Voucher.SYNC_STATUS_SYNCED,
            pendingRequestId = "",
            syncError = ""
        )
    }

    private suspend fun upsertSyncedAndDeduplicate(
        preferredLocal: Voucher,
        serverVoucher: Voucher,
        preloadedMatchingLocals: List<Voucher>? = null
    ): Voucher {
        val key = normalizeTrackingKey(serverVoucher.trackingNumber)
        val sourceLocals = preloadedMatchingLocals
            ?: voucherDao.getAllVouchersIncludingDeletedSnapshot().filter {
                normalizeTrackingKey(it.trackingNumber) == key
            }
        val duplicates = sourceLocals.filter {
            it.id != preferredLocal.id &&
                (it.syncStatus == Voucher.SYNC_STATUS_SYNCED || isSameVoucherContent(it, serverVoucher))
        }
        var bestPhotoUri = preferredLocal.bonReelPhotoUri
        var bestCasePhotos = preferredLocal.casePhotosJson
        for (dup in duplicates) {
            if (bestPhotoUri.isNullOrBlank() && !dup.bonReelPhotoUri.isNullOrBlank()) {
                bestPhotoUri = dup.bonReelPhotoUri
            }
            if ((bestCasePhotos.isBlank() || bestCasePhotos == "[]") && dup.casePhotosJson.isNotBlank() && dup.casePhotosJson != "[]") {
                bestCasePhotos = dup.casePhotosJson
            }
            // Supprimer uniquement les copies redondantes du même bon
            voucherDao.deleteVoucherById(dup.id)
        }
        val merged = mergeSyncedVoucherKeepingLocalExtras(
            preferredLocal.copy(bonReelPhotoUri = bestPhotoUri, casePhotosJson = bestCasePhotos),
            serverVoucher
        )
        voucherDao.insertVoucher(merged)
        return merged
    }

    private fun parseServerTimestampMs(raw: String): Long {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = true
                }
                val parsed = sdf.parse(trimmed)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // ignore and try next pattern
            }
        }
        return 0L
    }

    private fun computeNextFreeTracking(
        prefix: String,
        currentNextSeq: Long,
        takenTrackings: MutableSet<String>
    ): Triple<String, Long, Long> {
        var seq = maxOf(1L, currentNextSeq)
        var candidate: String
        do {
            candidate = Voucher.formatTrackingNumber(prefix, seq)
            seq++
        } while (takenTrackings.contains(normalizeTrackingKey(candidate)))
        takenTrackings.add(normalizeTrackingKey(candidate))
        return Triple(candidate, seq - 1L, seq)
    }

    private suspend fun buildTakenTrackingsAndNextSeq(
        url: String,
        token: String,
        expiresAt: Long,
        cfg: AgencyConfig
    ): Triple<MutableSet<String>, List<Voucher>, Long>? {
        val pullRes = apiClient.listVouchersWithUser(url, token, expiresAt)
        if (pullRes !is ApiResponse.Success) return null
        val serverVouchers = pullRes.data.vouchers
        val localAll = voucherDao.getAllVouchersIncludingDeletedSnapshot()
        val taken = HashSet<String>()
        serverVouchers.forEach { taken.add(normalizeTrackingKey(it.trackingNumber)) }
        localAll.forEach { taken.add(normalizeTrackingKey(it.trackingNumber)) }
        val maxServerSeq = serverVouchers.maxOfOrNull { v ->
            val d = v.trackingNumber.filter { it.isDigit() }.toLongOrNull() ?: 0L
            maxOf(v.sequenceNumber, d)
        } ?: 0L
        val maxLocalSeq = localAll.maxOfOrNull { v ->
            val d = v.trackingNumber.filter { it.isDigit() }.toLongOrNull() ?: 0L
            maxOf(v.sequenceNumber, d)
        } ?: 0L
        val nextSeq = maxOf(cfg.lastSequenceNumber, maxServerSeq + 1L, maxLocalSeq + 1L)
        return Triple(taken, serverVouchers, nextSeq)
    }

    private sealed class AutoDupResult {
        data class ResolvedSynced(val voucher: Voucher, val renamed: Boolean) : AutoDupResult()
        data class QueuedOffline(val voucher: Voucher) : AutoDupResult()
        data class Unauthorized(val isSuspended: Boolean, val message: String) : AutoDupResult()
        data class NetworkFailure(val message: String) : AutoDupResult()
        data class Failed(val code: String, val message: String, val serverVoucher: Voucher?) : AutoDupResult()
    }

    private suspend fun autoResolveCreateDuplicate(
        url: String,
        session: UserSession,
        localVoucher: Voucher,
        serverVoucher: Voucher?,
        cachedTaken: MutableSet<String>?,
        cachedServerVouchers: List<Voucher>?,
        cachedNextSeq: Long?
    ): Triple<AutoDupResult, MutableSet<String>?, Long?> {
        // Cas 1 : Même bon déjà enregistré sur Google Sheets -> alignement silencieux sans doublon
        if (serverVoucher != null && isSameVoucherContent(localVoucher, serverVoucher)) {
            val reconciled = upsertSyncedAndDeduplicate(localVoucher, serverVoucher)
            return Triple(AutoDupResult.ResolvedSynced(reconciled, renamed = false), cachedTaken, cachedNextSeq)
        }

        // Préparer la liste complète des numéros déjà utilisés (serveur + local)
        var taken = cachedTaken
        var serverList = cachedServerVouchers
        var nextSeq = cachedNextSeq
        val cfg = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
        val prefix = cfg.trackingPrefix.trim()

        if (taken == null || nextSeq == null) {
            val built = buildTakenTrackingsAndNextSeq(url, session.token, session.expiresAt, cfg)
            if (built == null) {
                return Triple(
                    AutoDupResult.QueuedOffline(
                        localVoucher.copy(
                            syncStatus = Voucher.SYNC_STATUS_PENDING_CREATE,
                            pendingRequestId = UUID.randomUUID().toString()
                        )
                    ),
                    null,
                    null
                )
            }
            taken = built.first
            serverList = built.second
            nextSeq = built.third
        }

        // Si serverVoucher était null dans la réponse d'erreur, revérifier via la liste serveur complète
        val matchedServer = serverVoucher ?: serverList?.firstOrNull {
            normalizeTrackingKey(it.trackingNumber) == normalizeTrackingKey(localVoucher.trackingNumber)
        }
        if (matchedServer != null && isSameVoucherContent(localVoucher, matchedServer)) {
            val reconciled = upsertSyncedAndDeduplicate(localVoucher, matchedServer)
            return Triple(AutoDupResult.ResolvedSynced(reconciled, renamed = false), taken, nextSeq)
        }

        // Cas 2 : Bon différent en collision de numéro -> renommage automatique unique + renvoi immédiat
        var current = localVoucher
        val originalTracking = localVoucher.trackingNumber
        repeat(5) {
            val (newTracking, assignedSeq, bumpedNext) = computeNextFreeTracking(prefix, nextSeq ?: 1L, taken!!)
            nextSeq = bumpedNext
            val history = current.parseHistory().toMutableList()
            history.add(
                AuditEntry(
                    timestamp = System.currentTimeMillis(),
                    authorName = session.name.ifBlank { "Système" },
                    actionType = "MODIFICATION",
                    title = "N° suivi ajusté automatiquement",
                    motif = "Doublon détecté sur $originalTracking",
                    changes = "tracking: ${current.trackingNumber} -> $newTracking"
                )
            )
            val renamedReqId = UUID.randomUUID().toString()
            current = current.copy(
                trackingNumber = newTracking,
                sequenceNumber = assignedSeq,
                version = 1L,
                serverCreatedAt = "",
                serverUpdatedAt = "",
                syncStatus = Voucher.SYNC_STATUS_PENDING_CREATE,
                pendingRequestId = renamedReqId,
                syncError = "",
                historyJson = Voucher.serializeHistory(history),
                updatedAt = System.currentTimeMillis()
            )
            voucherDao.updateVoucher(current)
            agencyConfigDao.saveConfig(cfg.copy(lastSequenceNumber = maxOf(cfg.lastSequenceNumber, bumpedNext)))

            when (val retryRes = apiClient.createVoucher(url, session.token, renamedReqId, current)) {
                is ApiResponse.Success -> {
                    val confirmed = upsertSyncedAndDeduplicate(current, retryRes.data)
                    return Triple(AutoDupResult.ResolvedSynced(confirmed, renamed = true), taken, nextSeq)
                }
                is ApiResponse.Error -> {
                    if (retryRes.isUnauthorized) {
                        return Triple(AutoDupResult.Unauthorized(retryRes.isAccountSuspended, retryRes.message), taken, nextSeq)
                    }
                    if (retryRes.isNetworkError || retryRes.code == "HTML_RESPONSE" || retryRes.code == "INVALID_URL" || retryRes.code == "MISSING_URL") {
                        return Triple(AutoDupResult.NetworkFailure(retryRes.message), taken, nextSeq)
                    }
                    if (!retryRes.isDuplicateTracking) {
                        return Triple(AutoDupResult.Failed(retryRes.code, retryRes.message, retryRes.serverVoucher), taken, nextSeq)
                    }
                    // Sinon on continue la boucle pour prendre le numéro suivant libre
                }
            }
        }

        // Si 5 collisions consécutives (cas extrêmement rare), laisser en PENDING_CREATE pour la prochaine synchro auto
        return Triple(AutoDupResult.QueuedOffline(current), taken, nextSeq)
    }

    suspend fun validateVoucher(id: String, adminName: String, notes: String = ""): SyncOutcome = withContext(Dispatchers.IO) {
        val list = voucherDao.getVouchersSnapshot()
        val v = list.firstOrNull { it.id == id }
            ?: return@withContext SyncOutcome.Rejected("NOT_FOUND", "Bon introuvable.")
        val currentHistory = v.parseHistory().toMutableList()
        currentHistory.add(
            AuditEntry(
                timestamp = System.currentTimeMillis(),
                authorName = adminName,
                actionType = "VALIDATION",
                title = "Bon validé par l'Administrateur",
                motif = notes,
                changes = "isValidated: false -> true"
            )
        )
        val reqId = UUID.randomUUID().toString()
        val updated = v.copy(
            isValidated = true,
            validatedBy = adminName,
            validatedAt = System.currentTimeMillis(),
            validationNotes = notes,
            historyJson = Voucher.serializeHistory(currentHistory),
            updatedAt = System.currentTimeMillis(),
            syncStatus = nextPendingSyncStatus(v),
            pendingRequestId = reqId,
            syncError = ""
        )
        voucherDao.updateVoucher(updated)
        pushVoucherChangeToServer(oldVoucher = v, updatedVoucher = updated, changedFields = "Validation Direction")
    }

    suspend fun batchValidate(ids: List<String>, adminName: String): Int = withContext(Dispatchers.IO) {
        val list = voucherDao.getVouchersSnapshot()
        var syncedCount = 0
        ids.forEach { id ->
            val v = list.firstOrNull { it.id == id }
            if (v != null && !v.isValidated) {
                val currentHistory = v.parseHistory().toMutableList()
                currentHistory.add(
                    AuditEntry(
                        timestamp = System.currentTimeMillis(),
                        authorName = adminName,
                        actionType = "VALIDATION_GROUPEE",
                        title = "Validation groupée",
                        motif = "Validation en lot",
                        changes = "isValidated: false -> true"
                    )
                )
                val updated = v.copy(
                    isValidated = true,
                    validatedBy = adminName,
                    validatedAt = System.currentTimeMillis(),
                    historyJson = Voucher.serializeHistory(currentHistory),
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = nextPendingSyncStatus(v),
                    pendingRequestId = UUID.randomUUID().toString(),
                    syncError = ""
                )
                voucherDao.updateVoucher(updated)
                val outcome = pushVoucherChangeToServer(v, updated, "Validation groupée")
                if (outcome is SyncOutcome.Confirmed) syncedCount++
            }
        }
        syncedCount
    }

    suspend fun batchUpdateStatus(ids: List<String>, newStatus: String, authorName: String): Int = withContext(Dispatchers.IO) {
        val list = voucherDao.getVouchersSnapshot()
        var syncedCount = 0
        ids.forEach { id ->
            val v = list.firstOrNull { it.id == id }
            if (v != null) {
                val currentHistory = v.parseHistory().toMutableList()
                currentHistory.add(
                    AuditEntry(
                        timestamp = System.currentTimeMillis(),
                        authorName = authorName,
                        actionType = "STATUT_UPDATE",
                        title = "Statut changé en $newStatus",
                        motif = "Mise à jour groupée",
                        changes = "status: ${v.status} -> $newStatus"
                    )
                )
                val updatedItems = v.parseItems()
                val updated = v.copy(
                    status = newStatus,
                    itemsJson = Voucher.serializeItems(updatedItems),
                    historyJson = Voucher.serializeHistory(currentHistory),
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = nextPendingSyncStatus(v),
                    pendingRequestId = UUID.randomUUID().toString(),
                    syncError = ""
                )
                voucherDao.updateVoucher(updated)
                val outcome = pushVoucherChangeToServer(v, updated, "Statut (${v.status} -> $newStatus)")
                if (outcome is SyncOutcome.Confirmed) syncedCount++
            }
        }
        refreshDepartureStatusesFromVouchers(pushRemote = false)
        syncedCount
    }

    suspend fun batchMarkPaid(ids: List<String>, authorName: String): Int = withContext(Dispatchers.IO) {
        val list = voucherDao.getVouchersSnapshot()
        var syncedCount = 0
        ids.forEach { id ->
            val v = list.firstOrNull { it.id == id }
            if (v != null) {
                val currentHistory = v.parseHistory().toMutableList()
                currentHistory.add(
                    AuditEntry(
                        timestamp = System.currentTimeMillis(),
                        authorName = authorName,
                        actionType = "PAIEMENT_UPDATE",
                        title = "Paiement soldé",
                        motif = "Règlement complet",
                        changes = "paymentStatus: ${v.paymentStatus} -> PAYE, remainingAmount: ${v.remainingAmount} -> 0.0"
                    )
                )
                val safeTotal = if (v.totalPrice > Voucher.MONEY_EPSILON) Voucher.roundCurrency(v.totalPrice) else 0.0
                val updated = v.copy(
                    paymentStatus = "PAYE",
                    advanceAmount = safeTotal,
                    remainingAmount = 0.0,
                    historyJson = Voucher.serializeHistory(currentHistory),
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = nextPendingSyncStatus(v),
                    pendingRequestId = UUID.randomUUID().toString(),
                    syncError = ""
                )
                voucherDao.updateVoucher(updated)
                val outcome = pushVoucherChangeToServer(v, updated, "Paiement soldé (${v.paymentStatus} -> PAYE)")
                if (outcome is SyncOutcome.Confirmed) syncedCount++
            }
        }
        syncedCount
    }

    suspend fun saveProfile(profile: AgentProfile) = withContext(Dispatchers.IO) {
        agentProfileDao.insertProfile(profile)
    }

    suspend fun deleteProfile(profile: AgentProfile) = withContext(Dispatchers.IO) {
        agentProfileDao.deleteProfile(profile)
    }

    suspend fun saveConfig(config: AgencyConfig) = withContext(Dispatchers.IO) {
        agencyConfigDao.saveConfig(config)
    }

    suspend fun getConfigSnapshot(): AgencyConfig = withContext(Dispatchers.IO) {
        agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
    }

    suspend fun getVouchersSnapshot(): List<Voucher> = withContext(Dispatchers.IO) {
        voucherDao.getVouchersSnapshot()
    }

    /**
     * Synchronisation vers base PostgreSQL / Supabase / API
     */
    suspend fun syncToPostgreSql(url: String, apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = url.trim()
            if (!cleanUrl.startsWith("https://")) {
                return@withContext Result.failure(IllegalArgumentException("L'URL de synchronisation doit commencer par https://"))
            }
            val vouchers = voucherDao.getVouchersSnapshot()
            val config = getConfigSnapshot()

            val rootJson = JSONObject()
            rootJson.put("app", "Loyalis Trans Mobile")
            rootJson.put("agencyCity", config.agencyCity)
            rootJson.put("agentName", config.agentName)
            rootJson.put("syncedAt", System.currentTimeMillis())
            rootJson.put("totalVouchers", vouchers.size)

            val array = JSONArray()
            vouchers.forEach { v ->
                val obj = JSONObject()
                obj.put("id", v.id)
                obj.put("trackingNumber", v.trackingNumber)
                obj.put("sequenceNumber", v.sequenceNumber)
                obj.put("date", v.date)
                obj.put("createdAt", v.createdAt)
                obj.put("updatedAt", v.updatedAt)

                val senderObj = JSONObject()
                senderObj.put("name", v.senderName)
                senderObj.put("cin", v.senderCin)
                senderObj.put("phone", v.senderPhone)
                senderObj.put("address", v.senderAddress)
                obj.put("sender", senderObj)

                val recipientObj = JSONObject()
                recipientObj.put("name", v.recipientName)
                recipientObj.put("destination", v.recipientDestination)
                recipientObj.put("phone", v.recipientPhone)
                recipientObj.put("address", v.recipientAddress)
                obj.put("recipient", recipientObj)

                obj.put("departureCity", v.departureCity)
                obj.put("destinationCity", v.destinationCity)
                obj.put("items", try { JSONArray(v.itemsJson) } catch (_: Exception) { JSONArray() })
                obj.put("totalColis", v.totalColis)
                obj.put("totalWeightKg", v.totalWeightKg)
                obj.put("totalPrice", v.totalPrice)
                obj.put("paymentStatus", v.paymentStatus)
                obj.put("advanceAmount", v.advanceAmount)
                obj.put("remainingAmount", v.remainingAmount)
                obj.put("paymentMethod", v.paymentMethod)
                obj.put("status", v.status)
                obj.put("isValidated", v.isValidated)
                obj.put("validatedBy", v.validatedBy)
                obj.put("isExternalTransport", v.isExternalTransport)
                obj.put("externalCarrierName", v.externalCarrierName)
                obj.put("externalCost", v.externalCost)
                obj.put("retrievalCode", v.retrievalCode)
                obj.put("pickupCin", v.pickupCin)
                array.put(obj)
            }
            rootJson.put("vouchers", array)

            val body = rootJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val requestBuilder = Request.Builder()
                .url(cleanUrl)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("User-Agent", "LoyalisTrans-Android/${com.example.BuildConfig.VERSION_NAME}")

            if (apiKey.isNotBlank()) {
                requestBuilder.addHeader("apikey", apiKey)
                requestBuilder.addHeader("Authorization", "Bearer $apiKey")
            }

            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                if (response.isSuccessful) {
                    agencyConfigDao.saveConfig(config.copy(lastSyncTimestamp = System.currentTimeMillis()))
                    Result.success("Synchronisation réussie avec PostgreSQL (${vouchers.size} expéditions envoyées)")
                } else {
                    Result.failure(Exception("Serveur a répondu avec code ${response.code}: ${response.body?.string()}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loadSampleVouchers() = withContext(Dispatchers.IO) {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val now = System.currentTimeMillis()
        val hour = 3600 * 1000L

        val sample1Items = listOf(
            VoucherItem(nature = "Valise de voyage", weightKg = 25.0, quantity = 2, price = 120.0),
            VoucherItem(nature = "Carton d'effets personnels", weightKg = 15.0, quantity = 1, price = 60.0)
        )
        val sample2Items = listOf(
            VoucherItem(nature = "Matériel informatique", weightKg = 12.0, quantity = 1, price = 250.0, notes = "Fragile"),
            VoucherItem(nature = "Carton accessoires", weightKg = 8.0, quantity = 2, price = 100.0)
        )
        val sample3Items = listOf(
            VoucherItem(nature = "Livres & dossiers scolaires", weightKg = 18.0, quantity = 2, price = 80.0, notes = "Tarif étudiant -20%")
        )
        val sample4Items = listOf(
            VoucherItem(nature = "Pièces de rechange auto", weightKg = 35.0, quantity = 1, price = 300.0, notes = "Sous-traitance Ghazala")
        )

        val samples = listOf(
            Voucher(
                id = UUID.randomUUID().toString(),
                trackingNumber = "0000001",
                sequenceNumber = 1,
                date = today,
                createdAt = now - 3 * hour,
                updatedAt = now - 3 * hour,
                senderName = "Mohamed El Idrissi",
                senderCin = "JB123456",
                senderPhone = "+212 661 12 34 56",
                senderAddress = "Avenue Hassan II, Agadir",
                recipientName = "Karim Bennani",
                recipientDestination = "Casablanca",
                recipientPhone = "+212 662 98 76 54",
                recipientAddress = "Maârif, Casablanca",
                isStudent = false,
                departureCity = "Agadir",
                destinationCity = "Casablanca",
                itemsJson = Voucher.serializeItems(sample1Items),
                totalColis = 3,
                totalWeightKg = 40.0,
                totalPrice = 180.0,
                paymentStatus = "PAYE",
                advanceAmount = 180.0,
                remainingAmount = 0.0,
                paymentMethod = "ESPECES",
                status = "EN_TRANSIT",
                isValidated = true,
                validatedBy = "Amine",
                validatedAt = now - 2 * hour,
                validationNotes = "Conforme aux dimensions autorisées",
                retrievalCode = "4829"
            ),
            Voucher(
                id = UUID.randomUUID().toString(),
                trackingNumber = "0000002",
                sequenceNumber = 2,
                date = today,
                createdAt = now - 5 * hour,
                updatedAt = now - 1 * hour,
                senderName = "Fatima Zahra Alami",
                senderCin = "AB987654",
                senderPhone = "+212 663 55 44 33",
                senderAddress = "Dakhla, Agadir",
                recipientName = "Yassine Mansouri",
                recipientDestination = "Marrakech",
                recipientPhone = "+212 664 11 22 33",
                recipientAddress = "Guéliz, Marrakech",
                isStudent = false,
                departureCity = "Agadir",
                destinationCity = "Marrakech",
                itemsJson = Voucher.serializeItems(sample2Items),
                totalColis = 3,
                totalWeightKg = 20.0,
                totalPrice = 350.0,
                paymentStatus = "AVANCE",
                advanceAmount = 150.0,
                remainingAmount = 200.0,
                paymentMethod = "ESPECES",
                status = "ARRIVE_AGENCE",
                isValidated = true,
                validatedBy = "Amine",
                validatedAt = now - 4 * hour,
                retrievalCode = "7315"
            ),
            Voucher(
                id = UUID.randomUUID().toString(),
                trackingNumber = "0000003",
                sequenceNumber = 3,
                date = today,
                createdAt = now - 1 * hour,
                updatedAt = now - 1 * hour,
                senderName = "Hassan Tazi (Étudiant)",
                senderCin = "C998877",
                senderPhone = "+212 665 77 88 99",
                senderAddress = "Cité Universitaire, Agadir",
                recipientName = "Amina Tazi",
                recipientDestination = "Rabat",
                recipientPhone = "+212 666 44 55 66",
                recipientAddress = "Agdal, Rabat",
                isStudent = true,
                departureCity = "Agadir",
                destinationCity = "Rabat",
                itemsJson = Voucher.serializeItems(sample3Items),
                totalColis = 2,
                totalWeightKg = 18.0,
                totalPrice = 80.0,
                paymentStatus = "NON_PAYE",
                advanceAmount = 0.0,
                remainingAmount = 80.0,
                paymentMethod = "A_LA_LIVRAISON",
                status = "EN_ATTENTE",
                isValidated = false,
                retrievalCode = "9042"
            ),
            Voucher(
                id = UUID.randomUUID().toString(),
                trackingNumber = "0000004",
                sequenceNumber = 4,
                date = today,
                createdAt = now - 28 * hour,
                updatedAt = now - 2 * hour,
                senderName = "Société Auto Sud",
                senderCin = "RC Agadir 45812",
                senderPhone = "+212 528 22 33 44",
                senderAddress = "Zone Industrielle Anza",
                recipientName = "Garage Atlas",
                recipientDestination = "Tanger",
                recipientPhone = "+212 667 88 99 00",
                recipientAddress = "Tanger Med",
                isStudent = false,
                departureCity = "Agadir",
                destinationCity = "Tanger",
                itemsJson = Voucher.serializeItems(sample4Items),
                totalColis = 1,
                totalWeightKg = 35.0,
                totalPrice = 450.0,
                paymentStatus = "PAYE",
                advanceAmount = 450.0,
                remainingAmount = 0.0,
                paymentMethod = "VIREMENT",
                status = "LIVRE",
                isValidated = true,
                validatedBy = "Amine",
                isExternalTransport = true,
                externalCarrierName = "Ghazala Messagerie",
                externalCarrierPhone = "+212 522 99 88 77",
                externalCarrierVoucherRef = "GHZ-2026-9912",
                externalCost = 280.0,
                externalPaymentStatus = "PAID",
                retrievalCode = "1588"
            )
        )
        voucherDao.insertAll(samples)
    }

    suspend fun ensureCitySaved(cityName: String): String = withContext(Dispatchers.IO) {
        val clean = cityName.trim()
        if (clean.isBlank()) return@withContext ""
        val normalized = SavedCity.normalize(clean)
        val existing = savedCityDao.findByNormalized(normalized)
        if (existing != null) {
            return@withContext existing.name
        }
        val titleCased = SavedCity.toTitleCase(clean)
        savedCityDao.insertCity(SavedCity(name = titleCased, normalizedName = normalized))
        titleCased
    }

    suspend fun addCustomCity(cityName: String): String = withContext(Dispatchers.IO) {
        ensureCitySaved(cityName)
    }

    suspend fun deleteCity(id: String) = withContext(Dispatchers.IO) {
        savedCityDao.deleteCityById(id)
    }

    suspend fun saveProfileSetup(name: String, agencyCity: String, cities: List<String>) = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifBlank { "Amine" }
        val cleanCity = SavedCity.toTitleCase(agencyCity.trim().ifBlank { "Agadir" })

        val currentConfig = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
        agencyConfigDao.saveConfig(
            currentConfig.copy(
                agentName = cleanName,
                agencyCity = cleanCity,
                isOnboardingCompleted = true
            )
        )

        val activeSession = sessionManager?.getSession()
        if (activeSession != null) {
            agentProfileDao.insertProfile(
                activeSession.copy(name = cleanName, agencyCity = cleanCity).toAgentProfile()
            )
        }

        ensureCitySaved(cleanCity)
        cities.forEach { city ->
            if (city.isNotBlank()) {
                ensureCitySaved(city)
            }
        }
    }

    // =========================================================================
    // GOOGLE SHEETS & APPS SCRIPT API (AUTHENTIFICATION + SYNC BIDIRECTIONNELLE)
    // =========================================================================

    fun getActiveSession(): UserSession? = sessionManager?.getSession()

    fun getLastUsername(): String = sessionManager?.getLastUsername().orEmpty()

    fun getLastUserName(): String = sessionManager?.getLastUserName().orEmpty()

    fun getLastAgencyCity(): String = sessionManager?.getLastAgencyCity().orEmpty()

    fun getSavedOriginCountryFilter(): String =
        sessionManager?.getOriginCountryFilter() ?: Voucher.ORIGIN_ALL

    fun saveOriginCountryFilter(origin: String) {
        sessionManager?.saveOriginCountryFilter(origin)
    }

    fun getSavedUserAccountBackup(): UserSession? = sessionManager?.getSavedUserAccountBackup()

    fun updateSavedUserProfile(name: String, agencyCity: String) {
        sessionManager?.saveLastUserProfile(name, agencyCity)
        val existingSession = sessionManager?.getSession()
        if (existingSession != null && !existingSession.isAdmin) {
            val updated = existingSession.copy(
                name = name.trim().ifBlank { existingSession.name },
                agencyCity = agencyCity.trim().ifBlank { existingSession.agencyCity }
            )
            sessionManager.saveSession(updated)
            sessionManager.saveUserAccountBackup(updated)
        }
    }

    fun logout() {
        sessionManager?.clearSession()
    }

    suspend fun saveGoogleSheetsUrl(url: String) = withContext(Dispatchers.IO) {
        val clean = url.trim()
        val cfg = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
        agencyConfigDao.saveConfig(cfg.copy(googleSheetsUrl = clean))
    }

    suspend fun pingGoogleSheetsServer(url: String): ApiResponse<String> {
        return apiClient.ping(url.trim())
    }

    suspend fun fetchPublicAccounts(customUrl: String? = null): ApiResponse<List<PublicAccount>> = withContext(Dispatchers.IO) {
        val cfg = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
        val effectiveUrl = customUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: cfg.googleSheetsUrl.trim().ifBlank { AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL }
        if (effectiveUrl != cfg.googleSheetsUrl) {
            agencyConfigDao.saveConfig(cfg.copy(googleSheetsUrl = effectiveUrl))
        }
        apiClient.listAccounts(effectiveUrl)
    }

    suspend fun registerAccountWithGoogleSheets(
        fullName: String,
        agencyCity: String,
        pin: String,
        customUrl: String? = null
    ): ApiResponse<PublicAccount> = withContext(Dispatchers.IO) {
        val cfg = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
        val effectiveUrl = customUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: cfg.googleSheetsUrl.trim().ifBlank { AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL }
        if (effectiveUrl != cfg.googleSheetsUrl) {
            agencyConfigDao.saveConfig(cfg.copy(googleSheetsUrl = effectiveUrl))
        }
        val cleanCity = SavedCity.toTitleCase(agencyCity.trim())
        ensureCitySaved(cleanCity)
        apiClient.registerAccount(effectiveUrl, fullName.trim(), cleanCity, pin.trim())
    }

    suspend fun loginAccountWithPin(
        userId: String,
        pin: String,
        customUrl: String? = null
    ): ApiResponse<UserSession> = withContext(Dispatchers.IO) {
        val cfg = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
        val effectiveUrl = customUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: cfg.googleSheetsUrl.trim().ifBlank { AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL }
        if (effectiveUrl != cfg.googleSheetsUrl) {
            agencyConfigDao.saveConfig(cfg.copy(googleSheetsUrl = effectiveUrl))
        }

        val response = apiClient.loginByAccount(effectiveUrl, userId.trim(), pin.trim())
        if (response is ApiResponse.Success) {
            persistAuthenticatedSession(response.data)
        }
        response
    }

    private suspend fun persistAuthenticatedSession(session: UserSession) {
        sessionManager?.saveSession(session)
        sessionManager?.saveLastUsername(session.username)
        sessionManager?.saveLastUserProfile(session.name, session.agencyCity)
        if (session.agencyCity.isNotBlank()) ensureCitySaved(session.agencyCity)

        val latestCfg = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
        agencyConfigDao.saveConfig(
            latestCfg.copy(
                agentName = session.name,
                activeUsername = session.username,
                agencyCity = session.agencyCity.ifBlank { latestCfg.agencyCity },
                isOnboardingCompleted = true
            )
        )
        agentProfileDao.insertProfile(session.toAgentProfile())

        val unassignedLocals = voucherDao.getAllVouchersIncludingDeletedSnapshot().filter {
            it.userId.isBlank() && it.syncStatus == Voucher.SYNC_STATUS_PENDING_CREATE
        }
        unassignedLocals.forEach { localVoucher ->
            voucherDao.updateVoucher(
                localVoucher.copy(
                    userId = session.userId,
                    updatedByUserId = session.userId
                )
            )
        }
    }

    suspend fun loginSimpleUserWithGoogleSheets(
        name: String,
        agencyCity: String,
        customUrl: String? = null
    ): ApiResponse<UserSession> = withContext(Dispatchers.IO) {
        ApiResponse.Error(
            code = "REGISTRATION_REQUIRED",
            message = "Sélectionnez votre compte et saisissez votre code PIN, ou créez un nouveau compte."
        )
    }

    suspend fun loginWithGoogleSheets(
        username: String,
        pin: String,
        customUrl: String? = null
    ): ApiResponse<UserSession> = withContext(Dispatchers.IO) {
        val cfg = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
        val effectiveUrl = customUrl?.trim()?.takeIf { it.isNotBlank() }
            ?: cfg.googleSheetsUrl.trim().ifBlank { AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL }
        if (effectiveUrl != cfg.googleSheetsUrl) {
            agencyConfigDao.saveConfig(cfg.copy(googleSheetsUrl = effectiveUrl))
        }

        val response = apiClient.login(effectiveUrl, username, pin)
        if (response is ApiResponse.Success) {
            persistAuthenticatedSession(response.data)
            return@withContext ApiResponse.Success(
                data = response.data,
                message = response.message,
                duplicatePrevented = response.duplicatePrevented
            )
        }
        response
    }

    suspend fun switchBackToSavedUserAccount(): ApiResponse<UserSession> = withContext(Dispatchers.IO) {
        ApiResponse.Error(
            code = "REAUTH_REQUIRED",
            message = "Reconnectez-vous en sélectionnant votre compte et votre code PIN."
        )
    }

    suspend fun verifySessionWithServer(): ApiResponse<UserSession> = withContext(Dispatchers.IO) {
        val session = sessionManager?.getSession()
            ?: return@withContext ApiResponse.Error("UNAUTHORIZED", "Aucune session active.")
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (url.isBlank()) {
            return@withContext ApiResponse.Success(session)
        }
        val res = apiClient.whoAmI(url, session.token)
        if (res is ApiResponse.Success) {
            val normalized = res.data
            sessionManager.saveSession(normalized)
            agentProfileDao.insertProfile(normalized.toAgentProfile())
            return@withContext ApiResponse.Success(normalized, res.message, res.duplicatePrevented)
        } else if (res is ApiResponse.Error && res.isUnauthorized) {
            sessionManager.clearSession()
            sessionManager.clearUserAccountBackup()
        }
        res
    }

    suspend fun uploadPendingPhotosForVoucher(voucher: Voucher): Voucher = withContext(Dispatchers.IO) {
        val session = sessionManager?.getSession() ?: return@withContext voucher
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (url.isBlank()) return@withContext voucher

        var updated = voucher
        var changed = false

        // 1. Photo du bon réel manuscrit
        val currentBon = updated.bonReelPhotoUri?.trim()
        if (!currentBon.isNullOrBlank() && !PhotoStorageHelper.isRemoteUrl(currentBon)) {
            val encoded = PhotoStorageHelper.encodeFileToCompressedBase64(currentBon)
            if (!encoded.isNullOrBlank()) {
                val res = apiClient.uploadPhoto(
                    webAppUrl = url,
                    token = session.token,
                    trackingNumber = updated.trackingNumber,
                    photoType = "BON_REEL",
                    fileName = File(currentBon).name,
                    base64Data = encoded
                )
                if (res is ApiResponse.Success && res.data.photoUrl.isNotBlank()) {
                    updated = updated.copy(bonReelPhotoUri = res.data.photoUrl)
                    changed = true
                }
            }
        }

        // 2. Photos des colis
        val currentParcelPaths = PhotoStorageHelper.parseParcelPhotoPaths(updated.casePhotosJson)
        val newParcelPaths = mutableListOf<String>()
        var parcelChanged = false
        for (path in currentParcelPaths) {
            if (PhotoStorageHelper.isRemoteUrl(path)) {
                newParcelPaths.add(path)
                continue
            }
            val encoded = PhotoStorageHelper.encodeFileToCompressedBase64(path)
            if (!encoded.isNullOrBlank()) {
                val res = apiClient.uploadPhoto(
                    webAppUrl = url,
                    token = session.token,
                    trackingNumber = updated.trackingNumber,
                    photoType = "COLIS",
                    fileName = File(path).name,
                    base64Data = encoded
                )
                if (res is ApiResponse.Success && res.data.photoUrl.isNotBlank()) {
                    newParcelPaths.add(res.data.photoUrl)
                    parcelChanged = true
                } else {
                    newParcelPaths.add(path) // Garder pour réessayer à la prochaine sync
                }
            }
        }
        if (parcelChanged) {
            updated = updated.copy(casePhotosJson = JSONArray(newParcelPaths.distinct()).toString())
            changed = true
        }

        if (changed) {
            voucherDao.updateVoucher(updated)
        }
        updated
    }

    suspend fun createAndSyncVoucher(voucher: Voucher): SyncOutcome = withContext(Dispatchers.IO) {
        val session = sessionManager?.getSession()
        val normalizedTracking = Voucher.normalizeTrackingNumber(voucher.trackingNumber)
        val reqId = voucher.pendingRequestId.ifBlank { UUID.randomUUID().toString() }

        // Vérifier absence de doublon local sur le N° Suivi (comparaison normalisée 6 chiffres)
        val existingLocal = voucherDao.findByTrackingIgnoreCase(normalizedTracking)
            ?: voucherDao.getVouchersSnapshot().firstOrNull {
                normalizeTrackingKey(it.trackingNumber) == normalizeTrackingKey(normalizedTracking)
            }
        if (existingLocal != null && existingLocal.syncStatus != Voucher.SYNC_STATUS_PENDING_DELETE) {
            return@withContext SyncOutcome.Rejected(
                code = "DUPLICATE_TRACKING",
                message = "Un bon avec le N° Suivi $normalizedTracking existe déjà localement."
            )
        }

        val ownerUserId = voucher.userId.ifBlank { session?.userId ?: "" }
        val localVoucher = voucher.copy(
            trackingNumber = normalizedTracking,
            userId = ownerUserId,
            updatedByUserId = ownerUserId,
            version = 1L,
            syncStatus = Voucher.SYNC_STATUS_PENDING_CREATE,
            pendingRequestId = reqId,
            syncError = ""
        )
        voucherDao.insertVoucher(localVoucher)
        setLastDepartureCity(localVoucher.departureCity)
        if (localVoucher.isExternalTransport && localVoucher.externalCarrierName.isNotBlank()) {
            saveCarrierIfNeeded(localVoucher.externalCarrierName, localVoucher.externalCarrierPhone, pushRemote = false)
        }
        val forceOrigin = if (session?.isMarocOnlyAgency == true) DepartureGroup.ORIGIN_MAROC else null
        autoAssignVoucherToOpenDeparture(
            voucher = localVoucher,
            forceOriginCountry = forceOrigin,
            pushRemote = false,
            preferOpenDeparture = true,
            createOpenIfMissing = true
        )

        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (session == null || url.isBlank()) {
            return@withContext SyncOutcome.QueuedOffline(
                message = "Bon ${localVoucher.trackingNumber} enregistré localement (en attente de connexion au serveur Google Sheets).",
                voucher = localVoucher
            )
        }

        when (val apiRes = apiClient.createVoucher(url, session.token, reqId, localVoucher)) {
            is ApiResponse.Success -> {
                val (mergedBon, mergedCase) = mergePhotoFields(localVoucher, apiRes.data)
                val confirmed = apiRes.data.copy(
                    id = localVoucher.id,
                    bonReelPhotoUri = mergedBon,
                    casePhotosJson = mergedCase,
                    historyJson = localVoucher.historyJson,
                    syncStatus = Voucher.SYNC_STATUS_SYNCED,
                    pendingRequestId = "",
                    syncError = ""
                )
                voucherDao.insertVoucher(confirmed)
                autoAssignVoucherToOpenDeparture(
                    voucher = confirmed,
                    forceOriginCountry = forceOrigin,
                    pushRemote = true,
                    preferOpenDeparture = true,
                    createOpenIfMissing = true,
                    forcePushIfAlreadyPresent = true
                )
                val withUploadedPhotos = uploadPendingPhotosForVoucher(confirmed)
                val msg = if (apiRes.duplicatePrevented) {
                    "Bon ${withUploadedPhotos.trackingNumber} déjà présent sur Google Sheets (doublon évité)."
                } else {
                    "Bon ${withUploadedPhotos.trackingNumber} enregistré et confirmé sur Google Sheets !"
                }
                SyncOutcome.Confirmed(msg, withUploadedPhotos)
            }
            is ApiResponse.Error -> {
                if (apiRes.isNetworkError || apiRes.code == "MISSING_URL") {
                    SyncOutcome.QueuedOffline(
                        message = "Hors ligne : bon ${localVoucher.trackingNumber} sauvegardé localement et mis en file d'attente.",
                        voucher = localVoucher
                    )
                } else if (apiRes.isDuplicateTracking) {
                    val (dupResult, _, _) = autoResolveCreateDuplicate(
                        url = url,
                        session = session,
                        localVoucher = localVoucher,
                        serverVoucher = apiRes.serverVoucher,
                        cachedTaken = null,
                        cachedServerVouchers = null,
                        cachedNextSeq = null
                    )
                    when (dupResult) {
                        is AutoDupResult.ResolvedSynced -> {
                            val msg = if (dupResult.renamed) {
                                "Bon enregistré sous ${dupResult.voucher.trackingNumber} (numéro ajusté automatiquement pour éviter un doublon)."
                            } else {
                                "Bon ${dupResult.voucher.trackingNumber} déjà présent sur Google Sheets — synchronisé automatiquement."
                            }
                            SyncOutcome.Confirmed(msg, dupResult.voucher)
                        }
                        is AutoDupResult.QueuedOffline -> SyncOutcome.QueuedOffline(
                            message = "Bon ${dupResult.voucher.trackingNumber} sauvegardé et mis en file d'attente (doublon évité automatiquement).",
                            voucher = dupResult.voucher
                        )
                        is AutoDupResult.NetworkFailure -> SyncOutcome.QueuedOffline(
                            message = "Hors ligne : bon ${localVoucher.trackingNumber} sauvegardé localement et mis en file d'attente.",
                            voucher = localVoucher
                        )
                        is AutoDupResult.Unauthorized -> {
                            sessionManager?.clearSession()
                            if (dupResult.isSuspended) sessionManager?.clearUserAccountBackup()
                            SyncOutcome.Rejected("UNAUTHORIZED", dupResult.message)
                        }
                        is AutoDupResult.Failed -> {
                            val errored = localVoucher.copy(
                                syncStatus = Voucher.SYNC_STATUS_ERROR,
                                syncError = dupResult.message
                            )
                            voucherDao.updateVoucher(errored)
                            SyncOutcome.Rejected(dupResult.code, dupResult.message)
                        }
                    }
                } else {
                    val errored = localVoucher.copy(
                        syncStatus = Voucher.SYNC_STATUS_ERROR,
                        syncError = apiRes.message
                    )
                    voucherDao.updateVoucher(errored)
                    SyncOutcome.Rejected(apiRes.code, apiRes.message)
                }
            }
        }
    }

    suspend fun updateAndSyncVoucher(
        oldVoucher: Voucher,
        updatedVoucher: Voucher,
        changedFields: String,
        forceOverwrite: Boolean = false
    ): SyncOutcome = withContext(Dispatchers.IO) {
        val session = sessionManager?.getSession()
        val reqId = UUID.randomUUID().toString()
        val nextStatus = nextPendingSyncStatus(oldVoucher)
        val modifierId = session?.userId ?: updatedVoucher.updatedByUserId

        val localUpdated = updatedVoucher.copy(
            trackingNumber = Voucher.normalizeTrackingNumber(updatedVoucher.trackingNumber),
            userId = oldVoucher.userId,
            updatedByUserId = modifierId,
            version = oldVoucher.version,
            syncStatus = nextStatus,
            pendingRequestId = reqId,
            syncError = ""
        )
        voucherDao.updateVoucher(localUpdated)
        setLastDepartureCity(localUpdated.departureCity)
        if (localUpdated.isExternalTransport && localUpdated.externalCarrierName.isNotBlank()) {
            saveCarrierIfNeeded(localUpdated.externalCarrierName, localUpdated.externalCarrierPhone, pushRemote = false)
        }
        if (!oldVoucher.date.equals(localUpdated.date, ignoreCase = true) ||
            !oldVoucher.departureCity.equals(localUpdated.departureCity, ignoreCase = true)
        ) {
            autoAssignVoucherToOpenDeparture(localUpdated, pushRemote = false)
        }
        if (!oldVoucher.status.equals(localUpdated.status, ignoreCase = true)) {
            refreshDepartureStatusesFromVouchers(pushRemote = false)
        }

        pushVoucherChangeToServer(
            oldVoucher = oldVoucher,
            updatedVoucher = localUpdated,
            changedFields = changedFields,
            forceOverwrite = forceOverwrite
        )
    }

    private suspend fun pushVoucherChangeToServer(
        oldVoucher: Voucher,
        updatedVoucher: Voucher,
        changedFields: String,
        forceOverwrite: Boolean = false
    ): SyncOutcome {
        val session = sessionManager?.getSession()
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (session == null || url.isBlank()) {
            return SyncOutcome.QueuedOffline(
                message = "Modification enregistrée localement (en attente de synchronisation Google Sheets).",
                voucher = updatedVoucher
            )
        }

        val reqId = updatedVoucher.pendingRequestId.ifBlank { UUID.randomUUID().toString() }
        val apiRes = if (updatedVoucher.syncStatus == Voucher.SYNC_STATUS_PENDING_CREATE) {
            apiClient.createVoucher(url, session.token, reqId, updatedVoucher)
        } else {
            apiClient.updateVoucher(
                webAppUrl = url,
                token = session.token,
                requestId = reqId,
                originalTrackingNumber = oldVoucher.trackingNumber,
                expectedVersion = oldVoucher.version,
                changedFields = changedFields,
                forceOverwrite = forceOverwrite,
                voucher = updatedVoucher
            )
        }

        return when (apiRes) {
            is ApiResponse.Success -> {
                val (mergedBon, mergedCase) = mergePhotoFields(updatedVoucher, apiRes.data)
                val confirmed = apiRes.data.copy(
                    id = updatedVoucher.id,
                    bonReelPhotoUri = mergedBon,
                    casePhotosJson = mergedCase,
                    historyJson = updatedVoucher.historyJson,
                    syncStatus = Voucher.SYNC_STATUS_SYNCED,
                    pendingRequestId = "",
                    syncError = ""
                )
                voucherDao.updateVoucher(confirmed)
                SyncOutcome.Confirmed(
                    message = "Bon ${confirmed.trackingNumber} synchronisé sur Google Sheets (v${confirmed.version}).",
                    voucher = confirmed
                )
            }
            is ApiResponse.Error -> {
                when {
                    apiRes.isNetworkError || apiRes.code == "MISSING_URL" -> {
                        SyncOutcome.QueuedOffline(
                            message = "Hors ligne : modification conservée en attente pour ${updatedVoucher.trackingNumber}.",
                            voucher = updatedVoucher
                        )
                    }
                    apiRes.isVersionConflict -> {
                        val conflicted = updatedVoucher.copy(
                            syncStatus = Voucher.SYNC_STATUS_CONFLICT,
                            syncError = apiRes.message
                        )
                        voucherDao.updateVoucher(conflicted)
                        SyncOutcome.VersionConflict(
                            message = apiRes.message,
                            localVoucher = conflicted,
                            serverVoucher = apiRes.serverVoucher
                        )
                    }
                    apiRes.code == "FORBIDDEN" -> {
                        voucherDao.updateVoucher(oldVoucher)
                        SyncOutcome.Rejected(apiRes.code, apiRes.message)
                    }
                    else -> {
                        val errored = updatedVoucher.copy(
                            syncStatus = Voucher.SYNC_STATUS_ERROR,
                            syncError = apiRes.message
                        )
                        voucherDao.updateVoucher(errored)
                        SyncOutcome.Rejected(apiRes.code, apiRes.message)
                    }
                }
            }
        }
    }

    suspend fun deleteAndSyncVoucher(voucher: Voucher): SyncOutcome = withContext(Dispatchers.IO) {
        if (voucher.syncStatus == Voucher.SYNC_STATUS_PENDING_CREATE) {
            voucherDao.deleteVoucherById(voucher.id)
            return@withContext SyncOutcome.Confirmed("Brouillon local ${voucher.trackingNumber} supprimé.")
        }

        val session = sessionManager?.getSession()
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        val reqId = UUID.randomUUID().toString()
        val markedDelete = voucher.copy(
            syncStatus = Voucher.SYNC_STATUS_PENDING_DELETE,
            pendingRequestId = reqId,
            updatedAt = System.currentTimeMillis()
        )
        voucherDao.updateVoucher(markedDelete)

        if (session == null || url.isBlank()) {
            return@withContext SyncOutcome.QueuedOffline(
                "Hors ligne : bon ${voucher.trackingNumber} retiré de l'application (sera marqué en rouge sur Google Sheets à la reconnexion)."
            )
        }

        when (val res = apiClient.deleteVoucher(url, session.token, reqId, voucher.trackingNumber)) {
            is ApiResponse.Success -> {
                voucherDao.deleteVoucherById(voucher.id)
                val msg = res.data.ifBlank {
                    "Bon ${voucher.trackingNumber} supprimé de l'application et marqué en rouge sur Google Sheets."
                }
                SyncOutcome.Confirmed(msg)
            }
            is ApiResponse.Error -> {
                if (res.isNetworkError || res.code == "MISSING_URL") {
                    SyncOutcome.QueuedOffline(
                        "Hors ligne : bon ${voucher.trackingNumber} retiré de l'application (sera marqué en rouge sur Google Sheets à la reconnexion)."
                    )
                } else {
                    // Restaurer si le serveur refuse
                    voucherDao.updateVoucher(voucher.copy(syncStatus = Voucher.SYNC_STATUS_SYNCED, pendingRequestId = "", syncError = res.message))
                    SyncOutcome.Rejected(res.code, res.message)
                }
            }
        }
    }

    suspend fun batchDeleteAndSync(ids: List<String>): SyncOutcome = withContext(Dispatchers.IO) {
        val list = voucherDao.getVouchersSnapshot()
        var deleted = 0
        var queued = 0
        var lastError: SyncOutcome.Rejected? = null
        ids.forEach { id ->
            val v = list.firstOrNull { it.id == id } ?: return@forEach
            when (val res = deleteAndSyncVoucher(v)) {
                is SyncOutcome.Confirmed -> deleted++
                is SyncOutcome.QueuedOffline -> queued++
                is SyncOutcome.Rejected -> lastError = res
                is SyncOutcome.VersionConflict -> {}
            }
        }
        when {
            lastError != null && deleted == 0 && queued == 0 -> lastError!!
            queued > 0 -> SyncOutcome.QueuedOffline("$deleted supprimé(s) sur serveur, $queued en attente hors ligne.")
            else -> SyncOutcome.Confirmed("$deleted bon(s) supprimé(s) sur Google Sheets.")
        }
    }

    suspend fun resolveConflictKeepServer(localVoucher: Voucher, serverVoucher: Voucher): Voucher = withContext(Dispatchers.IO) {
        val (mergedBon, mergedCase) = mergePhotoFields(localVoucher, serverVoucher)
        val merged = serverVoucher.copy(
            id = localVoucher.id,
            bonReelPhotoUri = mergedBon,
            casePhotosJson = mergedCase,
            syncStatus = Voucher.SYNC_STATUS_SYNCED,
            pendingRequestId = "",
            syncError = ""
        )
        voucherDao.updateVoucher(merged)
        merged
    }

    suspend fun resolveConflictForceLocal(localVoucher: Voucher, serverVersion: Long): SyncOutcome = withContext(Dispatchers.IO) {
        val baseline = localVoucher.copy(version = serverVersion)
        val updated = localVoucher.copy(
            version = serverVersion,
            syncStatus = Voucher.SYNC_STATUS_PENDING_UPDATE,
            pendingRequestId = UUID.randomUUID().toString(),
            syncError = ""
        )
        voucherDao.updateVoucher(updated)
        pushVoucherChangeToServer(
            oldVoucher = baseline,
            updatedVoucher = updated,
            changedFields = "Résolution de conflit (écrasement forcé)",
            forceOverwrite = true
        )
    }

    suspend fun syncAllWithGoogleSheets(silent: Boolean = false): FullSyncSummary = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val session = sessionManager?.getSession()
                ?: return@withLock FullSyncSummary(unauthorized = true, message = "Session expirée. Veuillez vous reconnecter.")
            val cfg = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
            val url = cfg.googleSheetsUrl.trim()
            if (url.isBlank()) {
                return@withLock FullSyncSummary(message = "URL Apps Script non configurée.")
            }

            var pushed = 0
            var conflicts = 0
            var errors = 0
            var autoResolved = 0
            var firstErrorMessage = ""
            var cachedTaken: MutableSet<String>? = null
            var cachedServerVouchers: List<Voucher>? = null
            var cachedNextSeq: Long? = null

            // 1. Pousser toutes les opérations locales en attente, en erreur OU en conflit/doublon (résolution 100% automatique)
            // Les suppressions passent en premier pour permettre de recréer le même N° Suivi hors ligne
            val pendingList = voucherDao.getAutoSyncCandidates().sortedBy {
                when (it.syncStatus) {
                    Voucher.SYNC_STATUS_PENDING_DELETE -> 0
                    Voucher.SYNC_STATUS_PENDING_CREATE -> 1
                    Voucher.SYNC_STATUS_ERROR, Voucher.SYNC_STATUS_CONFLICT ->
                        if (it.serverCreatedAt.isBlank() || isDuplicateSyncMessage(it.syncError)) 1 else 2
                    else -> 2
                }
            }
            val localSnapshotById = if (pendingList.isNotEmpty()) {
                voucherDao.getAllVouchersIncludingDeletedSnapshot().associateBy { it.id }.toMutableMap()
            } else {
                mutableMapOf()
            }
            for (pending in pendingList) {
                // Vérifier que ce bon n'a pas déjà été fusionné/supprimé comme doublon pendant cette même boucle
                val stillExists = localSnapshotById[pending.id] ?: continue
                if (stillExists.syncStatus == Voucher.SYNC_STATUS_SYNCED) continue

                val reqId = stillExists.pendingRequestId.ifBlank { UUID.randomUUID().toString() }
                val effectiveOp = when (stillExists.syncStatus) {
                    Voucher.SYNC_STATUS_ERROR, Voucher.SYNC_STATUS_CONFLICT ->
                        if (stillExists.serverCreatedAt.isBlank() || isDuplicateSyncMessage(stillExists.syncError)) {
                            Voucher.SYNC_STATUS_PENDING_CREATE
                        } else {
                            Voucher.SYNC_STATUS_PENDING_UPDATE
                        }
                    else -> stillExists.syncStatus
                }
                when (effectiveOp) {
                    Voucher.SYNC_STATUS_PENDING_CREATE -> {
                        when (val res = apiClient.createVoucher(url, session.token, reqId, stillExists)) {
                            is ApiResponse.Success -> {
                                val confirmed = upsertSyncedAndDeduplicate(stillExists, res.data)
                                localSnapshotById[confirmed.id] = confirmed
                                cachedTaken?.add(normalizeTrackingKey(confirmed.trackingNumber))
                                pushed++
                            }
                            is ApiResponse.Error -> {
                                if (res.isUnauthorized) {
                                    sessionManager.clearSession()
                                    if (res.isAccountSuspended) sessionManager.clearUserAccountBackup()
                                    return@withLock FullSyncSummary(unauthorized = true, message = res.message)
                                }
                                if (res.isNetworkError || res.code == "HTML_RESPONSE" || res.code == "INVALID_URL" || res.code == "MISSING_URL") {
                                    return@withLock FullSyncSummary(
                                        pushedCount = pushed,
                                        conflictCount = conflicts,
                                        errorCount = errors + 1,
                                        autoResolvedCount = autoResolved,
                                        message = res.message
                                    )
                                }
                                if (res.isDuplicateTracking || isDuplicateSyncMessage(res.message)) {
                                    val (dupResult, updatedTaken, updatedNextSeq) = autoResolveCreateDuplicate(
                                        url = url,
                                        session = session,
                                        localVoucher = stillExists,
                                        serverVoucher = res.serverVoucher,
                                        cachedTaken = cachedTaken,
                                        cachedServerVouchers = cachedServerVouchers,
                                        cachedNextSeq = cachedNextSeq
                                    )
                                    cachedTaken = updatedTaken
                                    cachedNextSeq = updatedNextSeq
                                    when (dupResult) {
                                        is AutoDupResult.ResolvedSynced -> {
                                            autoResolved++
                                            if (dupResult.renamed) pushed++
                                        }
                                        is AutoDupResult.QueuedOffline -> {
                                            voucherDao.updateVoucher(dupResult.voucher)
                                        }
                                        is AutoDupResult.NetworkFailure -> {
                                            return@withLock FullSyncSummary(
                                                pushedCount = pushed,
                                                conflictCount = conflicts,
                                                errorCount = errors + 1,
                                                autoResolvedCount = autoResolved,
                                                message = dupResult.message
                                            )
                                        }
                                        is AutoDupResult.Unauthorized -> {
                                            sessionManager.clearSession()
                                            if (dupResult.isSuspended) sessionManager.clearUserAccountBackup()
                                            return@withLock FullSyncSummary(unauthorized = true, message = dupResult.message)
                                        }
                                        is AutoDupResult.Failed -> {
                                            if (firstErrorMessage.isBlank()) firstErrorMessage = dupResult.message
                                            voucherDao.updateVoucher(
                                                stillExists.copy(syncStatus = Voucher.SYNC_STATUS_ERROR, syncError = dupResult.message)
                                            )
                                            errors++
                                        }
                                    }
                                } else {
                                    if (firstErrorMessage.isBlank()) firstErrorMessage = res.message
                                    voucherDao.updateVoucher(
                                        stillExists.copy(syncStatus = Voucher.SYNC_STATUS_ERROR, syncError = res.message)
                                    )
                                    errors++
                                }
                            }
                        }
                    }
                    Voucher.SYNC_STATUS_PENDING_UPDATE -> {
                        when (
                            val res = apiClient.updateVoucher(
                                webAppUrl = url,
                                token = session.token,
                                requestId = reqId,
                                originalTrackingNumber = stillExists.trackingNumber,
                                expectedVersion = stillExists.version,
                                changedFields = "Synchronisation file d'attente",
                                forceOverwrite = false,
                                voucher = stillExists
                            )
                        ) {
                            is ApiResponse.Success -> {
                                val confirmed = upsertSyncedAndDeduplicate(stillExists, res.data)
                                localSnapshotById[confirmed.id] = confirmed
                                pushed++
                            }
                            is ApiResponse.Error -> {
                                if (res.isUnauthorized) {
                                    sessionManager.clearSession()
                                    if (res.isAccountSuspended) sessionManager.clearUserAccountBackup()
                                    return@withLock FullSyncSummary(unauthorized = true, message = res.message)
                                }
                                if (res.isNetworkError || res.code == "HTML_RESPONSE" || res.code == "INVALID_URL" || res.code == "MISSING_URL") {
                                    return@withLock FullSyncSummary(
                                        pushedCount = pushed,
                                        conflictCount = conflicts,
                                        errorCount = errors + 1,
                                        autoResolvedCount = autoResolved,
                                        message = res.message
                                    )
                                }
                                if (res.isVersionConflict && res.serverVoucher != null) {
                                    // Toute modification faite sur Google Sheets = modification administrateur :
                                    // la version Google Sheets prévaut toujours pour éviter d'écraser une modif Sheet.
                                    upsertSyncedAndDeduplicate(stillExists, res.serverVoucher)
                                    autoResolved++
                                } else {
                                    if (firstErrorMessage.isBlank()) firstErrorMessage = res.message
                                    voucherDao.updateVoucher(
                                        stillExists.copy(syncStatus = Voucher.SYNC_STATUS_ERROR, syncError = res.message)
                                    )
                                    errors++
                                }
                            }
                        }
                    }
                    Voucher.SYNC_STATUS_PENDING_DELETE -> {
                        when (val res = apiClient.deleteVoucher(url, session.token, reqId, stillExists.trackingNumber)) {
                            is ApiResponse.Success -> {
                                voucherDao.deleteVoucherById(stillExists.id)
                                localSnapshotById.remove(stillExists.id)
                                pushed++
                            }
                            is ApiResponse.Error -> {
                                if (res.isUnauthorized) {
                                    sessionManager.clearSession()
                                    if (res.isAccountSuspended) sessionManager.clearUserAccountBackup()
                                    return@withLock FullSyncSummary(unauthorized = true, message = res.message)
                                }
                                if (res.isNetworkError || res.code == "HTML_RESPONSE" || res.code == "INVALID_URL" || res.code == "MISSING_URL") {
                                    return@withLock FullSyncSummary(
                                        pushedCount = pushed,
                                        conflictCount = conflicts,
                                        errorCount = errors + 1,
                                        autoResolvedCount = autoResolved,
                                        message = res.message
                                    )
                                }
                                if (res.code == "NOT_FOUND") {
                                    voucherDao.deleteVoucherById(stillExists.id)
                                    localSnapshotById.remove(stillExists.id)
                                    autoResolved++
                                } else {
                                    if (firstErrorMessage.isBlank()) firstErrorMessage = res.message
                                    voucherDao.updateVoucher(
                                        stillExists.copy(syncStatus = Voucher.SYNC_STATUS_SYNCED, pendingRequestId = "", syncError = res.message)
                                    )
                                    errors++
                                }
                            }
                        }
                    }
                }
            }

            // 2. Récupération rapide en 1 seul appel réseau (syncBundle) avec repli automatique vers les appels séparés
            val bundleRes = apiClient.fetchSyncBundle(url, session.token, session.expiresAt)
            val fallbackPullRes: ApiResponse<GoogleSheetsApiClient.SyncBundleResult> = when {
                bundleRes is ApiResponse.Success -> bundleRes
                bundleRes is ApiResponse.Error && bundleRes.code == "UNKNOWN_ACTION" -> {
                    when (val legacy = apiClient.listVouchersWithUser(url, session.token, session.expiresAt)) {
                        is ApiResponse.Success -> ApiResponse.Success(
                            GoogleSheetsApiClient.SyncBundleResult(
                                vouchers = legacy.data.vouchers,
                                user = legacy.data.user
                            ),
                            legacy.message,
                            legacy.duplicatePrevented
                        )
                        is ApiResponse.Error -> legacy
                    }
                }
                else -> bundleRes
            }

            when (fallbackPullRes) {
                is ApiResponse.Success -> {
                    val bundle = fallbackPullRes.data
                    val serverVouchers = bundle.vouchers
                    val refreshedUser = bundle.user?.let { srvUser ->
                        sessionManager.saveSession(srvUser)
                        agentProfileDao.insertProfile(srvUser.toAgentProfile())
                        srvUser
                    }
                    val localAll = voucherDao.getAllVouchersIncludingDeletedSnapshot()
                    val localGrouped = localAll.groupBy { normalizeTrackingKey(it.trackingNumber) }.toMutableMap()
                    val seenCities = HashSet<String>()
                    val serverTrackings = HashSet<String>()

                    var pulled = 0
                    for (srv in serverVouchers) {
                        val key = normalizeTrackingKey(srv.trackingNumber)
                        serverTrackings.add(key)
                        var matchingLocals = localGrouped[key].orEmpty()

                        if (matchingLocals.isNotEmpty()) {
                            // Nettoyer automatiquement les doublons locaux identiques au bon serveur
                            val hasSyncedCopy = matchingLocals.any { it.syncStatus == Voucher.SYNC_STATUS_SYNCED }
                            val activeConflictOrError = matchingLocals.filter {
                                it.hasSyncConflict || it.hasSyncError
                            }
                            for (dup in activeConflictOrError) {
                                if (isSameVoucherContent(dup, srv) || (isDuplicateSyncMessage(dup.syncError) && hasSyncedCopy)) {
                                    val mergedDup = upsertSyncedAndDeduplicate(dup, srv, matchingLocals)
                                    matchingLocals = listOf(mergedDup)
                                    localGrouped[key] = matchingLocals
                                    autoResolved++
                                }
                            }
                            if (matchingLocals.any {
                                    it.syncStatus == Voucher.SYNC_STATUS_PENDING_CREATE ||
                                        it.syncStatus == Voucher.SYNC_STATUS_PENDING_DELETE
                                }
                            ) {
                                continue
                            }
                            val existing = matchingLocals.firstOrNull()
                            if (existing != null) {
                                val merged = upsertSyncedAndDeduplicate(existing, srv, matchingLocals)
                                localGrouped[key] = listOf(merged)
                            } else {
                                voucherDao.insertVoucher(srv)
                                localGrouped[key] = listOf(srv)
                            }
                        } else {
                            voucherDao.insertVoucher(srv)
                            localGrouped[key] = listOf(srv)
                        }
                        if (srv.destinationCity.isNotBlank() && seenCities.add(srv.destinationCity.trim().lowercase(Locale.ROOT))) {
                            ensureCitySaved(srv.destinationCity)
                        }
                        if (srv.departureCity.isNotBlank() && seenCities.add(srv.departureCity.trim().lowercase(Locale.ROOT))) {
                            ensureCitySaved(srv.departureCity)
                        }
                        pulled++
                    }

                    // Nettoyer les bons SYNCED supprimés côté serveur et collecter les photos en attente
                    val postPullLocalAll = voucherDao.getAllVouchersIncludingDeletedSnapshot()
                    val pendingPhotoUploads = mutableListOf<Voucher>()
                    for (local in postPullLocalAll) {
                        val key = normalizeTrackingKey(local.trackingNumber)
                        if (local.syncStatus == Voucher.SYNC_STATUS_SYNCED && !serverTrackings.contains(key)) {
                            voucherDao.deleteVoucherById(local.id)
                        } else if (!silent && local.syncStatus == Voucher.SYNC_STATUS_SYNCED && serverTrackings.contains(key)) {
                            val hasLocalPendingBon = !local.bonReelPhotoUri.isNullOrBlank() &&
                                !PhotoStorageHelper.isRemoteUrl(local.bonReelPhotoUri)
                            val hasLocalPendingParcel = PhotoStorageHelper.parseParcelPhotoPaths(local.casePhotosJson)
                                .any { !PhotoStorageHelper.isRemoteUrl(it) && File(it).exists() }
                            if (hasLocalPendingBon || hasLocalPendingParcel) {
                                pendingPhotoUploads.add(local)
                            }
                        }
                    }

                    // Avancer le compteur local au-delà du max serveur pour éviter les doublons de N° Suivi
                    val latestCfg = agencyConfigDao.getConfigSnapshot() ?: cfg
                    val maxSeq = serverVouchers.maxOfOrNull { it.sequenceNumber } ?: 0L
                    val nowTs = System.currentTimeMillis()
                    agencyConfigDao.saveConfig(
                        latestCfg.copy(
                            lastSequenceNumber = maxOf(latestCfg.lastSequenceNumber, maxSeq + 1),
                            lastSheetsSyncAt = nowTs
                        )
                    )

                    // Appliquer immédiatement transporteurs, départs et groupes reçus dans le même appel (sinon repli legacy)
                    val carriersSynced = if (bundle.hasCarriers) {
                        applyServerCarriers(bundle.carriers)
                    } else {
                        syncCarriersFromServerInternal(url, session.token)
                    }
                    if (!carriersSynced) {
                        seedCarriersFromVouchers(pushRemote = false)
                    }
                    val departuresSynced = if (bundle.hasDepartures) {
                        applyServerDepartures(bundle.departures)
                    } else {
                        syncDeparturesFromServerInternal(url, session.token)
                    }
                    if (!departuresSynced) {
                        seedConfiguredDeparturesIfEmpty(pushRemote = false)
                    }
                    // Réconciliation locale instantanée (le serveur réconcilie déjà côté Sheet à chaque écriture)
                    reconcileDeparturesWithVoucherDates(pushRemote = false)
                    if (!departuresSynced) {
                        refreshDepartureStatusesFromVouchers(pushRemote = false)
                    }
                    val activeUser = refreshedUser ?: session
                    if (bundle.hasDeliveryGroups) {
                        mergeServerDeliveryGroups(activeUser.userId, bundle.deliveryGroups)
                    } else {
                        syncDeliveryGroupsFromServerInternal(url, session.token, activeUser.userId)
                    }
                    if (bundle.hasTransfers) {
                        applyServerTransfers(bundle.transfers)
                    } else {
                        syncTransfersFromServerInternal(url, session.token)
                    }

                    // Envoyer les photos en attente après que les données principales soient enregistrées
                    for (localWithPhotos in pendingPhotoUploads) {
                        uploadPendingPhotosForVoucher(localWithPhotos)
                    }

                    val summaryMsg = when {
                        errors > 0 || conflicts > 0 -> {
                            val detail = if (firstErrorMessage.isNotBlank()) " : $firstErrorMessage" else ""
                            "$pushed envoyé(s), $pulled reçu(s) • $errors erreur(s), $conflicts conflit(s)$detail"
                        }
                        autoResolved > 0 -> "Synchronisé : $pulled reçu(s), $pushed envoyé(s) • $autoResolved doublon(s)/conflit(s) résolu(s) automatiquement"
                        else -> "Synchronisé : $pulled bon(s) reçu(s), $pushed envoyé(s)"
                    }

                    FullSyncSummary(
                        pushedCount = pushed,
                        pulledCount = pulled,
                        conflictCount = conflicts,
                        errorCount = errors,
                        autoResolvedCount = autoResolved,
                        message = summaryMsg,
                        updatedSession = refreshedUser
                    )
                }
                is ApiResponse.Error -> {
                    if (fallbackPullRes.isUnauthorized) {
                        sessionManager.clearSession()
                        if (fallbackPullRes.isAccountSuspended) sessionManager.clearUserAccountBackup()
                        FullSyncSummary(unauthorized = true, message = fallbackPullRes.message)
                    } else {
                        FullSyncSummary(
                            pushedCount = pushed,
                            conflictCount = conflicts,
                            errorCount = errors + 1,
                            autoResolvedCount = autoResolved,
                            message = fallbackPullRes.message
                        )
                    }
                }
            }
        }
    }

    suspend fun resolveAllConflictsKeepServer(): ApiResponse<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val session = sessionManager?.getSession()
                ?: return@withLock ApiResponse.Error("UNAUTHORIZED", "Session expirée.")
            val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
            if (url.isBlank()) {
                return@withLock ApiResponse.Error("MISSING_URL", "URL Apps Script non configurée.")
            }
            when (val pullRes = apiClient.listVouchersWithUser(url, session.token, session.expiresAt)) {
                is ApiResponse.Success -> {
                    val serverVouchers = pullRes.data.vouchers
                    val serverByTracking = serverVouchers.associateBy {
                        normalizeTrackingKey(it.trackingNumber)
                    }
                    val serverByDigits = serverVouchers
                        .filter { it.trackingNumber.filter { c -> c.isDigit() }.length >= 4 }
                        .associateBy { it.trackingNumber.filter { c -> c.isDigit() }.trimStart('0').ifEmpty { "0" } }
                    val stuck = voucherDao.getAllVouchersIncludingDeletedSnapshot().filter {
                        it.syncStatus == Voucher.SYNC_STATUS_CONFLICT || it.syncStatus == Voucher.SYNC_STATUS_ERROR
                    }
                    var alignedWithServer = 0
                    var queuedForUpload = 0
                    val handledServerKeys = HashSet<String>()
                    for (local in stuck) {
                        val exactKey = normalizeTrackingKey(local.trackingNumber)
                        val digitKey = local.trackingNumber.filter { c -> c.isDigit() }.trimStart('0').ifEmpty { "0" }
                        val srv = serverByTracking[exactKey]
                            ?: if (digitKey.length >= 4) serverByDigits[digitKey] else null
                        if (srv != null) {
                            val srvKey = normalizeTrackingKey(srv.trackingNumber)
                            if (handledServerKeys.add(srvKey)) {
                                upsertSyncedAndDeduplicate(local, srv)
                            } else {
                                voucherDao.deleteVoucherById(local.id)
                            }
                            alignedWithServer++
                        } else {
                            voucherDao.updateVoucher(
                                local.copy(
                                    syncStatus = Voucher.SYNC_STATUS_PENDING_CREATE,
                                    pendingRequestId = UUID.randomUUID().toString(),
                                    syncError = ""
                                )
                            )
                            queuedForUpload++
                        }
                    }
                    val total = alignedWithServer + queuedForUpload
                    val msg = buildString {
                        if (alignedWithServer > 0) append("$alignedWithServer doublon(s)/conflit(s) aligné(s) avec Google Sheets")
                        if (alignedWithServer > 0 && queuedForUpload > 0) append(" • ")
                        if (queuedForUpload > 0) append("$queuedForUpload remis en file d'envoi")
                        if (total == 0) append("Aucun conflit à résoudre.")
                    }
                    ApiResponse.Success(alignedWithServer to queuedForUpload, msg)
                }
                is ApiResponse.Error -> {
                    if (pullRes.isUnauthorized) {
                        sessionManager.clearSession()
                        if (pullRes.isAccountSuspended) sessionManager.clearUserAccountBackup()
                    }
                    pullRes
                }
            }
        }
    }

    suspend fun resolveDuplicatesWithNewTrackingNumbers(): ApiResponse<Int> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val session = sessionManager?.getSession()
                ?: return@withLock ApiResponse.Error("UNAUTHORIZED", "Session expirée.")
            val cfg = agencyConfigDao.getConfigSnapshot() ?: AgencyConfig()
            val url = cfg.googleSheetsUrl.trim()
            if (url.isBlank()) {
                return@withLock ApiResponse.Error("MISSING_URL", "URL Apps Script non configurée.")
            }
            when (val pullRes = apiClient.listVouchersWithUser(url, session.token, session.expiresAt)) {
                is ApiResponse.Success -> {
                    val serverVouchers = pullRes.data.vouchers
                    val localAll = voucherDao.getAllVouchersIncludingDeletedSnapshot()
                    val takenTrackings = HashSet<String>()
                    serverVouchers.forEach { takenTrackings.add(normalizeTrackingKey(it.trackingNumber)) }
                    localAll.filter { it.syncStatus != Voucher.SYNC_STATUS_CONFLICT && it.syncStatus != Voucher.SYNC_STATUS_ERROR }
                        .forEach { takenTrackings.add(normalizeTrackingKey(it.trackingNumber)) }

                    val prefix = cfg.trackingPrefix.trim()
                    var nextSeq = maxOf(
                        cfg.lastSequenceNumber,
                        (serverVouchers.maxOfOrNull { it.sequenceNumber } ?: 0L) + 1L,
                        (localAll.maxOfOrNull { v ->
                            val d = v.trackingNumber.filter { it.isDigit() }.toLongOrNull() ?: 0L
                            maxOf(v.sequenceNumber, d)
                        } ?: 0L) + 1L
                    )

                    val duplicateStuck = localAll.filter {
                        (it.syncStatus == Voucher.SYNC_STATUS_CONFLICT || it.syncStatus == Voucher.SYNC_STATUS_ERROR) &&
                            (isDuplicateSyncMessage(it.syncError) || takenTrackings.contains(normalizeTrackingKey(it.trackingNumber)))
                    }
                    var renamed = 0
                    for (dup in duplicateStuck) {
                        var candidate: String
                        do {
                            candidate = Voucher.formatTrackingNumber(prefix, nextSeq)
                            nextSeq++
                        } while (takenTrackings.contains(normalizeTrackingKey(candidate)))

                        takenTrackings.add(normalizeTrackingKey(candidate))
                        val history = dup.parseHistory().toMutableList()
                        history.add(
                            AuditEntry(
                                timestamp = System.currentTimeMillis(),
                                authorName = session.name.ifBlank { "Agent" },
                                actionType = "MODIFICATION",
                                title = "N° suivi renommé (doublon résolu)",
                                motif = "Ancien N° ${dup.trackingNumber} déjà existant",
                                changes = "tracking: ${dup.trackingNumber} -> $candidate"
                            )
                        )
                        voucherDao.updateVoucher(
                            dup.copy(
                                trackingNumber = candidate,
                                sequenceNumber = nextSeq - 1L,
                                version = 1L,
                                serverCreatedAt = "",
                                serverUpdatedAt = "",
                                syncStatus = Voucher.SYNC_STATUS_PENDING_CREATE,
                                pendingRequestId = UUID.randomUUID().toString(),
                                syncError = "",
                                historyJson = Voucher.serializeHistory(history),
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                        renamed++
                    }
                    agencyConfigDao.saveConfig(cfg.copy(lastSequenceNumber = maxOf(cfg.lastSequenceNumber, nextSeq)))
                    ApiResponse.Success(renamed, "$renamed doublon(s) renommé(s) avec de nouveaux numéros et prêt(s) à envoyer.")
                }
                is ApiResponse.Error -> {
                    if (pullRes.isUnauthorized) {
                        sessionManager.clearSession()
                        if (pullRes.isAccountSuspended) sessionManager.clearUserAccountBackup()
                    }
                    pullRes
                }
            }
        }
    }

    suspend fun deleteLocalDuplicate(voucher: Voucher): Unit = withContext(Dispatchers.IO) {
        voucherDao.deleteVoucherById(voucher.id)
    }

    /**
     * Convertit les anciens prix saisis en DH vers EUR (10 DH = 1 € / 1 € = 10 DH).
     * - Si [forceAll] == false : convertit uniquement les bons actuellement marqués 'DH'.
     * - Si [forceAll] == true : convertit TOUS les bons locaux (utile si d'anciens bons DH
     *   ont été marqués 'EUR' par erreur lors d'une mise à jour précédente).
     */
    suspend fun recalculateAllOldPricesDhToEuro(forceAll: Boolean): Int = withContext(Dispatchers.IO) {
        val all = voucherDao.getAllVouchersIncludingDeletedSnapshot().filter {
            it.syncStatus != Voucher.SYNC_STATUS_PENDING_DELETE
        }
        val targets = if (forceAll) all else all.filter { it.isLegacyDh }
        if (targets.isEmpty()) return@withContext 0

        val author = sessionManager?.getSession()?.name?.ifBlank { "Admin" } ?: "Admin"
        val now = System.currentTimeMillis()
        var converted = 0

        for (v in targets) {
            val newTotal = Voucher.roundCurrency(v.totalPrice / Voucher.DH_PER_EURO)
            val newAdvanceRaw = Voucher.roundCurrency(v.advanceAmount / Voucher.DH_PER_EURO)
            val newRemainingRaw = if (v.remainingAmount > 0.0) {
                Voucher.roundCurrency(v.remainingAmount / Voucher.DH_PER_EURO)
            } else {
                maxOf(0.0, Voucher.roundCurrency(newTotal - newAdvanceRaw))
            }
            val (newAdvance, newRemaining, newPayStatus) = Voucher.reconcileFinancials(
                totalPrice = newTotal,
                advanceAmount = newAdvanceRaw,
                paymentStatus = v.paymentStatus,
                remainingAmount = newRemainingRaw
            )
            val newExternalCost = Voucher.roundCurrency(v.externalCost / Voucher.DH_PER_EURO)
            val newItems = v.parseItems().map { item ->
                item.copy(price = Voucher.roundCurrency(item.price / Voucher.DH_PER_EURO))
            }
            val history = v.parseHistory().toMutableList()
            history.add(
                AuditEntry(
                    timestamp = now,
                    authorName = author,
                    actionType = "MODIFICATION",
                    title = "Conversion DH → EUR (10 DH = 1 €)",
                    motif = if (forceAll) "Correction anciens prix DH marqués € par erreur" else "Conversion devise en Euro",
                    changes = "totalPrice: ${v.totalPrice} ${v.currency} -> $newTotal EUR"
                )
            )
            val nextStatus = nextPendingSyncStatus(v)
            voucherDao.updateVoucher(
                v.copy(
                    totalPrice = newTotal,
                    advanceAmount = newAdvance,
                    remainingAmount = newRemaining,
                    paymentStatus = newPayStatus,
                    externalCost = newExternalCost,
                    itemsJson = Voucher.serializeItems(newItems),
                    currency = Voucher.CURRENCY_EUR,
                    syncStatus = nextStatus,
                    pendingRequestId = UUID.randomUUID().toString(),
                    syncError = "",
                    historyJson = Voucher.serializeHistory(history),
                    updatedAt = now
                )
            )
            converted++
        }
        converted
    }

    suspend fun fetchServerHistory(limit: Int = 100): ApiResponse<List<ServerHistoryEntry>> = withContext(Dispatchers.IO) {
        val session = sessionManager?.getSession()
            ?: return@withContext ApiResponse.Error("UNAUTHORIZED", "Session expirée.")
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        val res = apiClient.getHistory(url, session.token, limit)
        if (res is ApiResponse.Error && res.isUnauthorized) {
            sessionManager.clearSession()
        }
        res
    }

    // ---------- Groupes de livraison (contrôlés par la colonne "Création de Groupe" sur Sheet) ----------

    fun observeDeliveryGroups(ownerUserId: String): Flow<List<DeliveryGroup>> {
        val dao = deliveryGroupDao ?: return kotlinx.coroutines.flow.flowOf(emptyList())
        return dao.observeGroupsForUser(ownerUserId)
    }

    suspend fun createDeliveryGroup(
        name: String,
        ownerUserId: String,
        vouchers: List<Voucher>
    ): DeliveryGroup = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cleanName = name.trim().ifBlank {
            "Tournée du ${SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(now))}"
        }
        val group = DeliveryGroup(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            ownerUserId = ownerUserId,
            voucherIdsJson = DeliveryGroup.serializeStringList(vouchers.map { it.id }),
            trackingNumbersJson = DeliveryGroup.serializeStringList(vouchers.map { it.trackingNumber }),
            createdAt = now,
            updatedAt = now
        )
        deliveryGroupDao?.insertGroup(group)
        group
    }

    suspend fun addVouchersToGroup(
        groupId: String,
        vouchersToAdd: List<Voucher>
    ): DeliveryGroup? = withContext(Dispatchers.IO) {
        val dao = deliveryGroupDao ?: return@withContext null
        val existing = dao.getGroupById(groupId) ?: return@withContext null
        val mergedIds = existing.parseVoucherIds() + vouchersToAdd.map { it.id }
        val mergedTracks = existing.parseTrackingNumbers() + vouchersToAdd.map { it.trackingNumber }
        val updated = existing.copy(
            voucherIdsJson = DeliveryGroup.serializeStringList(mergedIds),
            trackingNumbersJson = DeliveryGroup.serializeStringList(mergedTracks),
            updatedAt = System.currentTimeMillis()
        )
        dao.updateGroup(updated)
        updated
    }

    suspend fun removeVoucherFromGroup(
        groupId: String,
        voucher: Voucher
    ): DeliveryGroup? = withContext(Dispatchers.IO) {
        val dao = deliveryGroupDao ?: return@withContext null
        val existing = dao.getGroupById(groupId) ?: return@withContext null
        val trackKey = Voucher.trackingMatchKey(voucher.trackingNumber)
        val remainingIds = existing.parseVoucherIds().filterNot { it == voucher.id }
        val remainingTracks = existing.parseTrackingNumbers().filterNot { Voucher.trackingMatchKey(it) == trackKey }
        val updated = existing.copy(
            voucherIdsJson = DeliveryGroup.serializeStringList(remainingIds),
            trackingNumbersJson = DeliveryGroup.serializeStringList(remainingTracks),
            updatedAt = System.currentTimeMillis()
        )
        dao.updateGroup(updated)
        updated
    }

    suspend fun renameDeliveryGroup(groupId: String, newName: String): DeliveryGroup? = withContext(Dispatchers.IO) {
        val dao = deliveryGroupDao ?: return@withContext null
        val clean = newName.trim()
        if (clean.isBlank()) return@withContext null
        val existing = dao.getGroupById(groupId) ?: return@withContext null
        val updated = existing.copy(name = clean, updatedAt = System.currentTimeMillis())
        dao.updateGroup(updated)
        updated
    }

    suspend fun deleteDeliveryGroup(groupId: String) = withContext(Dispatchers.IO) {
        deliveryGroupDao?.deleteGroupById(groupId)
        deleteDeliveryGroupOnServer(groupId)
    }

    suspend fun pushDeliveryGroupToServer(group: DeliveryGroup): ApiResponse<DeliveryGroup>? =
        withContext(Dispatchers.IO) {
            val session = sessionManager?.getSession() ?: return@withContext null
            val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
            if (url.isBlank()) return@withContext null
            when (val res = apiClient.upsertDeliveryGroup(url, session.token, group)) {
                is ApiResponse.Success -> {
                    deliveryGroupDao?.insertGroup(res.data)
                    res
                }
                is ApiResponse.Error -> res
            }
        }

    suspend fun deleteDeliveryGroupOnServer(groupId: String) = withContext(Dispatchers.IO) {
        val session = sessionManager?.getSession() ?: return@withContext
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (url.isBlank()) return@withContext
        try {
            apiClient.deleteDeliveryGroup(url, session.token, groupId)
        } catch (_: Exception) {
            // Best-effort remote delete
        }
    }

    suspend fun syncDeliveryGroupsFromServer(): ApiResponse<List<DeliveryGroup>> =
        withContext(Dispatchers.IO) {
            val session = sessionManager?.getSession()
                ?: return@withContext ApiResponse.Error("UNAUTHORIZED", "Session expirée.")
            val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
            if (url.isBlank()) {
                return@withContext ApiResponse.Error("MISSING_URL", "URL Apps Script non configurée.")
            }
            val res = apiClient.listDeliveryGroups(url, session.token)
            if (res is ApiResponse.Success) {
                mergeServerDeliveryGroups(session.userId, res.data)
            }
            res
        }

    private suspend fun syncDeliveryGroupsFromServerInternal(
        url: String,
        token: String,
        ownerUserId: String
    ) {
        try {
            val res = apiClient.listDeliveryGroups(url, token)
            if (res is ApiResponse.Success) {
                mergeServerDeliveryGroups(ownerUserId, res.data)
            }
        } catch (_: Exception) {
            // Graceful fallback when running against older Code.gs
        }
    }

    internal suspend fun mergeServerDeliveryGroups(ownerUserId: String, serverGroups: List<DeliveryGroup>) {
        val dao = deliveryGroupDao ?: return
        val serverIds = serverGroups.map { it.id }.toSet()
        // Ignorer les anciennes lignes dupliquées `<baseId>_to_<userId>` si la ligne unique `<baseId>` existe
        val deduplicated = serverGroups.filterNot { srv ->
            val idx = srv.id.indexOf("_to_")
            idx > 0 && serverIds.contains(srv.id.substring(0, idx))
        }
        val activeIds = deduplicated.map { it.id }.toSet()
        val localGroups = dao.getGroupsForUserSnapshot(ownerUserId)
        // Toute suppression sur Google Sheets est répercutée localement
        for (local in localGroups) {
            if (!activeIds.contains(local.id)) {
                dao.deleteGroupById(local.id)
            }
        }
        // Toute modification sur Google Sheets (nom, partage, bons, etc.) prévaut toujours
        if (deduplicated.isNotEmpty()) {
            dao.upsertAll(deduplicated)
        }
    }

    suspend fun fetchGroupEligibleAccounts(): ApiResponse<List<PublicAccount>> =
        withContext(Dispatchers.IO) {
            val session = sessionManager?.getSession()
                ?: return@withContext ApiResponse.Error("UNAUTHORIZED", "Session expirée.")
            val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
            if (url.isBlank()) {
                return@withContext ApiResponse.Error("MISSING_URL", "URL Apps Script non configurée.")
            }
            apiClient.listGroupEligibleAccounts(url, session.token)
        }

    suspend fun sendDeliveryGroupToAccount(
        group: DeliveryGroup,
        targetUserId: String,
        targetNameFallback: String = ""
    ): ApiResponse<String> = withContext(Dispatchers.IO) {
        val session = sessionManager?.getSession()
            ?: return@withContext ApiResponse.Error("UNAUTHORIZED", "Session expirée.")
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (url.isBlank()) {
            return@withContext ApiResponse.Error("MISSING_URL", "URL Apps Script non configurée.")
        }
        val senderLabel = session.name.ifBlank { session.username.ifBlank { session.userId } }
        val fallbackLabel = targetNameFallback.ifBlank { targetUserId }
        val optimistic = group.copy(
            sentByName = group.sentByName.ifBlank { senderLabel },
            sharedToUserId = targetUserId,
            sharedToName = fallbackLabel,
            updatedAt = System.currentTimeMillis()
        )
        // Mise à jour locale instantanée pour une réactivité immédiate
        deliveryGroupDao?.updateGroup(optimistic)

        when (val res = apiClient.sendDeliveryGroup(url, session.token, optimistic, targetUserId)) {
            is ApiResponse.Success -> {
                val targetName = res.data.ifBlank { fallbackLabel }
                if (targetName != fallbackLabel) {
                    deliveryGroupDao?.updateGroup(
                        optimistic.copy(
                            sharedToName = targetName,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                ApiResponse.Success(targetName, res.message)
            }
            is ApiResponse.Error -> {
                // Annuler la mise à jour optimiste si le serveur a refusé
                deliveryGroupDao?.updateGroup(group)
                res
            }
        }
    }

    // ---------- Transporteurs externes réutilisables (saved_carriers + TRANSPORTEURS) ----------

    fun observeSavedCarriers(): Flow<List<SavedCarrier>> {
        val dao = savedCarrierDao ?: return flowOf(emptyList())
        return dao.observeAllCarriers()
    }

    suspend fun seedCarriersFromVouchers(pushRemote: Boolean = false) = withContext(Dispatchers.IO) {
        val dao = savedCarrierDao ?: return@withContext
        val existingKeys = dao.getAllCarriersSnapshot()
            .map { SavedCarrier.normalizeKey(it.name) }
            .toMutableSet()
        val vouchers = voucherDao.getVouchersSnapshot()
        val discovered = mutableListOf<SavedCarrier>()
        vouchers.forEach { v ->
            val name = v.externalCarrierName.trim().replace(Regex("\\s+"), " ")
            if (v.isExternalTransport && name.isNotBlank()) {
                val key = SavedCarrier.normalizeKey(name)
                if (existingKeys.add(key)) {
                    discovered.add(
                        SavedCarrier(
                            name = name,
                            phone = v.externalCarrierPhone.trim(),
                            updatedAt = v.updatedAt
                        )
                    )
                }
            }
        }
        // S'assurer que le transporteur par défaut France est présent dans la liste
        val defaultFrKey = SavedCarrier.normalizeKey(DepartureGroup.DEFAULT_FRANCE_CARRIER)
        if (existingKeys.add(defaultFrKey)) {
            discovered.add(
                SavedCarrier(
                    name = DepartureGroup.DEFAULT_FRANCE_CARRIER,
                    phone = "",
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        if (discovered.isNotEmpty()) {
            dao.upsertAll(discovered)
            if (pushRemote) {
                val session = sessionManager?.getSession() ?: return@withContext
                val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
                if (url.isNotBlank()) {
                    discovered.forEach { c ->
                        try {
                            apiClient.saveCarrier(url, session.token, c.name, c.phone)
                        } catch (_: Exception) {
                            // Offline-safe
                        }
                    }
                }
            }
        }
    }

    suspend fun saveCarrierIfNeeded(name: String, phone: String = "", pushRemote: Boolean = true) =
        withContext(Dispatchers.IO) {
            val cleanName = name.trim()
            if (cleanName.isBlank()) return@withContext
            val cleanPhone = phone.trim()
            val dao = savedCarrierDao
            val now = System.currentTimeMillis()
            if (dao != null) {
                val existing = dao.getAllCarriersSnapshot()
                    .firstOrNull { SavedCarrier.normalizeKey(it.name) == SavedCarrier.normalizeKey(cleanName) }
                val merged = SavedCarrier(
                    name = existing?.name?.ifBlank { cleanName } ?: cleanName,
                    phone = cleanPhone.ifBlank { existing?.phone ?: "" },
                    updatedAt = now
                )
                dao.upsertCarrier(merged)
            }
            if (pushRemote) {
                val session = sessionManager?.getSession() ?: return@withContext
                val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
                if (url.isNotBlank()) {
                    try {
                        apiClient.saveCarrier(url, session.token, cleanName, cleanPhone)
                    } catch (_: Exception) {
                        // Offline-safe
                    }
                }
            }
        }

    private suspend fun applyServerCarriers(serverCarriers: List<SavedCarrier>): Boolean {
        val dao = savedCarrierDao ?: return false
        val serverKeys = serverCarriers.map { SavedCarrier.normalizeKey(it.name) }.toSet()
        val localAll = dao.getAllCarriersSnapshot()
        for (local in localAll) {
            if (!serverKeys.contains(SavedCarrier.normalizeKey(local.name))) {
                dao.deleteCarrierByName(local.name)
            }
        }
        if (serverCarriers.isNotEmpty()) {
            dao.upsertAll(serverCarriers)
        }
        return true
    }

    internal suspend fun syncCarriersFromServerInternal(url: String, token: String): Boolean {
        savedCarrierDao ?: return false
        return try {
            val res = apiClient.listCarriers(url, token)
            if (res is ApiResponse.Success) {
                applyServerCarriers(res.data)
            } else {
                false
            }
        } catch (_: Exception) {
            // Graceful fallback when running against older Code.gs
            false
        }
    }

    // ---------- Groupes de Départs (MAROC / FRANCE) ----------

    fun observeDepartureGroups(): Flow<List<DepartureGroup>> {
        val dao = departureGroupDao ?: return flowOf(emptyList())
        return dao.observeAllDepartures()
    }

    suspend fun createDepartureGroup(
        originCountry: String,
        createdBy: String,
        startDate: String = DepartureGroup.todayIso()
    ): DepartureGroup = withContext(Dispatchers.IO) {
        val normalizedOrigin = DepartureGroup.normalizeOrigin(originCountry)
        val cleanStart = startDate.trim().ifBlank { DepartureGroup.todayIso() }
        val now = System.currentTimeMillis()
        val group = DepartureGroup(
            id = UUID.randomUUID().toString(),
            name = DepartureGroup.buildDepartureName(normalizedOrigin, cleanStart, "", isOpen = true),
            originCountry = normalizedOrigin,
            startDate = cleanStart,
            endDate = "",
            status = DepartureGroup.STATUS_OPEN,
            voucherIdsJson = "[]",
            trackingNumbersJson = "[]",
            createdBy = createdBy.trim(),
            createdAt = now,
            updatedAt = now,
            closedAt = 0L
        )
        val dao = departureGroupDao
        val existingVouchers = voucherDao.getVouchersSnapshot()
        val matched = existingVouchers.filter { v ->
            group.matchesOrigin(v) && DepartureGroup.matchesDateWindow(group, v.date)
        }
        val finalGroup = if (matched.isNotEmpty()) {
            group.copy(
                voucherIdsJson = DeliveryGroup.serializeStringList(matched.map { it.id }),
                trackingNumbersJson = DeliveryGroup.serializeStringList(matched.map { it.trackingNumber })
            )
        } else group
        dao?.upsertDeparture(finalGroup)
        pushDepartureToServer(finalGroup)
        finalGroup
    }

    suspend fun reconcileDeparturesWithVoucherDates(pushRemote: Boolean = false): Int =
        withContext(Dispatchers.IO) {
            val dao = departureGroupDao ?: return@withContext 0
            val deps = dao.getAllDeparturesSnapshot()
            if (deps.isEmpty()) return@withContext 0
            val vouchers = voucherDao.getVouchersSnapshot()
            val changed = DepartureGroup.reconcileAssignments(deps, vouchers)
            if (changed.isEmpty()) return@withContext 0
            dao.upsertAll(changed)
            if (pushRemote) {
                changed.forEach { pushDepartureToServer(it) }
            }
            changed.size
        }

    suspend fun autoAssignVoucherToOpenDeparture(
        voucher: Voucher,
        forceOriginCountry: String? = null,
        pushRemote: Boolean = true,
        preferOpenDeparture: Boolean = false,
        createOpenIfMissing: Boolean = false,
        forcePushIfAlreadyPresent: Boolean = false
    ): DepartureGroup? =
        withContext(Dispatchers.IO) {
            val dao = departureGroupDao ?: return@withContext null
            val targetOrigin = if (!forceOriginCountry.isNullOrBlank()) {
                DepartureGroup.normalizeOrigin(forceOriginCountry)
            } else if (voucher.isCreatedInFrance) {
                DepartureGroup.ORIGIN_FRANCE
            } else {
                DepartureGroup.ORIGIN_MAROC
            }
            val voucherIso = DepartureGroup.normalizeIsoDate(voucher.date)
            val allDeps = dao.getAllDeparturesSnapshot()
                .filter { it.originCountry.equals(targetOrigin, ignoreCase = true) }

            val activeOpen = allDeps
                .filter { it.isOpen }
                .maxByOrNull { DepartureGroup.normalizeIsoDate(it.startDate) }
                ?: dao.getOpenDepartureForOrigin(targetOrigin)

            val targetDep = if (preferOpenDeparture) {
                activeOpen ?: if (createOpenIfMissing) {
                    createOpenDepartureForOrigin(
                        originCountry = targetOrigin,
                        authorName = sessionManager?.getSession()?.name.orEmpty(),
                        nowMs = System.currentTimeMillis(),
                        pushRemote = false
                    )
                } else null
            } else {
                // 1. Si la date du bon tombe dans un départ fermé existant, le placer dedans sans modifier ses dates
                val closedMatch = if (voucherIso.isNotBlank()) {
                    allDeps
                        .filter { !it.isOpen && DepartureGroup.matchesDateWindow(it, voucherIso) }
                        .maxByOrNull { DepartureGroup.normalizeIsoDate(it.startDate) }
                } else null

                // 2. Sinon, le placer dans le départ ouvert le plus récent dont la date de début <= date du bon (ou départ ouvert actif)
                val openMatch = if (voucherIso.isNotBlank()) {
                    allDeps
                        .filter { it.isOpen && DepartureGroup.matchesDateWindow(it, voucherIso) }
                        .maxByOrNull { DepartureGroup.normalizeIsoDate(it.startDate) }
                } else null
                closedMatch ?: openMatch ?: activeOpen ?: if (createOpenIfMissing) {
                    createOpenDepartureForOrigin(
                        originCountry = targetOrigin,
                        authorName = sessionManager?.getSession()?.name.orEmpty(),
                        nowMs = System.currentTimeMillis(),
                        pushRemote = false
                    )
                } else null
            } ?: return@withContext null

            if (targetDep.containsVoucher(voucher)) {
                if (forcePushIfAlreadyPresent && pushRemote) pushDepartureToServer(targetDep)
                return@withContext targetDep
            }
            val updatedIds = (targetDep.parseVoucherIds() + voucher.id).filter { it.isNotBlank() }.distinct()
            val updatedTracks = (targetDep.parseTrackingNumbers() + voucher.trackingNumber)
                .filter { it.isNotBlank() }
                .distinctBy { it.trim().uppercase(Locale.ROOT) }
            val effectiveStart = DepartureGroup.normalizeIsoDate(targetDep.startDate)
                .ifBlank { voucherIso.ifBlank { DepartureGroup.todayIso() } }
            val updated = targetDep.copy(
                startDate = effectiveStart,
                name = DepartureGroup.buildDepartureName(
                    originCountry = targetDep.originCountry,
                    startIso = effectiveStart,
                    endIso = targetDep.endDate,
                    isOpen = targetDep.isOpen
                ),
                voucherIdsJson = DeliveryGroup.serializeStringList(updatedIds),
                trackingNumbersJson = DeliveryGroup.serializeStringList(updatedTracks),
                updatedAt = System.currentTimeMillis()
            )
            dao.upsertDeparture(updated)
            if (pushRemote) pushDepartureToServer(updated)
            updated
        }

    suspend fun seedConfiguredDeparturesIfEmpty(pushRemote: Boolean = false) =
        withContext(Dispatchers.IO) {
            val dao = departureGroupDao ?: return@withContext
            if (dao.getAllDeparturesSnapshot().isNotEmpty()) return@withContext
            val vouchers = voucherDao.getVouchersSnapshot()
            val seeds = DepartureGroup.configuredScheduleSeeds().map { seed ->
                val matched = vouchers.filter { v ->
                    seed.matchesOrigin(v) && DepartureGroup.matchesDateWindow(seed, v.date)
                }
                seed.copy(
                    voucherIdsJson = DeliveryGroup.serializeStringList(matched.map { it.id }),
                    trackingNumbersJson = DeliveryGroup.serializeStringList(matched.map { it.trackingNumber })
                )
            }
            dao.upsertAll(seeds)
            if (pushRemote) {
                seeds.forEach { pushDepartureToServer(it) }
            }
        }

    data class FinalizeDepartureResult(
        val closedDeparture: DepartureGroup?,
        val updatedVouchersCount: Int,
        val autoOpenedDeparture: DepartureGroup? = null,
        val errorMessage: String? = null
    )

    data class DepartureStatusUpdateResult(
        val updatedDeparture: DepartureGroup,
        val autoOpenedDeparture: DepartureGroup? = null,
        val updatedVouchersCount: Int = 0
    )

    private fun canModifyDeparture(departure: DepartureGroup): Boolean {
        if (departure.isOpen) return true
        val session = sessionManager?.getSession()
        return session == null || session.isAdmin
    }

    private suspend fun createOpenDepartureForOrigin(
        originCountry: String,
        authorName: String,
        nowMs: Long,
        pushRemote: Boolean = true
    ): DepartureGroup? {
        val dao = departureGroupDao ?: return null
        val normOrigin = DepartureGroup.normalizeOrigin(originCountry)
        val today = DepartureGroup.todayIso(nowMs)
        val openTs = nowMs + 1L
        val newOpen = DepartureGroup(
            id = UUID.randomUUID().toString(),
            name = DepartureGroup.buildDepartureName(
                originCountry = normOrigin,
                startIso = today,
                endIso = "",
                isOpen = true
            ),
            originCountry = normOrigin,
            startDate = today,
            endDate = "",
            status = DepartureGroup.STATUS_OPEN,
            voucherIdsJson = "[]",
            trackingNumbersJson = "[]",
            createdBy = authorName.trim(),
            createdAt = openTs,
            updatedAt = openTs,
            closedAt = 0L,
            carrierName = ""
        )
        dao.upsertDeparture(newOpen)
        if (pushRemote) pushDepartureToServer(newOpen)
        return newOpen
    }

    private suspend fun ensureNewOpenDepartureAfterClose(
        closed: DepartureGroup,
        authorName: String,
        nowMs: Long
    ): DepartureGroup? {
        val dao = departureGroupDao ?: return null
        val hasAnotherOpen = dao.getAllDeparturesSnapshot().any {
            it.id != closed.id &&
                it.originCountry.equals(closed.originCountry, ignoreCase = true) &&
                it.isOpen
        }
        if (hasAnotherOpen) return null
        return createOpenDepartureForOrigin(
            originCountry = closed.originCountry,
            authorName = authorName,
            nowMs = nowMs,
            pushRemote = true
        )
    }

    suspend fun assignVouchersToDeparture(
        departureId: String,
        vouchers: List<Voucher>
    ): DepartureGroup? = withContext(Dispatchers.IO) {
        val dao = departureGroupDao ?: return@withContext null
        if (vouchers.isEmpty()) return@withContext dao.getDepartureById(departureId)
        val existing = dao.getDepartureById(departureId) ?: return@withContext null
        if (!canModifyDeparture(existing)) return@withContext null
        val compatible = vouchers.filter { existing.matchesOrigin(it) }
        if (compatible.isEmpty()) return@withContext existing

        val mergedIds = existing.parseVoucherIds() + compatible.map { it.id }
        val mergedTracks = existing.parseTrackingNumbers() + compatible.map { it.trackingNumber }
        val allVouchers = voucherDao.getVouchersSnapshot()
        val temp = existing.copy(
            voucherIdsJson = DeliveryGroup.serializeStringList(mergedIds),
            trackingNumbersJson = DeliveryGroup.serializeStringList(mergedTracks)
        )
        val matchedVouchers = temp.resolveVouchers(allVouchers)
        val effectiveStart = DepartureGroup.normalizeIsoDate(existing.startDate)
            .ifBlank { temp.earliestStartDate(matchedVouchers) }
        val newStatus = if (existing.isOpen) DepartureGroup.STATUS_OPEN else temp.resolveEffectiveStatus(matchedVouchers)
        val updated = temp.copy(
            startDate = effectiveStart,
            status = newStatus,
            name = DepartureGroup.buildDepartureName(existing.originCountry, effectiveStart, existing.endDate, existing.isOpen),
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertDeparture(updated)
        pushDepartureToServer(updated)
        updated
    }

    suspend fun removeVoucherFromDeparture(
        departureId: String,
        voucher: Voucher
    ): DepartureGroup? = withContext(Dispatchers.IO) {
        val dao = departureGroupDao ?: return@withContext null
        val existing = dao.getDepartureById(departureId) ?: return@withContext null
        if (!canModifyDeparture(existing)) return@withContext null
        val trackKey = Voucher.trackingMatchKey(voucher.trackingNumber)
        val remainingIds = existing.parseVoucherIds().filterNot { it == voucher.id }
        val remainingTracks = existing.parseTrackingNumbers().filterNot { Voucher.trackingMatchKey(it) == trackKey }
        val temp = existing.copy(
            voucherIdsJson = DeliveryGroup.serializeStringList(remainingIds),
            trackingNumbersJson = DeliveryGroup.serializeStringList(remainingTracks)
        )
        val matchedVouchers = temp.resolveVouchers(voucherDao.getVouchersSnapshot())
        val updated = temp.copy(
            status = if (existing.isOpen) DepartureGroup.STATUS_OPEN else temp.resolveEffectiveStatus(matchedVouchers),
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertDeparture(updated)
        pushDepartureToServer(updated)
        updated
    }

    /**
     * Met automatiquement à jour le statut des départs fermés :
     * - Conserve ANNULE et ARRIVE_AGENCE tant que tous les bons non annulés ne sont pas LIVRÉ
     * - Si tous les bons non annulés du départ (non vide) sont LIVRÉ -> statut LIVRE
     * - Sinon -> statut EN_TRANSIT
     */
    suspend fun refreshDepartureStatusesFromVouchers(pushRemote: Boolean = false) =
        withContext(Dispatchers.IO) {
            val dao = departureGroupDao ?: return@withContext
            val deps = dao.getAllDeparturesSnapshot()
            if (deps.isEmpty()) return@withContext
            val vouchers = voucherDao.getVouchersSnapshot()
            val now = System.currentTimeMillis()
            deps.forEach { dep ->
                if (dep.isOpen || dep.isCancelled) return@forEach
                val assigned = dep.resolveVouchers(vouchers)
                val targetStatus = dep.resolveEffectiveStatus(assigned)
                if (!dep.status.equals(targetStatus, ignoreCase = true)) {
                    val updated = dep.copy(status = targetStatus, updatedAt = now)
                    dao.upsertDeparture(updated)
                    if (pushRemote) pushDepartureToServer(updated)
                }
            }
        }

    suspend fun updateDepartureDates(
        departureId: String,
        startDate: String,
        endDate: String? = null
    ): DepartureGroup? = withContext(Dispatchers.IO) {
        val dao = departureGroupDao ?: return@withContext null
        val existing = dao.getDepartureById(departureId) ?: return@withContext null
        if (!canModifyDeparture(existing)) return@withContext null
        val isoRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")
        val cleanStart = startDate.trim().takeIf { it.matches(isoRegex) }
            ?: existing.startDate.ifBlank { DepartureGroup.todayIso() }
        val requestedEnd = endDate?.trim() ?: existing.endDate
        val cleanEnd = when {
            existing.isOpen && endDate == null -> ""
            requestedEnd.matches(isoRegex) -> if (requestedEnd < cleanStart) cleanStart else requestedEnd
            else -> ""
        }
        val effectiveOpen = if (existing.isOpen) true else false
        val newName = DepartureGroup.buildDepartureName(
            originCountry = existing.originCountry,
            startIso = cleanStart,
            endIso = cleanEnd,
            isOpen = effectiveOpen
        )
        val allVouchers = voucherDao.getVouchersSnapshot()
        val tempUpdated = existing.copy(
            startDate = cleanStart,
            endDate = if (effectiveOpen) "" else cleanEnd,
            name = newName,
            updatedAt = System.currentTimeMillis()
        )
        val matched = allVouchers.filter { v ->
            tempUpdated.matchesOrigin(v) && DepartureGroup.matchesDateWindow(tempUpdated, v.date)
        }
        val mergedIds = (tempUpdated.parseVoucherIds() + matched.map { it.id })
            .filter { it.isNotBlank() }.distinct()
        val mergedTracks = (tempUpdated.parseTrackingNumbers() + matched.map { it.trackingNumber })
            .filter { it.isNotBlank() }
            .distinctBy { it.trim().uppercase(Locale.ROOT) }
        val updated = tempUpdated.copy(
            voucherIdsJson = DeliveryGroup.serializeStringList(mergedIds),
            trackingNumbersJson = DeliveryGroup.serializeStringList(mergedTracks)
        )
        dao.upsertDeparture(updated)
        pushDepartureToServer(updated)
        updated
    }

    suspend fun updateDepartureStatus(
        departureId: String,
        newStatus: String,
        authorName: String
    ): ApiResponse<DepartureStatusUpdateResult> = withContext(Dispatchers.IO) {
        val dao = departureGroupDao
            ?: return@withContext ApiResponse.Error("NO_DB", "Base locale indisponible.")
        val existing = dao.getDepartureById(departureId)
            ?: return@withContext ApiResponse.Error("NOT_FOUND", "Départ introuvable.")
        if (!canModifyDeparture(existing)) {
            return@withContext ApiResponse.Error(
                code = "FORBIDDEN",
                message = "Ce départ est clôturé et verrouillé. Seul l'administrateur peut le modifier."
            )
        }
        val normalizedTarget = DepartureGroup.normalizeStatus(newStatus)
        val wasOpen = existing.isOpen
        val targetOpen = normalizedTarget == DepartureGroup.STATUS_OPEN
        val now = System.currentTimeMillis()
        val startIso = DepartureGroup.normalizeIsoDate(existing.startDate).ifBlank { DepartureGroup.todayIso(now) }
        val endIso = when {
            targetOpen -> ""
            existing.endDate.isNotBlank() -> {
                val normEnd = DepartureGroup.normalizeIsoDate(existing.endDate)
                if (normEnd.isNotBlank() && normEnd >= startIso) normEnd else DepartureGroup.todayIso(now).coerceAtLeast(startIso)
            }
            else -> DepartureGroup.todayIso(now).coerceAtLeast(startIso)
        }
        val updated = existing.copy(
            startDate = startIso,
            endDate = endIso,
            status = normalizedTarget,
            name = DepartureGroup.buildDepartureName(existing.originCountry, startIso, endIso, targetOpen),
            closedAt = if (targetOpen) 0L else (if (existing.closedAt > 0L) existing.closedAt else now),
            updatedAt = now
        )
        dao.upsertDeparture(updated)

        val targetVoucherStatus = when (normalizedTarget) {
            DepartureGroup.STATUS_IN_TRANSIT -> "EN_TRANSIT"
            DepartureGroup.STATUS_ARRIVED -> "ARRIVE_AGENCE"
            DepartureGroup.STATUS_DELIVERED -> "LIVRE"
            DepartureGroup.STATUS_CANCELLED -> "ANNULE"
            else -> null
        }

        val updatedVouchers = mutableListOf<Voucher>()
        if (targetVoucherStatus != null) {
            val allVouchers = voucherDao.getVouchersSnapshot()
            val assigned = updated.resolveVouchers(allVouchers)
            assigned.forEach { v ->
                val normCurrent = Voucher.normalizeStatus(v.status)
                val isCancelled = normCurrent == "ANNULE"
                if (targetVoucherStatus != "ANNULE" && isCancelled) return@forEach
                if (normCurrent == targetVoucherStatus) return@forEach

                val currentHistory = v.parseHistory().toMutableList()
                currentHistory.add(
                    AuditEntry(
                        timestamp = now,
                        authorName = authorName,
                        actionType = "DEPART_STATUT_UPDATE",
                        title = "Statut forcé depuis groupe départ",
                        motif = updated.name,
                        changes = "Statut (${v.status} -> $targetVoucherStatus)"
                    )
                )
                val updatedV = v.copy(
                    status = targetVoucherStatus,
                    historyJson = Voucher.serializeHistory(currentHistory),
                    updatedAt = now,
                    syncStatus = nextPendingSyncStatus(v),
                    pendingRequestId = UUID.randomUUID().toString(),
                    syncError = ""
                )
                voucherDao.updateVoucher(updatedV)
                updatedVouchers.add(updatedV)
            }
        }

        val session = sessionManager?.getSession()
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (session != null && url.isNotBlank()) {
            try {
                val res = apiClient.upsertDepartureWithMeta(
                    webAppUrl = url,
                    token = session.token,
                    departure = updated,
                    applyCarrierToVouchers = false,
                    updateStatsOverride = false,
                    applyStatusToVouchers = (targetVoucherStatus != null)
                )
                if (res is ApiResponse.Success) {
                    if (res.data.statusAppliedToVouchers || targetVoucherStatus == null) {
                        updatedVouchers.forEach { uv ->
                            if (uv.syncStatus == Voucher.SYNC_STATUS_PENDING_UPDATE) {
                                val nextVersion = if (res.data.statusAppliedToVouchers) uv.version + 1L else uv.version
                                voucherDao.updateVoucher(
                                    uv.copy(
                                        version = nextVersion,
                                        syncStatus = Voucher.SYNC_STATUS_SYNCED,
                                        pendingRequestId = "",
                                        syncError = ""
                                    )
                                )
                            }
                        }
                    } else {
                        // Repli compatible ancien script Code.gs : pousser chaque bon mis à jour directement vers BONS
                        updatedVouchers.forEach { uv ->
                            if (uv.syncStatus == Voucher.SYNC_STATUS_PENDING_UPDATE) {
                                try {
                                    val reqId = uv.pendingRequestId.ifBlank { UUID.randomUUID().toString() }
                                    val vRes = apiClient.updateVoucher(
                                        webAppUrl = url,
                                        token = session.token,
                                        requestId = reqId,
                                        originalTrackingNumber = uv.trackingNumber,
                                        expectedVersion = uv.version,
                                        changedFields = "Statut forcé depuis départ ${updated.name} -> $targetVoucherStatus",
                                        forceOverwrite = true,
                                        voucher = uv
                                    )
                                    if (vRes is ApiResponse.Success) {
                                        voucherDao.updateVoucher(
                                            vRes.data.copy(
                                                id = uv.id,
                                                bonReelPhotoUri = uv.bonReelPhotoUri,
                                                casePhotosJson = uv.casePhotosJson,
                                                historyJson = uv.historyJson,
                                                syncStatus = Voucher.SYNC_STATUS_SYNCED,
                                                pendingRequestId = "",
                                                syncError = ""
                                            )
                                        )
                                    }
                                } catch (_: Exception) {
                                    // Reste PENDING_UPDATE pour la prochaine synchronisation automatique
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Hors ligne : les bons restent en attente de synchro et seront envoyés automatiquement
            }
        }

        val autoOpened = if (normalizedTarget == DepartureGroup.STATUS_IN_TRANSIT || (wasOpen && !targetOpen)) {
            ensureNewOpenDepartureAfterClose(updated, authorName, now)
        } else {
            null
        }
        val countSuffix = if (updatedVouchers.isNotEmpty()) {
            " (${updatedVouchers.size} bon(s) mis à jour)"
        } else {
            ""
        }
        ApiResponse.Success(
            DepartureStatusUpdateResult(
                updatedDeparture = updated,
                autoOpenedDeparture = autoOpened,
                updatedVouchersCount = updatedVouchers.size
            ),
            "Statut mis à jour : ${DepartureGroup.statusLabel(normalizedTarget)}$countSuffix"
        )
    }

    suspend fun finalizeDepartureGroup(
        departureId: String,
        authorName: String,
        endDate: String = DepartureGroup.todayIso(),
        startDate: String? = null,
        carrierName: String = "",
        carrierTotalEur: Double = 0.0,
        carrierPaidEur: Double = 0.0
    ): FinalizeDepartureResult = withContext(Dispatchers.IO) {
        val dao = departureGroupDao ?: return@withContext FinalizeDepartureResult(null, 0, null, "Base locale indisponible.")
        val existing = dao.getDepartureById(departureId) ?: return@withContext FinalizeDepartureResult(null, 0, null, "Départ introuvable.")
        if (!canModifyDeparture(existing)) {
            return@withContext FinalizeDepartureResult(
                closedDeparture = null,
                updatedVouchersCount = 0,
                autoOpenedDeparture = null,
                errorMessage = "Ce départ est clôturé et verrouillé. Seul l'administrateur peut le modifier."
            )
        }
        val wasOpen = existing.isOpen
        val now = System.currentTimeMillis()
        val isoRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")
        val allVouchers = voucherDao.getVouchersSnapshot()
        val assigned = existing.resolveVouchers(allVouchers)
        val cleanCarrier = carrierName.trim().replace(Regex("\\s+"), " ")
        val safeTotal = Voucher.roundCurrency(carrierTotalEur.coerceAtLeast(0.0))
        val safePaid = Voucher.roundCurrency(carrierPaidEur.coerceAtLeast(0.0))
        val startIso = when {
            !startDate.isNullOrBlank() && startDate.trim().matches(isoRegex) -> startDate.trim()
            existing.startDate.matches(isoRegex) -> existing.startDate
            else -> existing.earliestStartDate(assigned)
        }
        val rawEnd = endDate.trim().takeIf { it.matches(isoRegex) } ?: DepartureGroup.todayIso(now)
        val endIso = if (rawEnd < startIso) startIso else rawEnd
        val finalName = DepartureGroup.buildDepartureName(
            originCountry = existing.originCountry,
            startIso = startIso,
            endIso = endIso,
            isOpen = false
        )
        val nonCancelled = assigned.filter { Voucher.normalizeStatus(it.status) != "ANNULE" }
        val allDelivered = nonCancelled.isNotEmpty() && nonCancelled.all { Voucher.normalizeStatus(it.status) == "LIVRE" }
        val closed = existing.copy(
            startDate = startIso,
            endDate = endIso,
            name = finalName,
            status = if (allDelivered) DepartureGroup.STATUS_DELIVERED else DepartureGroup.STATUS_IN_TRANSIT,
            closedAt = now,
            updatedAt = now,
            carrierName = cleanCarrier,
            carrierTotalEur = safeTotal,
            carrierPaidEur = safePaid
        )
        dao.upsertDeparture(closed)
        if (cleanCarrier.isNotBlank()) {
            saveCarrierIfNeeded(cleanCarrier, "", pushRemote = false)
        }

        // Répartir le prix transporteur convenu sur les bons non annulés du départ
        val costMapEur = if (cleanCarrier.isNotBlank() && safeTotal > 0.0) {
            DepartureGroup.distributeCarrierCost(assigned, safeTotal)
        } else {
            emptyMap()
        }

        val updatedVouchers = mutableListOf<Voucher>()
        assigned.forEach { v ->
            val normStatus = Voucher.normalizeStatus(v.status)
            if (normStatus == "ANNULE") return@forEach
            val shouldTransition = normStatus != "LIVRE" && normStatus != "EN_TRANSIT"
            val newStatus = if (shouldTransition) "EN_TRANSIT" else normStatus
            val newIsExternal = if (cleanCarrier.isNotBlank()) true else v.isExternalTransport
            val newCarrier = if (cleanCarrier.isNotBlank()) cleanCarrier else v.externalCarrierName
            val distributedEur = costMapEur[v.id]
            val computedExtCost = when {
                cleanCarrier.isBlank() -> v.externalCost
                distributedEur != null -> {
                    if (v.isLegacyDh) Voucher.roundCurrency(distributedEur * Voucher.DH_PER_EURO) else distributedEur
                }
                else -> v.externalCost
            }
            val carrierChanged = cleanCarrier.isNotBlank() && (
                !v.isExternalTransport ||
                    !v.externalCarrierName.trim().equals(cleanCarrier, ignoreCase = true) ||
                    kotlin.math.abs(computedExtCost - v.externalCost) > 0.009
                )

            if (!shouldTransition && !carrierChanged) return@forEach

            val changeParts = mutableListOf<String>()
            if (shouldTransition) {
                changeParts.add("Statut (${v.status} -> EN_TRANSIT)")
            }
            if (carrierChanged) {
                changeParts.add("Transporteur externe -> $cleanCarrier")
            }
            val changedLabel = changeParts.joinToString(", ")

            val currentHistory = v.parseHistory().toMutableList()
            currentHistory.add(
                AuditEntry(
                    timestamp = now,
                    authorName = authorName,
                    actionType = "DEPART_TRANSIT",
                    title = if (shouldTransition) "Départ chargé / En transit" else "Transporteur départ assigné",
                    motif = finalName,
                    changes = changedLabel
                )
            )
            val updated = v.copy(
                status = newStatus,
                isExternalTransport = newIsExternal,
                externalCarrierName = newCarrier,
                externalCost = computedExtCost,
                historyJson = Voucher.serializeHistory(currentHistory),
                updatedAt = now,
                syncStatus = nextPendingSyncStatus(v),
                pendingRequestId = UUID.randomUUID().toString(),
                syncError = ""
            )
            voucherDao.updateVoucher(updated)
            updatedVouchers.add(updated)
        }

        // Un seul appel serveur groupé : met à jour DEPARTS + tous les bons du départ dans BONS + TRANSPORTEURS
        val session = sessionManager?.getSession()
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (session != null && url.isNotBlank()) {
            try {
                val res = apiClient.upsertDeparture(
                    webAppUrl = url,
                    token = session.token,
                    departure = closed,
                    applyCarrierToVouchers = true
                )
                if (res is ApiResponse.Success) {
                    updatedVouchers.forEach { uv ->
                        if (uv.syncStatus == Voucher.SYNC_STATUS_PENDING_UPDATE) {
                            voucherDao.updateVoucher(
                                uv.copy(
                                    version = uv.version + 1L,
                                    syncStatus = Voucher.SYNC_STATUS_SYNCED,
                                    pendingRequestId = "",
                                    syncError = ""
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                // Hors ligne : les bons restent en attente de synchro et seront envoyés automatiquement
            }
        }
        refreshDepartureStatusesFromVouchers(pushRemote = false)
        // Automatisation : dès la clôture / mise en transit d'un départ, ouvrir un nouveau départ à la date du jour si aucun n'est ouvert
        val autoOpened = if (wasOpen || closed.status == DepartureGroup.STATUS_IN_TRANSIT) {
            ensureNewOpenDepartureAfterClose(closed, authorName, now)
        } else {
            null
        }
        FinalizeDepartureResult(
            closedDeparture = closed,
            updatedVouchersCount = updatedVouchers.size,
            autoOpenedDeparture = autoOpened
        )
    }

    suspend fun reopenDepartureGroup(departureId: String): DepartureGroup? =
        withContext(Dispatchers.IO) {
            val dao = departureGroupDao ?: return@withContext null
            val existing = dao.getDepartureById(departureId) ?: return@withContext null
            if (!canModifyDeparture(existing)) return@withContext null
            val reopened = existing.copy(
                endDate = "",
                status = DepartureGroup.STATUS_OPEN,
                name = DepartureGroup.buildDepartureName(
                    originCountry = existing.originCountry,
                    startIso = existing.startDate,
                    endIso = "",
                    isOpen = true
                ),
                closedAt = 0L,
                updatedAt = System.currentTimeMillis()
            )
            dao.upsertDeparture(reopened)
            pushDepartureToServer(reopened)
            reopened
        }

    suspend fun deleteDepartureGroup(departureId: String): Boolean = withContext(Dispatchers.IO) {
        val dao = departureGroupDao ?: return@withContext false
        val existing = dao.getDepartureById(departureId) ?: return@withContext false
        if (!canModifyDeparture(existing)) return@withContext false
        dao.deleteDepartureById(departureId)
        val session = sessionManager?.getSession() ?: return@withContext true
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (url.isNotBlank()) {
            try {
                apiClient.deleteDeparture(url, session.token, departureId)
            } catch (_: Exception) {
                // Best-effort remote delete
            }
        }
        true
    }

    private suspend fun pushDepartureToServer(group: DepartureGroup) {
        val session = sessionManager?.getSession() ?: return
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (url.isBlank()) return
        try {
            apiClient.upsertDeparture(url, session.token, group)
        } catch (_: Exception) {
            // Offline-safe
        }
    }

    suspend fun updateDepartureStatsOverride(
        departureId: String,
        overrideStats: DepartureStats?,
        carrierName: String,
        carrierTotalEur: Double,
        carrierPaidEur: Double
    ): ApiResponse<DepartureGroup> = withContext(Dispatchers.IO) {
        val session = sessionManager?.getSession()
        if (session?.isAdmin != true) {
            return@withContext ApiResponse.Error(
                code = "FORBIDDEN",
                message = "Modification des chiffres réservée à l'administrateur."
            )
        }
        val dao = departureGroupDao
            ?: return@withContext ApiResponse.Error("NO_DB", "Base locale indisponible.")
        val existing = dao.getDepartureById(departureId)
            ?: return@withContext ApiResponse.Error("NOT_FOUND", "Départ introuvable.")
        val cleanCarrier = carrierName.trim().replace(Regex("\\s+"), " ")
        val safeTotal = Voucher.roundCurrency(carrierTotalEur.coerceAtLeast(0.0))
        val safePaid = Voucher.roundCurrency(carrierPaidEur.coerceAtLeast(0.0))
        val now = System.currentTimeMillis()
        val updated = if (overrideStats != null) {
            existing.copy(
                carrierName = cleanCarrier,
                carrierTotalEur = safeTotal,
                carrierPaidEur = safePaid,
                hasStatsOverride = true,
                overrideVoucherCount = overrideStats.voucherCount.coerceAtLeast(0),
                overrideTotalPackages = overrideStats.totalPackages.coerceAtLeast(0),
                overrideTotalWeightKg = overrideStats.totalWeightKg.coerceAtLeast(0.0),
                overrideRevenueEur = Voucher.roundCurrency(overrideStats.totalRevenueEur),
                overrideCollectedEur = Voucher.roundCurrency(overrideStats.totalCollectedEur),
                overrideRemainingEur = Voucher.roundCurrency(overrideStats.totalRemainingEur),
                overrideExternalCostEur = Voucher.roundCurrency(overrideStats.totalExternalCostEur),
                overrideNetMarginEur = Voucher.roundCurrency(overrideStats.netMarginEur),
                updatedAt = now
            )
        } else {
            existing.copy(
                carrierName = cleanCarrier,
                carrierTotalEur = safeTotal,
                carrierPaidEur = safePaid,
                hasStatsOverride = false,
                overrideVoucherCount = 0,
                overrideTotalPackages = 0,
                overrideTotalWeightKg = 0.0,
                overrideRevenueEur = 0.0,
                overrideCollectedEur = 0.0,
                overrideRemainingEur = 0.0,
                overrideExternalCostEur = 0.0,
                overrideNetMarginEur = 0.0,
                updatedAt = now
            )
        }
        dao.upsertDeparture(updated)
        if (cleanCarrier.isNotBlank()) {
            saveCarrierIfNeeded(cleanCarrier, "", pushRemote = false)
        }
        val url = (agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl ?: "").trim()
        if (url.isBlank()) {
            return@withContext ApiResponse.Success(updated, "Chiffres enregistrés localement.")
        }
        when (
            val res = apiClient.upsertDeparture(
                webAppUrl = url,
                token = session.token,
                departure = updated,
                applyCarrierToVouchers = false,
                updateStatsOverride = true
            )
        ) {
            is ApiResponse.Success -> {
                val synced = res.data
                dao.upsertDeparture(synced)
                ApiResponse.Success(synced, "Chiffres mis à jour sur Google Sheets.")
            }
            is ApiResponse.Error -> res
        }
    }

    private suspend fun applyServerDepartures(serverDepartures: List<DepartureGroup>): Boolean {
        val dao = departureGroupDao ?: return false
        val normalized = serverDepartures.map { srv ->
            val startIso = DepartureGroup.normalizeIsoDate(srv.startDate)
                .ifBlank { DepartureGroup.todayIso() }
            val endIso = if (srv.isOpen) "" else DepartureGroup.normalizeIsoDate(srv.endDate)
            srv.copy(
                startDate = startIso,
                endDate = endIso,
                name = DepartureGroup.buildDepartureName(
                    originCountry = srv.originCountry,
                    startIso = startIso,
                    endIso = endIso,
                    isOpen = srv.isOpen
                )
            )
        }
        val serverIds = normalized.map { it.id }.toSet()
        val localAll = dao.getAllDeparturesSnapshot()
        for (local in localAll) {
            if (!serverIds.contains(local.id)) {
                dao.deleteDepartureById(local.id)
            }
        }
        if (normalized.isNotEmpty()) {
            dao.upsertAll(normalized)
        }
        return true
    }

    internal suspend fun syncDeparturesFromServerInternal(url: String, token: String): Boolean {
        departureGroupDao ?: return false
        return try {
            val res = apiClient.listDepartures(url, token)
            if (res is ApiResponse.Success) {
                applyServerDepartures(res.data)
            } else {
                false
            }
        } catch (_: Exception) {
            // Graceful fallback when running against older Code.gs
            false
        }
    }

    // ---------- v2.12.12 : Transferts Externes Nationaux (2ème étape depuis le siège) ----------

    fun observeNationalTransfers(): Flow<List<NationalTransfer>> {
        val dao = nationalTransferDao ?: return flowOf(emptyList())
        return dao.observeAllTransfers()
    }

    fun canModifyTransfer(transfer: NationalTransfer): Boolean {
        val session = sessionManager?.getSession() ?: return false
        return session.isAdmin || !transfer.isLockedForNonAdmin
    }

    data class TransferSaveResult(
        val transfer: NationalTransfer? = null,
        val updatedVouchersCount: Int = 0,
        val message: String = "",
        val isError: Boolean = false
    )

    suspend fun saveOrValidateNationalTransfer(
        existingId: String? = null,
        carrierName: String,
        destinationCity: String,
        transferDate: String,
        totalCostEur: Double,
        selectedVouchers: List<Voucher>,
        notes: String = "",
        validate: Boolean = false
    ): TransferSaveResult = withContext(Dispatchers.IO) {
        val dao = nationalTransferDao
            ?: return@withContext TransferSaveResult(message = "Base locale indisponible.", isError = true)
        val session = sessionManager?.getSession()
            ?: return@withContext TransferSaveResult(message = "Session expirée.", isError = true)

        val cleanCarrier = carrierName.trim()
        val cleanDest = destinationCity.trim()
        if (cleanCarrier.isBlank()) {
            return@withContext TransferSaveResult(message = "Veuillez saisir le nom du transporteur national.", isError = true)
        }
        if (selectedVouchers.isEmpty()) {
            return@withContext TransferSaveResult(message = "Veuillez sélectionner au moins un bon.", isError = true)
        }

        val allExisting = dao.getAllTransfersSnapshot()
        val existing = existingId?.let { id -> allExisting.firstOrNull { it.id == id } }
        if (existing != null && existing.isLockedForNonAdmin && !session.isAdmin) {
            return@withContext TransferSaveResult(
                message = "Ce transfert est validé et verrouillé. Seul l'administrateur peut le modifier.",
                isError = true
            )
        }

        val now = System.currentTimeMillis()
        val cleanDate = DepartureGroup.normalizeIsoDate(transferDate).ifBlank { NationalTransfer.todayIso() }
        val safeCost = Voucher.roundCurrency(totalCostEur.coerceAtLeast(0.0))
        val (count, colis, weight) = NationalTransfer.computeTotals(selectedVouchers)
        val normalizedTrackings = selectedVouchers.map { Voucher.normalizeTrackingNumber(it.trackingNumber) }.distinct().sorted()
        val voucherIds = selectedVouchers.map { it.id }.distinct()
        val isAlreadyLocked = existing != null && existing.isLockedForNonAdmin
        val targetStatus = when {
            validate -> if (existing?.isArchived == true) NationalTransfer.STATUS_ARCHIVED else NationalTransfer.STATUS_VALIDATED
            isAlreadyLocked -> existing!!.normalizedStatus
            else -> NationalTransfer.STATUS_DRAFT
        }
        val transferCode = when {
            !existing?.transferCode.isNullOrBlank() -> existing!!.transferCode
            targetStatus != NationalTransfer.STATUS_DRAFT -> NationalTransfer.formatTransferCode(
                NationalTransfer.nextTransferSequence(allExisting)
            )
            else -> ""
        }

        val savedTransfer = NationalTransfer(
            id = existing?.id ?: UUID.randomUUID().toString(),
            transferCode = transferCode,
            carrierName = cleanCarrier,
            destinationCity = cleanDest,
            transferDate = cleanDate,
            status = targetStatus,
            totalCostEur = safeCost,
            voucherCount = count,
            totalColis = colis,
            totalWeightKg = weight,
            voucherIdsJson = DeliveryGroup.serializeStringList(voucherIds),
            trackingNumbersJson = DeliveryGroup.serializeStringList(normalizedTrackings),
            notes = notes.trim(),
            createdByUserId = existing?.createdByUserId?.ifBlank { session.userId } ?: session.userId,
            createdByName = existing?.createdByName?.ifBlank { session.name.ifBlank { session.username } }
                ?: session.name.ifBlank { session.username },
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            validatedAt = if (targetStatus != NationalTransfer.STATUS_DRAFT) {
                if ((existing?.validatedAt ?: 0L) > 0L) existing!!.validatedAt else now
            } else 0L
        )

        dao.upsert(savedTransfer)
        saveCarrierIfNeeded(cleanCarrier, "")

        var updatedCount = 0
        val originalSelectedById = selectedVouchers.associateBy { it.id }
        val originalRemovedVouchers = mutableListOf<Voucher>()
        val modifiedLocalVouchers = mutableListOf<Voucher>()
        if (targetStatus != NationalTransfer.STATUS_DRAFT) {
            val shares = NationalTransfer.distributeCost(selectedVouchers, safeCost)
            for (voucher in selectedVouchers) {
                val share = shares[voucher.id] ?: 0.0
                val destForVoucher = cleanDest.ifBlank { voucher.destinationCity }
                val updatedVoucher = voucher.copy(
                    nationalTransferId = transferCode,
                    nationalCarrierName = cleanCarrier,
                    nationalDestinationCity = destForVoucher,
                    nationalTransferCost = share,
                    updatedAt = now,
                    syncStatus = nextPendingSyncStatus(voucher),
                    pendingRequestId = UUID.randomUUID().toString(),
                    syncError = ""
                )
                voucherDao.updateVoucher(updatedVoucher)
                modifiedLocalVouchers.add(updatedVoucher)
                updatedCount++
            }
            // Nettoyer les bons retirés d'un transfert modifié par l'Admin
            if (existing != null && transferCode.isNotBlank()) {
                val selectedIds = voucherIds.toSet()
                val previouslyLinked = voucherDao.getVouchersSnapshot()
                    .filter { it.nationalTransferId.equals(transferCode, ignoreCase = true) && it.id !in selectedIds }
                for (removed in previouslyLinked) {
                    originalRemovedVouchers.add(removed)
                    val cleared = removed.copy(
                        nationalTransferId = "",
                        nationalCarrierName = "",
                        nationalDestinationCity = "",
                        nationalTransferCost = 0.0,
                        updatedAt = now,
                        syncStatus = nextPendingSyncStatus(removed),
                        pendingRequestId = UUID.randomUUID().toString(),
                        syncError = ""
                    )
                    voucherDao.updateVoucher(cleared)
                    modifiedLocalVouchers.add(cleared)
                }
            }
        }

        // Synchronisation distante avec Google Sheets (onglet TRANSFERTS + propagation BONS)
        var finalTransfer = savedTransfer
        val url = agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl?.trim().orEmpty()
        if (url.isNotBlank() && session.token.isNotBlank()) {
            when (val remoteRes = apiClient.upsertTransfer(
                webAppUrl = url,
                token = session.token,
                transfer = savedTransfer,
                propagateToVouchers = targetStatus != NationalTransfer.STATUS_DRAFT
            )) {
                is ApiResponse.Success -> {
                    finalTransfer = remoteRes.data
                    if (finalTransfer.id == savedTransfer.id) {
                        dao.upsert(finalTransfer)
                    }
                    // Aligner le code officiel attribué par le serveur sur les bons locaux si différent et marquer SYNCED
                    val serverCode = finalTransfer.transferCode.ifBlank { transferCode }
                    val currentById = voucherDao.getVouchersSnapshot().associateBy { it.id }
                    for (mod in modifiedLocalVouchers) {
                        val cur = currentById[mod.id] ?: continue
                        val updatedCode = if (cur.id in originalSelectedById && targetStatus != NationalTransfer.STATUS_DRAFT) serverCode else cur.nationalTransferId
                        voucherDao.updateVoucher(
                            cur.copy(
                                nationalTransferId = updatedCode,
                                version = if (targetStatus != NationalTransfer.STATUS_DRAFT) cur.version + 1L else cur.version,
                                syncStatus = Voucher.SYNC_STATUS_SYNCED,
                                pendingRequestId = "",
                                syncError = ""
                            )
                        )
                    }
                }
                is ApiResponse.Error -> {
                    if (remoteRes.code == "FORBIDDEN") {
                        // Rollback local transfer and vouchers so unauthorized edits don't linger
                        if (existing != null) dao.upsert(existing) else dao.deleteById(savedTransfer.id)
                        originalSelectedById.values.forEach { voucherDao.updateVoucher(it) }
                        originalRemovedVouchers.forEach { voucherDao.updateVoucher(it) }
                        return@withContext TransferSaveResult(
                            transfer = existing,
                            message = remoteRes.message,
                            isError = true
                        )
                    }
                }
            }
        }

        val label = when {
            finalTransfer.isValidated -> "Transfert validé : ${finalTransfer.transferCode} ($updatedCount bon(s), $colis colis)"
            finalTransfer.isArchived -> "Transfert archivé : ${finalTransfer.transferCode}"
            else -> "Brouillon enregistré ($count bon(s), $colis colis)"
        }
        TransferSaveResult(transfer = finalTransfer, updatedVouchersCount = updatedCount, message = label)
    }

    suspend fun archiveNationalTransfer(transferId: String): TransferSaveResult = withContext(Dispatchers.IO) {
        val dao = nationalTransferDao
            ?: return@withContext TransferSaveResult(message = "Base locale indisponible.", isError = true)
        val session = sessionManager?.getSession()
            ?: return@withContext TransferSaveResult(message = "Session expirée.", isError = true)
        val existing = dao.getById(transferId)
            ?: return@withContext TransferSaveResult(message = "Transfert introuvable.", isError = true)
        if (!session.isAdmin) {
            return@withContext TransferSaveResult(
                message = "Seul l'administrateur peut archiver/modifier un transfert validé.",
                isError = true
            )
        }
        val archived = existing.copy(
            status = NationalTransfer.STATUS_ARCHIVED,
            transferCode = existing.transferCode.ifBlank {
                NationalTransfer.formatTransferCode(NationalTransfer.nextTransferSequence(dao.getAllTransfersSnapshot()))
            },
            updatedAt = System.currentTimeMillis(),
            validatedAt = if (existing.validatedAt > 0L) existing.validatedAt else System.currentTimeMillis()
        )
        dao.upsert(archived)
        val url = agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl?.trim().orEmpty()
        if (url.isNotBlank() && session.token.isNotBlank()) {
            val res = apiClient.upsertTransfer(url, session.token, archived, propagateToVouchers = false)
            if (res is ApiResponse.Success) dao.upsert(res.data)
        }
        TransferSaveResult(transfer = archived, message = "Transfert ${archived.transferCode} archivé.")
    }

    suspend fun deleteNationalTransfer(transferId: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val dao = nationalTransferDao ?: return@withContext false to "Base locale indisponible."
        val session = sessionManager?.getSession() ?: return@withContext false to "Session expirée."
        val existing = dao.getById(transferId) ?: return@withContext false to "Transfert introuvable."
        if (existing.isLockedForNonAdmin && !session.isAdmin) {
            return@withContext false to "Ce transfert est validé et verrouillé. Seul l'administrateur peut le supprimer."
        }
        dao.deleteById(transferId)
        if (existing.transferCode.isNotBlank()) {
            val now = System.currentTimeMillis()
            val linked = voucherDao.getVouchersSnapshot()
                .filter { it.nationalTransferId.equals(existing.transferCode, ignoreCase = true) }
            for (v in linked) {
                voucherDao.updateVoucher(
                    v.copy(
                        nationalTransferId = "",
                        nationalCarrierName = "",
                        nationalDestinationCity = "",
                        nationalTransferCost = 0.0,
                        updatedAt = now
                    )
                )
            }
        }
        val url = agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl?.trim().orEmpty()
        if (url.isNotBlank() && session.token.isNotBlank()) {
            apiClient.deleteTransfer(url, session.token, transferId)
        }
        true to "Transfert supprimé (les bons restent intacts)."
    }

    suspend fun assignNationalTransferToVoucher(
        voucher: Voucher,
        carrierName: String,
        destinationCity: String,
        transferCostEur: Double,
        transferDate: String = NationalTransfer.todayIso(),
        notes: String = ""
    ): TransferSaveResult = withContext(Dispatchers.IO) {
        val dao = nationalTransferDao
            ?: return@withContext TransferSaveResult(message = "Base locale indisponible.", isError = true)
        val session = sessionManager?.getSession()
            ?: return@withContext TransferSaveResult(message = "Session expirée.", isError = true)
        val cleanCarrier = carrierName.trim()
        val cleanDest = destinationCity.trim().ifBlank { voucher.destinationCity }
        if (cleanCarrier.isBlank()) {
            return@withContext TransferSaveResult(message = "Veuillez indiquer le transporteur national.", isError = true)
        }
        if (voucher.nationalTransferId.isNotBlank() && !session.isAdmin) {
            return@withContext TransferSaveResult(
                message = "Transfert national déjà validé (${voucher.nationalTransferId}). Seul l'administrateur peut le modifier.",
                isError = true
            )
        }

        val now = System.currentTimeMillis()
        val safeCost = Voucher.roundCurrency(transferCostEur.coerceAtLeast(0.0))
        val cleanDate = DepartureGroup.normalizeIsoDate(transferDate).ifBlank { NationalTransfer.todayIso() }
        val allExisting = dao.getAllTransfersSnapshot()
        val existingForVoucher = voucher.nationalTransferId.takeIf { it.isNotBlank() }?.let { code ->
            allExisting.firstOrNull { it.transferCode.equals(code, ignoreCase = true) }
        }
        val transferCode = voucher.nationalTransferId.ifBlank {
            NationalTransfer.formatTransferCode(NationalTransfer.nextTransferSequence(allExisting))
        }
        val trf = NationalTransfer(
            id = existingForVoucher?.id ?: UUID.randomUUID().toString(),
            transferCode = transferCode,
            carrierName = cleanCarrier,
            destinationCity = cleanDest,
            transferDate = cleanDate,
            status = existingForVoucher?.normalizedStatus?.takeIf { it != NationalTransfer.STATUS_DRAFT }
                ?: NationalTransfer.STATUS_VALIDATED,
            totalCostEur = safeCost,
            voucherCount = 1,
            totalColis = voucher.totalColis,
            totalWeightKg = voucher.totalWeightKg,
            voucherIdsJson = DeliveryGroup.serializeStringList(listOf(voucher.id)),
            trackingNumbersJson = DeliveryGroup.serializeStringList(listOf(Voucher.normalizeTrackingNumber(voucher.trackingNumber))),
            notes = notes.trim(),
            createdByUserId = existingForVoucher?.createdByUserId?.ifBlank { session.userId } ?: session.userId,
            createdByName = existingForVoucher?.createdByName?.ifBlank { session.name.ifBlank { session.username } }
                ?: session.name.ifBlank { session.username },
            createdAt = existingForVoucher?.createdAt ?: now,
            updatedAt = now,
            validatedAt = existingForVoucher?.validatedAt?.takeIf { it > 0L } ?: now
        )

        dao.upsert(trf)
        saveCarrierIfNeeded(cleanCarrier, "")
        // Mettre à jour UNIQUEMENT les 4 champs Étape 2 (Étape 1 internationale reste intacte) et marquer en attente de synchro
        val updatedLocalVoucher = voucher.copy(
            nationalTransferId = transferCode,
            nationalCarrierName = cleanCarrier,
            nationalDestinationCity = cleanDest,
            nationalTransferCost = safeCost,
            updatedAt = now,
            syncStatus = nextPendingSyncStatus(voucher),
            pendingRequestId = UUID.randomUUID().toString(),
            syncError = ""
        )
        voucherDao.updateVoucher(updatedLocalVoucher)

        var finalTransfer = trf
        val url = agencyConfigDao.getConfigSnapshot()?.googleSheetsUrl?.trim().orEmpty()
        if (url.isNotBlank() && session.token.isNotBlank()) {
            when (val res = apiClient.assignNationalTransferToVoucher(
                webAppUrl = url,
                token = session.token,
                trackingNumber = voucher.trackingNumber,
                carrierName = cleanCarrier,
                destinationCity = cleanDest,
                transferCostEur = safeCost,
                transferDate = cleanDate,
                notes = notes.trim(),
                existingTransferId = trf.id
            )) {
                is ApiResponse.Success -> {
                    val (remoteVoucher, remoteTransfer) = res.data
                    if (remoteTransfer != null) {
                        finalTransfer = remoteTransfer
                        dao.upsert(remoteTransfer)
                    }
                    if (remoteVoucher != null) {
                        val (mergedBon, mergedCase) = mergePhotoFields(voucher, remoteVoucher)
                        val merged = remoteVoucher.copy(
                            id = voucher.id,
                            historyJson = voucher.historyJson,
                            bonReelPhotoUri = mergedBon,
                            casePhotosJson = mergedCase,
                            syncStatus = Voucher.SYNC_STATUS_SYNCED,
                            pendingRequestId = "",
                            syncError = ""
                        )
                        voucherDao.updateVoucher(merged)
                    } else {
                        voucherDao.updateVoucher(
                            updatedLocalVoucher.copy(
                                version = updatedLocalVoucher.version + 1L,
                                syncStatus = Voucher.SYNC_STATUS_SYNCED,
                                pendingRequestId = "",
                                syncError = ""
                            )
                        )
                    }
                }
                is ApiResponse.Error -> {
                    if (res.code == "FORBIDDEN") {
                        // Rollback local transfer and voucher
                        if (existingForVoucher != null) dao.upsert(existingForVoucher) else dao.deleteById(trf.id)
                        voucherDao.updateVoucher(voucher)
                        return@withContext TransferSaveResult(message = res.message, isError = true)
                    }
                }
            }
        }

        TransferSaveResult(
            transfer = finalTransfer,
            updatedVouchersCount = 1,
            message = "Transport externe national ajouté (${finalTransfer.transferCode} • $cleanCarrier)."
        )
    }

    private suspend fun applyServerTransfers(serverTransfers: List<NationalTransfer>): Boolean {
        val dao = nationalTransferDao ?: return false
        val normalized = serverTransfers.map { srv ->
            srv.copy(
                transferCode = NationalTransfer.normalizeTransferCode(srv.transferCode),
                trackingNumbersJson = Voucher.normalizeTrackingListJson(srv.trackingNumbersJson),
                transferDate = DepartureGroup.normalizeIsoDate(srv.transferDate).ifBlank { NationalTransfer.todayIso() }
            )
        }
        val serverIds = normalized.map { it.id }.toSet()
        val localAll = dao.getAllTransfersSnapshot()
        for (local in localAll) {
            if (!serverIds.contains(local.id)) {
                dao.deleteById(local.id)
            }
        }
        if (normalized.isNotEmpty()) {
            dao.upsertAll(normalized)
        }
        return true
    }

    internal suspend fun syncTransfersFromServerInternal(url: String, token: String): Boolean {
        nationalTransferDao ?: return false
        return try {
            val res = apiClient.listTransfers(url, token)
            if (res is ApiResponse.Success) {
                applyServerTransfers(res.data)
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
