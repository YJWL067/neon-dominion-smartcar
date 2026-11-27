#include "node_sensors.h"
#include <math.h>
#include <stdlib.h>
#include <string.h>
#include <Preferences.h>

// --- CRC16 (must match main controller's SensorNodeReceiver) ---
static uint16_t crc16(const uint8_t* data, size_t length) {
  uint16_t crc = 0xFFFF;
  for (size_t i = 0; i < length; ++i) {
    crc ^= static_cast<uint16_t>(data[i]) << 8;
    for (uint8_t bit = 0; bit < 8; ++bit)
      crc = (crc & 0x8000U) ? static_cast<uint16_t>((crc << 1) ^ 0x1021U) : static_cast<uint16_t>(crc << 1);
  }
  return crc;
}

// --- GPS NMEA parser ---
namespace {
uint8_t hexValue(char c) {
  if (c >= '0' && c <= '9') return static_cast<uint8_t>(c - '0');
  if (c >= 'A' && c <= 'F') return static_cast<uint8_t>(c - 'A' + 10);
  if (c >= 'a' && c <= 'f') return static_cast<uint8_t>(c - 'a' + 10);
  return 255;
}

bool isType(const char* body, const char* suffix) {
  const char* comma = strchr(body, ',');
  if (!comma) return false;
  size_t idLength = static_cast<size_t>(comma - body);
  size_t suffixLength = strlen(suffix);
  return idLength >= suffixLength && strncmp(body + idLength - suffixLength, suffix, suffixLength) == 0;
}

size_t splitFields(char* text, char* fields[], size_t maxFields) {
  size_t count = 0;
  char* cursor = text;
  while (cursor && count < maxFields) {
    fields[count++] = cursor;
    char* comma = strchr(cursor, ',');
    if (!comma) break;
    *comma = '\0';
    cursor = comma + 1;
  }
  return count;
}

double nmeaCoordinate(const char* value, const char* direction) {
  if (!value || !value[0] || !direction || !direction[0]) return NAN;
  double raw = atof(value);
  if (!isfinite(raw) || raw < 0.0) return NAN;
  int degrees = static_cast<int>(raw / 100.0);
  const double minutes = raw - degrees * 100.0;
  if (minutes < 0.0 || minutes >= 60.0) return NAN;
  double decimal = degrees + minutes / 60.0;
  if (direction[0] == 'S' || direction[0] == 'W') decimal = -decimal;
  else if (direction[0] != 'N' && direction[0] != 'E') return NAN;
  return decimal;
}
}  // namespace

void GpsNmeaParser::reset() {
  lineLength_ = 0;
  memset(line_, 0, sizeof(line_));
  rmcFixValid_ = false;
  ggaFixValid_ = false;
  latitude_ = 0.0;
  longitude_ = 0.0;
  altitudeM_ = 0.0f;
  speedMps_ = 0.0f;
  courseDeg_ = 0.0f;
  satellites_ = 0;
  checksumErrors_ = 0;
  validSentenceCount_ = 0;
  antennaOk_ = false;
  lastSentenceMs_ = 0;
  rmcUpdatedAtMs_ = 0;
  ggaUpdatedAtMs_ = 0;
  positionUpdatedAtMs_ = 0;
  altitudeUpdatedAtMs_ = 0;
  speedUpdatedAtMs_ = 0;
  courseUpdatedAtMs_ = 0;
}

void GpsNmeaParser::poll(Stream& serial, uint32_t nowMs) {
  uint16_t budget = GPS_POLL_BYTE_BUDGET;
  while (budget-- > 0 && serial.available()) {
    feed(static_cast<char>(serial.read()), nowMs);
  }
}

void GpsNmeaParser::feed(char c, uint32_t nowMs) {
  if (c == '\r') return;
  if (c == '\n') {
    line_[lineLength_] = '\0';
    if (lineLength_ > 0) parseLine(line_, nowMs);
    lineLength_ = 0;
    line_[0] = '\0';
    return;
  }
  // A new '$' always starts a sentence. This quickly re-synchronizes after a
  // truncated UART line instead of waiting for the next newline.
  if (c == '$') lineLength_ = 0;
  if (lineLength_ == 0 && c != '$') return;
  if (lineLength_ >= LINE_CAPACITY - 1) {
    lineLength_ = 0;
    line_[0] = '\0';
    checksumErrors_++;
    return;
  }
  line_[lineLength_++] = c;
  line_[lineLength_] = '\0';
}

