#include <Arduino.h>
#include <WiFi.h>
#include <esp_wifi.h>
#include <WebSocketsServer.h>
#include <WebServer.h>
#include <ESPmDNS.h>
#include <Update.h>
#include <esp_ota_ops.h>
#include "config.h"
#include "sensor_node.h"
#include "motor_drive.h"
#include "protocol.h"
#include "environment_sensor.h"
#include "status_led.h"
#include "firmware_target.h"

// --- Globals ---
// Board identity marker scanned by the APP and by the OTA endpoint; see
// firmware_target.h. Printed at boot so the linker always keeps it.
extern const char kSmartCarFirmwareTarget[] __attribute__((used)) =
    "SMARTCAR_FW_TARGET=main;";
FirmwareTargetScanner otaTargetScanner;

WebSocketsServer wsServer(WS_PORT);
WebServer httpServer(HTTP_PORT);
HardwareSerial nodeSerial(2);

SensorNodeReceiver nodeReceiver;
L298NDrive drive;
EnvironmentSensor environmentSensor;
StatusLedController statusLed;

VehicleCommand currentCommand;
uint32_t lastTelemetryMs = 0;
uint32_t lastMediumTelemetryMs = 0;
uint32_t lastSlowTelemetryMs = 0;
uint32_t lastEnvironmentTelemetryMs = 0;
uint32_t lastDebugMs = 0;
uint32_t lastWifiHealthMs = 0;
uint32_t lastLidarFrameSent = 0;
bool lastLidarAliveSent = false;
bool mainOtaInProgress = false;
// Multi-rate telemetry keeps controls/attitude responsive without repeating
// GPS, link diagnostics and heap statistics in every WebSocket packet.
constexpr uint32_t FAST_TELEMETRY_INTERVAL_MS = 33;    // ~30 Hz
constexpr uint32_t MEDIUM_TELEMETRY_INTERVAL_MS = 100; // 10 Hz
constexpr uint32_t SLOW_TELEMETRY_INTERVAL_MS = 1000;  // 1 Hz
constexpr uint32_t DEBUG_INTERVAL_MS = 5000;
constexpr uint32_t WIFI_HEALTH_INTERVAL_MS = 5000;
char telemetryBuffer[TELEMETRY_JSON_BUFFER_SIZE];
EnvironmentSnapshot lastEnvironmentSent;
bool environmentTelemetryInitialized = false;
// Vehicle-side E-STOP latch. Any client engaging E-STOP latches it; only a
// frame carrying an explicit estop_release=true clears it. While latched the
// motor and buzzer outputs are forced to zero whatever later frames request,
// so a second client's routine emergency_stop=false heartbeat cannot release it.
bool vehicleEmergencyLatched = false;
uint32_t acceptedCommands = 0;
uint32_t rejectedCommands = 0;
uint32_t activeCommandSession = 0;
uint32_t lastCommandSequence = 0;
bool commandSequenceInitialized = false;

#ifndef WEBSOCKETS_SERVER_CLIENT_MAX
#define WEBSOCKETS_SERVER_CLIENT_MAX 5
#endif
// One random challenge per WebSocket connection. A signed frame recorded on
// one connection cannot be replayed on another.
char controlNonces[WEBSOCKETS_SERVER_CLIENT_MAX][33] = {};

void neutralizeCurrentCommand() {
  currentCommand.speed = 0;
  currentCommand.steering = 0;
  currentCommand.buzzer = false;
}

void engageVehicleEmergencyStop() {
  if (!vehicleEmergencyLatched) Serial.println("[ESTOP] latched");
  vehicleEmergencyLatched = true;
  neutralizeCurrentCommand();
  // Immediate coast stop: bypass the deceleration ramp.
  drive.stop();
}

// 16 random bytes from the hardware RNG as 32 lowercase hex chars + NUL.
void fillRandomHex32(char* out) {
  static const char digits[] = "0123456789abcdef";
  for (uint8_t i = 0; i < 16; i += 4) {
    const uint32_t value = esp_random();
    for (uint8_t b = 0; b < 4; ++b) {
      const uint8_t byte = static_cast<uint8_t>(value >> (b * 8));
      out[(i + b) * 2] = digits[byte >> 4];
      out[(i + b) * 2 + 1] = digits[byte & 0x0f];
    }
  }
  out[32] = '\0';
}

