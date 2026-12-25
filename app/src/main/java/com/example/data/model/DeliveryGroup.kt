package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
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
        val trackNorm = voucher.trackingNumber.trim().lowercase()
        if (trackNorm.isNotBlank()) {
            return parseTrackingNumbers().any { it.trim().lowercase() == trackNorm }
        }
        return false
    }

    fun resolveVouchers(allVouchers: List<Voucher>): List<Voucher> {
        val matching = allVouchers.filter { containsVoucher(it) }
        return sortVouchersForDelivery(matching)
    }

    companion object {
        fun parseStringList(json: String): List<String> {
            return try {
                val arr = JSONArray(json.ifBlank { "[]" })
                buildList {
                    for (i in 0 until arr.length()) {
                        val value = arr.optString(i, "").trim()
                        if (value.isNotBlank()) add(value)
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun serializeStringList(items: List<String>): String {
            val arr = JSONArray()
            items.map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .forEach { arr.put(it) }
            return arr.toString()
        }

        /**
         * Trie les bons d'un groupe : les bons non livrés restent en haut pour rester concentré,
         * tandis que chaque bon marqué LIVRÉ descend automatiquement tout en bas du groupe.
         */
        fun sortVouchersForDelivery(vouchers: List<Voucher>): List<Voucher> {
            return vouchers.sortedWith(
                compareBy<Voucher> { if (it.status.equals("LIVRE", ignoreCase = true)) 1 else 0 }
                    .thenByDescending { it.createdAt }
            )
        }
    }
}
