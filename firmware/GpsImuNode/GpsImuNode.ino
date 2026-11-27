#include <Arduino.h>
#include <Wire.h>
#include <Preferences.h>
#include <esp_ota_ops.h>
#include <esp_system.h>
#include "node_config.h"
#include "node_sensors.h"
#include "node_ota.h"
#include "ld14_lidar.h"

// Board identity marker scanned by the APP and by the OTA portal; see
// firmware_target.h. Read in setup() so the linker always keeps it.
extern const char kSmartCarFirmwareTarget[] __attribute__((used)) =
    "SMARTCAR_FW_TARGET=node;";

HardwareSerial gpsSerial(1);
HardwareSerial ld14Serial(0);
GpsNmeaParser gpsParser;
Mpu6050Reader imu;
Ld14Lidar lidar;
NodeLink nodeLink;
NodeOtaPortal otaPortal;

uint32_t sequence = 0;
uint32_t lastSendMs = 0;
uint32_t lastImuCalSendMs = 0;
uint32_t lastGpsYawCorrectionMs = 0;
uint32_t gpsProbeStartedMs = 0;
uint8_t gpsBaudIndex = 0;
bool gpsBaudLocked = false;
Preferences nodePreferences;
uint32_t activeGpsBaud = GPS_BAUD;
esp_reset_reason_t nodeResetReason = ESP_RST_UNKNOWN;

constexpr uint32_t GPS_BAUD_CANDIDATES[] = {GPS_BAUD, 9600, 38400, 57600};
constexpr uint8_t GPS_BAUD_CANDIDATE_COUNT =
    sizeof(GPS_BAUD_CANDIDATES) / sizeof(GPS_BAUD_CANDIDATES[0]);

void startGpsProbe(uint8_t index) {
  gpsSerial.end();
  gpsParser.reset();
  lastGpsYawCorrectionMs = 0;
  gpsBaudIndex = index % GPS_BAUD_CANDIDATE_COUNT;
  gpsSerial.begin(GPS_BAUD_CANDIDATES[gpsBaudIndex], SERIAL_8N1, PIN_GPS_RX, PIN_GPS_TX);
  activeGpsBaud = GPS_BAUD_CANDIDATES[gpsBaudIndex];
  gpsProbeStartedMs = millis();
#if ARDUINO_USB_CDC_ON_BOOT
  Serial.printf("[GPS] probing %lu baud\n",
                static_cast<unsigned long>(GPS_BAUD_CANDIDATES[gpsBaudIndex]));
#endif
}

void setup() {
#if ARDUINO_USB_CDC_ON_BOOT
  Serial.begin(115200);
#endif
  nodeResetReason = esp_reset_reason();
#if ARDUINO_USB_CDC_ON_BOOT
  Serial.printf("[NODE] %s\n", kSmartCarFirmwareTarget);
#else
  volatile char keepMarker = kSmartCarFirmwareTarget[0];
  (void)keepMarker;
#endif
  enableLoopWDT();
  nodePreferences.begin(NODE_NVS_NAMESPACE, false);
  ld14Serial.setRxBufferSize(2048);
  ld14Serial.begin(LD14_BAUD, SERIAL_8N1, PIN_LD14_RX, PIN_LD14_TX);
  // GPS UART
  const uint32_t savedGpsBaud = nodePreferences.getUInt("gps_baud", GPS_BAUD);
  uint8_t savedIndex = 0;
  for (uint8_t i = 0; i < GPS_BAUD_CANDIDATE_COUNT; ++i) {
    if (GPS_BAUD_CANDIDATES[i] == savedGpsBaud) savedIndex = i;
  }
  startGpsProbe(savedIndex);

  // I2C + IMU
  imu.begin();

  nodeLink.begin();
  // Confirm a pending OTA image only after UART and sensor initialization.
  esp_ota_mark_app_valid_cancel_rollback();
}

void loop() {
  uint32_t now = millis();

  const uint8_t command = nodeLink.pollCommand();
  if (command == SENSOR_NODE_COMMAND_ENTER_OTA_AP) otaPortal.begin();
  else if (command == SENSOR_NODE_COMMAND_EXIT_OTA_AP) otaPortal.stop();
  else if (command == SENSOR_NODE_COMMAND_CALIBRATE_IMU) imu.startUserCalibration(now);
  otaPortal.loop();

  // Poll GPS
  gpsParser.poll(gpsSerial, now);
  if (!gpsBaudLocked) {
    if (gpsParser.validSentenceCount() >= GPS_BAUD_LOCK_SENTENCES) {
      gpsBaudLocked = true;
      nodePreferences.putUInt("gps_baud", activeGpsBaud);
#if ARDUINO_USB_CDC_ON_BOOT
      Serial.printf("[GPS] locked at %lu baud\n",
                    static_cast<unsigned long>(GPS_BAUD_CANDIDATES[gpsBaudIndex]));
#endif
    } else if (static_cast<uint32_t>(now - gpsProbeStartedMs) >= GPS_BAUD_PROBE_MS) {
      startGpsProbe(static_cast<uint8_t>(gpsBaudIndex + 1));
    }
  }

  // Update IMU
  imu.update(now);
  lidar.poll(ld14Serial, now);

  // GPS course is an absolute north-referenced direction only while moving.
  // Use each fresh course sample once to anchor the MPU6050 integrated yaw;
  // the IMU then bridges stationary periods and short GPS dropouts.
  if (gpsParser.courseUsable(now) &&
      gpsParser.courseUpdatedAtMs() != lastGpsYawCorrectionMs) {
    imu.correctYawFromGps(gpsParser.courseDeg());
    lastGpsYawCorrectionMs = gpsParser.courseUpdatedAtMs();
  }

  // Send a 25 Hz snapshot so attitude and board-link health stay responsive.
  if (now - lastSendMs >= NODE_SEND_INTERVAL_MS) {
    lastSendMs = now;

    SensorNodePayload payload = {};
    payload.uptimeMs = now;
    payload.sequence = sequence++;
    payload.firmwareVersionCode = NODE_FIRMWARE_VERSION_CODE;
    payload.heapSizeBytes = ESP.getHeapSize();
    payload.freeHeapBytes = ESP.getFreeHeap();
    payload.minFreeHeapBytes = ESP.getMinFreeHeap();
    payload.gpsBaud = activeGpsBaud;
    const uint32_t lidarDrops = nodeLink.droppedLidarFrames();
    payload.lidarDroppedFrames = static_cast<uint16_t>(
        lidarDrops > UINT16_MAX ? UINT16_MAX : lidarDrops);
    payload.resetReason = static_cast<uint8_t>(nodeResetReason);
    payload.flags = 0;
    gpsParser.fillGpsFields(payload, now);
    imu.fillImuFields(payload, now);
    if (otaPortal.active()) payload.flags |= 0x40U;

    nodeLink.send(payload);
  }

  // Calibration status: 4 Hz, 10 Hz while a calibration is collecting samples.
  const uint32_t imuCalInterval = imu.calibrationRunning()
      ? IMU_CAL_STATUS_ACTIVE_INTERVAL_MS : IMU_CAL_STATUS_INTERVAL_MS;
  if (static_cast<uint32_t>(now - lastImuCalSendMs) >= imuCalInterval) {
    lastImuCalSendMs = now;
    SensorNodeImuCalPayload calibration = {};
    imu.fillCalibrationStatus(calibration);
    nodeLink.sendImuCalibration(calibration);
  }

  SensorNodeLidarPayload lidarFrame;
  if (lidar.takeFrame(lidarFrame)) nodeLink.sendLidar(lidarFrame);
}
