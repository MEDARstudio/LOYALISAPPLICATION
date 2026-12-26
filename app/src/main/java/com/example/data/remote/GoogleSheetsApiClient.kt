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
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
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
            .put("trackingNumber", trackingNumber.trim())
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
                .addHeader("User-Agent", "LoyalisTrans-Android/1.0")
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
            .put("advanceAmount", v.advanceAmountEur)
            .put("remainingAmount", v.remainingAmountEur)
            .put("paymentStatus", v.paymentStatus)
            .put("paymentMethod", v.paymentMethod)
            .put("status", v.status)
            .put("isValidated", v.isValidated)
            .put("validatedBy", v.validatedBy)
            .put("remarks", v.remarks)
            .put("retrievalCode", v.retrievalCode)
            .put("pickupCin", v.pickupCin)
            .put("isExternalTransport", v.isExternalTransport)
            .put("externalCarrierName", if (v.isExternalTransport) v.externalCarrierName else "")
            .put("externalCarrierVoucherRef", if (v.isExternalTransport) v.externalCarrierVoucherRef else "")
            .put("externalCost", if (v.isExternalTransport) v.externalCostEur else 0.0)
            .put(
                "detailArticles",
                if (v.isLegacyDh) {
                    v.parseItems().joinToString(" | ") { item ->
                        val st = item.status.ifBlank { "PENDING" }
                        val eurP = Voucher.roundCurrency(item.price / Voucher.DH_PER_EURO)
                        "${item.quantity}x ${item.nature} (${item.weightKg}kg - ${eurP}EUR) [$st]"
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
        val tracking = obj.optString("trackingNumber", existingLocal?.trackingNumber ?: "").trim()
        val destCity = obj.optString("destinationCity", existingLocal?.destinationCity ?: "Casablanca").ifBlank { "Casablanca" }
        val depCity = obj.optString("departureCity", existingLocal?.departureCity ?: "Casablanca").ifBlank { "Casablanca" }
        val status = obj.optString("status", existingLocal?.status ?: "EN_ATTENTE").ifBlank { "EN_ATTENTE" }
        val detailArticles = obj.optString("detailArticles", "")

        val parsedItems = Voucher.parseItemsFromSheetDetail(detailArticles, status)
        val itemsJson = when {
            parsedItems.isNotEmpty() -> Voucher.serializeItems(parsedItems)
            existingLocal != null && existingLocal.itemsJson != "[]" -> existingLocal.itemsJson
            else -> "[]"
        }

        val seqDigits = tracking.filter { it.isDigit() }.toLongOrNull()
        val seqNum = maxOf(seqDigits ?: 1L, existingLocal?.sequenceNumber ?: 1L)

        val deterministicId = existingLocal?.id
            ?: UUID.nameUUIDFromBytes("loyalis-sheet-$tracking".lowercase().toByteArray()).toString()

        val createdEpoch = existingLocal?.createdAt ?: parseDateAndTimeMillis(
            obj.optString("date", ""),
            obj.optString("heureCreation", "")
        )

        val serverCreator = obj.optString("createdByName", "").trim()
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

        return Voucher(
            id = deterministicId,
            trackingNumber = tracking,
            sequenceNumber = seqNum,
            date = com.example.data.model.DepartureGroup.normalizeIsoDate(
                obj.optString("date", "")
            ).ifBlank { obj.optString("date", existingLocal?.date ?: "") },
            createdAt = createdEpoch,
            updatedAt = System.currentTimeMillis(),
            senderName = obj.optString("senderName", existingLocal?.senderName ?: ""),
            senderCin = obj.optString("senderCin", existingLocal?.senderCin ?: ""),
            senderPhone = obj.optString("senderPhone", existingLocal?.senderPhone ?: ""),
            senderAddress = obj.optString("senderAddress", existingLocal?.senderAddress ?: ""),
            recipientName = obj.optString("recipientName", existingLocal?.recipientName ?: ""),
            recipientDestination = destCity,
            recipientPhone = obj.optString("recipientPhone", existingLocal?.recipientPhone ?: ""),
            recipientAddress = obj.optString("recipientAddress", existingLocal?.recipientAddress ?: ""),
            isStudent = false,
            departureCity = depCity,
            destinationCity = destCity,
            itemsJson = run {
                val rawCurrency = obj.optString("currency", "").trim().uppercase()
                if (rawCurrency in setOf("DH", "DHS", "MAD") && itemsJson.isNotBlank() && itemsJson != "[]") {
                    val temp = Voucher.parseItemsFromSheetDetail(obj.optString("detailArticles", ""), status)
                    if (temp.isNotEmpty()) {
                        Voucher.serializeItems(temp.map { it.copy(price = Voucher.roundCurrency(it.price / Voucher.DH_PER_EURO)) })
                    } else itemsJson
                } else itemsJson
            },
            totalColis = obj.optInt("totalColis", existingLocal?.totalColis ?: 1).coerceAtLeast(1),
            totalWeightKg = obj.optDouble("totalWeightKg", existingLocal?.totalWeightKg ?: 0.0),
            totalPrice = run {
                val raw = obj.optDouble("totalPrice", existingLocal?.totalPrice ?: 0.0)
                val rawCurr = obj.optString("currency", "").trim().uppercase()
                if (rawCurr in setOf("DH", "DHS", "MAD")) Voucher.roundCurrency(raw / Voucher.DH_PER_EURO) else Voucher.roundCurrency(raw)
            },
            currency = Voucher.CURRENCY_EUR,
            paymentStatus = obj.optString("paymentStatus", existingLocal?.paymentStatus ?: "NON_PAYE"),
            advanceAmount = run {
                val raw = obj.optDouble("advanceAmount", existingLocal?.advanceAmount ?: 0.0)
                val rawCurr = obj.optString("currency", "").trim().uppercase()
                if (rawCurr in setOf("DH", "DHS", "MAD")) Voucher.roundCurrency(raw / Voucher.DH_PER_EURO) else Voucher.roundCurrency(raw)
            },
            remainingAmount = run {
                val raw = obj.optDouble("remainingAmount", existingLocal?.remainingAmount ?: 0.0)
                val rawCurr = obj.optString("currency", "").trim().uppercase()
                if (rawCurr in setOf("DH", "DHS", "MAD")) Voucher.roundCurrency(raw / Voucher.DH_PER_EURO) else Voucher.roundCurrency(raw)
            },
            paymentMethod = obj.optString("paymentMethod", existingLocal?.paymentMethod ?: "ESPECES"),
            status = status,
            isValidated = obj.optBoolean("isValidated", existingLocal?.isValidated ?: false),
            validatedBy = obj.optString("validatedBy", existingLocal?.validatedBy ?: ""),
            validatedAt = existingLocal?.validatedAt,
            validationNotes = existingLocal?.validationNotes ?: "",
            bonReelPhotoUri = run {
                val remoteBon = obj.optString("bonReelPhotoUri", "").trim()
                val localBon = existingLocal?.bonReelPhotoUri?.trim()
                when {
                    com.example.util.PhotoStorageHelper.isRemoteUrl(remoteBon) -> remoteBon
                    !localBon.isNullOrBlank() -> localBon
                    else -> null
                }
            },
            casePhotosJson = run {
                val remoteList = com.example.util.PhotoStorageHelper.parseParcelPhotoPaths(
                    obj.optString("casePhotosJson", "[]")
                ).filter { com.example.util.PhotoStorageHelper.isRemoteUrl(it) }
                val localPending = com.example.util.PhotoStorageHelper.parseParcelPhotoPaths(
                    existingLocal?.casePhotosJson ?: "[]"
                ).filter { !com.example.util.PhotoStorageHelper.isRemoteUrl(it) && java.io.File(it).exists() }
                com.example.util.PhotoStorageHelper.mergePhotoPaths(remoteList, localPending)
            },
            isExternalTransport = obj.optBoolean("isExternalTransport", existingLocal?.isExternalTransport ?: false),
            externalCarrierName = obj.optString("externalCarrierName", existingLocal?.externalCarrierName ?: ""),
            externalCarrierPhone = existingLocal?.externalCarrierPhone ?: "",
            externalCarrierVoucherRef = obj.optString("externalCarrierVoucherRef", existingLocal?.externalCarrierVoucherRef ?: ""),
            externalCost = run {
                val raw = obj.optDouble("externalCost", existingLocal?.externalCost ?: 0.0)
                val rawCurr = obj.optString("currency", "").trim().uppercase()
                if (rawCurr in setOf("DH", "DHS", "MAD")) Voucher.roundCurrency(raw / Voucher.DH_PER_EURO) else Voucher.roundCurrency(raw)
            },
            externalPaymentStatus = existingLocal?.externalPaymentStatus ?: "UNPAID",
            retrievalCode = obj.optString("retrievalCode", existingLocal?.retrievalCode ?: ""),
            pickupCin = obj.optString("pickupCin", existingLocal?.pickupCin ?: ""),
            remarks = obj.optString("remarks", existingLocal?.remarks ?: ""),
            historyJson = resolvedHistoryJson,
            userId = obj.optString("userId", existingLocal?.userId ?: ""),
            serverCreatedAt = obj.optString("createdAt", existingLocal?.serverCreatedAt ?: ""),
            serverUpdatedAt = obj.optString("updatedAt", existingLocal?.serverUpdatedAt ?: ""),
            updatedByUserId = obj.optString("updatedByUserId", existingLocal?.updatedByUserId ?: ""),
            version = obj.optLong("version", existingLocal?.version ?: 1L).coerceAtLeast(1L),
            syncStatus = Voucher.SYNC_STATUS_SYNCED,
            pendingRequestId = "",
            syncError = "",
            amountsHidden = obj.optBoolean("amountsHidden", false)
        )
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

    suspend fun upsertDeparture(
        webAppUrl: String,
        token: String,
        departure: com.example.data.model.DepartureGroup
    ): ApiResponse<com.example.data.model.DepartureGroup> {
        val payload = JSONObject()
            .put("action", "upsertDeparture")
            .put("token", token)
            .put("departure", serializeDepartureGroup(departure))
        return executeJson(webAppUrl, payload) { json ->
            val obj = json.optJSONObject("departure")
            if (obj != null) parseDepartureGroup(obj) else departure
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
                    val name = obj.optString("name", "").trim()
                    if (name.isBlank()) continue
                    add(
                        com.example.data.model.SavedCarrier(
                            name = name,
                            phone = obj.optString("phone", "").trim(),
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

    private fun parseDeliveryGroup(obj: JSONObject): com.example.data.model.DeliveryGroup {
        return com.example.data.model.DeliveryGroup(
            id = obj.optString("id", UUID.randomUUID().toString()).trim(),
            name = obj.optString("name", "Groupe").trim(),
            ownerUserId = obj.optString("ownerUserId", "").trim(),
            voucherIdsJson = obj.optString("voucherIdsJson", "[]").ifBlank { "[]" },
            trackingNumbersJson = obj.optString("trackingNumbersJson", "[]").ifBlank { "[]" },
            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
            sentByName = obj.optString("sentByName", "").trim(),
            sharedToUserId = obj.optString("sharedToUserId", "").trim(),
            sharedToName = obj.optString("sharedToName", "").trim()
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
    }

    private fun parseDepartureGroup(obj: JSONObject): com.example.data.model.DepartureGroup {
        val origin = com.example.data.model.DepartureGroup.normalizeOrigin(
            obj.optString("originCountry", com.example.data.model.DepartureGroup.ORIGIN_MAROC)
        )
        val status = obj.optString("status", com.example.data.model.DepartureGroup.STATUS_OPEN).trim().uppercase()
        val isOpen = status == com.example.data.model.DepartureGroup.STATUS_OPEN
        val startDate = com.example.data.model.DepartureGroup.normalizeIsoDate(
            obj.optString("startDate", "")
        ).ifBlank { com.example.data.model.DepartureGroup.todayIso() }
        val endDate = if (isOpen) "" else com.example.data.model.DepartureGroup.normalizeIsoDate(
            obj.optString("endDate", "")
        )
        val rawName = obj.optString("name", "").trim()
        val finalName = rawName.ifBlank {
            com.example.data.model.DepartureGroup.buildDepartureName(origin, startDate, endDate, isOpen)
        }
        val normalizedStatus = when (status) {
            com.example.data.model.DepartureGroup.STATUS_OPEN -> com.example.data.model.DepartureGroup.STATUS_OPEN
            com.example.data.model.DepartureGroup.STATUS_DELIVERED -> com.example.data.model.DepartureGroup.STATUS_DELIVERED
            else -> com.example.data.model.DepartureGroup.STATUS_IN_TRANSIT
        }
        return com.example.data.model.DepartureGroup(
            id = obj.optString("id", UUID.randomUUID().toString()).trim(),
            name = finalName,
            originCountry = origin,
            startDate = startDate,
            endDate = endDate,
            status = normalizedStatus,
            voucherIdsJson = obj.optString("voucherIdsJson", "[]").ifBlank { "[]" },
            trackingNumbersJson = obj.optString("trackingNumbersJson", "[]").ifBlank { "[]" },
            createdBy = obj.optString("createdBy", "").trim(),
            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
            closedAt = obj.optLong("closedAt", 0L),
            carrierName = obj.optString("carrierName", "").trim()
        )
    }
}
