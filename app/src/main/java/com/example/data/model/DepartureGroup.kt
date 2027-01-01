package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Groupe de départ regroupant automatiquement les bons par pays d'origine (Maroc ou France)
 * et par plage de dates (début = création du premier bon / ouverture, fin = passage en Chargé / En transit).
 */
@Entity(tableName = "departure_groups")
data class DepartureGroup(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val originCountry: String = ORIGIN_MAROC, // 'MAROC' | 'FRANCE'
    val startDate: String = todayIso(),       // yyyy-MM-dd
    val endDate: String = "",                 // yyyy-MM-dd (renseigné au passage Chargé / En transit)
    val status: String = STATUS_OPEN,         // 'OUVERT' | 'EN_TRANSIT' | 'ARRIVE_AGENCE' | 'LIVRE' | 'ANNULE'
    val voucherIdsJson: String = "[]",
    val trackingNumbersJson: String = "[]",
    val createdBy: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val closedAt: Long = 0L,
    val carrierName: String = "",
    val carrierTotalEur: Double = 0.0,
    val carrierPaidEur: Double = 0.0,
    val hasStatsOverride: Boolean = false,
    val overrideVoucherCount: Int = 0,
    val overrideTotalPackages: Int = 0,
    val overrideTotalWeightKg: Double = 0.0,
    val overrideRevenueEur: Double = 0.0,
    val overrideCollectedEur: Double = 0.0,
    val overrideRemainingEur: Double = 0.0,
    val overrideExternalCostEur: Double = 0.0,
    val overrideNetMarginEur: Double = 0.0
) {
    val carrierRemainingEur: Double
        get() = Voucher.roundCurrency((carrierTotalEur - carrierPaidEur).coerceAtLeast(0.0))

    val hasCarrierPaymentInfo: Boolean
        get() = carrierTotalEur > 0.0 || carrierPaidEur > 0.0

    fun applyStatsOverride(computed: DepartureStats): DepartureStats {
        if (!hasStatsOverride) return computed
        return computed.copy(
            voucherCount = overrideVoucherCount.coerceAtLeast(0),
            totalPackages = overrideTotalPackages.coerceAtLeast(0),
            totalWeightKg = overrideTotalWeightKg.coerceAtLeast(0.0),
            totalRevenueEur = Voucher.roundCurrency(overrideRevenueEur),
            totalCollectedEur = Voucher.roundCurrency(overrideCollectedEur),
            totalRemainingEur = Voucher.roundCurrency(overrideRemainingEur),
            totalExternalCostEur = Voucher.roundCurrency(overrideExternalCostEur),
            netMarginEur = Voucher.roundCurrency(overrideNetMarginEur)
        )
    }

    val isOpen: Boolean
        get() = status.equals(STATUS_OPEN, ignoreCase = true)

    val isClosed: Boolean
        get() = !isOpen

    val isLockedForNonAdmin: Boolean
        get() = !isOpen

    val isArrived: Boolean
        get() = status.equals(STATUS_ARRIVED, ignoreCase = true)

    val isDelivered: Boolean
        get() = status.equals(STATUS_DELIVERED, ignoreCase = true)

    val isCancelled: Boolean
        get() = status.equals(STATUS_CANCELLED, ignoreCase = true)

    fun resolveEffectiveStatus(assignedVouchers: List<Voucher>): String {
        val norm = normalizeStatus(status)
        if (norm == STATUS_OPEN) return STATUS_OPEN
        if (norm == STATUS_CANCELLED) return STATUS_CANCELLED
        val nonCancelled = assignedVouchers.filter { Voucher.normalizeStatus(it.status) != "ANNULE" }
        if (nonCancelled.isNotEmpty() && nonCancelled.all { Voucher.normalizeStatus(it.status) == "LIVRE" }) {
            return STATUS_DELIVERED
        }
        if (norm == STATUS_ARRIVED) return STATUS_ARRIVED
        if (norm == STATUS_DELIVERED) return STATUS_DELIVERED
        return STATUS_IN_TRANSIT
    }

    val isMaroc: Boolean
        get() = originCountry.equals(ORIGIN_MAROC, ignoreCase = true)

    val isFrance: Boolean
        get() = originCountry.equals(ORIGIN_FRANCE, ignoreCase = true)

    val originLabel: String
        get() = if (isFrance) "France" else "Maroc"

    fun parseVoucherIds(): List<String> = DeliveryGroup.parseStringList(voucherIdsJson)

    fun parseTrackingNumbers(): List<String> = DeliveryGroup.parseStringList(trackingNumbersJson)

    fun containsVoucher(voucher: Voucher): Boolean {
        val ids = parseVoucherIds()
        if (voucher.id.isNotBlank() && ids.contains(voucher.id)) return true
        val trackKey = Voucher.trackingMatchKey(voucher.trackingNumber)
        if (trackKey.isNotBlank()) {
            return parseTrackingNumbers().any { Voucher.trackingMatchKey(it) == trackKey }
        }
        return false
    }

    fun matchesOrigin(voucher: Voucher): Boolean {
        return if (isFrance) voucher.isCreatedInFrance else voucher.isCreatedInMaroc
    }

    fun resolveVouchers(allVouchers: List<Voucher>): List<Voucher> {
        return allVouchers
            .filter { containsVoucher(it) }
            .sortedByDescending { it.createdAt }
    }

    fun computeDisplayName(assignedVouchers: List<Voucher> = emptyList()): String {
        val effectiveStart = if (startDate.matches(ISO_DATE_REGEX)) {
            startDate
        } else {
            earliestStartDate(assignedVouchers)
        }
        return buildDepartureName(originCountry, effectiveStart, endDate, isOpen)
    }

    fun earliestStartDate(assignedVouchers: List<Voucher>): String {
        val voucherDates = assignedVouchers
            .map { it.date.trim() }
            .filter { it.matches(ISO_DATE_REGEX) }
        val candidates = if (startDate.matches(ISO_DATE_REGEX)) voucherDates + startDate else voucherDates
        return candidates.minOrNull() ?: startDate.ifBlank { todayIso() }
    }

    companion object {
        const val ORIGIN_MAROC = "MAROC"
        const val ORIGIN_FRANCE = "FRANCE"
        const val STATUS_OPEN = "OUVERT"
        const val STATUS_IN_TRANSIT = "EN_TRANSIT"
        const val STATUS_ARRIVED = "ARRIVE_AGENCE"
        const val STATUS_DELIVERED = "LIVRE"
        const val STATUS_CANCELLED = "ANNULE"

        val ALL_STATUSES: List<String> = listOf(
            STATUS_OPEN,
            STATUS_IN_TRANSIT,
            STATUS_ARRIVED,
            STATUS_DELIVERED,
            STATUS_CANCELLED
        )

        fun normalizeStatus(raw: String?): String {
            val token = Voucher.normalizeAgentToken(raw.orEmpty())
                .replace(Regex("[-_]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return when (token) {
                "ouvert", "open" -> STATUS_OPEN
                "arrive agence", "arrive", "arrive en agence", "en agence" -> STATUS_ARRIVED
                "livre", "livree", "delivered", "retire" -> STATUS_DELIVERED
                "annule", "annulee", "cancelled", "canceled" -> STATUS_CANCELLED
                "charge", "en transit", "transit", "en route", "loaded" -> STATUS_IN_TRANSIT
                else -> STATUS_IN_TRANSIT
            }
        }

        fun statusLabel(status: String): String {
            return when (normalizeStatus(status)) {
                STATUS_OPEN -> "OUVERT"
                STATUS_IN_TRANSIT -> "EN TRANSIT"
                STATUS_ARRIVED -> "ARRIVÉ EN AGENCE"
                STATUS_DELIVERED -> "LIVRÉ"
                STATUS_CANCELLED -> "ANNULÉ"
                else -> "EN TRANSIT"
            }
        }

        const val DEFAULT_FRANCE_CARRIER = "Ali Oubaha Transport"
        const val DEFAULT_FRANCE_RATE_PER_KG = 1.0

        /**
         * Répartit le coût total convenu avec le transporteur (en €) sur tous les bons
         * non annulés du départ, proportionnellement au poids (ou équitablement si le poids total est 0).
         * L'ajustement d'arrondi est appliqué sur le dernier bon pour que la somme soit exacte.
         */
        fun distributeCarrierCost(vouchers: List<Voucher>, totalCostEur: Double): Map<String, Double> {
            val safeTotal = Voucher.roundCurrency(totalCostEur.coerceAtLeast(0.0))
            val eligible = vouchers.filter { Voucher.normalizeStatus(it.status) != "ANNULE" }
            if (safeTotal <= 0.0 || eligible.isEmpty()) return emptyMap()
            val totalWeight = eligible.sumOf { it.totalWeightKg.coerceAtLeast(0.0) }
            val result = LinkedHashMap<String, Double>(eligible.size)
            var allocated = 0.0
            eligible.forEachIndexed { idx, v ->
                val share = if (idx == eligible.lastIndex) {
                    Voucher.roundCurrency((safeTotal - allocated).coerceAtLeast(0.0))
                } else {
                    val ratio = if (totalWeight > 0.0) {
                        v.totalWeightKg.coerceAtLeast(0.0) / totalWeight
                    } else {
                        1.0 / eligible.size
                    }
                    Voucher.roundCurrency(safeTotal * ratio)
                }
                allocated = Voucher.roundCurrency(allocated + share)
                result[v.id] = share
            }
            return result
        }

        private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
        private val ISO_PREFIX_REGEX = Regex("^(\\d{4}-\\d{2}-\\d{2})")
        private val DMY_REGEX = Regex("^(\\d{1,2})[/\\-](\\d{1,2})[/\\-](\\d{4})")

        fun normalizeOrigin(raw: String?): String {
            return if (raw.orEmpty().trim().uppercase().startsWith("F")) ORIGIN_FRANCE else ORIGIN_MAROC
        }

        fun normalizeIsoDate(raw: String?): String {
            val clean = raw.orEmpty().trim()
            if (clean.isBlank()) return ""
            ISO_PREFIX_REGEX.find(clean)?.let { return it.groupValues[1] }
            DMY_REGEX.find(clean)?.let { m ->
                val day = m.groupValues[1].toIntOrNull()
                val month = m.groupValues[2].toIntOrNull()
                val year = m.groupValues[3].toIntOrNull()
                if (day != null && month != null && year != null && month in 1..12 && day in 1..31) {
                    return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
                }
            }
            val parsedFormats = listOf(
                "EEE MMM dd HH:mm:ss zzz yyyy",
                "EEE MMM dd yyyy HH:mm:ss",
                "yyyy/MM/dd"
            )
            for (pattern in parsedFormats) {
                try {
                    val parsed = SimpleDateFormat(pattern, Locale.US).parse(clean)
                    if (parsed != null) {
                        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed)
                    }
                } catch (_: Exception) {
                }
            }
            return ""
        }

        fun configuredScheduleSeeds(createdBy: String = "Système"): List<DepartureGroup> {
            val now = System.currentTimeMillis()
            val specs = listOf(
                Triple("DEP-FR-20261119", ORIGIN_FRANCE, Triple("2026-11-19", "2026-11-26", STATUS_IN_TRANSIT)),
                Triple("DEP-FR-20261216", ORIGIN_FRANCE, Triple("2026-12-16", "2026-12-18", STATUS_IN_TRANSIT)),
                Triple("DEP-FR-20261221", ORIGIN_FRANCE, Triple("2026-12-21", "2026-12-22", STATUS_IN_TRANSIT)),
                Triple("DEP-FR-20261225", ORIGIN_FRANCE, Triple("2026-12-25", "", STATUS_OPEN)),
                Triple("DEP-MA-20261221", ORIGIN_MAROC, Triple("2026-12-21", "2026-12-24", STATUS_IN_TRANSIT))
            )
            return specs.mapIndexed { idx, (id, origin, range) ->
                val (start, end, status) = range
                val isOpen = status == STATUS_OPEN
                DepartureGroup(
                    id = id,
                    name = buildDepartureName(origin, start, end, isOpen),
                    originCountry = origin,
                    startDate = start,
                    endDate = end,
                    status = status,
                    voucherIdsJson = "[]",
                    trackingNumbersJson = "[]",
                    createdBy = createdBy,
                    createdAt = now - (specs.size - idx) * 1000L,
                    updatedAt = now,
                    closedAt = if (isOpen) 0L else now,
                    carrierName = if (origin == ORIGIN_FRANCE) DEFAULT_FRANCE_CARRIER else ""
                )
            }
        }

        fun matchesDateWindow(departure: DepartureGroup, voucherDate: String): Boolean {
            val d = normalizeIsoDate(voucherDate)
            val start = normalizeIsoDate(departure.startDate)
            val end = normalizeIsoDate(departure.endDate)
            if (d.isBlank() || start.isBlank()) return false
            return if (departure.isOpen || end.isBlank()) {
                d >= start
            } else {
                d >= start && d <= end
            }
        }

        /**
         * Associe automatiquement tous les bons actifs aux groupes de départ correspondant
         * à leur pays d'origine et leur date (priorité aux départs fermés couvrant la date,
         * sinon le départ ouvert le plus récent dont la date de début <= date du bon).
         * Retourne uniquement les groupes de départ modifiés.
         */
        fun reconcileAssignments(
            departures: List<DepartureGroup>,
            vouchers: List<Voucher>,
            nowMs: Long = System.currentTimeMillis()
        ): List<DepartureGroup> {
            if (departures.isEmpty() || vouchers.isEmpty()) return emptyList()
            val vouchersById = vouchers.associateBy { it.id }
            val idsByDep = LinkedHashMap<String, MutableList<String>>()
            val tracksByDep = LinkedHashMap<String, MutableList<String>>()
            val trackSetByDep = LinkedHashMap<String, MutableSet<String>>()
            val idSetByDep = LinkedHashMap<String, MutableSet<String>>()

            departures.forEach { d ->
                val ids = d.parseVoucherIds().filter { it.isNotBlank() }.distinct().toMutableList()
                val tracks = d.parseTrackingNumbers().filter { it.isNotBlank() }.toMutableList()
                idsByDep[d.id] = ids
                tracksByDep[d.id] = tracks
                idSetByDep[d.id] = ids.toMutableSet()
                trackSetByDep[d.id] = tracks.map { it.trim().uppercase(Locale.ROOT) }.toMutableSet()
            }

            for (v in vouchers) {
                val vIso = normalizeIsoDate(v.date)
                if (vIso.isBlank()) continue
                val sameOrigin = departures.filter { it.matchesOrigin(v) }
                if (sameOrigin.isEmpty()) continue
                val closedMatch = sameOrigin
                    .filter { !it.isOpen && matchesDateWindow(it, vIso) }
                    .maxByOrNull { normalizeIsoDate(it.startDate) }
                val openMatch = sameOrigin
                    .filter { it.isOpen && matchesDateWindow(it, vIso) }
                    .maxByOrNull { normalizeIsoDate(it.startDate) }
                val target = closedMatch ?: openMatch ?: continue
                val trkNorm = v.trackingNumber.trim().uppercase(Locale.ROOT)
                if (trkNorm.isNotBlank() && trackSetByDep[target.id]?.contains(trkNorm) == true) continue
                if (v.id.isNotBlank() && idSetByDep[target.id]?.contains(v.id) == true) continue
                if (v.id.isNotBlank()) {
                    idsByDep[target.id]?.add(v.id)
                    idSetByDep[target.id]?.add(v.id)
                }
                if (v.trackingNumber.isNotBlank()) {
                    tracksByDep[target.id]?.add(v.trackingNumber.trim())
                    trackSetByDep[target.id]?.add(trkNorm)
                }
            }

            val changed = mutableListOf<DepartureGroup>()
            for (d in departures) {
                val newIds = idsByDep[d.id].orEmpty()
                val newTracks = tracksByDep[d.id].orEmpty()
                val oldIds = d.parseVoucherIds().filter { it.isNotBlank() }.distinct()
                val oldTracksNorm = d.parseTrackingNumbers().map { it.trim().uppercase(Locale.ROOT) }.toSet()
                val newTracksNorm = newTracks.map { it.trim().uppercase(Locale.ROOT) }.toSet()
                val assignedVouchers = newIds.mapNotNull { vouchersById[it] }
                    .ifEmpty {
                        vouchers.filter { newTracksNorm.contains(it.trackingNumber.trim().uppercase(Locale.ROOT)) }
                    }
                val newStatus = if (d.isOpen) STATUS_OPEN else d.resolveEffectiveStatus(assignedVouchers)
                if (newIds.size != oldIds.size || newTracksNorm != oldTracksNorm || !d.status.equals(newStatus, ignoreCase = true)) {
                    changed.add(
                        d.copy(
                            status = newStatus,
                            voucherIdsJson = DeliveryGroup.serializeStringList(newIds),
                            trackingNumbersJson = DeliveryGroup.serializeStringList(newTracks),
                            updatedAt = nowMs
                        )
                    )
                }
            }
            return changed
        }

        /**
         * Tri dans l'application :
         * - Les départs OUVERTS sont toujours épinglés en haut.
         * - Ensuite par date décroissante (la plus récente en haut).
         */
        fun sortForApp(groups: List<DepartureGroup>): List<DepartureGroup> {
            return groups.sortedWith(
                compareBy<DepartureGroup> { if (it.isOpen) 0 else 1 }
                    .thenByDescending { normalizeIsoDate(it.startDate).ifBlank { "0000-00-00" } }
                    .thenByDescending { normalizeIsoDate(it.endDate) }
                    .thenByDescending { it.createdAt }
            )
        }

        fun todayIso(nowMs: Long = System.currentTimeMillis()): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        }

        fun formatDisplayDate(isoDate: String): String {
            val clean = normalizeIsoDate(isoDate).ifBlank { isoDate.trim() }
            return try {
                val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(clean) ?: return clean
                SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(parsed)
            } catch (_: Exception) {
                clean
            }
        }

        fun buildDepartureName(
            originCountry: String,
            startIso: String,
            endIso: String,
            isOpen: Boolean
        ): String {
            val countryLabel = if (normalizeOrigin(originCountry) == ORIGIN_FRANCE) "France" else "Maroc"
            val normStart = normalizeIsoDate(startIso).ifBlank { todayIso() }
            val normEnd = normalizeIsoDate(endIso)
            val startDisplay = formatDisplayDate(normStart)
            return if (!isOpen && normEnd.isNotBlank()) {
                val endDisplay = formatDisplayDate(normEnd)
                "Départ $countryLabel du $startDisplay au $endDisplay"
            } else {
                "Départ $countryLabel du $startDisplay"
            }
        }
    }
}

