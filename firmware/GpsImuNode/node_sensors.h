#pragma once

#include <Arduino.h>
#include <Wire.h>

#include "node_config.h"
#include "sensor_node.h"  // reuse SensorNodePayload + crc16 frame format

class GpsNmeaParser {
 public:
  void reset();
  void poll(Stream& serial, uint32_t nowMs);
  void feed(char c, uint32_t nowMs);
  void fillGpsFields(SensorNodePayload& payload, uint32_t nowMs) const;
  bool courseUsable(uint32_t nowMs) const;
  float courseDeg() const { return courseDeg_; }
  uint32_t courseUpdatedAtMs() const { return courseUpdatedAtMs_; }
  uint32_t validSentenceCount() const { return validSentenceCount_; }
  uint16_t hdopCenti() const { return hdopCenti_; }

 private:
  static constexpr size_t LINE_CAPACITY = 160;
  char line_[LINE_CAPACITY] = {};
  size_t lineLength_ = 0;

  bool rmcFixValid_ = false;
  bool ggaFixValid_ = false;
  double latitude_ = 0.0;
  double longitude_ = 0.0;
  float altitudeM_ = 0.0f;
  float speedMps_ = 0.0f;
  float courseDeg_ = 0.0f;
  uint16_t satellites_ = 0;
  uint16_t hdopCenti_ = 0;
  uint32_t checksumErrors_ = 0;
  uint32_t validSentenceCount_ = 0;
  bool antennaOk_ = false;
  uint32_t lastSentenceMs_ = 0;
  uint32_t rmcUpdatedAtMs_ = 0;
  uint32_t ggaUpdatedAtMs_ = 0;
  uint32_t positionUpdatedAtMs_ = 0;
  uint32_t altitudeUpdatedAtMs_ = 0;
  uint32_t speedUpdatedAtMs_ = 0;
  uint32_t courseUpdatedAtMs_ = 0;

  bool parseLine(const char* line, uint32_t nowMs);
  bool verifyChecksum(const char* line) const;
  void parseRmc(const char* body, uint32_t nowMs);
  void parseGga(const char* body, uint32_t nowMs);
  void parseVtg(const char* body, uint32_t nowMs);
  void parseTxt(const char* body);
};

class Mpu6050Reader {
 public:
  bool begin();
  void update(uint32_t nowMs);
  void correctYawFromGps(float courseDeg);
  void fillImuFields(SensorNodePayload& payload, uint32_t nowMs) const;
  // Starts a gyro-bias + level calibration (car parked on level ground).
  void startUserCalibration(uint32_t nowMs);
  void fillCalibrationStatus(SensorNodeImuCalPayload& payload) const;
  bool calibrationRunning() const { return calState_ == IMU_CAL_RUNNING; }

 private:
  static constexpr uint8_t MPU_ADDR = 0x68;
  enum class WindowMode : uint8_t { NONE, BOOT, USER };

  uint32_t lastSampleMs_ = 0;
  float rollDeg_ = 0.0f;   // gravity attitude of the board, before level offset
  float pitchDeg_ = 0.0f;
  float yawRateDps_ = 0.0f;
  float yawDeg_ = 0.0f;
  float filteredAxg_ = 0.0f;
  float filteredAyg_ = 0.0f;
  float filteredAzg_ = 1.0f;
  float temperatureC_ = 0.0f;
  float gyroBiasDps_[3] = {0.0f, 0.0f, 0.0f};
  float levelRollDeg_ = 0.0f;
  float levelPitchDeg_ = 0.0f;
  float calTemperatureC_ = 0.0f;
  bool biasValid_ = false;
  bool levelValid_ = false;
  bool bootRefreshDone_ = false;
  bool flashLoaded_ = false;
  uint8_t biasSource_ = IMU_BIAS_NONE;
  uint16_t calibrationCount_ = 0;

  // Stationary window shared by the boot refresh and user calibration.
  WindowMode windowMode_ = WindowMode::NONE;
  uint16_t windowSamples_ = 0;
  double windowGyroSum_[3] = {0.0, 0.0, 0.0};
  double windowAccelSum_[3] = {0.0, 0.0, 0.0};
  double windowTempSum_ = 0.0;
  uint8_t calState_ = IMU_CAL_IDLE;
  uint8_t calFailReason_ = IMU_CAL_FAIL_NONE;
  uint8_t calProgress_ = 0;
  uint32_t calStartedMs_ = 0;

  uint16_t errors_ = 0;
  uint8_t consecutiveErrors_ = 0;
  uint32_t lastValidSampleMs_ = 0;
  uint32_t lastReinitAttemptMs_ = 0;
  bool initialized_ = false;
  bool attitudeInitialized_ = false;
  bool yawReferenced_ = false;
  bool readRaw(int16_t& ax, int16_t& ay, int16_t& az, int16_t& temp,
               int16_t& gx, int16_t& gy, int16_t& gz);
  void loadCalibration();
  void resetWindow();
  void feedWindow(uint32_t nowMs, const float gyro[3], const float accel[3]);
  void finishWindow();
  void failUserCalibration(uint8_t reason);
};

class NodeLink {
 public:
  NodeLink() : serial_(2) {}
  void begin();
  void send(const SensorNodePayload& payload);
  bool sendLidar(const SensorNodeLidarPayload& payload);
  // Returns a SENSOR_NODE_COMMAND_* received from the main board, or 0.
  uint8_t pollCommand();
  void sendImuCalibration(const SensorNodeImuCalPayload& payload);
  uint32_t droppedLidarFrames() const { return droppedLidarFrames_; }

 private:
  HardwareSerial serial_;
  uint8_t commandBuffer_[5] = {};
  uint8_t commandLength_ = 0;
  uint32_t droppedLidarFrames_ = 0;
  void sendFrame(uint8_t messageType, const void* payload, uint16_t payloadLength);
};
