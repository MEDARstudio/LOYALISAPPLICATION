package com.example

import com.example.data.model.NationalTransfer
import com.example.data.model.Voucher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NationalTransferTest {

    private fun sampleVoucher(
        id: String,
        trackingNumber: String = "000001",
        totalColis: Int = 1,
        totalWeightKg: Double = 0.0,
        isExternalTransport: Boolean = false,
        externalCarrierName: String = "",
        externalCost: Double = 0.0
    ) = Voucher(
        id = id,
        trackingNumber = trackingNumber,
        date = "2026-12-30",
        senderName = "Sender",
        senderPhone = "0600000000",
        recipientName = "Recipient",
        recipientDestination = "Laayoune",
        recipientPhone = "0611111111",
        totalColis = totalColis,
        totalWeightKg = totalWeightKg,
        isExternalTransport = isExternalTransport,
        externalCarrierName = externalCarrierName,
        externalCost = externalCost
    )

    @Test
    fun formatAndNormalizeTransferCode_usesSixDigits() {
        assertEquals("TRF-000001", NationalTransfer.formatTransferCode(1L))
        assertEquals("TRF-000120", NationalTransfer.formatTransferCode(120L))
        assertEquals("TRF-000001", NationalTransfer.formatTransferCode(0L))
        assertEquals("TRF-000042", NationalTransfer.normalizeTransferCode("trf-42"))
        assertEquals("TRF-000007", NationalTransfer.normalizeTransferCode("'TRF-007"))
        assertEquals("", NationalTransfer.normalizeTransferCode("   "))
    }

    @Test
    fun nextTransferSequence_incrementsHighestExisting() {
        val list = listOf(
            NationalTransfer(id = "1", transferCode = "TRF-000003"),
            NationalTransfer(id = "2", transferCode = ""),
            NationalTransfer(id = "3", transferCode = "TRF-000012"),
            NationalTransfer(id = "4", transferCode = "TRF-000009")
        )
        assertEquals(13L, NationalTransfer.nextTransferSequence(list))
        assertEquals(1L, NationalTransfer.nextTransferSequence(emptyList()))
    }

    @Test
    fun distributeCost_splitsProportionallyByWeightAndBalancesRemainder() {
        val v1 = sampleVoucher(id = "v1", trackingNumber = "000001", totalWeightKg = 10.0, totalColis = 1)
        val v2 = sampleVoucher(id = "v2", trackingNumber = "000002", totalWeightKg = 20.0, totalColis = 2)
        val v3 = sampleVoucher(id = "v3", trackingNumber = "000003", totalWeightKg = 30.0, totalColis = 3)

        val shares = NationalTransfer.distributeCost(listOf(v1, v2, v3), 100.0)
        assertEquals(16.67, shares["v1"] ?: 0.0, 0.001)
        assertEquals(33.33, shares["v2"] ?: 0.0, 0.001)
        assertEquals(50.00, shares["v3"] ?: 0.0, 0.001)
        assertEquals(100.0, shares.values.sum(), 0.0001)
    }

    @Test
    fun distributeCost_fallsBackToEqualSplitWhenWeightsZero() {
        val v1 = sampleVoucher(id = "v1", trackingNumber = "000001", totalWeightKg = 0.0)
        val v2 = sampleVoucher(id = "v2", trackingNumber = "000002", totalWeightKg = 0.0)
        val v3 = sampleVoucher(id = "v3", trackingNumber = "000003", totalWeightKg = 0.0)

        val shares = NationalTransfer.distributeCost(listOf(v1, v2, v3), 100.0)
        assertEquals(33.33, shares["v1"] ?: 0.0, 0.001)
        assertEquals(33.33, shares["v2"] ?: 0.0, 0.001)
        assertEquals(33.34, shares["v3"] ?: 0.0, 0.001)
        assertEquals(100.0, shares.values.sum(), 0.0001)
    }

    @Test
    fun distributeCost_handlesEmptyAndZeroCost() {
        assertTrue(NationalTransfer.distributeCost(emptyList(), 50.0).isEmpty())
        val v1 = sampleVoucher(id = "v1", trackingNumber = "000001", totalWeightKg = 5.0)
        val zeroShares = NationalTransfer.distributeCost(listOf(v1), 0.0)
        assertEquals(0.0, zeroShares["v1"] ?: -1.0, 0.0001)
    }

    @Test
    fun computeTotals_sumsCountColisAndRoundedWeight() {
        val v1 = sampleVoucher(id = "v1", trackingNumber = "000001", totalColis = 2, totalWeightKg = 10.125)
        val v2 = sampleVoucher(id = "v2", trackingNumber = "000002", totalColis = 3, totalWeightKg = 4.234)
        val (count, colis, weight) = NationalTransfer.computeTotals(listOf(v1, v2))
        assertEquals(2, count)
        assertEquals(5, colis)
        assertEquals(14.36, weight, 0.001)
    }

    @Test
    fun statusNormalizationAndLocking_enforceAdminOnlyAfterValidation() {
        val draft = NationalTransfer(status = "BROUILLON")
        val validated = NationalTransfer(status = "validé")
        val archived = NationalTransfer(status = "ARCHIVÉ")

        assertTrue(draft.isDraft)
        assertFalse(draft.isLockedForNonAdmin)

        assertTrue(validated.isValidated)
        assertTrue(validated.isLockedForNonAdmin)

        assertTrue(archived.isArchived)
        assertTrue(archived.isLockedForNonAdmin)
    }

    @Test
    fun voucherNationalTransferHelpersAndSortOrder() {
        val base = sampleVoucher(
            id = "v1",
            trackingNumber = "000120",
            isExternalTransport = true,
            externalCarrierName = "Med Trans",
            externalCost = 40.0
        )
        assertFalse(base.hasNationalTransfer)

        val forwarded = base.copy(
            nationalTransferId = "TRF-000001",
            nationalCarrierName = "CTM Messagerie",
            nationalDestinationCity = "Laayoune",
            nationalTransferCost = 18.5
        )
        assertTrue(forwarded.hasNationalTransfer)
        assertEquals(18.5, forwarded.nationalTransferCostEur, 0.001)
        // Leg 1 remains untouched
        assertEquals("Med Trans", forwarded.externalCarrierName)
        assertEquals(40.0, forwarded.externalCost, 0.001)

        val sorted = NationalTransfer.sortForApp(
            listOf(
                NationalTransfer(id = "a", status = NationalTransfer.STATUS_ARCHIVED, transferDate = "2026-12-30"),
                NationalTransfer(id = "v", status = NationalTransfer.STATUS_VALIDATED, transferDate = "2026-12-28"),
                NationalTransfer(id = "d", status = NationalTransfer.STATUS_DRAFT, transferDate = "2026-12-25")
            )
        )
        assertEquals(listOf("d", "v", "a"), sorted.map { it.id })
    }
}
