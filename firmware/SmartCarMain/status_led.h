#pragma once

#include <Arduino.h>

enum class StatusLedState : uint8_t {
  BootSelfTest,
  MainOta,
  LowMemory,
  CommandTimeout,
  ProtocolMismatch,
  NodeOffline,
  DhtWarning,
  WaitingApp,
  GpsSearching,
  Ready,
};

struct StatusLedInputs {
  bool mainOta = false;
  bool lowMemory = false;
  bool commandTimedOut = false;
  bool protocolMismatch = false;
  bool appConnected = false;
  bool nodeOnline = false;
  bool dhtValid = false;
  bool gpsFix = false;
  uint32_t commandReceivedAtMs = 0;
};

struct StatusLedSnapshot {
  const char* state = "BOOT_SELF_TEST";
  uint8_t red = 0;
  uint8_t green = 0;
  uint8_t blue = 0;
};

class StatusLedController {
 public:
  void begin(uint32_t nowMs);
  void update(uint32_t nowMs, const StatusLedInputs& inputs);
  StatusLedSnapshot snapshot() const;

 private:
  StatusLedState state_ = StatusLedState::BootSelfTest;
  uint32_t bootStartedAtMs_ = 0;
  uint32_t lastCommandAtMs_ = 0;
  uint32_t commandPulseStartedAtMs_ = 0;
  uint32_t gpsPulseStartedAtMs_ = 0;
  uint32_t stateEnteredAtMs_ = 0;
  bool bootComplete_ = false;
  bool previousGpsFix_ = false;
  uint8_t red_ = 0;
  uint8_t green_ = 0;
  uint8_t blue_ = 0;

  void selectState(const StatusLedInputs& inputs);
  void render(uint32_t nowMs, const StatusLedInputs& inputs);
  void setColor(uint8_t red, uint8_t green, uint8_t blue);
  static uint8_t breathe(uint32_t nowMs, uint32_t periodMs,
                         uint8_t minimum, uint8_t maximum);
  static const char* stateName(StatusLedState state);
};
