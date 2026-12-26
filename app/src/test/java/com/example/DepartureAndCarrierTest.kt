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
}
