package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.AgencyConfig
import com.example.data.model.DeliveryGroup
import com.example.data.model.DepartureGroup
import com.example.data.model.SavedCarrier
import com.example.data.model.Voucher
import com.example.data.model.VoucherItem
import com.example.data.remote.ApiResponse
import com.example.data.remote.GoogleSheetsApiClient
import com.example.data.remote.SessionManager
import com.example.data.repository.SyncOutcome
import com.example.data.repository.VoucherRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleSheetsSyncTest {

    private class FakeAppsScriptBackend : Interceptor {
        var isOnline: Boolean = true
        val voucherRows = mutableListOf<JSONObject>() // simulates actual BONS rows (may keep soft-deleted duplicates)
        val redDeletedRows = mutableSetOf<JSONObject>() // simulates rows painted ALL RED (#D32F2F)
        val processedRequests = mutableSetOf<String>()
        val history = mutableListOf<JSONObject>()

        private fun isRowDeleted(row: JSONObject): Boolean {
            val rem = row.optString("remarks", "").trim().uppercase()
            return rem.startsWith("[SUPPRIMÉ") || rem.startsWith("[SUPPRIME")
        }

        private fun activeRowIndex(tracking: String): Int {
            for (i in voucherRows.lastIndex downTo 0) {
                val r = voucherRows[i]
                if (!isRowDeleted(r) && r.optString("trackingNumber").equals(tracking, ignoreCase = true)) {
                    return i
                }
            }
            return -1
        }

        private fun activeVoucher(tracking: String): JSONObject? {
            val idx = activeRowIndex(tracking)
            return if (idx >= 0) voucherRows[idx] else null
        }

        private fun activeVoucherCount(): Int = voucherRows.count { !isRowDeleted(it) }

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            if (!isOnline) {
                throw java.io.IOException("Simulated offline network")
            }
            val buffer = Buffer()
            request.body?.writeTo(buffer)
            val bodyStr = buffer.readUtf8()
            val req = JSONObject(bodyStr)
            val action = req.optString("action", "")

            val responseJson: JSONObject = when (action) {
                "ping" -> JSONObject()
                    .put("success", true)
                    .put("service", "Loyalis Trans Google Sheets API")
                "login" -> handleLogin(req)
                "loginUser" -> handleLoginUser(req)
                "whoami" -> handleWhoAmI(req)
                "listVouchers" -> handleListVouchers(req)
                "createVoucher" -> handleCreateVoucher(req)
                "updateVoucher" -> handleUpdateVoucher(req)
                "deleteVoucher" -> handleDeleteVoucher(req)
                "getHistory" -> handleGetHistory(req)
                else -> JSONObject().put("success", false).put("code", "UNKNOWN_ACTION").put("message", "Unknown")
            }

            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(responseJson.toString().toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }

        private val dynamicUsers = linkedMapOf<String, JSONObject>()

        private fun userForToken(token: String): JSONObject? = dynamicUsers[token] ?: when (token) {
            "tok-admin" -> JSONObject()
                .put("userId", "USR-ADMIN-01")
                .put("username", "admin.casa")
                .put("name", "Admin Casa")
                .put("role", "ADMIN")
                .put("agencyCity", "Agadir")
                .put("canDelete", true)
                .put("canValidate", true)
            "tok-agent" -> JSONObject()
                .put("userId", "USR-AGENT-01")
                .put("username", "omar.casa")
                .put("name", "Omar")
                .put("role", "USER")
                .put("agencyCity", "Casablanca")
                .put("canDelete", false)
                .put("canValidate", true)
            "tok-agent-2" -> JSONObject()
                .put("userId", "USR-AGENT-02")
                .put("username", "sara.rabat")
                .put("name", "Sara")
                .put("role", "USER")
                .put("agencyCity", "Rabat")
                .put("canDelete", false)
                .put("canValidate", true)
            else -> null
        }

        private fun handleLoginUser(req: JSONObject): JSONObject {
            val name = req.optString("name").trim()
            val city = req.optString("agencyCity").trim()
            if (name.isBlank() || city.isBlank()) {
                return JSONObject()
                    .put("success", false)
                    .put("code", "MISSING_FIELDS")
                    .put("message", "Nom et ville requis")
            }
            val key = "${name.lowercase()}_${city.lowercase()}"
            val token = "tok-user-$key"
            val userId = "USR-${key.hashCode().toUInt().toString(16).uppercase().take(8)}"
            val userJson = JSONObject()
                .put("userId", userId)
                .put("username", key)
                .put("name", name)
                .put("role", "USER")
                .put("agencyCity", city)
                .put("canDelete", false)
                .put("canValidate", true)
            dynamicUsers[token] = userJson
            return JSONObject()
                .put("success", true)
                .put("token", token)
                .put("expiresAt", System.currentTimeMillis() + 30L * 24L * 3600_000L)
                .put("user", userJson)
        }

        private fun handleLogin(req: JSONObject): JSONObject {
            val u = req.optString("username")
            val pin = req.optString("pin")
            return when {
                u == "admin.casa" && pin == "1234" -> JSONObject()
                    .put("success", true)
                    .put("token", "tok-admin")
                    .put("expiresAt", System.currentTimeMillis() + 3600_000L)
                    .put("user", userForToken("tok-admin"))
                u == "omar.casa" && pin == "4321" -> JSONObject()
                    .put("success", true)
                    .put("token", "tok-agent")
                    .put("expiresAt", System.currentTimeMillis() + 3600_000L)
                    .put("user", userForToken("tok-agent"))
                u == "sara.rabat" && pin == "1122" -> JSONObject()
                    .put("success", true)
                    .put("token", "tok-agent-2")
                    .put("expiresAt", System.currentTimeMillis() + 3600_000L)
                    .put("user", userForToken("tok-agent-2"))
                else -> JSONObject()
                    .put("success", false)
                    .put("code", "INVALID_CREDENTIALS")
                    .put("message", "Identifiant ou PIN incorrect")
            }
        }

        private fun handleWhoAmI(req: JSONObject): JSONObject {
            val user = userForToken(req.optString("token"))
                ?: return JSONObject().put("success", false).put("code", "UNAUTHORIZED").put("message", "Invalid")
            return JSONObject()
                .put("success", true)
                .put("expiresAt", System.currentTimeMillis() + 3600_000L)
                .put("user", user)
        }

        private fun handleListVouchers(req: JSONObject): JSONObject {
            val user = userForToken(req.optString("token"))
                ?: return JSONObject().put("success", false).put("code", "UNAUTHORIZED").put("message", "Unauthorized")
            val arr = JSONArray()
            // v1.5: All authenticated users can view all active (non-deleted) vouchers
            voucherRows.forEach { v ->
                if (!isRowDeleted(v)) {
                    arr.put(v)
                }
            }
            return JSONObject().put("success", true).put("vouchers", arr)
        }

        private fun handleCreateVoucher(req: JSONObject): JSONObject {
            val user = userForToken(req.optString("token"))
                ?: return JSONObject().put("success", false).put("code", "UNAUTHORIZED").put("message", "Unauthorized")
            val reqId = req.optString("requestId")
            val input = req.getJSONObject("voucher")
            val tracking = input.optString("trackingNumber")
            val existingActive = activeVoucher(tracking)

            if (reqId.isNotBlank() && processedRequests.contains(reqId) && existingActive != null) {
                return JSONObject()
                    .put("success", true)
                    .put("duplicatePrevented", true)
                    .put("voucher", existingActive)
            }
            if (existingActive != null) {
                return JSONObject()
                    .put("success", false)
                    .put("code", "DUPLICATE_TRACKING")
                    .put("message", "Doublon N° Suivi $tracking")
                    .put("serverVoucher", existingActive)
            }
            val (reconciledAdv, reconciledRem, reconciledPay) = Voucher.reconcileFinancials(
                totalPrice = input.optDouble("totalPrice", 0.0),
                advanceAmount = input.optDouble("advanceAmount", 0.0),
                paymentStatus = input.optString("paymentStatus", "NON_PAYE"),
                remainingAmount = input.optDouble("remainingAmount", 0.0)
            )
            val saved = JSONObject(input.toString())
                .put("advanceAmount", reconciledAdv)
                .put("remainingAmount", reconciledRem)
                .put("paymentStatus", reconciledPay)
                .put("status", Voucher.normalizeStatus(input.optString("status", "EN_ATTENTE")))
                .put("userId", user.optString("userId"))
                .put("createdAt", "2026-12-18 04:00:00")
                .put("updatedAt", "2026-12-18 04:00:00")
                .put("updatedByUserId", user.optString("userId"))
                .put("version", 1L)
            voucherRows.add(saved)
            processedRequests.add(reqId)
            history.add(
                JSONObject()
                    .put("timestamp", "2026-12-18 04:00:00")
                    .put("action", "CREATION")
                    .put("trackingNumber", tracking)
                    .put("userId", user.optString("userId"))
                    .put("userName", user.optString("name"))
                    .put("role", user.optString("role"))
                    .put("oldVersion", 0L)
                    .put("newVersion", 1L)
                    .put("changedFields", "Création")
                    .put("details", "")
                    .put("requestId", reqId)
            )
            return JSONObject().put("success", true).put("voucher", saved)
        }

        private fun handleUpdateVoucher(req: JSONObject): JSONObject {
            val user = userForToken(req.optString("token"))
                ?: return JSONObject().put("success", false).put("code", "UNAUTHORIZED").put("message", "Unauthorized")
            val reqId = req.optString("requestId")
            val tracking = req.optString("originalTrackingNumber")
            val expectedVersion = req.optLong("expectedVersion", 1L)
            val force = req.optBoolean("forceOverwrite", false)
            val idx = activeRowIndex(tracking)
            if (idx < 0) {
                return JSONObject().put("success", false).put("code", "NOT_FOUND").put("message", "Not found")
            }
            val existing = voucherRows[idx]
            val input = req.getJSONObject("voucher")
            // v3.0: USER can update status & optional pickupCin on another user's voucher, but NOT other fields
            val callerRole = user.optString("role").uppercase()
            val callerUserId = user.optString("userId")
            val ownerUserId = existing.optString("userId")
            val isNonOwnerUser = callerRole == "USER" && ownerUserId.isNotBlank() && ownerUserId != callerUserId
            if (isNonOwnerUser) {
                val strKeys = listOf(
                    "trackingNumber", "date", "departureCity", "destinationCity",
                    "senderName", "senderCin", "senderPhone", "senderAddress",
                    "recipientName", "recipientPhone", "recipientAddress",
                    "currency", "paymentStatus", "paymentMethod",
                    "remarks", "retrievalCode", "externalCarrierName",
                    "externalCarrierVoucherRef", "detailArticles"
                )
                val numKeys = listOf("totalColis", "totalWeightKg", "totalPrice", "advanceAmount", "remainingAmount", "externalCost")
                val boolKeys = listOf("isExternalTransport", "isValidated")
                val strTampered = strKeys.any { key ->
                    input.optString(key, "").trim() != existing.optString(key, "").trim()
                }
                val numTampered = numKeys.any { key ->
                    val a = input.optDouble(key, 0.0)
                    val b = existing.optDouble(key, 0.0)
                    kotlin.math.abs(a - b) >= 0.01
                }
                val boolTampered = boolKeys.any { key ->
                    input.optBoolean(key, false) != existing.optBoolean(key, false)
                }
                if (strTampered || numTampered || boolTampered) {
                    val diff = buildString {
                        strKeys.filter { input.optString(it, "").trim() != existing.optString(it, "").trim() }
                            .forEach { append("$it('${existing.optString(it)}'->'${input.optString(it)}') ") }
                        numKeys.filter { kotlin.math.abs(input.optDouble(it, 0.0) - existing.optDouble(it, 0.0)) >= 0.01 }
                            .forEach { append("$it(${existing.optDouble(it, 0.0)}->${input.optDouble(it, 0.0)}) ") }
                        boolKeys.filter { input.optBoolean(it, false) != existing.optBoolean(it, false) }
                            .forEach { append("$it(${existing.optBoolean(it, false)}->${input.optBoolean(it, false)}) ") }
                    }
                    return JSONObject()
                        .put("success", false)
                        .put("code", "FORBIDDEN")
                        .put("message", "Seul le créateur, un Super Utilisateur ou l'Admin peut modifier ce bon. [$diff]")
                }
            }
            val currentVersion = existing.optLong("version", 1L)
            if (!force && currentVersion != expectedVersion) {
                return JSONObject()
                    .put("success", false)
                    .put("code", "VERSION_CONFLICT")
                    .put("message", "Conflit serveur v$currentVersion vs local v$expectedVersion")
                    .put("serverVoucher", existing)
            }

            val nextVersion = currentVersion + 1L
            val saved = if (isNonOwnerUser) {
                JSONObject(existing.toString())
                    .put("status", input.optString("status", existing.optString("status")))
                    .put("pickupCin", input.optString("pickupCin", "").trim().uppercase())
                    .put("updatedAt", "2026-12-18 12:05:00")
                    .put("updatedByUserId", user.optString("userId"))
                    .put("version", nextVersion)
            } else {
                JSONObject(input.toString())
                    .put("userId", existing.optString("userId"))
                    .put("createdAt", existing.optString("createdAt"))
                    .put("updatedAt", "2026-12-18 12:05:00")
                    .put("updatedByUserId", user.optString("userId"))
                    .put("version", nextVersion)
            }
            voucherRows[idx] = saved
            processedRequests.add(reqId)
            history.add(
                JSONObject()
                    .put("timestamp", "2026-12-18 12:05:00")
                    .put("action", "MODIFICATION")
                    .put("trackingNumber", tracking)
                    .put("userId", user.optString("userId"))
                    .put("userName", user.optString("name"))
                    .put("role", user.optString("role"))
                    .put("oldVersion", currentVersion)
                    .put("newVersion", nextVersion)
                    .put("changedFields", req.optString("changedFields"))
                    .put("details", "")
                    .put("requestId", reqId)
            )
            return JSONObject().put("success", true).put("voucher", saved)
        }

        private fun handleDeleteVoucher(req: JSONObject): JSONObject {
            val user = userForToken(req.optString("token"))
                ?: return JSONObject().put("success", false).put("code", "UNAUTHORIZED").put("message", "Unauthorized")
            val tracking = req.optString("trackingNumber")
            val reqId = req.optString("requestId")
            val idx = activeRowIndex(tracking)
            if (idx < 0) {
                return JSONObject().put("success", true).put("message", "Bon déjà absent de l'application.")
            }
            val existing = voucherRows[idx]
            val oldVersion = existing.optLong("version", 1L)
            if (user.optString("role") == "ADMIN") {
                voucherRows.removeAt(idx)
                history.add(
                    JSONObject()
                        .put("timestamp", "2026-12-18 12:10:00")
                        .put("action", "SUPPRESSION")
                        .put("trackingNumber", tracking)
                        .put("userId", user.optString("userId"))
                        .put("userName", user.optString("name"))
                        .put("role", "ADMIN")
                        .put("oldVersion", oldVersion)
                        .put("newVersion", 0L)
                        .put("changedFields", "Suppression définitive")
                        .put("details", "")
                        .put("requestId", reqId)
                )
                return JSONObject().put("success", true).put("softDeleted", false).put("message", "Bon #$tracking supprimé de Google Sheets.")
            }

            if (existing.optString("userId") != user.optString("userId")) {
                return JSONObject().put("success", false).put("code", "FORBIDDEN").put("message", "Accès refusé")
            }
            val prevRemark = existing.optString("remarks", "").trim()
            val tag = "[SUPPRIMÉ par ${user.optString("name")} le 2026-12-18 04:01:00]"
            val newRemark = if (prevRemark.isNotEmpty()) "$tag $prevRemark" else tag
            val redRow = JSONObject(existing.toString())
                .put("remarks", newRemark)
                .put("updatedAt", "2026-12-18 04:01:00")
                .put("updatedByUserId", user.optString("userId"))
                .put("version", oldVersion + 1L)
            voucherRows[idx] = redRow
            redDeletedRows.add(redRow)
            history.add(
                JSONObject()
                    .put("timestamp", "2026-12-18 04:01:00")
                    .put("action", "SUPPRESSION_UTILISATEUR")
                    .put("trackingNumber", tracking)
                    .put("userId", user.optString("userId"))
                    .put("userName", user.optString("name"))
                    .put("role", "USER")
                    .put("oldVersion", oldVersion)
                    .put("newVersion", 0L)
                    .put("changedFields", "Retiré de l'application")
                    .put("details", "")
                    .put("requestId", reqId)
            )
            return JSONObject()
                .put("success", true)
                .put("softDeleted", true)
                .put("message", "Bon #$tracking supprimé de l'application (conservé dans Google Sheets pour vérification Admin).")
        }

        private fun handleGetHistory(req: JSONObject): JSONObject {
            val user = userForToken(req.optString("token"))
                ?: return JSONObject().put("success", false).put("code", "UNAUTHORIZED").put("message", "Unauthorized")
            val isAdmin = user.optString("role") == "ADMIN"
            if (!isAdmin) {
                return JSONObject()
                    .put("success", false)
                    .put("code", "FORBIDDEN")
                    .put("message", "Historique réservé à l'administrateur.")
            }
            val arr = JSONArray()
            history.reversed().forEach { h -> arr.put(h) }
            return JSONObject().put("success", true).put("history", arr)
        }
    }

    @Test
    fun `migration 6 to 7 preserves existing vouchers and defaults to PENDING_CREATE`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_v6_v7_${System.nanoTime()}.db"
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `vouchers` (
                            `id` TEXT NOT NULL PRIMARY KEY,
                            `trackingNumber` TEXT NOT NULL,
                            `sequenceNumber` INTEGER NOT NULL,
                            `date` TEXT NOT NULL,
                            `createdAt` INTEGER NOT NULL,
                            `updatedAt` INTEGER NOT NULL,
                            `senderName` TEXT NOT NULL,
                            `senderCin` TEXT NOT NULL,
                            `senderPhone` TEXT NOT NULL,
                            `senderAddress` TEXT NOT NULL,
                            `recipientName` TEXT NOT NULL,
                            `recipientDestination` TEXT NOT NULL,
                            `recipientPhone` TEXT NOT NULL,
                            `recipientAddress` TEXT NOT NULL,
                            `isStudent` INTEGER NOT NULL,
                            `departureCity` TEXT NOT NULL,
                            `destinationCity` TEXT NOT NULL,
                            `itemsJson` TEXT NOT NULL,
                            `totalColis` INTEGER NOT NULL,
                            `totalWeightKg` REAL NOT NULL,
                            `totalPrice` REAL NOT NULL,
                            `paymentStatus` TEXT NOT NULL,
                            `advanceAmount` REAL NOT NULL,
                            `remainingAmount` REAL NOT NULL,
                            `paymentMethod` TEXT NOT NULL,
                            `status` TEXT NOT NULL,
                            `isValidated` INTEGER NOT NULL,
                            `validatedBy` TEXT NOT NULL,
                            `validatedAt` INTEGER,
                            `validationNotes` TEXT NOT NULL,
                            `bonReelPhotoUri` TEXT,
                            `casePhotosJson` TEXT NOT NULL,
                            `isExternalTransport` INTEGER NOT NULL,
                            `externalCarrierName` TEXT NOT NULL,
                            `externalCarrierPhone` TEXT NOT NULL,
                            `externalCarrierVoucherRef` TEXT NOT NULL,
                            `externalCost` REAL NOT NULL,
                            `externalPaymentStatus` TEXT NOT NULL,
                            `retrievalCode` TEXT NOT NULL,
                            `remarks` TEXT NOT NULL,
                            `historyJson` TEXT NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `agency_config` (
                            `id` INTEGER NOT NULL PRIMARY KEY,
                            `agencyName` TEXT NOT NULL,
                            `agentName` TEXT NOT NULL,
                            `activeUsername` TEXT NOT NULL,
                            `agencyCity` TEXT NOT NULL,
                            `currency` TEXT NOT NULL,
                            `serverSyncUrl` TEXT NOT NULL,
                            `serverApiKey` TEXT NOT NULL,
                            `managerEmail` TEXT NOT NULL,
                            `agencyPhone` TEXT NOT NULL,
                            `agencyAddress` TEXT NOT NULL,
                            `trackingPrefix` TEXT NOT NULL,
                            `lastSequenceNumber` INTEGER NOT NULL,
                            `lastSyncTimestamp` INTEGER NOT NULL,
                            `isOnboardingCompleted` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO vouchers (
                            id, trackingNumber, sequenceNumber, date, createdAt, updatedAt,
                            senderName, senderCin, senderPhone, senderAddress,
                            recipientName, recipientDestination, recipientPhone, recipientAddress, isStudent,
                            departureCity, destinationCity, itemsJson, totalColis, totalWeightKg, totalPrice,
                            paymentStatus, advanceAmount, remainingAmount, paymentMethod, status,
                            isValidated, validatedBy, validatedAt, validationNotes, bonReelPhotoUri, casePhotosJson,
                            isExternalTransport, externalCarrierName, externalCarrierPhone, externalCarrierVoucherRef,
                            externalCost, externalPaymentStatus, retrievalCode, remarks, historyJson
                        ) VALUES (
                            'legacy-1', 'LT-000555', 555, '2026-12-10', 1000, 1000,
                            'Karim', 'AB111', '0600000001', 'Casa',
                            'Salma', 'Agadir', '0600000002', 'Agadir', 0,
                            'Casablanca', 'Agadir', '[]', 2, 12.0, 220.0,
                            'PAYE', 220.0, 0.0, 'ESPECES', 'EN_TRANSIT',
                            1, 'Admin', 1000, '', NULL, '[]',
                            0, '', '', '', 0.0, 'UNPAID', '', 'Fragile', '[]'
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val rawDb = helper.writableDatabase
        AppDatabase.MIGRATION_6_7.migrate(rawDb)

        rawDb.query("SELECT trackingNumber, syncStatus, version, userId FROM vouchers WHERE id='legacy-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("LT-000555", cursor.getString(0))
            assertEquals(Voucher.SYNC_STATUS_PENDING_CREATE, cursor.getString(1))
            assertEquals(1L, cursor.getLong(2))
            assertEquals("", cursor.getString(3))
        }
        rawDb.query("SELECT googleSheetsUrl, lastSheetsSyncAt FROM agency_config").use { cursor ->
            assertFalse(cursor.moveToFirst())
        }
        AppDatabase.MIGRATION_7_8.migrate(rawDb)
        rawDb.query("SELECT trackingNumber, pickupCin FROM vouchers WHERE id='legacy-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("LT-000555", cursor.getString(0))
            assertEquals("", cursor.getString(1))
        }
        rawDb.execSQL(
            "INSERT INTO agency_config (id, agencyName, agentName, activeUsername, agencyCity, currency, serverSyncUrl, serverApiKey, managerEmail, agencyPhone, agencyAddress, trackingPrefix, lastSequenceNumber, lastSyncTimestamp, isOnboardingCompleted, googleSheetsUrl, lastSheetsSyncAt) VALUES (1, 'Loyalis', '', 'u', 'Casa', 'DH', '', '', '', '', '', 'LT-', 1, 0, 1, '', 0)"
        )
        AppDatabase.MIGRATION_8_9.migrate(rawDb)
        rawDb.query("SELECT trackingNumber, currency, totalPrice FROM vouchers WHERE id='legacy-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("LT-000555", cursor.getString(0))
            assertEquals(Voucher.CURRENCY_DH, cursor.getString(1))
            assertEquals(220.0, cursor.getDouble(2), 0.001)
            assertEquals(22.0, Voucher.toEuro(cursor.getDouble(2), cursor.getString(1)), 0.001)
        }
        rawDb.query("SELECT currency FROM agency_config WHERE id=1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(Voucher.CURRENCY_EUR, cursor.getString(0))
        }
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `35-column serialization and items round-trip preserve all fields`() {
        val backend = FakeAppsScriptBackend()
        val client = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(backend).build())
        val items = listOf(
            VoucherItem(nature = "Valise", weightKg = 22.5, quantity = 2, price = 140.0, status = "LOADED"),
            VoucherItem(nature = "Carton", weightKg = 10.0, quantity = 1, price = 60.0, status = "PENDING")
        )
        val v = Voucher(
            trackingNumber = "LT-001234",
            date = "2026-12-18",
            senderName = "Youssef",
            senderCin = "BH12345",
            senderPhone = "0612345678",
            senderAddress = "Maarif",
            recipientName = "Nadia",
            recipientDestination = "Agadir",
            recipientPhone = "0698765432",
            recipientAddress = "Talborjt",
            departureCity = "Casablanca",
            destinationCity = "Agadir",
            itemsJson = Voucher.serializeItems(items),
            totalColis = 3,
            totalWeightKg = 55.0,
            totalPrice = 200.0,
            paymentStatus = "AVANCE",
            advanceAmount = 100.0,
            remainingAmount = 100.0,
            paymentMethod = "ESPECES",
            status = "EN_TRANSIT",
            isValidated = true,
            validatedBy = "Admin",
            remarks = "Livrer le matin",
            retrievalCode = "4590",
            pickupCin = "AB998877",
            isExternalTransport = true,
            externalCarrierName = "CTM",
            externalCarrierVoucherRef = "CTM-99",
            externalCost = 80.0,
            userId = "USR-AGENT-01",
            version = 3L
        )

        val json = client.serializeVoucherToJson(v)
        assertFalse(json.has("isStudent"))
        assertEquals("AB998877", json.optString("pickupCin"))
        assertEquals("EUR", json.optString("currency"))
        val parsed = client.parseVoucherFromJson(json)

        assertEquals("LT-001234", parsed.trackingNumber)
        assertEquals("0612345678", parsed.senderPhone)
        assertEquals(false, parsed.isStudent)
        assertEquals("AB998877", parsed.pickupCin)
        assertEquals("EUR", parsed.currency)
        assertEquals(200.0, parsed.totalPrice, 0.001)
        assertEquals(200.0, parsed.totalPriceEur, 0.001)
        assertEquals("Livrer le matin", parsed.remarks)
        assertEquals("CTM", parsed.externalCarrierName)
        assertEquals(3L, parsed.version)

        // Vérification conversion automatique d'anciens bons DH -> 100% EUR (10 DH = 1 €)
        val dhVoucher = v.copy(currency = "DH", totalPrice = 350.0, advanceAmount = 150.0, remainingAmount = 200.0, externalCost = 80.0)
        val dhJson = client.serializeVoucherToJson(dhVoucher)
        assertEquals("EUR", dhJson.optString("currency"))
        assertEquals(35.0, dhJson.optDouble("totalPrice"), 0.001)
        assertEquals(15.0, dhJson.optDouble("advanceAmount"), 0.001)
        assertEquals(20.0, dhJson.optDouble("remainingAmount"), 0.001)
        assertEquals(8.0, dhJson.optDouble("externalCost"), 0.001)
        val rawServerDh = JSONObject(dhJson.toString()).apply {
            put("currency", "DH")
            put("totalPrice", 350.0)
            put("advanceAmount", 150.0)
            put("remainingAmount", 200.0)
            put("externalCost", 80.0)
        }
        val parsedDh = client.parseVoucherFromJson(rawServerDh)
        assertEquals("EUR", parsedDh.currency)
        assertEquals("€", parsedDh.displayCurrency)
        assertEquals(35.0, parsedDh.totalPrice, 0.001)
        assertEquals(35.0, parsedDh.totalPriceEur, 0.001)
        assertEquals(15.0, parsedDh.advanceAmountEur, 0.001)
        assertEquals(20.0, parsedDh.remainingAmountEur, 0.001)
        assertEquals(8.0, parsedDh.externalCostEur, 0.001)
        // Si un serveur plus ancien omet 'currency', la devise reste EUR
        val withoutServerCurrency = JSONObject(dhJson.toString()).apply { remove("currency") }
        val preserved = client.parseVoucherFromJson(withoutServerCurrency, existingLocal = dhVoucher)
        assertEquals("EUR", preserved.currency)
        assertEquals("€", preserved.displayCurrency)
        val freshOldSheetJson = JSONObject(json.toString()).apply {
            remove("currency")
            put("totalPrice", 100.0)
        }
        val parsedOldSheet = client.parseVoucherFromJson(freshOldSheetJson, existingLocal = null)
        assertEquals("EUR", parsedOldSheet.currency)
        assertEquals(100.0, parsedOldSheet.totalPrice, 0.001)
        assertEquals(100.0, parsedOldSheet.totalPriceEur, 0.001)

        val parsedItems = parsed.parseItems()
        assertEquals(2, parsedItems.size)
        assertEquals("Valise", parsedItems[0].nature)
        assertEquals(2, parsedItems[0].quantity)
        assertEquals("", parsedItems[0].status)
        assertEquals("Carton", parsedItems[1].nature)
        assertEquals("", parsedItems[1].status)

        // When isExternalTransport is false, carrier fields MUST be cleared on serialization
        val noExt = v.copy(
            isExternalTransport = false,
            externalCarrierName = "Ghazala Messagerie",
            externalCarrierVoucherRef = "GHZ-123",
            externalCost = 120.0
        )
        val noExtJson = client.serializeVoucherToJson(noExt)
        assertEquals(false, noExtJson.optBoolean("isExternalTransport"))
        assertEquals("", noExtJson.optString("externalCarrierName"))
        assertEquals("", noExtJson.optString("externalCarrierVoucherRef"))
        assertEquals(0.0, noExtJson.optDouble("externalCost"), 0.001)

        // Server createdByName populates creatorDisplayName even without prior local historyJson
        val withCreatorJson = JSONObject(json.toString())
            .put("validatedBy", "Administrateur")
            .put("createdByName", "Omar (Casablanca)")
        val parsedWithCreator = client.parseVoucherFromJson(withCreatorJson)
        assertEquals("Omar (Casablanca)", parsedWithCreator.creatorDisplayName)
    }

    @Test
    fun `create update offline queue conflict resolution and role isolation end-to-end`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val backend = FakeAppsScriptBackend()
        val client = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(backend).build())
        val sessionManager = SessionManager(context)
        sessionManager.clearSession()

        val repo = VoucherRepository(
            voucherDao = db.voucherDao(),
            agentProfileDao = db.agentProfileDao(),
            agencyConfigDao = db.agencyConfigDao(),
            savedCityDao = db.savedCityDao(),
            apiClient = client,
            sessionManager = sessionManager
        )
        repo.initializeDefaults()
        val testUrl = "https://script.google.com/macros/s/test-deployment/exec"

        try {
            // 1. Login Agent (USER) avec PIN 4 chiffres
            val loginRes = repo.loginWithGoogleSheets("omar.casa", "4321", testUrl)
            assertTrue(loginRes is ApiResponse.Success)
            val agentSession = (loginRes as ApiResponse.Success).data
            assertEquals("USER", agentSession.role)
            assertEquals("USR-AGENT-01", agentSession.userId)

            // 2. Création en ligne -> confirmé sur Google Sheets (v1)
            val v1 = Voucher(
                trackingNumber = "LT-002001",
                sequenceNumber = 2001L,
                date = "2026-12-18",
                senderName = "Ali",
                senderPhone = "0600000000",
                recipientName = "Hassan",
                recipientDestination = "Agadir",
                recipientPhone = "0611111111",
                totalPrice = 150.0,
                userId = agentSession.userId
            )
            val createOutcome = repo.createAndSyncVoucher(v1)
            assertTrue(createOutcome is SyncOutcome.Confirmed)
            assertEquals(1, backend.voucherRows.size)

            // 3. Rejet doublon N° Suivi
            val dupOutcome = repo.createAndSyncVoucher(v1.copy(id = "other-id"))
            assertTrue(dupOutcome is SyncOutcome.Rejected)
            assertEquals("DUPLICATE_TRACKING", (dupOutcome as SyncOutcome.Rejected).code)

            // 4. Mode hors-ligne -> mise en file d'attente locale puis synchro automatique au retour réseau
            backend.isOnline = false
            val vOffline = Voucher(
                trackingNumber = "LT-002002",
                sequenceNumber = 2002L,
                date = "2026-12-18",
                senderName = "Sanaa",
                senderPhone = "0622222222",
                recipientName = "Youssef",
                recipientDestination = "Tanger",
                recipientPhone = "0633333333",
                totalPrice = 300.0,
                userId = agentSession.userId
            )
            val offlineOutcome = repo.createAndSyncVoucher(vOffline)
            assertTrue(offlineOutcome is SyncOutcome.QueuedOffline)
            assertEquals(1, backend.voucherRows.size) // pas encore sur le serveur

            backend.isOnline = true
            val syncSummary = repo.syncAllWithGoogleSheets()
            assertEquals(1, syncSummary.pushedCount)
            assertEquals(2, backend.voucherRows.size)

            // 5. Simulation d'un conflit de version : le serveur passe à v2 tandis que le client envoie expectedVersion = 1
            val serverIdx = backend.voucherRows.indexOfFirst { it.optString("trackingNumber") == "LT-002001" }
            val serverObj = backend.voucherRows[serverIdx]
            backend.voucherRows[serverIdx] = JSONObject(serverObj.toString())
                .put("version", 2L)
                .put("status", "EN_TRANSIT")

            val localV1 = repo.getVouchersSnapshot().first { it.trackingNumber == "LT-002001" }
            val conflictOutcome = repo.updateAndSyncVoucher(
                oldVoucher = localV1,
                updatedVoucher = localV1.copy(remarks = "Maj locale"),
                changedFields = "Remarque"
            )
            assertTrue(conflictOutcome is SyncOutcome.VersionConflict)
            val conflict = conflictOutcome as SyncOutcome.VersionConflict
            assertEquals(2L, conflict.serverVoucher?.version)

            // Résolution : écraser avec la version locale -> serveur passe à v3
            val resolvedOutcome = repo.resolveConflictForceLocal(conflict.localVoucher, 2L)
            assertTrue(resolvedOutcome is SyncOutcome.Confirmed)
            assertEquals(3L, backend.voucherRows[backend.voucherRows.indexOfFirst { it.optString("trackingNumber") == "LT-002001" }].optLong("version"))

            // 6. Vérification historique serveur : interdit pour USER, autorisé pour ADMIN
            val histAgent = repo.fetchServerHistory(50)
            assertTrue(histAgent is ApiResponse.Error)
            assertEquals("FORBIDDEN", (histAgent as ApiResponse.Error).code)

            // 7. USER peut supprimer son propre bon LT-002001 : retiré de l'app mais CONSERVÉ EN ROUGE dans Sheets avec [SUPPRIMÉ]
            val userSoftDel = repo.deleteAndSyncVoucher(repo.getVouchersSnapshot().first { it.trackingNumber == "LT-002001" })
            assertTrue(userSoftDel is SyncOutcome.Confirmed)
            assertTrue(repo.getVouchersSnapshot().none { it.trackingNumber == "LT-002001" })
            val oldSheetRow = backend.voucherRows.first { it.optString("trackingNumber") == "LT-002001" }
            assertTrue(oldSheetRow.optString("remarks").startsWith("[SUPPRIMÉ"))
            assertTrue(backend.redDeletedRows.contains(oldSheetRow))

            // 7b. USER recrée LT-002001 -> autorisé ! 2 lignes LT-002001 dans Sheets, 1 seule active dans l'app
            val recreatedOutcome = repo.createAndSyncVoucher(v1.copy(id = "recreated-lt-2001", remarks = "Bon recréé"))
            assertTrue(recreatedOutcome is SyncOutcome.Confirmed)
            val rowsFor2001 = backend.voucherRows.filter { it.optString("trackingNumber") == "LT-002001" }
            assertEquals(2, rowsFor2001.size)
            assertTrue(rowsFor2001[0].optString("remarks").startsWith("[SUPPRIMÉ"))
            assertEquals("Bon recréé", rowsFor2001[1].optString("remarks"))

            // Sync : l'app ne voit que la version active (1 seul LT-002001)
            repo.syncAllWithGoogleSheets()
            assertEquals(1, repo.getVouchersSnapshot().count { it.trackingNumber == "LT-002001" })

            // 7c. v2.12.12: USER 2 (Sara) peut VOIR le bon LT-002002 de USER 1 (Omar),
            // mais ne peut NI le MODIFIER NI le SUPPRIMER (FORBIDDEN). Le créateur reste Omar (USR-AGENT-01).
            val user2Login = repo.loginWithGoogleSheets("sara.rabat", "1122", testUrl)
            assertTrue(user2Login is ApiResponse.Success)
            repo.syncAllWithGoogleSheets()
            val v2002SeenBySara = repo.getVouchersSnapshot().firstOrNull { it.trackingNumber == "LT-002002" }
            assertNotNull(v2002SeenBySara)
            assertEquals("USR-AGENT-01", v2002SeenBySara!!.userId)

            val editBySara = repo.updateAndSyncVoucher(
                oldVoucher = v2002SeenBySara,
                updatedVoucher = v2002SeenBySara.copy(remarks = "Modifié par Sara"),
                changedFields = "Remarque"
            )
            assertTrue(editBySara is SyncOutcome.Rejected)
            assertEquals("FORBIDDEN", (editBySara as SyncOutcome.Rejected).code)
            val serverV2002AfterSara = backend.voucherRows.first { it.optString("trackingNumber") == "LT-002002" }
            assertEquals("", serverV2002AfterSara.optString("remarks"))
            assertEquals("USR-AGENT-01", serverV2002AfterSara.optString("userId"))

            val deleteBySara = repo.deleteAndSyncVoucher(repo.getVouchersSnapshot().first { it.trackingNumber == "LT-002002" })
            assertTrue(deleteBySara is SyncOutcome.Rejected)
            assertEquals("FORBIDDEN", (deleteBySara as SyncOutcome.Rejected).code)

            // 7d. v3.0: Sara (USER) PEUT traiter le STATUT et la CIN Retrait (facultative) sur le bon d'Omar
            val v2002ForStatus = repo.getVouchersSnapshot().first { it.trackingNumber == "LT-002002" }
            val statusAndCinBySara = repo.updateAndSyncVoucher(
                oldVoucher = v2002ForStatus,
                updatedVoucher = v2002ForStatus.copy(status = "ARRIVE_AGENCE", pickupCin = "AB987654"),
                changedFields = "Statut, CIN Retrait"
            )
            assertTrue("Expected Confirmed but got $statusAndCinBySara", statusAndCinBySara is SyncOutcome.Confirmed)
            val afterCinServer = backend.voucherRows.first { it.optString("trackingNumber") == "LT-002002" }
            assertEquals("ARRIVE_AGENCE", afterCinServer.optString("status"))
            assertEquals("AB987654", afterCinServer.optString("pickupCin"))
            assertEquals("", afterCinServer.optString("remarks"))
            assertEquals("USR-AGENT-01", afterCinServer.optString("userId"))

            // CIN facultative : livraison sans CIN autorisée
            val v2002ForDeliver = repo.getVouchersSnapshot().first { it.trackingNumber == "LT-002002" }
            val deliverWithoutCinBySara = repo.updateAndSyncVoucher(
                oldVoucher = v2002ForDeliver,
                updatedVoucher = v2002ForDeliver.copy(status = "LIVRE", pickupCin = ""),
                changedFields = "Statut (LIVRE sans CIN)"
            )
            assertTrue("Expected Confirmed but got $deliverWithoutCinBySara", deliverWithoutCinBySara is SyncOutcome.Confirmed)
            assertEquals("LIVRE", backend.voucherRows.first { it.optString("trackingNumber") == "LT-002002" }.optString("status"))

            // 8. Connexion ADMIN (ville fixée à Agadir) -> peut voir l'historique (y compris SUPPRESSION_UTILISATEUR) et supprimer définitivement la ligne active
            val adminLogin = repo.loginWithGoogleSheets("admin.casa", "1234", testUrl)
            assertTrue(adminLogin is ApiResponse.Success)
            assertEquals("Agadir", (adminLogin as ApiResponse.Success).data.agencyCity)
            val histAdmin = repo.fetchServerHistory(50)
            assertTrue(histAdmin is ApiResponse.Success)
            assertTrue((histAdmin as ApiResponse.Success).data.any { it.action == "SUPPRESSION_UTILISATEUR" })
            val deleteAdmin = repo.deleteAndSyncVoucher(repo.getVouchersSnapshot().first { it.trackingNumber == "LT-002001" })
            assertTrue(deleteAdmin is SyncOutcome.Confirmed)
            // La ligne active est supprimée par l'Admin, mais l'ancienne trace [SUPPRIMÉ] reste pour audit
            assertEquals(1, backend.voucherRows.count { it.optString("trackingNumber") == "LT-002001" })
            assertTrue(backend.voucherRows.first { it.optString("trackingNumber") == "LT-002001" }.optString("remarks").startsWith("[SUPPRIMÉ"))
            assertTrue(backend.voucherRows.any { it.optString("trackingNumber") == "LT-002002" })
        } finally {
            sessionManager.clearSession()
            db.close()
        }
    }

    @Test
    fun `default googleSheetsUrl is preconfigured and simple user profile persists across logout`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val backend = FakeAppsScriptBackend()
        val client = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(backend).build())
        val sessionManager = SessionManager(context)
        sessionManager.clearSession()

        val repo = VoucherRepository(
            voucherDao = db.voucherDao(),
            agentProfileDao = db.agentProfileDao(),
            agencyConfigDao = db.agencyConfigDao(),
            savedCityDao = db.savedCityDao(),
            apiClient = client,
            sessionManager = sessionManager
        )

        try {
            repo.initializeDefaults()
            val cfg = db.agencyConfigDao().getConfigSnapshot()
            assertNotNull(cfg)
            assertEquals(AgencyConfig.DEFAULT_GOOGLE_SHEETS_URL, cfg?.googleSheetsUrl)

            // Vérifie qu'aucun compte par défaut n'est créé au premier lancement
            assertTrue(db.agentProfileDao().getAllProfiles().first().isEmpty())

            // L'ancien login sans code PIN et le retour sans PIN sont désactivés pour sécurité
            val disabledSimpleLogin = repo.loginSimpleUserWithGoogleSheets("Omar", "agadir")
            assertTrue(disabledSimpleLogin is ApiResponse.Error)
            assertTrue(repo.switchBackToSavedUserAccount() is ApiResponse.Error)

            // La connexion avec identifiant + PIN reste fonctionnelle
            val adminLogin = repo.loginWithGoogleSheets("admin.casa", "1234")
            assertTrue(adminLogin is ApiResponse.Success)
            assertTrue(repo.getActiveSession()?.isAdmin == true)

            // Après déconnexion, la session active est effacée
            repo.logout()
            assertNull(repo.getActiveSession())
        } finally {
            sessionManager.clearSession()
            db.close()
        }
    }

    @Test
    fun `duplicate tracking errors auto-reconcile rename and deduplicate cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val backend = FakeAppsScriptBackend()
        val client = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(backend).build())
        val sessionManager = SessionManager(context)
        sessionManager.clearSession()

        val repo = VoucherRepository(
            voucherDao = db.voucherDao(),
            agentProfileDao = db.agentProfileDao(),
            agencyConfigDao = db.agencyConfigDao(),
            savedCityDao = db.savedCityDao(),
            apiClient = client,
            sessionManager = sessionManager
        )
        repo.initializeDefaults()
        val testUrl = "https://script.google.com/macros/s/test-deployment/exec"

        try {
            val loginRes = repo.loginWithGoogleSheets("omar.casa", "4321", testUrl)
            assertTrue(loginRes is ApiResponse.Success)

            // 1. Auto-reconcile identical DUPLICATE_TRACKING during sync
            val serverSame = JSONObject()
                .put("trackingNumber", "LT-004001")
                .put("sequenceNumber", 4001L)
                .put("date", "2026-12-20")
                .put("senderName", "Amina")
                .put("senderPhone", "0600001111")
                .put("recipientName", "Rachid")
                .put("recipientDestination", "Tanger")
                .put("recipientPhone", "0611112222")
                .put("totalPrice", 120.0)
                .put("currency", "EUR")
                .put("userId", "USR-AGENT-01")
                .put("createdAt", "2026-12-20 10:00:00")
                .put("updatedAt", "2026-12-20 10:00:00")
                .put("version", 1L)
            backend.voucherRows.add(serverSame)

            val localSame = Voucher(
                id = "dup-same-1",
                trackingNumber = "LT-004001",
                sequenceNumber = 4001L,
                date = "2026-12-20",
                senderName = "Amina",
                senderPhone = "0600001111",
                recipientName = "Rachid",
                recipientDestination = "Tanger",
                recipientPhone = "0611112222",
                totalPrice = 120.0,
                currency = "EUR",
                syncStatus = Voucher.SYNC_STATUS_ERROR,
                syncError = "Timeout réseau",
                pendingRequestId = "lost-req-1"
            )
            db.voucherDao().insertVoucher(localSame)

            val summary1 = repo.syncAllWithGoogleSheets()
            assertEquals(0, summary1.conflictCount)
            assertEquals(0, summary1.errorCount)
            val reconciledList = repo.getVouchersSnapshot().filter { it.trackingNumber == "LT-004001" }
            assertEquals(1, reconciledList.size)
            assertEquals(Voucher.SYNC_STATUS_SYNCED, reconciledList.first().syncStatus)

            // 2. Rename genuine different voucher colliding on the same tracking number and upload
            val localDifferent = Voucher(
                id = "dup-diff-2",
                trackingNumber = "LT-004001",
                sequenceNumber = 4001L,
                date = "2026-12-20",
                senderName = "Karim",
                senderPhone = "0699990000",
                recipientName = "Zineb",
                recipientDestination = "Fès",
                recipientPhone = "0688887777",
                totalPrice = 250.0,
                currency = "EUR",
                syncStatus = Voucher.SYNC_STATUS_CONFLICT,
                syncError = "Un bon avec le N° Suivi LT-004001 existe déjà dans Google Sheets."
            )
            db.voucherDao().insertVoucher(localDifferent)

            val renameRes = repo.resolveDuplicatesWithNewTrackingNumbers()
            assertTrue(renameRes is ApiResponse.Success)
            assertEquals(1, (renameRes as ApiResponse.Success).data)

            val renamedLocal = repo.getVouchersSnapshot().firstOrNull { it.id == "dup-diff-2" }
            assertNotNull(renamedLocal)
            assertTrue(renamedLocal!!.trackingNumber != "LT-004001")
            assertEquals(Voucher.SYNC_STATUS_PENDING_CREATE, renamedLocal.syncStatus)

            val summary2 = repo.syncAllWithGoogleSheets()
            assertEquals(1, summary2.pushedCount)
            assertEquals(0, summary2.conflictCount)
            assertEquals(2, backend.voucherRows.size)
            assertEquals(Voucher.SYNC_STATUS_SYNCED, repo.getVouchersSnapshot().first { it.id == "dup-diff-2" }.syncStatus)

            // 3. resolveAllConflictsKeepServer deduplicates multiple stuck local copies of the same server voucher
            db.voucherDao().insertVoucher(
                localSame.copy(id = "dup-copy-a", syncStatus = Voucher.SYNC_STATUS_CONFLICT, syncError = "Doublon N° Suivi LT-004001")
            )
            db.voucherDao().insertVoucher(
                localSame.copy(id = "dup-copy-b", syncStatus = Voucher.SYNC_STATUS_CONFLICT, syncError = "Doublon N° Suivi LT-004001")
            )
            val alignRes = repo.resolveAllConflictsKeepServer()
            assertTrue(alignRes is ApiResponse.Success)
            val (aligned, queued) = (alignRes as ApiResponse.Success).data
            assertEquals(2, aligned)
            assertEquals(0, queued)
            assertEquals(1, repo.getVouchersSnapshot().count { it.trackingNumber == "LT-004001" })
            assertEquals(Voucher.SYNC_STATUS_SYNCED, repo.getVouchersSnapshot().first { it.trackingNumber == "LT-004001" }.syncStatus)
        } finally {
            sessionManager.clearSession()
            db.close()
        }
    }

    @Test
    fun `automatic sync and creation resolve duplicates and version conflicts with zero intervention`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val backend = FakeAppsScriptBackend()
        val client = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(backend).build())
        val sessionManager = SessionManager(context)
        sessionManager.clearSession()

        val repo = VoucherRepository(
            voucherDao = db.voucherDao(),
            agentProfileDao = db.agentProfileDao(),
            agencyConfigDao = db.agencyConfigDao(),
            savedCityDao = db.savedCityDao(),
            apiClient = client,
            sessionManager = sessionManager
        )
        repo.initializeDefaults()
        val testUrl = "https://script.google.com/macros/s/test-deployment/exec"

        try {
            val loginRes = repo.loginWithGoogleSheets("omar.casa", "4321", testUrl)
            assertTrue(loginRes is ApiResponse.Success)

            // Serveur possède déjà LT-005001 (Amina -> Rachid, 120€)
            val srv5001 = JSONObject()
                .put("trackingNumber", "LT-005001")
                .put("sequenceNumber", 5001L)
                .put("date", "2026-12-20")
                .put("senderName", "Amina")
                .put("senderPhone", "0600001111")
                .put("recipientName", "Rachid")
                .put("recipientDestination", "Tanger")
                .put("recipientPhone", "0611112222")
                .put("totalPrice", 120.0)
                .put("currency", "EUR")
                .put("userId", "USR-AGENT-01")
                .put("createdAt", "2026-12-20 10:00:00")
                .put("updatedAt", "2026-12-20 10:00:00")
                .put("version", 1L)
            backend.voucherRows.add(srv5001)

            // Local a DEUX bons bloqués en CONFLICT sur LT-005001 : un identique et un différent
            val stuckSame = Voucher(
                id = "auto-same-1",
                trackingNumber = "LT-005001",
                sequenceNumber = 5001L,
                date = "2026-12-20",
                senderName = "Amina",
                senderPhone = "0600001111",
                recipientName = "Rachid",
                recipientDestination = "Tanger",
                recipientPhone = "0611112222",
                totalPrice = 120.0,
                currency = "EUR",
                syncStatus = Voucher.SYNC_STATUS_CONFLICT,
                syncError = "Doublon N° Suivi LT-005001"
            )
            val stuckDifferent = Voucher(
                id = "auto-diff-2",
                trackingNumber = "LT-005001",
                sequenceNumber = 5001L,
                date = "2026-12-20",
                senderName = "Nabil",
                senderPhone = "0677778888",
                recipientName = "Salma",
                recipientDestination = "Agadir",
                recipientPhone = "0666665555",
                totalPrice = 340.0,
                currency = "EUR",
                syncStatus = Voucher.SYNC_STATUS_CONFLICT,
                syncError = "Un bon avec le N° Suivi LT-005001 existe déjà dans Google Sheets."
            )
            db.voucherDao().insertAll(listOf(stuckSame, stuckDifferent))

            // 1. UNE SEULE synchro automatique (aucun appel manuel !) résout tout
            val summary = repo.syncAllWithGoogleSheets()
            assertEquals(0, summary.conflictCount)
            assertEquals(0, summary.errorCount)
            assertTrue(summary.autoResolvedCount >= 2)
            assertEquals(2, backend.voucherRows.size)
            val locals = repo.getVouchersSnapshot()
            assertTrue(locals.all { it.syncStatus == Voucher.SYNC_STATUS_SYNCED })
            assertEquals(1, locals.count { it.trackingNumber == "LT-005001" })
            val nabilLocal = locals.first { it.id == "auto-diff-2" }
            assertTrue(nabilLocal.trackingNumber != "LT-005001")
            assertTrue(backend.voucherRows.any { it.optString("trackingNumber") == nabilLocal.trackingNumber })

            // 2. Collision lors d'une création en ligne (un autre appareil a déjà pris LT-005099)
            backend.voucherRows.add(
                JSONObject(srv5001.toString())
                    .put("trackingNumber", "LT-005099")
                    .put("sequenceNumber", 5099L)
                    .put("senderName", "Autre Agence")
            )
            val liveCreate = repo.createAndSyncVoucher(
                Voucher(
                    id = "live-collide-5099",
                    trackingNumber = "LT-005099",
                    sequenceNumber = 5099L,
                    date = "2026-12-21",
                    senderName = "Meryem",
                    senderPhone = "0655554444",
                    recipientName = "Tarik",
                    recipientDestination = "Oujda",
                    recipientPhone = "0644443333",
                    totalPrice = 95.0,
                    currency = "EUR"
                )
            )
            assertTrue(liveCreate is SyncOutcome.Confirmed)
            val createdVoucher = (liveCreate as SyncOutcome.Confirmed).voucher!!
            assertTrue(createdVoucher.trackingNumber != "LT-005099")
            assertEquals(Voucher.SYNC_STATUS_SYNCED, createdVoucher.syncStatus)
            assertTrue(backend.voucherRows.any { it.optString("trackingNumber") == createdVoucher.trackingNumber })

            // 3. Conflit de version sur une mise à jour en file d'attente -> Google Sheets prévaut (modif admin)
            val idx5001 = backend.voucherRows.indexOfFirst { it.optString("trackingNumber") == "LT-005001" }
            backend.voucherRows[idx5001] = JSONObject(backend.voucherRows[idx5001].toString())
                .put("version", 3L)
                .put("remarks", "Modif Sheet Admin")
                .put("isExternalTransport", false)
                .put("externalCarrierName", "")
                .put("updatedAt", "2026-12-20 11:00:00")
            val current5001 = repo.getVouchersSnapshot().first { it.trackingNumber == "LT-005001" }
            db.voucherDao().updateVoucher(
                current5001.copy(
                    remarks = "Mise à jour auto",
                    isExternalTransport = true,
                    externalCarrierName = "Ali Oubaha Transport",
                    version = 1L,
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = Voucher.SYNC_STATUS_PENDING_UPDATE
                )
            )
            val summary3 = repo.syncAllWithGoogleSheets()
            assertEquals(0, summary3.conflictCount)
            assertEquals(0, summary3.errorCount)
            // Google Sheets n'est pas écrasé et l'application adopte la version Sheet
            assertEquals("Modif Sheet Admin", backend.voucherRows[idx5001].optString("remarks"))
            assertEquals(3L, backend.voucherRows[idx5001].optLong("version"))
            val syncedLocal5001 = repo.getVouchersSnapshot().first { it.trackingNumber == "LT-005001" }
            assertEquals("Modif Sheet Admin", syncedLocal5001.remarks)
            assertFalse(syncedLocal5001.isExternalTransport)
            assertEquals("", syncedLocal5001.externalCarrierName)
            assertEquals(3L, syncedLocal5001.version)
            assertEquals(Voucher.SYNC_STATUS_SYNCED, syncedLocal5001.syncStatus)
        } finally {
            sessionManager.clearSession()
            db.close()
        }
    }

    @Test
    fun `dh to euro recalculation divides 1000 dh into 100 eur across all amounts and items`() = runBlocking {
        assertEquals(100.0, Voucher.convertAmount(1000.0, Voucher.CURRENCY_DH, Voucher.CURRENCY_EUR), 0.001)
        assertEquals(100.0, Voucher.convertAmount(100.0, Voucher.CURRENCY_EUR, Voucher.CURRENCY_EUR), 0.001)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val backend = FakeAppsScriptBackend()
        val client = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(backend).build())
        val sessionManager = SessionManager(context)
        sessionManager.clearSession()

        val repo = VoucherRepository(
            voucherDao = db.voucherDao(),
            agentProfileDao = db.agentProfileDao(),
            agencyConfigDao = db.agencyConfigDao(),
            savedCityDao = db.savedCityDao(),
            apiClient = client,
            sessionManager = sessionManager
        )
        repo.initializeDefaults()

        try {
            val wronglyTaggedEur = Voucher(
                id = "legacy-dh-1000",
                trackingNumber = "LT-009001",
                sequenceNumber = 9001L,
                date = "2026-12-10",
                senderName = "Youssef",
                senderPhone = "0600000001",
                recipientName = "Amina",
                recipientDestination = "Paris",
                recipientPhone = "0600000002",
                itemsJson = Voucher.serializeItems(
                    listOf(
                        VoucherItem(nature = "Valise", weightKg = 30.0, quantity = 1, price = 600.0),
                        VoucherItem(nature = "Carton", weightKg = 20.0, quantity = 1, price = 400.0)
                    )
                ),
                totalPrice = 1000.0,
                advanceAmount = 300.0,
                remainingAmount = 700.0,
                externalCost = 150.0,
                isExternalTransport = true,
                currency = Voucher.CURRENCY_EUR,
                syncStatus = Voucher.SYNC_STATUS_SYNCED
            )
            db.voucherDao().insertVoucher(wronglyTaggedEur)

            val count = repo.recalculateAllOldPricesDhToEuro(forceAll = true)
            assertEquals(1, count)

            val updated = repo.getVouchersSnapshot().first { it.id == "legacy-dh-1000" }
            assertEquals(Voucher.CURRENCY_EUR, updated.currency)
            assertEquals(100.0, updated.totalPrice, 0.001)
            assertEquals(30.0, updated.advanceAmount, 0.001)
            assertEquals(70.0, updated.remainingAmount, 0.001)
            assertEquals(15.0, updated.externalCost, 0.001)
            assertEquals(100.0, updated.totalPriceEur, 0.001)
            assertEquals(60.0, updated.parseItems()[0].price, 0.001)
            assertEquals(40.0, updated.parseItems()[1].price, 0.001)
            assertEquals(Voucher.SYNC_STATUS_PENDING_UPDATE, updated.syncStatus)
        } finally {
            sessionManager.clearSession()
            db.close()
        }
    }

    @Test
    fun `sheet edit disabling external transport clears carrier fields and wins on sync`() {
        val client = GoogleSheetsApiClient()
        val existingLocal = Voucher(
            id = "local-ext-1",
            trackingNumber = "LT-009500",
            date = "2026-12-26",
            senderName = "Nadia",
            senderPhone = "0600000001",
            recipientName = "Omar",
            recipientDestination = "Casablanca",
            recipientPhone = "0600000002",
            isExternalTransport = true,
            externalCarrierName = "Ali Oubaha Transport",
            externalCarrierPhone = "+33612345678",
            externalCarrierVoucherRef = "REF-99",
            externalCost = 35.0,
            externalPaymentStatus = "PAID",
            version = 2L,
            syncStatus = Voucher.SYNC_STATUS_SYNCED
        )

        val sheetClearedFalse = JSONObject()
            .put("trackingNumber", "LT-009500")
            .put("date", "2026-12-26")
            .put("departureCity", "Paris")
            .put("destinationCity", "Casablanca")
            .put("status", "EN_ATTENTE")
            .put("isExternalTransport", false)
            .put("externalCarrierName", "")
            .put("externalCarrierVoucherRef", JSONObject.NULL)
            .put("externalCost", 35.0)
            .put("version", 3L)

        val parsedFalse = client.parseVoucherFromJson(sheetClearedFalse, existingLocal)
        assertFalse(parsedFalse.isExternalTransport)
        assertEquals("", parsedFalse.externalCarrierName)
        assertEquals("", parsedFalse.externalCarrierPhone)
        assertEquals("", parsedFalse.externalCarrierVoucherRef)
        assertEquals(0.0, parsedFalse.externalCost, 0.001)
        assertEquals("UNPAID", parsedFalse.externalPaymentStatus)
        assertEquals(3L, parsedFalse.version)

        val sheetClearedNon = JSONObject(sheetClearedFalse.toString())
            .put("isExternalTransport", "NON")
            .put("externalCarrierName", "Ali Oubaha Transport")
        val parsedNon = client.parseVoucherFromJson(sheetClearedNon, existingLocal)
        assertFalse(parsedNon.isExternalTransport)
        assertEquals("", parsedNon.externalCarrierName)
        assertEquals(0.0, parsedNon.externalCost, 0.001)

        // Vérifier aussi que l'effacement d'un texte seul (ex: transporteur ou remarque) est appliqué
        val sheetClearedNameOnly = JSONObject()
            .put("trackingNumber", "LT-009500")
            .put("date", "2026-12-26")
            .put("isExternalTransport", true)
            .put("externalCarrierName", "")
            .put("remarks", JSONObject.NULL)
            .put("version", 4L)
        val parsedNameOnly = client.parseVoucherFromJson(sheetClearedNameOnly, existingLocal)
        assertTrue(parsedNameOnly.isExternalTransport)
        assertEquals("", parsedNameOnly.externalCarrierName)
        assertEquals("", parsedNameOnly.remarks)
    }

    @Test
    fun `sheet edits clearing or changing any voucher field including items and remote photos always win`() {
        val client = GoogleSheetsApiClient()
        val existingLocal = Voucher(
            id = "local-full-1",
            trackingNumber = "LT-009900",
            date = "2026-12-26",
            departureCity = "Paris",
            destinationCity = "Casablanca",
            senderName = "Nadia",
            senderCin = "AB123456",
            senderPhone = "+33600000001",
            senderAddress = "10 Rue de Paris",
            recipientName = "Omar",
            recipientDestination = "Casablanca",
            recipientPhone = "0600000002",
            recipientAddress = "Maarif",
            itemsJson = Voucher.serializeItems(listOf(VoucherItem(nature = "Valise", weightKg = 20.0, quantity = 1, price = 40.0))),
            totalColis = 3,
            totalWeightKg = 20.0,
            totalPrice = 40.0,
            advanceAmount = 15.0,
            remainingAmount = 25.0,
            paymentStatus = "AVANCE",
            paymentMethod = "VIREMENT",
            status = "EN_TRANSIT",
            isValidated = true,
            validatedBy = "Amine",
            validatedAt = 123456L,
            validationNotes = "OK",
            bonReelPhotoUri = "https://drive.google.com/uc?id=old-bon",
            casePhotosJson = "[\"https://drive.google.com/uc?id=old-case-1\"]",
            isExternalTransport = true,
            externalCarrierName = "Ali Oubaha Transport",
            externalCarrierVoucherRef = "REF-1",
            externalCost = 20.0,
            retrievalCode = "9988",
            pickupCin = "CD999",
            remarks = "Ancienne remarque",
            version = 2L,
            syncStatus = Voucher.SYNC_STATUS_SYNCED
        )

        val sheetUpdated = JSONObject()
            .put("trackingNumber", "LT-009900")
            .put("date", "")
            .put("departureCity", "Lyon")
            .put("destinationCity", "Tanger")
            .put("senderName", "Nadia Modifiée")
            .put("senderCin", JSONObject.NULL)
            .put("senderPhone", "")
            .put("senderAddress", "")
            .put("recipientName", "Omar Modifié")
            .put("recipientPhone", "")
            .put("recipientAddress", JSONObject.NULL)
            .put("detailArticles", "")
            .put("totalColis", 1)
            .put("totalWeightKg", 0.0)
            .put("totalPrice", 0.0)
            .put("advanceAmount", 0.0)
            .put("remainingAmount", 0.0)
            .put("paymentStatus", "NON_PAYE")
            .put("paymentMethod", "ESPECES")
            .put("status", "EN_ATTENTE")
            .put("isValidated", "NON")
            .put("validatedBy", "")
            .put("bonReelPhotoUri", "")
            .put("casePhotosJson", "[]")
            .put("isExternalTransport", "NON")
            .put("externalCarrierName", "")
            .put("externalCarrierVoucherRef", "")
            .put("externalCost", 0.0)
            .put("retrievalCode", "")
            .put("pickupCin", JSONObject.NULL)
            .put("remarks", "")
            .put("version", 3L)

        val parsed = client.parseVoucherFromJson(sheetUpdated, existingLocal)
        assertEquals("", parsed.date)
        assertEquals("Lyon", parsed.departureCity)
        assertEquals("Tanger", parsed.destinationCity)
        assertEquals("Nadia Modifiée", parsed.senderName)
        assertEquals("", parsed.senderCin)
        assertEquals("", parsed.senderPhone)
        assertEquals("", parsed.senderAddress)
        assertEquals("Omar Modifié", parsed.recipientName)
        assertEquals("", parsed.recipientPhone)
        assertEquals("", parsed.recipientAddress)
        assertEquals("[]", parsed.itemsJson)
        assertEquals(1, parsed.totalColis)
        assertEquals(0.0, parsed.totalWeightKg, 0.001)
        assertEquals(0.0, parsed.totalPrice, 0.001)
        assertEquals(0.0, parsed.advanceAmount, 0.001)
        assertEquals(0.0, parsed.remainingAmount, 0.001)
        assertEquals("NON_PAYE", parsed.paymentStatus)
        assertEquals("ESPECES", parsed.paymentMethod)
        assertEquals("EN_ATTENTE", parsed.status)
        assertFalse(parsed.isValidated)
        assertEquals("", parsed.validatedBy)
        assertNull(parsed.validatedAt)
        assertEquals("", parsed.validationNotes)
        assertNull(parsed.bonReelPhotoUri)
        assertEquals("[]", parsed.casePhotosJson)
        assertFalse(parsed.isExternalTransport)
        assertEquals("", parsed.externalCarrierName)
        assertEquals("", parsed.externalCarrierVoucherRef)
        assertEquals(0.0, parsed.externalCost, 0.001)
        assertEquals("", parsed.retrievalCode)
        assertEquals("", parsed.pickupCin)
        assertEquals("", parsed.remarks)
        assertEquals(3L, parsed.version)
    }

    @Test
    fun `sheet edits and deletions on groupes transporteurs and departs always win locally`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val sessionManager = SessionManager(context)

        val secondaryInterceptor = Interceptor { chain ->
            val buf = Buffer()
            chain.request().body?.writeTo(buf)
            val action = JSONObject(buf.readUtf8()).optString("action")
            val json = when (action) {
                "listCarriers" -> JSONObject()
                    .put("success", true)
                    .put(
                        "carriers",
                        JSONArray().put(
                            JSONObject()
                                .put("name", "Ali Oubaha Transport")
                                .put("phone", "")
                        )
                    )
                "listDepartures" -> JSONObject()
                    .put("success", true)
                    .put(
                        "departures",
                        JSONArray().put(
                            JSONObject()
                                .put("id", "DEP-FR-20261225")
                                .put("originCountry", "FRANCE")
                                .put("startDate", "2026-12-26")
                                .put("endDate", "2026-12-29")
                                .put("status", "EN_TRANSIT")
                                .put("carrierName", "Nouveau Transporteur")
                                .put("trackingNumbersJson", "[\"LT-100\"]")
                                .put("voucherIdsJson", "[]")
                                .put("createdAt", 100L)
                                .put("updatedAt", 100L)
                        )
                    )
                else -> JSONObject().put("success", false).put("message", "unknown")
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(json.toString().toResponseBody("application/json".toMediaType()))
                .build()
        }

        val client = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(secondaryInterceptor).build())
        val repo = VoucherRepository(
            voucherDao = db.voucherDao(),
            agentProfileDao = db.agentProfileDao(),
            agencyConfigDao = db.agencyConfigDao(),
            savedCityDao = db.savedCityDao(),
            deliveryGroupDao = db.deliveryGroupDao(),
            savedCarrierDao = db.savedCarrierDao(),
            departureGroupDao = db.departureGroupDao(),
            apiClient = client,
            sessionManager = sessionManager
        )

        try {
            // 1. GROUPES : modif Sheet avec updatedAt plus ancien + partage vidé + groupe supprimé
            db.deliveryGroupDao().upsertAll(
                listOf(
                    DeliveryGroup(
                        id = "GRP-1",
                        name = "Ancien Nom",
                        ownerUserId = "USR-001",
                        sentByName = "Amine",
                        sharedToUserId = "USR-002",
                        sharedToName = "Brahim",
                        updatedAt = 999999L
                    ),
                    DeliveryGroup(
                        id = "GRP-DELETED",
                        name = "Supprimé sur Sheet",
                        ownerUserId = "USR-001",
                        updatedAt = 999999L
                    )
                )
            )
            repo.mergeServerDeliveryGroups(
                "USR-001",
                listOf(
                    DeliveryGroup(
                        id = "GRP-1",
                        name = "Nom Sheet Admin",
                        ownerUserId = "USR-001",
                        sentByName = "Amine",
                        sharedToUserId = "",
                        sharedToName = "",
                        updatedAt = 100L
                    )
                )
            )
            val groups = db.deliveryGroupDao().getGroupsForUserSnapshot("USR-001")
            assertEquals(1, groups.size)
            assertEquals("Nom Sheet Admin", groups[0].name)
            assertEquals("", groups[0].sharedToUserId)
            assertEquals("", groups[0].sharedToName)

            // 2. TRANSPORTEURS : téléphone vidé + transporteur supprimé sur Sheet
            db.savedCarrierDao().upsertAll(
                listOf(
                    SavedCarrier(name = "Ali Oubaha Transport", phone = "+33611111111", updatedAt = 999999L),
                    SavedCarrier(name = "Transporteur Supprimé", phone = "0622222222", updatedAt = 999999L)
                )
            )
            assertTrue(repo.syncCarriersFromServerInternal("https://example.com/exec", "tok"))
            val carriers = db.savedCarrierDao().getAllCarriersSnapshot()
            assertEquals(1, carriers.size)
            assertEquals("Ali Oubaha Transport", carriers[0].name)
            assertEquals("", carriers[0].phone)

            // 3. DEPARTS : date/statut/transporteur modifiés + départ supprimé sur Sheet
            db.departureGroupDao().upsertAll(
                listOf(
                    DepartureGroup(
                        id = "DEP-FR-20261225",
                        name = "Ancien",
                        originCountry = "FRANCE",
                        startDate = "2026-12-25",
                        endDate = "",
                        status = DepartureGroup.STATUS_OPEN,
                        carrierName = "Ali Oubaha Transport",
                        updatedAt = 999999L
                    ),
                    DepartureGroup(
                        id = "DEP-DELETED",
                        name = "Supprimé",
                        originCountry = "MAROC",
                        startDate = "2026-12-01",
                        endDate = "2026-12-02",
                        status = DepartureGroup.STATUS_IN_TRANSIT,
                        updatedAt = 999999L
                    )
                )
            )
            assertTrue(repo.syncDeparturesFromServerInternal("https://example.com/exec", "tok"))
            val deps = db.departureGroupDao().getAllDeparturesSnapshot()
            assertEquals(1, deps.size)
            assertEquals("DEP-FR-20261225", deps[0].id)
            assertEquals("2026-12-26", deps[0].startDate)
            assertEquals("2026-12-29", deps[0].endDate)
            assertEquals(DepartureGroup.STATUS_IN_TRANSIT, deps[0].status)
            assertEquals("Nouveau Transporteur", deps[0].carrierName)

            // 4. Dates lisibles "yyyy-MM-dd HH:mm:ss" + Clôturé Le vide pour départ OUVERT
            val readableInterceptor = Interceptor { chain ->
                val buf = Buffer()
                chain.request().body?.writeTo(buf)
                val action = JSONObject(buf.readUtf8()).optString("action")
                val json = when (action) {
                    "listDepartures" -> JSONObject()
                        .put("success", true)
                        .put(
                            "departures",
                            JSONArray().put(
                                JSONObject()
                                    .put("id", "DEP-READABLE")
                                    .put("originCountry", "MAROC")
                                    .put("startDate", "2026-12-27")
                                    .put("endDate", "")
                                    .put("status", "OUVERT")
                                    .put("createdAt", "2026-12-27 09:15:30")
                                    .put("updatedAt", "2026-12-28 10:20:45")
                                    .put("closedAt", "")
                            )
                        )
                    "listDeliveryGroups" -> JSONObject()
                        .put("success", true)
                        .put(
                            "groups",
                            JSONArray().put(
                                JSONObject()
                                    .put("id", "GRP-READABLE")
                                    .put("name", "Tournée Test")
                                    .put("ownerUserId", "USR-001")
                                    .put("createdAt", "2026-12-27 08:00:00")
                                    .put("updatedAt", "2026-12-28 11:05:10")
                            )
                        )
                    else -> JSONObject().put("success", false)
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(json.toString().toResponseBody("application/json".toMediaType()))
                    .build()
            }
            val readableClient = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(readableInterceptor).build())
            val depRes = readableClient.listDepartures("https://example.com/exec", "tok")
            assertTrue(depRes is ApiResponse.Success)
            val parsedDep = (depRes as ApiResponse.Success).data.single()
            assertTrue(parsedDep.createdAt > 0L)
            assertTrue(parsedDep.updatedAt > parsedDep.createdAt)
            assertEquals(0L, parsedDep.closedAt)

            val grpRes = readableClient.listDeliveryGroups("https://example.com/exec", "tok")
            assertTrue(grpRes is ApiResponse.Success)
            val parsedGrp = (grpRes as ApiResponse.Success).data.single()
            assertTrue(parsedGrp.createdAt > 0L)
            assertTrue(parsedGrp.updatedAt > parsedGrp.createdAt)
        } finally {
            sessionManager.clearSession()
            db.close()
        }
    }

    @Test
    fun `parcel details strip all legacy pending loaded delivered status tags`() {
        val rawSheetDetail = "2x Valise (20kg - 40EUR) [PENDING] | 1x Sac [LOADED] | 1x Carton (5kg - 10EUR) (DELIVERED)"
        val parsed = Voucher.parseItemsFromSheetDetail(rawSheetDetail, "EN_TRANSIT")
        assertEquals(3, parsed.size)
        assertEquals("Valise", parsed[0].nature)
        assertEquals(2, parsed[0].quantity)
        assertEquals(20.0, parsed[0].weightKg, 0.001)
        assertEquals(40.0, parsed[0].price, 0.001)
        assertEquals("", parsed[0].status)
        assertEquals("Sac", parsed[1].nature)
        assertEquals("", parsed[1].status)
        assertEquals("Carton", parsed[2].nature)
        assertEquals("", parsed[2].status)

        val legacyVoucher = Voucher(
            trackingNumber = "LT-CLEAN-1",
            date = "2026-12-29",
            senderName = "Ali",
            senderPhone = "0600000000",
            recipientName = "Sara",
            recipientPhone = "0611111111",
            recipientDestination = "Paris",
            status = "EN_ATTENTE",
            itemsJson = """[{"id":"1","nature":"Valise [PENDING]","weightKg":15.0,"quantity":1,"price":30.0,"status":"LOADED"}]"""
        )
        val cleanParsed = legacyVoucher.parseItems()
        assertEquals("Valise", cleanParsed.single().nature)
        assertEquals("", cleanParsed.single().status)

        val exportedSheetDetail = legacyVoucher.toSheetItemsDetail()
        assertEquals("1x Valise (15.0kg - 30.0EUR)", exportedSheetDetail)
        assertFalse(exportedSheetDetail.contains("PENDING"))
        assertFalse(exportedSheetDetail.contains("LOADED"))
        assertFalse(exportedSheetDetail.contains("DELIVERED"))

        val reserialized = Voucher.serializeItems(cleanParsed)
        assertFalse(reserialized.contains("PENDING"))
        assertFalse(reserialized.contains("LOADED"))
        assertFalse(reserialized.contains("DELIVERED"))
        assertFalse(reserialized.contains("\"status\""))
    }

    @Test
    fun `finalizing departure auto-opens today departure and locks edits for non-admin`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val sessionManager = SessionManager(context)
        try {
            val repo = VoucherRepository(
                voucherDao = db.voucherDao(),
                agentProfileDao = db.agentProfileDao(),
                agencyConfigDao = db.agencyConfigDao(),
                savedCityDao = db.savedCityDao(),
                departureGroupDao = db.departureGroupDao(),
                sessionManager = sessionManager
            )
            // Connexion en tant qu'agent (non-Admin)
            sessionManager.saveSession(
                com.example.data.remote.UserSession(
                    token = "tok-agent",
                    expiresAt = Long.MAX_VALUE,
                    userId = "USR-AGENT-1",
                    username = "karim",
                    name = "Karim",
                    role = "USER",
                    agencyCity = "Casablanca",
                    canDelete = false,
                    canValidate = true
                )
            )
            val v1 = Voucher(
                id = "v-dep-1",
                trackingNumber = "LT-77001",
                date = DepartureGroup.todayIso(),
                departureCity = "Casablanca",
                destinationCity = "Paris",
                senderName = "Ali",
                senderPhone = "0600000001",
                recipientName = "Sara",
                recipientPhone = "+33600000002",
                recipientDestination = "Paris",
                status = "EN_ATTENTE"
            )
            db.voucherDao().insertVoucher(v1)
            val openDep = repo.createDepartureGroup(
                originCountry = DepartureGroup.ORIGIN_MAROC,
                createdBy = "Karim",
                startDate = "2026-12-20"
            )

            // Clôture par un agent : ferme le groupe, verrouille, et ouvre automatiquement un nouveau départ à la date du jour
            val result = repo.finalizeDepartureGroup(
                departureId = openDep.id,
                authorName = "Karim",
                carrierName = "Med Trans"
            )
            val closed = result.closedDeparture
            val autoOpened = result.autoOpenedDeparture
            assertNotNull(closed)
            assertNotNull(autoOpened)
            assertEquals(DepartureGroup.STATUS_IN_TRANSIT, closed!!.status)
            assertEquals(DepartureGroup.STATUS_OPEN, autoOpened!!.status)
            assertEquals(DepartureGroup.ORIGIN_MAROC, autoOpened.originCountry)
            assertEquals(DepartureGroup.todayIso(), autoOpened.startDate)
            assertTrue(autoOpened.parseTrackingNumbers().isEmpty())

            // Le non-Admin ne peut plus modifier, réouvrir, changer le statut ni supprimer le départ clôturé
            assertNull(repo.updateDepartureDates(closed.id, "2026-12-18", "2026-12-30"))
            assertNull(repo.reopenDepartureGroup(closed.id))
            assertNull(repo.removeVoucherFromDeparture(closed.id, v1))
            assertFalse(repo.deleteDepartureGroup(closed.id))
            assertTrue(repo.updateDepartureStatus(closed.id, DepartureGroup.STATUS_ARRIVED, "Karim") is ApiResponse.Error)

            // L'Admin peut changer le statut vers ARRIVE_AGENCE et réouvrir le départ clôturé
            sessionManager.saveSession(
                com.example.data.remote.UserSession(
                    token = "tok-admin",
                    expiresAt = Long.MAX_VALUE,
                    userId = "USR-ADMIN-1",
                    username = "admin",
                    name = "Admin",
                    role = "ADMIN",
                    agencyCity = "Agadir",
                    canDelete = true,
                    canValidate = true
                )
            )
            val statusRes = repo.updateDepartureStatus(closed.id, DepartureGroup.STATUS_ARRIVED, "Admin")
            assertTrue(statusRes is ApiResponse.Success)
            assertEquals(DepartureGroup.STATUS_ARRIVED, (statusRes as ApiResponse.Success).data.updatedDeparture.status)
            assertNotNull(repo.reopenDepartureGroup(closed.id))
        } finally {
            sessionManager.clearSession()
            db.close()
        }
    }

    @Test
    fun `creating voucher auto-creates and attaches to open departure by origin country`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val backend = FakeAppsScriptBackend()
        val client = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(backend).build())
        val sessionManager = SessionManager(context)
        sessionManager.clearSession()

        try {
            val repo = VoucherRepository(
                voucherDao = db.voucherDao(),
                agentProfileDao = db.agentProfileDao(),
                agencyConfigDao = db.agencyConfigDao(),
                savedCityDao = db.savedCityDao(),
                apiClient = client,
                sessionManager = sessionManager,
                departureGroupDao = db.departureGroupDao()
            )
            val today = DepartureGroup.todayIso()
            // Un départ fermé couvre aujourd'hui, aucun départ OUVERT n'existe encore pour FRANCE
            db.departureGroupDao().upsertDeparture(
                DepartureGroup(
                    id = "dep-fr-closed-today",
                    name = DepartureGroup.buildDepartureName(DepartureGroup.ORIGIN_FRANCE, today, today, false),
                    originCountry = DepartureGroup.ORIGIN_FRANCE,
                    startDate = today,
                    endDate = today,
                    status = DepartureGroup.STATUS_IN_TRANSIT,
                    voucherIdsJson = "[]",
                    trackingNumbersJson = "[]"
                )
            )
            val vFrance = Voucher(
                id = "v-fr-auto-1",
                trackingNumber = "555123",
                date = today,
                departureCity = "Paris",
                recipientDestination = "Casablanca",
                senderName = "Client Paris",
                senderPhone = "+33611223344",
                recipientName = "Dest Casa",
                recipientPhone = "+212611223344",
                totalColis = 2,
                totalWeightKg = 10.0,
                totalPrice = 50.0,
                advanceAmount = 50.0,
                remainingAmount = 0.0,
                paymentStatus = "PAYE",
                currency = "EUR",
                itemsJson = "[]"
            )
            repo.createAndSyncVoucher(vFrance)

            val franceDeps = db.departureGroupDao().getAllDeparturesSnapshot()
                .filter { it.originCountry == DepartureGroup.ORIGIN_FRANCE }
            val openFr = franceDeps.firstOrNull { it.isOpen }
            val closedFr = franceDeps.firstOrNull { it.id == "dep-fr-closed-today" }
            assertNotNull(openFr)
            assertTrue(openFr!!.containsVoucher(vFrance))
            assertNotNull(closedFr)
            assertFalse(closedFr!!.containsVoucher(vFrance))
        } finally {
            sessionManager.clearSession()
            db.close()
        }
    }

    @Test
    fun `marking departure LIVRE forces LIVRE on listed non-cancelled vouchers and keeps departure LIVRE`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val backend = FakeAppsScriptBackend()
        val client = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(backend).build())
        val sessionManager = SessionManager(context)
        sessionManager.clearSession()

        try {
            val repo = VoucherRepository(
                voucherDao = db.voucherDao(),
                agentProfileDao = db.agentProfileDao(),
                agencyConfigDao = db.agencyConfigDao(),
                savedCityDao = db.savedCityDao(),
                apiClient = client,
                sessionManager = sessionManager,
                departureGroupDao = db.departureGroupDao()
            )
            sessionManager.saveSession(
                com.example.data.remote.UserSession(
                    token = "tok-admin",
                    expiresAt = Long.MAX_VALUE,
                    userId = "USR-ADMIN-1",
                    username = "admin",
                    name = "Admin",
                    role = "ADMIN",
                    agencyCity = "Agadir",
                    canDelete = true,
                    canValidate = true
                )
            )
            val vTransit = Voucher(
                id = "v-dep-1", trackingNumber = "100001", date = "2026-12-20",
                departureCity = "Paris", recipientDestination = "Casa",
                senderName = "A", senderPhone = "+33600000001",
                recipientName = "B", recipientPhone = "+212600000001",
                status = "EN_TRANSIT"
            )
            val vArrived = vTransit.copy(id = "v-dep-2", trackingNumber = "100002", status = "ARRIVE_AGENCE")
            val vCancelled = vTransit.copy(id = "v-dep-3", trackingNumber = "100003", status = "ANNULE")
            val vOther = vTransit.copy(id = "v-other", trackingNumber = "999999", status = "EN_TRANSIT")
            db.voucherDao().insertVoucher(vTransit)
            db.voucherDao().insertVoucher(vArrived)
            db.voucherDao().insertVoucher(vCancelled)
            db.voucherDao().insertVoucher(vOther)

            val dep = DepartureGroup(
                id = "dep-force-livre",
                name = "Départ France du 20/12/2026 au 25/12/2026",
                originCountry = DepartureGroup.ORIGIN_FRANCE,
                startDate = "2026-12-20",
                endDate = "2026-12-25",
                status = DepartureGroup.STATUS_IN_TRANSIT,
                voucherIdsJson = DeliveryGroup.serializeStringList(listOf("v-dep-1", "v-dep-2", "v-dep-3")),
                trackingNumbersJson = DeliveryGroup.serializeStringList(listOf("100001", "100002", "100003"))
            )
            db.departureGroupDao().upsertDeparture(dep)

            val res = repo.updateDepartureStatus(dep.id, DepartureGroup.STATUS_DELIVERED, "Admin")
            assertTrue(res is ApiResponse.Success)
            val success = (res as ApiResponse.Success).data
            assertEquals(DepartureGroup.STATUS_DELIVERED, success.updatedDeparture.status)
            assertEquals(2, success.updatedVouchersCount)

            val reloadedDep = db.departureGroupDao().getDepartureById(dep.id)
            assertEquals(DepartureGroup.STATUS_DELIVERED, reloadedDep!!.status)
            val byId = db.voucherDao().getVouchersSnapshot().associateBy { it.id }
            assertEquals("LIVRE", byId.getValue("v-dep-1").status)
            assertEquals("LIVRE", byId.getValue("v-dep-2").status)
            assertEquals("ANNULE", byId.getValue("v-dep-3").status)
            assertEquals("EN_TRANSIT", byId.getValue("v-other").status)
        } finally {
            sessionManager.clearSession()
            db.close()
        }
    }

    @Test
    fun `status and payment normalization and financial reconciliation enforce zero remaining for paid vouchers`() {
        assertEquals("PAYE", Voucher.normalizePaymentStatus("PAYÉ"))
        assertEquals("PAYE", Voucher.normalizePaymentStatus("paye "))
        assertEquals("NON_PAYE", Voucher.normalizePaymentStatus("Non payé"))
        assertEquals("NON_PAYE", Voucher.normalizePaymentStatus("IMPAYÉ"))
        assertEquals("AVANCE", Voucher.normalizePaymentStatus("Avance versée"))

        assertEquals("LIVRE", Voucher.normalizeStatus("LIVRÉ"))
        assertEquals("ARRIVE_AGENCE", Voucher.normalizeStatus("Arrivé en agence"))
        assertEquals("EN_TRANSIT", Voucher.normalizeStatus("CHARGÉ"))
        assertEquals("ANNULE", Voucher.normalizeStatus("annulé"))
        assertEquals("EN_ATTENTE", Voucher.normalizeStatus("en attente"))

        val (adv1, rem1, pay1) = Voucher.reconcileFinancials(100.0, 0.0, "PAYÉ", 100.0)
        assertEquals(100.0, adv1, 0.001)
        assertEquals(0.0, rem1, 0.001)
        assertEquals("PAYE", pay1)

        val (adv2, rem2, pay2) = Voucher.reconcileFinancials(100.0, 99.995, "AVANCE", 0.005)
        assertEquals(100.0, adv2, 0.001)
        assertEquals(0.0, rem2, 0.001)
        assertEquals("PAYE", pay2)

        val (adv3, rem3, pay3) = Voucher.reconcileFinancials(100.0, 40.0, "AVANCE", 60.0)
        assertEquals(40.0, adv3, 0.001)
        assertEquals(60.0, rem3, 0.001)
        assertEquals("AVANCE", pay3)

        val json = org.json.JSONObject()
            .put("trackingNumber", "999888")
            .put("date", "2026-12-31")
            .put("departureCity", "Paris")
            .put("destinationCity", "Casablanca")
            .put("senderName", "Ali")
            .put("senderPhone", "+33600000000")
            .put("recipientName", "Sara")
            .put("recipientPhone", "+212600000000")
            .put("totalPrice", 150.0)
            .put("advanceAmount", 0.0)
            .put("remainingAmount", 150.0)
            .put("paymentStatus", "PAYÉ")
            .put("status", "LIVRÉ")
        val backend = FakeAppsScriptBackend()
        val client = GoogleSheetsApiClient(OkHttpClient.Builder().addInterceptor(backend).build())
        val parsed = client.parseVoucherFromJson(json)
        assertEquals("PAYE", parsed.paymentStatus)
        assertEquals("LIVRE", parsed.status)
        assertEquals(150.0, parsed.advanceAmount, 0.001)
        assertEquals(0.0, parsed.remainingAmount, 0.001)
        assertTrue(parsed.isPaid)
        assertFalse(parsed.hasRemainingBalance)
    }
}