data class DepartureStats(
    val voucherCount: Int,
    val totalPackages: Int,
    val totalWeightKg: Double,
    val totalRevenueEur: Double,
    val totalCollectedEur: Double,
    val totalRemainingEur: Double,
    val totalExternalCostEur: Double,
    val netMarginEur: Double,
    val deliveredCount: Int,
    val inTransitCount: Int,
    val pendingCount: Int,
    val externalVouchersCount: Int
) {
    companion object {
        fun compute(vouchers: List<Voucher>): DepartureStats {
            val active = vouchers.filter { Voucher.normalizeStatus(it.status) != "ANNULE" }
            val totalRevenue = active.sumOf { it.totalPriceEur }
            val totalCollected = active.sumOf {
                when (Voucher.normalizePaymentStatus(it.paymentStatus)) {
                    "PAYE" -> it.totalPriceEur
                    "AVANCE" -> it.advanceAmountEur
                    else -> 0.0
                }
            }
            val totalRemaining = active.sumOf {
                if (it.isPaid) 0.0 else it.remainingAmountEur.coerceAtLeast(0.0)
            }
            val externalList = active.filter { it.isExternalTransport }
            val totalExternal = externalList.sumOf { it.externalCostEur }
            return DepartureStats(
                voucherCount = active.size,
                totalPackages = active.sumOf { it.totalColis },
                totalWeightKg = active.sumOf { it.totalWeightKg },
                totalRevenueEur = Voucher.roundCurrency(totalRevenue),
                totalCollectedEur = Voucher.roundCurrency(totalCollected),
                totalRemainingEur = Voucher.roundCurrency(totalRemaining),
                totalExternalCostEur = Voucher.roundCurrency(totalExternal),
                netMarginEur = Voucher.roundCurrency(totalRevenue - totalExternal),
                deliveredCount = active.count { Voucher.normalizeStatus(it.status) == "LIVRE" },
                inTransitCount = active.count { Voucher.normalizeStatus(it.status) == "EN_TRANSIT" },
                pendingCount = active.count { Voucher.normalizeStatus(it.status) == "EN_ATTENTE" },
                externalVouchersCount = externalList.size
            )
        }
    }
}
