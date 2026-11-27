#include "status_led.h"

#include "config.h"

void StatusLedController::begin(uint32_t nowMs) {
  bootStartedAtMs_ = nowMs;
  stateEnteredAtMs_ = nowMs;
  state_ = StatusLedState::BootSelfTest;
  setColor(0, 0, 0);
}

void StatusLedController::update(uint32_t nowMs, const StatusLedInputs& inputs) {
  if (!bootComplete_ &&
      static_cast<uint32_t>(nowMs - bootStartedAtMs_) >= STATUS_LED_BOOT_SEQUENCE_MS) {
    bootComplete_ = true;
  }

  if (inputs.commandReceivedAtMs != 0 &&
      inputs.commandReceivedAtMs != lastCommandAtMs_) {
    lastCommandAtMs_ = inputs.commandReceivedAtMs;
    commandPulseStartedAtMs_ = nowMs;
  }
  if (inputs.gpsFix && !previousGpsFix_) gpsPulseStartedAtMs_ = nowMs;
  previousGpsFix_ = inputs.gpsFix;

  const StatusLedState previousState = state_;
  selectState(inputs);
  if (state_ != previousState) stateEnteredAtMs_ = nowMs;
  render(nowMs, inputs);
}

StatusLedSnapshot StatusLedController::snapshot() const {
  StatusLedSnapshot value;
  value.state = stateName(state_);
  value.red = red_;
  value.green = green_;
  value.blue = blue_;
  return value;
}

void StatusLedController::selectState(const StatusLedInputs& inputs) {
  if (!bootComplete_) state_ = StatusLedState::BootSelfTest;
  else if (inputs.mainOta) state_ = StatusLedState::MainOta;
  else if (inputs.lowMemory) state_ = StatusLedState::LowMemory;
  else if (inputs.commandTimedOut) state_ = StatusLedState::CommandTimeout;
  else if (inputs.protocolMismatch) state_ = StatusLedState::ProtocolMismatch;
  else if (!inputs.nodeOnline) state_ = StatusLedState::NodeOffline;
  else if (!inputs.dhtValid) state_ = StatusLedState::DhtWarning;
  else if (!inputs.appConnected) state_ = StatusLedState::WaitingApp;
  else if (!inputs.gpsFix) state_ = StatusLedState::GpsSearching;
  else state_ = StatusLedState::Ready;
}

