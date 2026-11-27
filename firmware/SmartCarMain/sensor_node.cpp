#include "sensor_node.h"

#include <cstring>

uint16_t SensorNodeReceiver::crc16(const uint8_t* data, size_t length) {
  uint16_t crc = 0xFFFF;
  for (size_t i = 0; i < length; ++i) {
    crc ^= static_cast<uint16_t>(data[i]) << 8;
    for (uint8_t bit = 0; bit < 8; ++bit) crc = (crc & 0x8000U) ? static_cast<uint16_t>((crc << 1) ^ 0x1021U) : static_cast<uint16_t>(crc << 1);
  }
  return crc;
}

void SensorNodeReceiver::poll(Stream& serial, uint32_t nowMs) {
  size_t budget = 1024;
  while (budget-- > 0 && serial.available())
    consume(static_cast<uint8_t>(serial.read()), nowMs);
}

void SensorNodeReceiver::consume(uint8_t value, uint32_t nowMs) {
  if (buffered_ == 0 && value != FRAME_MAGIC_0) return;
  if (buffered_ == 1 && value != FRAME_MAGIC_1) {
    buffered_ = value == FRAME_MAGIC_0 ? 1 : 0;
    buffer_[0] = value;
    return;
  }
  buffer_[buffered_++] = value;
  if (buffered_ == 6) {
    const uint16_t payloadLength = static_cast<uint16_t>(buffer_[4] | (buffer_[5] << 8));
    if (payloadLength > MAX_PAYLOAD_SIZE) {
      snapshot_.protocolErrors++;
      snapshot_.protocolErrorAtMs = nowMs;
      buffered_ = 0;
      expectedFrameSize_ = 0;
      return;
    }
    expectedFrameSize_ = static_cast<size_t>(payloadLength) + 8U;
  }
  if (expectedFrameSize_ > 0 && buffered_ == expectedFrameSize_) {
    const uint16_t payloadLength = static_cast<uint16_t>(buffer_[4] | (buffer_[5] << 8));
    if (!parseFrame(payloadLength, nowMs)) snapshot_.crcErrors++;
    buffered_ = 0;
    expectedFrameSize_ = 0;
  }
}

bool SensorNodeReceiver::parseFrame(uint16_t payloadLength, uint32_t nowMs) {
  if (buffer_[2] != SENSOR_NODE_PROTOCOL_VERSION) {
    snapshot_.protocolErrors++;
    snapshot_.protocolErrorAtMs = nowMs;
    return false;
  }
  const size_t frameSize = static_cast<size_t>(payloadLength) + 8U;
  const uint16_t expected = static_cast<uint16_t>(
      buffer_[frameSize - 2] | (buffer_[frameSize - 1] << 8));
  if (crc16(buffer_ + 2, frameSize - 4) != expected) return false;

  if (buffer_[3] == SENSOR_NODE_MESSAGE_TYPE &&
      payloadLength == sizeof(SensorNodePayload)) {
    SensorNodePayload incoming = {};
    memcpy(&incoming, buffer_ + 6, sizeof(SensorNodePayload));
    if (snapshot_.haveSequence) {
      const uint32_t delta = incoming.sequence - snapshot_.lastSequence;
      if (delta == 0) snapshot_.duplicateFrames++;
      else if (delta > 1 && delta < 0x80000000UL) snapshot_.sequenceGaps += delta - 1;
    }
    snapshot_.lastSequence = incoming.sequence;
    snapshot_.haveSequence = true;
    snapshot_.data = incoming;
    snapshot_.receivedAtMs = nowMs;
    snapshot_.framesOk++;
    snapshot_.online = true;
    return true;
  }
  if (buffer_[3] == SENSOR_NODE_LIDAR_MESSAGE_TYPE &&
      payloadLength == sizeof(SensorNodeLidarPayload)) {
    memcpy(&lidarSnapshot_.data, buffer_ + 6, sizeof(SensorNodeLidarPayload));
    lidarSnapshot_.receivedAtMs = nowMs;
    lidarSnapshot_.framesOk++;
    lidarSnapshot_.online = true;
    return true;
  }
  if (buffer_[3] == SENSOR_NODE_IMU_CAL_MESSAGE_TYPE &&
      payloadLength == sizeof(SensorNodeImuCalPayload)) {
    memcpy(&imuCalSnapshot_.data, buffer_ + 6, sizeof(SensorNodeImuCalPayload));
    imuCalSnapshot_.receivedAtMs = nowMs;
    imuCalSnapshot_.framesOk++;
    return true;
  }
  snapshot_.protocolErrors++;
  snapshot_.protocolErrorAtMs = nowMs;
  return false;
}
