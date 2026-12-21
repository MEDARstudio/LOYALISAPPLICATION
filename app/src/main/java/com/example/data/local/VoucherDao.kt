package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.Voucher
import kotlinx.coroutines.flow.Flow

@Dao
interface VoucherDao {

    @Query("SELECT * FROM vouchers WHERE syncStatus != 'PENDING_DELETE' ORDER BY createdAt DESC")
    fun getAllVouchers(): Flow<List<Voucher>>

    @Query("SELECT * FROM vouchers WHERE id = :id LIMIT 1")
    fun getVoucherById(id: String): Flow<Voucher?>

    @Query("SELECT * FROM vouchers WHERE trackingNumber = :tracking AND syncStatus != 'PENDING_DELETE' LIMIT 1")
    suspend fun findByTrackingNumber(tracking: String): Voucher?

    @Query("SELECT * FROM vouchers WHERE LOWER(trackingNumber) = LOWER(:tracking) AND syncStatus != 'PENDING_DELETE' LIMIT 1")
    suspend fun findByTrackingIgnoreCase(tracking: String): Voucher?

    @Query("SELECT * FROM vouchers WHERE syncStatus != 'PENDING_DELETE' ORDER BY createdAt DESC")
    suspend fun getVouchersSnapshot(): List<Voucher>

    @Query("SELECT * FROM vouchers ORDER BY createdAt DESC")
    suspend fun getAllVouchersIncludingDeletedSnapshot(): List<Voucher>

    @Query("SELECT * FROM vouchers WHERE syncStatus IN ('PENDING_CREATE', 'PENDING_UPDATE', 'PENDING_DELETE') ORDER BY updatedAt ASC")
    suspend fun getPendingSyncVouchers(): List<Voucher>

    @Query("SELECT * FROM vouchers WHERE syncStatus IN ('PENDING_CREATE', 'PENDING_UPDATE', 'PENDING_DELETE', 'ERROR') ORDER BY updatedAt ASC")
    suspend fun getRetryableSyncVouchers(): List<Voucher>

    @Query("SELECT * FROM vouchers WHERE syncStatus IN ('PENDING_CREATE', 'PENDING_UPDATE', 'PENDING_DELETE', 'ERROR', 'CONFLICT') ORDER BY updatedAt ASC")
    suspend fun getAutoSyncCandidates(): List<Voucher>

    @Query("SELECT COUNT(*) FROM vouchers WHERE syncStatus IN ('PENDING_CREATE', 'PENDING_UPDATE', 'PENDING_DELETE', 'CONFLICT', 'ERROR')")
    fun observeUnsyncedCount(): Flow<Int>

    @Query("SELECT MAX(sequenceNumber) FROM vouchers")
    suspend fun getMaxSequenceNumber(): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVoucher(voucher: Voucher)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(vouchers: List<Voucher>)

    @Update
    suspend fun updateVoucher(voucher: Voucher)

    @Delete
    suspend fun deleteVoucher(voucher: Voucher)

    @Query("DELETE FROM vouchers WHERE id = :id")
    suspend fun deleteVoucherById(id: String)

    @Query("DELETE FROM vouchers WHERE id IN (:ids)")
    suspend fun deleteVouchersByIds(ids: List<String>)

    @Query("DELETE FROM vouchers")
    suspend fun clearAllVouchers()

    @Query("SELECT COUNT(*) FROM vouchers WHERE syncStatus != 'PENDING_DELETE'")
    suspend fun countVouchers(): Int
}
