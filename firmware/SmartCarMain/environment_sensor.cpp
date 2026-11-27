#include "environment_sensor.h"
#include "config.h"

#include <esp_attr.h>
#include <esp_cpu.h>
#include <soc/gpio_reg.h>
#include <soc/soc.h>

namespace {
constexpr uint32_t DHT_PULSE_TIMEOUT_US = 150;
// The sensor answers with ~80 us LOW + ~80 us HIGH; data-bit LOWs are ~50 us.
// Anything shorter means the response was missed and the frame would be read
// one bit late (every byte shifted left), so reject it up front.
constexpr uint32_t DHT_MIN_RESPONSE_US = 60;
constexpr uint32_t DHT_DIAG_PRINT_INTERVAL_MS = 60000;

// Serial diagnostics: where each failed read died, to tell a silent sensor,
// a timing upset and a corrupted payload apart. Written only by the DHT task.
enum class DhtFailure : uint8_t { NONE, NO_RESPONSE, HANDSHAKE, BIT_TIMEOUT, CHECKSUM, RANGE };
struct DhtDiagnostics {
  uint32_t ok = 0;
  uint32_t noResponse = 0;
  uint32_t handshake = 0;
  uint32_t bitTimeout = 0;
  uint32_t checksum = 0;
  uint32_t range = 0;
  uint16_t streak = 0;
  uint16_t maxStreak = 0;
  int8_t lastFailedBit = -1;
  uint8_t lastBadPayload[5] = {};
  uint32_t lastPrintMs = 0;
} dhtDiag;
DhtFailure lastDhtFailure = DhtFailure::NONE;
int8_t lastDhtFailedBit = -1;

uint32_t readMedianBatteryMilliVolts() {
  uint32_t samples[BATT_SAMPLE_COUNT] = {};
  for (uint8_t i = 0; i < BATT_SAMPLE_COUNT; ++i) {
    samples[i] = analogReadMilliVolts(PIN_BATTERY_ADC);
    delayMicroseconds(120);
  }

  // Insertion sort is small and deterministic for the fixed 15-sample window.
  for (uint8_t i = 1; i < BATT_SAMPLE_COUNT; ++i) {
    const uint32_t value = samples[i];
    int8_t j = static_cast<int8_t>(i) - 1;
    while (j >= 0 && samples[j] > value) {
      samples[j + 1] = samples[j];
      --j;
    }
    samples[j + 1] = value;
  }
  return samples[BATT_SAMPLE_COUNT / 2];
}

// The pulse decoder runs from IRAM and reads the GPIO input register and the
// CPU cycle counter directly. Running it from flash through digitalRead()/
// micros() let cache contention with the Wi-Fi core stall the loop by ~20 us
// now and then, enough to see an edge late and reject ~4% of reads.
static_assert(PIN_DHT11_DATA < 32, "DHT11 pin must live in GPIO_IN_REG");
uint32_t dhtCyclesPerUs = 240;  // refreshed from the CPU clock before each read

inline IRAM_ATTR uint32_t dhtLevel() {
  return (REG_READ(GPIO_IN_REG) >> PIN_DHT11_DATA) & 1U;
}

IRAM_ATTR bool waitForLevel(uint32_t level, uint32_t timeoutUs) {
  const uint32_t limit = timeoutUs * dhtCyclesPerUs;
  const uint32_t started = esp_cpu_get_cycle_count();
  while (dhtLevel() != level) {
    if (esp_cpu_get_cycle_count() - started >= limit) return false;
  }
  return true;
}

IRAM_ATTR bool measureLevel(uint32_t level, uint32_t& durationUs) {
  if (!waitForLevel(level, DHT_PULSE_TIMEOUT_US)) return false;
  const uint32_t limit = DHT_PULSE_TIMEOUT_US * dhtCyclesPerUs;
  const uint32_t started = esp_cpu_get_cycle_count();
  while (dhtLevel() == level) {
    if (esp_cpu_get_cycle_count() - started >= limit) return false;
  }
  durationUs = (esp_cpu_get_cycle_count() - started) / dhtCyclesPerUs;
  return true;
}

IRAM_ATTR bool readTimedPayload(uint8_t data[5]) {
  uint32_t pulseUs = 0;
  // Wait for the released bus to rise first, so a residual LOW from our own
  // start pulse is never mistaken for the sensor's response.
  if (!waitForLevel(HIGH, DHT_PULSE_TIMEOUT_US) || !measureLevel(LOW, pulseUs)) {
    lastDhtFailure = DhtFailure::NO_RESPONSE;
    return false;
  }
  uint32_t responseHighUs = 0;
  if (pulseUs < DHT_MIN_RESPONSE_US || !measureLevel(HIGH, responseHighUs) ||
      responseHighUs < DHT_MIN_RESPONSE_US) {
    lastDhtFailure = DhtFailure::HANDSHAKE;
    return false;
  }

  for (uint8_t bit = 0; bit < 40; ++bit) {
    uint32_t lowUs = 0;
    uint32_t highUs = 0;
    if (!measureLevel(LOW, lowUs) || !measureLevel(HIGH, highUs)) {
      lastDhtFailure = DhtFailure::BIT_TIMEOUT;
      lastDhtFailedBit = static_cast<int8_t>(bit);
      return false;
    }
    data[bit / 8] <<= 1;
    if (highUs > 45) data[bit / 8] |= 1;
  }
  return true;
}

bool readDht11(int& temperature, int& humidity) {
  uint8_t data[5] = {};
  lastDhtFailure = DhtFailure::NONE;
  lastDhtFailedBit = -1;

  // The pin stays open-drain with pull-up (see begin()), so starting a read is
  // just LOW then release. Switching it OUTPUT -> INPUT with pinMode() here took
  // long enough on core 3.x that the sensor's 80 us response was sometimes
  // already over, which shifted every byte by one bit (~30% failed reads).
  digitalWrite(PIN_DHT11_DATA, LOW);
  delay(20);

  // Interrupts could distort the 26/70 us data pulses. Protect only the ~4 ms
  // response/data section; the 20 ms start pulse stays interruptible.
  dhtCyclesPerUs = getCpuFrequencyMhz();
  noInterrupts();
  REG_WRITE(GPIO_OUT_W1TS_REG, 1U << PIN_DHT11_DATA);  // release; the pull-up raises the bus
  const bool timingOk = readTimedPayload(data);
  interrupts();
  if (!timingOk) return false;

  if (data[4] != static_cast<uint8_t>(data[0] + data[1] + data[2] + data[3])) {
    lastDhtFailure = DhtFailure::CHECKSUM;
    memcpy(dhtDiag.lastBadPayload, data, sizeof(dhtDiag.lastBadPayload));
    return false;
  }
  humidity = data[0];
  temperature = data[2];
  if (humidity < 0 || humidity > 100 || temperature < -20 || temperature > 80) {
    lastDhtFailure = DhtFailure::RANGE;
    memcpy(dhtDiag.lastBadPayload, data, sizeof(dhtDiag.lastBadPayload));
    return false;
  }
  return true;
}

void recordDhtDiagnostics(bool valid, uint32_t nowMs, int temperature, int humidity) {
  if (valid) {
    dhtDiag.ok++;
    dhtDiag.streak = 0;
  } else {
    switch (lastDhtFailure) {
      case DhtFailure::NO_RESPONSE: dhtDiag.noResponse++; break;
      case DhtFailure::HANDSHAKE: dhtDiag.handshake++; break;
      case DhtFailure::BIT_TIMEOUT:
        dhtDiag.bitTimeout++;
        dhtDiag.lastFailedBit = lastDhtFailedBit;
        break;
      case DhtFailure::CHECKSUM: dhtDiag.checksum++; break;
      case DhtFailure::RANGE: dhtDiag.range++; break;
      case DhtFailure::NONE: break;
    }
    if (dhtDiag.streak < UINT16_MAX) dhtDiag.streak++;
    if (dhtDiag.streak > dhtDiag.maxStreak) dhtDiag.maxStreak = dhtDiag.streak;
  }
  if (static_cast<uint32_t>(nowMs - dhtDiag.lastPrintMs) < DHT_DIAG_PRINT_INTERVAL_MS) return;
  dhtDiag.lastPrintMs = nowMs;
  const uint8_t* bad = dhtDiag.lastBadPayload;
  Serial.printf(
      "[DHT] ok=%lu noresp=%lu handshake=%lu bit=%lu(last@%d) checksum=%lu range=%lu "
      "streak=%u max_streak=%u last=%dC/%d%% bad=%02X %02X %02X %02X %02X\n",
      static_cast<unsigned long>(dhtDiag.ok), static_cast<unsigned long>(dhtDiag.noResponse),
      static_cast<unsigned long>(dhtDiag.handshake), static_cast<unsigned long>(dhtDiag.bitTimeout),
      dhtDiag.lastFailedBit, static_cast<unsigned long>(dhtDiag.checksum),
      static_cast<unsigned long>(dhtDiag.range), dhtDiag.streak, dhtDiag.maxStreak,
      temperature, humidity, bad[0], bad[1], bad[2], bad[3], bad[4]);
}
}

