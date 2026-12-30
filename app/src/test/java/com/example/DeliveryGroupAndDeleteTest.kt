package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.model.DeliveryGroup
import com.example.data.model.Voucher
import com.example.data.remote.SessionManager
import com.example.data.remote.UserSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeliveryGroupAndDeleteTest {

    private fun sampleVoucher(
        id: String,
        tracking: String,
        status: String,
        createdAt: Long
    ) = Voucher(
        id = id,
        trackingNumber = tracking,
        date = "2026-12-25",
        departureCity = "Paris",
        destinationCity = "Casablanca",
        senderName = "Exp",
        senderPhone = "+33600000000",
        recipientName = "Dest",
        recipientDestination = "Casablanca",
        recipientPhone = "+212600000000",
        status = status,
        createdAt = createdAt
    )

    @Test
    fun deliveredVouchersMoveToBottomOfGroup() {
        val v1 = sampleVoucher("id1", "LT-1001", "LIVRE", createdAt = 3000L)
        val v2 = sampleVoucher("id2", "LT-1002", "ARRIVE_AGENCE", createdAt = 1000L)
        val v3 = sampleVoucher("id3", "LT-1003", "EN_TRANSIT", createdAt = 2000L)

        val group = DeliveryGroup(
            name = "Tournée Casa",
            ownerUserId = "USR-001",
            voucherIdsJson = DeliveryGroup.serializeStringList(listOf(v1.id, v2.id, v3.id)),
            trackingNumbersJson = DeliveryGroup.serializeStringList(listOf(v1.trackingNumber, v2.trackingNumber, v3.trackingNumber))
        )

        val sorted = group.resolveVouchers(listOf(v1, v2, v3))
        assertEquals(listOf("LT-1003", "LT-1002", "LT-1001"), sorted.map { it.trackingNumber })
    }

    @Test
    fun groupMatchesByTrackingNumberEvenIfVoucherIdChangesAfterSync() {
        val synced = sampleVoucher("new-server-uuid", "lt-2005", "EN_ATTENTE", createdAt = 5000L)
        val group = DeliveryGroup(
            name = "Récupération",
            ownerUserId = "USR-002",
            voucherIdsJson = DeliveryGroup.serializeStringList(listOf("old-local-uuid")),
            trackingNumbersJson = DeliveryGroup.serializeStringList(listOf("LT-2005"))
        )

        assertTrue(group.containsVoucher(synced))
    }

    @Test
    fun canCreateGroupPersistsIndependentlyOfRole() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val manager = SessionManager(ctx)

        val userWithGroup = UserSession(
            token = "tok",
            expiresAt = Long.MAX_VALUE,
            userId = "USR-010",
            username = "karim",
            name = "Karim",
            role = UserSession.ROLE_USER,
            agencyCity = "Rabat",
            canDelete = false,
            canValidate = true,
            pinVersion = 1,
            canCreateGroup = true
        )
        manager.saveSession(userWithGroup)
        val restored = manager.getSession()!!
        assertTrue(restored.canCreateGroup)
        assertTrue(restored.toAgentProfile().canCreateGroup)

        val adminWithoutGroup = userWithGroup.copy(role = UserSession.ROLE_ADMIN, canCreateGroup = false)
        manager.saveSession(adminWithoutGroup)
        assertFalse(manager.getSession()!!.canCreateGroup)
        assertFalse(manager.getSession()!!.toAgentProfile().canCreateGroup)

        manager.clearSession()
    }
}
