#include "protocol.h"
#include <WiFi.h>
#include <cstddef>
#include <cstring>
#include <esp_system.h>
#include <mbedtls/md.h>

namespace {
class FixedTelemetryAllocator final : public ArduinoJson::Allocator {
 public:
  void reset() {
    used_ = 0;
    overflowed_ = false;
  }

  bool overflowed() const { return overflowed_; }

  void* allocate(size_t size) override {
    if (size == 0) return nullptr;
    constexpr size_t alignment = alignof(std::max_align_t);
    const uintptr_t base = reinterpret_cast<uintptr_t>(arena_);
    const uintptr_t cursor = base + used_;
    const uintptr_t payload =
        (cursor + sizeof(BlockHeader) + alignment - 1) & ~(alignment - 1);
    const size_t nextUsed = static_cast<size_t>(payload + size - base);
    if (nextUsed > sizeof(arena_)) {
      overflowed_ = true;
      return nullptr;
    }
    auto* header = reinterpret_cast<BlockHeader*>(payload - sizeof(BlockHeader));
    header->size = size;
    used_ = nextUsed;
    return reinterpret_cast<void*>(payload);
  }

  void deallocate(void*) override {
    // The whole arena is reclaimed together by reset().
  }

  void* reallocate(void* ptr, size_t newSize) override {
    if (!ptr) return allocate(newSize);
    if (newSize == 0) return nullptr;
    auto* header = reinterpret_cast<BlockHeader*>(
        reinterpret_cast<uintptr_t>(ptr) - sizeof(BlockHeader));
    if (newSize <= header->size) {
      header->size = newSize;
      return ptr;
    }
    void* replacement = allocate(newSize);
    if (replacement) memcpy(replacement, ptr, header->size);
    return replacement;
  }

 private:
  struct BlockHeader { size_t size; };
  alignas(std::max_align_t) uint8_t arena_[TELEMETRY_JSON_ARENA_SIZE] = {};
  size_t used_ = 0;
  bool overflowed_ = false;
};
}

VehicleCommand parseCommand(const char* json, uint32_t nowMs) {
  VehicleCommand cmd;
  cmd.receivedAtMs = nowMs;
  if (!json || !json[0]) return cmd;

  static JsonDocument doc;
  doc.clear();
  DeserializationError err = deserializeJson(doc, json);
  if (err) return cmd;

  if (!doc.containsKey("vx") && !doc.containsKey("vy") &&
      !doc.containsKey("emergency_stop")) return cmd;

  // vx: forward/back speed (-100..100), vy: steering (-100..100)
  // Existing app sends {"vx":±100,"vy":±100,"buzzer":0/1,"mode":N}
  if (doc.containsKey("vx")) cmd.speed = static_cast<int16_t>(doc["vx"].as<int>());
  if (doc.containsKey("vy")) cmd.steering = static_cast<int16_t>(doc["vy"].as<int>());
  if (doc.containsKey("buzzer")) cmd.buzzer = doc["buzzer"].as<int>() != 0;
  if (doc.containsKey("mode")) cmd.mode = static_cast<uint8_t>(doc["mode"].as<int>());
  if (doc.containsKey("session_id") && doc.containsKey("command_seq")) {
    cmd.sessionId = doc["session_id"].as<uint32_t>();
    cmd.sequence = doc["command_seq"].as<uint32_t>();
    cmd.hasSequence = true;
  }
  if (doc.containsKey("emergency_stop")) {
    cmd.hasEmergencyState = true;
    cmd.emergencyStop = doc["emergency_stop"].as<bool>();
  }
  cmd.estopRelease = doc["estop_release"].as<bool>();
  const char* authAlg = doc["auth_alg"] | "";
  const char* authHmac = doc["auth_hmac"] | "";
  if (strcmp(authAlg, "HMAC-SHA256") == 0 && strlen(authHmac) == 64) {
    cmd.hasAuth = true;
    memcpy(cmd.authHmac, authHmac, 64);
    cmd.authHmac[64] = '\0';
  }
  const int canonicalLength = snprintf(
      cmd.canonical, sizeof(cmd.canonical), "%lu:%lld:%ld:%ld:%ld:%ld:%s:%s",
      static_cast<unsigned long>(doc["session_id"].as<uint32_t>()),
      static_cast<long long>(doc["command_seq"].as<int64_t>()),
      static_cast<long>(doc["vx"].as<long>()),
      static_cast<long>(doc["vy"].as<long>()),
      static_cast<long>(doc["buzzer"].as<long>()),
      static_cast<long>(doc["mode"].as<long>()),
      cmd.emergencyStop ? "true" : "false",
      cmd.estopRelease ? "true" : "false");
  if (canonicalLength <= 0 ||
      static_cast<size_t>(canonicalLength) >= sizeof(cmd.canonical)) {
    cmd.hasAuth = false;
    cmd.canonical[0] = '\0';
  }
  cmd.valid = true;
  return cmd;
}

