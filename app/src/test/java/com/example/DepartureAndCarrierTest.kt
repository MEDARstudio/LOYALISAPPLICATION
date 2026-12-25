package com.example

import com.example.data.model.DeliveryGroup
import com.example.data.model.DepartureGroup
import com.example.data.model.DepartureStats
import com.example.data.model.SavedCarrier
import com.example.data.model.Voucher
import com.example.util.PhotoStorageHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DepartureAndCarrierTest {

    private fun sampleVoucher(
        id: String,
        tracking: String,
        date: String = "2026-05-01",
        departureCity: String = "Agadir",
        destinationCity: String = "Paris",
        totalColis: Int = 1,
        totalWeightKg: Double = 10.0,
        totalPrice: Double = 100.0,
        advanceAmount: Double = 0.0,
        remainingAmount: Double = 100.0,
        paymentStatus: String = "NON_PAYE",
        status: String = "EN_ATTENTE",
        isExternalTransport: Boolean = false,
        externalCarrierName: String = "",
        externalCost: Double = 0.0
    ): Voucher = Voucher(
        id = id,
        trackingNumber = tracking,
        date = date,
        senderName = "Client",
        senderPhone = "0600000000",
        recipientName = "Dest",
        recipientDestination = destinationCity,
        recipientPhone = "0611111111",
        departureCity = departureCity,
        destinationCity = destinationCity,
        totalColis = totalColis,
        totalWeightKg = totalWeightKg,
        totalPrice = totalPrice,
        advanceAmount = advanceAmount,
        remainingAmount = remainingAmount,
        paymentStatus = paymentStatus,
        status = status,
        isExternalTransport = isExternalTransport,
        externalCarrierName = externalCarrierName,
        externalCost = externalCost
    )

    @Test
    fun departureAutoName_openAndClosed() {
        val openMaroc = DepartureGroup.buildDepartureName(
            originCountry = DepartureGroup.ORIGIN_MAROC,
            startIso = "2026-04-10",
            endIso = "",
            isOpen = true
        )
        assertEquals("Départ Maroc du 10/04/2026", openMaroc)

        val closedFrance = DepartureGroup.buildDepartureName(
            originCountry = DepartureGroup.ORIGIN_FRANCE,
            startIso = "2026-04-10",
            endIso = "2026-04-18",
            isOpen = false
        )
        assertEquals("Départ France du 10/04/2026 au 18/04/2026", closedFrance)
    }

    @Test
    fun departureOriginMatching_andEarliestStartDate() {
        val depMaroc = DepartureGroup(
            id = "dep-ma",
            originCountry = DepartureGroup.ORIGIN_MAROC,
            startDate = "2026-05-05"
        )
        val vMarocEarlier = sampleVoucher(
            id = "v1",
            tracking = "LT-000101",
            date = "2026-05-01",
            departureCity = "Agadir",
            destinationCity = "Paris",
            totalPrice = 100.0
        )
        val vFrance = sampleVoucher(
            id = "v2",
            tracking = "LT-000102",
            date = "2026-05-02",
            departureCity = "Paris",
            destinationCity = "Agadir",
            totalPrice = 150.0
        )
        assertTrue(depMaroc.matchesOrigin(vMarocEarlier))
        assertFalse(depMaroc.matchesOrigin(vFrance))
        assertEquals("2026-05-01", depMaroc.earliestStartDate(listOf(vMarocEarlier)))
    }

    @Test
    fun departureStats_computesFinancialsAndCounts() {
        val v1 = sampleVoucher(
            id = "v1",
            tracking = "LT-1",
            totalColis = 2,
            totalWeightKg = 20.0,
            totalPrice = 100.0,
            advanceAmount = 100.0,
            remainingAmount = 0.0,
            paymentStatus = "PAYE",
            status = "LIVRE",
            isExternalTransport = true,
            externalCarrierName = "CTM",
            externalCost = 25.0
        )
        val v2 = sampleVoucher(
            id = "v2",
            tracking = "LT-2",
            totalColis = 3,
            totalWeightKg = 35.0,
            totalPrice = 200.0,
            advanceAmount = 60.0,
            remainingAmount = 140.0,
            paymentStatus = "AVANCE",
            status = "EN_TRANSIT",
            isExternalTransport = true,
            externalCarrierName = "Ghazala",
            externalCost = 40.0
        )
        val v3 = sampleVoucher(
            id = "v3",
            tracking = "LT-3",
            totalColis = 1,
            totalWeightKg = 10.0,
            totalPrice = 50.0,
            advanceAmount = 0.0,
            remainingAmount = 50.0,
            paymentStatus = "NON_PAYE",
            status = "EN_ATTENTE",
            isExternalTransport = false
        )

        val stats = DepartureStats.compute(listOf(v1, v2, v3))
        assertEquals(3, stats.voucherCount)
        assertEquals(6, stats.totalPackages)
        assertEquals(65.0, stats.totalWeightKg, 0.001)
        assertEquals(350.0, stats.totalRevenueEur, 0.001)
        assertEquals(160.0, stats.totalCollectedEur, 0.001)
        assertEquals(190.0, stats.totalRemainingEur, 0.001)
        assertEquals(65.0, stats.totalExternalCostEur, 0.001)
        assertEquals(285.0, stats.netMarginEur, 0.001)
        assertEquals(1, stats.deliveredCount)
        assertEquals(1, stats.inTransitCount)
        assertEquals(1, stats.pendingCount)
        assertEquals(2, stats.externalVouchersCount)
    }

    @Test
    fun savedCarrierNormalization_deduplicatesCaseAndSpaces() {
        assertEquals(
            SavedCarrier.normalizeKey("Ghazala  Messagerie"),
            SavedCarrier.normalizeKey("  ghazala messagerie ")
        )
    }

    @Test
    fun photoRetentionPolicy_is7DaysDelivered_40DaysOthers() {
        assertEquals(7L, PhotoStorageHelper.DELIVERED_PHOTO_RETENTION_DAYS)
        assertEquals(40L, PhotoStorageHelper.UNDELIVERED_PHOTO_RETENTION_DAYS)
    }

    @Test
    fun deliveryGroupSharingFields_defaultEmptyAndCopyCleanly() {
        val g = DeliveryGroup(id = "g1", name = "Tournée Sud", ownerUserId = "USR-001")
        assertEquals("", g.sentByName)
        assertEquals("", g.sharedToUserId)
        val shared = g.copy(sentByName = "Amine", sharedToUserId = "USR-002", sharedToName = "Brahim")
        assertEquals("Amine", shared.sentByName)
        assertEquals("USR-002", shared.sharedToUserId)
        assertEquals("Brahim", shared.sharedToName)
    }
}
