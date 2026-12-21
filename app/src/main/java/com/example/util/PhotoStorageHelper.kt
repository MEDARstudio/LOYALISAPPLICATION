package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream

object PhotoStorageHelper {

    const val PARCEL_PHOTO_RETENTION_DAYS = 90L
    const val PARCEL_PHOTO_RETENTION_MS = PARCEL_PHOTO_RETENTION_DAYS * 24L * 60L * 60L * 1000L
    private const val RECEIPT_CACHE_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L

    private fun photosDir(context: Context): File {
        val dir = File(context.filesDir, "voucher_photos")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun parseParcelPhotoPaths(casePhotosJson: String): List<String> {
        if (casePhotosJson.isBlank()) return emptyList()
        val list = mutableListOf<String>()
        try {
            val arr = JSONArray(casePhotosJson)
            for (i in 0 until arr.length()) {
                val p = arr.optString(i)
                if (p.isNotBlank()) list.add(p)
            }
        } catch (_: Exception) {
        }
        return list
    }

    fun isParcelPhotoExpired(file: File, nowMs: Long = System.currentTimeMillis()): Boolean {
        val modified = file.lastModified()
        return modified > 0L && (nowMs - modified) >= PARCEL_PHOTO_RETENTION_MS
    }

    /**
     * Supprime automatiquement les photos de colis ("colis_*") datant de 90 jours ou plus
     * afin de ne pas saturer le stockage du téléphone. Ne touche pas aux photos "bon_reel_*".
     * Retourne l'ensemble des chemins absolus supprimés.
     */
    fun cleanupExpiredParcelPhotos(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): Set<String> {
        val deletedPaths = mutableSetOf<String>()
        try {
            val dir = File(context.filesDir, "voucher_photos")
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile && file.name.startsWith("colis_") && isParcelPhotoExpired(file, nowMs)) {
                        val path = file.absolutePath
                        if (file.delete()) {
                            deletedPaths.add(path)
                        }
                    }
                }
            }
            // Nettoyage léger des reçus PNG en cache temporaire (> 7 jours)
            val cacheReceiptsDir = File(context.cacheDir, "receipts")
            if (cacheReceiptsDir.exists()) {
                cacheReceiptsDir.listFiles()?.forEach { file ->
                    val modified = file.lastModified()
                    if (file.isFile && modified > 0L && (nowMs - modified) >= RECEIPT_CACHE_RETENTION_MS) {
                        file.delete()
                    }
                }
            }
        } catch (_: Exception) {
        }
        return deletedPaths
    }

    fun saveBitmap(context: Context, bitmap: Bitmap, prefix: String): String? {
        return try {
            val file = File(photosDir(context), "${prefix}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun copyUriToInternalStorage(context: Context, uri: Uri, prefix: String): String? {
        return try {
            val file = File(photosDir(context), "${prefix}_${System.currentTimeMillis()}_${System.nanoTime() % 10000}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(file).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun launchPhoneCall(context: Context, phone: String) {
        val clean = phone.trim()
        if (clean.isBlank()) {
            Toast.makeText(context, "Numéro de téléphone vide.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(clean)}"))
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Impossible d'ouvrir l'application Téléphone.", Toast.LENGTH_SHORT).show()
        }
    }

    fun normalizeWhatsAppNumber(phone: String): String {
        var digits = phone.filter { it.isDigit() }
        if (digits.startsWith("00")) {
            digits = digits.removePrefix("00")
        }
        if (digits.startsWith("0") && digits.length == 10) {
            // Standard Moroccan local number (06..., 07..., 05...) -> 212...
            digits = "212${digits.drop(1)}"
        }
        return digits
    }

    fun launchWhatsAppCallOrChat(context: Context, phone: String, trackingNumber: String = "") {
        val waDigits = normalizeWhatsAppNumber(phone)
        if (waDigits.length < 8) {
            Toast.makeText(context, "Numéro WhatsApp invalide.", Toast.LENGTH_SHORT).show()
            return
        }
        val textParam = if (trackingNumber.isNotBlank()) {
            "?text=${Uri.encode("Bonjour, concernant votre bon Loyalis Trans N° $trackingNumber")}"
        } else ""
        val url = "https://wa.me/$waDigits$textParam"
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "WhatsApp introuvable sur cet appareil.", Toast.LENGTH_SHORT).show()
        }
    }
}