bool GpsNmeaParser::verifyChecksum(const char* line) const {
  if (!line || line[0] != '$') return false;
  const char* star = strchr(line, '*');
  if (!star || star - line < 2 || !star[1] || !star[2]) return false;
  uint8_t checksum = 0;
  for (const char* p = line + 1; p < star; ++p) checksum ^= static_cast<uint8_t>(*p);
  uint8_t expectedHigh = hexValue(star[1]);
  uint8_t expectedLow = hexValue(star[2]);
  return expectedHigh < 16 && expectedLow < 16 &&
         checksum == static_cast<uint8_t>((expectedHigh << 4) | expectedLow);
}

bool GpsNmeaParser::parseLine(const char* line, uint32_t nowMs) {
  if (!verifyChecksum(line)) {
    checksumErrors_++;
    return false;
  }
  char body[LINE_CAPACITY];
  strncpy(body, line + 1, sizeof(body) - 1);
  body[sizeof(body) - 1] = '\0';
  char* star = strchr(body, '*');
  if (star) *star = '\0';
  lastSentenceMs_ = nowMs;
  validSentenceCount_++;

  if (isType(body, "RMC")) parseRmc(body, nowMs);
  else if (isType(body, "GGA")) parseGga(body, nowMs);
  else if (isType(body, "VTG")) parseVtg(body, nowMs);
  else if (isType(body, "TXT")) parseTxt(body);
  return true;
}

void GpsNmeaParser::parseRmc(const char* body, uint32_t nowMs) {
  char buf[LINE_CAPACITY];
  strncpy(buf, body, sizeof(buf) - 1);
  buf[sizeof(buf) - 1] = '\0';
  char* fields[16] = {};
  size_t count = splitFields(buf, fields, 16);
  if (count < 10) return;
  rmcUpdatedAtMs_ = nowMs;
  rmcFixValid_ = fields[2][0] == 'A';
  if (!rmcFixValid_) return;
  if (fields[3][0] && fields[4][0] && fields[5][0] && fields[6][0]) {
    const double latitude = nmeaCoordinate(fields[3], fields[4]);
    const double longitude = nmeaCoordinate(fields[5], fields[6]);
    if (isfinite(latitude) && isfinite(longitude) &&
        fabs(latitude) <= 90.0 && fabs(longitude) <= 180.0) {
      latitude_ = latitude;
      longitude_ = longitude;
      positionUpdatedAtMs_ = nowMs;
    }
  }
  if (fields[7][0]) {
    const float speed = static_cast<float>(atof(fields[7]) * 0.514444);
    if (isfinite(speed) && speed >= 0.0f && speed <= 100.0f) {
      speedMps_ = speed;
      speedUpdatedAtMs_ = nowMs;
    }
  }
  if (fields[8][0]) {
    const float course = static_cast<float>(atof(fields[8]));
    if (isfinite(course) && course >= 0.0f && course < 360.0f) {
      courseDeg_ = course;
      courseUpdatedAtMs_ = nowMs;
    }
  }
}

void GpsNmeaParser::parseGga(const char* body, uint32_t nowMs) {
  char buf[LINE_CAPACITY];
  strncpy(buf, body, sizeof(buf) - 1);
  buf[sizeof(buf) - 1] = '\0';
  char* fields[16] = {};
  size_t count = splitFields(buf, fields, 16);
  if (count < 10) return;
  ggaUpdatedAtMs_ = nowMs;
  const int fixQuality = atoi(fields[6]);
  ggaFixValid_ = fixQuality > 0;
  satellites_ = static_cast<uint16_t>(constrain(atoi(fields[7]), 0, 99));
  if (fields[8][0]) {
    const float hdop = static_cast<float>(atof(fields[8]));
    if (isfinite(hdop) && hdop >= 0.0f && hdop <= 99.99f) {
      hdopCenti_ = static_cast<uint16_t>(lroundf(hdop * 100.0f));
    }
  }
  if (!ggaFixValid_) return;
  if (fields[9][0]) {
    const float altitude = static_cast<float>(atof(fields[9]));
    if (isfinite(altitude) && altitude >= -1000.0f && altitude <= 20000.0f) {
      altitudeM_ = altitude;
      altitudeUpdatedAtMs_ = nowMs;
    }
  }
  if (fields[2][0] && fields[3][0] && fields[4][0] && fields[5][0]) {
    const double latitude = nmeaCoordinate(fields[2], fields[3]);
    const double longitude = nmeaCoordinate(fields[4], fields[5]);
    if (isfinite(latitude) && isfinite(longitude) &&
        fabs(latitude) <= 90.0 && fabs(longitude) <= 180.0) {
      latitude_ = latitude;
      longitude_ = longitude;
      positionUpdatedAtMs_ = nowMs;
    }
  }
}

