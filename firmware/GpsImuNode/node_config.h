#pragma once

#include <Arduino.h>
#include "node_secrets.h"

// GPS UART pins (confirm against actual board)
constexpr int PIN_GPS_RX = 18;  // ESP32 RX <- GPS TX
constexpr int PIN_GPS_TX = 17; // ESP32 TX -> GPS RX (if needed)

// I2C for MPU6050
constexpr int PIN_I2C_SDA = 8;
constexpr int PIN_I2C_SCL = 9;

// Board-to-board UART to main controller
constexpr int PIN_LINK_TX = 15;  // node TX -> main RX
constexpr int PIN_LINK_RX = 16;   // main TX -> node RX (unused, kept for symmetry)

// LD14 uses a one-way 3.3 V UART. UART0 is reserved for the lidar so Arduino
// IDE "USB CDC On Boot" must stay enabled when USB debug logging is required.
constexpr int PIN_LD14_RX = 4;    // node RX <- LD14 TX
constexpr int PIN_LD14_TX = 5;    // unused by LD14, reserved for diagnostics
constexpr uint32_t LD14_BAUD = 115200;

// DX-GP21-A factory default. Change this only if the module was explicitly
// reconfigured and the setting was saved to flash.
constexpr uint32_t GPS_BAUD = 115200;
constexpr uint32_t LINK_BAUD = 460800;
constexpr uint16_t LD14_POLL_BYTE_BUDGET = 768;
constexpr uint16_t LD14_MIN_DISTANCE_MM = 50;
constexpr uint16_t LD14_MAX_DISTANCE_MM = 8000;
constexpr uint8_t LD14_BIN_COUNT = 180;
constexpr float LD14_MOUNT_ANGLE_OFFSET_DEG = 180.0f;
constexpr uint32_t IMU_SAMPLE_INTERVAL_MS = 20;
constexpr uint32_t NODE_SEND_INTERVAL_MS = 40;  // 25 Hz board-to-board telemetry
constexpr uint16_t GPS_POLL_BYTE_BUDGET = 384;
constexpr uint32_t GPS_BAUD_PROBE_MS = 2500;
constexpr uint8_t GPS_BAUD_LOCK_SENTENCES = 3;
constexpr uint32_t IMU_STALE_TIMEOUT_MS = 250;
constexpr uint32_t IMU_REINIT_INTERVAL_MS = 2000;
constexpr uint8_t IMU_FAILURE_REINIT_COUNT = 5;
// IMU calibration: one window = 150 samples at 50 Hz = 3 s of standing still.
constexpr uint16_t IMU_CALIBRATION_SAMPLES = 150;
// A sample breaks the window if a gyro axis strays this far from the window
// mean, or the accelerometer from its mean / from 1 g. Generous enough for a
// parked car with the motors idle, tight enough to catch a push or a turn.
constexpr float IMU_STILL_GYRO_DEV_DPS = 1.5f;
constexpr float IMU_STILL_ACCEL_DEV_G = 0.04f;
constexpr float IMU_STILL_ACCEL_NORM_TOL_G = 0.08f;
constexpr float IMU_MAX_GYRO_BIAS_DPS = 10.0f;
constexpr float IMU_LEVEL_MAX_TILT_DEG = 20.0f;
// A user calibration gives up if the car never stays still this long.
constexpr uint32_t IMU_USER_CALIBRATION_TIMEOUT_MS = 12000;
// While parked after boot, re-measure the gyro bias (RAM only) once within
// this window; a stored bias is used until then.
constexpr uint32_t IMU_BOOT_REFRESH_WINDOW_MS = 30000;
constexpr uint32_t IMU_CAL_STATUS_INTERVAL_MS = 250;
constexpr uint32_t IMU_CAL_STATUS_ACTIVE_INTERVAL_MS = 100;
constexpr uint32_t NODE_FIRMWARE_VERSION_CODE = 10800;  // 1.8.0
constexpr char NODE_FIRMWARE_VERSION[] = "1.8.0";
constexpr char NODE_NVS_NAMESPACE[] = "smartcar_node";
constexpr uint8_t LD14_MIN_CONFIDENCE = 18;
constexpr uint16_t LD14_NEIGHBOR_REJECT_MM = 1200;
// A low-confidence jump larger than LD14_NEIGHBOR_REJECT_MM is treated as
// sparkle only while it is isolated. After this many consecutive rejected
// readings in the same bin (about 0.3 s at 6 Hz) it is accepted as a real
// change, e.g. an obstacle that suddenly appears close to the car.
constexpr uint8_t LD14_JUMP_ACCEPT_AFTER = 2;
constexpr uint16_t NODE_OTA_HTTP_PORT = 8080;
constexpr uint32_t NODE_OTA_IDLE_TIMEOUT_MS = 300000;
constexpr uint32_t GPS_FIX_TIMEOUT_MS = 2500;
constexpr uint32_t GPS_FIELD_TIMEOUT_MS = 2500;
constexpr float GPS_COURSE_MIN_SPEED_MPS = 0.5f;
