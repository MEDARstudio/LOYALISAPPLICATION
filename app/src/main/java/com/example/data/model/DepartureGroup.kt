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
    val status: String = STATUS_OPEN,         // 'OUVERT' | 'EN_TRANSIT'
    val voucherIdsJson: String = "[]",
    val trackingNumbersJson: String = "[]",
    val createdBy: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val closedAt: Long = 0L
) {
    val isOpen: Boolean
        get() = status.equals(STATUS_OPEN, ignoreCase = true)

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
        val trackNorm = voucher.trackingNumber.trim().lowercase()
        if (trackNorm.isNotBlank()) {
            return parseTrackingNumbers().any { it.trim().lowercase() == trackNorm }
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
        val effectiveStart = earliestStartDate(assignedVouchers)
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

        private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

        fun normalizeOrigin(raw: String?): String {
            return if (raw.orEmpty().trim().uppercase().startsWith("F")) ORIGIN_FRANCE else ORIGIN_MAROC
        }

        fun todayIso(nowMs: Long = System.currentTimeMillis()): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        }

        fun formatDisplayDate(isoDate: String): String {
            val clean = isoDate.trim()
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
            val startDisplay = formatDisplayDate(startIso.ifBlank { todayIso() })
            return if (!isOpen && endIso.isNotBlank()) {
                val endDisplay = formatDisplayDate(endIso)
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
            val totalRevenue = vouchers.sumOf { it.totalPriceEur }
            val totalCollected = vouchers.sumOf {
                when (it.paymentStatus) {
                    "PAYE" -> it.totalPriceEur
                    "AVANCE" -> it.advanceAmountEur
                    else -> 0.0
                }
            }
            val totalRemaining = vouchers.sumOf { it.remainingAmountEur }
            val externalList = vouchers.filter { it.isExternalTransport }
            val totalExternal = externalList.sumOf { it.externalCostEur }
            return DepartureStats(
                voucherCount = vouchers.size,
                totalPackages = vouchers.sumOf { it.totalColis },
                totalWeightKg = vouchers.sumOf { it.totalWeightKg },
                totalRevenueEur = Voucher.roundCurrency(totalRevenue),
                totalCollectedEur = Voucher.roundCurrency(totalCollected),
                totalRemainingEur = Voucher.roundCurrency(totalRemaining),
                totalExternalCostEur = Voucher.roundCurrency(totalExternal),
                netMarginEur = Voucher.roundCurrency(totalRevenue - totalExternal),
                deliveredCount = vouchers.count { it.status.equals("LIVRE", ignoreCase = true) },
                inTransitCount = vouchers.count { it.status.equals("EN_TRANSIT", ignoreCase = true) },
                pendingCount = vouchers.count { it.status.equals("EN_ATTENTE", ignoreCase = true) },
                externalVouchersCount = externalList.size
            )
        }
    }
}
