package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.AgentProfile
import kotlinx.coroutines.flow.Flow

@Dao
interface AgentProfileDao {

    @Query("SELECT * FROM agent_profiles ORDER BY name ASC")
    fun getAllProfiles(): Flow<List<AgentProfile>>

    @Query("SELECT * FROM agent_profiles WHERE username = :username LIMIT 1")
    suspend fun getProfileByUsername(username: String): AgentProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: AgentProfile)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(profiles: List<AgentProfile>)

    @Update
    suspend fun updateProfile(profile: AgentProfile)

    @Delete
    suspend fun deleteProfile(profile: AgentProfile)
}
