package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.SavedCity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedCityDao {
    @Query("SELECT * FROM saved_cities ORDER BY name ASC")
    fun getAllCities(): Flow<List<SavedCity>>

    @Query("SELECT * FROM saved_cities ORDER BY name ASC")
    suspend fun getAllCitiesList(): List<SavedCity>

    @Query("SELECT * FROM saved_cities WHERE normalizedName = :normalized LIMIT 1")
    suspend fun findByNormalized(normalized: String): SavedCity?

    @Query("SELECT COUNT(*) FROM saved_cities")
    suspend fun countCities(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCity(city: SavedCity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCities(cities: List<SavedCity>)

    @Update
    suspend fun updateCity(city: SavedCity)

    @Delete
    suspend fun deleteCity(city: SavedCity)

    @Query("DELETE FROM saved_cities WHERE id = :id")
    suspend fun deleteCityById(id: String)
}