void GpsNmeaParser::parseVtg(const char* body, uint32_t nowMs) {
  char buf[LINE_CAPACITY];
  strncpy(buf, body, sizeof(buf) - 1);
  buf[sizeof(buf) - 1] = '\0';
  char* fields[12] = {};
  size_t count = splitFields(buf, fields, 12);
  if (count < 8) return;
  if (fields[1][0]) {
    const float course = static_cast<float>(atof(fields[1]));
    if (isfinite(course) && course >= 0.0f && course < 360.0f) {
      courseDeg_ = course;
      courseUpdatedAtMs_ = nowMs;
    }
  }
  if (fields[7][0]) {
    const float speed = static_cast<float>(atof(fields[7]) / 3.6);
    if (isfinite(speed) && speed >= 0.0f && speed <= 100.0f) {
      speedMps_ = speed;
      speedUpdatedAtMs_ = nowMs;
    }
  }
}

void GpsNmeaParser::parseTxt(const char* body) {
  if (strstr(body, "ANTENNA OK")) antennaOk_ = true;
  else if (strstr(body, "ANTENNA OPEN") || strstr(body, "ANTENNA SHORT")) antennaOk_ = false;
}

void GpsNmeaParser::fillGpsFields(SensorNodePayload& payload, uint32_t nowMs) const {
  payload.uptimeMs = nowMs;
  payload.latitudeE7 = static_cast<int32_t>(latitude_ * 1e7);
  payload.longitudeE7 = static_cast<int32_t>(longitude_ * 1e7);
  payload.altitudeMm = static_cast<int32_t>(altitudeM_ * 1000.0f);
  payload.speedMmps = static_cast<int32_t>(speedMps_ * 1000.0f);
  payload.headingCdeg = static_cast<uint16_t>(courseDeg_ * 100.0f);
  payload.satellites = satellites_;
  payload.gpsErrors = static_cast<uint16_t>(checksumErrors_);
  payload.gpsHdopCenti = hdopCenti_;
  const bool rmcFixFresh = rmcUpdatedAtMs_ != 0 &&
      static_cast<uint32_t>(nowMs - rmcUpdatedAtMs_) <= GPS_FIX_TIMEOUT_MS && rmcFixValid_;
  const bool ggaFixFresh = ggaUpdatedAtMs_ != 0 &&
      static_cast<uint32_t>(nowMs - ggaUpdatedAtMs_) <= GPS_FIX_TIMEOUT_MS && ggaFixValid_;
  const bool positionFresh = positionUpdatedAtMs_ != 0 &&
      static_cast<uint32_t>(nowMs - positionUpdatedAtMs_) <= GPS_FIELD_TIMEOUT_MS;
  if ((rmcFixFresh || ggaFixFresh) && positionFresh) payload.flags |= 0x01U;
  if (antennaOk_) payload.flags |= 0x02U;
  if (courseUsable(nowMs)) payload.flags |= 0x04U;
  if (altitudeUpdatedAtMs_ != 0 &&
      static_cast<uint32_t>(nowMs - altitudeUpdatedAtMs_) <= GPS_FIELD_TIMEOUT_MS) payload.flags |= 0x08U;
  if (lastSentenceMs_ != 0 &&
      static_cast<uint32_t>(nowMs - lastSentenceMs_) <= GPS_FIELD_TIMEOUT_MS) payload.flags |= 0x10U;
}

bool GpsNmeaParser::courseUsable(uint32_t nowMs) const {
  const bool fixFresh =
      (rmcUpdatedAtMs_ != 0 && static_cast<uint32_t>(nowMs - rmcUpdatedAtMs_) <= GPS_FIX_TIMEOUT_MS && rmcFixValid_) ||
      (ggaUpdatedAtMs_ != 0 && static_cast<uint32_t>(nowMs - ggaUpdatedAtMs_) <= GPS_FIX_TIMEOUT_MS && ggaFixValid_);
  const bool speedFresh = speedUpdatedAtMs_ != 0 &&
      static_cast<uint32_t>(nowMs - speedUpdatedAtMs_) <= GPS_FIELD_TIMEOUT_MS;
  const bool courseFresh = courseUpdatedAtMs_ != 0 &&
      static_cast<uint32_t>(nowMs - courseUpdatedAtMs_) <= GPS_FIELD_TIMEOUT_MS;
  return fixFresh && speedFresh && courseFresh && speedMps_ >= GPS_COURSE_MIN_SPEED_MPS;
}

// --- MPU6050 ---
namespace {
constexpr float RAD_TO_DEG_F = 180.0f / PI;

float wrap360(float degrees) {
  while (degrees >= 360.0f) degrees -= 360.0f;
  while (degrees < 0.0f) degrees += 360.0f;
  return degrees;
}

int16_t clampToInt16(float value) {
  if (!isfinite(value)) return 0;
  if (value > 32767.0f) return 32767;
  if (value < -32768.0f) return -32768;
  return static_cast<int16_t>(lroundf(value));
}
}  // namespace

