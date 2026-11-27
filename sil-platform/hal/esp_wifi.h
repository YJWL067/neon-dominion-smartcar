#pragma once
#include <stdint.h>
typedef int esp_err_t;
typedef enum { WIFI_IF_STA = 0, WIFI_IF_AP = 1 } wifi_interface_t;
typedef enum { WIFI_BW_HT20 = 1, WIFI_BW_HT40 = 2 } wifi_bandwidth_t;
#define WIFI_PROTOCOL_11B 1
#define WIFI_PROTOCOL_11G 2
#define WIFI_PROTOCOL_11N 4
inline esp_err_t esp_wifi_set_bandwidth(wifi_interface_t, wifi_bandwidth_t) { return 0; }
inline esp_err_t esp_wifi_set_protocol(wifi_interface_t, uint8_t) { return 0; }
