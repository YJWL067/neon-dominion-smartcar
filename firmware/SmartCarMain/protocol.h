#pragma once

#include <Arduino.h>
#include <ArduinoJson.h>
#include "config.h"
#include "sensor_node.h"
#include "environment_sensor.h"
#include "status_led.h"

struct VehicleCommand {
  int16_t speed = 0;
  int16_t steering = 0;
  bool buzzer = false;
  uint8_t mode = 0;
  uint32_t receivedAtMs = 0;
  uint32_t sessionId = 0;
  uint32_t sequence = 0;
  bool hasSequence = false;
  bool hasEmergencyState = false;
  bool emergencyStop = false;
  // Explicit operator release of the vehicle-side E-STOP latch. A plain
  // emergency_stop=false heartbeat never releases the latch.
  bool estopRelease = false;
  bool hasAuth = false;
  char authHmac[65] = {};
  // "session:seq:vx:vy:buzzer:mode:emergency_stop:estop_release", built from
  // the raw JSON values so it matches the APP's signed string exactly.
  char canonical[112] = {};
  bool valid = false;
};

// Parse incoming JSON command: {"vx":±100,"vy":±100,"buzzer":0/1,"mode":N}
// vx -> speed (forward/back), vy -> steering (left/right)
VehicleCommand parseCommand(const char* json, uint32_t nowMs);

// Verifies auth_hmac = HMAC-SHA256(key, nonce + "|" + canonical) in constant time.
bool verifyControlFrame(const VehicleCommand& command, const char* nonce,
                        const char* key, size_t keyLength);

// Constant-time check of hexMac == HMAC-SHA256(key, nonce + "|" + body), as
// produced by the APP's signControlFrame(body, key, nonce). Used for control
// frames, action frames ("action:<name>:<session>:<seq>") and OTA ("ota").
bool verifyNonceHmac(const char* nonce, const char* body, const char* hexMac,
                     const char* key, size_t keyLength);

// Build telemetry JSON matching the existing Android app protocol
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
                      uint32_t rejectedCommands);
