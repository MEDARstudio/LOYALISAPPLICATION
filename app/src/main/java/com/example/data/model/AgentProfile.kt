package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "agent_profiles")
data class AgentProfile(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Amine",
    val username: String = "010904",
    val password: String = "010904",
    val role: String = "ADMIN", // 'ADMIN' | 'AGENT'
    val agencyCity: String = "Agadir",
    val canDelete: Boolean = true,
    val canValidate: Boolean = true,
    val isActive: Boolean = true
) {
    val isAdmin: Boolean get() = role == "ADMIN"
}
