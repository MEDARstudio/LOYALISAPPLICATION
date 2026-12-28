package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.SavedCarrier
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedCarrierDao {

    @Query("SELECT * FROM saved_carriers ORDER BY updatedAt DESC, name COLLATE NOCASE ASC")
    fun observeAllCarriers(): Flow<List<SavedCarrier>>

    @Query("SELECT * FROM saved_carriers ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllCarriersSnapshot(): List<SavedCarrier>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCarrier(carrier: SavedCarrier)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(carriers: List<SavedCarrier>)

    @Query("DELETE FROM saved_carriers WHERE name = :name")
    suspend fun deleteCarrierByName(name: String)
}
