package com.example

import com.example.data.model.DepartureGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DepartureAndCarrierTest {

    @Test
    fun normalizeIsoDate_handlesMultipleSheetFormats() {
        assertEquals("2026-12-21", DepartureGroup.normalizeIsoDate("2026-12-21"))
        assertEquals("2026-12-21", DepartureGroup.normalizeIsoDate("2026-12-21 14:35:00"))
        assertEquals("2026-12-21", DepartureGroup.normalizeIsoDate("21/12/2026"))
        assertEquals("2026-11-19", DepartureGroup.normalizeIsoDate("19-11-2026"))
        assertEquals("2026-12-25", DepartureGroup.normalizeIsoDate("Fri Dec 25 2026 00:00:00"))
        assertEquals("", DepartureGroup.normalizeIsoDate(""))
        assertEquals("", DepartureGroup.normalizeIsoDate("invalide"))
    }

    @Test
    fun configuredScheduleSeeds_containsExactFranceAndMarocDepartures() {
        val seeds = DepartureGroup.configuredScheduleSeeds("Test")
        assertEquals(5, seeds.size)

        val fr = seeds.filter { it.isFrance }
        val ma = seeds.filter { it.isMaroc }
        assertEquals(4, fr.size)
        assertEquals(1, ma.size)

        val byId = seeds.associateBy { it.id }

        val nov19 = byId.getValue("DEP-FR-20261119")
        assertEquals("2026-11-19", nov19.startDate)
        assertEquals("2026-11-26", nov19.endDate)
        assertFalse(nov19.isOpen)

        val dec16 = byId.getValue("DEP-FR-20261216")
        assertEquals("2026-12-16", dec16.startDate)
        assertEquals("2026-12-18", dec16.endDate)
        assertFalse(dec16.isOpen)

        val dec21Fr = byId.getValue("DEP-FR-20261221")
        assertEquals("2026-12-21", dec21Fr.startDate)
        assertEquals("2026-12-22", dec21Fr.endDate)
        assertFalse(dec21Fr.isOpen)

        val dec25Fr = byId.getValue("DEP-FR-20261225")
        assertEquals("2026-12-25", dec25Fr.startDate)
        assertEquals("", dec25Fr.endDate)
        assertTrue(dec25Fr.isOpen)

        val dec21Ma = byId.getValue("DEP-MA-20261221")
        assertEquals("2026-12-21", dec21Ma.startDate)
        assertEquals("2026-12-24", dec21Ma.endDate)
        assertFalse(dec21Ma.isOpen)
        assertEquals("", dec21Ma.carrierName)

        assertTrue(fr.all { it.carrierName == DepartureGroup.DEFAULT_FRANCE_CARRIER })
    }

    @Test
    fun matchesDateWindow_assignsClosedAndOpenRangesAccurately() {
        val byId = DepartureGroup.configuredScheduleSeeds("Test").associateBy { it.id }
        val nov19 = byId.getValue("DEP-FR-20261119")
        val dec25Open = byId.getValue("DEP-FR-20261225")

        assertTrue(DepartureGroup.matchesDateWindow(nov19, "2026-11-19"))
        assertTrue(DepartureGroup.matchesDateWindow(nov19, "23/11/2026"))
        assertTrue(DepartureGroup.matchesDateWindow(nov19, "2026-11-26"))
        assertFalse(DepartureGroup.matchesDateWindow(nov19, "2026-11-27"))

        assertFalse(DepartureGroup.matchesDateWindow(dec25Open, "2026-12-24"))
        assertTrue(DepartureGroup.matchesDateWindow(dec25Open, "2026-12-25"))
        assertTrue(DepartureGroup.matchesDateWindow(dec25Open, "2026-12-30"))
    }

    @Test
    fun defaultFranceCarrierAndRate_matchRequirement() {
        assertEquals("Ali Oubaha Transport", DepartureGroup.DEFAULT_FRANCE_CARRIER)
        assertEquals(1.0, DepartureGroup.DEFAULT_FRANCE_RATE_PER_KG, 0.0001)
    }

    @Test
    fun buildDepartureName_normalizesRawSheetDates() {
        assertEquals(
            "Départ France du 19/11/2026 au 26/11/2026",
            DepartureGroup.buildDepartureName("FRANCE", "2026-11-19 00:00:00", "26/11/2026", isOpen = false)
        )
        assertEquals(
            "Départ France du 25/12/2026",
            DepartureGroup.buildDepartureName("FRANCE", "25/12/2026", "", isOpen = true)
        )
    }

    @Test
    fun sortForApp_pinsOpenFirstThenMostRecentDateDescending() {
        val oldClosed = DepartureGroup(id = "d1", originCountry = "FRANCE", startDate = "2026-11-19", endDate = "2026-11-26", status = "EN_TRANSIT")
        val newClosed = DepartureGroup(id = "d2", originCountry = "FRANCE", startDate = "2026-12-21", endDate = "2026-12-22", status = "EN_TRANSIT")
        val oldOpen = DepartureGroup(id = "d3", originCountry = "MAROC", startDate = "2026-12-01", endDate = "", status = "OUVERT")
        val newOpen = DepartureGroup(id = "d4", originCountry = "FRANCE", startDate = "2026-12-25", endDate = "", status = "OUVERT")

        val sorted = DepartureGroup.sortForApp(listOf(oldClosed, newClosed, oldOpen, newOpen))
        assertEquals(listOf("d4", "d3", "d2", "d1"), sorted.map { it.id })
    }

    @Test
    fun resolveEffectiveStatus_returnsLivreWhenClosedAndAllVouchersDelivered() {
        val closedDep = DepartureGroup(id = "c1", status = DepartureGroup.STATUS_IN_TRANSIT)
        val openDep = DepartureGroup(id = "o1", status = DepartureGroup.STATUS_OPEN)
        val vDelivered1 = com.example.data.model.Voucher(
            id = "v1", trackingNumber = "LT-1", date = "2026-12-20",
            senderName = "A", senderPhone = "0600000001",
            recipientName = "B", recipientDestination = "Casa", recipientPhone = "0600000002",
            status = "LIVRE"
        )
        val vDelivered2 = vDelivered1.copy(id = "v2", trackingNumber = "LT-2", status = "LIVRE")
        val vTransit = vDelivered1.copy(id = "v3", trackingNumber = "LT-3", status = "EN_TRANSIT")

        assertEquals(DepartureGroup.STATUS_DELIVERED, closedDep.resolveEffectiveStatus(listOf(vDelivered1, vDelivered2)))
        assertEquals(DepartureGroup.STATUS_IN_TRANSIT, closedDep.resolveEffectiveStatus(listOf(vDelivered1, vTransit)))
        assertEquals(DepartureGroup.STATUS_IN_TRANSIT, closedDep.resolveEffectiveStatus(emptyList()))
        assertEquals(DepartureGroup.STATUS_OPEN, openDep.resolveEffectiveStatus(listOf(vDelivered1)))
    }

    @Test
    fun userSession_isMarocOnlyAgency_scopesSofianeAndCasablancaUsers() {
        val sofiane = com.example.data.remote.UserSession(
            token = "t", expiresAt = 0L, userId = "USR-S", username = "sofiane",
            name = "Sofiane", role = "SUPER_USER", agencyCity = "Casablanca",
            canDelete = false, canValidate = true
        )
        val adminCasa = sofiane.copy(userId = "USR-A", username = "amine", name = "Amine", role = "ADMIN")
        val userCasa = sofiane.copy(userId = "USR-U", username = "karim", name = "Karim", role = "USER")
        val superFrance = sofiane.copy(userId = "USR-F", username = "brahim", name = "Brahim", role = "SUPER_USER", agencyCity = "Paris")

        assertTrue(sofiane.isMarocOnlyAgency)
        assertTrue(userCasa.isMarocOnlyAgency)
        assertFalse(adminCasa.isMarocOnlyAgency)
        assertFalse(superFrance.isMarocOnlyAgency)
    }

    @Test
    fun carrierPaymentRemaining_computesAndClampsAtZero() {
        val partial = DepartureGroup(
            id = "p1",
            carrierName = "Med Trans",
            carrierTotalEur = 850.0,
            carrierPaidEur = 300.0
        )
        assertTrue(partial.hasCarrierPaymentInfo)
        assertEquals(550.0, partial.carrierRemainingEur, 0.001)

        val overpaid = partial.copy(carrierPaidEur = 900.0)
        assertEquals(0.0, overpaid.carrierRemainingEur, 0.001)

        val empty = DepartureGroup(id = "e1")
        assertFalse(empty.hasCarrierPaymentInfo)
        assertEquals(0.0, empty.carrierRemainingEur, 0.001)
    }

    @Test
    fun distributeCarrierCost_splitsByWeightAndSkipsCancelled() {
        val base = com.example.data.model.Voucher(
            id = "v1", trackingNumber = "LT-1", date = "2026-12-20",
            senderName = "A", senderPhone = "0600000001",
            recipientName = "B", recipientDestination = "Casa", recipientPhone = "0600000002",
            status = "EN_ATTENTE", totalWeightKg = 10.0
        )
        val v2 = base.copy(id = "v2", trackingNumber = "LT-2", totalWeightKg = 20.0)
        val vCancelled = base.copy(id = "v3", trackingNumber = "LT-3", status = "ANNULE", totalWeightKg = 50.0)

        val byWeight = DepartureGroup.distributeCarrierCost(listOf(base, v2, vCancelled), 100.0)
        assertEquals(2, byWeight.size)
        assertFalse(byWeight.containsKey("v3"))
        assertEquals(33.33, byWeight["v1"] ?: 0.0, 0.001)
        assertEquals(66.67, byWeight["v2"] ?: 0.0, 0.001)
        assertEquals(100.0, byWeight.values.sum(), 0.001)

        val w0a = base.copy(id = "z1", totalWeightKg = 0.0)
        val w0b = base.copy(id = "z2", totalWeightKg = 0.0)
        val w0c = base.copy(id = "z3", totalWeightKg = 0.0)
        val evenly = DepartureGroup.distributeCarrierCost(listOf(w0a, w0b, w0c), 100.0)
        assertEquals(33.33, evenly["z1"] ?: 0.0, 0.001)
        assertEquals(33.33, evenly["z2"] ?: 0.0, 0.001)
        assertEquals(33.34, evenly["z3"] ?: 0.0, 0.001)
        assertEquals(100.0, evenly.values.sum(), 0.001)
    }

    @Test
    fun reconcileAssignments_placesAllVouchersWithinDepartureOpeningDates() {
        val depClosed = DepartureGroup(
            id = "d-fr-closed",
            originCountry = DepartureGroup.ORIGIN_FRANCE,
            startDate = "2026-12-01",
            endDate = "2026-12-10",
            status = DepartureGroup.STATUS_IN_TRANSIT
        )
        val depOpen = DepartureGroup(
            id = "d-fr-open",
            originCountry = DepartureGroup.ORIGIN_FRANCE,
            startDate = "2026-12-11",
            endDate = "",
            status = DepartureGroup.STATUS_OPEN
        )
        val depMaroc = DepartureGroup(
            id = "d-ma-open",
            originCountry = DepartureGroup.ORIGIN_MAROC,
            startDate = "2026-12-01",
            endDate = "",
            status = DepartureGroup.STATUS_OPEN
        )
        val vFrClosed = com.example.data.model.Voucher(
            id = "vf1", trackingNumber = "LT-FR-1", date = "2026-12-05",
            departureCity = "Paris", senderName = "A", senderPhone = "+33600000001",
            recipientName = "B", recipientDestination = "Casa", recipientPhone = "0600000002"
        )
        val vFrOpen = vFrClosed.copy(id = "vf2", trackingNumber = "LT-FR-2", date = "2026-12-15")
        val vMaOpen = vFrClosed.copy(
            id = "vm1", trackingNumber = "LT-MA-1", date = "2026-12-12",
            departureCity = "Casablanca", senderPhone = "0600000009", recipientDestination = "Lyon"
        )

        val changed = DepartureGroup.reconcileAssignments(
            departures = listOf(depClosed, depOpen, depMaroc),
            vouchers = listOf(vFrClosed, vFrOpen, vMaOpen)
        )
        assertEquals(3, changed.size)
        val byId = changed.associateBy { it.id }
        assertTrue(byId["d-fr-closed"]!!.parseTrackingNumbers().contains("LT-FR-1"))
        assertTrue(byId["d-fr-open"]!!.parseTrackingNumbers().contains("LT-FR-2"))
        assertTrue(byId["d-ma-open"]!!.parseTrackingNumbers().contains("LT-MA-1"))
        assertFalse(byId["d-fr-open"]!!.parseTrackingNumbers().contains("LT-FR-1"))
    }

    @Test
    fun deliveryGroupStringList_roundTripsPureKotlinWithoutAndroidJson() {
        val input = listOf("  LT-001 ", "LT-002", "LT-001", "A\"B\\C\nD", "Évry-2026", "")
        val encoded = com.example.data.model.DeliveryGroup.serializeStringList(input)
        assertEquals(
            listOf("LT-001", "LT-002", "A\"B\\C\nD", "Évry-2026"),
            com.example.data.model.DeliveryGroup.parseStringList(encoded)
        )
        assertEquals("[]", com.example.data.model.DeliveryGroup.serializeStringList(emptyList()))
        assertEquals(emptyList<String>(), com.example.data.model.DeliveryGroup.parseStringList("[]"))
        assertEquals(emptyList<String>(), com.example.data.model.DeliveryGroup.parseStringList(""))
        assertEquals(emptyList<String>(), com.example.data.model.DeliveryGroup.parseStringList("invalid"))
    }

    @Test
    fun applyStatsOverride_respectsFlagAndPreservesStatusCounters() {
        val computed = com.example.data.model.DepartureStats(
            voucherCount = 5,
            totalPackages = 12,
            totalWeightKg = 80.0,
            totalRevenueEur = 400.0,
            totalCollectedEur = 250.0,
            totalRemainingEur = 150.0,
            totalExternalCostEur = 100.0,
            netMarginEur = 300.0,
            deliveredCount = 2,
            inTransitCount = 3,
            pendingCount = 0,
            externalVouchersCount = 5
        )
        val autoDep = DepartureGroup(id = "a1", hasStatsOverride = false, overrideRevenueEur = 999.0)
        assertEquals(computed, autoDep.applyStatsOverride(computed))

        val manualDep = DepartureGroup(
            id = "m1",
            hasStatsOverride = true,
            overrideVoucherCount = 7,
            overrideTotalPackages = 15,
            overrideTotalWeightKg = 105.5,
            overrideRevenueEur = 520.0,
            overrideCollectedEur = 400.0,
            overrideRemainingEur = 120.0,
            overrideExternalCostEur = 140.0,
            overrideNetMarginEur = 380.0
        )
        val overridden = manualDep.applyStatsOverride(computed)
        assertEquals(7, overridden.voucherCount)
        assertEquals(15, overridden.totalPackages)
        assertEquals(105.5, overridden.totalWeightKg, 0.001)
        assertEquals(520.0, overridden.totalRevenueEur, 0.001)
        assertEquals(400.0, overridden.totalCollectedEur, 0.001)
        assertEquals(120.0, overridden.totalRemainingEur, 0.001)
        assertEquals(140.0, overridden.totalExternalCostEur, 0.001)
        assertEquals(380.0, overridden.netMarginEur, 0.001)
        assertEquals(2, overridden.deliveredCount)
        assertEquals(3, overridden.inTransitCount)
    }

    @Test
    fun resolveEffectiveStatus_supportsArrivedAndCancelledAndLocksClosed() {
        val arrived = DepartureGroup(id = "ar1", status = DepartureGroup.STATUS_ARRIVED)
        val cancelled = DepartureGroup(id = "cn1", status = DepartureGroup.STATUS_CANCELLED)
        val open = DepartureGroup(id = "op1", status = DepartureGroup.STATUS_OPEN)
        val vDelivered = com.example.data.model.Voucher(
            id = "vd1", trackingNumber = "LT-D1", date = "2026-12-20",
            senderName = "A", senderPhone = "0600000001",
            recipientName = "B", recipientDestination = "Casa", recipientPhone = "0600000002",
            status = "LIVRE"
        )
        val vTransit = vDelivered.copy(id = "vt1", trackingNumber = "LT-T1", status = "EN_TRANSIT")
        val vCancelled = vDelivered.copy(id = "vc1", trackingNumber = "LT-C1", status = "ANNULE")

        assertTrue(arrived.isLockedForNonAdmin)
        assertTrue(cancelled.isLockedForNonAdmin)
        assertFalse(open.isLockedForNonAdmin)

        assertEquals(DepartureGroup.STATUS_ARRIVED, arrived.resolveEffectiveStatus(listOf(vDelivered, vTransit)))
        assertEquals(DepartureGroup.STATUS_DELIVERED, arrived.resolveEffectiveStatus(listOf(vDelivered, vCancelled)))
        assertEquals(DepartureGroup.STATUS_CANCELLED, cancelled.resolveEffectiveStatus(listOf(vDelivered)))
        val delivered = DepartureGroup(id = "dl1", status = DepartureGroup.STATUS_DELIVERED)
        assertEquals(DepartureGroup.STATUS_DELIVERED, delivered.resolveEffectiveStatus(listOf(vTransit)))

        assertEquals(DepartureGroup.STATUS_ARRIVED, DepartureGroup.normalizeStatus("arrivé en agence"))
        assertEquals(DepartureGroup.STATUS_CANCELLED, DepartureGroup.normalizeStatus("annulé"))
        assertEquals("ARRIVÉ EN AGENCE", DepartureGroup.statusLabel(DepartureGroup.STATUS_ARRIVED))
        assertEquals("ANNULÉ", DepartureGroup.statusLabel(DepartureGroup.STATUS_CANCELLED))
    }
}