// Shared replay guard for control and action frames: a new session starts a
// new sequence; within a session the sequence must strictly increase.
bool acceptCommandSequence(uint32_t session, uint32_t sequence) {
  if (!commandSequenceInitialized || session != activeCommandSession) {
    activeCommandSession = session;
    lastCommandSequence = sequence;
    commandSequenceInitialized = true;
    return true;
  }
  if (static_cast<int32_t>(sequence - lastCommandSequence) <= 0) return false;
  lastCommandSequence = sequence;
  return true;
}

// With control authentication enabled, actions that reconfigure the vehicle
// (opening the node OTA hotspot) must be signed exactly like control frames:
// HMAC over "action:<name>:<session_id>:<command_seq>" with this socket's nonce.
bool authorizeActionFrame(JsonDocument& doc, const char* action, uint8_t num) {
  if (!CONTROL_AUTH_REQUIRED) return true;
  if (num >= WEBSOCKETS_SERVER_CLIENT_MAX) return false;
  if (!doc.containsKey("session_id") || !doc.containsKey("command_seq")) return false;
  const uint32_t session = doc["session_id"].as<uint32_t>();
  const long long sequence = doc["command_seq"].as<int64_t>();
  char body[96];
  snprintf(body, sizeof(body), "action:%s:%lu:%lld", action,
           static_cast<unsigned long>(session), sequence);
  const char* mac = doc["auth_hmac"] | "";
  if (!verifyNonceHmac(controlNonces[num], body, mac, CONTROL_SHARED_KEY,
                       CONTROL_SHARED_KEY_LENGTH)) {
    return false;
  }
  return acceptCommandSequence(session, static_cast<uint32_t>(sequence));
}

void issueControlNonce(uint8_t num) {
  if (num >= WEBSOCKETS_SERVER_CLIENT_MAX) return;
  char* nonce = controlNonces[num];
  fillRandomHex32(nonce);
  char message[160];
  snprintf(message, sizeof(message),
           "{\"type\":\"control_auth\",\"control_auth\":{\"supported\":%s,"
           "\"required\":%s,\"nonce\":\"%s\"}}",
           CONTROL_AUTH_REQUIRED ? "true" : "false",
           CONTROL_AUTH_REQUIRED ? "true" : "false",
           CONTROL_AUTH_REQUIRED ? nonce : "");
  wsServer.sendTXT(num, message);
}

bool environmentChanged(const EnvironmentSnapshot& current,
                        const EnvironmentSnapshot& previous) {
  return current.batteryVoltage != previous.batteryVoltage ||
      current.batteryAdcVoltage != previous.batteryAdcVoltage ||
      current.voltageValid != previous.voltageValid ||
      current.temperatureC != previous.temperatureC ||
      current.humidityPercent != previous.humidityPercent ||
      current.dhtValid != previous.dhtValid ||
      current.dhtErrors != previous.dhtErrors ||
      current.dhtConsecutiveErrors != previous.dhtConsecutiveErrors ||
      current.dhtLastValidAtMs != previous.dhtLastValidAtMs;
}

// Node commands are repeated 3 times, 8 ms apart, to tolerate a byte lost
// while the node is transmitting a telemetry frame on the full-duplex UART.
// The repeats are paced from loop() instead of flush()+delay() inside the
// WebSocket callback, which used to stall control traffic for ~25 ms.
constexpr uint8_t NODE_COMMAND_REPEATS = 3;
constexpr uint32_t NODE_COMMAND_REPEAT_INTERVAL_MS = 8;
uint8_t pendingNodeCommandFrame[5] = {};
uint8_t pendingNodeCommandRepeats = 0;
uint32_t nextNodeCommandAtMs = 0;

void sendNodeCommand(uint8_t command) {
  pendingNodeCommandFrame[0] = SENSOR_NODE_COMMAND_MAGIC_0;
  pendingNodeCommandFrame[1] = SENSOR_NODE_COMMAND_MAGIC_1;
  pendingNodeCommandFrame[2] = SENSOR_NODE_PROTOCOL_VERSION;
  pendingNodeCommandFrame[3] = command;
  pendingNodeCommandFrame[4] = pendingNodeCommandFrame[0] ^ pendingNodeCommandFrame[1] ^
      pendingNodeCommandFrame[2] ^ pendingNodeCommandFrame[3];
  pendingNodeCommandRepeats = NODE_COMMAND_REPEATS;
  nextNodeCommandAtMs = millis();
}

