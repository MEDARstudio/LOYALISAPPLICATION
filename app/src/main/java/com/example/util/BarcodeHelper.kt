package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.nio.ByteBuffer
import java.util.EnumMap

/**
 * High-performance barcode utility for generating real, standard Code 128 1D barcodes
 * and QR codes, and decoding them in real-time from CameraX frames or Bitmaps.
 */
object BarcodeHelper {

    private val reader = MultiFormatReader().apply {
        val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
            put(
                DecodeHintType.POSSIBLE_FORMATS,
                listOf(
                    BarcodeFormat.CODE_128,
                    BarcodeFormat.CODE_39,
                    BarcodeFormat.QR_CODE,
                    BarcodeFormat.EAN_13,
                    BarcodeFormat.UPC_A
                )
            )
            put(DecodeHintType.TRY_HARDER, true)
        }
        setHints(hints)
    }

    /**
     * Generates a standard, crisp 1D Code 128 barcode Bitmap for physical scanners,
     * thermal printers, and smartphone cameras.
     */
    fun generateCode128Bitmap(
        content: String,
        width: Int = 600,
        height: Int = 160
    ): Bitmap {
        val safeText = content.trim().ifBlank { "LOYALIS" }
        return try {
            val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
                put(EncodeHintType.MARGIN, 2)
            }
            val bitMatrix = MultiFormatWriter().encode(
                safeText,
                BarcodeFormat.CODE_128,
                width,
                height,
                hints
            )
            val matrixWidth = bitMatrix.width
            val matrixHeight = bitMatrix.height
            val pixels = IntArray(matrixWidth * matrixHeight)
            for (y in 0 until matrixHeight) {
                val offset = y * matrixWidth
                for (x in 0 until matrixWidth) {
                    pixels[offset + x] = if (bitMatrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(pixels, matrixWidth, matrixHeight, Bitmap.Config.ARGB_8888)
        } catch (_: Exception) {
            // Fallback to internal Code128Encoder if needed
            val bits = Code128Encoder.encode(safeText)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            val paint = android.graphics.Paint().apply { color = Color.BLACK }
            val moduleWidth = width.toFloat() / bits.size.toFloat()
            for (i in bits.indices) {
                if (bits[i]) {
                    canvas.drawRect(i * moduleWidth, 0f, (i + 1) * moduleWidth, height.toFloat(), paint)
                }
            }
            bmp
        }
    }

    /**
     * Generates a high-resolution QR Code Bitmap.
     */
    fun generateQrCodeBitmap(
        content: String,
        size: Int = 300
    ): Bitmap {
        val safeText = content.trim().ifBlank { "LOYALIS" }
        return try {
            val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
                put(EncodeHintType.MARGIN, 1)
            }
            val bitMatrix = MultiFormatWriter().encode(
                safeText,
                BarcodeFormat.QR_CODE,
                size,
                size,
                hints
            )
            val pixels = IntArray(size * size)
            for (y in 0 until size) {
                val offset = y * size
                for (x in 0 until size) {
                    pixels[offset + x] = if (bitMatrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        } catch (_: Exception) {
            Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
            }
        }
    }

    /**
     * Decodes a barcode or QR code from a CameraX [ImageProxy].
     */
    fun decodeFromImageProxy(imageProxy: ImageProxy): String? {
        val plane = imageProxy.planes.firstOrNull() ?: return null
        val buffer: ByteBuffer = plane.buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)

        val width = imageProxy.width
        val height = imageProxy.height

        val source = PlanarYUVLuminanceSource(
            bytes,
            width,
            height,
            0,
            0,
            width,
            height,
            false
        )
        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))

        return synchronized(reader) {
            try {
                val result = reader.decodeWithState(binaryBitmap)
                result.text
            } catch (_: Exception) {
                null
            } finally {
                reader.reset()
            }
        }
    }

    /**
     * Decodes a barcode or QR code from a [Bitmap] (e.g. from gallery or screenshot).
     */
    fun decodeFromBitmap(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val source = RGBLuminanceSource(width, height, pixels)
        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))

        return synchronized(reader) {
            try {
                val result = reader.decodeWithState(binaryBitmap)
                result.text
            } catch (_: Exception) {
                null
            } finally {
                reader.reset()
            }
        }
    }

    /**
     * Cleans up and extracts the actual tracking number from any raw scanned text.
     * Handles:
     * - "LT-001001" -> "LT-001001"
     * - "LOYALIS-LT-001001" -> "LT-001001"
     * - "LTB1:3FA89C21:LT-001001" -> "LT-001001"
     * - "001001" -> "001001"
     */
    fun extractTrackingNumber(scannedText: String): String {
        val trimmed = scannedText.trim()
        if (trimmed.startsWith("LTB1:")) {
            val parts = trimmed.split(":")
            if (parts.size >= 3) {
                return parts.subList(2, parts.size).joinToString(":")
            }
        }
        if (trimmed.startsWith("LOYALIS-", ignoreCase = true)) {
            return trimmed.substring("LOYALIS-".length).trim()
        }
        if (trimmed.startsWith("LOYALIS_", ignoreCase = true)) {
            return trimmed.substring("LOYALIS_".length).trim()
        }
        return trimmed
    }
}
