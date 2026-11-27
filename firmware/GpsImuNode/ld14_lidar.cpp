#include "ld14_lidar.h"

#include <math.h>
#include <string.h>

static_assert(LD14_BIN_COUNT == SENSOR_NODE_LIDAR_POINT_COUNT,
              "LD14 bin count must match the board-link payload");

namespace {
float normalizeDegrees(float angle) {
  while (angle >= 360.0f) angle -= 360.0f;
  while (angle < 0.0f) angle += 360.0f;
  return angle;
}
}

uint16_t Ld14Lidar::readLe16(const uint8_t* data) {
  return static_cast<uint16_t>(data[0] | (static_cast<uint16_t>(data[1]) << 8));
}

uint8_t Ld14Lidar::crc8(const uint8_t* data, size_t length) {
  uint8_t crc = 0;
  while (length-- > 0) {
    crc ^= *data++;
    for (uint8_t bit = 0; bit < 8; ++bit) {
      crc = (crc & 0x80U) ? static_cast<uint8_t>((crc << 1) ^ 0x4DU)
                          : static_cast<uint8_t>(crc << 1);
    }
  }
  return crc;
}

void Ld14Lidar::poll(Stream& serial, uint32_t nowMs) {
  uint16_t budget = LD14_POLL_BYTE_BUDGET;
  while (budget-- > 0 && serial.available()) {
    consume(static_cast<uint8_t>(serial.read()), nowMs);
  }
}

void Ld14Lidar::consume(uint8_t value, uint32_t nowMs) {
  if (buffered_ == 0 && value != 0x54U) return;
  if (buffered_ == 1 && value != 0x2CU) {
    buffered_ = value == 0x54U ? 1 : 0;
    packet_[0] = value;
    return;
  }
  packet_[buffered_++] = value;
  if (buffered_ < PACKET_SIZE) return;
  if (!parsePacket(nowMs)) crcErrors_++;
  buffered_ = 0;
}

bool Ld14Lidar::parsePacket(uint32_t nowMs) {
  if (crc8(packet_, PACKET_SIZE - 1) != packet_[PACKET_SIZE - 1]) return false;

  const uint16_t speedDps = readLe16(packet_ + 2);
  const uint16_t startCdeg = static_cast<uint16_t>(readLe16(packet_ + 4) % 36000U);
  const uint16_t endCdeg = static_cast<uint16_t>(readLe16(packet_ + 42) % 36000U);
  const uint16_t lidarTimestamp = readLe16(packet_ + 44);
  if (speedDps < 360U || speedDps > 7200U) return false;

  // A falling start angle marks the beginning of a new physical revolution.
  // Publish the completed revolution before adding points from the next one.
  if (havePacket_ && startCdeg + 1800U < lastStartAngleCdeg_) finishFrame(nowMs);
  havePacket_ = true;
  lastStartAngleCdeg_ = startCdeg;
  validPackets_++;

  const uint32_t spanCdeg =
      (static_cast<uint32_t>(endCdeg) + 36000U - startCdeg) % 36000U;
  for (uint8_t index = 0; index < POINTS_PER_PACKET; ++index) {
    const uint8_t* point = packet_ + 6 + index * 3;
    const uint16_t distance = readLe16(point);
    const uint8_t confidence = point[2];
    if (distance < LD14_MIN_DISTANCE_MM || distance > LD14_MAX_DISTANCE_MM ||
        confidence < LD14_MIN_CONFIDENCE) continue;

    float angle = startCdeg / 100.0f +
        (spanCdeg / 100.0f) * index / (POINTS_PER_PACKET - 1);
    angle = normalizeDegrees(angle + LD14_MOUNT_ANGLE_OFFSET_DEG);

    // LDROBOT SDK correction: move the optical origin to the rotation centre.
    const float x = distance + 5.9f;
    const float y = distance * 0.11923f - 20.14f;
    angle = normalizeDegrees(angle - atan2f(y, x) * 180.0f / PI);
    const uint16_t bin = static_cast<uint16_t>(lroundf(angle / 2.0f)) %
        SENSOR_NODE_LIDAR_POINT_COUNT;
    uint16_t previous = previousDistanceMm_[bin];
    if (previous != 0 && abs(static_cast<int32_t>(distance) - previous) >
            LD14_NEIGHBOR_REJECT_MM && confidence < 80U) {
      // Reject an isolated low-confidence jump as sparkle. Previously the
      // reference never moved on rejection, so a real obstacle appearing with
      // weak returns (dark/angled surface) stayed filtered out forever.
      if (jumpRejectStreak_[bin] < LD14_JUMP_ACCEPT_AFTER) {
        jumpRejectStreak_[bin]++;
        continue;
      }
      // The jump persisted: accept it and restart filtering from the new value.
      previous = 0;
    }
    jumpRejectStreak_[bin] = 0;
    // Confidence-weighted temporal filtering suppresses single-frame sparkle
    // while retaining fast movement from strong returns.
    uint16_t filteredDistance = distance;
    if (previous != 0) {
      const uint8_t currentWeight = confidence >= 120U ? 3U : 2U;
      filteredDistance = static_cast<uint16_t>(
          (static_cast<uint32_t>(distance) * currentWeight + previous) /
          (currentWeight + 1U));
    }
    previousDistanceMm_[bin] = filteredDistance;
    if (active_.distanceMm[bin] == 0) activeBins_++;
    if (active_.distanceMm[bin] == 0 || confidence >= active_.confidence[bin]) {
      active_.distanceMm[bin] = filteredDistance;
      active_.confidence[bin] = confidence;
    }
  }

  active_.lidarTimestampMs = lidarTimestamp;
  active_.speedDps = speedDps;
  active_.frequencyCentiHz = static_cast<uint16_t>(
      constrain(lroundf(speedDps * 100.0f / 360.0f), 0L, 65535L));
  active_.packetErrors = static_cast<uint16_t>(
      crcErrors_ > UINT16_MAX ? UINT16_MAX : crcErrors_);
  return true;
}

void Ld14Lidar::finishFrame(uint32_t nowMs) {
  // Reject startup fragments and badly damaged revolutions.
  if (activeBins_ >= 24U) {
    active_.frameId = nextFrameId_++;
    active_.capturedAtMs = nowMs;
    active_.pointCount = activeBins_;
    ready_ = active_;
    frameReady_ = true;
  }
  clearActive();
}

void Ld14Lidar::clearActive() {
  memset(&active_, 0, sizeof(active_));
  activeBins_ = 0;
}

bool Ld14Lidar::takeFrame(SensorNodeLidarPayload& output) {
  if (!frameReady_) return false;
  output = ready_;
  frameReady_ = false;
  return true;
}