void EnvironmentSensor::begin() {
  analogReadResolution(12);
  analogSetPinAttenuation(PIN_BATTERY_ADC, ADC_11db);
  pinMode(PIN_BATTERY_ADC, INPUT);
  // Open-drain with pull-up: HIGH releases the bus, and digitalRead() still
  // sees the pad, so a read never has to switch the pin mode.
  pinMode(PIN_DHT11_DATA, OUTPUT_OPEN_DRAIN | PULLUP);
  digitalWrite(PIN_DHT11_DATA, HIGH);

  if (DHT11_ENABLED) {
    // Keep the DHT11's 18 ms start pulse and timing-sensitive read out of the
    // control/WebSocket loop. Pinning it to the Arduino core also keeps the
    // WiFi stack on its own core; only the ~4 ms pulse decode is interrupt-free.
    const BaseType_t created = xTaskCreatePinnedToCore(
        dhtTaskEntry, "dht11_reader", 3072, this, 1, &dhtTaskHandle_,
        ARDUINO_RUNNING_CORE);
    if (created != pdPASS) {
      dhtTaskHandle_ = nullptr;
      Serial.println("[DHT11] background task creation failed; using fallback polling");
    }
  }
}

void EnvironmentSensor::update(uint32_t nowMs) {
  if (firstBatteryRead_ ||
      static_cast<uint32_t>(nowMs - lastBatteryReadMs_) >= BATT_SAMPLE_INTERVAL_MS) {
    lastBatteryReadMs_ = nowMs;
    const uint32_t medianMv = readMedianBatteryMilliVolts();
    const float measuredAdcVoltage = medianMv / 1000.0f;
    const float measuredBatteryVoltage = measuredAdcVoltage * BATTERY_DIVIDER_RATIO;
    const bool valid = medianMv > 0 && measuredAdcVoltage <= BATT_ADC_VREF &&
        measuredBatteryVoltage <= BATTERY_MAX_EXPECTED_V;

    if (valid) {
      if (firstBatteryRead_) {
        filteredBatteryVoltage_ = measuredBatteryVoltage;
      } else {
        filteredBatteryVoltage_ +=
            BATT_EMA_ALPHA * (measuredBatteryVoltage - filteredBatteryVoltage_);
      }

      portENTER_CRITICAL(&snapshotMux_);
      if (firstBatteryRead_ ||
          fabsf(filteredBatteryVoltage_ - snapshot_.batteryVoltage) >= BATT_DISPLAY_DEADBAND_V) {
        snapshot_.batteryVoltage = filteredBatteryVoltage_;
        snapshot_.batteryAdcVoltage = filteredBatteryVoltage_ / BATTERY_DIVIDER_RATIO;
      }
      snapshot_.voltageValid = valid;
      portEXIT_CRITICAL(&snapshotMux_);
      firstBatteryRead_ = false;
    } else {
      portENTER_CRITICAL(&snapshotMux_);
      snapshot_.voltageValid = false;
      portEXIT_CRITICAL(&snapshotMux_);
    }
  }

  // Normally DHT11 is sampled by dhtTaskLoop(). This path is only used if the
  // RTOS task could not be created, so temperature data still remains usable.
  if (DHT11_ENABLED && dhtTaskHandle_ == nullptr &&
      (firstDhtRead_ || static_cast<uint32_t>(nowMs - lastDhtReadMs_) >= DHT_MIN_INTERVAL_MS)) {
    sampleDht(nowMs);
  }
}