bool Mpu6050Reader::begin() {
  Wire.begin(PIN_I2C_SDA, PIN_I2C_SCL, 400000);
  Wire.setTimeOut(25);
  initialized_ = false;

  auto writeRegister = [](uint8_t reg, uint8_t value) {
    Wire.beginTransmission(MPU_ADDR);
    Wire.write(reg);
    Wire.write(value);
    return Wire.endTransmission() == 0;
  };

  // Wake, +-8g accel, +-500 dps gyro, ~44/42 Hz DLPF, 50 Hz output.
  initialized_ = writeRegister(0x6B, 0x00) &&
      writeRegister(0x1C, 0x10) &&
      writeRegister(0x1B, 0x08) &&
      writeRegister(0x1A, 0x03) &&
      writeRegister(0x19, 19);
  if (initialized_) consecutiveErrors_ = 0;
  if (initialized_ && !flashLoaded_) loadCalibration();
  return initialized_;
}

void Mpu6050Reader::loadCalibration() {
  flashLoaded_ = true;
  Preferences preferences;
  if (!preferences.begin(NODE_NVS_NAMESPACE, true)) return;
  if (preferences.getBool("imu_valid", false)) {
    const float bias[3] = {preferences.getFloat("imu_bx", 0.0f),
                           preferences.getFloat("imu_by", 0.0f),
                           preferences.getFloat("imu_bz", 0.0f)};
    bool plausible = true;
    for (float b : bias) plausible = plausible && isfinite(b) && fabsf(b) < IMU_MAX_GYRO_BIAS_DPS;
    if (plausible) {
      for (int axis = 0; axis < 3; ++axis) gyroBiasDps_[axis] = bias[axis];
      biasValid_ = true;
      biasSource_ = IMU_BIAS_FLASH;
    }
  }
  if (preferences.getBool("imu_lvl", false)) {
    const float roll = preferences.getFloat("imu_lr", 0.0f);
    const float pitch = preferences.getFloat("imu_lp", 0.0f);
    if (isfinite(roll) && isfinite(pitch) &&
        fabsf(roll) <= IMU_LEVEL_MAX_TILT_DEG && fabsf(pitch) <= IMU_LEVEL_MAX_TILT_DEG) {
      levelRollDeg_ = roll;
      levelPitchDeg_ = pitch;
      levelValid_ = true;
    }
  }
  calibrationCount_ = preferences.getUShort("imu_cnt", 0);
  calTemperatureC_ = preferences.getFloat("imu_tc", 0.0f);
  preferences.end();
}

bool Mpu6050Reader::readRaw(int16_t& ax, int16_t& ay, int16_t& az, int16_t& temp,
                             int16_t& gx, int16_t& gy, int16_t& gz) {
  Wire.beginTransmission(MPU_ADDR);
  Wire.write(0x3B);
  if (Wire.endTransmission(false) != 0) return false;
  if (Wire.requestFrom(MPU_ADDR, static_cast<uint8_t>(14)) != 14) return false;
  ax = (Wire.read() << 8) | Wire.read();
  ay = (Wire.read() << 8) | Wire.read();
  az = (Wire.read() << 8) | Wire.read();
  temp = (Wire.read() << 8) | Wire.read();
  gx = (Wire.read() << 8) | Wire.read();
  gy = (Wire.read() << 8) | Wire.read();
  gz = (Wire.read() << 8) | Wire.read();
  return true;
}

void Mpu6050Reader::resetWindow() {
  windowSamples_ = 0;
  windowTempSum_ = 0.0;
  for (int axis = 0; axis < 3; ++axis) {
    windowGyroSum_[axis] = 0.0;
    windowAccelSum_[axis] = 0.0;
  }
}

void Mpu6050Reader::failUserCalibration(uint8_t reason) {
  windowMode_ = WindowMode::NONE;
  resetWindow();
  calState_ = IMU_CAL_FAILED;
  calFailReason_ = reason;
  calProgress_ = 0;
#if ARDUINO_USB_CDC_ON_BOOT
  Serial.printf("[IMU] calibration failed, reason=%u\n", reason);
#endif
}

void Mpu6050Reader::startUserCalibration(uint32_t nowMs) {
  if (!initialized_) {
    calState_ = IMU_CAL_FAILED;
    calFailReason_ = IMU_CAL_FAIL_IMU_OFFLINE;
    calProgress_ = 0;
    return;
  }
  // The main board repeats every command frame; one request, one calibration.
  if (windowMode_ == WindowMode::USER) return;
  windowMode_ = WindowMode::USER;
  resetWindow();
  calStartedMs_ = nowMs;
  calState_ = IMU_CAL_RUNNING;
  calFailReason_ = IMU_CAL_FAIL_NONE;
  calProgress_ = 0;
#if ARDUINO_USB_CDC_ON_BOOT
  Serial.println("[IMU] user calibration started");
#endif
}

