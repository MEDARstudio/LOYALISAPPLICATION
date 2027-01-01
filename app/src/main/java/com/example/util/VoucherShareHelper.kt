package com.example.util

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.model.AgencyConfig
import com.example.data.model.Voucher
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class VoucherImageFormat(val label: String, val shortDesc: String) {
    TICKET_THERMIQUE("Petit Ticket Thermique", "Format 58/80mm pour imprimantes à rouleau"),
    BON_STANDARD("Bon d'Expédition Standard", "Format carte commerciale haute qualité"),
    DOCUMENT_A4("Document Format A4", "Grand format officiel complet A4")
}

object VoucherShareHelper {

    /**
     * Format 1 : Petit Ticket Thermique (58mm / 80mm).
     * Format vertical compact et épuré, parfait pour les imprimantes de caisse à chaud
     * et l'envoi rapide par WhatsApp.
     */
    fun generateReceiptTicketBitmap(
        context: Context,
        voucher: Voucher,
        config: AgencyConfig,
        canSeeAmounts: Boolean = !voucher.amountsHidden
    ): Bitmap {
        val showAmounts = canSeeAmounts && !voucher.amountsHidden
        val scale = 2f
        val width = 640
        val height = 1200
        val bitmap = Bitmap.createBitmap((width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = true
            isDither = true
        }

        // Bordure fine extérieure
        paint.color = Color.rgb(30, 41, 59)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        canvas.drawRoundRect(RectF(14f, 14f, width - 14f, height - 14f), 16f, 16f, paint)

        // En-tête société
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(249, 115, 22) // Safety Orange
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 28f
        canvas.drawText("LOYALIS TRANS", width / 2f, 54f, paint)

        paint.color = Color.rgb(15, 23, 42)
        paint.textSize = 12.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("TRANSPORT & MESSAGERIE INTERNATIONALE", width / 2f, 76f, paint)

        paint.color = Color.rgb(100, 116, 139)
        paint.textSize = 11f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("Casablanca • Agadir • France • International", width / 2f, 96f, paint)

        // Ligne pointillée
        paint.style = Paint.Style.STROKE
        paint.color = Color.rgb(203, 213, 225)
        paint.strokeWidth = 1.5f
        paint.pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
        canvas.drawLine(28f, 112f, width - 28f, 112f, paint)
        paint.pathEffect = null

        // QR Code officiel scannable haute définition
        val qrBitmap = BarcodeHelper.generateQrCodeBitmap(voucher.trackingNumber, 400)
        val qrSize = 100f
        val qrRect = RectF((width - qrSize) / 2f, 118f, (width + qrSize) / 2f, 118f + qrSize)
        canvas.drawBitmap(qrBitmap, null, qrRect, paint)
        qrBitmap.recycle()

        // N° de Suivi clair et date
        paint.color = Color.rgb(15, 23, 42)
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        paint.textSize = 16f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("N° #${voucher.trackingNumber}", width / 2f, 226f, paint)

        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRENCH).format(Date(voucher.createdAt))
        paint.color = Color.rgb(100, 116, 139)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 11f
        canvas.drawText("Date : $dateStr", width / 2f, 244f, paint)

        // Trajet Banner (Départ -> Destination)
        val routeBox = RectF(28f, 258f, width - 28f, 308f)
        paint.color = Color.rgb(15, 23, 42)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(routeBox, 8f, 8f, paint)

        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.rgb(203, 213, 225)
        paint.textSize = 10f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("DÉPART", 42f, 276f, paint)
        paint.color = Color.WHITE
        paint.textSize = 15f
        canvas.drawText(voucher.departureCity.uppercase(), 42f, 298f, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(249, 115, 22)
        paint.textSize = 18f
        canvas.drawText("➔", width / 2f, 292f, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.rgb(203, 213, 225)
        paint.textSize = 10f
        canvas.drawText("DESTINATION", width - 42f, 276f, paint)
        paint.color = Color.rgb(249, 115, 22)
        paint.textSize = 15f
        canvas.drawText(voucher.destinationCity.uppercase(), width - 42f, 298f, paint)

        // Expéditeur & Destinataire
        var curY = 332f
        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.rgb(15, 23, 42)
        paint.textSize = 13f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("EXPÉDITEUR :", 32f, curY, paint)
        paint.typeface = Typeface.DEFAULT
        paint.color = Color.BLACK
        canvas.drawText(voucher.senderName, 145f, curY, paint)

        curY += 20f
        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 12f
        val cinInfo = buildString {
            if (voucher.senderCin.isNotBlank()) append(" • CIN: ${voucher.senderCin}")
            if (voucher.pickupCin.isNotBlank()) append(" • Retrait: ${voucher.pickupCin}")
        }
        canvas.drawText("Tél: ${voucher.senderPhone}$cinInfo", 32f, curY, paint)

        curY += 28f
        paint.color = Color.rgb(234, 88, 12)
        paint.textSize = 13f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("DESTINATAIRE :", 32f, curY, paint)
        paint.typeface = Typeface.DEFAULT
        paint.color = Color.BLACK
        canvas.drawText(voucher.recipientName, 155f, curY, paint)

        curY += 20f
        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 12f
        canvas.drawText("Tél: ${voucher.recipientPhone}${if (voucher.recipientAddress.isNotBlank()) " • ${voucher.recipientAddress}" else ""}", 32f, curY, paint)

        // Séparateur pointillé
        curY += 22f
        paint.style = Paint.Style.STROKE
        paint.color = Color.rgb(226, 232, 240)
        paint.pathEffect = DashPathEffect(floatArrayOf(5f, 5f), 0f)
        canvas.drawLine(28f, curY, width - 28f, curY, paint)
        paint.pathEffect = null

        // Détail des colis
        curY += 26f
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(15, 23, 42)
        paint.textSize = 13f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("DÉTAIL DU CHARGEMENT :", 32f, curY, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.rgb(249, 115, 22)
        canvas.drawText("${voucher.totalColis} colis • ${voucher.totalWeightKg} kg", width - 32f, curY, paint)

        val items = voucher.parseItems()
        paint.textAlign = Paint.Align.LEFT
        curY += 22f
        items.take(4).forEachIndexed { i, itm ->
            paint.color = Color.rgb(51, 65, 85)
            paint.textSize = 11.5f
            paint.typeface = Typeface.DEFAULT
            val label = "${i + 1}. ${itm.quantity}x ${itm.nature} (${itm.weightKg} kg)"
            canvas.drawText(label, 36f, curY, paint)

            paint.textAlign = Paint.Align.RIGHT
            paint.color = Color.rgb(15, 23, 42)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(if (showAmounts) Formatters.formatCurrency(itm.price, voucher.currency) else "—", width - 36f, curY, paint)
            paint.textAlign = Paint.Align.LEFT
            curY += 18f
        }

        // Encadré financier
        curY += 12f
        val finCard = RectF(28f, curY, width - 28f, curY + 120f)
        paint.color = Color.rgb(248, 250, 252)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(finCard, 10f, 10f, paint)

        paint.color = Color.rgb(249, 115, 22)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        canvas.drawRoundRect(finCard, 10f, 10f, paint)

        paint.style = Paint.Style.FILL
        var fY = curY + 30f
        if (showAmounts) {
            paint.color = Color.rgb(15, 23, 42)
            paint.textSize = 15f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("TOTAL À RÉGLER :", 46f, fY, paint)

            paint.textAlign = Paint.Align.RIGHT
            paint.color = Color.rgb(234, 88, 12)
            paint.textSize = 22f
            canvas.drawText(Formatters.formatCurrency(voucher.totalPrice, voucher.currency), width - 46f, fY, paint)

            paint.textAlign = Paint.Align.LEFT
            fY += 26f
            paint.color = Color.rgb(71, 85, 105)
            paint.textSize = 13f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("Avance versée :", 46f, fY, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = Color.rgb(16, 185, 129)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(Formatters.formatCurrency(voucher.advanceAmount, voucher.currency), width - 46f, fY, paint)

            paint.textAlign = Paint.Align.LEFT
            fY += 26f
            paint.color = Color.rgb(71, 85, 105)
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("Reste à la livraison :", 46f, fY, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = if (voucher.remainingAmount > Voucher.MONEY_EPSILON && !voucher.isPaid) Color.rgb(225, 29, 72) else Color.rgb(16, 185, 129)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(Formatters.formatCurrency(voucher.remainingAmount, voucher.currency), width - 46f, fY, paint)
        } else {
            fY += 26f
            paint.textAlign = Paint.Align.CENTER
            val normPay = Voucher.normalizePaymentStatus(voucher.paymentStatus)
            val (badgeText, badgeColor) = when (normPay) {
                "PAYE" -> "PAYÉ" to Color.rgb(16, 185, 129)
                "AVANCE" -> "AVANCE" to Color.rgb(217, 119, 6)
                else -> "NON PAYÉ" to Color.rgb(225, 29, 72)
            }
            paint.color = badgeColor
            paint.textSize = 20f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(badgeText, width / 2f, fY, paint)
            fY += 26f
        }

        fY += 24f
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(100, 116, 139)
        paint.textSize = 11f
        paint.typeface = Typeface.DEFAULT
        val payLabel = when (Voucher.normalizePaymentStatus(voucher.paymentStatus)) {
            "PAYE" -> "PAYÉ TOTALEMENT"
            "AVANCE" -> "AVANCE VERSÉE"
            else -> "PORT DÛ (À RÉGLER À DESTINATION)"
        }
        canvas.drawText("Statut : $payLabel • Mode : ${voucher.paymentMethod}", width / 2f, fY, paint)

        // Zone Cachet Officiel Société (Aspect Ratio conservé, sans déformation)
        curY = finCard.bottom + 20f
        val stampTargetW = 280f
        val stampTargetH = 90f
        val stampLeft = (width - stampTargetW) / 2f
        val stampRect = RectF(stampLeft, curY, stampLeft + stampTargetW, curY + stampTargetH)

        // Cadre en pointillé discret pour le cachet
        paint.style = Paint.Style.STROKE
        paint.color = Color.rgb(226, 232, 240)
        paint.strokeWidth = 1f
        paint.pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
        canvas.drawRoundRect(stampRect, 6f, 6f, paint)
        paint.pathEffect = null

        // Dessin du cachet officiel
        try {
            val stampBmp = BitmapFactory.decodeResource(context.resources, R.drawable.cachet_societe)
            if (stampBmp != null) {
                val ratio = stampBmp.width.toFloat() / stampBmp.height.toFloat()
                val realH = stampTargetW / ratio
                val drawTop = stampRect.centerY() - (realH / 2f)
                val dest = RectF(stampLeft, drawTop, stampLeft + stampTargetW, drawTop + realH)
                paint.style = Paint.Style.FILL
                canvas.drawBitmap(stampBmp, null, dest, paint)
                stampBmp.recycle()
            }
        } catch (_: Exception) {
        }

        // QR Code de traçabilité haute définition en bas
        val bottomQrSize = 75f
        val bottomQrBitmap = BarcodeHelper.generateQrCodeBitmap(voucher.trackingNumber, 300)
        val qrLeft = (width - bottomQrSize) / 2f
        val qrTop = curY + stampTargetH + 16f
        canvas.drawBitmap(bottomQrBitmap, null, RectF(qrLeft, qrTop, qrLeft + bottomQrSize, qrTop + bottomQrSize), paint)
        bottomQrBitmap.recycle()

        // Coordonnées du siège équilibrées et centrées en bas avec marge généreuse
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 10.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("LOYALIS TRANS • Casablanca - Siège Social", width / 2f, height - 60f, paint)

        paint.color = Color.rgb(100, 116, 139)
        paint.textSize = 10f
        paint.typeface = Typeface.DEFAULT
        val ticketAddr = config.agencyAddress.ifBlank { "Quartier Al-Oussra Lot. Marbouha, Rue 7 N°16, Aïn Chock, Casablanca" }
        val ticketPhone = config.agencyPhone.ifBlank { "+212 781-612019" }
        val ticketEmail = config.managerEmail.ifBlank { "loyalistrans@gmail.com" }
        canvas.drawText(ticketAddr, width / 2f, height - 44f, paint)
        canvas.drawText("Tél: $ticketPhone • $ticketEmail", width / 2f, height - 28f, paint)

        return bitmap
    }

    /**
     * Format 2 : Bon d'Expédition Standard Commercial (Haute Qualité 1200x1650).
     * Carte commerciale avec logo officiel, détail complet des colis, encadrés
     * expéditeur/destinataire et cachet officiel haute fidélité.
     */
    fun generateStandardBonBitmap(
        context: Context,
        voucher: Voucher,
        config: AgencyConfig,
        canSeeAmounts: Boolean = !voucher.amountsHidden
    ): Bitmap {
        val showAmounts = canSeeAmounts && !voucher.amountsHidden
        val scale = 1.5f
        val width = 1200
        val height = 1650
        val bitmap = Bitmap.createBitmap((width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = true
            isDither = true
        }

        // Bordure générale
        paint.color = Color.rgb(15, 23, 42)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        canvas.drawRoundRect(RectF(24f, 24f, width - 24f, height - 24f), 24f, 24f, paint)

        // Bande supérieure Orange
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(249, 115, 22)
        canvas.drawRoundRect(RectF(24f, 24f, width - 24f, 150f), 24f, 24f, paint)
        canvas.drawRect(RectF(24f, 90f, width - 24f, 150f), paint)

        // Logo de la société dans l'en-tête
        try {
            val logoBmp = BitmapFactory.decodeResource(context.resources, R.drawable.logo_app)
            if (logoBmp != null) {
                val logoRect = RectF(50f, 44f, 136f, 130f)
                canvas.drawBitmap(logoBmp, null, logoRect, paint)
                logoBmp.recycle()
            }
        } catch (_: Exception) {
        }

        // Titre dans l'en-tête
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 42f
        canvas.drawText("LOYALIS TRANS", 154f, 85f, paint)

        paint.textSize = 17f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("TRANSPORT NATIONAL & INTERNATIONAL • FRET & MESSAGERIE", 154f, 116f, paint)

        // QR Code officiel scannable haute résolution
        val qrBitmap = BarcodeHelper.generateQrCodeBitmap(voucher.trackingNumber, 320)
        val qrRect = RectF(width - 190f, 160f, width - 60f, 290f)
        canvas.drawBitmap(qrBitmap, null, qrRect, paint)
        qrBitmap.recycle()

        paint.color = Color.rgb(15, 23, 42)
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        paint.textSize = 20f
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("RÉCÉPISSÉ D'EXPÉDITION N° #${voucher.trackingNumber}", 60f, 310f, paint)

        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRENCH).format(Date(voucher.createdAt))
        paint.color = Color.rgb(100, 116, 139)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 14f
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Émis le : $dateStr", width - 60f, 310f, paint)

        // Trajet Banner (Départ -> Destination)
        val routeBox = RectF(60f, 335f, width - 60f, 415f)
        paint.color = Color.rgb(15, 23, 42)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(routeBox, 14f, 14f, paint)

        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.rgb(148, 163, 184)
        paint.textSize = 13f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("VILLE DE DÉPART", 90f, 365f, paint)
        paint.color = Color.WHITE
        paint.textSize = 24f
        canvas.drawText(voucher.departureCity.uppercase(), 90f, 396f, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(249, 115, 22)
        paint.textSize = 30f
        canvas.drawText("➔", width / 2f, 388f, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.rgb(148, 163, 184)
        paint.textSize = 13f
        canvas.drawText("VILLE D'ARRIVÉE", width - 90f, 365f, paint)
        paint.color = Color.rgb(249, 115, 22)
        paint.textSize = 24f
        canvas.drawText(voucher.destinationCity.uppercase(), width - 90f, 396f, paint)

        // Deux encadrés côte à côte : Expéditeur & Destinataire
        val boxWidth = (width - 140f) / 2f
        val partiesTop = 440f
        val partiesHeight = 160f

        // Expéditeur
        val senderBox = RectF(60f, partiesTop, 60f + boxWidth, partiesTop + partiesHeight)
        paint.color = Color.rgb(248, 250, 252)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(senderBox, 12f, 12f, paint)
        paint.color = Color.rgb(226, 232, 240)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        canvas.drawRoundRect(senderBox, 12f, 12f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.rgb(15, 23, 42)
        paint.textSize = 14f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("COORDONNÉES EXPÉDITEUR", 80f, partiesTop + 32f, paint)
        paint.textSize = 18f
        paint.color = Color.BLACK
        canvas.drawText(voucher.senderName, 80f, partiesTop + 64f, paint)
        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 15f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("Tél: ${voucher.senderPhone}", 80f, partiesTop + 96f, paint)
        if (voucher.senderCin.isNotBlank()) {
            canvas.drawText("CIN / RC: ${voucher.senderCin}", 80f, partiesTop + 124f, paint)
        }

        // Destinataire
        val recipientBox = RectF(width - 60f - boxWidth, partiesTop, width - 60f, partiesTop + partiesHeight)
        paint.color = Color.rgb(248, 250, 252)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(recipientBox, 12f, 12f, paint)
        paint.color = Color.rgb(226, 232, 240)
        paint.style = Paint.Style.STROKE
        canvas.drawRoundRect(recipientBox, 12f, 12f, paint)

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(234, 88, 12)
        paint.textSize = 14f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("COORDONNÉES DESTINATAIRE", recipientBox.left + 20f, partiesTop + 32f, paint)
        paint.textSize = 18f
        paint.color = Color.BLACK
        canvas.drawText(voucher.recipientName, recipientBox.left + 20f, partiesTop + 64f, paint)
        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 15f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("Tél: ${voucher.recipientPhone}", recipientBox.left + 20f, partiesTop + 96f, paint)
        if (voucher.recipientAddress.isNotBlank()) {
            val addr = if (voucher.recipientAddress.length > 32) voucher.recipientAddress.take(30) + "..." else voucher.recipientAddress
            canvas.drawText("Adresse: $addr", recipientBox.left + 20f, partiesTop + 124f, paint)
        }
        if (voucher.pickupCin.isNotBlank()) {
            paint.color = Color.rgb(5, 150, 105)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("CIN Retrait: ${voucher.pickupCin}", recipientBox.left + 20f, partiesTop + 150f, paint)
            paint.typeface = Typeface.DEFAULT
        }

        // Tableau détaillé des colis
        var tableY = partiesTop + partiesHeight + 35f
        paint.color = Color.rgb(15, 23, 42)
        paint.textSize = 16f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("DÉTAIL DES COLIS & MARCHANDISES :", 60f, tableY, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.rgb(249, 115, 22)
        canvas.drawText("${voucher.totalColis} colis • Total : ${voucher.totalWeightKg} kg", width - 60f, tableY, paint)

        tableY += 15f
        val tableHeader = RectF(60f, tableY, width - 60f, tableY + 36f)
        paint.color = Color.rgb(241, 245, 249)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(tableHeader, 6f, 6f, paint)

        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 13f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("N°", 80f, tableY + 24f, paint)
        canvas.drawText("NATURE / TYPE COLIS", 140f, tableY + 24f, paint)
        canvas.drawText("POIDS", 620f, tableY + 24f, paint)
        canvas.drawText("QTÉ", 780f, tableY + 24f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("MONTANT (€)", width - 80f, tableY + 24f, paint)

        val items = voucher.parseItems()
        var rowY = tableY + 36f
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = Typeface.DEFAULT
        items.take(5).forEachIndexed { index, item ->
            rowY += 34f
            paint.color = Color.rgb(30, 41, 59)
            paint.textSize = 14f
            canvas.drawText("${index + 1}", 80f, rowY, paint)
            canvas.drawText(item.nature, 140f, rowY, paint)
            canvas.drawText("${item.weightKg} kg", 620f, rowY, paint)
            canvas.drawText("${item.quantity}", 780f, rowY, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(if (showAmounts) Formatters.formatCurrency(item.price, voucher.currency) else "—", width - 80f, rowY, paint)
            paint.textAlign = Paint.Align.LEFT
            paint.typeface = Typeface.DEFAULT

            // Ligne de séparation
            paint.color = Color.rgb(241, 245, 249)
            paint.strokeWidth = 1f
            paint.style = Paint.Style.STROKE
            canvas.drawLine(60f, rowY + 10f, width - 60f, rowY + 10f, paint)
            paint.style = Paint.Style.FILL
        }

        // Encadré Facturation & Reste à Payer
        val finTop = rowY + 35f
        val finBox = RectF(60f, finTop, width - 60f, finTop + 150f)
        paint.color = Color.rgb(248, 250, 252)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(finBox, 14f, 14f, paint)
        paint.color = Color.rgb(249, 115, 22)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        canvas.drawRoundRect(finBox, 14f, 14f, paint)

        paint.style = Paint.Style.FILL
        var fY = finTop + 40f
        if (showAmounts) {
            paint.color = Color.rgb(15, 23, 42)
            paint.textSize = 18f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("PRIX TOTAL DU TRANSPORT :", 90f, fY, paint)

            paint.textAlign = Paint.Align.RIGHT
            paint.color = Color.rgb(234, 88, 12)
            paint.textSize = 30f
            canvas.drawText(Formatters.formatCurrency(voucher.totalPrice, voucher.currency), width - 90f, fY, paint)

            paint.textAlign = Paint.Align.LEFT
            fY += 36f
            paint.color = Color.rgb(71, 85, 105)
            paint.textSize = 16f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("Avance perçue à l'expédition :", 90f, fY, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = Color.rgb(16, 185, 129)
            paint.textSize = 20f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(Formatters.formatCurrency(voucher.advanceAmount, voucher.currency), width - 90f, fY, paint)

            paint.textAlign = Paint.Align.LEFT
            fY += 36f
            paint.color = Color.rgb(71, 85, 105)
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("Reste à recouvrer à la livraison :", 90f, fY, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = if (voucher.remainingAmount > Voucher.MONEY_EPSILON && !voucher.isPaid) Color.rgb(225, 29, 72) else Color.rgb(16, 185, 129)
            paint.textSize = 22f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(Formatters.formatCurrency(voucher.remainingAmount, voucher.currency), width - 90f, fY, paint)
        } else {
            paint.textAlign = Paint.Align.CENTER
            val normPay = Voucher.normalizePaymentStatus(voucher.paymentStatus)
            val (badgeText, badgeColor) = when (normPay) {
                "PAYE" -> "PAYÉ" to Color.rgb(16, 185, 129)
                "AVANCE" -> "AVANCE" to Color.rgb(217, 119, 6)
                else -> "NON PAYÉ" to Color.rgb(225, 29, 72)
            }
            paint.color = badgeColor
            paint.textSize = 28f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(badgeText, width / 2f, finTop + 82f, paint)
        }

        // Zone Cachet & Signature Société Unique
        val stampTop = finTop + 175f
        val stampBoxW = 420f
        val stampBoxH = 135f
        val stampLeft = width - 60f - stampBoxW
        val stampBox = RectF(stampLeft, stampTop, stampLeft + stampBoxW, stampTop + stampBoxH)

        paint.color = Color.rgb(248, 250, 252)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(stampBox, 8f, 8f, paint)

        paint.color = Color.rgb(203, 213, 225)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        canvas.drawRoundRect(stampBox, 8f, 8f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(100, 116, 139)
        paint.textSize = 12f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Cachet & Signature Société LOYALIS TRANS", stampBox.centerX(), stampTop + 20f, paint)

        // Dessin du cachet officiel proportionnel (sans déformation)
        try {
            val stampBmp = BitmapFactory.decodeResource(context.resources, R.drawable.cachet_societe)
            if (stampBmp != null) {
                val ratio = stampBmp.width.toFloat() / stampBmp.height.toFloat()
                val targetW = stampBoxW - 40f
                val targetH = targetW / ratio
                val drawY = stampBox.centerY() - (targetH / 2f) + 6f
                val dest = RectF(stampBox.centerX() - (targetW / 2f), drawY, stampBox.centerX() + (targetW / 2f), drawY + targetH)
                canvas.drawBitmap(stampBmp, null, dest, paint)
                stampBmp.recycle()
            }
        } catch (_: Exception) {
        }

        // Mention légale à gauche du cachet
        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.rgb(100, 116, 139)
        paint.textSize = 12.5f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("• Marchandises transportées sous la responsabilité du client.", 60f, stampTop + 35f, paint)
        canvas.drawText("• Vérifiez l'état et le nombre de vos colis dès la réception.", 60f, stampTop + 60f, paint)
        canvas.drawText("• Conservez ce récépissé jusqu'à la livraison complète.", 60f, stampTop + 85f, paint)

        // Pied de page : Infos société aérées, centrées et équilibrées avec espace
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(15, 23, 42)
        paint.textSize = 14f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("AGENCE & SIÈGE OFFICIEL LOYALIS TRANS", width / 2f, height - 76f, paint)

        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 12.5f
        paint.typeface = Typeface.DEFAULT
        val bonAddr = config.agencyAddress.ifBlank { "Quartier Al-Oussra Lotissement Marbouha, Rue 7 N°16, Aïn Chock, Casablanca" }
        val bonPhone = config.agencyPhone.ifBlank { "+212 781-612019" }
        val bonEmail = config.managerEmail.ifBlank { "loyalistrans@gmail.com" }
        canvas.drawText(bonAddr, width / 2f, height - 52f, paint)

        paint.color = Color.rgb(100, 116, 139)
        paint.textSize = 12f
        canvas.drawText("Tél: $bonPhone  •  Email: $bonEmail  •  Opérateurs Casablanca, Agadir & France", width / 2f, height - 32f, paint)

        return bitmap
    }

    /**
     * Format 3 : Format A4 Officiel Image (1240 x 1754 px à 150 DPI).
     * Exacte proportion A4 légale pour archivage, partage PDF/Image officiel.
     */
    fun generateA4DocumentBitmap(
        context: Context,
        voucher: Voucher,
        config: AgencyConfig,
        canSeeAmounts: Boolean = !voucher.amountsHidden
    ): Bitmap {
        val showAmounts = canSeeAmounts && !voucher.amountsHidden
        val scale = 1.5f
        val width = 1240
        val height = 1754
        val bitmap = Bitmap.createBitmap((width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = true
            isDither = true
        }

        // Bordure double A4 élégante
        paint.color = Color.rgb(15, 23, 42)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        canvas.drawRect(RectF(30f, 30f, width - 30f, height - 30f), paint)
        paint.strokeWidth = 1f
        canvas.drawRect(RectF(36f, 36f, width - 36f, height - 36f), paint)

        // En-tête A4 formel
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(249, 115, 22)
        canvas.drawRect(RectF(36f, 36f, width - 36f, 130f), paint)

        // Logo
        try {
            val logoBmp = BitmapFactory.decodeResource(context.resources, R.drawable.logo_app)
            if (logoBmp != null) {
                canvas.drawBitmap(logoBmp, null, RectF(60f, 48f, 132f, 120f), paint)
                logoBmp.recycle()
            }
        } catch (_: Exception) {
        }

        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 38f
        canvas.drawText("LOYALIS TRANS", 150f, 85f, paint)

        paint.textSize = 15f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("SOCIÉTÉ DE TRANSPORT DE MARCHANDISES & MESSAGERIE INTERNATIONALE", 150f, 114f, paint)

        // QR Code officiel scannable haute résolution
        val qrBmp = BarcodeHelper.generateQrCodeBitmap(voucher.trackingNumber, 320)
        val qrRect = RectF(width - 180f, 140f, width - 60f, 260f)
        canvas.drawBitmap(qrBmp, null, qrRect, paint)
        qrBmp.recycle()

        paint.color = Color.rgb(15, 23, 42)
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        paint.textSize = 18f
        canvas.drawText("DOCUMENT OFFICIEL DE TRANSPORT N° #${voucher.trackingNumber}", 60f, 275f, paint)

        val dateStr = SimpleDateFormat("dd/MM/yyyy à HH:mm", Locale.FRENCH).format(Date(voucher.createdAt))
        paint.color = Color.rgb(100, 116, 139)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 13.5f
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Date d'émission : $dateStr", width - 60f, 275f, paint)

        // Ligne de trajet
        val routeBox = RectF(60f, 295f, width - 60f, 365f)
        paint.color = Color.rgb(241, 245, 249)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(routeBox, 8f, 8f, paint)

        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.rgb(100, 116, 139)
        paint.textSize = 12f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("POINT DE DÉPART :", 80f, 322f, paint)
        paint.color = Color.rgb(15, 23, 42)
        paint.textSize = 20f
        canvas.drawText(voucher.departureCity.uppercase(), 80f, 350f, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(249, 115, 22)
        paint.textSize = 26f
        canvas.drawText("➔", width / 2f, 344f, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.rgb(100, 116, 139)
        paint.textSize = 12f
        canvas.drawText("DESTINATION FINALE :", width - 80f, 322f, paint)
        paint.color = Color.rgb(249, 115, 22)
        paint.textSize = 20f
        canvas.drawText(voucher.destinationCity.uppercase(), width - 80f, 350f, paint)

        // Expéditeur & Destinataire
        val partiesTop = 390f
        val boxW = (width - 150f) / 2f
        val boxH = 175f

        // Expéditeur
        val sBox = RectF(60f, partiesTop, 60f + boxW, partiesTop + boxH)
        paint.color = Color.rgb(248, 250, 252)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(sBox, 8f, 8f, paint)
        paint.color = Color.rgb(203, 213, 225)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        canvas.drawRoundRect(sBox, 8f, 8f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.rgb(15, 23, 42)
        paint.textSize = 14f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("EXPÉDITEUR (DONNEUR D'ORDRE)", 80f, partiesTop + 30f, paint)
        paint.textSize = 19f
        paint.color = Color.BLACK
        canvas.drawText(voucher.senderName, 80f, partiesTop + 65f, paint)
        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 15f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("Téléphone : ${voucher.senderPhone}", 80f, partiesTop + 98f, paint)
        if (voucher.senderCin.isNotBlank()) canvas.drawText("CIN / RC : ${voucher.senderCin}", 80f, partiesTop + 128f, paint)
        if (voucher.senderAddress.isNotBlank()) canvas.drawText("Adresse : ${voucher.senderAddress}", 80f, partiesTop + 154f, paint)

        // Destinataire
        val rBox = RectF(width - 60f - boxW, partiesTop, width - 60f, partiesTop + boxH)
        paint.color = Color.rgb(248, 250, 252)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(rBox, 8f, 8f, paint)
        paint.color = Color.rgb(203, 213, 225)
        paint.style = Paint.Style.STROKE
        canvas.drawRoundRect(rBox, 8f, 8f, paint)

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(234, 88, 12)
        paint.textSize = 14f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("DESTINATAIRE (RÉCEPTIONNAIRE)", rBox.left + 20f, partiesTop + 30f, paint)
        paint.textSize = 19f
        paint.color = Color.BLACK
        canvas.drawText(voucher.recipientName, rBox.left + 20f, partiesTop + 65f, paint)
        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 15f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("Téléphone : ${voucher.recipientPhone}", rBox.left + 20f, partiesTop + 98f, paint)
        if (voucher.recipientAddress.isNotBlank()) canvas.drawText("Adresse : ${voucher.recipientAddress}", rBox.left + 20f, partiesTop + 128f, paint)
        if (voucher.pickupCin.isNotBlank()) {
            paint.color = Color.rgb(5, 150, 105)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("CIN Retrait : ${voucher.pickupCin}", rBox.left + 20f, partiesTop + 154f, paint)
            paint.typeface = Typeface.DEFAULT
        }

        // Table A4 des articles
        var tY = partiesTop + boxH + 40f
        paint.color = Color.rgb(15, 23, 42)
        paint.textSize = 16f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("BORDEREAU DÉTAILLÉ DU CONTENU EXPÉDIÉ :", 60f, tY, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.rgb(249, 115, 22)
        canvas.drawText("${voucher.totalColis} colis • Poids total : ${voucher.totalWeightKg} kg", width - 60f, tY, paint)

        tY += 16f
        val tHead = RectF(60f, tY, width - 60f, tY + 36f)
        paint.color = Color.rgb(241, 245, 249)
        paint.style = Paint.Style.FILL
        canvas.drawRect(tHead, paint)

        paint.textAlign = Paint.Align.LEFT
        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 13f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Ligne", 75f, tY + 24f, paint)
        canvas.drawText("Désignation / Type de Colis", 150f, tY + 24f, paint)
        canvas.drawText("Poids (kg)", 650f, tY + 24f, paint)
        canvas.drawText("Quantité", 820f, tY + 24f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("Prix (€)", width - 75f, tY + 24f, paint)

        val items = voucher.parseItems()
        var rY = tY + 36f
        items.take(7).forEachIndexed { i, itm ->
            rY += 34f
            paint.textAlign = Paint.Align.LEFT
            paint.color = Color.rgb(30, 41, 59)
            paint.textSize = 14f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("${i + 1}", 75f, rY, paint)
            canvas.drawText(itm.nature, 150f, rY, paint)
            canvas.drawText("${itm.weightKg} kg", 650f, rY, paint)
            canvas.drawText("${itm.quantity}", 820f, rY, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(if (showAmounts) Formatters.formatCurrency(itm.price, voucher.currency) else "—", width - 75f, rY, paint)

            paint.color = Color.rgb(226, 232, 240)
            paint.strokeWidth = 1f
            paint.style = Paint.Style.STROKE
            canvas.drawLine(60f, rY + 10f, width - 60f, rY + 10f, paint)
            paint.style = Paint.Style.FILL
        }

        // Totaux A4
        val finTop = rY + 40f
        val finBox = RectF(width - 480f, finTop, width - 60f, finTop + 140f)
        paint.color = Color.rgb(248, 250, 252)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(finBox, 8f, 8f, paint)
        paint.color = Color.rgb(203, 213, 225)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        canvas.drawRoundRect(finBox, 8f, 8f, paint)

        paint.style = Paint.Style.FILL
        if (showAmounts) {
            paint.textAlign = Paint.Align.LEFT
            paint.color = Color.rgb(15, 23, 42)
            paint.textSize = 15f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("PRIX TOTAL DU FRET :", finBox.left + 20f, finTop + 36f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = Color.rgb(234, 88, 12)
            paint.textSize = 24f
            canvas.drawText(Formatters.formatCurrency(voucher.totalPrice, voucher.currency), finBox.right - 20f, finTop + 36f, paint)

            paint.textAlign = Paint.Align.LEFT
            paint.color = Color.rgb(71, 85, 105)
            paint.textSize = 14f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("Avance versée :", finBox.left + 20f, finTop + 72f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = Color.rgb(16, 185, 129)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(Formatters.formatCurrency(voucher.advanceAmount, voucher.currency), finBox.right - 20f, finTop + 72f, paint)

            paint.textAlign = Paint.Align.LEFT
            paint.color = Color.rgb(71, 85, 105)
            paint.typeface = Typeface.DEFAULT
            canvas.drawText("Reste dû à la réception :", finBox.left + 20f, finTop + 108f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = if (voucher.remainingAmount > Voucher.MONEY_EPSILON && !voucher.isPaid) Color.rgb(225, 29, 72) else Color.rgb(16, 185, 129)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(Formatters.formatCurrency(voucher.remainingAmount, voucher.currency), finBox.right - 20f, finTop + 108f, paint)
        } else {
            paint.textAlign = Paint.Align.CENTER
            val normPay = Voucher.normalizePaymentStatus(voucher.paymentStatus)
            val (badgeText, badgeColor) = when (normPay) {
                "PAYE" -> "PAYÉ" to Color.rgb(16, 185, 129)
                "AVANCE" -> "AVANCE" to Color.rgb(217, 119, 6)
                else -> "NON PAYÉ" to Color.rgb(225, 29, 72)
            }
            paint.color = badgeColor
            paint.textSize = 24f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(badgeText, finBox.centerX(), finTop + 74f, paint)
        }

        // Zone Cachet Officiel Société Unique
        val stampTop = finTop + 160f
        val stampBoxW = 400f
        val stampBoxH = 140f
        val stampBox = RectF(width - 60f - stampBoxW, stampTop, width - 60f, stampTop + stampBoxH)

        paint.color = Color.rgb(248, 250, 252)
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(stampBox, 8f, 8f, paint)
        paint.color = Color.rgb(203, 213, 225)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        canvas.drawRoundRect(stampBox, 8f, 8f, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(100, 116, 139)
        paint.textSize = 12f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Cachet & Signature Société LOYALIS TRANS", stampBox.centerX(), stampTop + 20f, paint)

        try {
            val stampBmp = BitmapFactory.decodeResource(context.resources, R.drawable.cachet_societe)
            if (stampBmp != null) {
                val ratio = stampBmp.width.toFloat() / stampBmp.height.toFloat()
                val targetW = stampBoxW - 40f
                val targetH = targetW / ratio
                val drawY = stampBox.centerY() - (targetH / 2f) + 6f
                val dest = RectF(stampBox.centerX() - (targetW / 2f), drawY, stampBox.centerX() + (targetW / 2f), drawY + targetH)
                canvas.drawBitmap(stampBmp, null, dest, paint)
                stampBmp.recycle()
            }
        } catch (_: Exception) {
        }

        // Pied de page légal A4
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(15, 23, 42)
        paint.textSize = 14f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("LOYALIS TRANS • SIÈGE SOCIAL CASABLANCA", width / 2f, height - 76f, paint)

        paint.color = Color.rgb(71, 85, 105)
        paint.textSize = 12f
        paint.typeface = Typeface.DEFAULT
        val a4Addr = config.agencyAddress.ifBlank { "Quartier Al-Oussra Lotissement Marbouha, Rue 7 N°16, Aïn Chock, Casablanca" }
        val a4Phone = config.agencyPhone.ifBlank { "+212 781-612019" }
        val a4Email = config.managerEmail.ifBlank { "loyalistrans@gmail.com" }
        canvas.drawText(a4Addr, width / 2f, height - 54f, paint)
        canvas.drawText("Tél: $a4Phone • $a4Email • Casablanca, Agadir & France", width / 2f, height - 36f, paint)

        return bitmap
    }

    /**
     * Enregistre le bitmap dans le cache interne de l'application et retourne l'URI partageable.
     */
    fun saveBitmapToCache(context: Context, bitmap: Bitmap, prefix: String, trackingNumber: String): Uri {
        val receiptsDir = File(context.cacheDir, "receipts")
        if (!receiptsDir.exists()) {
            receiptsDir.mkdirs()
        }
        val safePrefix = prefix.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val safeTracking = trackingNumber.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "bon" }
        val file = File(receiptsDir, "${safePrefix}_${safeTracking}.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    /**
     * Sauvegarde le bitmap directement dans la Galerie / Dossier Images du téléphone.
     */
    fun saveBitmapToGallery(context: Context, bitmap: Bitmap, title: String): Boolean {
        val safeTitle = title.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "loyalis_bon" }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "$safeTitle.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/LoyalisTrans")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    val compressed = context.contentResolver.openOutputStream(uri)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    } ?: false
                    if (!compressed) {
                        context.contentResolver.delete(uri, null, null)
                        return false
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                    true
                } else false
            } else {
                val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val appDir = File(picturesDir, "LoyalisTrans")
                if (!appDir.exists()) appDir.mkdirs()
                val file = File(appDir, "$safeTitle.png")
                val compressed = FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                if (!compressed) {
                    file.delete()
                    return false
                }
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Génère le bitmap correspondant au format demandé.
     */
    fun generateBitmap(
        context: Context,
        voucher: Voucher,
        config: AgencyConfig,
        format: VoucherImageFormat
    ): Bitmap {
        return when (format) {
            VoucherImageFormat.TICKET_THERMIQUE -> generateReceiptTicketBitmap(context, voucher, config)
            VoucherImageFormat.BON_STANDARD -> generateStandardBonBitmap(context, voucher, config)
            VoucherImageFormat.DOCUMENT_A4 -> generateA4DocumentBitmap(context, voucher, config)
        }
    }

    /**
     * Partage le bon selon le format choisi (Ticket Thermique, Bon Standard, ou Document A4).
     */
    fun shareVoucherImage(
        context: Context,
        voucher: Voucher,
        format: VoucherImageFormat,
        config: AgencyConfig,
        additionalPhotos: List<Uri> = emptyList()
    ) {
        var bitmap: Bitmap? = null
        try {
            bitmap = when (format) {
                VoucherImageFormat.TICKET_THERMIQUE -> generateReceiptTicketBitmap(context, voucher, config)
                VoucherImageFormat.BON_STANDARD -> generateStandardBonBitmap(context, voucher, config)
                VoucherImageFormat.DOCUMENT_A4 -> generateA4DocumentBitmap(context, voucher, config)
            }

            val prefix = when (format) {
                VoucherImageFormat.TICKET_THERMIQUE -> "ticket"
                VoucherImageFormat.BON_STANDARD -> "bon"
                VoucherImageFormat.DOCUMENT_A4 -> "doc_a4"
            }

            val imageUri = saveBitmapToCache(context, bitmap, prefix, voucher.trackingNumber)
            val shareUris = ArrayList<Uri>()
            shareUris.add(imageUri)

            additionalPhotos.forEach { uri ->
                if (!shareUris.contains(uri)) shareUris.add(uri)
            }

            // Photos des colis uniquement (sans la photo du bon manuscrit bonReelPhotoUri)
            val nowMs = System.currentTimeMillis()
            PhotoStorageHelper.parseParcelPhotoPaths(voucher.casePhotosJson).forEach { path ->
                try {
                    val f = File(path)
                    if (f.exists() && !PhotoStorageHelper.isParcelPhotoExpired(f, nowMs)) {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                        if (!shareUris.contains(uri)) shareUris.add(uri)
                    }
                } catch (_: Exception) {
                }
            }

            // ClipData pour accorder de façon fiable les permissions de lecture sur toutes les images (Android 10+)
            val clipData = ClipData.newRawUri("Bon Loyalis Trans", shareUris.first()).apply {
                for (i in 1 until shareUris.size) {
                    addItem(ClipData.Item(shareUris[i]))
                }
            }

            // Partage uniquement des images haute qualité (sans aucun texte d'accompagnement)
            val shareIntent = if (shareUris.size > 1) {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "image/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, shareUris)
                    this.clipData = clipData
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, imageUri)
                    this.clipData = clipData
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }

            context.startActivity(Intent.createChooser(shareIntent, "Partager le ${format.label}"))
        } catch (e: Exception) {
            Toast.makeText(context, "Erreur de partage : ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        } finally {
            bitmap?.recycle()
        }
    }

    /**
     * Décode une photo locale en respectant l'orientation EXIF (évite les photos penchées dans le PDF)
     * et limite la dimension max pour rester rapide et économe en mémoire.
     */
    private fun decodeParcelPhotoForPdf(file: File, maxDim: Int = 1600): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim * 2 || bounds.outHeight / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null

            val rotation = try {
                val exif = ExifInterface(file.absolutePath)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } catch (_: Exception) {
                0f
            }

            if (rotation == 0f) {
                decoded
            } else {
                val matrix = Matrix().apply { postRotate(rotation) }
                val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                if (rotated != decoded) decoded.recycle()
                rotated
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Génère un document PDF haute qualité :
     * - Page 1 : Le bon digital sélectionné (Bon Standard HD par défaut)
     * - Pages suivantes : Une page nette par photo de colis non expirée
     * N'inclut JAMAIS la photo du bon manuscrit (bonReelPhotoUri).
     */
    fun generateVoucherPdf(
        context: Context,
        voucher: Voucher,
        config: AgencyConfig,
        format: VoucherImageFormat = VoucherImageFormat.BON_STANDARD
    ): File {
        val pageWidth = 595 // A4 en points (72 dpi)
        val pageHeight = 842
        val pdfDocument = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = true
            isDither = true
        }

        try {
            // Page 1 : Bon digital HD ajusté proportionnellement dans la page A4
            val voucherBitmap = generateBitmap(context, voucher, config, format)
            val page1Info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
            val page1 = pdfDocument.startPage(page1Info)
            val c1 = page1.canvas
            c1.drawColor(Color.WHITE)

            val margin = 16f
            val availW = pageWidth - margin * 2f
            val availH = pageHeight - margin * 2f
            val bmpRatio = voucherBitmap.width.toFloat() / voucherBitmap.height.toFloat()
            val boxRatio = availW / availH
            val drawW: Float
            val drawH: Float
            if (bmpRatio > boxRatio) {
                drawW = availW
                drawH = availW / bmpRatio
            } else {
                drawH = availH
                drawW = availH * bmpRatio
            }
            val left = (pageWidth - drawW) / 2f
            val top = (pageHeight - drawH) / 2f
            c1.drawBitmap(voucherBitmap, null, RectF(left, top, left + drawW, top + drawH), paint)
            pdfDocument.finishPage(page1)
            voucherBitmap.recycle()

            // Pages suivantes : photos des colis uniquement (non expirées)
            val nowMs = System.currentTimeMillis()
            val validParcelFiles = PhotoStorageHelper.parseParcelPhotoPaths(voucher.casePhotosJson)
                .map { File(it) }
                .filter { it.exists() && !PhotoStorageHelper.isParcelPhotoExpired(it, nowMs) }

            validParcelFiles.forEachIndexed { idx, file ->
                val photoBmp = decodeParcelPhotoForPdf(file) ?: return@forEachIndexed
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, idx + 2).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                // En-tête orange propre
                paint.style = Paint.Style.FILL
                paint.color = Color.rgb(249, 115, 22)
                canvas.drawRect(RectF(0f, 0f, pageWidth.toFloat(), 54f), paint)

                paint.color = Color.WHITE
                paint.textAlign = Paint.Align.LEFT
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 16f
                canvas.drawText("LOYALIS TRANS • Bon N° #${voucher.trackingNumber}", 20f, 33f, paint)

                paint.textAlign = Paint.Align.RIGHT
                paint.textSize = 12f
                paint.typeface = Typeface.DEFAULT
                canvas.drawText("Photo colis ${idx + 1} / ${validParcelFiles.size}", pageWidth - 20f, 32f, paint)

                // Cadre photo centré avec ratio préservé
                val pMargin = 24f
                val pTop = 74f
                val pBottom = pageHeight - 40f
                val pAvailW = pageWidth - pMargin * 2f
                val pAvailH = pBottom - pTop
                val pRatio = photoBmp.width.toFloat() / photoBmp.height.toFloat()
                val pBoxRatio = pAvailW / pAvailH
                val pDrawW: Float
                val pDrawH: Float
                if (pRatio > pBoxRatio) {
                    pDrawW = pAvailW
                    pDrawH = pAvailW / pRatio
                } else {
                    pDrawH = pAvailH
                    pDrawW = pAvailH * pRatio
                }
                val pLeft = (pageWidth - pDrawW) / 2f
                val pDrawTop = pTop + (pAvailH - pDrawH) / 2f
                canvas.drawBitmap(photoBmp, null, RectF(pLeft, pDrawTop, pLeft + pDrawW, pDrawTop + pDrawH), paint)

                // Pied de page discret
                paint.textAlign = Paint.Align.CENTER
                paint.color = Color.rgb(100, 116, 139)
                paint.textSize = 9.5f
                canvas.drawText(
                    "${voucher.departureCity} ➔ ${voucher.destinationCity} • ${voucher.totalColis} colis • ${voucher.totalWeightKg} kg",
                    pageWidth / 2f,
                    pageHeight - 16f,
                    paint
                )

                pdfDocument.finishPage(page)
                photoBmp.recycle()
            }

            val receiptsDir = File(context.cacheDir, "receipts")
            if (!receiptsDir.exists()) receiptsDir.mkdirs()
            val safeTracking = voucher.trackingNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val pdfFile = File(receiptsDir, "Loyalis_${safeTracking}.pdf")
            FileOutputStream(pdfFile).use { out ->
                pdfDocument.writeTo(out)
            }
            return pdfFile
        } finally {
            pdfDocument.close()
        }
    }

    /**
     * Partage directement le PDF (bon digital HD + photos des colis si disponibles),
     * sans photo du bon manuscrit et sans texte d'accompagnement.
     */
    fun shareVoucherPdfWithParcelPhotos(
        context: Context,
        voucher: Voucher,
        config: AgencyConfig,
        format: VoucherImageFormat = VoucherImageFormat.BON_STANDARD
    ) {
        try {
            val pdfFile = generateVoucherPdf(context, voucher, config, format)
            val pdfUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
            val clipData = ClipData.newRawUri("Bon Loyalis Trans PDF", pdfUri)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, pdfUri)
                this.clipData = clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Partager le PDF (Bon + Colis)"))
        } catch (e: Exception) {
            Toast.makeText(context, "Erreur PDF : ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
    }
}
