#pragma once

#include <math.h>
#include <stdint.h>

// Differential-drive mixer: APP speed/steering (-100..100) -> left/right duty.
//
// Pure arithmetic, no Arduino calls, so tools/DriveMixerSim can run the exact
// same code on a bare board and print sweeps. Three rules keep steering smooth:
//  1. Speed and steering are ramped separately *before* mixing, so a turn-in
//     moves both wheels at the same rate instead of the inner wheel dropping
//     fast while the outer one climbs slowly.
//  2. Pivot (turn on the spot) and arc steering are blended continuously by
//     speed. There is no threshold where the output jumps from one law to the
//     other, and the pivot's static-friction boost rises smoothly.
//  3. A wheel that has to change direction pauses at zero on its own; the
//     other side keeps driving, so the car no longer stutters mid-turn.
struct DriveMixerConfig {
  float speedAccelPerS = 180.0f;   // %/s while |speed| grows
  float speedDecelPerS = 320.0f;   // %/s toward zero
  float steerInPerS = 240.0f;      // %/s while |steering| grows
  float steerOutPerS = 480.0f;     // %/s back toward centre
  float wheelAccelPerS = 320.0f;   // per-wheel safety slew, |duty| growing
  float wheelDecelPerS = 640.0f;   // per-wheel safety slew, |duty| shrinking
  float steeringDeadzone = 4.0f;   // re-expanded so full stick stays 100
  float turnGainLowSpeed = 1.30f;  // arc steering authority at low speed...
  float turnGainHighSpeed = 1.05f; // ...tapering toward full speed
  float pivotBlendSpeed = 25.0f;   // below this |speed| the pivot law fades in
  float pivotActivation = 12.0f;   // steering at which a pivot reaches...
  float pivotMinOutput = 65.0f;    // ...the duty that just overcomes friction
  float outputDeadband = 2.0f;
  float leftTrim = 1.0f;
  float rightTrim = 1.0f;
  uint32_t reverseDwellMs = 80;    // per wheel, protects the L298N on a flip
};

class DriveMixer {
 public:
  explicit DriveMixer(const DriveMixerConfig& config = DriveMixerConfig())
      : cfg_(config) {}

  void reset() {
    speed_ = steering_ = 0.0f;
    for (Wheel& wheel : wheels_) wheel = Wheel();
  }

  // speed/steering as received from the APP; elapsedMs since the last call;
  // nowMs is any monotonic millisecond clock (wraps safely).
  void update(int speedCommand, int steeringCommand, uint32_t elapsedMs, uint32_t nowMs) {
    const float dt = static_cast<float>(elapsedMs > 100U ? 100U : elapsedMs) / 1000.0f;
    const float speedTarget = clampf(static_cast<float>(speedCommand), -100.0f, 100.0f);
    const float steeringTarget = removeDeadzone(
        clampf(static_cast<float>(steeringCommand), -100.0f, 100.0f));
    speed_ = approach(speed_, speedTarget, cfg_.speedAccelPerS, cfg_.speedDecelPerS, dt);
    steering_ = approach(steering_, steeringTarget, cfg_.steerInPerS, cfg_.steerOutPerS, dt);

    float left = 0.0f;
    float right = 0.0f;
    mix(speed_, steering_, left, right);
    left = applyDeadband(clampf(left * cfg_.leftTrim, -100.0f, 100.0f));
    right = applyDeadband(clampf(right * cfg_.rightTrim, -100.0f, 100.0f));
    stepWheel(wheels_[0], left, dt, nowMs);
    stepWheel(wheels_[1], right, dt, nowMs);
  }

  // Pure mixing law (no ramps): what the wheels settle to for a held command.
  void mix(float speed, float steering, float& left, float& right) const {
    const float speedMagnitude = fabsf(speed);
    const float turn = fabsf(steering);
    const float pivotWeight = 1.0f - clampf(speedMagnitude / cfg_.pivotBlendSpeed, 0.0f, 1.0f);
    const float gain = cfg_.turnGainLowSpeed -
        (cfg_.turnGainLowSpeed - cfg_.turnGainHighSpeed) * speedMagnitude / 100.0f;
    const float blended = pivotWeight * pivotCurve(turn) + (1.0f - pivotWeight) * turn * gain;
    const float signedTurn = steering < 0.0f ? -blended : blended;
    left = speed + signedTurn;
    right = speed - signedTurn;
    // Normalise both sides together: keeps the turning radius instead of
    // clipping one side and distorting the mix.
    const float peak = fmaxf(fabsf(left), fabsf(right));
    if (peak > 100.0f) {
      left = left * 100.0f / peak;
      right = right * 100.0f / peak;
    }
  }