// Collects one continuous stationary window. Any sample that moves restarts
// it, so a bump halfway through can never leak into the bias.
void Mpu6050Reader::feedWindow(uint32_t nowMs, const float gyro[3], const float accel[3]) {
  if (windowMode_ == WindowMode::USER &&
      static_cast<uint32_t>(nowMs - calStartedMs_) > IMU_USER_CALIBRATION_TIMEOUT_MS) {
    failUserCalibration(IMU_CAL_FAIL_MOVING);
    return;
  }
  const float norm = sqrtf(accel[0] * accel[0] + accel[1] * accel[1] + accel[2] * accel[2]);
  bool still = fabsf(norm - 1.0f) <= IMU_STILL_ACCEL_NORM_TOL_G;
  for (int axis = 0; still && axis < 3; ++axis) {
    if (windowSamples_ == 0) {
      // First sample: only a bias-sized rate can be a car at rest.
      still = fabsf(gyro[axis]) < IMU_MAX_GYRO_BIAS_DPS + IMU_STILL_GYRO_DEV_DPS;
    } else {
      const float gyroMean = static_cast<float>(windowGyroSum_[axis] / windowSamples_);
      const float accelMean = static_cast<float>(windowAccelSum_[axis] / windowSamples_);
      still = fabsf(gyro[axis] - gyroMean) <= IMU_STILL_GYRO_DEV_DPS &&
              fabsf(accel[axis] - accelMean) <= IMU_STILL_ACCEL_DEV_G;
    }
  }
  if (!still) {
    resetWindow();
    if (windowMode_ == WindowMode::USER) calProgress_ = 0;
    return;
  }
  for (int axis = 0; axis < 3; ++axis) {
    windowGyroSum_[axis] += gyro[axis];
    windowAccelSum_[axis] += accel[axis];
  }
  windowTempSum_ += temperatureC_;
  windowSamples_++;
  if (windowMode_ == WindowMode::USER) {
    calProgress_ = static_cast<uint8_t>(min<uint32_t>(99U,
        static_cast<uint32_t>(windowSamples_) * 100U / IMU_CALIBRATION_SAMPLES));
  }
  if (windowSamples_ >= IMU_CALIBRATION_SAMPLES) finishWindow();
}

void Mpu6050Reader::finishWindow() {
  const double n = windowSamples_;
  float bias[3];
  float accel[3];
  bool biasPlausible = true;
  for (int axis = 0; axis < 3; ++axis) {
    bias[axis] = static_cast<float>(windowGyroSum_[axis] / n);
    accel[axis] = static_cast<float>(windowAccelSum_[axis] / n);
    biasPlausible = biasPlausible && fabsf(bias[axis]) < IMU_MAX_GYRO_BIAS_DPS;
  }
  const float temperature = static_cast<float>(windowTempSum_ / n);
  const WindowMode mode = windowMode_;
  windowMode_ = WindowMode::NONE;
  resetWindow();

  if (mode == WindowMode::BOOT) {
    // An implausible bias with nothing stored keeps the IMU invalid and lets
    // the boot window try again; with a stored bias, keep using it.
    bootRefreshDone_ = biasValid_ || biasPlausible;
    if (!biasPlausible) return;
    const bool firstEver = !biasValid_;
    for (int axis = 0; axis < 3; ++axis) gyroBiasDps_[axis] = bias[axis];
    biasValid_ = true;
    biasSource_ = IMU_BIAS_BOOT;
    if (firstEver) {
      // Never calibrated before: keep this bias so the next boot is valid at once.
      Preferences preferences;
      if (preferences.begin(NODE_NVS_NAMESPACE, false)) {
        preferences.putFloat("imu_bx", bias[0]);
        preferences.putFloat("imu_by", bias[1]);
        preferences.putFloat("imu_bz", bias[2]);
        preferences.putFloat("imu_tc", temperature);
        preferences.putBool("imu_valid", true);
        preferences.end();
      }
      calTemperatureC_ = temperature;
    }
#if ARDUINO_USB_CDC_ON_BOOT
    Serial.printf("[IMU] boot bias refresh=(%.3f,%.3f,%.3f) dps temp=%.1fC\n",
                  bias[0], bias[1], bias[2], temperature);
#endif
    return;
  }

  // User calibration: gyro bias plus mounting tilt, both written to flash.
  if (!biasPlausible) {
    failUserCalibration(IMU_CAL_FAIL_BIAS_RANGE);
    return;
  }
  const float norm = sqrtf(accel[0] * accel[0] + accel[1] * accel[1] + accel[2] * accel[2]);
  const float tiltDeg = acosf(constrain(accel[2] / norm, -1.0f, 1.0f)) * RAD_TO_DEG_F;
  if (tiltDeg > IMU_LEVEL_MAX_TILT_DEG) {
    failUserCalibration(IMU_CAL_FAIL_TILTED);
    return;
  }
  const float levelRoll = atan2f(accel[1], accel[2]) * RAD_TO_DEG_F;
  const float levelPitch = atan2f(-accel[0], sqrtf(accel[1] * accel[1] + accel[2] * accel[2])) * RAD_TO_DEG_F;
  for (int axis = 0; axis < 3; ++axis) gyroBiasDps_[axis] = bias[axis];
  levelRollDeg_ = levelRoll;
  levelPitchDeg_ = levelPitch;
  // The window mean is where the board sits now: start the filter there so
  // the reported attitude reads level immediately.
  rollDeg_ = levelRoll;
  pitchDeg_ = levelPitch;
  biasValid_ = true;
  levelValid_ = true;
  bootRefreshDone_ = true;
  biasSource_ = IMU_BIAS_USER;
  calTemperatureC_ = temperature;
  if (calibrationCount_ < UINT16_MAX) calibrationCount_++;
  Preferences preferences;
  if (preferences.begin(NODE_NVS_NAMESPACE, false)) {
    preferences.putFloat("imu_bx", bias[0]);
    preferences.putFloat("imu_by", bias[1]);
    preferences.putFloat("imu_bz", bias[2]);
    preferences.putBool("imu_valid", true);
    preferences.putFloat("imu_lr", levelRoll);
    preferences.putFloat("imu_lp", levelPitch);
    preferences.putBool("imu_lvl", true);
    preferences.putFloat("imu_tc", temperature);
    preferences.putUShort("imu_cnt", calibrationCount_);
    preferences.end();
  }
  calState_ = IMU_CAL_SUCCEEDED;
  calFailReason_ = IMU_CAL_FAIL_NONE;
  calProgress_ = 100;
#if ARDUINO_USB_CDC_ON_BOOT
  Serial.printf("[IMU] calibrated bias=(%.3f,%.3f,%.3f) dps level=(%.2f,%.2f) deg temp=%.1fC\n",
                bias[0], bias[1], bias[2], levelRoll, levelPitch, temperature);
#endif
}

