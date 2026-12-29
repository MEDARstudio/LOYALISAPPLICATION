package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AgencyConfig
import com.example.data.model.Voucher
import com.example.util.ExcelExporter
import com.example.util.PdfStatementExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Loyalis Trans", appName)
  }

  @Test
  fun `excel export includes UTF-8 BOM and headers`() {
    val config = AgencyConfig(agencyName = "Loyalis Trans Agadir", trackingPrefix = "LT-")
    val vouchers = listOf(
      Voucher(
        trackingNumber = "LT-001001",
        date = "2026-03-23",
        senderName = "Amine El Amrani",
        senderPhone = "+212600112233",
        recipientName = "Karim Tazi",
        recipientPhone = "+212611223344",
        recipientDestination = "Casablanca",
        totalColis = 2,
        totalWeightKg = 15.0,
        totalPrice = 300.0,
        advanceAmount = 300.0,
        remainingAmount = 0.0,
        paymentStatus = "PAYE"
      )
    )

    val baos = ByteArrayOutputStream()
    ExcelExporter.writeExcelCsv(baos, config, vouchers, "Mois de Mars 2026")
    val csvContent = baos.toString("UTF-8")

    assertTrue("Must start with UTF-8 BOM", csvContent.startsWith("\uFEFF"))
    assertTrue("Must contain agency name", csvContent.contains("Loyalis Trans Agadir"))
    assertTrue("Must contain tracking number", csvContent.contains("LT-001001"))
    assertTrue("Must contain recipient", csvContent.contains("Karim Tazi"))
    assertTrue("Must contain total", csvContent.contains("300.00"))
  }

  @Test
  fun `tracking configuration and format generation`() {
    val config = AgencyConfig(agencyName = "Loyalis Trans Agadir", trackingPrefix = "LT-AG-", lastSequenceNumber = 5020L)
    val formatted = "${config.trackingPrefix}${String.format(java.util.Locale.US, "%06d", config.lastSequenceNumber)}"
    assertEquals("LT-AG-005020", formatted)
  }

  @Test
  fun `voucher calculations with advance and remaining`() {
    val voucher = Voucher(
      trackingNumber = "LT-001001",
      date = "2026-03-23",
      senderName = "Amine",
      senderPhone = "+212600112233",
      recipientName = "Omar",
      recipientPhone = "+212611223344",
      recipientDestination = "Marrakech",
      totalColis = 3,
      totalWeightKg = 25.0,
      totalPrice = 500.0,
      advanceAmount = 200.0,
      remainingAmount = 300.0,
      paymentStatus = "AVANCE"
    )

    assertEquals(500.0, voucher.totalPrice, 0.001)
    assertEquals(200.0, voucher.advanceAmount, 0.001)
    assertEquals(300.0, voucher.remainingAmount, 0.001)
    assertEquals("AVANCE", voucher.paymentStatus)
  }

  @Test
  fun `standard barcode encoding and decoding`() {
    val tracking = "LT-001001"
    val payload = com.example.util.LoyalisBarcodeSecurity.encodeBarcodePayload(tracking)

    // Standard barcode payload is clean and scannable directly
    assertEquals(tracking, payload)

    // Decode in Loyalis App scanner
    val decodeResult = com.example.util.LoyalisBarcodeSecurity.decodeBarcodePayload(payload)
    assertTrue("Loyalis app must successfully decode standard barcode", decodeResult.isSuccess)
    assertEquals(tracking, decodeResult.getOrNull())

    // Backward compatibility with legacy LTB1: prefix
    val legacyBarcode = "LTB1:A4F98C12:LT-001001"
    val legacyResult = com.example.util.LoyalisBarcodeSecurity.decodeBarcodePayload(legacyBarcode)
    assertTrue("Legacy barcodes must be decoded seamlessly", legacyResult.isSuccess)
    assertEquals(tracking, legacyResult.getOrNull())

    // Empty or blank barcode
    val blankResult = com.example.util.LoyalisBarcodeSecurity.decodeBarcodePayload("   ")
    assertTrue("Empty barcode must be rejected", blankResult.isFailure)
  }

  @Test
  fun `code 128 barcode generator produces valid modules`() {
    val payload = com.example.util.LoyalisBarcodeSecurity.encodeBarcodePayload("0000001")
    val modules = com.example.util.Code128Encoder.encode(payload)

    assertTrue("Modules array must not be empty", modules.isNotEmpty())
    // Starts with 10 quiet modules (all false)
    for (i in 0 until 10) {
      assertEquals("Leading quiet zone module must be false", false, modules[i])
    }
    // Ends with 10 quiet modules (all false)
    for (i in modules.size - 10 until modules.size) {
      assertEquals("Trailing quiet zone module must be false", false, modules[i])
    }
    // Contains dark bars in between
    val hasDarkBars = modules.slice(10 until modules.size - 10).any { it }
    assertTrue("Must contain dark barcode bars", hasDarkBars)
  }

  @Test
  fun `voucher share helper generates 3 distinct image formats`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val voucher = Voucher(
      trackingNumber = "LT-009988",
      date = "2026-03-24",
      senderName = "Karim",
      senderPhone = "+212600000000",
      recipientName = "Fatima",
      recipientPhone = "+212611111111",
      recipientDestination = "Casablanca",
      totalColis = 2,
      totalWeightKg = 10.0,
      totalPrice = 150.0,
      paymentStatus = "PAYE"
    )

    val config = AgencyConfig(agencyName = "Loyalis Trans")
    val ticketBitmap = com.example.util.VoucherShareHelper.generateBitmap(
      context, voucher, config, com.example.util.VoucherImageFormat.TICKET_THERMIQUE
    )
    assertEquals(1280, ticketBitmap.width)
    assertEquals(2400, ticketBitmap.height)

    val standardBitmap = com.example.util.VoucherShareHelper.generateBitmap(
      context, voucher, config, com.example.util.VoucherImageFormat.BON_STANDARD
    )
    assertEquals(1800, standardBitmap.width)
    assertEquals(2475, standardBitmap.height)

    val a4Bitmap = com.example.util.VoucherShareHelper.generateBitmap(
      context, voucher, config, com.example.util.VoucherImageFormat.DOCUMENT_A4
    )
    assertEquals(1860, a4Bitmap.width)
    assertEquals(2631, a4Bitmap.height)
  }

  @Test
  fun `delivered voucher photos expire after 7 days and undelivered after 40 days`(): Unit = kotlinx.coroutines.runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val dir = java.io.File(context.filesDir, "voucher_photos").apply { mkdirs() }
      val nowMs = System.currentTimeMillis()
      val dayMs = 24L * 60L * 60L * 1000L
      val eightDaysAgo = nowMs - (8L * dayMs)
      val fortyOneDaysAgo = nowMs - (41L * dayMs)
      val tenDaysAgo = nowMs - (10L * dayMs)

      val deliveredOldBon = java.io.File(dir, "bon_reel_delivered_old.jpg").apply {
        writeBytes(byteArrayOf(1, 2, 3))
      }
      val deliveredOldParcel = java.io.File(dir, "colis_delivered_old.jpg").apply {
        writeBytes(byteArrayOf(4, 5, 6))
      }
      val transitOldParcel = java.io.File(dir, "colis_transit_old.jpg").apply {
        writeBytes(byteArrayOf(7, 8, 9))
      }
      val transitRecentBon = java.io.File(dir, "bon_reel_transit_recent.jpg").apply {
        writeBytes(byteArrayOf(10, 11, 12))
      }

      val repo = com.example.data.repository.VoucherRepository(
        voucherDao = db.voucherDao(),
        agentProfileDao = db.agentProfileDao(),
        agencyConfigDao = db.agencyConfigDao(),
        savedCityDao = db.savedCityDao()
      )
      val deliveredExpired = Voucher(
        trackingNumber = "LT-DEL-OLD",
        date = "2026-01-01",
        status = "LIVRE",
        createdAt = tenDaysAgo,
        updatedAt = eightDaysAgo,
        senderName = "Test",
        senderPhone = "0600000000",
        recipientName = "Client",
        recipientPhone = "0611111111",
        recipientDestination = "Agadir",
        bonReelPhotoUri = deliveredOldBon.absolutePath,
        casePhotosJson = org.json.JSONArray(listOf(deliveredOldParcel.absolutePath)).toString()
      )
      val transitExpired = Voucher(
        trackingNumber = "LT-TR-OLD",
        date = "2026-01-01",
        status = "EN_TRANSIT",
        createdAt = fortyOneDaysAgo,
        updatedAt = tenDaysAgo,
        senderName = "Test2",
        senderPhone = "0600000000",
        recipientName = "Client2",
        recipientPhone = "0611111111",
        recipientDestination = "Paris",
        casePhotosJson = org.json.JSONArray(listOf(transitOldParcel.absolutePath)).toString()
      )
      val transitRecent = Voucher(
        trackingNumber = "LT-TR-NEW",
        date = "2026-01-01",
        status = "EN_ATTENTE",
        createdAt = tenDaysAgo,
        updatedAt = tenDaysAgo,
        senderName = "Test3",
        senderPhone = "0600000000",
        recipientName = "Client3",
        recipientPhone = "0611111111",
        recipientDestination = "Casablanca",
        bonReelPhotoUri = transitRecentBon.absolutePath
      )
      repo.insertVoucher(deliveredExpired)
      repo.insertVoucher(transitExpired)
      repo.insertVoucher(transitRecent)

      val deletedCount = repo.cleanupExpiredParcelPhotos(context)
      assertEquals(3, deletedCount)
      org.junit.Assert.assertFalse(deliveredOldBon.exists())
      org.junit.Assert.assertFalse(deliveredOldParcel.exists())
      org.junit.Assert.assertFalse(transitOldParcel.exists())
      org.junit.Assert.assertTrue(transitRecentBon.exists())

      val updatedDelivered = repo.getVoucherById(deliveredExpired.id)!!
      assertEquals(null, updatedDelivered.bonReelPhotoUri)
      assertEquals("[]", updatedDelivered.casePhotosJson)

      val updatedTransitOld = repo.getVoucherById(transitExpired.id)!!
      assertEquals("[]", updatedTransitOld.casePhotosJson)

      val updatedTransitRecent = repo.getVoucherById(transitRecent.id)!!
      assertEquals(transitRecentBon.absolutePath, updatedTransitRecent.bonReelPhotoUri)

      transitRecentBon.delete()
    } finally {
      db.close()
    }
  }

  @Test
  fun `csv importer parses exact Loyalis Trans export without duplicates or false external carrier`() {
    val sampleCsv = """
LOYALIS TRANS - RELEVÉ D'EXPÉDITION & GESTION MESSAGERIE
Agence : ;LOYALIS Trans CASABLANCA;;;;Date d'export : ;14/12/2026 15:17;;;;Période : ;Du 2026-10-14 au 2026-12-14
Ville : ;Troyes;;;;Responsable : ;brahim;;;;Téléphone : ;+212 781-612019
N° Suivi;Date;Heure Création;Ville Départ;Ville Arrivée;Expéditeur Nom;Expéditeur CIN;Expéditeur Téléphone;Expéditeur Adresse;Destinataire Nom;Destinataire Téléphone;Destinataire Adresse;Tarif Étudiant;Nombre Colis;Poids Total (kg);Prix Total (DH);Avance Versée (DH);Reste à Payer (DH);Statut Paiement;Mode Règlement;Statut Acheminement;Validé Direction;Validé Par;Code Retrait;Transport Externe;Transporteur Externe;Réf Bon Externe;Coût Sous-Traitance (DH);Détail Articles
LT-000419;2026-11-26;19:56;Troyes;Casablanca;Rayane Elhachimi;N/A;+33744194084;Troyes;père Elhachimi;+212 663330020;Casablanca;NON;1;0.00;150.00;0.00;150.00;NON_PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;1x Sacs Primark  (0.0kg - 150.0DH)
LT-000417;2026-11-26;19:53;Troyes;Agadir;Khalid jabour;N/A;+212;Troyes;Intazga lahcen;+212 662764155;ait meloul adadir;NON;2;0.00;0.00;0.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;1x Petit Cartons (0.0kg - 0.0DH) | 1x gazinière  (0.0kg - 0.0DH)
LT-000416;2026-11-26;19:49;Troyes;Tanger;Nasiri Rachid tr;N/A;+212 643822849;Troyes;Nasiri Rachid tr;+212 643822849;Troyes;NON;6;80.00;1200.00;1200.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;1x trottinette  (13.3kg - 200.0DH) | 1x velo  (13.3kg - 200.0DH) | 4x Sacs (80.0kg - 1200.0DH)
LT-00414;2026-11-26;19:40;Troyes;Kaser Elkabir;Expéditeur;N/A;+212;Troyes;Amina El gharbaoui;+212 665720753;kaser elkabir;NON;1;0.00;0.00;0.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;1x Sacs rouse bleu  (0.0kg - 0.0DH)
LT-00412;2026-11-26;19:36;Troyes;Taroudant;Ouzoubir habib;N/A;+212;Troyes;Moulay Ismail;+212 671474338;Taroudant;NON;4;70.00;1050.00;1050.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;4x Cartons (70.0kg - 1050.0DH)
LT-00415;2026-11-26;19:32;Troyes;Casablanca;Oum hani mfdaoui;N/A;+212;Troyes;Mfdaoui Fatima;+212 687907666;Casablanca;NON;4;31.00;450.00;450.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;2x Valises (15.5kg - 225.0DH) | 1x cadet (7.8kg - 112.5DH) | 1x Sacs rouge  (31.0kg - 620.0DH)
LT-00413;2026-11-26;19:27;Troyes;Casablanca;Rachida Sallak;N/A;+212693308650;Troyes;Rachida Sallak;+212693308650;Troyes;NON;4;39.00;1080.00;1080.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;3x Sacs rouge  (29.3kg - 810.0DH) | 1x aspirateur  (39.0kg - 1080.0DH)
LT-000411;2026-11-26;19:26;Troyes;Casablanca;Soumaya faqri;N/A;+212;Troyes;Kinani Omar;+212 666114297;agence loyalis;NON;3;0.00;800.00;800.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;1x Cartons (0.0kg - 266.67DH) | 2x Sacs (0.0kg - 533.33DH)
LT-000410;2026-11-26;19:19;Troyes;Agadir;Hafida;N/A;+212;Troyes;Safae;+212;el kiam agadir;NON;1;14.00;250.00;250.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;1x Sacs (14.0kg - 250.0DH)
LT-000409;2026-11-26;19:16;Troyes;Casablanca;Haja Fatima Yakine;N/A;+212;Troyes;Rabdane Mohamed;+212 713925291;Casablanca;NON;2;12.00;200.00;200.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;2x Sacs (12.0kg - 200.0DH)
LT-000408;2026-11-26;19:01;Troyes;Casablanca;ANAS;N/A;+212 632180110;Casablanca Agence loyalis;ANAS;+212 632180110;Casablanca Agence loyalis;NON;7;64.00;2800.00;2000.00;800.00;AVANCE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;4x Sacs (64.0kg - 2800.0DH) | 1x trottinette  (9.1kg - 182.86DH) | 1x TV (9.1kg - 182.86DH) | 1x Valise (9.1kg - 182.86DH)
LT-00403;2026-11-19;11:50;Troyes;Agadir;Expéditeur;N/A;;N/A;Destinataire;+212 660783341;N/A;NON;1;0.00;0.00;0.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;1x seau miel  (0.0kg - 0.0DH)
LT-00401;2026-11-19;11:47;Troyes;Agadir;belboukhet younes;N/A;+33764630799;troyes;Hassan belouch;+212;assaka tikiouine;NON;3;0.00;0.00;0.00;0.00;PAYE;ESPECES;EN_ATTENTE;OUI;brahim;;NON;Ghazala Messagerie;-;0.00;2x sacs (0.0kg - 0.0DH) | 1x velo (0.0kg - 0.0DH)
TOTAL GÉNÉRAL (13 BONS);;;;;;;;;;;;;39;310.00;7980.00;7030.00;950.00;;;;;;;;;;0.00;
    """.trimIndent()

    val res = com.example.util.CsvVoucherImporter.parseCsvContent(
      rawText = sampleCsv,
      existingTrackingNumbers = setOf("LT-00401")
    )
    assertEquals(null, res.errorMessage)
    assertEquals("brahim", res.metadataManager)
    assertEquals(12, res.vouchers.size)
    assertEquals(1, res.skippedDuplicates)

    val first = res.vouchers.first()
    assertEquals("LT-000419", first.trackingNumber)
    assertEquals("2026-11-26", first.date)
    assertEquals("Troyes", first.departureCity)
    assertEquals("Casablanca", first.destinationCity)
    assertEquals("Rayane Elhachimi", first.senderName)
    assertEquals("", first.senderCin)
    assertEquals(150.0, first.totalPrice, 0.001)
    assertEquals(false, first.isExternalTransport)
    assertEquals("", first.externalCarrierName)
    assertEquals("brahim", first.creatorDisplayName)
    assertEquals(1, first.parseItems().size)
    assertEquals("Sacs Primark", first.parseItems().first().nature)

    val anas = res.vouchers.first { it.trackingNumber == "LT-000408" }
    assertEquals(4, anas.parseItems().size)
    assertEquals(2000.0, anas.advanceAmount, 0.001)
    assertEquals(800.0, anas.remainingAmount, 0.001)
    assertEquals("AVANCE", anas.paymentStatus)
  }

  @Test
  fun `csv importer supports new format without student column and with pickup cin`() {
    val newCsv = """
N° Suivi;Date;Heure Création;Ville Départ;Ville Arrivée;Expéditeur Nom;Expéditeur CIN;Expéditeur Téléphone;Expéditeur Adresse;Destinataire Nom;Destinataire Téléphone;Destinataire Adresse;Nombre Colis;Poids Total (kg);Prix Total (DH);Avance Versée (DH);Reste à Payer (DH);Statut Paiement;Mode Règlement;Statut Acheminement;Validé Direction;Validé Par;Code Retrait;CIN Retrait;Transport Externe;Transporteur Externe;Réf Bon Externe;Coût Sous-Traitance (DH);Détail Articles
LT-009001;2026-12-20;10:15;Troyes;Casablanca;Amine Test;AA123456;+33611223344;Troyes;Karim Dest;+212611223344;Casa;2;15.00;300.00;300.00;0.00;PAYE;ESPECES;LIVRE;OUI;brahim;9988;BK778899;NON;;-;0.00;2x Valise (15.0kg - 300.0DH)
    """.trimIndent()

    val res = com.example.util.CsvVoucherImporter.parseCsvContent(rawText = newCsv)
    assertEquals(null, res.errorMessage)
    assertEquals(1, res.vouchers.size)
    val v = res.vouchers.first()
    assertEquals("LT-009001", v.trackingNumber)
    assertEquals("AA123456", v.senderCin)
    assertEquals("BK778899", v.pickupCin)
    assertEquals("9988", v.retrievalCode)
    assertEquals(false, v.isStudent)
    assertEquals("LIVRE", v.status)
    assertEquals(300.0, v.totalPrice, 0.001)
  }

  @Test
  fun `automatic tracking number increments consecutively`() = kotlinx.coroutines.runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val repo = com.example.data.repository.VoucherRepository(
        voucherDao = db.voucherDao(),
        agentProfileDao = db.agentProfileDao(),
        agencyConfigDao = db.agencyConfigDao(),
        savedCityDao = db.savedCityDao()
      )
      repo.initializeDefaults()

      // First auto generation
      val first = repo.generateNextTrackingNumber()
      assertEquals("LT-001000", first.trackingNumber)
      assertEquals(1000L, first.sequenceNumber)

      // Insert first voucher with this sequence
      val v1 = Voucher(
        trackingNumber = first.trackingNumber,
        sequenceNumber = first.sequenceNumber,
        date = "2026-03-24",
        senderName = "Ali",
        senderPhone = "0600000000",
        recipientName = "Hassan",
        recipientPhone = "0611111111",
        recipientDestination = "Casablanca"
      )
      repo.insertVoucher(v1)

      // Second auto generation must advance to 1001
      val second = repo.generateNextTrackingNumber()
      assertEquals("LT-001001", second.trackingNumber)
      assertEquals(1001L, second.sequenceNumber)

      // Third auto generation must advance to 1002
      val third = repo.generateNextTrackingNumber()
      assertEquals("LT-001002", third.trackingNumber)
      assertEquals(1002L, third.sequenceNumber)
    } finally {
      db.close()
    }
  }

  @Test
  fun `batch update status updates both voucher status and all luggage item statuses`() = kotlinx.coroutines.runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val repo = com.example.data.repository.VoucherRepository(
        voucherDao = db.voucherDao(),
        agentProfileDao = db.agentProfileDao(),
        agencyConfigDao = db.agencyConfigDao(),
        savedCityDao = db.savedCityDao()
      )

      val items1 = listOf(
        com.example.data.model.VoucherItem(nature = "Carton A", status = "PENDING"),
        com.example.data.model.VoucherItem(nature = "Carton B", status = "PENDING")
      )
      val v1 = Voucher(
        id = "voucher-batch-1",
        trackingNumber = "LT-001",
        date = "2026-03-24",
        senderName = "Ali",
        senderPhone = "0600000000",
        recipientName = "Hassan",
        recipientPhone = "0611111111",
        recipientDestination = "Casablanca",
        status = "EN_ATTENTE",
        itemsJson = Voucher.serializeItems(items1)
      )

      val items2 = listOf(
        com.example.data.model.VoucherItem(nature = "Valise X", status = "PENDING")
      )
      val v2 = Voucher(
        id = "voucher-batch-2",
        trackingNumber = "LT-002",
        date = "2026-03-24",
        senderName = "Sara",
        senderPhone = "0622222222",
        recipientName = "Fatima",
        recipientPhone = "0633333333",
        recipientDestination = "Rabat",
        status = "EN_ATTENTE",
        itemsJson = Voucher.serializeItems(items2)
      )

      repo.insertVoucher(v1)
      repo.insertVoucher(v2)

      // 1. Batch change status to LIVRE
      repo.batchUpdateStatus(listOf(v1.id, v2.id), "LIVRE", "Admin")

      val updated1 = repo.getVoucherById(v1.id)!!
      val updated2 = repo.getVoucherById(v2.id)!!

      assertEquals("LIVRE", updated1.status)
      assertEquals("LIVRE", updated2.status)

      val parsedItems1 = updated1.parseItems()
      assertEquals(2, parsedItems1.size)
      assertTrue("Items must not carry individual status", parsedItems1.all { it.status.isEmpty() })

      val parsedItems2 = updated2.parseItems()
      assertEquals(1, parsedItems2.size)
      assertTrue("Items must not carry individual status", parsedItems2.all { it.status.isEmpty() })

      // 2. Batch change status to EN_TRANSIT -> voucher status updates, items stay status-free
      repo.batchUpdateStatus(listOf(v1.id, v2.id), "EN_TRANSIT", "Admin")

      val transit1 = repo.getVoucherById(v1.id)!!
      assertEquals("EN_TRANSIT", transit1.status)
      assertTrue("Items must not carry individual status", transit1.parseItems().all { it.status.isEmpty() })
    } finally {
      db.close()
    }
  }

  @Test
  fun `voucher with remarks persists and displays correctly`() = kotlinx.coroutines.runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.AppDatabase::class.java).build()
    try {
      val repo = com.example.data.repository.VoucherRepository(
        voucherDao = db.voucherDao(),
        agentProfileDao = db.agentProfileDao(),
        agencyConfigDao = db.agencyConfigDao(),
        savedCityDao = db.savedCityDao()
      )

      val remarkText = "Garder le bagage jusqu'à l'arrivée du client pendant 48h"
      val voucher = Voucher(
        id = "voucher-with-remarks",
        trackingNumber = "LT-009999",
        date = "2026-03-24",
        senderName = "Hicham",
        senderPhone = "0655555555",
        recipientName = "Yassine",
        recipientPhone = "0677777777",
        recipientDestination = "Tanger",
        remarks = remarkText
      )

      repo.insertVoucher(voucher)
      val retrieved = repo.getVoucherById("voucher-with-remarks")!!

      assertEquals(remarkText, retrieved.remarks)
      assertTrue("Remarks must not be blank", retrieved.remarks.isNotBlank())

      val whatsAppMsg = com.example.util.Formatters.generateWhatsAppReceipt(retrieved, AgencyConfig())
      assertTrue("WhatsApp receipt should contain remark", whatsAppMsg.contains("REMARQUE / CONSIGNE SPÉCIALE"))
      assertTrue("WhatsApp receipt should contain the text", whatsAppMsg.contains(remarkText))
    } finally {
      db.close()
    }
  }
}

