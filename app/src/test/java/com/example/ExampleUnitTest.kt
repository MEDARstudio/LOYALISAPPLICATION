package com.example

import com.example.data.model.DeliveryGroup
import com.example.data.model.DepartureGroup
import com.example.data.model.Voucher
import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun normalizeTrackingNumber_standardizesAllVouchersToSixDigits() {
    assertEquals("000120", Voucher.normalizeTrackingNumber("120"))
    assertEquals("000001", Voucher.normalizeTrackingNumber("1"))
    assertEquals("000120", Voucher.normalizeTrackingNumber("00120"))
    assertEquals("000120", Voucher.normalizeTrackingNumber("000120"))
    assertEquals("000120", Voucher.normalizeTrackingNumber("0000120"))
    assertEquals("000120", Voucher.normalizeTrackingNumber("'120"))
    assertEquals("000120", Voucher.normalizeTrackingNumber("#120"))
    assertEquals("123456", Voucher.normalizeTrackingNumber("123456"))
    assertEquals("1234567", Voucher.normalizeTrackingNumber("1234567"))

    assertEquals("LT-000120", Voucher.normalizeTrackingNumber("LT-120"))
    assertEquals("LT-000120", Voucher.normalizeTrackingNumber("lt-120"))
    assertEquals("LT-000401", Voucher.normalizeTrackingNumber("LT-00401"))
    assertEquals("LT-000001", Voucher.normalizeTrackingNumber("LT-0000001"))
    assertEquals("LOY-000042", Voucher.normalizeTrackingNumber("loy-42"))
    assertEquals("", Voucher.normalizeTrackingNumber("   "))

    assertEquals("000120", Voucher.formatTrackingNumber("", 120L))
    assertEquals("LT-000120", Voucher.formatTrackingNumber("lt-", 120L))
    assertEquals("000120", Voucher.trackingMatchKey("120"))
    assertEquals("000120", Voucher.trackingMatchKey("0000120"))
    assertEquals("lt-000401", Voucher.trackingMatchKey("LT-401"))
    assertEquals("""["000120","LT-000401"]""", Voucher.normalizeTrackingListJson("""["120","0000120","LT-401"]"""))

    val voucher = Voucher(
      trackingNumber = "000120",
      date = "2026-12-30",
      senderName = "Test",
      senderPhone = "0600000000",
      recipientName = "Dest",
      recipientDestination = "Casablanca",
      recipientPhone = "0611111111"
    )
    val delivery = DeliveryGroup(trackingNumbersJson = """["120"]""")
    val departure = DepartureGroup(trackingNumbersJson = """["00120"]""")
    assertTrue(delivery.containsVoucher(voucher))
    assertTrue(departure.containsVoucher(voucher))
  }
}