void Mpu6050Reader::update(uint32_t nowMs) {
  if (!initialized_) {
    if (windowMode_ == WindowMode::USER) failUserCalibration(IMU_CAL_FAIL_IMU_OFFLINE);
    else if (windowMode_ == WindowMode::BOOT) windowMode_ = WindowMode::NONE;
    if (lastReinitAttemptMs_ == 0 ||
        static_cast<uint32_t>(nowMs - lastReinitAttemptMs_) >= IMU_REINIT_INTERVAL_MS) {
      lastReinitAttemptMs_ = nowMs;
      begin();
      lastSampleMs_ = nowMs;
    }
    return;
  }
  if (nowMs - lastSampleMs_ < IMU_SAMPLE_INTERVAL_MS) return;
  const float dtSeconds = lastSampleMs_ == 0 ? 0.02f :
      constrain((nowMs - lastSampleMs_) / 1000.0f, 0.005f, 0.1f);
  lastSampleMs_ = nowMs;

  int16_t ax, ay, az, rawTemp, gx, gy, gz;
  if (!readRaw(ax, ay, az, rawTemp, gx, gy, gz)) {
    if (errors_ < UINT16_MAX) errors_++;
    if (consecutiveErrors_ < UINT8_MAX) consecutiveErrors_++;
    if (consecutiveErrors_ >= IMU_FAILURE_REINIT_COUNT) initialized_ = false;
    return;
  }
  consecutiveErrors_ = 0;
  lastValidSampleMs_ = nowMs;
  // +-8g range: 4096 LSB/g; +-500 deg/s: 65.5 LSB/(deg/s).
  const float accel[3] = {ax / 4096.0f, ay / 4096.0f, az / 4096.0f};
  const float gyro[3] = {gx / 65.5f, gy / 65.5f, gz / 65.5f};
  temperatureC_ = rawTemp / 340.0f + 36.53f;

  // Software low-pass filter removes high-frequency vibration before deriving
  // the gravity vector. Alpha 0.16 is responsive without reacting to each hit.
  constexpr float ACCEL_ALPHA = 0.16f;
  filteredAxg_ += ACCEL_ALPHA * (accel[0] - filteredAxg_);
  filteredAyg_ += ACCEL_ALPHA * (accel[1] - filteredAyg_);
  filteredAzg_ += ACCEL_ALPHA * (accel[2] - filteredAzg_);
  const float accelNorm = sqrtf(filteredAxg_ * filteredAxg_ +
                                filteredAyg_ * filteredAyg_ +
                                filteredAzg_ * filteredAzg_);
  const float accelRollDeg = atan2f(filteredAyg_, filteredAzg_) * RAD_TO_DEG_F;
  const float accelPitchDeg = atan2f(-filteredAxg_,
      sqrtf(filteredAyg_ * filteredAyg_ + filteredAzg_ * filteredAzg_)) * RAD_TO_DEG_F;

  if (!attitudeInitialized_) {
    rollDeg_ = accelRollDeg;
    pitchDeg_ = accelPitchDeg;
    attitudeInitialized_ = true;
  }

  // Boot refresh: gyro bias drifts with temperature, so re-measure it once
  // whenever the car stands still shortly after boot (or until a first bias
  // exists at all). A stored bias keeps the IMU valid in the meantime.
  if (windowMode_ == WindowMode::NONE && !bootRefreshDone_ &&
      (!biasValid_ || nowMs < IMU_BOOT_REFRESH_WINDOW_MS)) {
    windowMode_ = WindowMode::BOOT;
    resetWindow();
  } else if (windowMode_ == WindowMode::BOOT && biasValid_ &&
             nowMs >= IMU_BOOT_REFRESH_WINDOW_MS) {
    windowMode_ = WindowMode::NONE;  // never parked long enough: keep the stored bias
    bootRefreshDone_ = true;
    resetWindow();
  }
  if (windowMode_ != WindowMode::NONE) feedWindow(nowMs, gyro, accel);

  if (!biasValid_) {
    // No bias yet: settle to the gravity attitude and report no rotation.
    rollDeg_ += 0.12f * (accelRollDeg - rollDeg_);
    pitchDeg_ += 0.12f * (accelPitchDeg - pitchDeg_);
    yawRateDps_ = 0.0f;
    return;
  }
  const float correctedGx = gyro[0] - gyroBiasDps_[0];
  const float correctedGy = gyro[1] - gyroBiasDps_[1];
  float correctedGz = gyro[2] - gyroBiasDps_[2];

  // Complementary attitude filter. During strong linear acceleration, trust
  // gyro prediction and temporarily reduce gravity correction.
  const float complementaryAlpha = (accelNorm > 0.78f && accelNorm < 1.22f) ? 0.975f : 0.995f;
  rollDeg_ = complementaryAlpha * (rollDeg_ + correctedGx * dtSeconds) +
             (1.0f - complementaryAlpha) * accelRollDeg;
  pitchDeg_ = complementaryAlpha * (pitchDeg_ + correctedGy * dtSeconds) +
              (1.0f - complementaryAlpha) * accelPitchDeg;

  if (fabsf(correctedGz) < 0.30f) correctedGz = 0.0f;
  // Extra low-pass on yaw rate prevents single-sample direction jumps.
  yawRateDps_ += 0.20f * (correctedGz - yawRateDps_);
  if (fabsf(yawRateDps_) < 0.08f) yawRateDps_ = 0.0f;
  yawDeg_ = wrap360(yawDeg_ + yawRateDps_ * dtSeconds);
}