bool verifyControlFrame(const VehicleCommand& command, const char* nonce,
                        const char* key, size_t keyLength) {
  return command.hasAuth &&
      verifyNonceHmac(nonce, command.canonical, command.authHmac, key, keyLength);
}

bool verifyNonceHmac(const char* nonce, const char* body, const char* hexMac,
                     const char* key, size_t keyLength) {
  if (!body || !body[0] || !nonce || !nonce[0] || !hexMac ||
      strlen(hexMac) != 64 || !key || keyLength == 0) {
    return false;
  }
  char message[192];
  const int messageLength = snprintf(message, sizeof(message), "%s|%s", nonce, body);
  if (messageLength <= 0 || static_cast<size_t>(messageLength) >= sizeof(message)) {
    return false;
  }
  uint8_t digest[32] = {};
  const mbedtls_md_info_t* info = mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
  const bool computed = info != nullptr &&
      mbedtls_md_hmac(info, reinterpret_cast<const unsigned char*>(key), keyLength,
                      reinterpret_cast<const unsigned char*>(message),
                      static_cast<size_t>(messageLength), digest) == 0;
  static const char digits[] = "0123456789abcdef";
  uint8_t difference = computed ? 0 : 1;
  for (size_t i = 0; i < sizeof(digest); ++i) {
    difference |= static_cast<uint8_t>(hexMac[i * 2] ^ digits[digest[i] >> 4]);
    difference |= static_cast<uint8_t>(hexMac[i * 2 + 1] ^ digits[digest[i] & 0x0f]);
  }
  memset(digest, 0, sizeof(digest));
  memset(message, 0, sizeof(message));
  return difference == 0;
}

