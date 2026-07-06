package com.example.myapplication

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BatteryDao {
    @Insert
    suspend fun insertRecord(record: BatteryRecord)

    // Lấy toàn bộ lịch sử đo đạc, sắp xếp mới nhất lên đầu
    @Query("SELECT * FROM calibration_history ORDER BY timestamp DESC")
    fun getAllRecords(): Flow<List<BatteryRecord>>
}