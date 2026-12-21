package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "saved_cities")
data class SavedCity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val normalizedName: String = normalize(name),
    val isPrimary: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        fun normalize(input: String): String {
            return input.trim()
                .lowercase()
                .replace(Regex("[éèêë]"), "e")
                .replace(Regex("[àâä]"), "a")
                .replace(Regex("[îï]"), "i")
                .replace(Regex("[ôö]"), "o")
                .replace(Regex("[ûüù]"), "u")
                .replace(Regex("[ç]"), "c")
                .replace(Regex("[-_\\s]+"), "")
        }

        fun toTitleCase(input: String): String {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return ""
            return trimmed.split(" ", "-").joinToString(" ") { word ->
                word.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }
    }
}
