#pragma once

#include "main_secrets.h"

// ESP32-S3 main controller pin map. Confirm against the actual board before wiring.
// L298N-A controls the front-left and front-right motors.
constexpr int PIN_FRONT_IN1 = 4;   // front-left direction A
constexpr int PIN_FRONT_IN2 = 5;   // front-left direction B
constexpr int PIN_FRONT_IN3 = 6;   // front-right direction A
constexpr int PIN_FRONT_IN4 = 7;   // front-right direction B
constexpr int PIN_FRONT_ENA = 8;   // front-left PWM
constexpr int PIN_FRONT_ENB = 9;   // front-right PWM

// L298N-B controls the rear-left and rear-right motors.
constexpr int PIN_REAR_IN1 = 10;   // rear-left direction A
constexpr int PIN_REAR_IN2 = 11;   // rear-left direction B
constexpr int PIN_REAR_IN3 = 12;   // rear-right direction A
constexpr int PIN_REAR_IN4 = 13;   // rear-right direction B
constexpr int PIN_REAR_ENA = 14;   // rear-left PWM
constexpr int PIN_REAR_ENB = 21;   // rear-right PWM

constexpr int PIN_BUZZER = 1;
constexpr int PIN_DHT11_DATA = 2;
constexpr int PIN_BATTERY_ADC = 3;
constexpr int PIN_STATUS_RGB = 48;  // onboard RGB LED: green = node link alive

// GPIO48 onboard RGB status indicator. All effects are millis()-driven and
// intentionally dim to avoid glare and unnecessary heat.
constexpr uint8_t STATUS_LED_MIN_BRIGHTNESS = 2;
constexpr uint8_t STATUS_LED_NORMAL_BRIGHTNESS = 28;
constexpr uint8_t STATUS_LED_ALERT_BRIGHTNESS = 55;
constexpr uint32_t STATUS_LED_BOOT_STAGE_MS = 600;
constexpr uint32_t STATUS_LED_BOOT_SEQUENCE_MS = STATUS_LED_BOOT_STAGE_MS * 4U;
constexpr uint32_t STATUS_LED_BREATHE_PERIOD_MS = 1800;
constexpr uint32_t STATUS_LED_RAPID_FLASH_MS = 140;
constexpr uint32_t STATUS_LED_PROTOCOL_FLASH_MS = 260;
constexpr uint32_t STATUS_LED_SLOW_FLASH_PERIOD_MS = 1200;
constexpr uint32_t STATUS_LED_SLOW_FLASH_ON_MS = 180;
constexpr uint32_t STATUS_LED_DOUBLE_FLASH_PERIOD_MS = 1500;
constexpr uint32_t STATUS_LED_DOUBLE_FLASH_ON_MS = 120;
constexpr uint32_t STATUS_LED_DOUBLE_FLASH_GAP_MS = 260;
constexpr uint32_t STATUS_LED_EVENT_PULSE_MS = 220;
constexpr uint32_t STATUS_LED_READY_PULSE_STEP_MS = 140;
constexpr uint32_t STATUS_LED_READY_PULSE_TOTAL_MS =
    STATUS_LED_READY_PULSE_STEP_MS * 6U;
constexpr uint32_t STATUS_LED_PROTOCOL_ERROR_HOLD_MS = 2000;
constexpr uint32_t STATUS_LED_LOW_HEAP_BYTES = 48U * 1024U;

// Battery divider: battery+ -> R_TOP -> ADC -> R_BOTTOM -> GND.
// 25 V voltage module resistor markings:
// 3002 = 30 kOhm (top), 7501 = 7.5 kOhm (bottom).
// Divider ratio = (30 k + 7.5 k) / 7.5 k = 5.0.
constexpr float BATT_ADC_VREF = 3.3f;
constexpr float BATTERY_DIVIDER_R_TOP_OHM = 30000.0f;
constexpr float BATTERY_DIVIDER_R_BOTTOM_OHM = 7500.0f;
constexpr float BATTERY_DIVIDER_RATIO =
    (BATTERY_DIVIDER_R_TOP_OHM + BATTERY_DIVIDER_R_BOTTOM_OHM) /
    BATTERY_DIVIDER_R_BOTTOM_OHM;
constexpr float BATTERY_MODULE_RATED_MAX_V = 25.0f;
// The module can measure 25 V only with a 5 V ADC. On ESP32-S3 the divided
// voltage must stay at or below 3.3 V, so the theoretical input limit is 16.5 V.
constexpr float BATTERY_MAX_EXPECTED_V = BATT_ADC_VREF * BATTERY_DIVIDER_RATIO;

// Battery ADC filtering: median rejects motor spikes, EMA smooths normal noise,
// and the deadband prevents the displayed hundredths from flickering.
constexpr uint8_t BATT_SAMPLE_COUNT = 15;  // Must remain odd for median selection.
constexpr uint32_t BATT_SAMPLE_INTERVAL_MS = 100;
constexpr float BATT_EMA_ALPHA = 0.12f;
constexpr float BATT_DISPLAY_DEADBAND_V = 0.02f;
// DHT11 supports roughly 1 Hz updates; 1.2 s is responsive without over-polling.
constexpr uint32_t DHT_MIN_INTERVAL_MS = 1200;
constexpr uint32_t DHT_STARTUP_DELAY_MS = 1500;
// Keep the last verified sample visible across transient Wi-Fi/timing misses.
// DHT11 is only declared offline when no checksum-valid sample arrives for 12 s.
constexpr uint32_t DHT_STALE_TIMEOUT_MS = 12000;
constexpr uint16_t DHT_OFFLINE_FAILURE_COUNT = 8;
constexpr bool DHT11_ENABLED = true;