  int16_t left() const { return toPercent(wheels_[0].duty); }
  int16_t right() const { return toPercent(wheels_[1].duty); }
  float rampedSpeed() const { return speed_; }
  float rampedSteering() const { return steering_; }

 private:
  struct Wheel {
    float duty = 0.0f;
    int8_t direction = 0;         // sign of the last non-zero duty
    uint32_t lastActiveMs = 0;    // last update that left the duty non-zero
  };

  DriveMixerConfig cfg_;
  float speed_ = 0.0f;
  float steering_ = 0.0f;
  Wheel wheels_[2];

  static float clampf(float value, float low, float high) {
    return value < low ? low : (value > high ? high : value);
  }

  static int16_t toPercent(float duty) {
    return static_cast<int16_t>(lroundf(duty));
  }

  float removeDeadzone(float steering) const {
    const float magnitude = fabsf(steering);
    if (magnitude <= cfg_.steeringDeadzone) return 0.0f;
    const float expanded = (magnitude - cfg_.steeringDeadzone) * 100.0f /
                           (100.0f - cfg_.steeringDeadzone);
    return steering < 0.0f ? -expanded : expanded;
  }

  // Turn on the spot: skid steering needs pivotMinOutput before the car moves
  // at all. Ramp up to it over the first few percent of stick, then spend the
  // rest of the travel on a gentle curve so slow spins are easy to hold.
  float pivotCurve(float turn) const {
    if (turn <= 0.0f) return 0.0f;
    if (turn < cfg_.pivotActivation) return turn / cfg_.pivotActivation * cfg_.pivotMinOutput;
    const float u = (turn - cfg_.pivotActivation) / (100.0f - cfg_.pivotActivation);
    return cfg_.pivotMinOutput + (100.0f - cfg_.pivotMinOutput) * u * u;
  }

  float applyDeadband(float duty) const {
    return fabsf(duty) <= cfg_.outputDeadband ? 0.0f : duty;
  }

  // Moves current toward target: growRate while |value| grows, shrinkRate
  // toward zero. A sign change always stops at zero first.
  static float approach(float current, float target, float growRate, float shrinkRate, float dt) {
    if (current == target || dt <= 0.0f) return current;
    const bool signFlip = (current > 0.0f && target < 0.0f) || (current < 0.0f && target > 0.0f);
    const bool shrinking = signFlip || fabsf(target) < fabsf(current);
    const float step = (shrinking ? shrinkRate : growRate) * dt;
    const float goal = signFlip ? 0.0f : target;
    if (goal > current) return current + step > goal ? goal : current + step;
    return current - step < goal ? goal : current - step;
  }

  void stepWheel(Wheel& wheel, float target, float dt, uint32_t nowMs) {
    const int8_t targetDirection = target > 0.0f ? 1 : (target < 0.0f ? -1 : 0);
    if (targetDirection != 0 && wheel.direction != 0 && targetDirection != wheel.direction) {
      if (wheel.duty != 0.0f) {
        // Wind down this wheel only; the other side keeps its own output.
        wheel.duty = approach(wheel.duty, 0.0f, cfg_.wheelAccelPerS, cfg_.wheelDecelPerS, dt);
        if (wheel.duty != 0.0f) wheel.lastActiveMs = nowMs;
        return;
      }
      // Rest at zero for reverseDwellMs after it last turned, then flip.
      if (static_cast<uint32_t>(nowMs - wheel.lastActiveMs) < cfg_.reverseDwellMs) return;
      wheel.direction = targetDirection;
    }
    wheel.duty = approach(wheel.duty, target, cfg_.wheelAccelPerS, cfg_.wheelDecelPerS, dt);
    if (wheel.duty != 0.0f) {
      wheel.direction = wheel.duty > 0.0f ? 1 : -1;
      wheel.lastActiveMs = nowMs;
    }
  }
};