EnvironmentSnapshot EnvironmentSensor::snapshot() const {
  EnvironmentSnapshot copy;
  portENTER_CRITICAL(&snapshotMux_);
  copy = snapshot_;
  portEXIT_CRITICAL(&snapshotMux_);

  // Freshness is evaluated when telemetry is built, not only when a DHT read
  // completes. A stalled sensor task therefore cannot leave a permanent valid flag.
  const uint32_t nowMs = millis();
  // A failed read must not erase a previously verified value. Wi-Fi activity
  // can occasionally disturb the microsecond pulse train; freshness, rather
  // than a short consecutive-error counter, is the authoritative validity test.
  copy.dhtValid = copy.dhtLastValidAtMs > 0 &&
      static_cast<uint32_t>(nowMs - copy.dhtLastValidAtMs) <= DHT_STALE_TIMEOUT_MS;
  return copy;
}

void EnvironmentSensor::dhtTaskEntry(void* context) {
  static_cast<EnvironmentSensor*>(context)->dhtTaskLoop();
}

void EnvironmentSensor::dhtTaskLoop() {
  // DHT11 needs time to stabilize after power-up.
  vTaskDelay(pdMS_TO_TICKS(DHT_STARTUP_DELAY_MS));
  for (;;) {
    sampleDht(millis());
    vTaskDelay(pdMS_TO_TICKS(DHT_MIN_INTERVAL_MS));
  }
}

void EnvironmentSensor::sampleDht(uint32_t nowMs) {
  firstDhtRead_ = false;
  lastDhtReadMs_ = nowMs;
  int temperature = 0;
  int humidity = 0;
  const bool valid = readDht11(temperature, humidity);
  recordDhtDiagnostics(valid, nowMs, valid ? temperature : snapshot_.temperatureC,
                       valid ? humidity : snapshot_.humidityPercent);

  portENTER_CRITICAL(&snapshotMux_);
  if (valid) {
    snapshot_.temperatureC = temperature;
    snapshot_.humidityPercent = humidity;
    snapshot_.dhtConsecutiveErrors = 0;
    snapshot_.dhtLastValidAtMs = nowMs;
  } else {
    snapshot_.dhtErrors++;
    if (snapshot_.dhtConsecutiveErrors < UINT16_MAX) snapshot_.dhtConsecutiveErrors++;
  }
  snapshot_.dhtValid = snapshot_.dhtLastValidAtMs > 0 &&
      static_cast<uint32_t>(nowMs - snapshot_.dhtLastValidAtMs) <= DHT_STALE_TIMEOUT_MS;
  snapshot_.sampledAtMs = nowMs;
  portEXIT_CRITICAL(&snapshotMux_);
}
