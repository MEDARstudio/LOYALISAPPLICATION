package com.example.util

import android.content.Context
import androidx.core.content.FileProvider
import com.example.data.model.AgencyConfig
import com.example.data.model.Voucher
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExcelExporter {

    fun writeExcelCsv(
        outputStream: OutputStream,
        config: AgencyConfig,
        vouchers: List<Voucher>,
        periodTitle: String
    ) {
        val writer = OutputStreamWriter(outputStream, StandardCharsets.UTF_8)
        // Write UTF-8 BOM so Excel opens with proper French accents (é, è, à)
        writer.write("\uFEFF")

        val nowFormatted = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRENCH).format(Date())

        // Agency Header Information
        writer.write("LOYALIS TRANS - RELEVÉ D'EXPÉDITION & GESTION MESSAGERIE\r\n")
        writer.write("Agence : ;${escape(config.agencyName)};;;;Date d'export : ;${escape(nowFormatted)};;;;Période : ;${escape(periodTitle)}\r\n")
        writer.write("Ville : ;${escape(config.agencyCity)};;;;Responsable : ;${escape(config.agentName)};;;;Téléphone : ;${escape(config.agencyPhone)}\r\n")
        writer.write("\r\n")

        // Table Columns Header
        val headers = listOf(
            "N° Suivi",
            "Date",
            "Heure Création",
            "Ville Départ",
            "Ville Arrivée",
            "Expéditeur Nom",
            "Expéditeur CIN",
            "Expéditeur Téléphone",
            "Expéditeur Adresse",
            "Destinataire Nom",
            "Destinataire Téléphone",
            "Destinataire Adresse",
            "Nombre Colis",
            "Poids Total (kg)",
            "Prix Total",
            "Avance Versée",
            "Reste à Payer",
            "Devise",
            "Total (€)",
            "Statut Paiement",
            "Mode Règlement",
            "Statut Acheminement",
            "Validé Direction",
            "Validé Par",
            "Remarque / Consigne",
            "Code Retrait",
            "CIN Retrait",
            "Transport Externe",
            "Transporteur Externe",
            "Réf Bon Externe",
            "Coût Sous-Traitance",
            "Détail Articles"
        )
        writer.write(headers.joinToString(";") + "\r\n")

        var sumColis = 0
        var sumWeight = 0.0
        var sumTotal = 0.0
        var sumAdvance = 0.0
        var sumRemaining = 0.0
        var sumExternalCost = 0.0

        for (v in vouchers) {
            sumColis += v.totalColis
            sumWeight += v.totalWeightKg
            if (!v.amountsHidden) {
                sumTotal += v.totalPriceEur
                sumAdvance += v.advanceAmountEur
                sumRemaining += v.remainingAmountEur
                sumExternalCost += v.externalCostEur
            }

            val itemsSummary = v.parseItems().joinToString(" | ") { item ->
                if (v.amountsHidden) "${item.quantity}x ${item.nature} (${item.weightKg}kg)"
                else "${item.quantity}x ${item.nature} (${item.weightKg}kg - ${item.price}€)"
            }.ifBlank { "Colis standard" }

            val row = listOf(
                escape(v.trackingNumber),
                escape(v.date),
                escape(Formatters.formatTime(v.createdAt)),
                escape(v.departureCity),
                escape(v.destinationCity),
                escape(v.senderName),
                escape(v.senderCin.ifBlank { "N/A" }),
                escape(v.senderPhone),
                escape(v.senderAddress.ifBlank { "N/A" }),
                escape(v.recipientName),
                escape(v.recipientPhone),
                escape(v.recipientAddress.ifBlank { "N/A" }),
                v.totalColis.toString(),
                String.format(Locale.US, "%.2f", v.totalWeightKg),
                if (v.amountsHidden) "Confidentiel" else String.format(Locale.US, "%.2f", v.totalPrice),
                if (v.amountsHidden) "Confidentiel" else String.format(Locale.US, "%.2f", v.advanceAmount),
                if (v.amountsHidden) "Confidentiel" else String.format(Locale.US, "%.2f", v.remainingAmount),
                escape(v.normalizedCurrency),
                if (v.amountsHidden) "Confidentiel" else String.format(Locale.US, "%.2f", v.totalPriceEur),
                escape(v.paymentStatus),
                escape(v.paymentMethod),
                escape(v.status),
                if (v.isValidated) "OUI" else "NON",
                escape(v.validatedBy.ifBlank { "Non validé" }),
                escape(v.remarks.ifBlank { "-" }),
                escape(v.retrievalCode),
                escape(v.pickupCin),
                if (v.isExternalTransport) "OUI" else "NON",
                escape(v.externalCarrierName.ifBlank { "Interne" }),
                escape(v.externalCarrierVoucherRef.ifBlank { "-" }),
                String.format(Locale.US, "%.2f", v.externalCost),
                escape(itemsSummary)
            )
            writer.write(row.joinToString(";") + "\r\n")
        }

        // Summary Row
        writer.write("\r\n")
        val summaryRow = listOf(
            "TOTAL GÉNÉRAL EUR (${vouchers.size} BONS)",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            sumColis.toString(),
            String.format(Locale.US, "%.2f", sumWeight),
            String.format(Locale.US, "%.2f", sumTotal),
            String.format(Locale.US, "%.2f", sumAdvance),
            String.format(Locale.US, "%.2f", sumRemaining),
            "EUR",
            String.format(Locale.US, "%.2f", sumTotal),
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            String.format(Locale.US, "%.2f", sumExternalCost),
            ""
        )
        writer.write(summaryRow.joinToString(";") + "\r\n")

        writer.flush()
    }

    fun saveTempExcelFile(
        context: Context,
        config: AgencyConfig,
        vouchers: List<Voucher>,
        periodTitle: String
    ): File {
        val cacheDir = File(context.cacheDir, "docs").apply { mkdirs() }
        val sanitizedTitle = periodTitle.replace("[^a-zA-Z0-9_-]".toRegex(), "_")
        val file = File(cacheDir, "Releve_Excel_Loyalis_${sanitizedTitle}.csv")
        FileOutputStream(file).use { fos ->
            writeExcelCsv(fos, config, vouchers, periodTitle)
        }
        return file
    }

    private fun escape(s: String): String {
        var v = s.replace("\"", "\"\"")
        if (v.contains(";") || v.contains("\n") || v.contains("\r") || v.contains("\"")) {
            v = "\"$v\""
        }
        return v
    }
}
