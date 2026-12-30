package com.example

import com.example.data.model.AgentProfile
import com.example.data.model.AgencyConfig
import com.example.data.model.Voucher
import com.example.data.remote.ApiResponse
import com.example.data.remote.UserSession
import com.example.util.ExcelExporter
import com.example.util.Formatters
import com.example.util.PhotoStorageHelper
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RolesAndPhotosTest {

    private fun session(role: String, userId: String = "USR-001", name: String = "Test User") =
        UserSession(
            token = "tok",
            userId = userId,
            username = userId.lowercase(),
            name = name,
            role = role,
            agencyCity = "Casablanca",
            canDelete = role == UserSession.ROLE_ADMIN,
            canValidate = role != UserSession.ROLE_USER,
            expiresAt = Long.MAX_VALUE,
            pinVersion = 1
        )

    private fun voucher(
        ownerId: String = "USR-002",
        paymentStatus: String = "PAYE",
        amountsHidden: Boolean = false,
        totalPrice: Double = 120.0
    ) = Voucher(
        trackingNumber = "LT-000101",
        date = "2026-12-24",
        departureCity = "Agadir",
        destinationCity = "Paris",
        senderName = "Ali",
        senderPhone = "+212600000000",
        recipientName = "Sami",
        recipientDestination = "Paris",
        recipientPhone = "+33600000000",
        totalPrice = totalPrice,
        advanceAmount = if (paymentStatus == "PAYE") totalPrice else 20.0,
        remainingAmount = if (paymentStatus == "PAYE") 0.0 else totalPrice - 20.0,
        paymentStatus = paymentStatus,
        currency = "EUR",
        userId = ownerId,
        amountsHidden = amountsHidden,
        itemsJson = """[{"id":"1","nature":"Valise","quantity":1,"weightKg":20.0,"price":120.0,"status":"PENDING"}]"""
    )

    @Test
    fun defaultAgentProfileHasNoPreSeededAdminOrPin() {
        val profile = AgentProfile()
        assertFalse(profile.isAdmin)
        assertEquals("USER", profile.role)
        assertEquals("", profile.username)
        assertEquals("", profile.password)
    }

    @Test
    fun roleNormalizationHandlesThreeProfiles() {
        assertEquals(UserSession.ROLE_ADMIN, UserSession.normalizeRole("admin"))
        assertEquals(UserSession.ROLE_SUPER_USER, UserSession.normalizeRole("super_user"))
        assertEquals(UserSession.ROLE_SUPER_USER, UserSession.normalizeRole("SUPER-USER"))
        assertEquals(UserSession.ROLE_USER, UserSession.normalizeRole("agent"))
        assertEquals(UserSession.ROLE_USER, UserSession.normalizeRole("user"))
    }

    @Test
    fun deletePermissionsEnforcedForThreeRoles() {
        val admin = session(UserSession.ROLE_ADMIN, "USR-001")
        val superUser = session(UserSession.ROLE_SUPER_USER, "USR-001")
        val regularUser = session(UserSession.ROLE_USER, "USR-001")

        val ownVoucher = voucher(ownerId = "USR-001")
        val otherVoucher = voucher(ownerId = "USR-002")
        val unownedVoucher = voucher(ownerId = "")

        assertTrue(ownVoucher.canUserDelete(admin))
        assertTrue(otherVoucher.canUserDelete(admin))
        assertTrue(unownedVoucher.canUserDelete(admin))

        assertTrue(ownVoucher.canUserDelete(superUser))
        assertFalse(otherVoucher.canUserDelete(superUser))
        assertFalse(unownedVoucher.canUserDelete(superUser))

        assertTrue(ownVoucher.canUserDelete(regularUser))
        assertFalse(otherVoucher.canUserDelete(regularUser))
        assertFalse(unownedVoucher.canUserDelete(regularUser))
    }

    @Test
    fun amountVisibilityEnforcedForRegularUser() {
        val admin = session(UserSession.ROLE_ADMIN, "USR-001")
        val superUser = session(UserSession.ROLE_SUPER_USER, "USR-001")
        val regularUser = session(UserSession.ROLE_USER, "USR-001")

        val otherPaid = voucher(ownerId = "USR-002", paymentStatus = "PAYE")
        val otherAdvance = voucher(ownerId = "USR-002", paymentStatus = "AVANCE")
        val otherUnpaid = voucher(ownerId = "USR-002", paymentStatus = "NON_PAYE")
        val ownPaid = voucher(ownerId = "USR-001", paymentStatus = "PAYE")
        val serverHidden = voucher(ownerId = "USR-002", paymentStatus = "PAYE", amountsHidden = true)

        assertTrue(otherPaid.canUserViewAmounts(admin))
        assertTrue(otherPaid.canUserViewAmounts(superUser))

        assertFalse(otherPaid.canUserViewAmounts(regularUser))
        assertTrue(otherAdvance.canUserViewAmounts(regularUser))
        assertTrue(otherUnpaid.canUserViewAmounts(regularUser))
        assertTrue(ownPaid.canUserViewAmounts(regularUser))
        assertFalse(serverHidden.canUserViewAmounts(regularUser))
    }

    @Test
    fun photoStorageRecognizesRemoteDriveUrlsAndMergesSafely() {
        val driveUrl = "https://lh3.googleusercontent.com/d/abc123"
        val localPath = "/data/user/0/app/files/colis_1.jpg"
        assertTrue(PhotoStorageHelper.isRemoteUrl(driveUrl))
        assertFalse(PhotoStorageHelper.isRemoteUrl(localPath))

        val mergedJson = PhotoStorageHelper.mergePhotoPaths(
            listOf(driveUrl),
            listOf(localPath, driveUrl)
        )
        val mergedArr = JSONArray(mergedJson)
        assertEquals(2, mergedArr.length())
        assertEquals(driveUrl, mergedArr.getString(0))
        assertEquals(localPath, mergedArr.getString(1))
    }

    @Test
    fun apiErrorUnauthorizedIncludesRevokedAndPendingAccounts() {
        assertTrue(ApiResponse.Error("SESSION_REVOKED", "PIN modifié").isUnauthorized)
        assertTrue(ApiResponse.Error("ACCOUNT_PENDING", "En attente").isUnauthorized)
        assertTrue(ApiResponse.Error("PIN_CHANGED", "PIN modifié").isUnauthorized)
        assertTrue(ApiResponse.Error("ACCOUNT_SUSPENDED", "Suspendu").isUnauthorized)
        assertFalse(ApiResponse.Error("VERSION_CONFLICT", "Conflit").isUnauthorized)
    }

    @Test
    fun exportsMaskHiddenVoucherAmounts() {
        val hidden = voucher(ownerId = "USR-002", paymentStatus = "PAYE", amountsHidden = true, totalPrice = 120.0)
        val wa = Formatters.generateWhatsAppReceipt(hidden, AgencyConfig())
        assertFalse(wa.contains("Confidentiel", ignoreCase = true))
        assertTrue(wa.contains("PAYE"))
        assertFalse(wa.contains("120 €"))
        assertFalse(wa.contains("120,00"))
        assertFalse(wa.contains("120.00"))

        val csv = Formatters.exportToExcelCsv(listOf(hidden))
        assertFalse(csv.contains("Confidentiel", ignoreCase = true))
        assertTrue(csv.contains(";PAYE;"))
        assertFalse(csv.contains(";120.0;"))
    }

    @Test
    fun userStatsAttributedByValidatedBy() {
        val amine = session(userId = "USR-001", role = "USER").copy(name = "Amine", username = "amine")
        val sara = session(userId = "USR-002", role = "USER").copy(name = "Sara", username = "sara")

        val vByAmine = voucher(ownerId = "USR-999", paymentStatus = "PAYE").copy(validatedBy = "Amine")
        val vByAmineCity = voucher(ownerId = "USR-999", paymentStatus = "PAYE").copy(validatedBy = "amine (Rabat)")
        val vBySara = voucher(ownerId = "USR-001", paymentStatus = "PAYE").copy(validatedBy = "Sara")
        val vBlankValByOwned = voucher(ownerId = "USR-001", paymentStatus = "PAYE").copy(validatedBy = "")

        assertTrue(vByAmine.isAttributedTo(amine))
        assertTrue(vByAmine.canUserViewAmounts(amine))
        assertTrue(vByAmineCity.isAttributedTo(amine))
        assertFalse(vByAmine.isAttributedTo(sara))
        assertFalse(vBySara.isAttributedTo(amine))
        assertTrue(vBySara.isAttributedTo(sara))
        assertTrue(vBlankValByOwned.isAttributedTo(amine))
        assertFalse(vBlankValByOwned.isAttributedTo(sara))
    }
}