void serviceNodeCommand(uint32_t nowMs) {
  if (pendingNodeCommandRepeats == 0 ||
      static_cast<int32_t>(nowMs - nextNodeCommandAtMs) < 0) {
    return;
  }
  nodeSerial.write(pendingNodeCommandFrame, sizeof(pendingNodeCommandFrame));
  pendingNodeCommandRepeats--;
  nextNodeCommandAtMs = nowMs + NODE_COMMAND_REPEAT_INTERVAL_MS;
}

bool startAccessPoint() {
  WiFi.mode(WIFI_AP);
  WiFi.setSleep(false);
  WiFi.setTxPower(WIFI_POWER_19_5dBm);
  WiFi.softAPConfig(IPAddress(192, 168, 4, 1), IPAddress(192, 168, 4, 1),
                    IPAddress(255, 255, 255, 0));
  const bool started = WiFi.softAP(WIFI_SSID, WIFI_PASSWORD, 6, false, 2);
  if (started) {
    esp_wifi_set_bandwidth(WIFI_IF_AP, WIFI_BW_HT20);
    esp_wifi_set_protocol(WIFI_IF_AP,
        WIFI_PROTOCOL_11B | WIFI_PROTOCOL_11G | WIFI_PROTOCOL_11N);
  }
  return started;
}

void maintainAccessPoint(uint32_t nowMs) {
  if (static_cast<uint32_t>(nowMs - lastWifiHealthMs) < WIFI_HEALTH_INTERVAL_MS) return;
  lastWifiHealthMs = nowMs;
  WiFi.setSleep(false);
  if (WiFi.getMode() != WIFI_AP || WiFi.softAPIP() == IPAddress(0, 0, 0, 0)) {
    Serial.println("[WIFI] AP unhealthy, restarting");
    WiFi.softAPdisconnect(false);
    startAccessPoint();
  }
}

// --- WebSocket ---
// Only the client that most recently supplied an accepted command owns the
// control channel. A stale/secondary socket disconnect must not stop a newer
// controller, otherwise APP reconnect overlap produces zero/non-zero PWM jumps.
int16_t activeControlClient = -1;