// Environment data is sent immediately when it changes, plus a periodic full
// refresh so a newly connected/recovering APP always receives a fresh snapshot.
constexpr uint32_t ENVIRONMENT_KEEPALIVE_MS = 1000;
constexpr size_t TELEMETRY_JSON_BUFFER_SIZE = 12288;
constexpr size_t TELEMETRY_JSON_ARENA_SIZE = 24576;

// UART link from GPS/MPU6050 node. Main RX <- node TX.
constexpr int PIN_NODE_RX = 15;
constexpr int PIN_NODE_TX = 16;
constexpr uint32_t NODE_LINK_BAUD = 460800;
constexpr uint32_t LIDAR_TIMEOUT_MS = 500;

constexpr uint16_t WS_PORT = 80;
constexpr uint16_t HTTP_PORT = 8080;
constexpr char FIRMWARE_VERSION[] = "1.8.0";

constexpr uint32_t COMMAND_TIMEOUT_MS = 750;
// Safety-critical: the APP sends a control heartbeat every 100 ms, so a 750 ms
// silence (7+ lost frames) or a closed control socket means the operator can no
// longer stop the car. The vehicle must then stop by itself; the APP cannot
// deliver a zero command over a link that is already gone.
constexpr bool ENABLE_LINK_FAILSAFE = true;

// Optional HMAC-SHA256 control-frame authentication. Define
// SMARTCAR_CONTROL_KEY in main_secrets.h (at least 16 characters, identical to
// the key entered in the APP settings) to require signed control frames.
// Leaving it undefined keeps the legacy unsigned protocol.
#ifndef SMARTCAR_CONTROL_KEY
#define SMARTCAR_CONTROL_KEY ""
#endif
constexpr char CONTROL_SHARED_KEY[] = SMARTCAR_CONTROL_KEY;
constexpr size_t CONTROL_SHARED_KEY_LENGTH = sizeof(CONTROL_SHARED_KEY) - 1;
static_assert(CONTROL_SHARED_KEY_LENGTH == 0 || CONTROL_SHARED_KEY_LENGTH >= 16,
              "SMARTCAR_CONTROL_KEY must be empty or at least 16 characters");
constexpr bool CONTROL_AUTH_REQUIRED = CONTROL_SHARED_KEY_LENGTH >= 16;
constexpr size_t CONTROL_JSON_MAX_BYTES = 512;
constexpr uint32_t NODE_TIMEOUT_MS = 500;
constexpr int32_t GPS_COURSE_MIN_SPEED_MMPS = 500;

// 10 kHz is the frequency used by the known-working L298N implementation and
// is less demanding on common clone modules than 20 kHz.
constexpr uint32_t MOTOR_PWM_FREQUENCY = 10000;
constexpr uint8_t MOTOR_PWM_RESOLUTION = 8;
// Speed and steering are ramped separately before mixing (see drive_mixer.h).
constexpr uint16_t MOTOR_ACCEL_PERCENT_PER_SECOND = 180;
constexpr uint16_t MOTOR_DECEL_PERCENT_PER_SECOND = 320;
constexpr uint16_t STEERING_RAMP_IN_PERCENT_PER_SECOND = 240;
constexpr uint16_t STEERING_RAMP_OUT_PERCENT_PER_SECOND = 480;
// Per-wheel safety slew on top of the command ramps (pivot starts, mode blends).
constexpr uint16_t WHEEL_ACCEL_PERCENT_PER_SECOND = 320;
constexpr uint16_t WHEEL_DECEL_PERCENT_PER_SECOND = 640;
// A wheel changing direction rests at zero this long; the other side keeps driving.
constexpr uint32_t MOTOR_REVERSE_GUARD_MS = 80;
constexpr int16_t MOTOR_OUTPUT_DEADBAND_PERCENT = 2;
constexpr float BATTERY_WARNING_V = 10.8f;
constexpr float BATTERY_CRITICAL_V = 9.8f;

// Differential steering calibration.
constexpr int16_t STEERING_DEADZONE_PERCENT = 4;
constexpr int16_t TURN_GAIN_LOW_SPEED_PERCENT = 130;
constexpr int16_t TURN_GAIN_HIGH_SPEED_PERCENT = 105;
// Below this |speed| the turn-on-the-spot law fades in continuously.
constexpr int16_t PIVOT_BLEND_SPEED_PERCENT = 25;
constexpr int16_t PIVOT_ACTIVATION_PERCENT = 12;
constexpr int16_t PIVOT_MIN_OUTPUT_PERCENT = 65;
// Adjust these later if the real car drifts on a straight command.
constexpr int16_t LEFT_MOTOR_TRIM_PERCENT = 100;
constexpr int16_t RIGHT_MOTOR_TRIM_PERCENT = 100;
