package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.DeliveryGroup
import com.example.data.model.DepartureGroup
import com.example.data.model.DepartureStats
import com.example.data.model.Voucher
import com.example.data.remote.AppUpdateManager
import com.example.data.remote.RemoteUpdateManifest
import com.example.data.remote.SessionManager
import com.example.data.remote.UserSession
import com.example.util.CsvVoucherImporter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuditFixesV321Test {

    private fun testVoucher(
        id: String,
        trackingNumber: String,
        status: String = "EN_ATTENTE",
        totalColis: Int = 1,
        totalWeightKg: Double = 5.0,
        totalPrice: Double = 0.0,
        advanceAmount: Double = 0.0,
        remainingAmount: Double = 0.0,
        paymentStatus: String = "NON_PAYE",
        externalCost: Double = 0.0,
        isExternalTransport: Boolean = externalCost > 0.0
    ) = Voucher(
        id = id,
        trackingNumber = trackingNumber,
        date = "2026-12-20",
        senderName = "Sender",
        senderPhone = "0600000001",
        recipientName = "Recipient",
        recipientDestination = "Casablanca",
        recipientPhone = "0600000002",
        status = status,
        totalColis = totalColis,
        totalWeightKg = totalWeightKg,
        totalPrice = totalPrice,
        advanceAmount = advanceAmount,
        remainingAmount = remainingAmount,
        paymentStatus = paymentStatus,
        externalCost = externalCost,
        isExternalTransport = isExternalTransport
    )

    @Test
    fun roundCurrencyGuardsNonFiniteValues() {
        assertEquals(0.0, Voucher.roundCurrency(Double.NaN), 0.0001)
        assertEquals(0.0, Voucher.roundCurrency(Double.POSITIVE_INFINITY), 0.0001)
        assertEquals(0.0, Voucher.roundCurrency(Double.NEGATIVE_INFINITY), 0.0001)
        assertEquals(123.46, Voucher.roundCurrency(123.456), 0.0001)
    }

    @Test
    fun departureNormalizeStatusHandlesAccentsAndSynonyms() {
        assertEquals(DepartureGroup.STATUS_IN_TRANSIT, DepartureGroup.normalizeStatus("chargé"))
        assertEquals(DepartureGroup.STATUS_IN_TRANSIT, DepartureGroup.normalizeStatus("Chargé"))
        assertEquals(DepartureGroup.STATUS_IN_TRANSIT, DepartureGroup.normalizeStatus("loaded"))
        assertEquals(DepartureGroup.STATUS_IN_TRANSIT, DepartureGroup.normalizeStatus("en route"))
        assertEquals(DepartureGroup.STATUS_DELIVERED, DepartureGroup.normalizeStatus("livré"))
        assertEquals(DepartureGroup.STATUS_DELIVERED, DepartureGroup.normalizeStatus("Livrée"))
        assertEquals(DepartureGroup.STATUS_ARRIVED, DepartureGroup.normalizeStatus("arrivé"))
        assertEquals(DepartureGroup.STATUS_ARRIVED, DepartureGroup.normalizeStatus("Arrivé en agence"))
        assertEquals(DepartureGroup.STATUS_CANCELLED, DepartureGroup.normalizeStatus("annulé"))
    }

    @Test
    fun departureStatsExcludesCancelledVouchers() {
        val active = testVoucher(
            id = "v1",
            trackingNumber = "LT-1001",
            status = "LIVRE",
            totalColis = 2,
            totalWeightKg = 10.0,
            totalPrice = 100.0,
            advanceAmount = 100.0,
            remainingAmount = 0.0,
            paymentStatus = "PAYE",
            externalCost = 20.0
        )
        val cancelled = testVoucher(
            id = "v2",
            trackingNumber = "LT-1002",
            status = "ANNULE",
            totalColis = 5,
            totalWeightKg = 50.0,
            totalPrice = 500.0,
            advanceAmount = 0.0,
            remainingAmount = 500.0,
            paymentStatus = "NON_PAYE",
            externalCost = 90.0
        )
        val stats = DepartureStats.compute(listOf(active, cancelled))
        assertEquals(1, stats.voucherCount)
        assertEquals(2, stats.totalPackages)
        assertEquals(10.0, stats.totalWeightKg, 0.001)
        assertEquals(100.0, stats.totalRevenueEur, 0.001)
        assertEquals(100.0, stats.totalCollectedEur, 0.001)
        assertEquals(0.0, stats.totalRemainingEur, 0.001)
        assertEquals(20.0, stats.totalExternalCostEur, 0.001)
        assertEquals(80.0, stats.netMarginEur, 0.001)
    }

    @Test
    fun deliveryGroupSortMovesAccentedDeliveredToBottom() {
        val pending = testVoucher(id = "v1", trackingNumber = "LT-1", status = "EN_TRANSIT")
        val delivered = testVoucher(id = "v2", trackingNumber = "LT-2", status = "Livré")
        val waiting = testVoucher(id = "v3", trackingNumber = "LT-3", status = "EN_ATTENTE")
        val sorted = DeliveryGroup.sortVouchersForDelivery(listOf(delivered, pending, waiting))
        assertEquals("v2", sorted.last().id)
    }

    @Test
    fun sessionManagerBackupPreservesSuperUserRoleAndFlags() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = SessionManager(context)
        val superUser = UserSession(
            token = "tok_super",
            expiresAt = System.currentTimeMillis() + 60_000L,
            userId = "u_super_1",
            username = "sofiane",
            name = "Sofiane",
            role = UserSession.ROLE_SUPER_USER,
            agencyCity = "Casablanca",
            canDelete = false,
            canValidate = true,
            pinVersion = 4,
            canCreateGroup = true
        )
        manager.saveUserAccountBackup(superUser)
        val restored = manager.getSavedUserAccountBackup()
        assertNotNull(restored)
        assertEquals(UserSession.ROLE_SUPER_USER, restored!!.role)
        assertTrue(restored.canCreateGroup)
        assertEquals(4, restored.pinVersion)

        manager.clearUserAccountBackup()
        assertEquals(null, manager.getSavedUserAccountBackup())
    }

    @Test
    fun appUpdateManagerRejectsMissingOrInvalidSha256() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = AppUpdateManager(context)
        val manifest = RemoteUpdateManifest(
            enabled = true,
            channel = "stable",
            applicationId = "com.aistudio.loyalistrans.arrntg",
            latestVersionCode = 99,
            latestVersionName = "9.9.9",
            minSdk = 24,
            forceUpdate = false,
            publishedAt = "2027-01-01T00:00:00Z",
            downloadUrl = "https://github.com/MEDARstudio/LOYALISAPPLICATION/releases/download/v9.9.9/app.apk",
            releasePageUrl = "https://github.com/MEDARstudio/LOYALISAPPLICATION/releases/tag/v9.9.9",
            sha256 = "not-a-valid-sha256",
            message = "Test"
        )
        val result = manager.downloadAndVerifyApk(manifest) {}
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
    }

    @Test
    fun csvImporterParsesEuropeanThousandsReconcilesPayeAndNormalizesStatus() {
        val csv = """
            Date;N° Suivi;Expéditeur;Destinataire;Ville;Prix Total;Avance;Reste;Statut Paiement;Statut Acheminement
            20/12/2026;LT-9901;Karim;Nadia;Casablanca;1.200,50 €;0;1200,50;PAYÉ;Livré
        """.trimIndent()
        val parsed = CsvVoucherImporter.parseCsvContent(csv)
        assertEquals(1, parsed.vouchers.size)
        val v = parsed.vouchers.first()
        assertEquals("2026-12-20", v.date)
        assertEquals(1200.50, v.totalPrice, 0.001)
        assertEquals("PAYE", v.paymentStatus)
        assertTrue(v.isPaid)
        assertEquals(0.0, v.remainingAmount, 0.001)
        assertEquals("LIVRE", v.status)
        assertFalse(v.status.contains("é"))
    }
}
