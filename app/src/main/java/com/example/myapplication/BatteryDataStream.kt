package com.example.myapplication

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Lớp chứa toàn bộ dữ liệu sẽ hiển thị lên màn hình
data class BatteryState(
    val voltage: Double = 0.0,
    val current: Double = 0.0,
    val estimatedSoC: Double = 0.0,
    val osCapacity: Int = 0,
    val accumulatedChargeMah: Double = 0.0,
    val soh: Double = 0.0
)

// Trạm trung chuyển dữ liệu (Singleton Object)
object BatteryDataStream {
    private val _batteryState = MutableStateFlow(BatteryState())
    val batteryState: StateFlow<BatteryState> = _batteryState.asStateFlow()

    fun updateState(newState: BatteryState) {
        _batteryState.value = newState
    }
}