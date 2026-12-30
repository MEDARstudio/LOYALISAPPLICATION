package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.NationalTransfer
import kotlinx.coroutines.flow.Flow

@Dao
interface NationalTransferDao {
    @Query("SELECT * FROM national_transfers ORDER BY updatedAt DESC")
    fun observeAllTransfers(): Flow<List<NationalTransfer>>

    @Query("SELECT * FROM national_transfers ORDER BY updatedAt DESC")
    suspend fun getAllTransfersSnapshot(): List<NationalTransfer>

    @Query("SELECT * FROM national_transfers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): NationalTransfer?

    @Query("SELECT * FROM national_transfers WHERE transferCode = :code LIMIT 1")
    suspend fun getByCode(code: String): NationalTransfer?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transfer: NationalTransfer)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(transfers: List<NationalTransfer>)

    @Update
    suspend fun updateTransfer(transfer: NationalTransfer)

    @Query("DELETE FROM national_transfers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM national_transfers")
    suspend fun clearAll()
}
