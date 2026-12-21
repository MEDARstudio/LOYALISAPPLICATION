package com.example.data.remote

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.AgentProfile

data class UserSession(
    val token: String,
    val expiresAt: Long,
    val userId: String,
    val username: String,
    val name: String,
    val role: String,
    val agencyCity: String,
    val canDelete: Boolean,
    val canValidate: Boolean
) {
    val isAdmin: Boolean
        get() = role.equals("ADMIN", ignoreCase = true)

    val isExpired: Boolean
        get() = expiresAt > 0L && System.currentTimeMillis() >= expiresAt

    fun toAgentProfile(): AgentProfile = AgentProfile(
        id = userId,
        name = name.ifBlank { username },
        username = username,
        password = "", // Jamais stocké localement
        role = if (isAdmin) "ADMIN" else "USER",
        agencyCity = agencyCity.ifBlank { "Casablanca" },
        canDelete = canDelete || isAdmin,
        canValidate = canValidate || isAdmin,
        isActive = true
    )
}

class SessionManager(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveSession(session: UserSession) {
        prefs.edit()
            .putString(KEY_TOKEN, session.token)
            .putLong(KEY_EXPIRES_AT, session.expiresAt)
            .putString(KEY_USER_ID, session.userId)
            .putString(KEY_USERNAME, session.username)
            .putString(KEY_NAME, session.name)
            .putString(KEY_ROLE, session.role)
            .putString(KEY_AGENCY_CITY, session.agencyCity)
            .putBoolean(KEY_CAN_DELETE, session.canDelete)
            .putBoolean(KEY_CAN_VALIDATE, session.canValidate)
            .apply()
    }

    fun getSession(): UserSession? {
        val token = prefs.getString(KEY_TOKEN, null) ?: return null
        val userId = prefs.getString(KEY_USER_ID, null) ?: return null
        val username = prefs.getString(KEY_USERNAME, null) ?: return null
        if (token.isBlank() || userId.isBlank()) return null

        return UserSession(
            token = token,
            expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L),
            userId = userId,
            username = username,
            name = prefs.getString(KEY_NAME, username) ?: username,
            role = prefs.getString(KEY_ROLE, "USER") ?: "USER",
            agencyCity = prefs.getString(KEY_AGENCY_CITY, "Casablanca") ?: "Casablanca",
            canDelete = prefs.getBoolean(KEY_CAN_DELETE, false),
            canValidate = prefs.getBoolean(KEY_CAN_VALIDATE, true)
        )
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_USER_ID)
            .remove(KEY_USERNAME)
            .remove(KEY_NAME)
            .remove(KEY_ROLE)
            .remove(KEY_AGENCY_CITY)
            .remove(KEY_CAN_DELETE)
            .remove(KEY_CAN_VALIDATE)
            .apply()
    }

    fun saveLastUsername(username: String) {
        prefs.edit().putString(KEY_LAST_USERNAME, username.trim()).apply()
    }

    fun getLastUsername(): String {
        return prefs.getString(KEY_LAST_USERNAME, "") ?: ""
    }

    fun saveLastUserProfile(name: String, agencyCity: String) {
        prefs.edit()
            .putString(KEY_LAST_USER_NAME, name.trim())
            .putString(KEY_LAST_AGENCY_CITY, agencyCity.trim())
            .apply()
    }

    fun getLastUserName(): String {
        return prefs.getString(KEY_LAST_USER_NAME, "") ?: ""
    }

    fun getLastAgencyCity(): String {
        return prefs.getString(KEY_LAST_AGENCY_CITY, "") ?: ""
    }

    fun saveUserAccountBackup(session: UserSession) {
        if (session.isAdmin) return
        prefs.edit()
            .putString(KEY_LAST_USER_NAME, session.name.trim())
            .putString(KEY_LAST_AGENCY_CITY, session.agencyCity.trim())
            .putString(KEY_BACKUP_USER_TOKEN, session.token)
            .putLong(KEY_BACKUP_USER_EXPIRES_AT, session.expiresAt)
            .putString(KEY_BACKUP_USER_ID, session.userId)
            .putString(KEY_BACKUP_USER_USERNAME, session.username)
            .putString(KEY_BACKUP_USER_NAME, session.name)
            .putString(KEY_BACKUP_USER_CITY, session.agencyCity)
            .putBoolean(KEY_BACKUP_USER_CAN_DELETE, session.canDelete)
            .putBoolean(KEY_BACKUP_USER_CAN_VALIDATE, session.canValidate)
            .apply()
    }

    fun getSavedUserAccountBackup(): UserSession? {
        val token = prefs.getString(KEY_BACKUP_USER_TOKEN, null) ?: return null
        val userId = prefs.getString(KEY_BACKUP_USER_ID, null) ?: return null
        val username = prefs.getString(KEY_BACKUP_USER_USERNAME, null) ?: return null
        val name = prefs.getString(KEY_BACKUP_USER_NAME, null) ?: getLastUserName()
        if (token.isBlank() || userId.isBlank() || name.isBlank()) return null

        return UserSession(
            token = token,
            expiresAt = prefs.getLong(KEY_BACKUP_USER_EXPIRES_AT, 0L),
            userId = userId,
            username = username,
            name = name,
            role = "USER",
            agencyCity = prefs.getString(KEY_BACKUP_USER_CITY, null)?.ifBlank { getLastAgencyCity() }
                ?: getLastAgencyCity().ifBlank { "Casablanca" },
            canDelete = prefs.getBoolean(KEY_BACKUP_USER_CAN_DELETE, false),
            canValidate = prefs.getBoolean(KEY_BACKUP_USER_CAN_VALIDATE, true)
        )
    }

    fun clearUserAccountBackup() {
        prefs.edit()
            .remove(KEY_BACKUP_USER_TOKEN)
            .remove(KEY_BACKUP_USER_EXPIRES_AT)
            .remove(KEY_BACKUP_USER_ID)
            .remove(KEY_BACKUP_USER_USERNAME)
            .remove(KEY_BACKUP_USER_NAME)
            .remove(KEY_BACKUP_USER_CITY)
            .remove(KEY_BACKUP_USER_CAN_DELETE)
            .remove(KEY_BACKUP_USER_CAN_VALIDATE)
            .apply()
    }

    fun saveOriginCountryFilter(origin: String) {
        val normalized = com.example.data.model.Voucher.normalizeOriginFilter(origin)
        prefs.edit().putString(KEY_ORIGIN_COUNTRY_FILTER, normalized).apply()
    }

    fun getOriginCountryFilter(): String {
        val stored = prefs.getString(KEY_ORIGIN_COUNTRY_FILTER, com.example.data.model.Voucher.ORIGIN_ALL)
        return com.example.data.model.Voucher.normalizeOriginFilter(stored)
    }

    companion object {
        private const val PREFS_NAME = "loyalis_secure_session_prefs"
        private const val KEY_TOKEN = "session_token"
        private const val KEY_EXPIRES_AT = "session_expires_at"
        private const val KEY_USER_ID = "session_user_id"
        private const val KEY_USERNAME = "session_username"
        private const val KEY_NAME = "session_name"
        private const val KEY_ROLE = "session_role"
        private const val KEY_AGENCY_CITY = "session_agency_city"
        private const val KEY_CAN_DELETE = "session_can_delete"
        private const val KEY_CAN_VALIDATE = "session_can_validate"
        private const val KEY_LAST_USERNAME = "last_username"
        private const val KEY_LAST_USER_NAME = "last_user_name"
        private const val KEY_LAST_AGENCY_CITY = "last_agency_city"
        private const val KEY_BACKUP_USER_TOKEN = "backup_user_token"
        private const val KEY_BACKUP_USER_EXPIRES_AT = "backup_user_expires_at"
        private const val KEY_BACKUP_USER_ID = "backup_user_id"
        private const val KEY_BACKUP_USER_USERNAME = "backup_user_username"
        private const val KEY_BACKUP_USER_NAME = "backup_user_name"
        private const val KEY_BACKUP_USER_CITY = "backup_user_city"
        private const val KEY_BACKUP_USER_CAN_DELETE = "backup_user_can_delete"
        private const val KEY_BACKUP_USER_CAN_VALIDATE = "backup_user_can_validate"
        private const val KEY_ORIGIN_COUNTRY_FILTER = "origin_country_filter"
    }
}
