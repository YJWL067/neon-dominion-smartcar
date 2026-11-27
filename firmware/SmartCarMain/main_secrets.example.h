#pragma once

// Copy this file to main_secrets.h and set a unique password before building.
constexpr char WIFI_SSID[] = "CAR-WIFI";
constexpr char WIFI_PASSWORD[] = "CHANGE_ME_TO_A_UNIQUE_PASSWORD";

// Optional but recommended: require HMAC-signed control frames. Use a random
// string of at least 16 characters and enter the same value in the APP under
// 设置 → 控制认证密钥. Remove this line to keep the unsigned legacy protocol.
#define SMARTCAR_CONTROL_KEY "CHANGE_ME_TO_A_RANDOM_CONTROL_KEY"
