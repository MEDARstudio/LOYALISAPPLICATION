package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.round

@Entity(tableName = "national_transfers")
data class NationalTransfer(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val transferCode: String = "", // ex: "TRF-000001" attribué à la validation
    val carrierName: String = "",
    val destinationCity: String = "",
    val transferDate: String = todayIso(), // YYYY-MM-DD
    val status: String = STATUS_DRAFT, // BROUILLON | VALIDE | ARCHIVE
    val totalCostEur: Double = 0.0,
    val voucherCount: Int = 0,
    val totalColis: Int = 0,
    val totalWeightKg: Double = 0.0,
    val voucherIdsJson: String = "[]",
    val trackingNumbersJson: String = "[]",
    val notes: String = "",
    val createdByUserId: String = "",
    val createdByName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val validatedAt: Long = 0L
) {
    val normalizedStatus: String
        get() = normalizeStatus(status)

    val isDraft: Boolean
        get() = normalizedStatus == STATUS_DRAFT

    val isValidated: Boolean
        get() = normalizedStatus == STATUS_VALIDATED

    val isArchived: Boolean
        get() = normalizedStatus == STATUS_ARCHIVED

    val isLockedForNonAdmin: Boolean
        get() = normalizedStatus != STATUS_DRAFT

    val displayCode: String
        get() = transferCode.trim().ifBlank { "BROUILLON" }

    val voucherIds: List<String>
        get() = DeliveryGroup.parseStringList(voucherIdsJson)

    val trackingNumbers: List<String>
        get() = DeliveryGroup.parseStringList(trackingNumbersJson)
            .map { Voucher.normalizeTrackingNumber(it) }
            .filter { it.isNotBlank() }

    fun containsVoucher(voucher: Voucher): Boolean {
        val ids = voucherIds
        if (voucher.id in ids) return true
        val targetKey = Voucher.trackingMatchKey(voucher.trackingNumber)
        if (targetKey.isBlank()) return false
        return trackingNumbers.any { Voucher.trackingMatchKey(it) == targetKey }
    }

    fun resolveVouchers(allVouchers: List<Voucher>): List<Voucher> {
        val idSet = voucherIds.toSet()
        val trackKeys = trackingNumbers.map { Voucher.trackingMatchKey(it) }.filter { it.isNotBlank() }.toSet()
        return allVouchers
            .filter { v ->
                v.id in idSet ||
                    Voucher.trackingMatchKey(v.trackingNumber) in trackKeys ||
                    (transferCode.isNotBlank() && v.nationalTransferId.equals(transferCode, ignoreCase = true))
            }
            .sortedBy { it.trackingNumber }
    }

    companion object {
        const val STATUS_DRAFT = "BROUILLON"
        const val STATUS_VALIDATED = "VALIDE"
        const val STATUS_ARCHIVED = "ARCHIVE"

        const val CODE_PREFIX = "TRF-"
        const val CODE_DIGIT_WIDTH = 6

        private val CODE_NUMBER_REGEX = Regex("""^TRF-(\d+)$""", RegexOption.IGNORE_CASE)

        fun normalizeStatus(raw: String?): String {
            return when (raw.orEmpty().trim().uppercase(Locale.ROOT)) {
                "VALIDE", "VALIDÉ", "VALIDATED", "CONFIRME", "CONFIRMÉ" -> STATUS_VALIDATED
                "ARCHIVE", "ARCHIVÉ", "ARCHIVED", "CLOTURE", "CLÔTURÉ" -> STATUS_ARCHIVED
                else -> STATUS_DRAFT
            }
        }

        fun statusLabel(status: String?): String {
            return when (normalizeStatus(status)) {
                STATUS_VALIDATED -> "Validé"
                STATUS_ARCHIVED -> "Archivé"
                else -> "Brouillon"
            }
        }

        fun formatTransferCode(sequence: Long): String {
            val safe = sequence.coerceAtLeast(1L)
            return "$CODE_PREFIX${safe.toString().padStart(CODE_DIGIT_WIDTH, '0')}"
        }

        fun normalizeTransferCode(raw: String?): String {
            val clean = raw.orEmpty().trim().trimStart('\'').trim().uppercase(Locale.ROOT)
            if (clean.isBlank()) return ""
            val m = CODE_NUMBER_REGEX.matchEntire(clean) ?: return clean
            val num = m.groupValues[1].toLongOrNull() ?: return clean
            return formatTransferCode(num)
        }

        fun nextTransferSequence(existing: List<NationalTransfer>): Long {
            var maxSeq = 0L
            existing.forEach { t ->
                val m = CODE_NUMBER_REGEX.matchEntire(t.transferCode.trim())
                if (m != null) {
                    val seq = m.groupValues[1].toLongOrNull() ?: 0L
                    if (seq > maxSeq) maxSeq = seq
                }
            }
            return maxSeq + 1L
        }

        /**
         * Répartit le coût total du transfert national entre les bons sélectionnés :
         * - Proportionnellement au poids si la somme des poids est > 0.
         * - À parts égales sinon.
         * - Ajuste le dernier bon pour que la somme corresponde exactement au coût total (€).
         */
        fun distributeCost(vouchers: List<Voucher>, totalCostEur: Double): Map<String, Double> {
            val result = LinkedHashMap<String, Double>()
            if (vouchers.isEmpty()) return result
            val safeTotal = Voucher.roundCurrency(totalCostEur.coerceAtLeast(0.0))
            if (safeTotal <= 0.0) {
                vouchers.forEach { result[it.id] = 0.0 }
                return result
            }
            val totalWeight = vouchers.sumOf { it.totalWeightKg.coerceAtLeast(0.0) }
            val useWeight = totalWeight > 0.0
            var allocated = 0.0
            vouchers.forEachIndexed { index, voucher ->
                val share = if (index == vouchers.lastIndex) {
                    Voucher.roundCurrency((safeTotal - allocated).coerceAtLeast(0.0))
                } else {
                    val ratio = if (useWeight) {
                        voucher.totalWeightKg.coerceAtLeast(0.0) / totalWeight
                    } else {
                        1.0 / vouchers.size.toDouble()
                    }
                    val rounded = Voucher.roundCurrency(safeTotal * ratio)
                    allocated = Voucher.roundCurrency(allocated + rounded)
                    rounded
                }
                result[voucher.id] = share
            }
            return result
        }

        fun computeTotals(vouchers: List<Voucher>): Triple<Int, Int, Double> {
            val count = vouchers.size
            val colis = vouchers.sumOf { it.totalColis.coerceAtLeast(0) }
            val weight = round(vouchers.sumOf { it.totalWeightKg.coerceAtLeast(0.0) } * 100.0) / 100.0
            return Triple(count, colis, weight)
        }

        fun todayIso(): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        }

        fun formatDisplayDate(iso: String): String {
            val clean = iso.trim()
            if (clean.length == 10 && clean[4] == '-' && clean[7] == '-') {
                return "${clean.substring(8, 10)}/${clean.substring(5, 7)}/${clean.substring(0, 4)}"
            }
            return clean
        }

        fun sortForApp(list: List<NationalTransfer>): List<NationalTransfer> {
            return list.sortedWith(
                compareBy<NationalTransfer> {
                    when (it.normalizedStatus) {
                        STATUS_DRAFT -> 0
                        STATUS_VALIDATED -> 1
                        else -> 2
                    }
                }.thenByDescending { it.transferDate }
                    .thenByDescending { it.updatedAt }
            )
        }
    }
}
