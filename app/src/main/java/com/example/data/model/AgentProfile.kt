package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "agent_profiles")
data class AgentProfile(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val username: String = "",
    val password: String = "",
    val role: String = "USER", // 'ADMIN' | 'SUPER_USER' | 'USER'
    val agencyCity: String = "",
    val canDelete: Boolean = false,
    val canValidate: Boolean = false,
    val canCreateGroup: Boolean = false,
    val isActive: Boolean = true
) {
    val isAdmin: Boolean get() = role.equals("ADMIN", ignoreCase = true)
    val isSuperUser: Boolean get() = role.equals("SUPER_USER", ignoreCase = true)
}
