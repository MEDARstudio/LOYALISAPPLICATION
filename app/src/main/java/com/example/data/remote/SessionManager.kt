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
    val canValidate: Boolean,
    val pinVersion: Int = 1,
    val canCreateGroup: Boolean = false
) {
    val normalizedRole: String
        get() = normalizeRole(role)

    val isAdmin: Boolean
        get() = normalizedRole == ROLE_ADMIN

    val isSuperUser: Boolean
        get() = normalizedRole == ROLE_SUPER_USER

    val isRegularUser: Boolean
        get() = normalizedRole == ROLE_USER

    val isMarocOnlyAgency: Boolean
        get() {
            if (isAdmin) return false
            val u = username.trim().lowercase(java.util.Locale.ROOT)
            val n = name.trim().lowercase(java.util.Locale.ROOT)
            if (u.contains("sofiane") || n.contains("sofiane")) return true
            val city = agencyCity.trim().lowercase(java.util.Locale.ROOT)
            val isMoroccanCity = city.isNotBlank() && (
                city.contains("maroc") || city.contains("morocco") ||
                    city.contains("casablanca") || city.contains("casa") ||
                    city.contains("rabat") || city.contains("marrakech") ||
                    city.contains("agadir") || city.contains("tanger") ||
                    city.contains("fes") || city.contains("fès") ||
                    city.contains("meknes") || city.contains("meknès") ||
                    city.contains("oujda") || city.contains("kenitra") ||
                    city.contains("kénitra") || city.contains("tetouan") ||
                    city.contains("tétouan") || city.contains("nador") ||
                    city.contains("safi") || city.contains("el jadida") ||
                    city.contains("taroudant") || city.contains("guelmim") ||
                    city.contains("tiznit") || city.contains("laayoune")
                )
            return isRegularUser && isMoroccanCity
        }

    val isExpired: Boolean
        get() = expiresAt > 0L && System.currentTimeMillis() >= expiresAt

    fun toAgentProfile(): AgentProfile = AgentProfile(
        id = userId,
        name = name.ifBlank { username },
        username = username,
        password = "", // Jamais stocké localement
        role = normalizedRole,
        agencyCity = agencyCity.ifBlank { "Agence" },
        canDelete = isAdmin,
        canValidate = canValidate || isAdmin,
        canCreateGroup = canCreateGroup,
        isActive = true
    )

    companion object {
        const val ROLE_ADMIN = "ADMIN"
        const val ROLE_SUPER_USER = "SUPER_USER"
        const val ROLE_USER = "USER"

        fun normalizeRole(raw: String?): String {
            val clean = raw.orEmpty().trim().uppercase().replace(" ", "_").replace("-", "_")
            return when (clean) {
                ROLE_ADMIN -> ROLE_ADMIN
                ROLE_SUPER_USER, "SUPERUSER" -> ROLE_SUPER_USER
                else -> ROLE_USER
            }
        }
    }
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
            .putString(KEY_ROLE, session.normalizedRole)
            .putString(KEY_AGENCY_CITY, session.agencyCity)
            .putBoolean(KEY_CAN_DELETE, session.isAdmin)
            .putBoolean(KEY_CAN_VALIDATE, session.canValidate)
            .putBoolean(KEY_CAN_CREATE_GROUP, session.canCreateGroup)
            .putInt(KEY_PIN_VERSION, session.pinVersion.coerceAtLeast(1))
            .apply()
    }

    fun getSession(): UserSession? {
        val token = prefs.getString(KEY_TOKEN, null) ?: return null
        val userId = prefs.getString(KEY_USER_ID, null) ?: return null
        val username = prefs.getString(KEY_USERNAME, null) ?: return null
        if (token.isBlank() || userId.isBlank()) return null

        val role = UserSession.normalizeRole(prefs.getString(KEY_ROLE, UserSession.ROLE_USER))
        return UserSession(
            token = token,
            expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L),
            userId = userId,
            username = username,
            name = prefs.getString(KEY_NAME, username) ?: username,
            role = role,
            agencyCity = prefs.getString(KEY_AGENCY_CITY, "") ?: "",
            canDelete = role == UserSession.ROLE_ADMIN,
            canValidate = prefs.getBoolean(KEY_CAN_VALIDATE, true),
            pinVersion = prefs.getInt(KEY_PIN_VERSION, 1).coerceAtLeast(1),
            canCreateGroup = prefs.getBoolean(KEY_CAN_CREATE_GROUP, false)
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
            .remove(KEY_CAN_CREATE_GROUP)
            .remove(KEY_PIN_VERSION)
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
            .putString(KEY_BACKUP_USER_ROLE, session.role)
            .putString(KEY_BACKUP_USER_CITY, session.agencyCity)
            .putBoolean(KEY_BACKUP_USER_CAN_DELETE, session.canDelete)
            .putBoolean(KEY_BACKUP_USER_CAN_VALIDATE, session.canValidate)
            .putBoolean(KEY_BACKUP_USER_CAN_CREATE_GROUP, session.canCreateGroup)
            .putInt(KEY_BACKUP_USER_PIN_VERSION, session.pinVersion.coerceAtLeast(1))
            .apply()
    }

    fun getSavedUserAccountBackup(): UserSession? {
        val token = prefs.getString(KEY_BACKUP_USER_TOKEN, null) ?: return null
        val userId = prefs.getString(KEY_BACKUP_USER_ID, null) ?: return null
        val username = prefs.getString(KEY_BACKUP_USER_USERNAME, null) ?: return null
        val name = prefs.getString(KEY_BACKUP_USER_NAME, null) ?: getLastUserName()
        if (token.isBlank() || userId.isBlank() || name.isBlank()) return null

        val savedRole = prefs.getString(KEY_BACKUP_USER_ROLE, "USER")?.trim()?.uppercase()
            ?.takeIf { it == "USER" || it == "SUPER_USER" } ?: "USER"

        return UserSession(
            token = token,
            expiresAt = prefs.getLong(KEY_BACKUP_USER_EXPIRES_AT, 0L),
            userId = userId,
            username = username,
            name = name,
            role = savedRole,
            agencyCity = prefs.getString(KEY_BACKUP_USER_CITY, null)?.ifBlank { getLastAgencyCity() }
                ?: getLastAgencyCity().ifBlank { "Casablanca" },
            canDelete = prefs.getBoolean(KEY_BACKUP_USER_CAN_DELETE, false),
            canValidate = prefs.getBoolean(KEY_BACKUP_USER_CAN_VALIDATE, true),
            canCreateGroup = prefs.getBoolean(KEY_BACKUP_USER_CAN_CREATE_GROUP, false),
            pinVersion = prefs.getInt(KEY_BACKUP_USER_PIN_VERSION, 1).coerceAtLeast(1)
        )
    }

    fun clearUserAccountBackup() {
        prefs.edit()
            .remove(KEY_BACKUP_USER_TOKEN)
            .remove(KEY_BACKUP_USER_EXPIRES_AT)
            .remove(KEY_BACKUP_USER_ID)
            .remove(KEY_BACKUP_USER_USERNAME)
            .remove(KEY_BACKUP_USER_NAME)
            .remove(KEY_BACKUP_USER_ROLE)
            .remove(KEY_BACKUP_USER_CITY)
            .remove(KEY_BACKUP_USER_CAN_DELETE)
            .remove(KEY_BACKUP_USER_CAN_VALIDATE)
            .remove(KEY_BACKUP_USER_CAN_CREATE_GROUP)
            .remove(KEY_BACKUP_USER_PIN_VERSION)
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
        private const val KEY_CAN_CREATE_GROUP = "session_can_create_group"
        private const val KEY_PIN_VERSION = "session_pin_version"
        private const val KEY_LAST_USERNAME = "last_username"
        private const val KEY_LAST_USER_NAME = "last_user_name"
        private const val KEY_LAST_AGENCY_CITY = "last_agency_city"
        private const val KEY_BACKUP_USER_TOKEN = "backup_user_token"
        private const val KEY_BACKUP_USER_EXPIRES_AT = "backup_user_expires_at"
        private const val KEY_BACKUP_USER_ID = "backup_user_id"
        private const val KEY_BACKUP_USER_USERNAME = "backup_user_username"
        private const val KEY_BACKUP_USER_NAME = "backup_user_name"
        private const val KEY_BACKUP_USER_ROLE = "backup_user_role"
        private const val KEY_BACKUP_USER_CITY = "backup_user_city"
        private const val KEY_BACKUP_USER_CAN_DELETE = "backup_user_can_delete"
        private const val KEY_BACKUP_USER_CAN_VALIDATE = "backup_user_can_validate"
        private const val KEY_BACKUP_USER_CAN_CREATE_GROUP = "backup_user_can_create_group"
        private const val KEY_BACKUP_USER_PIN_VERSION = "backup_user_pin_version"
        private const val KEY_ORIGIN_COUNTRY_FILTER = "origin_country_filter"
    }
}