void wsEvent(uint8_t num, WStype_t type, uint8_t* payload, size_t length) {
  switch (type) {
    case WStype_DISCONNECTED:
      Serial.printf("[WS] client %u disconnected\n", num);
      if (num < WEBSOCKETS_SERVER_CLIENT_MAX) controlNonces[num][0] = '\0';
      if (ENABLE_LINK_FAILSAFE &&
          activeControlClient == static_cast<int16_t>(num)) {
        activeControlClient = -1;
        neutralizeCurrentCommand();
        drive.stop();
      }
      break;
    case WStype_CONNECTED: {
      IPAddress ip = wsServer.remoteIP(num);
      Serial.printf("[WS] client %u connected: %u.%u.%u.%u\n", num, ip[0], ip[1], ip[2], ip[3]);
      issueControlNonce(num);
      break;
    }
    case WStype_TEXT: {
      // Reject oversized frames outright: a truncated JSON prefix must never be
      // interpreted as a different, shorter command.
      char json[CONTROL_JSON_MAX_BYTES];
      if (length >= sizeof(json)) {
        rejectedCommands++;
        break;
      }
      memcpy(json, payload, length);
      json[length] = '\0';
      // Normal drive packets do not contain an action. Avoid decoding every
      // command twice; only inspect OTA/control actions when the key is present.
      static JsonDocument actionDoc;
      actionDoc.clear();
      if (strstr(json, "\"action\"") != nullptr &&
          deserializeJson(actionDoc, json) == DeserializationError::Ok) {
        const char* action = actionDoc["action"] | "";
        const bool imuCalibrate = strcmp(action, "imu_calibrate") == 0;
        const bool knownAction = strcmp(action, "node_ota_ap") == 0 ||
            strcmp(action, "node_ota_ap_stop") == 0 || imuCalibrate;
        if (knownAction && !authorizeActionFrame(actionDoc, action, num)) {
          rejectedCommands++;
          wsServer.sendTXT(num, imuCalibrate
              ? "{\"type\":\"imu_cal_ack\",\"accepted\":false,\"error\":\"unauthorized\"}"
              : "{\"type\":\"ota_ack\",\"target\":\"node\",\"accepted\":false,"
                "\"error\":\"unauthorized\"}");
          break;
        }
        if (imuCalibrate) {
          // The node measures while the car stands still: stop it first, and
          // refuse outright while the node link is down.
          neutralizeCurrentCommand();
          drive.stop();
          const SensorNodeSnapshot& node = nodeReceiver.snapshot();
          const bool nodeAlive = node.framesOk > 0 &&
              static_cast<uint32_t>(millis() - node.receivedAtMs) <= NODE_TIMEOUT_MS;
          if (!nodeAlive) {
            wsServer.sendTXT(num,
                "{\"type\":\"imu_cal_ack\",\"accepted\":false,\"error\":\"node_offline\"}");
            break;
          }
          sendNodeCommand(SENSOR_NODE_COMMAND_CALIBRATE_IMU);
          wsServer.sendTXT(num, "{\"type\":\"imu_cal_ack\",\"accepted\":true}");
          break;
        }
        if (strcmp(action, "node_ota_ap") == 0) {
          neutralizeCurrentCommand();
          drive.stop();
          sendNodeCommand(SENSOR_NODE_COMMAND_ENTER_OTA_AP);
          wsServer.sendTXT(num,
              String("{\"type\":\"ota_ack\",\"target\":\"node\",\"accepted\":true,") +
              "\"ssid\":\"CAR-NODE-OTA\",\"ip\":\"192.168.5.1\"}");
          break;
        }
        if (strcmp(action, "node_ota_ap_stop") == 0) {
          neutralizeCurrentCommand();
          drive.stop();
          sendNodeCommand(SENSOR_NODE_COMMAND_EXIT_OTA_AP);
          wsServer.sendTXT(num,
              "{\"type\":\"ota_ack\",\"target\":\"node\",\"accepted\":true,\"active\":false}");
          break;
        }
      }
      VehicleCommand candidate = parseCommand(json, millis());
      if (!candidate.valid) {
        rejectedCommands++;
        break;
      }
      if (CONTROL_AUTH_REQUIRED) {
        const char* nonce =
            num < WEBSOCKETS_SERVER_CLIENT_MAX ? controlNonces[num] : "";
        const bool authenticated = candidate.hasSequence &&
            verifyControlFrame(candidate, nonce, CONTROL_SHARED_KEY,
                               CONTROL_SHARED_KEY_LENGTH);
        if (!authenticated) {
          // Stopping is always allowed: an unsigned frame may engage E-STOP,
          // but it can never move the car, release E-STOP or advance sequence.
          if (candidate.hasEmergencyState && candidate.emergencyStop) {
            engageVehicleEmergencyStop();
          }
          rejectedCommands++;
          break;
        }
      }
      const bool sequenceAccepted = !candidate.hasSequence ||
          acceptCommandSequence(candidate.sessionId, candidate.sequence);
      if (!sequenceAccepted) {
        rejectedCommands++;
        break;
      }
      if (candidate.hasEmergencyState && candidate.emergencyStop) {
        engageVehicleEmergencyStop();
      } else if (vehicleEmergencyLatched && candidate.estopRelease) {
        vehicleEmergencyLatched = false;
        Serial.println("[ESTOP] released by operator");
      }
      if (vehicleEmergencyLatched) {
        candidate.speed = 0;
        candidate.steering = 0;
        candidate.buzzer = false;
      }
      currentCommand = candidate;
      activeControlClient = static_cast<int16_t>(num);
      acceptedCommands++;
      break;
    }
    default: break;
  }
}

// --- HTTP OTA ---
// With control authentication enabled an upload must carry
// X-OTA-Auth = HMAC-SHA256(key, nonce + "|ota"), where nonce comes from a
// single-use GET /ota/challenge (valid 120 s). Without it anyone who joins
// CAR-WIFI could replace the firmware. The browser form cannot send the
// header, so in that mode only the APP can update the main board.
constexpr uint32_t OTA_CHALLENGE_TTL_MS = 120000;
char otaChallenge[33] = {};
uint32_t otaChallengeIssuedAtMs = 0;
bool otaAuthorized = false;

