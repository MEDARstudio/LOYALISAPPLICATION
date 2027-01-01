package com.example.util

import android.content.Context
import android.net.Uri
import com.example.data.model.AuditEntry
import com.example.data.model.Voucher
import java.nio.charset.Charset
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

data class CsvImportParseResult(
    val vouchers: List<Voucher>,
    val skippedDuplicates: Int = 0,
    val skippedInvalid: Int = 0,
    val metadataManager: String = "",
    val errorMessage: String? = null
) {
    val totalAmountDh: Double
        get() = vouchers.sumOf { it.totalPrice }
}

object CsvVoucherImporter {

    private val NON_ALNUM = Regex("[^a-z0-9]")

    fun readCsvText(context: Context, uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Impossible de lire le fichier sélectionné.")
        val hasUtf8Bom = bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        val payload = if (hasUtf8Bom) bytes.copyOfRange(3, bytes.size) else bytes
        val utf8Text = String(payload, Charsets.UTF_8)
        // Si des caractères invalides apparaissent (export Excel ANSI/Windows-1252), basculer en Windows-1252
        return if (utf8Text.contains('\uFFFD')) {
            String(payload, Charset.forName("windows-1252"))
        } else {
            utf8Text
        }
    }

    fun parseCsvContent(
        rawText: String,
        existingTrackingNumbers: Set<String> = emptySet(),
        fallbackAuthorName: String = "Administrateur",
        fallbackUserId: String = ""
    ): CsvImportParseResult {
        val cleanText = rawText.removePrefix("\uFEFF")
        val lines = cleanText
            .split(Regex("\\r\\n|\\n|\\r"))
            .map { it.trimEnd() }
            .filter { it.isNotBlank() }

        if (lines.isEmpty()) {
            return CsvImportParseResult(emptyList(), errorMessage = "Le fichier CSV est vide.")
        }

        // Détection du séparateur dominant (';' standard Excel FR / Loyalis Trans, ou ',')
        val headerIdx = lines.indexOfFirst { line ->
            val norm = normalizeHeader(line)
            norm.contains("suivi") && (norm.contains("date") || norm.contains("expediteur"))
        }
        if (headerIdx == -1) {
            return CsvImportParseResult(
                emptyList(),
                errorMessage = "En-tête introuvable. Assurez-vous que le fichier contient la colonne 'N° Suivi'."
            )
        }

        val headerLine = lines[headerIdx]
        val delimiter = if (headerLine.count { it == ';' } >= headerLine.count { it == ',' }) ';' else ','

        // Extraire le responsable depuis les lignes d'en-tête si présent (ex: "Responsable : ;brahim;")
        var metadataManager = ""
        for (i in 0 until headerIdx) {
            val cols = splitCsvLine(lines[i], delimiter)
            for (c in 0 until cols.size - 1) {
                if (normalizeHeader(cols[c]).contains("responsable")) {
                    val value = cols[c + 1].trim()
                    if (value.isNotBlank()) {
                        metadataManager = value
                    }
                }
            }
        }

        val headerCols = splitCsvLine(headerLine, delimiter).map { normalizeHeader(it) }
        fun findCol(vararg candidates: String, fallback: Int): Int {
            candidates.forEach { key ->
                val idx = headerCols.indexOfFirst { it.contains(key) }
                if (idx >= 0) return idx
            }
            return fallback
        }

        val idxTracking = findCol("suivi", fallback = 0)
        val idxDate = findCol("date", fallback = 1)
        val idxTime = findCol("heure", fallback = 2)
        val idxDep = findCol("villedepart", "depart", fallback = 3)
        val idxDest = findCol("villearrivee", "arrivee", "destination", fallback = 4)
        val idxSenderName = findCol("expediteurnom", fallback = 5)
        val idxSenderCin = headerCols.indexOfFirst { it.contains("expediteurcin") }
            .takeIf { it >= 0 }
            ?: headerCols.indexOfFirst { it.contains("cin") && !it.contains("retrait") }
                .takeIf { it >= 0 }
            ?: 6
        val idxSenderPhone = findCol("expediteurtelephone", fallback = 7)
        val idxSenderAddr = findCol("expediteuradresse", fallback = 8)
        val idxRecName = findCol("destinatairenom", fallback = 9)
        val idxRecPhone = findCol("destinatairetelephone", fallback = 10)
        val idxRecAddr = findCol("destinataireadresse", fallback = 11)
        val idxStudent = headerCols.indexOfFirst { it.contains("etudiant") }
        val idxTotalColis = findCol("nombrecolis", "nbcolis", fallback = if (idxStudent >= 0) 13 else 12)
        val idxWeight = findCol("poids", fallback = if (idxStudent >= 0) 14 else 13)
        val idxPrice = findCol("prixtotal", fallback = if (idxStudent >= 0) 15 else 14)
        val idxAdvance = findCol("avance", fallback = if (idxStudent >= 0) 16 else 15)
        val idxRemaining = findCol("reste", fallback = if (idxStudent >= 0) 17 else 16)
        val idxPayStatus = findCol("statutpaiement", fallback = if (idxStudent >= 0) 18 else 17)
        val idxPayMethod = findCol("modereglement", "modepaiement", fallback = if (idxStudent >= 0) 19 else 18)
        val idxStatus = findCol("statutacheminement", "statutcolis", fallback = if (idxStudent >= 0) 20 else 19)
        val idxValidated = findCol("validedirection", "valide", fallback = if (idxStudent >= 0) 21 else 20)
        val idxValidatedBy = findCol("validepar", fallback = if (idxStudent >= 0) 22 else 21)
        val idxRetrieval = findCol("coderetrait", fallback = if (idxStudent >= 0) 23 else 22)
        val idxPickupCin = headerCols.indexOfFirst { it.contains("cinretrait") || it.contains("retraitcin") }
        val idxExtFlag = findCol("transportexterne", fallback = if (idxStudent >= 0) 24 else 23)
        val idxExtCarrier = findCol("transporteurexterne", fallback = if (idxStudent >= 0) 25 else 24)
        val idxExtRef = findCol("refbonexterne", "refexterne", fallback = if (idxStudent >= 0) 26 else 25)
        val idxExtCost = findCol("coutsoustraitance", "coutexterne", fallback = if (idxStudent >= 0) 27 else 26)
        val idxItemsDetail = findCol("detailarticles", "articles", fallback = if (idxStudent >= 0) 28 else 27)

        val seenTracking = existingTrackingNumbers
            .map { Voucher.trackingMatchKey(it) }
            .filter { it.isNotBlank() }
            .toMutableSet()

        val vouchers = mutableListOf<Voucher>()
        var skippedDuplicates = 0
        var skippedInvalid = 0

        for (lineIdx in (headerIdx + 1) until lines.size) {
            val rawLine = lines[lineIdx]
            val trimmedUpper = rawLine.trim().uppercase(Locale.US)
            if (trimmedUpper.startsWith("TOTAL")) continue

            val cols = splitCsvLine(rawLine, delimiter)
            fun cell(index: Int): String = if (index in cols.indices) cols[index].trim() else ""

            val tracking = Voucher.normalizeTrackingNumber(cell(idxTracking))
            if (tracking.isBlank()) {
                skippedInvalid++
                continue
            }

            val trackingKey = Voucher.trackingMatchKey(tracking)
            if (seenTracking.contains(trackingKey)) {
                skippedDuplicates++
                continue
            }

            val dateStr = normalizeDate(cell(idxDate))
            val timeStr = cell(idxTime)
            val createdAt = parseDateTimeMs(dateStr, timeStr)

            val depCity = cleanPlaceholder(cell(idxDep)).ifBlank { "Casablanca" }
            val destCity = cleanPlaceholder(cell(idxDest)).ifBlank { "Agadir" }

            val senderName = cleanPlaceholder(cell(idxSenderName)).ifBlank { "Expéditeur" }
            val senderCin = cleanPlaceholder(cell(idxSenderCin))
            val senderPhone = cleanPlaceholder(cell(idxSenderPhone))
            val senderAddr = cleanPlaceholder(cell(idxSenderAddr))

            val recName = cleanPlaceholder(cell(idxRecName)).ifBlank { "Destinataire" }
            val recPhone = cleanPlaceholder(cell(idxRecPhone))
            val recAddr = cleanPlaceholder(cell(idxRecAddr))

            val isStudent = false
            val totalColisRaw = cell(idxTotalColis).toIntOrNull() ?: 0
            val totalWeightRaw = parseDoubleSafe(cell(idxWeight))
            val totalPrice = parseDoubleSafe(cell(idxPrice)).coerceAtLeast(0.0)
            val advanceAmountRaw = parseDoubleSafe(cell(idxAdvance)).coerceAtLeast(0.0)
            val remainingRaw = cell(idxRemaining)
            val remainingAmountRaw = if (remainingRaw.isBlank()) {
                (totalPrice - advanceAmountRaw).coerceAtLeast(0.0)
            } else {
                parseDoubleSafe(remainingRaw).coerceAtLeast(0.0)
            }

            val rawPayStatus = cleanPlaceholder(cell(idxPayStatus))
            val (advanceAmount, remainingAmount, paymentStatus) = Voucher.reconcileFinancials(
                totalPrice = totalPrice,
                advanceAmount = advanceAmountRaw,
                paymentStatus = rawPayStatus.ifBlank {
                    when {
                        remainingAmountRaw <= Voucher.MONEY_EPSILON && totalPrice > Voucher.MONEY_EPSILON -> "PAYE"
                        advanceAmountRaw > Voucher.MONEY_EPSILON -> "AVANCE"
                        else -> "NON_PAYE"
                    }
                },
                remainingAmount = remainingAmountRaw
            )
            val paymentMethod = cleanPlaceholder(cell(idxPayMethod)).uppercase(Locale.US).ifBlank { "ESPECES" }
            val status = Voucher.normalizeStatus(cleanPlaceholder(cell(idxStatus)).ifBlank { "EN_ATTENTE" })

            val isValidated = parseYesNo(cell(idxValidated))
            val validatedBy = cleanPlaceholder(cell(idxValidatedBy))
            val retrievalCode = cleanPlaceholder(cell(idxRetrieval))
            val pickupCin = if (idxPickupCin >= 0) cleanPlaceholder(cell(idxPickupCin)).uppercase(Locale.US) else ""

            // Respect strict du drapeau Transport Externe : si NON, ne jamais garder le nom d'un transporteur par défaut
            val isExternal = parseYesNo(cell(idxExtFlag))
            val extCarrierName = if (isExternal) cleanPlaceholder(cell(idxExtCarrier)) else ""
            val extCarrierRef = if (isExternal) cleanPlaceholder(cell(idxExtRef)) else ""
            val extCost = if (isExternal) parseDoubleSafe(cell(idxExtCost)) else 0.0

            val itemsDetail = cleanPlaceholder(cell(idxItemsDetail))
            val parsedItems = Voucher.parseItemsFromSheetDetail(itemsDetail, status)
            val totalColis = if (totalColisRaw > 0) totalColisRaw else parsedItems.sumOf { it.quantity }.coerceAtLeast(1)
            val totalWeightKg = if (totalWeightRaw > 0.0) totalWeightRaw else parsedItems.sumOf { it.weightKg }

            val seqNum = tracking.filter { it.isDigit() }.toLongOrNull() ?: 1L
            val creatorAuthor = validatedBy.ifBlank { metadataManager }.ifBlank { fallbackAuthorName }
            val historyEntries = listOf(
                AuditEntry(
                    timestamp = createdAt,
                    authorName = creatorAuthor,
                    actionType = "CREATION",
                    title = "Bon importé (CSV)",
                    changes = "Importation historique depuis fichier CSV"
                )
            )

            seenTracking.add(trackingKey)
            vouchers.add(
                Voucher(
                    id = UUID.randomUUID().toString(),
                    trackingNumber = tracking,
                    sequenceNumber = seqNum,
                    date = dateStr,
                    createdAt = createdAt,
                    updatedAt = createdAt,
                    senderName = senderName,
                    senderCin = senderCin,
                    senderPhone = senderPhone,
                    senderAddress = senderAddr,
                    recipientName = recName,
                    recipientDestination = destCity,
                    recipientPhone = recPhone,
                    recipientAddress = recAddr,
                    isStudent = isStudent,
                    departureCity = depCity,
                    destinationCity = destCity,
                    itemsJson = Voucher.serializeItems(parsedItems),
                    totalColis = totalColis,
                    totalWeightKg = totalWeightKg,
                    totalPrice = totalPrice,
                    paymentStatus = paymentStatus,
                    advanceAmount = advanceAmount,
                    remainingAmount = remainingAmount,
                    paymentMethod = paymentMethod,
                    status = status,
                    isValidated = isValidated,
                    validatedBy = if (isValidated) validatedBy else "",
                    validatedAt = if (isValidated) createdAt else null,
                    isExternalTransport = isExternal,
                    externalCarrierName = extCarrierName,
                    externalCarrierVoucherRef = extCarrierRef,
                    externalCost = extCost,
                    retrievalCode = retrievalCode,
                    pickupCin = pickupCin,
                    historyJson = Voucher.serializeHistory(historyEntries),
                    userId = fallbackUserId,
                    version = 1L,
                    syncStatus = Voucher.SYNC_STATUS_SYNCED
                )
            )
        }

        return CsvImportParseResult(
            vouchers = vouchers,
            skippedDuplicates = skippedDuplicates,
            skippedInvalid = skippedInvalid,
            metadataManager = metadataManager
        )
    }

