package com.example.myapplication

class KalmanEngine {

    // Đã thêm tham số truyền dung lượng thiết kế vào C++
    external fun initEKF(initialSoC: Double, designCapacityAh: Double)

    external fun updateEKF(voltage: Double, current: Double, deltaTime: Double, temperature: Double): Double

    companion object {
        init {
            System.loadLibrary("myapplication")
        }
    }
}