bool consumeOtaChallenge(const String& proof) {
  const bool fresh = otaChallenge[0] != '\0' &&
      static_cast<uint32_t>(millis() - otaChallengeIssuedAtMs) <= OTA_CHALLENGE_TTL_MS;
  const bool valid = fresh &&
      verifyNonceHmac(otaChallenge, "ota", proof.c_str(), CONTROL_SHARED_KEY,
                      CONTROL_SHARED_KEY_LENGTH);
  otaChallenge[0] = '\0';  // single use, success or not
  return valid;
}

void setupHttpServer() {
  static const char* kCollectedHeaders[] = {"X-OTA-Auth"};
  httpServer.collectHeaders(kCollectedHeaders, 1);

  httpServer.on("/version", HTTP_GET, []() {
    httpServer.send(200, "application/json", String("{\"target\":\"main\",\"fw\":\"") +
        FIRMWARE_VERSION + "\",\"protocol_version\":" + SENSOR_NODE_PROTOCOL_VERSION + "}");
  });

  httpServer.on("/ota/status", HTTP_GET, []() {
    httpServer.send(200, "application/json",
        String("{\"target\":\"main\",\"fw\":\"") + FIRMWARE_VERSION +
        "\",\"busy\":" + (mainOtaInProgress ? "true" : "false") + "}");
  });

  httpServer.on("/ota/challenge", HTTP_GET, []() {
    if (!CONTROL_AUTH_REQUIRED) {
      httpServer.send(200, "application/json", "{\"required\":false}");
      return;
    }
    fillRandomHex32(otaChallenge);
    otaChallengeIssuedAtMs = millis();
    httpServer.send(200, "application/json",
        String("{\"required\":true,\"nonce\":\"") + otaChallenge + "\"}");
  });

  httpServer.on("/update", HTTP_GET, []() {
    String page =
      "<!doctype html><meta charset='utf-8'><title>SmartCar OTA</title>"
      "<body style='background:#070a12;color:#e6fbff;font-family:sans-serif;padding:24px'>"
      "<h2 style='color:#00e5ff'>主板 OTA 升级</h2><p>当前版本 ";
    page += FIRMWARE_VERSION;
    if (CONTROL_AUTH_REQUIRED) {
      page += "</p><p>已启用控制认证：请使用 APP 升级。</p></body>";
    } else {
      page +=
        "</p>"
        "<form method='POST' action='/update' enctype='multipart/form-data'>"
        "<input type='file' name='update' accept='.bin' required>"
        "<input type='submit' value='开始升级'></form></body>";
    }
    httpServer.send(200, "text/html", page);
  });

  httpServer.on("/update", HTTP_POST, []() {
    if (!otaAuthorized) {
      mainOtaInProgress = false;
      httpServer.send(403, "application/json", "{\"ok\":false,\"error\":\"unauthorized\"}");
      return;
    }
    otaAuthorized = false;
    const bool targetOk = otaTargetScanner.matches("main");
    if (!targetOk) {
      Serial.printf("[OTA] rejected: image target=%s, expected main\n",
                    otaTargetScanner.found());
      Update.abort();
    }
    const bool ok = targetOk && !Update.hasError() && Update.end(true);
    mainOtaInProgress = false;
    httpServer.send(ok ? 200 : 500, "application/json",
                    ok ? "{\"ok\":true,\"restarting\":true}" :
                    !targetOk ? "{\"ok\":false,\"error\":\"wrong_target\"}" :
                         "{\"ok\":false,\"error\":\"update_failed\"}");
    if (ok) { delay(500); ESP.restart(); }
  }, []() {
    HTTPUpload& upload = httpServer.upload();
    if (upload.status == UPLOAD_FILE_START) {
      mainOtaInProgress = true;
      // A failed upload must not resume the pre-OTA motion command.
      neutralizeCurrentCommand();
      drive.stop();
      Serial.printf("[OTA] start: %s\n", upload.filename.c_str());
      otaTargetScanner.reset();
      otaAuthorized = !CONTROL_AUTH_REQUIRED ||
          consumeOtaChallenge(httpServer.header("X-OTA-Auth"));
      if (!otaAuthorized) {
        Serial.println("[OTA] rejected: missing or invalid X-OTA-Auth");
      } else if (!upload.filename.endsWith(".bin") ||
                 !Update.begin(UPDATE_SIZE_UNKNOWN, U_FLASH)) {
        Update.printError(Serial);
      }
    } else if (upload.status == UPLOAD_FILE_WRITE) {
      if (!otaAuthorized) return;
      otaTargetScanner.feed(upload.buf, upload.currentSize);
      if (Update.write(upload.buf, upload.currentSize) != upload.currentSize)
        Update.printError(Serial);
    } else if (upload.status == UPLOAD_FILE_END) {
      Serial.printf("[OTA] received: %u bytes\n", upload.totalSize);
    } else if (upload.status == UPLOAD_FILE_ABORTED) {
      if (otaAuthorized) Update.abort();
      otaAuthorized = false;
      mainOtaInProgress = false;
    }
  });

  httpServer.on("/config", HTTP_GET, []() {
    String cfg = "{\"ssid\":\"";
    cfg += WIFI_SSID;
    cfg += "\",\"ws_port\":";
    cfg += WS_PORT;
    cfg += "}";
    httpServer.send(200, "application/json", cfg);
  });

  httpServer.begin();
}

