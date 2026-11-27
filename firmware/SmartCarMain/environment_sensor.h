#pragma once

#include <Arduino.h>
#include <freertos/FreeRTOS.h>
#include <freertos/task.h>

struct EnvironmentSnapshot {
  float batteryVoltage = 0.0f;
  float batteryAdcVoltage = 0.0f;
  int temperatureC = 0;
  int humidityPercent = 0;
  bool voltageValid = false;
  bool dhtValid = false;
  uint32_t dhtErrors = 0;
  uint16_t dhtConsecutiveErrors = 0;
  uint32_t dhtLastValidAtMs = 0;
  uint32_t sampledAtMs = 0;
};

class EnvironmentSensor {
 public:
  void begin();
  void update(uint32_t nowMs);
  EnvironmentSnapshot snapshot() const;

 private:
  static void dhtTaskEntry(void* context);
  void dhtTaskLoop();
  void sampleDht(uint32_t nowMs);

  EnvironmentSnapshot snapshot_;
  mutable portMUX_TYPE snapshotMux_ = portMUX_INITIALIZER_UNLOCKED;
  float filteredBatteryVoltage_ = 0.0f;
  uint32_t lastBatteryReadMs_ = 0;
  uint32_t lastDhtReadMs_ = 0;
  TaskHandle_t dhtTaskHandle_ = nullptr;
  bool firstBatteryRead_ = true;
  bool firstDhtRead_ = true;
};
