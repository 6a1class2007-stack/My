package com.example.myapplication

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.myapplication.databinding.ActivityMainBinding
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var batteryAdapter: BatteryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // 1. Cấu hình danh sách hiển thị lịch sử (RecyclerView)
        batteryAdapter = BatteryAdapter()
        binding.rvHistory.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = batteryAdapter
        }

        // 2. Kích hoạt thông báo và Service chạy ngầm
        createNotificationChannel()
        startBatteryService()

        // 3. Lắng nghe dữ liệu thời gian thực đẩy lên màn hình
        lifecycleScope.launch {
            BatteryDataStream.batteryState.collect { state ->
                binding.tvVoltage.text = String.format(Locale.US, "Điện áp: %.3f V", state.voltage)
                binding.tvCurrent.text = String.format(Locale.US, "Dòng điện: %.4f A", state.current)

                val percentEkf = state.estimatedSoC * 100
                binding.tvSocEkf.text = String.format(Locale.US, "SoC EKF: %.1f%%", percentEkf)
                binding.tvSocOs.text = "Pin HĐH: ${state.osCapacity}%"
                binding.tvCharge.text = String.format(Locale.US, "Nạp thêm: %.1f mAh", state.accumulatedChargeMah)

                if (state.soh > 0) {
                    binding.tvSoh.text = String.format(Locale.US, "Độ chai pin: %.1f%%", state.soh)
                } else {
                    binding.tvSoh.text = "Độ chai pin: Đang đo..."
                }
            }
        }

        // 4. Lắng nghe Cơ sở dữ liệu SQLite để cập nhật danh sách lịch sử tự động
        val database = AppDatabase.getDatabase(this)
        lifecycleScope.launch {
            database.batteryDao().getAllRecords().collect { recordsList ->
                // Đẩy danh sách lịch sử mới nhất vào adapter để vẽ lên màn hình
                batteryAdapter.submitList(recordsList)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channelId = "battery_monitor_channel"
            val channelName = "Trạng thái Đo Pin"
            val importance = NotificationManager.IMPORTANCE_LOW
            val channel = NotificationChannel(channelId, channelName, importance).apply {
                description = "Kênh thông báo tiến trình chạy nền"
            }
            val notificationManager: NotificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun startBatteryService() {
        val serviceIntent = Intent(this, BatteryMonitorService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }

    companion object {
        init {
            System.loadLibrary("myapplication")
        }
    }
}