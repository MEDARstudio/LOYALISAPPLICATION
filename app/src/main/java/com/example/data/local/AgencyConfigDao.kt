package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.AgencyConfig
import kotlinx.coroutines.flow.Flow

@Dao
interface AgencyConfigDao {

    @Query("SELECT * FROM agency_config WHERE id = 1 LIMIT 1")
    fun getConfig(): Flow<AgencyConfig?>

    @Query("SELECT * FROM agency_config WHERE id = 1 LIMIT 1")
    suspend fun getConfigSnapshot(): AgencyConfig?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveConfig(config: AgencyConfig)
}
