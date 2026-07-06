#include <jni.h>
#include <string>
#include <cmath>

// ==========================================
// THÔNG SỐ PIN VÀ BẢNG TRA CỨU OCV - SOC
// ==========================================
const double R0_base = 0.05;
const double R1_base = 0.01;
const double C1 = 1000.0;
const double R2_base = 0.02;
const double C2 = 2000.0;
const double ETA = 1.0;

// Biến dung lượng được truyền từ Android xuống
double battery_capacity_ah = 4.0;

const double E_a = 50000.0;
const double R_gas = 8.314;
const double T_ref = 298.15;

const double Q[3] = {1e-6, 1e-5, 1e-5};
const double R_noise = 0.1;

double x_state[3] = {1.0, 0.0, 0.0};
double P_cov[3][3] = {
        {1e-4, 0, 0},
        {0, 1e-4, 0},
        {0, 0, 1e-4}
};

// Bảng dữ liệu OCV - SoC chuẩn (11 điểm nội suy)
const int LUT_SIZE = 11;
const double SOC_LUT[LUT_SIZE] = {0.0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 1.0};
const double OCV_LUT[LUT_SIZE] = {3.00, 3.45, 3.65, 3.72, 3.78, 3.82, 3.88, 3.95, 4.02, 4.10, 4.20};

// Thuật toán nội suy tuyến tính tìm điện áp OCV
double getOCV(double soc) {
    if (soc <= 0.0) return OCV_LUT[0];
    if (soc >= 1.0) return OCV_LUT[LUT_SIZE - 1];

    for (int i = 0; i < LUT_SIZE - 1; i++) {
        if (soc >= SOC_LUT[i] && soc <= SOC_LUT[i+1]) {
            double t = (soc - SOC_LUT[i]) / (SOC_LUT[i+1] - SOC_LUT[i]);
            return OCV_LUT[i] + t * (OCV_LUT[i+1] - OCV_LUT[i]);
        }
    }
    return OCV_LUT[LUT_SIZE - 1];
}

// Thuật toán nội suy tìm đạo hàm (độ dốc) của đường cong OCV để nạp vào Ma trận Jacobian
double getOCV_Derivative(double soc) {
    if (soc <= 0.0) return (OCV_LUT[1] - OCV_LUT[0]) / (SOC_LUT[1] - SOC_LUT[0]);
    if (soc >= 1.0) return (OCV_LUT[LUT_SIZE-1] - OCV_LUT[LUT_SIZE-2]) / (SOC_LUT[LUT_SIZE-1] - SOC_LUT[LUT_SIZE-2]);

    for (int i = 0; i < LUT_SIZE - 1; i++) {
        if (soc >= SOC_LUT[i] && soc <= SOC_LUT[i+1]) {
            return (OCV_LUT[i+1] - OCV_LUT[i]) / (SOC_LUT[i+1] - SOC_LUT[i]);
        }
    }
    return 0.0;
}

// ==========================================
// CÁC HÀM JNI XỬ LÝ EKF
// ==========================================
extern "C" JNIEXPORT void JNICALL
Java_com_example_myapplication_KalmanEngine_initEKF(JNIEnv *env, jobject, jdouble initial_soc, jdouble design_capacity_ah) {
    x_state[0] = initial_soc;
    x_state[1] = 0.0;
    x_state[2] = 0.0;

    // Nạp dung lượng thực từ máy Android thay vì gán cứng
    if (design_capacity_ah > 0.1) {
        battery_capacity_ah = design_capacity_ah;
    }

    for(int i = 0; i < 3; i++) {
        for(int j = 0; j < 3; j++) {
            P_cov[i][j] = (i == j) ? 1e-4 : 0.0;
        }
    }
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_example_myapplication_KalmanEngine_updateEKF(
        JNIEnv *env, jobject, jdouble voltage, jdouble current, jdouble delta_time, jdouble temperature_c) {

    double I_L = -current;

    // Phương trình bù trôi nhiệt độ Arrhenius
    double T_kelvin = temperature_c + 273.15;
    double temp_factor = exp((E_a / R_gas) * ((1.0 / T_kelvin) - (1.0 / T_ref)));

    double R0 = R0_base * temp_factor;
    double R1 = R1_base * temp_factor;
    double R2 = R2_base * temp_factor;

    double dt_R1C1 = exp(-delta_time / (R1 * C1));
    double dt_R2C2 = exp(-delta_time / (R2 * C2));

    double x_pred[3];
    // Sử dụng battery_capacity_ah (dung lượng động)
    x_pred[0] = x_state[0] - (ETA * delta_time / (3600.0 * battery_capacity_ah)) * I_L;
    x_pred[1] = dt_R1C1 * x_state[1] + R1 * (1.0 - dt_R1C1) * I_L;
    x_pred[2] = dt_R2C2 * x_state[2] + R2 * (1.0 - dt_R2C2) * I_L;

    double A_d[3] = {1.0, dt_R1C1, dt_R2C2};
    double P_pred[3][3];
    for(int i = 0; i < 3; i++) {
        for(int j = 0; j < 3; j++) {
            P_pred[i][j] = A_d[i] * P_cov[i][j] * A_d[j];
            if (i == j) P_pred[i][j] += Q[i];
        }
    }

    double C_k[3] = {getOCV_Derivative(x_pred[0]), -1.0, -1.0};
    double S = 0.0;
    double CP[3] = {0.0, 0.0, 0.0};
    for(int i = 0; i < 3; i++) {
        for(int j = 0; j < 3; j++) {
            CP[i] += C_k[j] * P_pred[j][i];
        }
    }
    for(int i = 0; i < 3; i++) {
        S += CP[i] * C_k[i];
    }
    S += R_noise;

    double K[3] = {0.0, 0.0, 0.0};
    for(int i = 0; i < 3; i++) {
        for(int j = 0; j < 3; j++) {
            K[i] += P_pred[i][j] * C_k[j];
        }
        K[i] /= S;
    }

    double U_pred = getOCV(x_pred[0]) - x_pred[1] - x_pred[2] - I_L * R0;
    double error = voltage - U_pred;

    for(int i = 0; i < 3; i++) {
        x_state[i] = x_pred[i] + K[i] * error;
    }

    for(int i = 0; i < 3; i++) {
        for(int j = 0; j < 3; j++) {
            double I_KC = (i == j ? 1.0 : 0.0) - K[i] * C_k[j];
            P_cov[i][j] = 0.0;
            for(int k = 0; k < 3; k++) {
                P_cov[i][j] += I_KC * P_pred[k][j];
            }
        }
    }

    if (x_state[0] > 1.0) x_state[0] = 1.0;
    if (x_state[0] < 0.0) x_state[0] = 0.0;

    return x_state[0];
}