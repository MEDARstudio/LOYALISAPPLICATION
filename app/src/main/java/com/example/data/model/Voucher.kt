package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class VoucherItem(
    val id: String = UUID.randomUUID().toString(),
    val nature: String = "Valise", // Valise, Carton, Électronique, Sac, Pièce auto, Document...
    val weightKg: Double = 0.0,
    val quantity: Int = 1,
    val price: Double = 0.0,
    val notes: String = "",
    val status: String = "" // Global voucher status only
) {
    val description: String
        get() = if (quantity > 1) "$quantity x $nature" else nature
}

data class AuditEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val authorName: String = "Amine",
    val actionType: String = "CREATION", // CREATION, VALIDATION, MODIFICATION, STATUT_UPDATE, SUPPRESSION
    val title: String = "Bon créé",
    val motif: String = "",
    val changes: String = ""
)

@Entity(tableName = "vouchers")
data class Voucher(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val trackingNumber: String, // ex: "000120" (toujours 6 chiffres)
    val sequenceNumber: Long = 1,
    val date: String, // YYYY-MM-DD
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),

    // Expéditeur
    val senderName: String,
    val senderCin: String = "",
    val senderPhone: String,
    val senderAddress: String = "",

    // Destinataire
    val recipientName: String,
    val recipientDestination: String, // Ville de destination
    val recipientPhone: String,
    val recipientAddress: String = "",
    val isStudent: Boolean = false, // Tarif spécial étudiant

    // Trajet
    val departureCity: String = "Agadir",
    val destinationCity: String = "Casablanca",

    // Articles / Bagages (JSON serialized)
    val itemsJson: String = "[]",
    val totalColis: Int = 1,
    val totalWeightKg: Double = 0.0,
    val totalPrice: Double = 0.0, // toujours en Euro (€)
    val currency: String = CURRENCY_EUR, // 'EUR' uniquement

    // Paiement
    val paymentStatus: String = "NON_PAYE", // 'NON_PAYE' | 'PAYE' | 'AVANCE'
    val advanceAmount: Double = 0.0,
    val remainingAmount: Double = 0.0, // totalPrice - advanceAmount
    val paymentMethod: String = "ESPECES", // 'ESPECES' | 'CHEQUE' | 'VIREMENT' | 'A_LA_LIVRAISON'

    // Acheminement & Validation
    val status: String = "EN_ATTENTE", // 'EN_ATTENTE' | 'EN_TRANSIT' | 'ARRIVE_AGENCE' | 'LIVRE' | 'ANNULE'
    val isValidated: Boolean = false,
    val validatedBy: String = "",
    val validatedAt: Long? = null,
    val validationNotes: String = "",

    // Photos
    val bonReelPhotoUri: String? = null, // Photo du Bon Réel manuscrit
    val casePhotosJson: String = "[]",   // Photos des colis ou litiges

    // Sous-traitance / Transport externe (Étape 1 — Départ international)
    val isExternalTransport: Boolean = false,
    val externalCarrierName: String = "", // CTM, Ghazala, SDTM, etc.
    val externalCarrierPhone: String = "",
    val externalCarrierVoucherRef: String = "",
    val externalCost: Double = 0.0,
    val externalPaymentStatus: String = "UNPAID", // 'PAID' | 'UNPAID'

    // Second transport externe (Étape 2 — Transfert national depuis le siège vers villes éloignées)
    val nationalTransferId: String = "", // ex: "TRF-000001"
    val nationalCarrierName: String = "",
    val nationalDestinationCity: String = "",
    val nationalTransferCost: Double = 0.0,

    // Code de retrait sécurisé, CIN au retrait & Historique d'audit
    val retrievalCode: String = "",
    val pickupCin: String = "", // CIN présenté lors de la récupération / retrait du colis
    val remarks: String = "", // Remarque libre et visible (ex: garder le bagage jusqu'à l'arrivée du client)
    val historyJson: String = "[]",

    // Synchronisation Google Sheets & Verrouillage Optimiste (Colonnes 31-35 + File locale)
    val userId: String = "",
    val serverCreatedAt: String = "",
    val serverUpdatedAt: String = "",
    val updatedByUserId: String = "",
    val version: Long = 1L,
    val syncStatus: String = SYNC_STATUS_SYNCED, // SYNCED, PENDING_CREATE, PENDING_UPDATE, PENDING_DELETE, CONFLICT, ERROR
    val pendingRequestId: String = "",
    val syncError: String = "",
    val amountsHidden: Boolean = false
) {
    val items: List<VoucherItem>
        get() = parseItems()

    val isPendingSync: Boolean
        get() = syncStatus == SYNC_STATUS_PENDING_CREATE ||
            syncStatus == SYNC_STATUS_PENDING_UPDATE ||
            syncStatus == SYNC_STATUS_PENDING_DELETE

    val hasSyncConflict: Boolean
        get() = syncStatus == SYNC_STATUS_CONFLICT

    val hasSyncError: Boolean
        get() = syncStatus == SYNC_STATUS_ERROR

    val isLegacyDh: Boolean
        get() = currency.trim().uppercase() in setOf("DH", "DHS", "MAD")

    val normalizedCurrency: String
        get() = CURRENCY_EUR

    val displayCurrency: String
        get() = "€"

    val totalPriceEur: Double
        get() = if (isLegacyDh) toEuro(totalPrice, CURRENCY_DH) else roundCurrency(totalPrice)

    val advanceAmountEur: Double
        get() = if (isLegacyDh) toEuro(advanceAmount, CURRENCY_DH) else roundCurrency(advanceAmount)

    val remainingAmountEur: Double
        get() = if (isLegacyDh) toEuro(remainingAmount, CURRENCY_DH) else roundCurrency(remainingAmount)

    val externalCostEur: Double
        get() = if (isLegacyDh) toEuro(externalCost, CURRENCY_DH) else roundCurrency(externalCost)

    val hasNationalTransfer: Boolean
        get() = nationalTransferId.isNotBlank() || nationalCarrierName.isNotBlank()

    val nationalTransferCostEur: Double
        get() = roundCurrency(nationalTransferCost)

    val originCountry: String
        get() = resolveOriginCountry(
            departureCity = departureCity,
            senderPhone = senderPhone,
            senderAddress = senderAddress,
            currency = currency,
            destinationCity = destinationCity
        )

    val isCreatedInFrance: Boolean
        get() = originCountry == ORIGIN_FRANCE

    val isCreatedInMaroc: Boolean
        get() = originCountry == ORIGIN_MAROC

    val originFlag: String
        get() = if (isCreatedInFrance) "🇫🇷" else "🇲🇦"

    val originLabel: String
        get() = if (isCreatedInFrance) "France" else "Maroc"

    val creatorDisplayName: String
        get() {
            val fromHistory = parseHistory()
                .firstOrNull { it.actionType == "CREATION" }
                ?.authorName
                ?.trim()
                .orEmpty()
            if (fromHistory.isNotBlank()) return fromHistory
            if (validatedBy.isNotBlank()) return validatedBy.trim()
            if (userId.isNotBlank()) return userId.trim()
            return "Non précisé"
        }

    fun isOwnedBy(session: com.example.data.remote.UserSession?): Boolean {
        if (session == null || session.userId.isBlank() || userId.isBlank()) return false
        return userId.trim().equals(session.userId.trim(), ignoreCase = true)
    }

    /**
     * Vérifie si la colonne "Validé Par" (validatedBy) correspond au compte connecté.
     * Tolère les accents, la casse et un suffixe de ville éventuel (ex. "Amine (Rabat)", "Amine • Casa").
     */
    fun matchesValidatedBy(session: com.example.data.remote.UserSession?): Boolean {
        if (session == null || validatedBy.isBlank()) return false
        val rawNorm = normalizeAgentToken(validatedBy)
        if (rawNorm.isBlank()) return false
        val baseNorm = normalizeAgentToken(
            validatedBy.substringBefore('(').substringBefore('•').substringBefore(" - ")
        )
        val candidates = setOfNotNull(
            normalizeAgentToken(session.name).takeIf { it.isNotBlank() },
            normalizeAgentToken(session.username).takeIf { it.isNotBlank() },
            normalizeAgentToken(session.username.replace('.', ' ')).takeIf { it.isNotBlank() },
            normalizeAgentToken(session.userId).takeIf { it.isNotBlank() }
        )
        if (candidates.isEmpty()) return false
        return candidates.contains(rawNorm) || (baseNorm.isNotBlank() && candidates.contains(baseNorm))
    }

    /**
     * Attribution financière / statistiques d'un bon pour un profil USER :
     * suit prioritairement la colonne "Validé Par" (ex. "Amine") ; se replie sur userId si vide.
     */
    fun isAttributedTo(session: com.example.data.remote.UserSession?): Boolean {
        if (session == null) return false
        return if (validatedBy.isNotBlank()) {
            matchesValidatedBy(session)
        } else {
            isOwnedBy(session)
        }
    }

    val isPaid: Boolean
        get() = normalizePaymentStatus(paymentStatus) == "PAYE"

    val hasRemainingBalance: Boolean
        get() = !isPaid && remainingAmountEur > MONEY_EPSILON

    fun canUserViewAmounts(session: com.example.data.remote.UserSession?): Boolean {
        if (amountsHidden) return false
        if (session == null) return false
        if (session.isAdmin || session.isSuperUser) return true
        if (isAttributedTo(session)) return true
        return !isPaid
    }

    fun canUserDelete(session: com.example.data.remote.UserSession?): Boolean {
        if (session == null) return false
        if (session.isAdmin) return true
        return isOwnedBy(session)
    }

    fun canUserEditPrices(session: com.example.data.remote.UserSession?): Boolean {
        return canUserViewAmounts(session)
    }

    fun parseItems(): List<VoucherItem> {
        if (itemsJson.isBlank() || itemsJson == "[]") return emptyList()
        val list = mutableListOf<VoucherItem>()
        try {
            val array = JSONArray(itemsJson)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val cleanNature = stripItemStatusTags(obj.optString("nature", "Colis")).ifBlank { "Colis" }
                list.add(
                    VoucherItem(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        nature = cleanNature,
                        weightKg = obj.optDouble("weightKg", 0.0),
                        quantity = obj.optInt("quantity", 1),
                        price = obj.optDouble("price", 0.0),
                        notes = stripItemStatusTags(obj.optString("notes", "")),
                        status = ""
                    )
                )
            }
        } catch (_: Exception) {}
        return list
    }

    fun parseHistory(): List<AuditEntry> {
        if (historyJson.isBlank() || historyJson == "[]") return emptyList()
        val list = mutableListOf<AuditEntry>()
        try {
            val array = JSONArray(historyJson)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    AuditEntry(
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                        authorName = obj.optString("authorName", "Agent"),
                        actionType = obj.optString("actionType", "MODIFICATION"),
                        title = obj.optString("title", "Action"),
                        motif = obj.optString("motif", ""),
                        changes = obj.optString("changes", "")
                    )
                )
            }
        } catch (_: Exception) {}
        return list
    }

    fun toSheetItemsDetail(): String {
        val parsed = parseItems()
        if (parsed.isEmpty()) return "Colis standard"
        return parsed.joinToString(" | ") { item ->
            val cleanNature = stripItemStatusTags(item.nature).ifBlank { "Colis" }
            "${item.quantity}x $cleanNature (${item.weightKg}kg - ${item.price}EUR)"
        }
    }

    companion object {
        const val TRACKING_DIGIT_WIDTH = 6
        private val PURE_DIGITS_TRACKING_REGEX = Regex("""^#?(\d+)$""")
        private val DELIMITED_PREFIX_TRACKING_REGEX = Regex("""^(.*?[-_\s]+)(\d+)$""")
        private val ALPHA_PREFIX_TRACKING_REGEX = Regex("""^([A-Za-z]+)(\d+)$""")

        private fun padDigitsToStandardWidth(rawDigits: String): String {
            val stripped = rawDigits.trimStart('0').ifEmpty { "0" }
            return stripped.padStart(TRACKING_DIGIT_WIDTH, '0')
        }

        /**
         * Normalise tout numéro de bon au format standard 6 chiffres :
         * - "120" -> "000120"
         * - "00120" -> "000120"
         * - "0000120" -> "000120"
         * - "LT-120" -> "LT-000120"
         * - "LT-00401" -> "LT-000401"
         * - "1234567" -> "1234567" (aucune troncature)
         */
        fun normalizeTrackingNumber(raw: String?): String {
            val clean = raw.orEmpty().trim().trimStart('\'').trim()
            if (clean.isBlank()) return ""
            PURE_DIGITS_TRACKING_REGEX.matchEntire(clean)?.let { m ->
                return padDigitsToStandardWidth(m.groupValues[1])
            }
            DELIMITED_PREFIX_TRACKING_REGEX.matchEntire(clean)?.let { m ->
                val prefix = m.groupValues[1].uppercase(java.util.Locale.ROOT)
                return "$prefix${padDigitsToStandardWidth(m.groupValues[2])}"
            }
            ALPHA_PREFIX_TRACKING_REGEX.matchEntire(clean)?.let { m ->
                val prefix = m.groupValues[1].uppercase(java.util.Locale.ROOT)
                return "$prefix${padDigitsToStandardWidth(m.groupValues[2])}"
            }
            return clean
        }

        fun formatTrackingNumber(prefix: String?, sequence: Long): String {
            val cleanPrefix = prefix.orEmpty().trim().uppercase(java.util.Locale.ROOT)
            val safeSeq = sequence.coerceAtLeast(0L)
            return "$cleanPrefix${safeSeq.toString().padStart(TRACKING_DIGIT_WIDTH, '0')}"
        }

        fun trackingMatchKey(raw: String?): String =
            normalizeTrackingNumber(raw).lowercase(java.util.Locale.ROOT)

        fun normalizeTrackingListJson(json: String?): String {
            val list = DeliveryGroup.parseStringList(json.orEmpty())
            if (list.isEmpty()) return "[]"
            return DeliveryGroup.serializeStringList(list.map { normalizeTrackingNumber(it) })
        }

        const val CURRENCY_EUR = "EUR"
        const val CURRENCY_DH = "DH"
        const val DH_PER_EURO = 10.0
        const val MONEY_EPSILON = 0.009

        fun normalizePaymentStatus(raw: String?): String {
            val token = normalizeAgentToken(raw.orEmpty())
                .replace('-', ' ')
                .replace('_', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            return when (token) {
                "paye", "paid", "solde", "regle" -> "PAYE"
                "avance", "avance versee", "partiel", "acompte" -> "AVANCE"
                "non paye", "impaye", "unpaid", "non regle" -> "NON_PAYE"
                else -> "NON_PAYE"
            }
        }

        fun normalizeStatus(raw: String?): String {
            val token = normalizeAgentToken(raw.orEmpty())
                .replace('-', ' ')
                .replace('_', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            return when (token) {
                "livre", "delivered", "retire" -> "LIVRE"
                "arrive agence", "arrive en agence", "arrive", "en agence" -> "ARRIVE_AGENCE"
                "en transit", "transit", "charge", "loaded", "en route" -> "EN_TRANSIT"
                "annule", "cancelled", "canceled" -> "ANNULE"
                "en attente", "pending", "ouvert" -> "EN_ATTENTE"
                else -> "EN_ATTENTE"
            }
        }

        /**
         * Guarantees consistent financial fields across UI, Room, and Google Sheets sync.
         */
        fun reconcileFinancials(
            totalPrice: Double,
            advanceAmount: Double,
            paymentStatus: String?,
            remainingAmount: Double? = null
        ): Triple<Double, Double, String> {
            val safeTotal = roundCurrency(totalPrice.coerceAtLeast(0.0))
            val normPay = normalizePaymentStatus(paymentStatus)
            if (safeTotal <= MONEY_EPSILON) {
                return Triple(0.0, 0.0, if (normPay == "PAYE") "PAYE" else "NON_PAYE")
            }
            var safeAdv = roundCurrency(advanceAmount.coerceAtLeast(0.0))
            return when {
                normPay == "PAYE" -> Triple(safeTotal, 0.0, "PAYE")
                safeAdv >= safeTotal - MONEY_EPSILON -> Triple(safeTotal, 0.0, "PAYE")
                safeAdv > MONEY_EPSILON -> {
                    val rem = roundCurrency((safeTotal - safeAdv).coerceAtLeast(0.0))
                    if (rem <= MONEY_EPSILON) Triple(safeTotal, 0.0, "PAYE") else Triple(safeAdv, rem, "AVANCE")
                }
                normPay == "AVANCE" && remainingAmount != null && remainingAmount < safeTotal - MONEY_EPSILON -> {
                    val safeRem = roundCurrency(remainingAmount.coerceIn(0.0, safeTotal))
                    val derivedAdv = roundCurrency((safeTotal - safeRem).coerceAtLeast(0.0))
                    if (safeRem <= MONEY_EPSILON) Triple(safeTotal, 0.0, "PAYE") else Triple(derivedAdv, safeRem, "AVANCE")
                }
                else -> Triple(0.0, safeTotal, "NON_PAYE")
            }
        }

        const val ORIGIN_ALL = "TOUS"
        const val ORIGIN_MAROC = "MAROC"
        const val ORIGIN_FRANCE = "FRANCE"

        val MOROCCAN_CITIES_PRESET = listOf(
            "Casablanca", "Agadir", "Marrakech", "Rabat", "Tanger", "Fès",
            "Meknès", "Oujda", "Tétouan", "Kenitra", "Laâyoune", "Dakhla",
            "Nador", "Safi", "El Jadida", "Mohammedia", "Béni Mellal", "Essaouira"
        )

        val FRENCH_CITIES_PRESET = listOf(
            "Paris", "Lyon", "Marseille", "Toulouse", "Bordeaux", "Lille",
            "Nantes", "Strasbourg", "Montpellier", "Nice", "Rennes", "Grenoble",
            "Orléans", "Rouen", "Saint-Denis", "Créteil", "Versailles", "Avignon"
        )

        private val FRENCH_CITY_KEYS = setOf(
            "paris", "lyon", "marseille", "toulouse", "bordeaux", "lille", "nantes",
            "strasbourg", "montpellier", "nice", "rennes", "reims", "grenoble", "dijon",
            "angers", "saintetienne", "stetienne", "toulon", "lehavre", "nimes",
            "clermontferrand", "clermont", "roubaix", "tourcoing", "saintdenis", "stdenis",
            "creteil", "versailles", "argenteuil", "avignon", "perpignan", "orleans",
            "tours", "metz", "nancy", "rouen", "caen", "amiens", "mulhouse", "limoges",
            "poitiers", "pau", "bayonne", "larochelle", "annecy", "chambery", "valence",
            "beziers", "aubervilliers", "colombes", "aulnaysousbois", "aulnay", "nanterre",
            "boulognebillancourt", "boulogne", "vitrysurseine", "vitry", "asnieres",
            "asnieressurseine", "bobigny", "montreuil", "villeurbanne", "venissieux",
            "vaulxenvelin", "evry", "evrycourcouronnes", "corbeil", "corbeilessonnes",
            "melun", "meaux", "pontoise", "sarcelles", "cergy", "ivry", "ivrysurseine",
            "champigny", "champignysurmarne", "fontenay", "noisy", "noisylegrand",
            "noisylesec", "bondy", "drancy", "pantin", "levallois", "levalloisperret",
            "clichy", "gennevilliers", "courbevoie", "puteaux", "suresnes", "issy",
            "issylesmoulineaux", "antony", "massy", "palaiseau", "chartres", "blois",
            "bourges", "lemans", "brest", "quimper", "vannes", "lorient", "saintmalo",
            "laval", "troyes", "chalon", "chalonsursaone", "macon", "auxerre", "besancon",
            "belfort", "colmar", "dunkerque", "calais", "boulognesurmer", "douai",
            "valenciennes", "arras", "bethune", "lens", "beauvais", "compiegne",
            "charleville", "epinal", "thionville", "ajaccio", "bastia", "brive", "agen",
            "tarbes", "albi", "castres", "carcassonne", "narbonne", "sete", "arles",
            "aixenprovence", "aix", "martigues", "aubagne", "frejus", "cannes", "antibes",
            "grasse", "cagnes", "menton", "laseyne", "hyeres", "gap", "romans",
            "montelimar", "roanne", "bourgoin", "vienne", "villefranche", "thonon",
            "annemasse", "saintnazaire", "cholet", "larochesuryon", "niort", "angouleme",
            "perigueux", "bergerac", "chateauroux", "nevers", "moulins", "vichy",
            "aurillac", "rodez", "cahors", "montauban", "auch", "biarritz", "hendaye",
            "saintjeandeluz", "dax", "montdemarsan", "cognac", "saintes", "trappes",
            "mantes", "manteslajolie", "poissy", "lesmureaux", "dreux", "villeneuve",
            "savigny", "grigny", "risorangis", "etampes", "stains", "epinay",
            "epinaysurseine", "pierrefitte", "lacourneuve", "leblancmesnil",
            "sevran", "tremblay", "villepinte", "neuilly", "rueil", "rueilmalmaison",
            "meudon", "clamart", "bagneux", "montrouge", "malakoff", "chatillon",
            "chaville", "stcloud", "saintcloud", "france", "idf", "iledefrance"
        )

        private val MOROCCAN_CITY_KEYS = setOf(
            "casablanca", "casa", "agadir", "marrakech", "marrakesh", "rabat", "tanger",
            "tangier", "fes", "fez", "meknes", "oujda", "laayoune", "dakhla", "tetouan",
            "kenitra", "safi", "mohammedia", "eljadida", "jadida", "benimellal", "nador",
            "taroudant", "tiznit", "guelmim", "errachidia", "ouarzazate", "essaouira",
            "khouribga", "settat", "berrechid", "taza", "alhoceima", "hoceima", "inezgane",
            "aitmelloul", "sale", "temara", "skhirat", "khemisset", "larache",
            "ksarelkebir", "chefchaouen", "asilah", "martil", "fnideq", "mdiq", "berkane",
            "taourirt", "guercif", "sidikacem", "sidislimane", "ifrane", "azrou",
            "khenifra", "midelt", "tinghir", "zagora", "boujdour", "smara", "tantan",
            "sidiifni", "tata", "ouladteima", "biougra", "tafraout", "massa", "chtouka",
            "benguerir", "youssoufia", "chichaoua", "kelaatsraghna", "kelaa", "azemmour",
            "sidibennour", "benslimane", "bouskoura", "darbouazza", "nouaceur", "mediouna",
            "titmellil", "zenata", "fquihbensalah", "kasbatadla", "azilal", "demnate",
            "ouazzane", "sefrou", "boulemane", "drarga", "dcheira", "tikiouine", "maroc",
            "morocco"
        )

        private val EXPLICIT_FRANCE_MARKER = Regex("""(\(\s*fr\s*\)|\bfrance\b|\bfr$)""", RegexOption.IGNORE_CASE)
        private val EXPLICIT_MAROC_MARKER = Regex("""(\(\s*ma\s*\)|\bmaroc\b|\bmorocco\b|\bma$)""", RegexOption.IGNORE_CASE)

        fun normalizeOriginFilter(origin: String?): String {
            return when (origin?.trim()?.uppercase().orEmpty()) {
                ORIGIN_MAROC, "MA", "MOROCCO" -> ORIGIN_MAROC
                ORIGIN_FRANCE, "FR" -> ORIGIN_FRANCE
                else -> ORIGIN_ALL
            }
        }

        private fun detectCountryFromCity(city: String?): String? {
            val raw = city?.trim().orEmpty()
            if (raw.isBlank()) return null

            if (EXPLICIT_FRANCE_MARKER.containsMatchIn(raw)) return ORIGIN_FRANCE
            if (EXPLICIT_MAROC_MARKER.containsMatchIn(raw)) return ORIGIN_MAROC

            val norm = SavedCity.normalize(raw)
            if (norm.isBlank()) return null

            if (norm in FRENCH_CITY_KEYS) return ORIGIN_FRANCE
            if (norm in MOROCCAN_CITY_KEYS) return ORIGIN_MAROC

            // Match multi-word inputs like "Paris 13e", "Lyon Part-Dieu", "Casablanca Maârif"
            val tokens = raw.split(Regex("[,;/\\-\\s()]+"))
                .map { SavedCity.normalize(it) }
                .filter { it.length >= 3 }

            if (tokens.any { it in FRENCH_CITY_KEYS }) return ORIGIN_FRANCE
            if (tokens.any { it in MOROCCAN_CITY_KEYS }) return ORIGIN_MAROC

            if (norm.contains("france")) return ORIGIN_FRANCE
            if (norm.contains("maroc") || norm.contains("morocco")) return ORIGIN_MAROC

            return null
        }

        fun resolveOriginCountry(
            departureCity: String?,
            senderPhone: String? = null,
            senderAddress: String? = null,
            currency: String? = CURRENCY_EUR,
            destinationCity: String? = null
        ): String {
            // 1. Ville de départ (source principale : là où le bon a été créé)
            detectCountryFromCity(departureCity)?.let { return it }

            // 2. Indicatif téléphonique de l'expéditeur
            val rawPhone = senderPhone?.trim().orEmpty().replace(Regex("[\\s\\-().]"), "")
            when {
                rawPhone.startsWith("+33") || rawPhone.startsWith("0033") -> return ORIGIN_FRANCE
                rawPhone.startsWith("+212") || rawPhone.startsWith("00212") -> return ORIGIN_MAROC
                rawPhone.startsWith("33") && rawPhone.length >= 11 -> return ORIGIN_FRANCE
                rawPhone.startsWith("212") && rawPhone.length >= 12 -> return ORIGIN_MAROC
            }

            // 3. Mention explicite dans l'adresse expéditeur
            val address = senderAddress?.trim().orEmpty()
            if (address.isNotBlank()) {
                if (EXPLICIT_FRANCE_MARKER.containsMatchIn(address)) return ORIGIN_FRANCE
                if (EXPLICIT_MAROC_MARKER.containsMatchIn(address)) return ORIGIN_MAROC
                detectCountryFromCity(address)?.let { return it }
            }

            // 4. Ancienne devise DH (compatibilité historique uniquement) -> créé au Maroc
            if (currency?.trim()?.uppercase() in setOf("DH", "DHS", "MAD")) return ORIGIN_MAROC

            // 5. Fallback inverse sur la ville de destination (ex: destination Casablanca -> départ France)
            when (detectCountryFromCity(destinationCity)) {
                ORIGIN_MAROC -> return ORIGIN_FRANCE
                ORIGIN_FRANCE -> return ORIGIN_MAROC
            }

            return ORIGIN_MAROC
        }

        fun tagCityWithOriginIfUnknown(city: String, selectedOrigin: String): String {
            val clean = city.trim()
            if (clean.isBlank()) return clean
            val target = if (selectedOrigin == ORIGIN_FRANCE) ORIGIN_FRANCE else ORIGIN_MAROC
            val detected = detectCountryFromCity(clean)
            if (detected == target) return clean
            val suffix = if (target == ORIGIN_FRANCE) " (FR)" else " (MA)"
            val stripped = clean
                .replace(Regex("""\s*\(\s*(?:FR|MA)\s*\)\s*$""", RegexOption.IGNORE_CASE), "")
                .trim()
            return if (detectCountryFromCity(stripped) == target) stripped else "$stripped$suffix"
        }

        const val SYNC_STATUS_SYNCED = "SYNCED"
        const val SYNC_STATUS_PENDING_CREATE = "PENDING_CREATE"
        const val SYNC_STATUS_PENDING_UPDATE = "PENDING_UPDATE"
        const val SYNC_STATUS_PENDING_DELETE = "PENDING_DELETE"
        const val SYNC_STATUS_CONFLICT = "CONFLICT"
        const val SYNC_STATUS_ERROR = "ERROR"

        fun normalizeCurrency(code: String?): String {
            return CURRENCY_EUR
        }

        fun roundCurrency(amount: Double): Double {
            if (!amount.isFinite()) return 0.0
            return kotlin.math.round(amount * 100.0) / 100.0
        }

        fun toEuro(amount: Double, currency: String?): Double {
            val clean = currency?.trim()?.uppercase().orEmpty()
            return if (clean == "DH" || clean == "DHS" || clean == "MAD") roundCurrency(amount / DH_PER_EURO) else roundCurrency(amount)
        }

        fun fromEuro(amountEur: Double, targetCurrency: String?): Double {
            return roundCurrency(amountEur)
        }

        fun convertAmount(amount: Double, fromCurrency: String?, toCurrency: String?): Double {
            return toEuro(amount, fromCurrency)
        }

        fun serializeItems(items: List<VoucherItem>): String {
            val array = JSONArray()
            items.forEach { item ->
                val obj = JSONObject()
                obj.put("id", item.id)
                obj.put("nature", stripItemStatusTags(item.nature).ifBlank { "Colis" })
                obj.put("weightKg", item.weightKg)
                obj.put("quantity", item.quantity)
                obj.put("price", item.price)
                obj.put("notes", stripItemStatusTags(item.notes))
                array.put(obj)
            }
            return array.toString()
        }

        fun serializeHistory(entries: List<AuditEntry>): String {
            val array = JSONArray()
            entries.forEach { entry ->
                val obj = JSONObject()
                obj.put("timestamp", entry.timestamp)
                obj.put("authorName", entry.authorName)
                obj.put("actionType", entry.actionType)
                obj.put("title", entry.title)
                obj.put("motif", entry.motif)
                obj.put("changes", entry.changes)
                array.put(obj)
            }
            return array.toString()
        }

        private val ITEM_STATUS_TAG_REGEX = Regex(
            """\s*[\[\(]\s*(?:PENDING|LOADED|DELIVERED|EN_ATTENTE|EN_TRANSIT|ARRIVE_AGENCE|CHARGE|CHARGÉ|LIVRE|LIVRÉ|ANNULE|ANNULÉ)\s*[\]\)]\s*""",
            RegexOption.IGNORE_CASE
        )

        private val ITEM_STATUS_TRAILING_REGEX = Regex(
            """(?:\s*[-–•:|]\s*|\s+)(?:PENDING|LOADED|DELIVERED)\s*$""",
            RegexOption.IGNORE_CASE
        )

        fun stripItemStatusTags(raw: String): String {
            if (raw.isBlank()) return raw
            return raw
                .replace(ITEM_STATUS_TAG_REGEX, " ")
                .replace(ITEM_STATUS_TRAILING_REGEX, "")
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
                .trim('|', '-', '–', '•')
                .trim()
        }

        private val SHEET_ITEM_REGEX = Regex(
            """^\s*(\d+)\s*x\s+(.+?)\s*\(\s*([\d.,]+)\s*kg\s*-\s*([\d.,]+)\s*(?:DH|DHS|MAD|EUR|€)\s*\)\s*(?:\[([A-Za-z_]+)\])?\s*$""",
            RegexOption.IGNORE_CASE
        )

        private val SHEET_ITEM_QTY_ONLY_REGEX = Regex(
            """^\s*(\d+)\s*x\s+(.+?)\s*$""",
            RegexOption.IGNORE_CASE
        )

        fun parseItemsFromSheetDetail(detail: String, fallbackVoucherStatus: String): List<VoucherItem> {
            val clean = stripItemStatusTags(detail.trim())
            if (clean.isBlank() || clean == "Colis standard") return emptyList()

            val parts = clean.split(" | ")
                .map { stripItemStatusTags(it) }
                .filter { it.isNotEmpty() }
            val result = mutableListOf<VoucherItem>()
            parts.forEachIndexed { idx, part ->
                val match = SHEET_ITEM_REGEX.matchEntire(part)
                if (match != null) {
                    val qty = match.groupValues[1].toIntOrNull() ?: 1
                    val nature = stripItemStatusTags(match.groupValues[2]).ifBlank { "Colis" }
                    val weight = match.groupValues[3].replace(',', '.').toDoubleOrNull() ?: 0.0
                    val price = match.groupValues[4].replace(',', '.').toDoubleOrNull() ?: 0.0
                    result.add(
                        VoucherItem(
                            id = "sheet-item-${idx + 1}",
                            nature = nature,
                            weightKg = weight,
                            quantity = qty,
                            price = price,
                            status = ""
                        )
                    )
                } else {
                    val qtyMatch = SHEET_ITEM_QTY_ONLY_REGEX.matchEntire(part)
                    val qty = qtyMatch?.groupValues?.get(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val nature = stripItemStatusTags(qtyMatch?.groupValues?.get(2) ?: part).ifBlank { "Colis" }
                    result.add(
                        VoucherItem(
                            id = "sheet-item-${idx + 1}",
                            nature = nature,
                            quantity = qty,
                            status = ""
                        )
                    )
                }
            }
            return result
        }

        fun buildChangedFieldsSummary(old: Voucher, updated: Voucher): String {
            val changed = mutableListOf<String>()
            if (old.trackingNumber != updated.trackingNumber) changed.add("N° Suivi")
            if (old.departureCity != updated.departureCity || old.destinationCity != updated.destinationCity) changed.add("Trajet")
            if (old.senderName != updated.senderName || old.senderPhone != updated.senderPhone) changed.add("Expéditeur")
            if (old.recipientName != updated.recipientName || old.recipientPhone != updated.recipientPhone) changed.add("Destinataire")
            if (old.totalColis != updated.totalColis || old.totalWeightKg != updated.totalWeightKg || old.itemsJson != updated.itemsJson) changed.add("Colis")
            if (old.totalPrice != updated.totalPrice || old.currency != updated.currency || old.advanceAmount != updated.advanceAmount || old.paymentStatus != updated.paymentStatus || old.paymentMethod != updated.paymentMethod) changed.add("Paiement")
            if (old.status != updated.status) changed.add("Statut (${old.status} -> ${updated.status})")
            if (old.pickupCin != updated.pickupCin) changed.add("CIN Retrait")
            if (old.isValidated != updated.isValidated) changed.add("Validation")
            if (old.remarks != updated.remarks) changed.add("Remarque")
            if (old.isExternalTransport != updated.isExternalTransport || old.externalCarrierName != updated.externalCarrierName || old.externalCost != updated.externalCost) changed.add("Transport Externe")
            if (old.nationalTransferId != updated.nationalTransferId || old.nationalCarrierName != updated.nationalCarrierName || old.nationalDestinationCity != updated.nationalDestinationCity || old.nationalTransferCost != updated.nationalTransferCost) changed.add("Transport National")
            return if (changed.isEmpty()) "Mise à jour générale" else changed.joinToString(", ")
        }

        fun normalizeAgentToken(raw: String): String {
            if (raw.isBlank()) return ""
            val nfd = java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFD)
            val withoutAccents = nfd.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            return withoutAccents
                .lowercase(java.util.Locale.ROOT)
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}
