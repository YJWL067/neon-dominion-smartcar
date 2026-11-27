#pragma once

#include <Arduino.h>

#include "node_config.h"
#include "sensor_node.h"

class Ld14Lidar {
 public:
  void poll(Stream& serial, uint32_t nowMs);
  bool takeFrame(SensorNodeLidarPayload& output);
  uint32_t validPackets() const { return validPackets_; }
  uint32_t crcErrors() const { return crcErrors_; }

 private:
  static constexpr uint8_t PACKET_SIZE = 47;
  static constexpr uint8_t POINTS_PER_PACKET = 12;
  uint8_t packet_[PACKET_SIZE] = {};
  uint8_t buffered_ = 0;
  SensorNodeLidarPayload active_ = {};
  SensorNodeLidarPayload ready_ = {};
  uint32_t nextFrameId_ = 1;
  uint32_t validPackets_ = 0;
  uint32_t crcErrors_ = 0;
  uint16_t previousDistanceMm_[SENSOR_NODE_LIDAR_POINT_COUNT] = {};
  // Consecutive large-jump rejections per bin; a persistent jump is real.
  uint8_t jumpRejectStreak_[SENSOR_NODE_LIDAR_POINT_COUNT] = {};
  uint16_t activeBins_ = 0;
  uint16_t lastStartAngleCdeg_ = 0;
  bool havePacket_ = false;
  bool frameReady_ = false;

  void consume(uint8_t value, uint32_t nowMs);
  bool parsePacket(uint32_t nowMs);
  void finishFrame(uint32_t nowMs);
  void clearActive();
  static uint8_t crc8(const uint8_t* data, size_t length);
  static uint16_t readLe16(const uint8_t* data);
};
