#pragma once
#include "sil_core.h"
#include "esp_wifi.h"
typedef enum { WIFI_OFF = 0, WIFI_STA = 1, WIFI_AP = 2, WIFI_AP_STA = 3 } wifi_mode_t;
typedef enum { WIFI_POWER_19_5dBm = 78, WIFI_POWER_8_5dBm = 34 } wifi_power_t;
class WiFiClass {
 public:
  bool mode(wifi_mode_t mode);
  wifi_mode_t getMode() { return mode_; }
  void setSleep(bool) {}
  bool setTxPower(wifi_power_t) { return true; }
  bool softAPConfig(IPAddress local, IPAddress gateway, IPAddress subnet);
  bool softAP(const char* ssid, const char* password = nullptr, int channel = 1, int hidden = 0, int maxConnections = 4);
  bool softAPdisconnect(bool wifiOff = false);
  IPAddress softAPIP();
  uint8_t softAPgetStationNum();
 private:
  wifi_mode_t mode_ = WIFI_OFF;
  IPAddress apIp_ = IPAddress(192, 168, 4, 1);
};
extern WiFiClass WiFi;