void StatusLedController::render(uint32_t nowMs, const StatusLedInputs&) {
  switch (state_) {
    case StatusLedState::BootSelfTest: {
      const uint32_t elapsed = static_cast<uint32_t>(nowMs - bootStartedAtMs_);
      const uint32_t stage = (elapsed / STATUS_LED_BOOT_STAGE_MS) % 4U;
      if (stage == 0) setColor(STATUS_LED_NORMAL_BRIGHTNESS, 0, 0);
      else if (stage == 1) setColor(STATUS_LED_NORMAL_BRIGHTNESS,
                                   STATUS_LED_NORMAL_BRIGHTNESS / 2, 0);
      else if (stage == 2) setColor(0, 0, STATUS_LED_NORMAL_BRIGHTNESS);
      else setColor(0, STATUS_LED_NORMAL_BRIGHTNESS, 0);
      break;
    }
    case StatusLedState::MainOta: {
      const uint8_t value = breathe(nowMs, STATUS_LED_BREATHE_PERIOD_MS,
                                    STATUS_LED_MIN_BRIGHTNESS,
                                    STATUS_LED_ALERT_BRIGHTNESS);
      setColor(value, 0, value);
      break;
    }
    case StatusLedState::LowMemory:
    case StatusLedState::CommandTimeout: {
      const bool on = (nowMs / STATUS_LED_RAPID_FLASH_MS) % 2U == 0;
      setColor(on ? STATUS_LED_ALERT_BRIGHTNESS : 0, 0, 0);
      break;
    }
    case StatusLedState::ProtocolMismatch: {
      const bool magenta = (nowMs / STATUS_LED_PROTOCOL_FLASH_MS) % 2U == 0;
      setColor(STATUS_LED_ALERT_BRIGHTNESS, 0,
               magenta ? STATUS_LED_ALERT_BRIGHTNESS : 0);
      break;
    }
    case StatusLedState::NodeOffline: {
      const bool on = (nowMs % STATUS_LED_SLOW_FLASH_PERIOD_MS) <
                      STATUS_LED_SLOW_FLASH_ON_MS;
      setColor(on ? STATUS_LED_NORMAL_BRIGHTNESS : 0,
               on ? STATUS_LED_NORMAL_BRIGHTNESS / 2 : 0, 0);
      break;
    }
    case StatusLedState::DhtWarning: {
      const uint32_t phase = nowMs % STATUS_LED_DOUBLE_FLASH_PERIOD_MS;
      const bool on = phase < STATUS_LED_DOUBLE_FLASH_ON_MS ||
          (phase >= STATUS_LED_DOUBLE_FLASH_GAP_MS &&
           phase < STATUS_LED_DOUBLE_FLASH_GAP_MS + STATUS_LED_DOUBLE_FLASH_ON_MS);
      setColor(on ? STATUS_LED_NORMAL_BRIGHTNESS : 0,
               on ? STATUS_LED_NORMAL_BRIGHTNESS / 2 : 0, 0);
      break;
    }
    case StatusLedState::WaitingApp: {
      const uint8_t value = breathe(nowMs, STATUS_LED_BREATHE_PERIOD_MS,
                                    STATUS_LED_MIN_BRIGHTNESS,
                                    STATUS_LED_NORMAL_BRIGHTNESS);
      setColor(0, value, value);
      break;
    }
    case StatusLedState::GpsSearching: {
      const uint8_t value = breathe(nowMs, STATUS_LED_BREATHE_PERIOD_MS,
                                    STATUS_LED_MIN_BRIGHTNESS,
                                    STATUS_LED_NORMAL_BRIGHTNESS);
      setColor(0, 0, value);
      break;
    }
    case StatusLedState::Ready: {
      const uint32_t readyAge = static_cast<uint32_t>(nowMs - stateEnteredAtMs_);
      if (readyAge < STATUS_LED_READY_PULSE_TOTAL_MS) {
        const bool on = (readyAge / STATUS_LED_READY_PULSE_STEP_MS) % 2U == 0;
        setColor(0, on ? STATUS_LED_ALERT_BRIGHTNESS : 0, 0);
        break;
      }
      const bool gpsPulse = static_cast<uint32_t>(nowMs - gpsPulseStartedAtMs_) <
                            STATUS_LED_EVENT_PULSE_MS;
      const bool commandPulse = static_cast<uint32_t>(nowMs - commandPulseStartedAtMs_) <
                                STATUS_LED_EVENT_PULSE_MS;
      if (gpsPulse) setColor(0, STATUS_LED_ALERT_BRIGHTNESS,
                            STATUS_LED_ALERT_BRIGHTNESS);
      else setColor(0, commandPulse ? STATUS_LED_ALERT_BRIGHTNESS
                                    : STATUS_LED_NORMAL_BRIGHTNESS, 0);
      break;
    }
  }
}

void StatusLedController::setColor(uint8_t red, uint8_t green, uint8_t blue) {
  if (red == red_ && green == green_ && blue == blue_) return;
  red_ = red;
  green_ = green;
  blue_ = blue;
  neopixelWrite(PIN_STATUS_RGB, red_, green_, blue_);
}

uint8_t StatusLedController::breathe(uint32_t nowMs, uint32_t periodMs,
                                     uint8_t minimum, uint8_t maximum) {
  if (periodMs < 2 || maximum <= minimum) return maximum;
  const uint32_t half = periodMs / 2;
  uint32_t phase = nowMs % periodMs;
  if (phase > half) phase = periodMs - phase;
  return static_cast<uint8_t>(minimum +
      (static_cast<uint32_t>(maximum - minimum) * phase) / half);
}

const char* StatusLedController::stateName(StatusLedState state) {
  switch (state) {
    case StatusLedState::BootSelfTest: return "BOOT_SELF_TEST";
    case StatusLedState::MainOta: return "MAIN_OTA";
    case StatusLedState::LowMemory: return "LOW_MEMORY";
    case StatusLedState::CommandTimeout: return "COMMAND_TIMEOUT";
    case StatusLedState::ProtocolMismatch: return "PROTOCOL_MISMATCH";
    case StatusLedState::NodeOffline: return "NODE_OFFLINE";
    case StatusLedState::DhtWarning: return "DHT_WARNING";
    case StatusLedState::WaitingApp: return "WAITING_APP";
    case StatusLedState::GpsSearching: return "GPS_SEARCHING";
    case StatusLedState::Ready: return "READY";
  }
  return "UNKNOWN";
}
