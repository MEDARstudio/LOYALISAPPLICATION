package com.example

import com.example.data.model.Voucher
import org.junit.Assert.assertEquals
import org.junit.Test

class OriginCountryFilterTest {

    @Test
    fun detectsKnownFrenchDepartureCities() {
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.resolveOriginCountry("Paris"))
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.resolveOriginCountry("paris 13e"))
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.resolveOriginCountry("Saint-Denis"))
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.resolveOriginCountry("Aix-en-Provence"))
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.resolveOriginCountry("Orléans"))
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.resolveOriginCountry("Marseille", destinationCity = "Casablanca"))
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.resolveOriginCountry("Lyon", senderPhone = "+212 612345678"))
    }

    @Test
    fun detectsKnownMoroccanDepartureCities() {
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.resolveOriginCountry("Casablanca"))
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.resolveOriginCountry("Agadir", destinationCity = "Paris"))
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.resolveOriginCountry("Fès"))
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.resolveOriginCountry("Béni Mellal"))
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.resolveOriginCountry("El Jadida"))
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.resolveOriginCountry("Laâyoune"))
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.resolveOriginCountry("Rabat", senderPhone = "+33 612345678"))
    }

    @Test
    fun usesExplicitTagsAndPhoneFallbackForCustomTowns() {
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.resolveOriginCountry("Petit-Village (FR)"))
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.resolveOriginCountry("Douar Test (MA)"))
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.resolveOriginCountry("Village Inconnu", senderPhone = "+33 6 11 22 33 44"))
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.resolveOriginCountry("Village Inconnu", senderPhone = "+212 6 11 22 33 44"))
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.resolveOriginCountry("Village Inconnu", senderAddress = "12 rue Pasteur, France"))
    }

    @Test
    fun tagsOnlyUnrecognizedCitiesOnSave() {
        assertEquals("Paris", Voucher.tagCityWithOriginIfUnknown("Paris", Voucher.ORIGIN_FRANCE))
        assertEquals("Casablanca", Voucher.tagCityWithOriginIfUnknown("Casablanca", Voucher.ORIGIN_MAROC))
        assertEquals("Saint-Quentin (FR)", Voucher.tagCityWithOriginIfUnknown("Saint-Quentin", Voucher.ORIGIN_FRANCE))
        assertEquals("Souk El Arbaa (MA)", Voucher.tagCityWithOriginIfUnknown("Souk El Arbaa", Voucher.ORIGIN_MAROC))
    }

    @Test
    fun normalizesOriginFilterValues() {
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.normalizeOriginFilter("fr"))
        assertEquals(Voucher.ORIGIN_FRANCE, Voucher.normalizeOriginFilter("FRANCE"))
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.normalizeOriginFilter("ma"))
        assertEquals(Voucher.ORIGIN_MAROC, Voucher.normalizeOriginFilter("MAROC"))
        assertEquals(Voucher.ORIGIN_ALL, Voucher.normalizeOriginFilter("unknown"))
        assertEquals(Voucher.ORIGIN_ALL, Voucher.normalizeOriginFilter(null))
    }
}