    private fun normalizeHeader(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.US)
        return normalized.replace(NON_ALNUM, "")
    }

    private fun cleanPlaceholder(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.equals("N/A", ignoreCase = true) || trimmed == "-" || trimmed == "—") {
            ""
        } else {
            trimmed
        }
    }

    private fun parseYesNo(value: String): Boolean {
        val upper = value.trim().uppercase(Locale.US)
        return upper == "OUI" || upper == "YES" || upper == "TRUE" || upper == "1"
    }

    private fun parseDoubleSafe(value: String): Double {
        var clean = value.trim()
            .replace("DH", "", ignoreCase = true)
            .replace("DHS", "", ignoreCase = true)
            .replace("MAD", "", ignoreCase = true)
            .replace("EUR", "", ignoreCase = true)
            .replace("€", "")
            .replace("kg", "", ignoreCase = true)
            .replace(" ", "")
            .replace("\u00A0", "")
            .replace("\u202F", "")
        if (clean.isEmpty()) return 0.0
        val lastComma = clean.lastIndexOf(',')
        val lastDot = clean.lastIndexOf('.')
        clean = when {
            lastComma >= 0 && lastDot >= 0 -> {
                if (lastComma > lastDot) clean.replace(".", "").replace(',', '.')
                else clean.replace(",", "")
            }
            lastComma >= 0 -> clean.replace(',', '.')
            else -> clean
        }
        val parsed = clean.toDoubleOrNull() ?: 0.0
        return if (parsed.isFinite()) parsed else 0.0
    }

    private fun normalizeDate(rawDate: String): String {
        val clean = rawDate.trim()
        val normalized = com.example.data.model.DepartureGroup.normalizeIsoDate(clean)
        if (normalized.isNotBlank()) return normalized
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(System.currentTimeMillis())
    }

    private fun parseDateTimeMs(isoDate: String, timeStr: String): Long {
        val cleanTime = timeStr.trim().take(5).ifBlank { "12:00" }
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            fmt.parse("$isoDate $cleanTime")?.time ?: System.currentTimeMillis()
        } catch (_: Exception) {
            try {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(isoDate)?.time ?: System.currentTimeMillis()
            } catch (_: Exception) {
                System.currentTimeMillis()
            }
        }
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}
