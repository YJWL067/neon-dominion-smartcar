#pragma once

#include <Arduino.h>

// v10: flags bit7 now means "IMU yaw referenced to GPS course" (was a
// duplicate of bit5). Both boards must run the same protocol version.
constexpr uint8_t SENSOR_NODE_PROTOCOL_VERSION = 10;
constexpr uint8_t SENSOR_NODE_MESSAGE_TYPE = 1;
constexpr uint8_t SENSOR_NODE_LIDAR_MESSAGE_TYPE = 2;
// Added in node 1.8.0 without a version bump: an older main board counts it as
// a protocol error, an older node simply never sends it.
constexpr uint8_t SENSOR_NODE_IMU_CAL_MESSAGE_TYPE = 3;
constexpr uint16_t SENSOR_NODE_LIDAR_POINT_COUNT = 180;
constexpr uint8_t SENSOR_NODE_COMMAND_MAGIC_0 = 0xC3;
constexpr uint8_t SENSOR_NODE_COMMAND_MAGIC_1 = 0x3C;
constexpr uint8_t SENSOR_NODE_COMMAND_ENTER_OTA_AP = 1;
constexpr uint8_t SENSOR_NODE_COMMAND_EXIT_OTA_AP = 2;
// Measure gyro bias and mounting tilt while the car stands still on level
// ground, then store both in the node's flash (node 1.8.0+).
constexpr uint8_t SENSOR_NODE_COMMAND_CALIBRATE_IMU = 3;

enum SensorNodeImuCalState : uint8_t {
  IMU_CAL_IDLE = 0,
  IMU_CAL_RUNNING = 1,
  IMU_CAL_SUCCEEDED = 2,
  IMU_CAL_FAILED = 3,
};

enum SensorNodeImuCalFailure : uint8_t {
  IMU_CAL_FAIL_NONE = 0,
  IMU_CAL_FAIL_MOVING = 1,      // never stayed still for a whole window
  IMU_CAL_FAIL_TILTED = 2,      // more than IMU_LEVEL_MAX_TILT_DEG off level
  IMU_CAL_FAIL_BIAS_RANGE = 3,  // gyro bias implausibly large
  IMU_CAL_FAIL_IMU_OFFLINE = 4,
};

enum SensorNodeImuBiasSource : uint8_t {
  IMU_BIAS_NONE = 0,
  IMU_BIAS_FLASH = 1,  // loaded from flash, not yet refreshed this boot
  IMU_BIAS_BOOT = 2,   // re-measured automatically while parked after boot
  IMU_BIAS_USER = 3,   // measured by an explicit calibration this boot
};

#pragma pack(push, 1)
struct SensorNodePayload {
  uint32_t uptimeMs;
  uint32_t sequence;
  uint32_t firmwareVersionCode;
  uint32_t heapSizeBytes;
  uint32_t freeHeapBytes;
  uint32_t minFreeHeapBytes;
  int32_t latitudeE7;
  int32_t longitudeE7;
  int32_t altitudeMm;
  int32_t speedMmps;
  uint16_t headingCdeg;
  int16_t rollCdeg;
  int16_t pitchCdeg;
  int16_t yawRateCdegps;
  uint16_t yawCdeg;
  uint16_t satellites;
  uint16_t gpsErrors;
  uint16_t imuErrors;
  uint16_t gpsHdopCenti;
  uint16_t lidarDroppedFrames;
  uint32_t gpsBaud;
  uint8_t resetReason;
  // bit0=GPS fix, bit1=antenna OK, bit2=GPS course usable,
  // bit3=altitude fresh, bit4=NMEA stream fresh, bit5=IMU valid,
  // bit6=node OTA AP active, bit7=IMU yaw referenced to GPS course.
  uint8_t flags;
};

// Sent at 4 Hz (10 Hz while a calibration runs).
struct SensorNodeImuCalPayload {
  uint8_t state;             // SensorNodeImuCalState of the last user calibration
  uint8_t progressPercent;
  uint8_t failReason;        // SensorNodeImuCalFailure
  uint8_t biasSource;        // SensorNodeImuBiasSource
  int16_t gyroBiasMdps[3];   // x, y, z in milli-deg/s
  int16_t levelRollCdeg;     // mounting tilt subtracted from roll
  int16_t levelPitchCdeg;    // mounting tilt subtracted from pitch
  int16_t temperatureCdeg;   // MPU6050 die temperature now
  int16_t calTemperatureCdeg;  // die temperature at the stored calibration
  uint16_t calibrationCount;   // user calibrations written to flash
  uint8_t levelValid;          // 1 when a level calibration is stored
  uint8_t reserved;
};

struct SensorNodeLidarPayload {
  uint32_t frameId;
  uint32_t capturedAtMs;
  uint16_t lidarTimestampMs;
  uint16_t speedDps;
  uint16_t frequencyCentiHz;
  uint16_t pointCount;
  uint16_t packetErrors;
  uint16_t distanceMm[SENSOR_NODE_LIDAR_POINT_COUNT];
  uint8_t confidence[SENSOR_NODE_LIDAR_POINT_COUNT];
};
#pragma pack(pop)

struct SensorNodeSnapshot {
  SensorNodePayload data = {};
  uint32_t receivedAtMs = 0;
  uint32_t crcErrors = 0;
  uint32_t protocolErrors = 0;
  uint32_t protocolErrorAtMs = 0;
  uint32_t framesOk = 0;
  uint32_t sequenceGaps = 0;
  uint32_t duplicateFrames = 0;
  uint32_t lastSequence = 0;
  bool haveSequence = false;
  bool online = false;
};

struct SensorNodeImuCalSnapshot {
  SensorNodeImuCalPayload data = {};
  uint32_t receivedAtMs = 0;
  uint32_t framesOk = 0;
};

struct SensorNodeLidarSnapshot {
  SensorNodeLidarPayload data = {};
  uint32_t receivedAtMs = 0;
  uint32_t framesOk = 0;
  uint32_t crcErrors = 0;
  bool online = false;
};

class SensorNodeReceiver {
 public:
  void poll(Stream& serial, uint32_t nowMs);
  const SensorNodeSnapshot& snapshot() const { return snapshot_; }
  const SensorNodeLidarSnapshot& lidarSnapshot() const { return lidarSnapshot_; }
  const SensorNodeImuCalSnapshot& imuCalSnapshot() const { return imuCalSnapshot_; }

 private:
  static constexpr uint8_t FRAME_MAGIC_0 = 0xA5;
  static constexpr uint8_t FRAME_MAGIC_1 = 0x5A;
  static constexpr size_t MAX_PAYLOAD_SIZE = sizeof(SensorNodeLidarPayload);
  static constexpr size_t MAX_FRAME_SIZE = 2 + 1 + 1 + 2 + MAX_PAYLOAD_SIZE + 2;
  uint8_t buffer_[MAX_FRAME_SIZE] = {};
  size_t buffered_ = 0;
  size_t expectedFrameSize_ = 0;
  SensorNodeSnapshot snapshot_;
  SensorNodeLidarSnapshot lidarSnapshot_;
  SensorNodeImuCalSnapshot imuCalSnapshot_;

  void consume(uint8_t value, uint32_t nowMs);
  bool parseFrame(uint16_t payloadLength, uint32_t nowMs);
  static uint16_t crc16(const uint8_t* data, size_t length);
};
