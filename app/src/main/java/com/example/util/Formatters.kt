package com.example.util

import com.example.data.model.AgencyConfig
import com.example.data.model.Voucher
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {

    private val numberFormatThreadLocal = object : ThreadLocal<NumberFormat>() {
        override fun initialValue(): NumberFormat =
            NumberFormat.getNumberInstance(Locale.FRENCH).apply {
                maximumFractionDigits = 2
                minimumFractionDigits = 0
            }
    }

    fun currencySymbol(currency: String?): String = "€"

    fun toEuro(amount: Double, currency: String?): Double {
        return Voucher.toEuro(amount, currency)
    }

    fun formatEuro(amount: Double): String {
        val safe = if (amount.isFinite()) amount else 0.0
        val fmt = numberFormatThreadLocal.get() ?: NumberFormat.getNumberInstance(Locale.FRENCH)
        return "${fmt.format(safe)} €"
    }

    fun formatCurrency(amount: Double, currency: String = Voucher.CURRENCY_EUR): String {
        return formatEuro(amount)
    }

    fun formatDate(timestamp: Long): String {
        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRENCH)
        return sdf.format(Date(timestamp))
    }

    fun formatDateShort(timestamp: Long): String {
        val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.FRENCH)
        return sdf.format(Date(timestamp))
    }

    fun formatTime(timestamp: Long): String {
        val sdf = SimpleDateFormat("HH:mm", Locale.FRENCH)
        return sdf.format(Date(timestamp))
    }

    fun generateRetrievalCode(): String {
        return (1000..9999).random().toString()
    }

    fun buildWhatsAppVoucherMessage(voucher: Voucher, config: AgencyConfig): String {
        return generateWhatsAppReceipt(voucher, config)
    }

    fun generateWhatsAppReceipt(voucher: Voucher, config: AgencyConfig): String {
        val items = voucher.parseItems()
        val itemsText = if (items.isEmpty()) {
            "- 1x Colis standard (${voucher.totalWeightKg} kg)"
        } else {
            items.joinToString("\n") {
                if (voucher.amountsHidden) "• ${it.quantity}x ${it.nature} (${it.weightKg} kg)"
                else "• ${it.quantity}x ${it.nature} (${it.weightKg} kg) : ${formatCurrency(it.price, voucher.currency)}"
            }
        }

        return """
            📦 *LOYALIS TRANS - BON D'EXPÉDITION*
            ====================================
            *N° Suivi:* ${voucher.trackingNumber}
            *Date:* ${voucher.date} (${formatDate(voucher.createdAt)})
            *Trajet:* ${voucher.departureCity} ➡️ ${voucher.destinationCity}
            *Statut:* ${voucher.status.replace("_", " ")}
            ${if (voucher.isValidated) "✅ *Validé par Direction*" else "⏳ *En attente de validation*"}
            ------------------------------------
            👤 *EXPÉDITEUR:*
            • Nom: ${voucher.senderName}
            • CIN: ${voucher.senderCin.ifBlank { "N/A" }}
            • Tél: ${voucher.senderPhone}
            • Adresse: ${voucher.senderAddress.ifBlank { "N/A" }}

            🎯 *DESTINATAIRE:*
            • Nom: ${voucher.recipientName}
            • Ville: ${voucher.destinationCity}
            • Tél: ${voucher.recipientPhone}
            • Adresse: ${voucher.recipientAddress.ifBlank { "N/A" }}
            ------------------------------------
            ${if (voucher.remarks.isNotBlank()) "📌 *REMARQUE / CONSIGNE SPÉCIALE:*\n            ${voucher.remarks}\n            ------------------------------------" else ""}
            📦 *DÉTAIL DES COLIS (${voucher.totalColis} colis - ${voucher.totalWeightKg} kg):*
            $itemsText
            ------------------------------------
            💰 *RÉCAPITULATIF FINANCIER:*
            ${if (voucher.amountsHidden) "• Statut: *${voucher.paymentStatus}*" else "• Prix Total TTC: *${formatCurrency(voucher.totalPrice, voucher.currency)}*\n            • Avance versée: ${formatCurrency(voucher.advanceAmount, voucher.currency)}\n            • *RESTE À PAYER:* *${formatCurrency(voucher.remainingAmount, voucher.currency)}*"}
            • Mode de paiement: ${voucher.paymentMethod} [${voucher.paymentStatus}]
            ------------------------------------
            *${config.agencyName.ifBlank { "LOYALIS TRANS" }} (${config.agencyCity.ifBlank { "Siège Casablanca" }})*
            📍 ${config.agencyAddress.ifBlank { "Quartier Al-Oussra Lotissement Marbouha, Rue 7 N°16, Aïn Chock, Casablanca" }}
            📞 Tél: ${config.agencyPhone.ifBlank { "+212 781-612019" }}
            ✉️ Email: ${config.managerEmail.ifBlank { "loyalistrans@gmail.com" }}
            ====================================
            *Service Client Loyalis Trans*
        """.trimIndent()
    }

    fun generateOfficialReceiptA4Text(voucher: Voucher, config: AgencyConfig): String {
        val items = voucher.parseItems()
        val sb = StringBuilder()
        sb.append("========================================================\n")
        sb.append("                     LOYALIS TRANS                      \n")
        sb.append("           TRANSPORT DE MARCHANDISES & MESSAGERIE       \n")
        sb.append("========================================================\n")
        sb.append("Siège Social     : ${config.agencyCity.ifBlank { "Casablanca" }} (Réseau Maroc • France)\n")
        sb.append("Adresse          : ${config.agencyAddress.ifBlank { "Quartier Al-Oussra Lotissement Marbouha, Rue 7 N°16, Aïn Chock, Casablanca" }}\n")
        sb.append("Contact & Support: Tél: ${config.agencyPhone.ifBlank { "+212 781-612019" }} | Email: ${config.managerEmail.ifBlank { "loyalistrans@gmail.com" }}\n")
        sb.append("Date d'émission  : ${formatDate(voucher.createdAt)}\n")
        sb.append("N° DE SUIVI / BON: [ ${voucher.trackingNumber} ]\n")
        sb.append("--------------------------------------------------------\n")
        sb.append("TRAJET : ${voucher.departureCity.uppercase()} ➔ ${voucher.destinationCity.uppercase()}\n")
        sb.append("STATUT : ${voucher.status.replace("_", " ")} | ${if (voucher.isValidated) "VALIDÉ" else "EN ATTENTE"}\n")
        sb.append("--------------------------------------------------------\n")
        sb.append("EXPÉDITEUR :\n")
        sb.append("  Nom    : ${voucher.senderName}\n")
        sb.append("  CIN    : ${voucher.senderCin.ifBlank { "N/A" }}\n")
        sb.append("  Tél    : ${voucher.senderPhone}\n")
        sb.append("  Adresse: ${voucher.senderAddress.ifBlank { "N/A" }}\n\n")
        sb.append("DESTINATAIRE :\n")
        sb.append("  Nom    : ${voucher.recipientName}\n")
        sb.append("  Tél    : ${voucher.recipientPhone}\n")
        sb.append("  Ville  : ${voucher.destinationCity}\n")
        sb.append("  Adresse: ${voucher.recipientAddress.ifBlank { "N/A" }}\n")
        sb.append("--------------------------------------------------------\n")
        sb.append("DÉSIGNATION DES ARTICLES :\n")
        sb.append("  Qté | Nature                 | Poids (kg) | Prix (${voucher.displayCurrency})\n")
        sb.append("  ----+------------------------+------------+----------\n")
        if (items.isEmpty()) {
            val priceCol = if (voucher.amountsHidden) "—" else formatCurrency(voucher.totalPrice, voucher.currency)
            sb.append("   1  | Colis standard         | ${voucher.totalWeightKg} kg     | $priceCol\n")
        } else {
            items.forEach { item ->
                val natureTrunc = item.nature.padEnd(22).take(22)
                val priceCol = if (voucher.amountsHidden) "—" else formatCurrency(item.price, voucher.currency)
                sb.append("   ${item.quantity.toString().padEnd(2)} | $natureTrunc | ${item.weightKg.toString().padEnd(10)} | $priceCol\n")
            }
        }
        sb.append("--------------------------------------------------------\n")
        sb.append("TOTAL COLIS : ${voucher.totalColis} pièce(s)   POIDS TOTAL : ${voucher.totalWeightKg} kg\n")
        if (!voucher.amountsHidden) {
            sb.append("MONTANT TOTAL FACTURÉ   : ${formatCurrency(voucher.totalPrice, voucher.currency)}\n")
            sb.append("AVANCE VERSÉE           : ${formatCurrency(voucher.advanceAmount, voucher.currency)}\n")
            sb.append(">> RESTE À PAYER        : ${formatCurrency(voucher.remainingAmount, voucher.currency)} <<\n")
        }
        sb.append("MODE DE RÈGLEMENT       : ${voucher.paymentMethod} (${voucher.paymentStatus})\n")
        if (voucher.remarks.isNotBlank()) {
            sb.append(">> REMARQUE / CONSIGNE  : ${voucher.remarks} <<\n")
        }
        if (voucher.isExternalTransport) {
            sb.append("Sous-traitance Externe  : ${voucher.externalCarrierName} (Réf: ${voucher.externalCarrierVoucherRef})\n")
        }
        sb.append("--------------------------------------------------------\n")
        sb.append("SIGNATURE EXPÉDITEUR           CACHET & SIGNATURE AGENCE\n")
        sb.append("\n\n")
        sb.append("....................           [CACHET OFFICIEL APPOSÉ]\n")
        sb.append("--------------------------------------------------------\n")
        sb.append("CONDITIONS GÉNÉRALES :\n")
        sb.append("- Réclamation sous 48h sur présentation du présent bon.\n")
        sb.append("- Loyalis Trans décline toute responsabilité pour les objets\n")
        sb.append("  de valeur non déclarés au départ.\n")
        sb.append("========================================================\n")
        return sb.toString()
    }

    fun exportToExcelCsv(vouchers: List<Voucher>): String {
        val sb = StringBuilder()
        // CSV Header compliant with Excel
        sb.append("Numero_Suivi;Date;Depart;Destination;Expediteur_Nom;Expediteur_CIN;Expediteur_Tel;Destinataire_Nom;Destinataire_Tel;Total_Colis;Poids_Total_Kg;Prix_Total;Avance;Reste_A_Payer;Devise;Total_EUR;Statut_Paiement;Mode_Paiement;Statut_Acheminement;Valide;Valide_Par;Remarque;Sous_Traitance;Transporteur_Externe;Cout_Sous_Traitance;Code_Retrait;CIN_Retrait\n")
        for (v in vouchers) {
            sb.append(escape(v.trackingNumber)).append(";")
            sb.append(escape(v.date)).append(";")
            sb.append(escape(v.departureCity)).append(";")
            sb.append(escape(v.destinationCity)).append(";")
            sb.append(escape(v.senderName)).append(";")
            sb.append(escape(v.senderCin)).append(";")
            sb.append(escape(v.senderPhone)).append(";")
            sb.append(escape(v.recipientName)).append(";")
            sb.append(escape(v.recipientPhone)).append(";")
            sb.append(v.totalColis).append(";")
            sb.append(v.totalWeightKg).append(";")
            sb.append(if (v.amountsHidden) "" else v.totalPrice).append(";")
            sb.append(if (v.amountsHidden) "" else v.advanceAmount).append(";")
            sb.append(if (v.amountsHidden) "" else v.remainingAmount).append(";")
            sb.append(escape(v.normalizedCurrency)).append(";")
            sb.append(if (v.amountsHidden) "" else String.format(Locale.US, "%.2f", v.totalPriceEur)).append(";")
            sb.append(escape(v.paymentStatus)).append(";")
            sb.append(escape(v.paymentMethod)).append(";")
            sb.append(escape(v.status)).append(";")
            sb.append(if (v.isValidated) "OUI" else "NON").append(";")
            sb.append(escape(v.validatedBy)).append(";")
            sb.append(escape(v.remarks)).append(";")
            sb.append(if (v.isExternalTransport) "OUI" else "NON").append(";")
            sb.append(escape(v.externalCarrierName)).append(";")
            sb.append(if (v.amountsHidden) "" else v.externalCost).append(";")
            sb.append(escape(v.retrievalCode)).append(";")
            sb.append(escape(v.pickupCin)).append("\n")
        }
        return sb.toString()
    }

    private fun escape(s: String): String {
        var v = s.replace("\"", "\"\"").replace(";", ",")
        if (v.contains(";") || v.contains("\n") || v.contains("\r") || v.contains("\"")) {
            v = "\"$v\""
        }
        return v
    }
}