// --- Setup ---
void setup() {
  Serial.begin(115200);
  enableLoopWDT();
  statusLed.begin(millis());

  // Bring up the control link first. Disabling WiFi power saving avoids the
  // latency spikes and brief disconnects that are harmful to remote control.
  const bool apStarted = startAccessPoint();

  wsServer.begin();
  wsServer.onEvent(wsEvent);
  wsServer.enableHeartbeat(10000, 2500, 2);
  setupHttpServer();

  delay(100);
  Serial.println();
  Serial.printf("[MAIN] SmartCarMain v%s booting (%s)\n", FIRMWARE_VERSION,
                kSmartCarFirmwareTarget);
  Serial.printf("[WIFI] AP %s '%s' -> %s, sleep=off, channel=6\n",
                apStarted ? "ready" : "FAILED", WIFI_SSID,
                WiFi.softAPIP().toString().c_str());

  // Start motor driver
  drive.begin();
  environmentSensor.begin();

  // Start sensor node UART
  nodeSerial.setRxBufferSize(2048);
  nodeSerial.begin(NODE_LINK_BAUD, SERIAL_8N1, PIN_NODE_RX, PIN_NODE_TX);
  Serial.printf("[NODE] RX=GPIO%d TX=GPIO%d baud=%lu\n", PIN_NODE_RX,
                PIN_NODE_TX, static_cast<unsigned long>(NODE_LINK_BAUD));

  if (MDNS.begin("smartcar")) {
    MDNS.addService("http", "tcp", HTTP_PORT);
    MDNS.addService("websocket", "tcp", WS_PORT);
  }

  // Initial command = stop
  currentCommand.receivedAtMs = millis();
  // Only accept a pending OTA image after every safety-critical subsystem has
  // initialized. A crash before this point remains eligible for boot rollback.
  esp_ota_mark_app_valid_cancel_rollback();
  Serial.println("[MAIN] ready");
}

