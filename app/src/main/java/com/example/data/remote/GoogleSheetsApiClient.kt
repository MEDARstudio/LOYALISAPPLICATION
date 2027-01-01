package com.example.data.remote

import com.example.data.model.Voucher
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ServerHistoryEntry(
    val timestamp: String,
    val action: String,
    val trackingNumber: String,
    val userId: String,
    val userName: String,
    val role: String,
    val oldVersion: Long,
    val newVersion: Long,
    val changedFields: String,
    val details: String,
    val requestId: String
)

data class PublicAccount(
    val userId: String,
    val fullName: String,
    val agencyCity: String,
    val status: String
) {
    val isPending: Boolean get() = status.equals("EN_ATTENTE", ignoreCase = true)
    val isActive: Boolean get() = status.equals("ACTIF", ignoreCase = true)
}

data class UploadedPhotoResult(
    val photoUrl: String,
    val photoType: String,
    val trackingNumber: String,
    val bonReelPhotoUri: String,
    val casePhotosJson: String
)

sealed class ApiResponse<out T> {
    data class Success<T>(
        val data: T,
        val message: String = "",
        val duplicatePrevented: Boolean = false
    ) : ApiResponse<T>()

    data class Error(
        val code: String,
        val message: String,
        val serverVoucher: Voucher? = null,
        val isNetworkError: Boolean = false
    ) : ApiResponse<Nothing>() {
        val isVersionConflict: Boolean get() = code == "VERSION_CONFLICT"
        val isDuplicateTracking: Boolean get() = code == "DUPLICATE_TRACKING"
        val isUnauthorized: Boolean
            get() = code == "UNAUTHORIZED" ||
                code == "SESSION_EXPIRED" ||
                code == "ACCOUNT_SUSPENDED" ||
                code == "ACCOUNT_PENDING" ||
                code == "SESSION_REVOKED" ||
                code == "PIN_CHANGED"
        val isAccountSuspended: Boolean get() = code == "ACCOUNT_SUSPENDED"
        val isAccountPending: Boolean get() = code == "ACCOUNT_PENDING"
        val isSessionRevoked: Boolean get() = code == "SESSION_REVOKED" || code == "PIN_CHANGED"
        val isForbidden: Boolean get() = code == "FORBIDDEN"
    }
}

class GoogleSheetsApiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(okhttp3.ConnectionPool(5, 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun ping(webAppUrl: String): ApiResponse<String> {
        val payload = JSONObject().put("action", "ping")
        return executeJson(webAppUrl, payload) { json ->
            json.optString("service", "Loyalis Trans Sheets API")
        }
    }

    suspend fun listAccounts(webAppUrl: String): ApiResponse<List<PublicAccount>> {
        val payload = JSONObject().put("action", "listAccounts")
        return executeJson(webAppUrl, payload) { json ->
            val arr = json.optJSONArray("accounts") ?: JSONArray()
            val list = mutableListOf<PublicAccount>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("userId", "").trim()
                val name = obj.optString("fullName", "").trim()
                if (id.isBlank() && name.isBlank()) continue
                list.add(
                    PublicAccount(
                        userId = id,
                        fullName = name.ifBlank { id },
                        agencyCity = obj.optString("agencyCity", "").trim(),
                        status = obj.optString("status", "EN_ATTENTE").trim().uppercase()
                    )
                )
            }
            list
        }
    }

    suspend fun registerAccount(
        webAppUrl: String,
        fullName: String,
        agencyCity: String,
        pin: String,
        requestId: String = UUID.randomUUID().toString()
    ): ApiResponse<PublicAccount> {
        val payload = JSONObject()
            .put("action", "registerAccount")
            .put("fullName", fullName.trim())
            .put("agencyCity", agencyCity.trim())
            .put("pin", pin.trim())
            .put("requestId", requestId)

        return executeJson(webAppUrl, payload) { json ->
            val obj = json.getJSONObject("account")
            PublicAccount(
                userId = obj.optString("userId", ""),
                fullName = obj.optString("fullName", fullName.trim()),
                agencyCity = obj.optString("agencyCity", agencyCity.trim()),
                status = obj.optString("status", "EN_ATTENTE").trim().uppercase()
            )
        }
    }

    suspend fun loginByAccount(webAppUrl: String, userId: String, pin: String): ApiResponse<UserSession> {
        val payload = JSONObject()
            .put("action", "login")
            .put("userId", userId.trim())
            .put("pin", pin.trim())

        return executeJson(webAppUrl, payload) { json ->
            val token = json.optString("token", "")
            val expiresAt = json.optLong("expiresAt", System.currentTimeMillis() + 30L * 24 * 3600 * 1000)
            val userObj = json.getJSONObject("user")
            if (token.isBlank()) {
                throw IllegalStateException("Jeton serveur absent de la réponse.")
            }
            parseUserSession(token, expiresAt, userObj)
        }
    }

    suspend fun login(webAppUrl: String, username: String, pin: String): ApiResponse<UserSession> {
        val payload = JSONObject()
            .put("action", "login")
            .put("username", username.trim())
            .put("pin", pin.trim())

        return executeJson(webAppUrl, payload) { json ->
            val token = json.optString("token", "")
            val expiresAt = json.optLong("expiresAt", System.currentTimeMillis() + 30L * 24 * 3600 * 1000)
            val userObj = json.getJSONObject("user")
            if (token.isBlank()) {
                throw IllegalStateException("Jeton serveur absent de la réponse.")
            }
            parseUserSession(token, expiresAt, userObj)
        }
    }

    suspend fun loginSimpleUser(webAppUrl: String, name: String, agencyCity: String): ApiResponse<UserSession> {
        val payload = JSONObject()
            .put("action", "loginUser")
            .put("name", name.trim())
            .put("agencyCity", agencyCity.trim())

        return executeJson(webAppUrl, payload) { json ->
            val token = json.optString("token", "")
            val expiresAt = json.optLong("expiresAt", System.currentTimeMillis() + 30L * 24 * 3600 * 1000)
            val userObj = json.getJSONObject("user")
            if (token.isBlank()) {
                throw IllegalStateException("Jeton serveur absent de la réponse.")
            }
            parseUserSession(token, expiresAt, userObj)
        }
    }

    suspend fun uploadPhoto(
        webAppUrl: String,
        token: String,
        trackingNumber: String,
        photoType: String,
        fileName: String,
        base64Data: String
    ): ApiResponse<UploadedPhotoResult> {
        val payload = JSONObject()
            .put("action", "uploadPhoto")
            .put("token", token)
            .put("trackingNumber", Voucher.normalizeTrackingNumber(trackingNumber))
            .put("photoType", photoType.trim().uppercase())
            .put("fileName", fileName.trim())
            .put("base64Data", base64Data)

        return executeJson(webAppUrl, payload) { json ->
            UploadedPhotoResult(
                photoUrl = json.optString("photoUrl", ""),
                photoType = json.optString("photoType", photoType),
                trackingNumber = json.optString("trackingNumber", trackingNumber),
                bonReelPhotoUri = json.optString("bonReelPhotoUri", ""),
                casePhotosJson = json.optString("casePhotosJson", "[]")
            )
        }
    }

    suspend fun whoAmI(webAppUrl: String, token: String): ApiResponse<UserSession> {
        val payload = JSONObject()
            .put("action", "whoami")
            .put("token", token)

        return executeJson(webAppUrl, payload) { json ->
            val expiresAt = json.optLong("expiresAt", System.currentTimeMillis() + 12L * 3600 * 1000)
            val userObj = json.getJSONObject("user")
            parseUserSession(token, expiresAt, userObj)
        }
    }

    data class VouchersAndUser(
        val vouchers: List<Voucher>,
        val user: UserSession? = null
    )

    data class SyncBundleResult(
        val vouchers: List<Voucher>,
        val user: UserSession? = null,
        val carriers: List<com.example.data.model.SavedCarrier> = emptyList(),
        val departures: List<com.example.data.model.DepartureGroup> = emptyList(),
        val deliveryGroups: List<com.example.data.model.DeliveryGroup> = emptyList(),
        val transfers: List<com.example.data.model.NationalTransfer> = emptyList(),
        val hasCarriers: Boolean = false,
        val hasDepartures: Boolean = false,
        val hasDeliveryGroups: Boolean = false,
        val hasTransfers: Boolean = false
    )

    suspend fun fetchSyncBundle(
        webAppUrl: String,
        token: String,
        currentExpiresAt: Long = System.currentTimeMillis() + 30L * 24 * 3600 * 1000
    ): ApiResponse<SyncBundleResult> {
        val payload = JSONObject()
            .put("action", "syncBundle")
            .put("token", token)

        return executeJson(webAppUrl, payload) { json ->
            val vouchersArr = json.optJSONArray("vouchers") ?: JSONArray()
            val vouchers = buildList {
                for (i in 0 until vouchersArr.length()) {
                    val obj = vouchersArr.optJSONObject(i) ?: continue
                    add(parseVoucherFromJson(obj))
                }
            }
            val userObj = json.optJSONObject("user")
            val parsedUser = if (userObj != null) {
                parseUserSession(token, currentExpiresAt, userObj)
            } else null

            val hasCarriers = json.has("carriers") && !json.isNull("carriers")
            val carriers = if (hasCarriers) {
                val cArr = json.optJSONArray("carriers") ?: JSONArray()
                buildList {
                    for (i in 0 until cArr.length()) {
                        val obj = cArr.optJSONObject(i) ?: continue
                        val name = safeOptString(obj, "name", "").trim()
                        if (name.isBlank()) continue
                        add(
                            com.example.data.model.SavedCarrier(
                                name = name,
                                phone = safeOptString(obj, "phone", "").trim(),
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            } else emptyList()

            val hasDepartures = json.has("departures") && !json.isNull("departures")
            val departures = if (hasDepartures) {
                val dArr = json.optJSONArray("departures") ?: JSONArray()
                buildList {
                    for (i in 0 until dArr.length()) {
                        val obj = dArr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        if (id.isBlank()) continue
                        add(parseDepartureGroup(obj))
                    }
                }
            } else emptyList()

            val hasDeliveryGroups = json.has("deliveryGroups") && !json.isNull("deliveryGroups")
            val deliveryGroups = if (hasDeliveryGroups) {
                val gArr = json.optJSONArray("deliveryGroups") ?: JSONArray()
                buildList {
                    for (i in 0 until gArr.length()) {
                        val obj = gArr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        if (id.isBlank()) continue
                        add(parseDeliveryGroup(obj))
                    }
                }
            } else emptyList()

            val hasTransfers = json.has("transfers") && !json.isNull("transfers")
            val transfers = if (hasTransfers) {
                val tArr = json.optJSONArray("transfers") ?: JSONArray()
                buildList {
                    for (i in 0 until tArr.length()) {
                        val obj = tArr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        if (id.isBlank()) continue
                        add(parseNationalTransfer(obj))
                    }
                }
            } else emptyList()

            SyncBundleResult(
                vouchers = vouchers,
                user = parsedUser,
                carriers = carriers,
                departures = departures,
                deliveryGroups = deliveryGroups,
                transfers = transfers,
                hasCarriers = hasCarriers,
                hasDepartures = hasDepartures,
                hasDeliveryGroups = hasDeliveryGroups,
                hasTransfers = hasTransfers
            )
        }
    }

    suspend fun listVouchers(webAppUrl: String, token: String): ApiResponse<List<Voucher>> {
        return when (val res = listVouchersWithUser(webAppUrl, token)) {
            is ApiResponse.Success -> ApiResponse.Success(res.data.vouchers, res.message, res.duplicatePrevented)
            is ApiResponse.Error -> res
        }
    }

    suspend fun listVouchersWithUser(
        webAppUrl: String,
        token: String,
        currentExpiresAt: Long = System.currentTimeMillis() + 30L * 24 * 3600 * 1000
    ): ApiResponse<VouchersAndUser> {
        val payload = JSONObject()
            .put("action", "listVouchers")
            .put("token", token)

        return executeJson(webAppUrl, payload) { json ->
            val arr = json.optJSONArray("vouchers") ?: JSONArray()
            val list = mutableListOf<Voucher>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(parseVoucherFromJson(obj))
            }
            val userObj = json.optJSONObject("user")
            val parsedUser = if (userObj != null) {
                parseUserSession(token, currentExpiresAt, userObj)
            } else null
            VouchersAndUser(vouchers = list, user = parsedUser)
        }
    }

    suspend fun createVoucher(
        webAppUrl: String,
        token: String,
        requestId: String,
        voucher: Voucher
    ): ApiResponse<Voucher> {
        val payload = JSONObject()
            .put("action", "createVoucher")
            .put("token", token)
            .put("requestId", requestId)
            .put("voucher", serializeVoucherToJson(voucher))

        return executeJson(webAppUrl, payload) { json ->
            parseVoucherFromJson(json.getJSONObject("voucher"), existingLocal = voucher)
        }
    }

    suspend fun updateVoucher(
        webAppUrl: String,
        token: String,
        requestId: String,
        originalTrackingNumber: String,
        expectedVersion: Long,
        changedFields: String,
        forceOverwrite: Boolean,
        voucher: Voucher
    ): ApiResponse<Voucher> {
        val payload = JSONObject()
            .put("action", "updateVoucher")
            .put("token", token)
            .put("requestId", requestId)
            .put("originalTrackingNumber", originalTrackingNumber)
            .put("expectedVersion", expectedVersion)
            .put("changedFields", changedFields)
            .put("forceOverwrite", forceOverwrite)
            .put("voucher", serializeVoucherToJson(voucher))

        return executeJson(webAppUrl, payload) { json ->
            parseVoucherFromJson(json.getJSONObject("voucher"), existingLocal = voucher)
        }
    }

    suspend fun deleteVoucher(
        webAppUrl: String,
        token: String,
        requestId: String,
        trackingNumber: String
    ): ApiResponse<String> {
        val payload = JSONObject()
            .put("action", "deleteVoucher")
            .put("token", token)
            .put("requestId", requestId)
            .put("trackingNumber", trackingNumber)

        return executeJson(webAppUrl, payload) { json ->
            json.optString("message", "Bon supprimé.")
        }
    }

    suspend fun getHistory(
        webAppUrl: String,
        token: String,
        limit: Int = 100
    ): ApiResponse<List<ServerHistoryEntry>> {
        val payload = JSONObject()
            .put("action", "getHistory")
            .put("token", token)
            .put("limit", limit)

        return executeJson(webAppUrl, payload) { json ->
            val arr = json.optJSONArray("history") ?: JSONArray()
            val list = mutableListOf<ServerHistoryEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    ServerHistoryEntry(
                        timestamp = obj.optString("timestamp", ""),
                        action = obj.optString("action", ""),
                        trackingNumber = obj.optString("trackingNumber", ""),
                        userId = obj.optString("userId", ""),
                        userName = obj.optString("userName", ""),
                        role = obj.optString("role", ""),
                        oldVersion = obj.optLong("oldVersion", 0L),
                        newVersion = obj.optLong("newVersion", 0L),
                        changedFields = obj.optString("changedFields", ""),
                        details = obj.optString("details", ""),
                        requestId = obj.optString("requestId", "")
                    )
                )
            }
            list
        }
    }

    private suspend fun <T> executeJson(
        webAppUrl: String,
        payload: JSONObject,
        parser: (JSONObject) -> T
    ): ApiResponse<T> = withContext(Dispatchers.IO) {
        val cleanUrl = webAppUrl.trim()
        if (cleanUrl.isBlank()) {
            return@withContext ApiResponse.Error(
                code = "MISSING_URL",
                message = "URL Google Apps Script non configurée. Renseignez l'URL /exec dans les paramètres serveur."
            )
        }
        if (!cleanUrl.startsWith("https://")) {
            return@withContext ApiResponse.Error(
                code = "INVALID_URL",
                message = "L'URL Apps Script doit commencer par https://"
            )
        }

        try {
            val request = Request.Builder()
                .url(cleanUrl)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .addHeader("Accept", "application/json")
                .addHeader("User-Agent", "LoyalisTrans-Android/${com.example.BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty().trim()
                if (rawBody.startsWith("<") || rawBody.contains("<!DOCTYPE html", ignoreCase = true)) {
                    return@withContext ApiResponse.Error(
                        code = "HTML_RESPONSE",
                        message = "Le serveur Apps Script a renvoyé une page HTML (vérifiez que le déploiement Web App autorise l'accès à 'Tout le monde')."
                    )
                }

                if (rawBody.isBlank()) {
                    return@withContext ApiResponse.Error(
                        code = "EMPTY_RESPONSE",
                        message = "Réponse vide du serveur (HTTP ${response.code})."
                    )
                }

                val json = JSONObject(rawBody)
                val success = json.optBoolean("success", false)
                val message = json.optString("message", "")

                if (!response.isSuccessful || !success) {
                    val code = json.optString("code", "HTTP_${response.code}")
                    val serverVoucherObj = json.optJSONObject("serverVoucher") ?: json.optJSONObject("voucher")
                    val serverVoucher = serverVoucherObj?.let { parseVoucherFromJson(it) }
                    return@withContext ApiResponse.Error(
                        code = code,
                        message = message.ifBlank { "Erreur serveur ($code)" },
                        serverVoucher = serverVoucher
                    )
                }

                val parsed = parser(json)
                val duplicatePrevented = json.optBoolean("duplicatePrevented", false)
                ApiResponse.Success(
                    data = parsed,
                    message = message,
                    duplicatePrevented = duplicatePrevented
                )
            }
        } catch (e: IOException) {
            ApiResponse.Error(
                code = "NETWORK_ERROR",
                message = "Connexion réseau impossible : ${e.localizedMessage ?: "Hors ligne"}",
                isNetworkError = true
            )
        } catch (e: Exception) {
            ApiResponse.Error(
                code = "PARSE_OR_CLIENT_ERROR",
                message = "Réponse serveur invalide : ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        }
    }

    private fun parseUserSession(token: String, expiresAt: Long, userObj: JSONObject): UserSession {
        val normalizedRole = UserSession.normalizeRole(userObj.optString("role", UserSession.ROLE_USER))
        val isAdmin = normalizedRole == UserSession.ROLE_ADMIN
        return UserSession(
            token = token,
            expiresAt = expiresAt,
            userId = userObj.optString("userId", ""),
            username = userObj.optString("username", ""),
            name = userObj.optString("name", userObj.optString("username", "")),
            role = normalizedRole,
            agencyCity = userObj.optString("agencyCity", "").trim(),
            canDelete = isAdmin,
            canValidate = userObj.optBoolean("canValidate", true),
            pinVersion = userObj.optInt("pinVersion", 1).coerceAtLeast(1),
            canCreateGroup = userObj.optBoolean("canCreateGroup", false)
        )
    }

    fun serializeVoucherToJson(v: Voucher): JSONObject {
        val heureCreation = Formatters.formatTime(v.createdAt)
        val (reconciledAdvance, reconciledRemaining, reconciledPayStatus) = Voucher.reconcileFinancials(
            totalPrice = v.totalPriceEur,
            advanceAmount = v.advanceAmountEur,
            paymentStatus = v.paymentStatus,
            remainingAmount = v.remainingAmountEur
        )
        val normalizedStatus = Voucher.normalizeStatus(v.status)
        return JSONObject()
            .put("trackingNumber", v.trackingNumber)
            .put("date", v.date)
            .put("heureCreation", heureCreation)
            .put("departureCity", v.departureCity)
            .put("destinationCity", v.destinationCity)
            .put("senderName", v.senderName)
            .put("senderCin", v.senderCin)
            .put("senderPhone", v.senderPhone)
            .put("senderAddress", v.senderAddress)
            .put("recipientName", v.recipientName)
            .put("recipientPhone", v.recipientPhone)
            .put("recipientAddress", v.recipientAddress)
            .put("totalColis", v.totalColis)
            .put("totalWeightKg", v.totalWeightKg)
            .put("totalPrice", v.totalPriceEur)
            .put("currency", Voucher.CURRENCY_EUR)
            .put("advanceAmount", reconciledAdvance)
            .put("remainingAmount", reconciledRemaining)
            .put("paymentStatus", reconciledPayStatus)
            .put("paymentMethod", v.paymentMethod)
            .put("status", normalizedStatus)
            .put("isValidated", v.isValidated)
            .put("validatedBy", v.validatedBy)
            .put("remarks", v.remarks)
            .put("retrievalCode", v.retrievalCode)
            .put("pickupCin", v.pickupCin)
            .put("isExternalTransport", v.isExternalTransport)
            .put("externalCarrierName", if (v.isExternalTransport) v.externalCarrierName else "")
            .put("externalCarrierVoucherRef", if (v.isExternalTransport) v.externalCarrierVoucherRef else "")
            .put("externalCost", if (v.isExternalTransport) v.externalCostEur else 0.0)
            .put("nationalTransferId", v.nationalTransferId)
            .put("nationalCarrierName", v.nationalCarrierName)
            .put("nationalDestinationCity", v.nationalDestinationCity)
            .put("nationalTransferCost", v.nationalTransferCostEur)
            .put(
                "detailArticles",
                if (v.isLegacyDh) {
                    v.parseItems().joinToString(" | ") { item ->
                        val cleanNature = Voucher.stripItemStatusTags(item.nature).ifBlank { "Colis" }
                        val eurP = Voucher.roundCurrency(item.price / Voucher.DH_PER_EURO)
                        "${item.quantity}x $cleanNature (${item.weightKg}kg - ${eurP}EUR)"
                    }.ifBlank { "Colis standard" }
                } else v.toSheetItemsDetail()
            )
            .put("userId", v.userId)
            .put("version", v.version)
            .put(
                "bonReelPhotoUri",
                v.bonReelPhotoUri?.takeIf { com.example.util.PhotoStorageHelper.isRemoteUrl(it) } ?: ""
            )
            .put(
                "casePhotosJson",
                JSONArray().apply {
                    com.example.util.PhotoStorageHelper.parseParcelPhotoPaths(v.casePhotosJson)
                        .filter { com.example.util.PhotoStorageHelper.isRemoteUrl(it) }
                        .forEach { put(it) }
                }.toString()
            )
    }

    fun parseVoucherFromJson(obj: JSONObject, existingLocal: Voucher? = null): Voucher {
        val tracking = Voucher.normalizeTrackingNumber(safeOptString(obj, "trackingNumber", existingLocal?.trackingNumber ?: ""))
        val destCity = safeOptString(obj, "destinationCity", existingLocal?.destinationCity ?: "Casablanca").trim().ifBlank { "Casablanca" }
        val depCity = safeOptString(obj, "departureCity", existingLocal?.departureCity ?: "Casablanca").trim().ifBlank { "Casablanca" }
        val status = Voucher.normalizeStatus(safeOptString(obj, "status", existingLocal?.status ?: "EN_ATTENTE"))
        val detailArticles = safeOptString(obj, "detailArticles", "")

        val parsedItems = Voucher.parseItemsFromSheetDetail(detailArticles, status)
        val itemsJson = when {
            obj.has("detailArticles") -> {
                if (parsedItems.isNotEmpty()) Voucher.serializeItems(parsedItems) else "[]"
            }
            parsedItems.isNotEmpty() -> Voucher.serializeItems(parsedItems)
            existingLocal != null && existingLocal.itemsJson != "[]" -> existingLocal.itemsJson
            else -> "[]"
        }

        val seqDigits = tracking.filter { it.isDigit() }.toLongOrNull()
        val seqNum = maxOf(seqDigits ?: 1L, existingLocal?.sequenceNumber ?: 1L)

        val deterministicId = existingLocal?.id
            ?: UUID.nameUUIDFromBytes("loyalis-sheet-$tracking".lowercase().toByteArray()).toString()

        val rawDate = safeOptString(obj, "date", existingLocal?.date ?: "")
        val normalizedDate = if (obj.has("date")) {
            if (rawDate.isBlank()) "" else com.example.data.model.DepartureGroup.normalizeIsoDate(rawDate).ifBlank { rawDate.trim() }
        } else {
            com.example.data.model.DepartureGroup.normalizeIsoDate(existingLocal?.date ?: "")
                .ifBlank { existingLocal?.date ?: "" }
        }

        val createdEpoch = existingLocal?.createdAt ?: parseDateAndTimeMillis(
            normalizedDate,
            safeOptString(obj, "heureCreation", "")
        )

        val serverCreator = safeOptString(obj, "createdByName", "").trim()
        val resolvedHistoryJson = run {
            val baseHistory = (existingLocal?.historyJson ?: "[]").ifBlank { "[]" }
            if (serverCreator.isBlank()) {
                baseHistory
            } else {
                val parsedHist = (existingLocal ?: Voucher(
                    trackingNumber = tracking,
                    date = "",
                    senderName = "",
                    senderPhone = "",
                    recipientName = "",
                    recipientDestination = destCity,
                    recipientPhone = "",
                    historyJson = baseHistory
                )).parseHistory().toMutableList()
                val creationIdx = parsedHist.indexOfFirst { it.actionType == "CREATION" }
                if (creationIdx >= 0) {
                    if (parsedHist[creationIdx].authorName.isBlank() || parsedHist[creationIdx].authorName == "Agent") {
                        parsedHist[creationIdx] = parsedHist[creationIdx].copy(authorName = serverCreator)
                    }
                } else {
                    parsedHist.add(
                        0,
                        com.example.data.model.AuditEntry(
                            timestamp = createdEpoch,
                            authorName = serverCreator,
                            actionType = "CREATION",
                            title = "Bon créé en agence",
                            motif = "Synchronisé depuis Google Sheets"
                        )
                    )
                }
                Voucher.serializeHistory(parsedHist)
            }
        }

        val rawCurr = safeOptString(obj, "currency", "").trim().uppercase()
        val isLegacyDh = rawCurr in setOf("DH", "DHS", "MAD")
        val isExt = parseExternalTransportFlag(obj, existingLocal)
        val isValidated = parseSheetBoolean(obj, "isValidated", existingLocal?.isValidated ?: false)
        val parsedTotal = run {
            val raw = safeOptDouble(obj, "totalPrice", existingLocal?.totalPrice ?: 0.0)
            if (isLegacyDh) Voucher.roundCurrency(raw / Voucher.DH_PER_EURO) else Voucher.roundCurrency(raw)
        }
        val parsedAdvance = run {
            val raw = safeOptDouble(obj, "advanceAmount", existingLocal?.advanceAmount ?: 0.0)
            if (isLegacyDh) Voucher.roundCurrency(raw / Voucher.DH_PER_EURO) else Voucher.roundCurrency(raw)
        }
        val parsedRemaining = run {
            val raw = safeOptDouble(obj, "remainingAmount", existingLocal?.remainingAmount ?: 0.0)
            if (isLegacyDh) Voucher.roundCurrency(raw / Voucher.DH_PER_EURO) else Voucher.roundCurrency(raw)
        }
        val rawPayStatus = safeOptString(obj, "paymentStatus", existingLocal?.paymentStatus ?: "NON_PAYE")
        val (reconciledAdvance, reconciledRemaining, reconciledPayStatus) = Voucher.reconcileFinancials(
            totalPrice = parsedTotal,
            advanceAmount = parsedAdvance,
            paymentStatus = rawPayStatus,
            remainingAmount = parsedRemaining
        )
        return Voucher(
            id = deterministicId,
            trackingNumber = tracking,
            sequenceNumber = seqNum,
            date = normalizedDate,
            createdAt = createdEpoch,
            updatedAt = System.currentTimeMillis(),
            senderName = safeOptString(obj, "senderName", existingLocal?.senderName ?: ""),
            senderCin = safeOptString(obj, "senderCin", existingLocal?.senderCin ?: ""),
            senderPhone = safeOptString(obj, "senderPhone", existingLocal?.senderPhone ?: ""),
            senderAddress = safeOptString(obj, "senderAddress", existingLocal?.senderAddress ?: ""),
            recipientName = safeOptString(obj, "recipientName", existingLocal?.recipientName ?: ""),
            recipientDestination = destCity,
            recipientPhone = safeOptString(obj, "recipientPhone", existingLocal?.recipientPhone ?: ""),
            recipientAddress = safeOptString(obj, "recipientAddress", existingLocal?.recipientAddress ?: ""),
            isStudent = false,
            departureCity = depCity,
            destinationCity = destCity,
            itemsJson = run {
                if (isLegacyDh && itemsJson.isNotBlank() && itemsJson != "[]") {
                    val temp = Voucher.parseItemsFromSheetDetail(detailArticles, status)
                    if (temp.isNotEmpty()) {
                        Voucher.serializeItems(temp.map { it.copy(price = Voucher.roundCurrency(it.price / Voucher.DH_PER_EURO)) })
                    } else itemsJson
                } else itemsJson
            },
            totalColis = safeOptInt(obj, "totalColis", existingLocal?.totalColis ?: 1).coerceAtLeast(1),
            totalWeightKg = safeOptDouble(obj, "totalWeightKg", existingLocal?.totalWeightKg ?: 0.0),
            totalPrice = parsedTotal,
            currency = Voucher.CURRENCY_EUR,
            paymentStatus = reconciledPayStatus,
            advanceAmount = reconciledAdvance,
            remainingAmount = reconciledRemaining,
            paymentMethod = safeOptString(obj, "paymentMethod", existingLocal?.paymentMethod ?: "ESPECES").trim().ifBlank { "ESPECES" },
            status = status,
            isValidated = isValidated,
            validatedBy = safeOptString(obj, "validatedBy", existingLocal?.validatedBy ?: "").trim(),
            validatedAt = if (isValidated) existingLocal?.validatedAt else null,
            validationNotes = if (isValidated) (existingLocal?.validationNotes ?: "") else "",
            bonReelPhotoUri = run {
                val remoteBon = safeOptString(obj, "bonReelPhotoUri", "").trim()
                val localBon = existingLocal?.bonReelPhotoUri?.trim()
                val hasLocalPending = !localBon.isNullOrBlank() &&
                    !com.example.util.PhotoStorageHelper.isRemoteUrl(localBon) &&
                    java.io.File(localBon).exists()
                when {
                    com.example.util.PhotoStorageHelper.isRemoteUrl(remoteBon) -> remoteBon
                    hasLocalPending -> localBon
                    obj.has("bonReelPhotoUri") -> null
                    !localBon.isNullOrBlank() -> localBon
                    else -> null
                }
            },
            casePhotosJson = run {
                val remoteList = if (obj.has("casePhotosJson")) {
                    com.example.util.PhotoStorageHelper.parseParcelPhotoPaths(
                        safeOptString(obj, "casePhotosJson", "[]")
                    ).filter { com.example.util.PhotoStorageHelper.isRemoteUrl(it) }
                } else {
                    com.example.util.PhotoStorageHelper.parseParcelPhotoPaths(
                        existingLocal?.casePhotosJson ?: "[]"
                    ).filter { com.example.util.PhotoStorageHelper.isRemoteUrl(it) }
                }
                val localPending = com.example.util.PhotoStorageHelper.parseParcelPhotoPaths(
                    existingLocal?.casePhotosJson ?: "[]"
                ).filter { !com.example.util.PhotoStorageHelper.isRemoteUrl(it) && java.io.File(it).exists() }
                com.example.util.PhotoStorageHelper.mergePhotoPaths(remoteList, localPending)
            },
            isExternalTransport = isExt,
            externalCarrierName = if (isExt) {
                safeOptString(obj, "externalCarrierName", existingLocal?.externalCarrierName ?: "").trim()
            } else "",
            externalCarrierPhone = if (isExt) {
                existingLocal?.externalCarrierPhone ?: ""
            } else "",
            externalCarrierVoucherRef = if (isExt) {
                safeOptString(obj, "externalCarrierVoucherRef", existingLocal?.externalCarrierVoucherRef ?: "").trim()
            } else "",
            externalCost = if (isExt) {
                val safeRaw = safeOptDouble(obj, "externalCost", existingLocal?.externalCost ?: 0.0)
                if (isLegacyDh) Voucher.roundCurrency(safeRaw / Voucher.DH_PER_EURO) else Voucher.roundCurrency(safeRaw)
            } else 0.0,
            externalPaymentStatus = if (isExt) {
                existingLocal?.externalPaymentStatus ?: "UNPAID"
            } else "UNPAID",
            nationalTransferId = safeOptString(obj, "nationalTransferId", existingLocal?.nationalTransferId ?: "").trim(),
            nationalCarrierName = safeOptString(obj, "nationalCarrierName", existingLocal?.nationalCarrierName ?: "").trim(),
            nationalDestinationCity = safeOptString(obj, "nationalDestinationCity", existingLocal?.nationalDestinationCity ?: "").trim(),
            nationalTransferCost = Voucher.roundCurrency(
                safeOptDouble(obj, "nationalTransferCost", existingLocal?.nationalTransferCost ?: 0.0).coerceAtLeast(0.0)
            ),
            retrievalCode = safeOptString(obj, "retrievalCode", existingLocal?.retrievalCode ?: ""),
            pickupCin = safeOptString(obj, "pickupCin", existingLocal?.pickupCin ?: ""),
            remarks = safeOptString(obj, "remarks", existingLocal?.remarks ?: ""),
            historyJson = resolvedHistoryJson,
            userId = safeOptString(obj, "userId", existingLocal?.userId ?: ""),
            serverCreatedAt = safeOptString(obj, "createdAt", existingLocal?.serverCreatedAt ?: ""),
            serverUpdatedAt = safeOptString(obj, "updatedAt", existingLocal?.serverUpdatedAt ?: ""),
            updatedByUserId = safeOptString(obj, "updatedByUserId", existingLocal?.updatedByUserId ?: ""),
            version = obj.optLong("version", existingLocal?.version ?: 1L).coerceAtLeast(1L),
            syncStatus = Voucher.SYNC_STATUS_SYNCED,
            pendingRequestId = "",
            syncError = "",
            amountsHidden = parseSheetBoolean(obj, "amountsHidden", false)
        )
    }

    private fun safeOptString(obj: JSONObject, key: String, fallback: String): String {
        if (!obj.has(key)) return fallback
        if (obj.isNull(key)) return ""
        return obj.optString(key, "")
    }

    private fun safeOptDouble(obj: JSONObject, key: String, fallback: Double): Double {
        if (!obj.has(key)) return fallback
        if (obj.isNull(key)) return 0.0
        val parsed = when (val raw = obj.opt(key)) {
            is Number -> raw.toDouble()
            is String -> {
                var clean = raw.trim()
                    .replace("EUR", "", ignoreCase = true)
                    .replace("€", "")
                    .replace("DHS", "", ignoreCase = true)
                    .replace("DH", "", ignoreCase = true)
                    .replace("MAD", "", ignoreCase = true)
                    .replace("kg", "", ignoreCase = true)
                    .replace(" ", "")
                    .replace("\u00A0", "")
                    .replace("\u202F", "")
                if (clean.isEmpty()) return 0.0
                val lastComma = clean.lastIndexOf(',')
                val lastDot = clean.lastIndexOf('.')
                clean = when {
                    lastComma >= 0 && lastDot >= 0 -> {
                        if (lastComma > lastDot) clean.replace(".", "").replace(',', '.')
                        else clean.replace(",", "")
                    }
                    lastComma >= 0 -> clean.replace(',', '.')
                    else -> clean
                }
                clean.toDoubleOrNull() ?: 0.0
            }
            else -> 0.0
        }
        return if (!parsed.isFinite()) 0.0 else parsed
    }

    private fun safeOptInt(obj: JSONObject, key: String, fallback: Int): Int {
        if (!obj.has(key)) return fallback
        if (obj.isNull(key)) return fallback
        return when (val raw = obj.opt(key)) {
            is Number -> raw.toInt()
            is String -> raw.trim().replace(" ", "").replace("\u00A0", "").replace("\u202F", "").replace(',', '.').toDoubleOrNull()?.toInt() ?: fallback
            else -> fallback
        }
    }

    private fun parseSheetBoolean(obj: JSONObject, key: String, fallback: Boolean): Boolean {
        if (!obj.has(key)) return fallback
        if (obj.isNull(key)) return false
        return when (val raw = obj.opt(key)) {
            is Boolean -> raw
            is Number -> raw.toInt() != 0
            is String -> when (raw.trim().uppercase()) {
                "TRUE", "OUI", "1", "YES", "VRAI", "ACTIF", "ACTIVE", "OK", "X" -> true
                else -> false
            }
            else -> false
        }
    }

    private fun parseExternalTransportFlag(obj: JSONObject, existingLocal: Voucher?): Boolean {
        return parseSheetBoolean(obj, "isExternalTransport", existingLocal?.isExternalTransport ?: false)
    }

    private fun parseDateAndTimeMillis(dateStr: String, timeStr: String): Long {
        return try {
            val cleanDate = dateStr.trim()
            val cleanTime = timeStr.trim().ifBlank { "12:00" }
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            sdf.parse("$cleanDate $cleanTime")?.time ?: System.currentTimeMillis()
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
    }

    // ---------- v2.9.8 : Groupes partagés, Départs, Transporteurs externes & Nettoyage Photos ----------

    suspend fun listGroupEligibleAccounts(
        webAppUrl: String,
        token: String
    ): ApiResponse<List<PublicAccount>> {
        val payload = JSONObject()
            .put("action", "listGroupEligibleAccounts")
            .put("token", token)
        return executeJson(webAppUrl, payload) { json ->
            val arr = json.optJSONArray("accounts") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("userId", "").trim()
                    val name = obj.optString("fullName", "").trim()
                    if (id.isBlank()) continue
                    add(
                        PublicAccount(
                            userId = id,
                            fullName = name.ifBlank { id },
                            agencyCity = obj.optString("agencyCity", "").trim(),
                            status = obj.optString("status", "ACTIF").trim().uppercase()
                        )
                    )
                }
            }
        }
    }

    suspend fun listDeliveryGroups(
        webAppUrl: String,
        token: String
    ): ApiResponse<List<com.example.data.model.DeliveryGroup>> {
        val payload = JSONObject()
            .put("action", "listDeliveryGroups")
            .put("token", token)
        return executeJson(webAppUrl, payload) { json ->
            val arr = json.optJSONArray("groups") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    if (id.isBlank()) continue
                    add(parseDeliveryGroup(obj))
                }
            }
        }
    }

    suspend fun upsertDeliveryGroup(
        webAppUrl: String,
        token: String,
        group: com.example.data.model.DeliveryGroup
    ): ApiResponse<com.example.data.model.DeliveryGroup> {
        val payload = JSONObject()
            .put("action", "upsertDeliveryGroup")
            .put("token", token)
            .put("group", serializeDeliveryGroup(group))
        return executeJson(webAppUrl, payload) { json ->
            val obj = json.optJSONObject("group")
            if (obj != null) parseDeliveryGroup(obj) else group
        }
    }

    suspend fun sendDeliveryGroup(
        webAppUrl: String,
        token: String,
        group: com.example.data.model.DeliveryGroup,
        targetUserId: String
    ): ApiResponse<String> {
        val payload = JSONObject()
            .put("action", "sendDeliveryGroup")
            .put("token", token)
            .put("targetUserId", targetUserId.trim())
            .put("requestId", UUID.randomUUID().toString())
            .put("group", serializeDeliveryGroup(group))
        return executeJson(webAppUrl, payload) { json ->
            json.optString("targetName", targetUserId)
        }
    }

    suspend fun deleteDeliveryGroup(
        webAppUrl: String,
        token: String,
        groupId: String
    ): ApiResponse<Boolean> {
        val payload = JSONObject()
            .put("action", "deleteDeliveryGroup")
            .put("token", token)
            .put("groupId", groupId)
        return executeJson(webAppUrl, payload) { true }
    }

    suspend fun listDepartures(
        webAppUrl: String,
        token: String
    ): ApiResponse<List<com.example.data.model.DepartureGroup>> {
        val payload = JSONObject()
            .put("action", "listDepartures")
            .put("token", token)
        return executeJson(webAppUrl, payload) { json ->
            val arr = json.optJSONArray("departures") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    if (id.isBlank()) continue
                    add(parseDepartureGroup(obj))
                }
            }
        }
    }

    data class DepartureUpsertResult(
        val departure: com.example.data.model.DepartureGroup,
        val statusAppliedToVouchers: Boolean,
        val updatedVouchersCount: Int
    )

    suspend fun upsertDeparture(
        webAppUrl: String,
        token: String,
        departure: com.example.data.model.DepartureGroup,
        applyCarrierToVouchers: Boolean = false,
        updateStatsOverride: Boolean = false,
        applyStatusToVouchers: Boolean = false
    ): ApiResponse<com.example.data.model.DepartureGroup> {
        return when (
            val res = upsertDepartureWithMeta(
                webAppUrl = webAppUrl,
                token = token,
                departure = departure,
                applyCarrierToVouchers = applyCarrierToVouchers,
                updateStatsOverride = updateStatsOverride,
                applyStatusToVouchers = applyStatusToVouchers
            )
        ) {
            is ApiResponse.Success -> ApiResponse.Success(res.data.departure, res.message)
            is ApiResponse.Error -> res
        }
    }

    suspend fun upsertDepartureWithMeta(
        webAppUrl: String,
        token: String,
        departure: com.example.data.model.DepartureGroup,
        applyCarrierToVouchers: Boolean = false,
        updateStatsOverride: Boolean = false,
        applyStatusToVouchers: Boolean = false
    ): ApiResponse<DepartureUpsertResult> {
        val payload = JSONObject()
            .put("action", "upsertDeparture")
            .put("token", token)
            .put("departure", serializeDepartureGroup(departure))
            .put("applyCarrierToVouchers", applyCarrierToVouchers)
            .put("updateStatsOverride", updateStatsOverride)
            .put("applyStatusToVouchers", applyStatusToVouchers)
        return executeJson(webAppUrl, payload) { json ->
            val obj = json.optJSONObject("departure")
            val dep = if (obj != null) parseDepartureGroup(obj) else departure
            DepartureUpsertResult(
                departure = dep,
                statusAppliedToVouchers = json.optBoolean("statusAppliedToVouchers", false),
                updatedVouchersCount = json.optInt("updatedVouchersCount", 0)
            )
        }
    }

    suspend fun deleteDeparture(
        webAppUrl: String,
        token: String,
        departureId: String
    ): ApiResponse<Boolean> {
        val payload = JSONObject()
            .put("action", "deleteDeparture")
            .put("token", token)
            .put("departureId", departureId)
        return executeJson(webAppUrl, payload) { true }
    }

    suspend fun listCarriers(
        webAppUrl: String,
        token: String
    ): ApiResponse<List<com.example.data.model.SavedCarrier>> {
        val payload = JSONObject()
            .put("action", "listCarriers")
            .put("token", token)
        return executeJson(webAppUrl, payload) { json ->
            val arr = json.optJSONArray("carriers") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = safeOptString(obj, "name", "").trim()
                    if (name.isBlank()) continue
                    add(
                        com.example.data.model.SavedCarrier(
                            name = name,
                            phone = safeOptString(obj, "phone", "").trim(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    suspend fun saveCarrier(
        webAppUrl: String,
        token: String,
        name: String,
        phone: String = ""
    ): ApiResponse<Boolean> {
        val payload = JSONObject()
            .put("action", "saveCarrier")
            .put("token", token)
            .put("name", name.trim())
            .put("phone", phone.trim())
        return executeJson(webAppUrl, payload) { true }
    }

    suspend fun triggerCleanupExpiredPhotos(
        webAppUrl: String,
        token: String
    ): ApiResponse<String> {
        val payload = JSONObject()
            .put("action", "cleanupExpiredPhotos")
            .put("token", token)
        return executeJson(webAppUrl, payload) { json ->
            json.optString("message", "Nettoyage effectué.")
        }
    }

    private fun serializeDeliveryGroup(g: com.example.data.model.DeliveryGroup): JSONObject {
        return JSONObject()
            .put("id", g.id)
            .put("name", g.name)
            .put("ownerUserId", g.ownerUserId)
            .put("sentByName", g.sentByName)
            .put("sharedToUserId", g.sharedToUserId)
            .put("sharedToName", g.sharedToName)
            .put("trackingNumbersJson", g.trackingNumbersJson)
            .put("voucherIdsJson", g.voucherIdsJson)
            .put("createdAt", g.createdAt)
            .put("updatedAt", g.updatedAt)
    }

    private fun parseFlexibleTimestampMillis(obj: JSONObject, key: String, fallback: Long): Long {
        if (!obj.has(key) || obj.isNull(key)) return fallback
        val raw = obj.opt(key) ?: return fallback
        return when (raw) {
            is Number -> {
                val n = raw.toLong()
                when {
                    n <= 0L -> fallback
                    n < 100_000_000_000L -> n * 1000L
                    else -> n
                }
            }
            is String -> {
                val clean = raw.trim()
                if (clean.isBlank() || clean == "0") return fallback
                clean.toLongOrNull()?.let { n ->
                    return when {
                        n <= 0L -> fallback
                        n < 100_000_000_000L -> n * 1000L
                        else -> n
                    }
                }
                val patterns = listOf(
                    "yyyy-MM-dd HH:mm:ss",
                    "yyyy-MM-dd HH:mm",
                    "yyyy-MM-dd'T'HH:mm:ss",
                    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                    "yyyy-MM-dd'T'HH:mm:ss'Z'",
                    "dd/MM/yyyy HH:mm:ss",
                    "dd/MM/yyyy HH:mm",
                    "dd/MM/yyyy",
                    "yyyy-MM-dd"
                )
                for (pattern in patterns) {
                    try {
                        val sdf = java.text.SimpleDateFormat(pattern, java.util.Locale.US)
                        val parsed = sdf.parse(clean)
                        if (parsed != null && parsed.time > 0L) return parsed.time
                    } catch (_: Exception) {
                    }
                }
                fallback
            }
            else -> fallback
        }
    }

    private fun parseDeliveryGroup(obj: JSONObject): com.example.data.model.DeliveryGroup {
        val now = System.currentTimeMillis()
        return com.example.data.model.DeliveryGroup(
            id = safeOptString(obj, "id", UUID.randomUUID().toString()).trim(),
            name = safeOptString(obj, "name", "Groupe").trim().ifBlank { "Groupe" },
            ownerUserId = safeOptString(obj, "ownerUserId", "").trim(),
            voucherIdsJson = safeOptString(obj, "voucherIdsJson", "[]").ifBlank { "[]" },
            trackingNumbersJson = Voucher.normalizeTrackingListJson(safeOptString(obj, "trackingNumbersJson", "[]").ifBlank { "[]" }),
            createdAt = parseFlexibleTimestampMillis(obj, "createdAt", now),
            updatedAt = parseFlexibleTimestampMillis(obj, "updatedAt", now),
            sentByName = safeOptString(obj, "sentByName", "").trim(),
            sharedToUserId = safeOptString(obj, "sharedToUserId", "").trim(),
            sharedToName = safeOptString(obj, "sharedToName", "").trim()
        )
    }

    private fun serializeDepartureGroup(d: com.example.data.model.DepartureGroup): JSONObject {
        return JSONObject()
            .put("id", d.id)
            .put("name", d.name)
            .put("originCountry", d.originCountry)
            .put("startDate", d.startDate)
            .put("endDate", d.endDate)
            .put("status", d.status)
            .put("trackingNumbersJson", d.trackingNumbersJson)
            .put("voucherIdsJson", d.voucherIdsJson)
            .put("createdBy", d.createdBy)
            .put("createdAt", d.createdAt)
            .put("updatedAt", d.updatedAt)
            .put("closedAt", d.closedAt)
            .put("carrierName", d.carrierName)
            .put("carrierTotalEur", d.carrierTotalEur)
            .put("carrierPaidEur", d.carrierPaidEur)
            .put("carrierRemainingEur", d.carrierRemainingEur)
            .put("hasStatsOverride", d.hasStatsOverride)
            .put("overrideVoucherCount", d.overrideVoucherCount)
            .put("overrideTotalPackages", d.overrideTotalPackages)
            .put("overrideTotalWeightKg", d.overrideTotalWeightKg)
            .put("overrideRevenueEur", d.overrideRevenueEur)
            .put("overrideCollectedEur", d.overrideCollectedEur)
            .put("overrideRemainingEur", d.overrideRemainingEur)
            .put("overrideExternalCostEur", d.overrideExternalCostEur)
            .put("overrideNetMarginEur", d.overrideNetMarginEur)
    }

    private fun parseDepartureGroup(obj: JSONObject): com.example.data.model.DepartureGroup {
        val now = System.currentTimeMillis()
        val origin = com.example.data.model.DepartureGroup.normalizeOrigin(
            safeOptString(obj, "originCountry", com.example.data.model.DepartureGroup.ORIGIN_MAROC)
        )
        val rawStatus = safeOptString(obj, "status", com.example.data.model.DepartureGroup.STATUS_OPEN).trim().uppercase()
        val normalizedStatus = com.example.data.model.DepartureGroup.normalizeStatus(rawStatus)
        val isOpen = normalizedStatus == com.example.data.model.DepartureGroup.STATUS_OPEN
        val startDate = com.example.data.model.DepartureGroup.normalizeIsoDate(
            safeOptString(obj, "startDate", "")
        ).ifBlank { com.example.data.model.DepartureGroup.todayIso() }
        val endDate = if (isOpen) "" else com.example.data.model.DepartureGroup.normalizeIsoDate(
            safeOptString(obj, "endDate", "")
        )
        val rawName = safeOptString(obj, "name", "").trim()
        val finalName = rawName.ifBlank {
            com.example.data.model.DepartureGroup.buildDepartureName(origin, startDate, endDate, isOpen)
        }
        return com.example.data.model.DepartureGroup(
            id = safeOptString(obj, "id", UUID.randomUUID().toString()).trim(),
            name = finalName,
            originCountry = origin,
            startDate = startDate,
            endDate = endDate,
            status = normalizedStatus,
            voucherIdsJson = safeOptString(obj, "voucherIdsJson", "[]").ifBlank { "[]" },
            trackingNumbersJson = Voucher.normalizeTrackingListJson(safeOptString(obj, "trackingNumbersJson", "[]").ifBlank { "[]" }),
            createdBy = safeOptString(obj, "createdBy", "").trim(),
            createdAt = parseFlexibleTimestampMillis(obj, "createdAt", now),
            updatedAt = parseFlexibleTimestampMillis(obj, "updatedAt", now),
            closedAt = if (isOpen) 0L else parseFlexibleTimestampMillis(obj, "closedAt", 0L),
            carrierName = safeOptString(obj, "carrierName", "").trim(),
            carrierTotalEur = safeOptDouble(obj, "carrierTotalEur", 0.0).coerceAtLeast(0.0),
            carrierPaidEur = safeOptDouble(obj, "carrierPaidEur", 0.0).coerceAtLeast(0.0),
            hasStatsOverride = parseSheetBoolean(obj, "hasStatsOverride", false),
            overrideVoucherCount = safeOptInt(obj, "overrideVoucherCount", 0).coerceAtLeast(0),
            overrideTotalPackages = safeOptInt(obj, "overrideTotalPackages", 0).coerceAtLeast(0),
            overrideTotalWeightKg = safeOptDouble(obj, "overrideTotalWeightKg", 0.0).coerceAtLeast(0.0),
            overrideRevenueEur = safeOptDouble(obj, "overrideRevenueEur", 0.0),
            overrideCollectedEur = safeOptDouble(obj, "overrideCollectedEur", 0.0),
            overrideRemainingEur = safeOptDouble(obj, "overrideRemainingEur", 0.0),
            overrideExternalCostEur = safeOptDouble(obj, "overrideExternalCostEur", 0.0),
            overrideNetMarginEur = safeOptDouble(obj, "overrideNetMarginEur", 0.0)
        )
    }

    // ---------- v2.12.12 : Transferts Externes Nationaux (2ème étape depuis le siège) ----------

    suspend fun listTransfers(
        webAppUrl: String,
        token: String
    ): ApiResponse<List<com.example.data.model.NationalTransfer>> {
        val payload = JSONObject()
            .put("action", "listTransfers")
            .put("token", token)
        return executeJson(webAppUrl, payload) { json ->
            val arr = json.optJSONArray("transfers") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    if (id.isBlank()) continue
                    add(parseNationalTransfer(obj))
                }
            }
        }
    }

    suspend fun upsertTransfer(
        webAppUrl: String,
        token: String,
        transfer: com.example.data.model.NationalTransfer,
        propagateToVouchers: Boolean = false
    ): ApiResponse<com.example.data.model.NationalTransfer> {
        val payload = JSONObject()
            .put("action", "upsertTransfer")
            .put("token", token)
            .put("transfer", serializeNationalTransfer(transfer))
            .put("propagateToVouchers", propagateToVouchers)
        return executeJson(webAppUrl, payload) { json ->
            val obj = json.optJSONObject("transfer")
            if (obj != null) parseNationalTransfer(obj) else transfer
        }
    }

    suspend fun deleteTransfer(
        webAppUrl: String,
        token: String,
        transferId: String
    ): ApiResponse<Boolean> {
        val payload = JSONObject()
            .put("action", "deleteTransfer")
            .put("token", token)
            .put("transferId", transferId)
        return executeJson(webAppUrl, payload) { true }
    }

    suspend fun assignNationalTransferToVoucher(
        webAppUrl: String,
        token: String,
        trackingNumber: String,
        carrierName: String,
        destinationCity: String,
        transferCostEur: Double,
        transferDate: String,
        notes: String = "",
        existingTransferId: String = ""
    ): ApiResponse<Pair<Voucher?, com.example.data.model.NationalTransfer?>> {
        val payload = JSONObject()
            .put("action", "assignNationalTransfer")
            .put("token", token)
            .put("trackingNumber", Voucher.normalizeTrackingNumber(trackingNumber))
            .put("carrierName", carrierName.trim())
            .put("destinationCity", destinationCity.trim())
            .put("transferCostEur", Voucher.roundCurrency(transferCostEur.coerceAtLeast(0.0)))
            .put("transferDate", transferDate.trim())
            .put("notes", notes.trim())
            .put("transferId", existingTransferId.trim())
        return executeJson(webAppUrl, payload) { json ->
            val vObj = json.optJSONObject("voucher")
            val tObj = json.optJSONObject("transfer")
            (vObj?.let { parseVoucherFromJson(it) }) to (tObj?.let { parseNationalTransfer(it) })
        }
    }

    private fun serializeNationalTransfer(t: com.example.data.model.NationalTransfer): JSONObject {
        return JSONObject()
            .put("id", t.id)
            .put("transferCode", t.transferCode)
            .put("carrierName", t.carrierName)
            .put("destinationCity", t.destinationCity)
            .put("transferDate", t.transferDate)
            .put("status", t.normalizedStatus)
            .put("totalCostEur", Voucher.roundCurrency(t.totalCostEur.coerceAtLeast(0.0)))
            .put("voucherCount", t.voucherCount)
            .put("totalColis", t.totalColis)
            .put("totalWeightKg", t.totalWeightKg)
            .put("voucherIdsJson", t.voucherIdsJson)
            .put("trackingNumbersJson", t.trackingNumbersJson)
            .put("notes", t.notes)
            .put("createdByUserId", t.createdByUserId)
            .put("createdByName", t.createdByName)
            .put("createdAt", t.createdAt)
            .put("updatedAt", t.updatedAt)
            .put("validatedAt", t.validatedAt)
    }

    private fun parseNationalTransfer(obj: JSONObject): com.example.data.model.NationalTransfer {
        val now = System.currentTimeMillis()
        val status = com.example.data.model.NationalTransfer.normalizeStatus(
            safeOptString(obj, "status", com.example.data.model.NationalTransfer.STATUS_DRAFT)
        )
        val rawDate = safeOptString(obj, "transferDate", "")
        val normalizedDate = com.example.data.model.DepartureGroup.normalizeIsoDate(rawDate)
            .ifBlank { com.example.data.model.NationalTransfer.todayIso() }
        return com.example.data.model.NationalTransfer(
            id = safeOptString(obj, "id", UUID.randomUUID().toString()).trim(),
            transferCode = com.example.data.model.NationalTransfer.normalizeTransferCode(
                safeOptString(obj, "transferCode", "")
            ),
            carrierName = safeOptString(obj, "carrierName", "").trim(),
            destinationCity = safeOptString(obj, "destinationCity", "").trim(),
            transferDate = normalizedDate,
            status = status,
            totalCostEur = safeOptDouble(obj, "totalCostEur", 0.0).coerceAtLeast(0.0),
            voucherCount = safeOptInt(obj, "voucherCount", 0).coerceAtLeast(0),
            totalColis = safeOptInt(obj, "totalColis", 0).coerceAtLeast(0),
            totalWeightKg = safeOptDouble(obj, "totalWeightKg", 0.0).coerceAtLeast(0.0),
            voucherIdsJson = safeOptString(obj, "voucherIdsJson", "[]").ifBlank { "[]" },
            trackingNumbersJson = Voucher.normalizeTrackingListJson(
                safeOptString(obj, "trackingNumbersJson", "[]").ifBlank { "[]" }
            ),
            notes = safeOptString(obj, "notes", "").trim(),
            createdByUserId = safeOptString(obj, "createdByUserId", "").trim(),
            createdByName = safeOptString(obj, "createdByName", "").trim(),
            createdAt = parseFlexibleTimestampMillis(obj, "createdAt", now),
            updatedAt = parseFlexibleTimestampMillis(obj, "updatedAt", now),
            validatedAt = if (status == com.example.data.model.NationalTransfer.STATUS_DRAFT) 0L
                else parseFlexibleTimestampMillis(obj, "validatedAt", 0L)
        )
    }
}
