package com.example.myapplication

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BatteryMonitorService : Service() {

    // ==========================================
    // ĐIỀN DUNG LƯỢNG GỐC CỦA ĐIỆN THOẠI BẠN VÀO ĐÂY (VD: 4000.0, 4500.0, 5000.0)
    // ==========================================
    private val DEVICE_DESIGN_CAPACITY_MAH = 4000.0

    private lateinit var batteryManager: BatteryManager
    private var isPolling = false

    private val kalmanEngine = KalmanEngine()
    private var lastVoltage = 0.0
    private var lastTemperature = 25.0

    private var accumulatedChargeAh = 0.0
    private var isCalibrating = false

    private lateinit var database: AppDatabase
    private val serviceScope = CoroutineScope(Dispatchers.IO)

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
                if (voltageMv > 0) {
                    lastVoltage = voltageMv / 1000.0
                }

                val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
                if (temp > 0) {
                    lastTemperature = temp / 10.0
                }

                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL

                if (isCharging && !isPolling) {
                    startPolling()
                } else if (!isCharging && isPolling) {
                    stopPolling()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        batteryManager = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        database = AppDatabase.getDatabase(this)
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        registerReceiver(batteryReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification: Notification = NotificationCompat.Builder(this, "battery_monitor_channel")
            .setContentTitle("Hệ thống đo pin EKF")
            .setContentText("Đang thu thập dữ liệu và lọc nhiễu...")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .build()
        startForeground(1, notification)
        return START_STICKY
    }

    private fun startPolling() {
        isPolling = true
        Thread {
            val initialCapacity = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val initialSoC = initialCapacity / 100.0

            // TRUYỀN DUNG LƯỢNG THIẾT KẾ XUỐNG C++ (Đổi từ mAh sang Ah)
            kalmanEngine.initEKF(initialSoC, DEVICE_DESIGN_CAPACITY_MAH / 1000.0)

            var lastTime = System.currentTimeMillis()
            var hasSavedThisCycle = false

            while (isPolling) {
                val currentNowMicro = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                val currentAmperes = currentNowMicro / 1_000_000.0
                val capacity = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                val currentTime = System.currentTimeMillis()
                val deltaTime = (currentTime - lastTime) / 1000.0
                lastTime = currentTime

                val estimatedSoC = kalmanEngine.updateEKF(lastVoltage, currentAmperes, deltaTime, lastTemperature)

                var currentSoH = 0.0
                if (currentAmperes > 0) {
                    isCalibrating = true
                    val chargeAddedAh = currentAmperes * (deltaTime / 3600.0)
                    accumulatedChargeAh += chargeAddedAh

                    if (capacity == 100 && currentAmperes < 0.1) {
                        // DÙNG CHUNG HẰNG SỐ DUNG LƯỢNG ĐỂ TÍNH SoH
                        currentSoH = (accumulatedChargeAh * 1000) / DEVICE_DESIGN_CAPACITY_MAH * 100

                        if (!hasSavedThisCycle) {
                            hasSavedThisCycle = true
                            val finalCapacityMah = accumulatedChargeAh * 1000

                            serviceScope.launch {
                                val record = BatteryRecord(
                                    timestamp = System.currentTimeMillis(),
                                    actualCapacityMah = finalCapacityMah,
                                    sohPercent = currentSoH
                                )
                                database.batteryDao().insertRecord(record)
                                Log.d("BatteryDatabase", "💾 Đã ghi nhận lịch sử hiệu chuẩn thành công!")
                            }
                        }
                    }
                } else {
                    isCalibrating = false
                    hasSavedThisCycle = false
                }

                val newState = BatteryState(
                    voltage = lastVoltage,
                    current = currentAmperes,
                    estimatedSoC = estimatedSoC,
                    osCapacity = capacity,
                    accumulatedChargeMah = accumulatedChargeAh * 1000,
                    soh = currentSoH
                )
                BatteryDataStream.updateState(newState)

                Thread.sleep(1000)
            }
        }.start()
    }

    private fun stopPolling() {
        isPolling = false
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(batteryReceiver)
        stopPolling()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}