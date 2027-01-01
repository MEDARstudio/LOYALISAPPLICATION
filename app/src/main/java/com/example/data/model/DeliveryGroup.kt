package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Groupe de livraison créé par un utilisateur autorisé (colonne "Création de Groupe" sur Sheet)
 * pour suivre ses colis sélectionnés et basculer automatiquement les bons LIVRÉ en bas de liste.
 */
@Entity(tableName = "delivery_groups")
data class DeliveryGroup(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val ownerUserId: String = "",
    val voucherIdsJson: String = "[]",
    val trackingNumbersJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val sentByName: String = "",
    val sharedToUserId: String = "",
    val sharedToName: String = ""
) {
    fun parseVoucherIds(): List<String> = parseStringList(voucherIdsJson)

    fun parseTrackingNumbers(): List<String> = parseStringList(trackingNumbersJson)

    fun containsVoucher(voucher: Voucher): Boolean {
        val ids = parseVoucherIds()
        if (voucher.id.isNotBlank() && ids.contains(voucher.id)) return true
        val trackKey = Voucher.trackingMatchKey(voucher.trackingNumber)
        if (trackKey.isNotBlank()) {
            return parseTrackingNumbers().any { Voucher.trackingMatchKey(it) == trackKey }
        }
        return false
    }

    fun resolveVouchers(allVouchers: List<Voucher>): List<Voucher> {
        val matching = allVouchers.filter { containsVoucher(it) }
        return sortVouchersForDelivery(matching)
    }

    companion object {
        fun parseStringList(json: String): List<String> {
            val s = json.trim()
            if (s.isEmpty() || s == "[]") return emptyList()
            if (!s.startsWith("[") || !s.endsWith("]")) return emptyList()
            val result = mutableListOf<String>()
            var i = 1
            val end = s.length - 1
            while (i < end) {
                while (i < end && (s[i].isWhitespace() || s[i] == ',')) i++
                if (i >= end) break
                if (s[i] == '"') {
                    i++
                    val sb = StringBuilder()
                    while (i < end) {
                        val c = s[i]
                        if (c == '\\' && i + 1 < end) {
                            val next = s[i + 1]
                            when (next) {
                                '"' -> { sb.append('"'); i += 2 }
                                '\\' -> { sb.append('\\'); i += 2 }
                                '/' -> { sb.append('/'); i += 2 }
                                'n' -> { sb.append('\n'); i += 2 }
                                'r' -> { sb.append('\r'); i += 2 }
                                't' -> { sb.append('\t'); i += 2 }
                                'b' -> { sb.append('\b'); i += 2 }
                                'f' -> { sb.append('\u000C'); i += 2 }
                                'u' -> {
                                    if (i + 5 < end) {
                                        val hex = s.substring(i + 2, i + 6)
                                        val code = hex.toIntOrNull(16)
                                        if (code != null) {
                                            sb.append(code.toChar())
                                            i += 6
                                        } else {
                                            sb.append(next)
                                            i += 2
                                        }
                                    } else {
                                        sb.append(next)
                                        i += 2
                                    }
                                }
                                else -> { sb.append(next); i += 2 }
                            }
                        } else if (c == '"') {
                            i++
                            break
                        } else {
                            sb.append(c)
                            i++
                        }
                    }
                    val value = sb.toString().trim()
                    if (value.isNotBlank()) result.add(value)
                } else {
                    val start = i
                    while (i < end && s[i] != ',') i++
                    val raw = s.substring(start, i).trim().trim('"')
                    if (raw.isNotBlank() && raw != "null") result.add(raw)
                }
            }
            return result
        }

        fun serializeStringList(items: List<String>): String {
            val cleaned = items.map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
            if (cleaned.isEmpty()) return "[]"
            return buildString {
                append('[')
                cleaned.forEachIndexed { idx, value ->
                    if (idx > 0) append(',')
                    append('"')
                    for (c in value) {
                        when (c) {
                            '"' -> append("\\\"")
                            '\\' -> append("\\\\")
                            '\n' -> append("\\n")
                            '\r' -> append("\\r")
                            '\t' -> append("\\t")
                            '\b' -> append("\\b")
                            '\u000C' -> append("\\f")
                            else -> if (c.code < 0x20) {
                                append(String.format("\\u%04x", c.code))
                            } else {
                                append(c)
                            }
                        }
                    }
                    append('"')
                }
                append(']')
            }
        }

        /**
         * Trie les bons d'un groupe : les bons non livrés restent en haut pour rester concentré,
         * tandis que chaque bon marqué LIVRÉ descend automatiquement tout en bas du groupe.
         */
        fun sortVouchersForDelivery(vouchers: List<Voucher>): List<Voucher> {
            return vouchers.sortedWith(
                compareBy<Voucher> { if (Voucher.normalizeStatus(it.status) == "LIVRE") 1 else 0 }
                    .thenByDescending { it.createdAt }
            )
        }
    }
}
