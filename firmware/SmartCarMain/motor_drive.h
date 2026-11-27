#pragma once

#include <Arduino.h>

#include "drive_mixer.h"

struct MotorCommand {
  int16_t speed = 0;
  int16_t steering = 0;
  bool buzzer = false;
};

class L298NDrive {
 public:
  L298NDrive();
  void begin();
  void apply(const MotorCommand& command);
  // Normal stop must drive ENA/ENB low. Active braking (both direction inputs
  // high with EN at 100%) is available only through an explicit true argument.
  void stop(bool brake = false);
  int16_t leftPercent() const { return leftPercent_; }
  int16_t rightPercent() const { return rightPercent_; }
  bool ready() const { return pwmReady_; }

 private:
  DriveMixer mixer_;
  int16_t leftPercent_ = 0;
  int16_t rightPercent_ = 0;
  uint32_t lastApplyAtMs_ = 0;
  bool pwmReady_ = false;
  void setMotor(int inA, int inB, int enablePin, int16_t percent);
};
