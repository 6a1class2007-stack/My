package com.example.myapplication

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "calibration_history")
data class BatteryRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val timestamp: Long,          // Thời gian hiệu chuẩn
    val actualCapacityMah: Double,// Dung lượng thực tế đo được
    val sohPercent: Double        // Độ chai pin (%)
)