size_t buildTelemetry(char* output, size_t outputCapacity,
                      const SensorNodeSnapshot& node,
                      const SensorNodeLidarSnapshot& lidar,
                      const SensorNodeImuCalSnapshot& imuCal,
                      bool includeLidar,
                      const VehicleCommand& command,
                      const EnvironmentSnapshot& environment,
                      const StatusLedSnapshot& statusLed,
                      bool includeEnvironment,
                      bool includeMedium,
                      bool includeSlow,
                      int16_t leftPct, int16_t rightPct,
                      bool vehicleEmergencyLatched,
                      bool motorDriverReady,
                      uint32_t acceptedCommands,
                      uint32_t rejectedCommands) {
  if (!output || outputCapacity == 0) return 0;
  // Both the document arena and serialized output are fixed arrays. This keeps
  // the high-rate path off the heap and avoids long-term heap fragmentation.
  static FixedTelemetryAllocator allocator;
  static JsonDocument doc(&allocator);
  doc.clear();
  allocator.reset();
  doc["type"] = "smartcar_telemetry";

  const uint32_t nowMs = millis();
  const bool nodeAlive = node.framesOk > 0 &&
      static_cast<uint32_t>(nowMs - node.receivedAtMs) <= NODE_TIMEOUT_MS;

  const auto& d = node.data;
  const bool gpsValid = nodeAlive && (d.flags & 0x01U) != 0;
  const bool gpsCourseValid = gpsValid && (d.flags & 0x04U) != 0 &&
      d.speedMmps >= GPS_COURSE_MIN_SPEED_MMPS;
  if (includeMedium) {
    JsonObject gpsObj = doc["gps"].to<JsonObject>();
    gpsObj["valid"] = gpsValid;
    gpsObj["latitude"] = d.latitudeE7 / 1e7;
    gpsObj["longitude"] = d.longitudeE7 / 1e7;
    gpsObj["altitude_m"] = d.altitudeMm / 1000.0;
    gpsObj["speed_mps"] = d.speedMmps / 1000.0;
    gpsObj["course_deg"] = d.headingCdeg / 100.0;
    gpsObj["course_valid"] = gpsCourseValid;
    gpsObj["satellites"] = d.satellites;
    gpsObj["hdop"] = d.gpsHdopCenti > 0 ? d.gpsHdopCenti / 100.0f : 0.0f;
    gpsObj["data_fresh"] = nodeAlive && (d.flags & 0x10U) != 0;
    gpsObj["altitude_valid"] = gpsValid && (d.flags & 0x08U) != 0;
    gpsObj["antenna_ok"] = (d.flags & 0x02U) != 0;
    gpsObj["node_online"] = nodeAlive;
    gpsObj["gps_errors"] = d.gpsErrors;
    gpsObj["link_crc_errors"] = node.crcErrors;
  }

  JsonObject imuObj = doc["imu"].to<JsonObject>();
  imuObj["roll"] = d.rollCdeg / 100.0;
  imuObj["pitch"] = d.pitchCdeg / 100.0;
  imuObj["yaw_rate"] = d.yawRateCdegps / 100.0;
  imuObj["yaw"] = d.yawCdeg / 100.0;
  imuObj["imu_errors"] = d.imuErrors;
  const bool imuValid = nodeAlive && (d.flags & 0x20U) != 0;
  imuObj["valid"] = imuValid;
  // Integrated MPU6050 yaw starts at an arbitrary boot orientation; it is a
  // usable compass heading only after the node anchored it to a GPS course.
  const bool yawReferenced = imuValid && (d.flags & 0x80U) != 0;
  imuObj["yaw_referenced"] = yawReferenced;
  // Calibration status (node 1.8.0+). Sent with the 10 Hz tier, which is
  // fast enough for the progress bar while a calibration runs.
  const bool calFresh = imuCal.framesOk > 0 &&
      static_cast<uint32_t>(nowMs - imuCal.receivedAtMs) <= 2 * NODE_TIMEOUT_MS;
  if (includeMedium && calFresh) {
    const SensorNodeImuCalPayload& c = imuCal.data;
    static const char* const kCalStates[] = {"idle", "running", "ok", "failed"};
    static const char* const kCalFailures[] = {"", "moving", "tilted", "bias_range", "imu_offline"};
    static const char* const kBiasSources[] = {"none", "flash", "boot", "user"};
    JsonObject calObj = imuObj["cal"].to<JsonObject>();
    calObj["state"] = c.state < 4 ? kCalStates[c.state] : "idle";
    calObj["progress"] = c.progressPercent;
    calObj["error"] = c.failReason < 5 ? kCalFailures[c.failReason] : "unknown";
    calObj["bias_source"] = c.biasSource < 4 ? kBiasSources[c.biasSource] : "none";
    JsonArray bias = calObj["gyro_bias_dps"].to<JsonArray>();
    for (int axis = 0; axis < 3; ++axis) bias.add(c.gyroBiasMdps[axis] / 1000.0);
    calObj["level_valid"] = c.levelValid != 0;
    calObj["level_roll"] = c.levelRollCdeg / 100.0;
    calObj["level_pitch"] = c.levelPitchCdeg / 100.0;
    calObj["temp_c"] = c.temperatureCdeg / 100.0;
    calObj["cal_temp_c"] = c.calTemperatureCdeg / 100.0;
    calObj["count"] = c.calibrationCount;
  }

  JsonObject navigationObj = doc["navigation"].to<JsonObject>();
  navigationObj["heading_deg"] = gpsCourseValid ? d.headingCdeg / 100.0 :
      (yawReferenced ? d.yawCdeg / 100.0 : 0.0);
  navigationObj["heading_source"] = gpsCourseValid ? "GPS" : (yawReferenced ? "MPU6050" : "NONE");
  navigationObj["heading_valid"] = gpsCourseValid || yawReferenced;
  navigationObj["altitude_m"] = d.altitudeMm / 1000.0;

  if (includeLidar) {
    JsonObject lidarObj = doc["lidar"].to<JsonObject>();
    const auto& scan = lidar.data;
    const bool lidarAlive = lidar.framesOk > 0 &&
        static_cast<uint32_t>(nowMs - lidar.receivedAtMs) <= LIDAR_TIMEOUT_MS;
    lidarObj["connected"] = lidarAlive;
    lidarObj["frame_id"] = scan.frameId;
    lidarObj["timestamp_ms"] = scan.capturedAtMs;
    lidarObj["age_ms"] = lidar.framesOk > 0
        ? static_cast<uint32_t>(nowMs - lidar.receivedAtMs) : 0;
    lidarObj["speed_dps"] = scan.speedDps;
    lidarObj["frequency_hz"] = scan.frequencyCentiHz / 100.0;
    lidarObj["packet_errors"] = scan.packetErrors;
    JsonArray points = lidarObj["points"].to<JsonArray>();
    if (lidarAlive) {
      for (uint16_t index = 0; index < SENSOR_NODE_LIDAR_POINT_COUNT; ++index) {
        if (scan.distanceMm[index] == 0) continue;
        JsonArray point = points.add<JsonArray>();
        point.add(index * 2.0f);
        point.add(scan.distanceMm[index]);
        point.add(scan.confidence[index]);
      }
    }
  }

  if (includeEnvironment) {
    JsonObject environmentObj = doc["environment"].to<JsonObject>();
    environmentObj["battery_voltage"] = environment.batteryVoltage;
    environmentObj["battery_adc_voltage"] = environment.batteryAdcVoltage;
    environmentObj["voltage_valid"] = environment.voltageValid;
    environmentObj["temperature_c"] = environment.temperatureC;
    environmentObj["humidity_percent"] = environment.humidityPercent;
    environmentObj["dht_valid"] = environment.dhtValid;
    environmentObj["dht_errors"] = environment.dhtErrors;
    environmentObj["dht_consecutive_errors"] = environment.dhtConsecutiveErrors;
    environmentObj["dht_last_valid_at_ms"] = environment.dhtLastValidAtMs;
    environmentObj["dht_age_ms"] = environment.dhtLastValidAtMs > 0
        ? static_cast<uint32_t>(millis() - environment.dhtLastValidAtMs) : 0;
    environmentObj["sampled_at_ms"] = environment.sampledAtMs;
  }

  if (includeSlow) {
    JsonObject systemObj = doc["system"].to<JsonObject>();
    systemObj["uptime_ms"] = nowMs;
    systemObj["heap_size_bytes"] = ESP.getHeapSize();
    systemObj["free_heap_bytes"] = ESP.getFreeHeap();
    systemObj["min_free_heap_bytes"] = ESP.getMinFreeHeap();
    systemObj["wifi_clients"] = WiFi.softAPgetStationNum();
    systemObj["reset_reason"] = static_cast<uint8_t>(esp_reset_reason());
    systemObj["battery_warning"] = environment.voltageValid &&
        environment.batteryVoltage <= BATTERY_WARNING_V;
    systemObj["battery_critical"] = environment.voltageValid &&
        environment.batteryVoltage <= BATTERY_CRITICAL_V;

    JsonObject statusLedObj = doc["status_led"].to<JsonObject>();
    statusLedObj["state"] = statusLed.state;
    statusLedObj["red"] = statusLed.red;
    statusLedObj["green"] = statusLed.green;
    statusLedObj["blue"] = statusLed.blue;
  }

  if (includeMedium) {
    JsonObject linkObj = doc["link"].to<JsonObject>();
    linkObj["protocol_version"] = SENSOR_NODE_PROTOCOL_VERSION;
    linkObj["message_type"] = SENSOR_NODE_MESSAGE_TYPE;
    const uint32_t nodeVersion = d.firmwareVersionCode;
    char nodeVersionText[16];
    snprintf(nodeVersionText, sizeof(nodeVersionText), "%lu.%lu.%lu",
             static_cast<unsigned long>(nodeVersion / 10000U),
             static_cast<unsigned long>((nodeVersion / 100U) % 100U),
             static_cast<unsigned long>(nodeVersion % 100U));
    linkObj["node_fw"] = nodeVersionText;
    linkObj["node_ota_ap"] = nodeAlive && (d.flags & 0x40U) != 0;
    linkObj["node_online"] = nodeAlive;
    linkObj["age_ms"] = node.framesOk > 0 ? static_cast<uint32_t>(nowMs - node.receivedAtMs) : 0;
    linkObj["frames_ok"] = node.framesOk;
    linkObj["crc_errors"] = node.crcErrors;
    linkObj["protocol_errors"] = node.protocolErrors;
    linkObj["sequence"] = d.sequence;
    linkObj["sequence_gaps"] = node.sequenceGaps;
    linkObj["duplicate_frames"] = node.duplicateFrames;
    linkObj["node_uptime_ms"] = d.uptimeMs;
    linkObj["node_heap_size_bytes"] = d.heapSizeBytes;
    linkObj["node_free_heap_bytes"] = d.freeHeapBytes;
    linkObj["node_min_free_heap_bytes"] = d.minFreeHeapBytes;
    linkObj["node_reset_reason"] = d.resetReason;
    linkObj["gps_baud"] = d.gpsBaud;
    linkObj["lidar_dropped_frames"] = d.lidarDroppedFrames;
    linkObj["imu_calibrated"] = imuValid;
  }

  JsonObject vehicleObj = doc["vehicle"].to<JsonObject>();
  vehicleObj["speed"] = command.speed;
  vehicleObj["steering"] = command.steering;
  vehicleObj["mode"] = command.mode;
  vehicleObj["vl"] = leftPct;
  vehicleObj["vr"] = rightPct;
  // Vehicle-side E-STOP latch. While true the main board forces zero motor and
  // buzzer output regardless of later commands until an explicit release.
  vehicleObj["emergency_stop_latched"] = vehicleEmergencyLatched;
  vehicleObj["control_protocol_version"] = 3;
  vehicleObj["control_auth_required"] = CONTROL_AUTH_REQUIRED;
  vehicleObj["command_valid"] = command.valid;
  vehicleObj["command_session_id"] = command.sessionId;
  vehicleObj["command_seq"] = command.sequence;
  vehicleObj["command_age_ms"] = static_cast<uint32_t>(nowMs - command.receivedAtMs);
  vehicleObj["motor_driver_ready"] = motorDriverReady;
  vehicleObj["link_failsafe_enabled"] = ENABLE_LINK_FAILSAFE;
  vehicleObj["pwm_frequency_hz"] = MOTOR_PWM_FREQUENCY;
  vehicleObj["commands_accepted"] = acceptedCommands;
  vehicleObj["commands_rejected"] = rejectedCommands;

  doc["fw"] = FIRMWARE_VERSION;

  if (doc.overflowed() || allocator.overflowed()) {
    output[0] = '\0';
    return 0;
  }
  const size_t required = measureJson(doc);
  if (required + 1 > outputCapacity) {
    output[0] = '\0';
    return 0;
  }
  return serializeJson(doc, output, outputCapacity);
}
