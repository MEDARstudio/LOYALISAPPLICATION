package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object PhotoStorageHelper {

    const val DELIVERED_PHOTO_RETENTION_DAYS = 7L
    const val UNDELIVERED_PHOTO_RETENTION_DAYS = 40L
    const val PARCEL_PHOTO_RETENTION_DAYS = UNDELIVERED_PHOTO_RETENTION_DAYS
    const val DELIVERED_PHOTO_RETENTION_MS = DELIVERED_PHOTO_RETENTION_DAYS * 24L * 60L * 60L * 1000L
    const val UNDELIVERED_PHOTO_RETENTION_MS = UNDELIVERED_PHOTO_RETENTION_DAYS * 24L * 60L * 60L * 1000L
    const val PARCEL_PHOTO_RETENTION_MS = UNDELIVERED_PHOTO_RETENTION_MS
    private const val RECEIPT_CACHE_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L

    private fun photosDir(context: Context): File {
        val dir = File(context.filesDir, "voucher_photos")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun isRemoteUrl(path: String?): Boolean {
        val clean = path?.trim().orEmpty()
        return clean.startsWith("https://", ignoreCase = true) ||
            clean.startsWith("http://", ignoreCase = true)
    }

    fun photoExistsOrRemote(path: String?): Boolean {
        val clean = path?.trim().orEmpty()
        if (clean.isBlank()) return false
        return isRemoteUrl(clean) || File(clean).exists()
    }

    fun mergePhotoPaths(first: List<String>, second: List<String>): String {
        val seen = LinkedHashSet<String>()
        first.map { it.trim() }.filter { it.isNotBlank() }.forEach { seen.add(it) }
        second.map { it.trim() }.filter { it.isNotBlank() }.forEach { seen.add(it) }
        val arr = JSONArray()
        seen.forEach { arr.put(it) }
        return arr.toString()
    }

    fun encodeFileToCompressedBase64(
        path: String,
        maxDimensionPx: Int = 1280,
        jpegQuality: Int = 75
    ): String? {
        return try {
            if (isRemoteUrl(path)) return null
            val file = File(path)
            if (!file.exists() || !file.isFile) return null

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            var sampleSize = 1
            while ((srcW / sampleSize) > maxDimensionPx * 2 || (srcH / sampleSize) > maxDimensionPx * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
            val maxSide = maxOf(decoded.width, decoded.height)
            val scaled = if (maxSide > maxDimensionPx) {
                val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
                val newW = (decoded.width * ratio).toInt().coerceAtLeast(1)
                val newH = (decoded.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, newW, newH, true)
            } else {
                decoded
            }

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
            if (scaled !== decoded) decoded.recycle()
            scaled.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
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
     * Supprime automatiquement les fichiers image locaux expirés (bon_reel_* et colis_*)
     * de 40 jours ou plus (ou non référencés), ainsi que les reçus temporaires en cache (> 7 jours).
     * Retourne l'ensemble des chemins absolus supprimés.
     */
    fun cleanupExpiredParcelPhotos(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        activeLocalPaths: Set<String> = emptySet()
    ): Set<String> {
        val deletedPaths = mutableSetOf<String>()
        try {
            val dir = File(context.filesDir, "voucher_photos")
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    val isVoucherPhoto = file.isFile &&
                        (file.name.startsWith("colis_") || file.name.startsWith("bon_reel_"))
                    if (isVoucherPhoto &&
                        !activeLocalPaths.contains(file.absolutePath) &&
                        isParcelPhotoExpired(file, nowMs)
                    ) {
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
        val file = File(photosDir(context), "${prefix}_${System.currentTimeMillis()}_${System.nanoTime() % 10000}.jpg")
        return try {
            val stream = context.contentResolver.openInputStream(uri)
            if (stream == null) {
                file.delete()
                return null
            }
            stream.use { input ->
                FileOutputStream(file).use { output ->
                    input.copyTo(output)
                }
            }
            if (!file.exists() || file.length() <= 0L) {
                file.delete()
                return null
            }
            file.absolutePath
        } catch (_: Exception) {
            if (file.exists()) file.delete()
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