void Mpu6050Reader::correctYawFromGps(float courseDeg) {
  if (!initialized_ || !biasValid_) return;
  courseDeg = wrap360(courseDeg);
  if (!yawReferenced_) {
    yawDeg_ = courseDeg;
    yawReferenced_ = true;
    return;
  }
  float error = courseDeg - yawDeg_;
  while (error > 180.0f) error -= 360.0f;
  while (error < -180.0f) error += 360.0f;
  yawDeg_ = wrap360(yawDeg_ + 0.15f * error);
}

void Mpu6050Reader::fillImuFields(SensorNodePayload& payload, uint32_t nowMs) const {
  // Level calibration: report attitude relative to how the board sat on flat ground.
  payload.rollCdeg = clampToInt16((rollDeg_ - levelRollDeg_) * 100.0f);
  payload.pitchCdeg = clampToInt16((pitchDeg_ - levelPitchDeg_) * 100.0f);
  payload.yawRateCdegps = clampToInt16(yawRateDps_ * 100.0f);
  payload.yawCdeg = static_cast<uint16_t>(yawDeg_ * 100.0f);
  payload.imuErrors = errors_;
  const bool fresh = lastValidSampleMs_ != 0 &&
      static_cast<uint32_t>(nowMs - lastValidSampleMs_) <= IMU_STALE_TIMEOUT_MS;
  if (initialized_ && attitudeInitialized_ && biasValid_ && fresh) {
    payload.flags |= 0x20U;
  }
  // bit7 (protocol v10): integrated yaw has been anchored to a GPS course at
  // least once, i.e. it is a north-referenced heading, not boot-relative.
  if (yawReferenced_) payload.flags |= 0x80U;
}

