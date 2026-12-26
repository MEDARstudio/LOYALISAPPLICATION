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
}
