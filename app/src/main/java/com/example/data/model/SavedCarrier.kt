package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Transporteur externe mémorisé pour la saisie rapide (recherche dans la liste existante
 * ou ajout automatique dès qu'un nouveau nom est saisi sur un bon).
 */
@Entity(tableName = "saved_carriers")
data class SavedCarrier(
    @PrimaryKey
    val name: String,
    val phone: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        fun normalizeKey(raw: String): String =
            raw.trim().replace(Regex("\\s+"), " ").lowercase()

        fun toDisplayName(raw: String): String {
            val clean = raw.trim().replace(Regex("\\s+"), " ")
            if (clean.isBlank()) return ""
            return clean
        }
    }
}
