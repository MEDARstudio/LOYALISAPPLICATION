package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.DepartureGroup
import kotlinx.coroutines.flow.Flow

@Dao
interface DepartureGroupDao {

    @Query("SELECT * FROM departure_groups ORDER BY CASE WHEN status = 'OUVERT' THEN 0 ELSE 1 END, startDate DESC, endDate DESC, createdAt DESC")
    fun observeAllDepartures(): Flow<List<DepartureGroup>>

    @Query("SELECT * FROM departure_groups ORDER BY updatedAt DESC")
    suspend fun getAllDeparturesSnapshot(): List<DepartureGroup>

    @Query("SELECT * FROM departure_groups WHERE id = :id LIMIT 1")
    suspend fun getDepartureById(id: String): DepartureGroup?

    @Query("SELECT * FROM departure_groups WHERE originCountry = :originCountry AND status = 'OUVERT' ORDER BY createdAt DESC LIMIT 1")
    suspend fun getOpenDepartureForOrigin(originCountry: String): DepartureGroup?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDeparture(group: DepartureGroup)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(groups: List<DepartureGroup>)

    @Update
    suspend fun updateDeparture(group: DepartureGroup)

    @Query("DELETE FROM departure_groups WHERE id = :id")
    suspend fun deleteDepartureById(id: String)
}
