package com.example.util

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.R
import com.example.data.model.AgencyConfig
import com.example.data.model.Voucher
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfStatementExporter {

    private const val PAGE_WIDTH = 595 // A4 standard width in points (72 dpi)
    private const val PAGE_HEIGHT = 842 // A4 standard height in points (72 dpi)
    private const val MARGIN_LEFT = 28f
    private const val MARGIN_RIGHT = 567f
    private const val CONTENT_WIDTH = MARGIN_RIGHT - MARGIN_LEFT // 539 pt

    fun generatePdfStatement(
        outputStream: OutputStream,
        config: AgencyConfig,
        vouchers: List<Voucher>,
        periodTitle: String,
        context: Context? = null
    ) {
        val document = PdfDocument()

        val paintText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

        val paintHeader = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val paintBg = Paint(Paint.ANTI_ALIAS_FLAG)
        val paintLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(226, 232, 240)
            strokeWidth = 0.5f
            style = Paint.Style.STROKE
        }

        // Totals calculation (tout converti en EUR : 10 DH = 1 €, bons annulés exclus)
        val activeVouchers = vouchers.filter { Voucher.normalizeStatus(it.status) != "ANNULE" }
        val totalExpeditions = activeVouchers.size
        val totalColis = activeVouchers.sumOf { it.totalColis }
        val totalWeight = activeVouchers.sumOf { it.totalWeightKg }
        val visibleVouchers = activeVouchers.filter { !it.amountsHidden }
        val totalCA = visibleVouchers.sumOf { it.totalPriceEur }
        val totalAvances = visibleVouchers.sumOf { it.advanceAmountEur }
        val totalReste = visibleVouchers.sumOf { it.remainingAmountEur }
        val reportCurrency = "EUR"

        val rowsPerPageFirst = 26
        val rowsPerPageSubsequent = 32

        val totalPages = if (vouchers.isEmpty()) 1 else {
            val remainingRows = vouchers.size - rowsPerPageFirst
            if (remainingRows <= 0) 1 else 1 + ((remainingRows + rowsPerPageSubsequent - 1) / rowsPerPageSubsequent)
        }

        var currentIndex = 0
        var pageNumber = 1

        try {
            while (pageNumber <= totalPages) {
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas

                var currentY = 24f

                if (pageNumber == 1) {
                    // First Page Full Header
                    currentY = drawFullHeader(canvas, config, periodTitle, currentY, paintBg, paintText)
                    currentY = drawKpiCards(
                        canvas,
                        totalExpeditions,
                        totalColis,
                        totalWeight,
                        totalCA,
                        totalAvances,
                        totalReste,
                        reportCurrency,
                        currentY,
                        paintBg,
                        paintText
                    )
                } else {
                    // Subsequent pages mini header
                    currentY = drawMiniHeader(canvas, config, periodTitle, currentY, paintBg, paintText)
                }

                // Table Header
                currentY = drawTableHeader(canvas, currentY, paintBg, paintHeader)

                // Table Rows
                val maxRowsThisPage = if (pageNumber == 1) rowsPerPageFirst else rowsPerPageSubsequent
                var rowsDrawn = 0

                while (currentIndex < vouchers.size && rowsDrawn < maxRowsThisPage) {
                    val v = vouchers[currentIndex]
                    val isEven = rowsDrawn % 2 == 0
                    drawTableRow(canvas, v, currentY, isEven, paintBg, paintText, paintLine, reportCurrency)
                    currentY += 18f
                    rowsDrawn++
                    currentIndex++
                }

                // If last page, draw Totals Summary and Signature
                if (pageNumber == totalPages) {
                    currentY += 4f
                    drawTableTotals(canvas, totalColis, totalWeight, totalCA, totalAvances, totalReste, reportCurrency, currentY, paintBg, paintText)
                    currentY += 28f
                    drawSignatureSection(canvas, config, currentY, paintBg, paintText, context)
                }

                // Page Footer
                drawPageFooter(canvas, pageNumber, totalPages, paintText, paintLine)

                document.finishPage(page)
                pageNumber++
            }

            document.writeTo(outputStream)
        } finally {
            document.close()
        }
    }

    private fun drawFullHeader(
        canvas: Canvas,
        config: AgencyConfig,
        periodTitle: String,
        startY: Float,
        paintBg: Paint,
        paintText: Paint
    ): Float {
        var y = startY

        // Top banner background
        paintBg.color = Color.rgb(24, 24, 27) // Dark obsidian
        val headerRect = RectF(MARGIN_LEFT, y, MARGIN_RIGHT, y + 62f)
        canvas.drawRoundRect(headerRect, 8f, 8f, paintBg)

        // Safety Orange accent left bar
        paintBg.color = Color.rgb(249, 115, 22) // Safety orange
        canvas.drawRoundRect(RectF(MARGIN_LEFT, y, MARGIN_LEFT + 6f, y + 62f), 4f, 4f, paintBg)

        // Company Name
        paintText.color = Color.WHITE
        paintText.textSize = 15f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("LOYALIS TRANS", MARGIN_LEFT + 16f, y + 20f, paintText)

        paintText.color = Color.rgb(249, 115, 22)
        paintText.textSize = 8.5f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("MESSAGERIE RAPIDE & TRANSPORT DE COLIS", MARGIN_LEFT + 140f, y + 17f, paintText)

        // Company Info
        paintText.color = Color.rgb(203, 213, 225)
        paintText.textSize = 8f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        val companyPhone = config.agencyPhone.ifBlank { "+212 781-612019" }
        val companyEmail = config.managerEmail.ifBlank { "loyalistrans@gmail.com" }
        val companyAddress = config.agencyAddress.ifBlank { "Quartier Al-Oussra Lotissement Marbouha, Rue 7 N°16, Aïn Chock, Casablanca" }
        canvas.drawText("Société ${config.agencyName.ifBlank { "LOYALIS TRANS" }}  |  Tél : $companyPhone  |  Email : $companyEmail", MARGIN_LEFT + 16f, y + 34f, paintText)
        canvas.drawText("Siège Social : $companyAddress", MARGIN_LEFT + 16f, y + 46f, paintText)

        val nowFormatted = SimpleDateFormat("dd/MM/yyyy à HH:mm", Locale.FRENCH).format(Date())
        canvas.drawText("Édité le : $nowFormatted  |  Casablanca, Agadir & France", MARGIN_LEFT + 16f, y + 58f, paintText)

        y += 72f

        // Document Title
        paintText.color = Color.rgb(15, 23, 42)
        paintText.textSize = 12f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("BORDEREAU / RELEVÉ OFFICIEL DES EXPÉDITIONS", MARGIN_LEFT, y + 8f, paintText)

        // Period Subtitle Badge
        paintBg.color = Color.rgb(241, 245, 249)
        val badgeRect = RectF(MARGIN_RIGHT - 210f, y - 5f, MARGIN_RIGHT, y + 14f)
        canvas.drawRoundRect(badgeRect, 4f, 4f, paintBg)

        paintText.color = Color.rgb(71, 85, 105)
        paintText.textSize = 8.5f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Période : $periodTitle", MARGIN_RIGHT - 200f, y + 8f, paintText)

        return y + 22f
    }

    private fun drawMiniHeader(
        canvas: Canvas,
        config: AgencyConfig,
        periodTitle: String,
        startY: Float,
        paintBg: Paint,
        paintText: Paint
    ): Float {
        val y = startY
        paintBg.color = Color.rgb(24, 24, 27)
        canvas.drawRoundRect(RectF(MARGIN_LEFT, y, MARGIN_RIGHT, y + 26f), 4f, 4f, paintBg)

        paintText.color = Color.WHITE
        paintText.textSize = 9f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("LOYALIS TRANS • ${config.agencyName} • Relevé : $periodTitle (Suite)", MARGIN_LEFT + 10f, y + 17f, paintText)

        return y + 34f
    }

    private fun drawKpiCards(
        canvas: Canvas,
        totalExpeditions: Int,
        totalColis: Int,
        totalWeight: Double,
        totalCA: Double,
        totalAvances: Double,
        totalReste: Double,
        currency: String,
        startY: Float,
        paintBg: Paint,
        paintText: Paint
    ): Float {
        val y = startY
        val cardHeight = 40f
        val gap = 6f
        val cardWidth = (CONTENT_WIDTH - (gap * 3)) / 4f

        // Card 1: Expéditions & Fret
        drawKpiCard(
            canvas,
            MARGIN_LEFT,
            y,
            cardWidth,
            cardHeight,
            "VOLUME EXPÉDITIONS",
            "$totalExpeditions bons • $totalColis colis",
            String.format(Locale.FRENCH, "Poids : %.1f kg", totalWeight),
            Color.rgb(241, 245, 249),
            Color.rgb(30, 41, 59),
            paintBg,
            paintText
        )

        // Card 2: CA Total
        drawKpiCard(
            canvas,
            MARGIN_LEFT + (cardWidth + gap),
            y,
            cardWidth,
            cardHeight,
            "CHIFFRE D'AFFAIRES",
            Formatters.formatCurrency(totalCA, currency),
            "Total facturé TTC",
            Color.rgb(238, 242, 255),
            Color.rgb(67, 56, 202),
            paintBg,
            paintText
        )

        // Card 3: Avances
        drawKpiCard(
            canvas,
            MARGIN_LEFT + (cardWidth + gap) * 2,
            y,
            cardWidth,
            cardHeight,
            "ENCAISSÉ (AVANCES)",
            Formatters.formatCurrency(totalAvances, currency),
            "Règlements reçus",
            Color.rgb(236, 253, 245),
            Color.rgb(5, 150, 105),
            paintBg,
            paintText
        )

        // Card 4: Reste à Recouvrer
        drawKpiCard(
            canvas,
            MARGIN_LEFT + (cardWidth + gap) * 3,
            y,
            cardWidth,
            cardHeight,
            "RESTE À RECOUVRER",
            Formatters.formatCurrency(totalReste, currency),
            "Paiement à la livraison",
            Color.rgb(254, 242, 242),
            Color.rgb(220, 38, 38),
            paintBg,
            paintText
        )

        return y + cardHeight + 10f
    }

    private fun drawKpiCard(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        label: String,
        mainValue: String,
        subValue: String,
        bgColor: Int,
        valueColor: Int,
        paintBg: Paint,
        paintText: Paint
    ) {
        paintBg.color = bgColor
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), 4f, 4f, paintBg)

        paintText.color = Color.rgb(100, 116, 139)
        paintText.textSize = 6.5f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(label, x + 6f, y + 11f, paintText)

        paintText.color = valueColor
        paintText.textSize = 9.5f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(mainValue, x + 6f, y + 24f, paintText)

        paintText.color = Color.rgb(100, 116, 139)
        paintText.textSize = 6.5f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText(subValue, x + 6f, y + 34f, paintText)
    }

    private fun drawTableHeader(
        canvas: Canvas,
        startY: Float,
        paintBg: Paint,
        paintHeader: Paint
    ): Float {
        val y = startY
        paintBg.color = Color.rgb(30, 41, 59) // Slate dark
        canvas.drawRoundRect(RectF(MARGIN_LEFT, y, MARGIN_RIGHT, y + 18f), 3f, 3f, paintBg)

        // Col 1: Date (46pt)
        canvas.drawText("Date", MARGIN_LEFT + 4f, y + 12f, paintHeader)
        // Col 2: N° Suivi (62pt)
        canvas.drawText("N° Suivi", MARGIN_LEFT + 50f, y + 12f, paintHeader)
        // Col 3: Expéditeur (78pt)
        canvas.drawText("Expéditeur", MARGIN_LEFT + 114f, y + 12f, paintHeader)
        // Col 4: Destinataire (78pt)
        canvas.drawText("Destinataire", MARGIN_LEFT + 194f, y + 12f, paintHeader)
        // Col 5: Dest. (55pt)
        canvas.drawText("Dest.", MARGIN_LEFT + 274f, y + 12f, paintHeader)
        // Col 6: Colis/Kg (46pt)
        canvas.drawText("Colis/Kg", MARGIN_LEFT + 331f, y + 12f, paintHeader)
        // Col 7: Total (56pt)
        canvas.drawText("Total (€)", MARGIN_LEFT + 379f, y + 12f, paintHeader)
        // Col 8: Reste (56pt)
        canvas.drawText("Reste (€)", MARGIN_LEFT + 437f, y + 12f, paintHeader)
        // Col 9: Statut (62pt)
        canvas.drawText("Statut", MARGIN_LEFT + 495f, y + 12f, paintHeader)

        return y + 19f
    }

    private fun drawTableRow(
        canvas: Canvas,
        v: Voucher,
        y: Float,
        isEven: Boolean,
        paintBg: Paint,
        paintText: Paint,
        paintLine: Paint,
        currency: String
    ) {
        // Row background
        paintBg.color = if (isEven) Color.rgb(248, 250, 252) else Color.WHITE
        canvas.drawRect(MARGIN_LEFT, y, MARGIN_RIGHT, y + 18f, paintBg)
        canvas.drawLine(MARGIN_LEFT, y + 18f, MARGIN_RIGHT, y + 18f, paintLine)

        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paintText.textSize = 7.5f
        paintText.color = Color.rgb(30, 41, 59)

        // Date
        val dateShort = if (v.date.length >= 10) v.date.substring(5) else v.date
        canvas.drawText(dateShort, MARGIN_LEFT + 4f, y + 12f, paintText)

        // N° Suivi (Bold)
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(truncate(v.trackingNumber, 12), MARGIN_LEFT + 50f, y + 12f, paintText)
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)

        // Expéditeur
        canvas.drawText(truncate(v.senderName, 15), MARGIN_LEFT + 114f, y + 12f, paintText)

        // Destinataire
        canvas.drawText(truncate(v.recipientName, 15), MARGIN_LEFT + 194f, y + 12f, paintText)

        // Dest. (Ville)
        canvas.drawText(truncate(v.destinationCity, 10), MARGIN_LEFT + 274f, y + 12f, paintText)

        // Colis/Kg
        canvas.drawText(String.format(Locale.FRENCH, "%d / %.1f", v.totalColis, v.totalWeightKg), MARGIN_LEFT + 331f, y + 12f, paintText)

        // Total (€ - converti 10 DH = 1 €)
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(
            if (v.amountsHidden) "" else Formatters.formatEuro(v.totalPriceEur),
            MARGIN_LEFT + 379f,
            y + 12f,
            paintText
        )

        // Reste (€)
        if (v.amountsHidden) {
            paintText.color = Color.rgb(100, 116, 139)
            canvas.drawText(v.paymentStatus, MARGIN_LEFT + 437f, y + 12f, paintText)
        } else if (v.remainingAmountEur > Voucher.MONEY_EPSILON && !v.isPaid) {
            paintText.color = Color.rgb(220, 38, 38)
            canvas.drawText(Formatters.formatEuro(v.remainingAmountEur), MARGIN_LEFT + 437f, y + 12f, paintText)
        } else {
            paintText.color = Color.rgb(5, 150, 105)
            canvas.drawText("0 (Payé)", MARGIN_LEFT + 437f, y + 12f, paintText)
        }
        paintText.color = Color.rgb(30, 41, 59)
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)

        // Statut
        val normalizedStatus = Voucher.normalizeStatus(v.status)
        val statusLabel = when (normalizedStatus) {
            "EN_ATTENTE" -> "Attente"
            "EN_TRANSIT" -> "Transit"
            "ARRIVE_AGENCE" -> "Arrivé"
            "LIVRE" -> "Livré"
            "ANNULE" -> "Annulé"
            else -> normalizedStatus
        }
        canvas.drawText(statusLabel, MARGIN_LEFT + 495f, y + 12f, paintText)
    }

    private fun drawTableTotals(
        canvas: Canvas,
        totalColis: Int,
        totalWeight: Double,
        totalCA: Double,
        totalAvances: Double,
        totalReste: Double,
        currency: String,
        y: Float,
        paintBg: Paint,
        paintText: Paint
    ) {
        paintBg.color = Color.rgb(241, 245, 249)
        canvas.drawRoundRect(RectF(MARGIN_LEFT, y, MARGIN_RIGHT, y + 20f), 3f, 3f, paintBg)

        paintText.color = Color.rgb(15, 23, 42)
        paintText.textSize = 8f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

        canvas.drawText("TOTAUX PÉRIODE :", MARGIN_LEFT + 8f, y + 13f, paintText)
        canvas.drawText(String.format(Locale.FRENCH, "%d colis / %.1f kg", totalColis, totalWeight), MARGIN_LEFT + 300f, y + 13f, paintText)
        canvas.drawText(Formatters.formatCurrency(totalCA, currency), MARGIN_LEFT + 379f, y + 13f, paintText)

        paintText.color = if (totalReste > Voucher.MONEY_EPSILON) Color.rgb(220, 38, 38) else Color.rgb(5, 150, 105)
        canvas.drawText(Formatters.formatCurrency(totalReste, currency), MARGIN_LEFT + 437f, y + 13f, paintText)
    }

    private fun drawSignatureSection(
        canvas: Canvas,
        config: AgencyConfig,
        y: Float,
        paintBg: Paint,
        paintText: Paint,
        context: Context? = null
    ) {
        val boxWidth = 240f
        val boxHeight = 54f
        val rightBoxX = MARGIN_RIGHT - boxWidth

        // Cachet & Signature Société Unique
        paintBg.color = Color.rgb(248, 250, 252)
        canvas.drawRoundRect(RectF(rightBoxX, y, rightBoxX + boxWidth, y + boxHeight), 4f, 4f, paintBg)

        paintText.color = Color.rgb(100, 116, 139)
        paintText.textSize = 7.5f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paintText.textAlign = Paint.Align.CENTER
        canvas.drawText("Cachet & Signature Société LOYALIS TRANS :", rightBoxX + (boxWidth / 2f), y + 13f, paintText)
        paintText.textAlign = Paint.Align.LEFT

        // Draw official Cachet bitmap with exact aspect ratio (no distortion)
        if (context != null) {
            try {
                val stampBmp = BitmapFactory.decodeResource(context.resources, R.drawable.cachet_societe)
                if (stampBmp != null) {
                    val ratio = stampBmp.width.toFloat() / stampBmp.height.toFloat()
                    val targetW = boxWidth - 30f
                    val targetH = targetW / ratio
                    val drawY = y + 15f
                    val dest = RectF(rightBoxX + 15f, drawY, rightBoxX + 15f + targetW, drawY + targetH)
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
                    canvas.drawBitmap(stampBmp, null, dest, p)
                    stampBmp.recycle()
                }
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    private fun drawPageFooter(
        canvas: Canvas,
        pageNumber: Int,
        totalPages: Int,
        paintText: Paint,
        paintLine: Paint
    ) {
        val y = PAGE_HEIGHT - 22f
        canvas.drawLine(MARGIN_LEFT, y - 6f, MARGIN_RIGHT, y - 6f, paintLine)

        paintText.color = Color.rgb(148, 163, 184)
        paintText.textSize = 7f
        paintText.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText("Loyalis Trans • Document officiel généré par le Système de Gestion de Messagerie", MARGIN_LEFT, y + 4f, paintText)

        val pageText = "Page $pageNumber sur $totalPages"
        canvas.drawText(pageText, MARGIN_RIGHT - 60f, y + 4f, paintText)
    }

    fun saveTempPdfFile(
        context: Context,
        config: AgencyConfig,
        vouchers: List<Voucher>,
        periodTitle: String
    ): File {
        val cacheDir = File(context.cacheDir, "docs").apply { mkdirs() }
        val sanitizedTitle = periodTitle.replace("[^a-zA-Z0-9_-]".toRegex(), "_")
        val file = File(cacheDir, "Releve_Loyalis_${sanitizedTitle}.pdf")
        FileOutputStream(file).use { fos ->
            generatePdfStatement(fos, config, vouchers, periodTitle, context)
        }
        return file
    }

    private fun truncate(text: String, maxLen: Int): String {
        return if (text.length > maxLen) {
            text.take(maxLen - 1) + "…"
        } else {
            text
        }
    }
}
