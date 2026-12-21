package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "agency_config")
data class AgencyConfig(
    @PrimaryKey
    val id: Int = 1,
    val agencyName: String = "LOYALIS Trans CASABLANCA",
    val agentName: String = "",
    val activeUsername: String = "010904",
    val agencyCity: String = "Casablanca",
    val currency: String = "EUR",
    val serverSyncUrl: String = "https://loyalis-postgres.example.com/api/vouchers/sync",
    val serverApiKey: String = "",
    val managerEmail: String = "mmlprod.infos@gmail.com",
    val agencyPhone: String = "+212 781-612019",
    val agencyAddress: String = "Quartier Al-Oussra Lotissement Marbouha, Rue 7 N°16, Aïn Chock, Casablanca",
    val trackingPrefix: String = "LT-",
    val lastSequenceNumber: Long = 1000L,
    val lastSyncTimestamp: Long = 0L,
    val isOnboardingCompleted: Boolean = false,
    val googleSheetsUrl: String = DEFAULT_GOOGLE_SHEETS_URL,
    val lastSheetsSyncAt: Long = 0L
) {
    companion object {
        const val DEFAULT_GOOGLE_SHEETS_URL =
            "https://script.google.com/macros/s/AKfycbx1oDp0bTJQn0_rwAo79gcbeG1MOPW1CvKK1xygKXOP4CsU5lpuQBfZ-D6nUmrZIo4aNA/exec"
    }
}