// --- Main loop ---
void loop() {
  const uint32_t now = millis();

  // Remote control traffic has priority over sensor parsing and telemetry.
  wsServer.loop();
  httpServer.handleClient();
  maintainAccessPoint(now);

  // Poll sensors
  nodeReceiver.poll(nodeSerial, now);
  serviceNodeCommand(now);
  environmentSensor.update(now);
  wsServer.loop();

  const SensorNodeSnapshot& node = nodeReceiver.snapshot();
  const EnvironmentSnapshot environment = environmentSensor.snapshot();
  const bool nodeAlive = node.framesOk > 0 &&
      static_cast<uint32_t>(now - node.receivedAtMs) <= NODE_TIMEOUT_MS;
  const bool activeCommand = currentCommand.speed != 0 ||
      currentCommand.steering != 0 || currentCommand.buzzer;
  // `now` was sampled before wsServer.loop(), so a command received above
  // carries a LATER millis(). The unsigned difference used to wrap to ~49 days
  // and tripped the link failsafe on every fresh frame: drive.stop() reset the
  // ramp each loop, PWM flickered and the car never moved. Use a fresh clock
  // and a signed age so a just-received command is never "timed out".
  const int32_t commandAgeMs =
      static_cast<int32_t>(millis() - currentCommand.receivedAtMs);
  const bool commandTimedOut = ENABLE_LINK_FAILSAFE && activeCommand &&
      commandAgeMs > static_cast<int32_t>(COMMAND_TIMEOUT_MS);
  StatusLedInputs ledInputs;
  ledInputs.mainOta = mainOtaInProgress;
  ledInputs.lowMemory = ESP.getFreeHeap() < STATUS_LED_LOW_HEAP_BYTES;
  ledInputs.commandTimedOut = commandTimedOut;
  ledInputs.protocolMismatch = node.protocolErrors > 0 &&
      static_cast<uint32_t>(now - node.protocolErrorAtMs) <=
          STATUS_LED_PROTOCOL_ERROR_HOLD_MS;
  ledInputs.appConnected = wsServer.connectedClients() > 0;
  ledInputs.nodeOnline = nodeAlive;
  ledInputs.dhtValid = environment.dhtValid;
  ledInputs.gpsFix = nodeAlive && (node.data.flags & 0x01U) != 0;
  ledInputs.commandReceivedAtMs = currentCommand.receivedAtMs;
  statusLed.update(now, ledInputs);

  // Apply to motors
  MotorCommand motor;
  // OTA, a latched E-STOP and a lost control link are all stop-only states.
  const bool outputInhibited =
      commandTimedOut || mainOtaInProgress || vehicleEmergencyLatched;
  if (!outputInhibited) {
    motor.speed = currentCommand.speed;
    motor.steering = currentCommand.steering;
    motor.buzzer = currentCommand.buzzer;
  }
  if (outputInhibited) drive.stop();
  else drive.apply(motor);

  if (now - lastDebugMs >= DEBUG_INTERVAL_MS) {
    lastDebugMs = now;
    Serial.printf(
        "[DEBUG] stations=%u clients=%u cmd_age=%lums cmd=(%d,%d) "
        "motor=(%d,%d)\n",
        WiFi.softAPgetStationNum(),
        wsServer.connectedClients(),
        static_cast<unsigned long>(commandAgeMs > 0 ? commandAgeMs : 0),
        currentCommand.speed, currentCommand.steering,
        drive.leftPercent(), drive.rightPercent());
  }

  // Telemetry
  if (now - lastTelemetryMs >= FAST_TELEMETRY_INTERVAL_MS) {
    lastTelemetryMs = now;
    if (wsServer.connectedClients() > 0) {
      const bool includeMedium = lastMediumTelemetryMs == 0 ||
          static_cast<uint32_t>(now - lastMediumTelemetryMs) >=
              MEDIUM_TELEMETRY_INTERVAL_MS;
      const bool includeSlow = lastSlowTelemetryMs == 0 ||
          static_cast<uint32_t>(now - lastSlowTelemetryMs) >=
              SLOW_TELEMETRY_INTERVAL_MS;
      const bool includeEnvironment = !environmentTelemetryInitialized ||
          environmentChanged(environment, lastEnvironmentSent) ||
          static_cast<uint32_t>(now - lastEnvironmentTelemetryMs) >= ENVIRONMENT_KEEPALIVE_MS;
      const SensorNodeLidarSnapshot& lidar = nodeReceiver.lidarSnapshot();
      const SensorNodeImuCalSnapshot& imuCal = nodeReceiver.imuCalSnapshot();
      const bool lidarAlive = lidar.framesOk > 0 &&
          static_cast<uint32_t>(now - lidar.receivedAtMs) <= LIDAR_TIMEOUT_MS;
      const bool includeLidar =
          (lidarAlive && lidar.data.frameId != lastLidarFrameSent) ||
          lidarAlive != lastLidarAliveSent;
      const size_t telemetryLength = buildTelemetry(
          telemetryBuffer, sizeof(telemetryBuffer), node, lidar, imuCal, includeLidar,
          currentCommand,
          environment, statusLed.snapshot(), includeEnvironment,
          includeMedium, includeSlow,
          drive.leftPercent(), drive.rightPercent(), vehicleEmergencyLatched,
          drive.ready(),
          acceptedCommands, rejectedCommands);
      if (telemetryLength > 0) {
        wsServer.broadcastTXT(telemetryBuffer, telemetryLength);
        if (includeMedium) lastMediumTelemetryMs = now;
        if (includeSlow) lastSlowTelemetryMs = now;
        if (includeLidar) {
          lastLidarFrameSent = lidar.data.frameId;
          lastLidarAliveSent = lidarAlive;
        }
        if (includeEnvironment) {
          lastEnvironmentSent = environment;
          lastEnvironmentTelemetryMs = now;
          environmentTelemetryInitialized = true;
        }
      } else {
        Serial.println("[TELEMETRY] JSON buffer overflow");
      }
    }
  }
}