void Mpu6050Reader::fillCalibrationStatus(SensorNodeImuCalPayload& payload) const {
  payload.state = calState_;
  payload.progressPercent = calProgress_;
  payload.failReason = calFailReason_;
  payload.biasSource = biasValid_ ? biasSource_ : IMU_BIAS_NONE;
  for (int axis = 0; axis < 3; ++axis) {
    payload.gyroBiasMdps[axis] = clampToInt16(gyroBiasDps_[axis] * 1000.0f);
  }
  payload.levelRollCdeg = clampToInt16(levelRollDeg_ * 100.0f);
  payload.levelPitchCdeg = clampToInt16(levelPitchDeg_ * 100.0f);
  payload.temperatureCdeg = clampToInt16(temperatureC_ * 100.0f);
  payload.calTemperatureCdeg = clampToInt16(calTemperatureC_ * 100.0f);
  payload.calibrationCount = calibrationCount_;
  payload.levelValid = levelValid_ ? 1 : 0;
  payload.reserved = 0;
}

// --- NodeLink (CRC16 binary frame to main controller) ---
void NodeLink::begin() {
  serial_.setTxBufferSize(2048);
  serial_.begin(LINK_BAUD, SERIAL_8N1, PIN_LINK_RX, PIN_LINK_TX);
}

void NodeLink::send(const SensorNodePayload& payload) {
  sendFrame(SENSOR_NODE_MESSAGE_TYPE, &payload, sizeof(payload));
}

bool NodeLink::sendLidar(const SensorNodeLidarPayload& payload) {
  const size_t frameSize = sizeof(payload) + 8U;
  if (serial_.availableForWrite() < static_cast<int>(frameSize)) {
    droppedLidarFrames_++;
    return false;
  }
  sendFrame(SENSOR_NODE_LIDAR_MESSAGE_TYPE, &payload, sizeof(payload));
  return true;
}

void NodeLink::sendImuCalibration(const SensorNodeImuCalPayload& payload) {
  sendFrame(SENSOR_NODE_IMU_CAL_MESSAGE_TYPE, &payload, sizeof(payload));
}

void NodeLink::sendFrame(uint8_t messageType, const void* payload,
                         uint16_t payloadLength) {
  // Frame: [0xA5][0x5A][ver][type][len(2)][payload][crc16(2)]
  constexpr size_t MAX_PAYLOAD = sizeof(SensorNodeLidarPayload);
  if (!payload || payloadLength > MAX_PAYLOAD) return;
  uint8_t frame[2 + 1 + 1 + 2 + MAX_PAYLOAD + 2];
  frame[0] = 0xA5;
  frame[1] = 0x5A;
  frame[2] = SENSOR_NODE_PROTOCOL_VERSION;
  frame[3] = messageType;
  frame[4] = static_cast<uint8_t>(payloadLength & 0xFF);
  frame[5] = static_cast<uint8_t>((payloadLength >> 8) & 0xFF);
  memcpy(frame + 6, payload, payloadLength);
  const uint16_t crc = crc16(frame + 2, 4 + payloadLength);
  frame[6 + payloadLength] = static_cast<uint8_t>(crc & 0xFF);
  frame[7 + payloadLength] = static_cast<uint8_t>((crc >> 8) & 0xFF);
  serial_.write(frame, static_cast<size_t>(payloadLength) + 8U);
}

uint8_t NodeLink::pollCommand() {
  uint8_t budget = 64;
  while (budget-- > 0 && serial_.available()) {
    const uint8_t value = static_cast<uint8_t>(serial_.read());
    if (commandLength_ == 0 && value != SENSOR_NODE_COMMAND_MAGIC_0) continue;
    if (commandLength_ == 1 && value != SENSOR_NODE_COMMAND_MAGIC_1) {
      commandLength_ = value == SENSOR_NODE_COMMAND_MAGIC_0 ? 1 : 0;
      commandBuffer_[0] = value;
      continue;
    }
    commandBuffer_[commandLength_++] = value;
    if (commandLength_ != sizeof(commandBuffer_)) continue;
    commandLength_ = 0;
    const uint8_t checksum = commandBuffer_[0] ^ commandBuffer_[1] ^
        commandBuffer_[2] ^ commandBuffer_[3];
    if (checksum != commandBuffer_[4] ||
        commandBuffer_[2] != SENSOR_NODE_PROTOCOL_VERSION) continue;
    if (commandBuffer_[3] == SENSOR_NODE_COMMAND_ENTER_OTA_AP ||
        commandBuffer_[3] == SENSOR_NODE_COMMAND_EXIT_OTA_AP ||
        commandBuffer_[3] == SENSOR_NODE_COMMAND_CALIBRATE_IMU) {
      return commandBuffer_[3];
    }
  }
  return 0;
}
