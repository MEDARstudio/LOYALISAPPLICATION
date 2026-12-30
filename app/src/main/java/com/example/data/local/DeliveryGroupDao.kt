package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.DeliveryGroup
import kotlinx.coroutines.flow.Flow

@Dao
interface DeliveryGroupDao {

    @Query("SELECT * FROM delivery_groups WHERE ownerUserId = :ownerUserId OR sharedToUserId = :ownerUserId ORDER BY updatedAt DESC")
    fun observeGroupsForUser(ownerUserId: String): Flow<List<DeliveryGroup>>

    @Query("SELECT * FROM delivery_groups WHERE ownerUserId = :ownerUserId OR sharedToUserId = :ownerUserId ORDER BY updatedAt DESC")
    suspend fun getGroupsForUserSnapshot(ownerUserId: String): List<DeliveryGroup>

    @Query("SELECT * FROM delivery_groups ORDER BY updatedAt DESC")
    suspend fun getAllGroupsSnapshot(): List<DeliveryGroup>

    @Query("SELECT * FROM delivery_groups WHERE id = :id LIMIT 1")
    suspend fun getGroupById(id: String): DeliveryGroup?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: DeliveryGroup)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(groups: List<DeliveryGroup>)

    @Update
    suspend fun updateGroup(group: DeliveryGroup)

    @Query("DELETE FROM delivery_groups WHERE id = :id")
    suspend fun deleteGroupById(id: String)
}
