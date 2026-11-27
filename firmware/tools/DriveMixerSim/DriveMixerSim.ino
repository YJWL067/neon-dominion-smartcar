// Bench simulation of the steering mixer, run on any ESP32-S3 (no motors).
//
// Feeds scripted stick inputs through SmartCarMain/drive_mixer.h and through a
// verbatim port of the 1.8.0-and-earlier L298NDrive::apply(), then prints the
// wheel duties over UART0 so both laws can be compared on the real compiler.
//
//   arduino-cli compile --fqbn esp32:esp32:esp32s3 \
//     --build-property "compiler.cpp.extra_flags=-I<repo>/SmartCarMain" \
//     -u -p COMx tools/DriveMixerSim
//
// Re-flash the board's own firmware afterwards.
#include <Arduino.h>
#include "drive_mixer.h"

namespace legacy {
// Constants as they were in SmartCarMain/config.h before the mixer rewrite.
constexpr int16_t STEERING_DEADZONE_PERCENT = 4;
constexpr int16_t TURN_GAIN_LOW_SPEED_PERCENT = 130;
constexpr int16_t TURN_GAIN_HIGH_SPEED_PERCENT = 105;
constexpr int16_t PIVOT_SPEED_THRESHOLD_PERCENT = 5;
constexpr int16_t PIVOT_ACTIVATION_PERCENT = 12;
constexpr int16_t PIVOT_MIN_OUTPUT_PERCENT = 65;
constexpr uint16_t MOTOR_ACCEL_PERCENT_PER_SECOND = 180;
constexpr uint16_t MOTOR_DECEL_PERCENT_PER_SECOND = 320;
constexpr uint32_t MOTOR_REVERSE_GUARD_MS = 80;
constexpr int16_t MOTOR_OUTPUT_DEADBAND_PERCENT = 2;

int16_t removeSteeringDeadzone(int16_t steering) {
  const int16_t magnitude = static_cast<int16_t>(abs(steering));
  if (magnitude <= STEERING_DEADZONE_PERCENT) return 0;
  const int16_t expanded = static_cast<int16_t>(
      (magnitude - STEERING_DEADZONE_PERCENT) * 100 / (100 - STEERING_DEADZONE_PERCENT));
  return steering < 0 ? -expanded : expanded;
}

struct Drive {
  int16_t leftPercent = 0, rightPercent = 0;
  int32_t leftMilli = 0, rightMilli = 0;
  uint32_t lastRampAtMs = 0, reverseGuardUntilMs = 0;

  static int32_t rampToward(int32_t current, int16_t targetPercent, uint32_t elapsedMs) {
    const int32_t target = static_cast<int32_t>(targetPercent) * 1000;
    if (current == target || elapsedMs == 0) return current;
    const bool decelerating = targetPercent == 0 || abs(target) < abs(current);
    const uint32_t rate = decelerating ? MOTOR_DECEL_PERCENT_PER_SECOND : MOTOR_ACCEL_PERCENT_PER_SECOND;
    const uint32_t bounded = elapsedMs > 100U ? 100U : elapsedMs;
    const int32_t step = static_cast<int32_t>(rate * bounded);
    if (target > current) { const int32_t n = current + step; return n > target ? target : n; }
    const int32_t n = current - step;
    return n < target ? target : n;
  }

  void apply(int16_t speedIn, int16_t steeringIn, uint32_t nowMs) {
    const int16_t speed = constrain(speedIn, -100, 100);
    int16_t steering = removeSteeringDeadzone(constrain(steeringIn, -100, 100));
    const int16_t speedMagnitude = abs(speed);
    if (speedMagnitude <= PIVOT_SPEED_THRESHOLD_PERCENT) {
      const int16_t turnMagnitude = abs(steering);
      if (turnMagnitude >= PIVOT_ACTIVATION_PERCENT) {
        const int16_t pivotOutput = PIVOT_MIN_OUTPUT_PERCENT +
            (turnMagnitude - PIVOT_ACTIVATION_PERCENT) * (100 - PIVOT_MIN_OUTPUT_PERCENT) /
                (100 - PIVOT_ACTIVATION_PERCENT);
        steering = steering < 0 ? -pivotOutput : pivotOutput;
      }
    } else {
      const int16_t gain = TURN_GAIN_LOW_SPEED_PERCENT -
          (TURN_GAIN_LOW_SPEED_PERCENT - TURN_GAIN_HIGH_SPEED_PERCENT) * speedMagnitude / 100;
      steering = constrain(static_cast<int32_t>(steering) * gain / 100, -100, 100);
    }
    int left = speed + steering, right = speed - steering;
    const int peak = max(abs(left), abs(right));
    if (peak > 100) { left = left * 100 / peak; right = right * 100 / peak; }
    int16_t targetLeft = constrain(left, -100, 100), targetRight = constrain(right, -100, 100);
    if (abs(targetLeft) <= MOTOR_OUTPUT_DEADBAND_PERCENT) targetLeft = 0;
    if (abs(targetRight) <= MOTOR_OUTPUT_DEADBAND_PERCENT) targetRight = 0;
    const uint32_t elapsedMs = lastRampAtMs == 0 ? 10U : nowMs - lastRampAtMs;
    lastRampAtMs = nowMs;
    const bool reversing =
        (leftPercent != 0 && targetLeft != 0 && ((leftPercent < 0) != (targetLeft < 0))) ||
        (rightPercent != 0 && targetRight != 0 && ((rightPercent < 0) != (targetRight < 0)));
    if (reversing) reverseGuardUntilMs = nowMs + MOTOR_REVERSE_GUARD_MS;
    if (static_cast<int32_t>(reverseGuardUntilMs - nowMs) > 0) { targetLeft = 0; targetRight = 0; }
    leftMilli = rampToward(leftMilli, targetLeft, elapsedMs);
    rightMilli = rampToward(rightMilli, targetRight, elapsedMs);
    leftPercent = (leftMilli >= 0 ? leftMilli + 500 : leftMilli - 500) / 1000;
    rightPercent = (rightMilli >= 0 ? rightMilli + 500 : rightMilli - 500) / 1000;
  }
};
}  // namespace legacy

constexpr uint32_t STEP_MS = 5;  // main loop applies roughly every few ms

// Stick input as a function of time for one scenario.
using Script = void (*)(uint32_t tMs, int& speed, int& steering);

void scriptPivotStart(uint32_t, int& speed, int& steering) { speed = 0; steering = 30; }
void scriptTurnWhileDriving(uint32_t t, int& speed, int& steering) {
  speed = 50;
  // Cruise 1 s, sweep the stick to 60% right over 300 ms, hold, then centre.
  if (t < 1000) steering = 0;
  else if (t < 1300) steering = static_cast<int>((t - 1000) * 60 / 300);
  else if (t < 2300) steering = 60;
  else steering = 0;
}
void scriptStartTurnFromRest(uint32_t t, int& speed, int& steering) {
  // Holding a 30% turn, then easing the stick forward to 30% over 600 ms.
  steering = 30;
  speed = t < 800 ? 0 : (t < 1400 ? static_cast<int>((t - 800) * 30 / 600) : 30);
}

struct Stats {
  int maxStep = 0;        // largest wheel change in one 5 ms step
  int bothZeroMs = 0;     // time both wheels sat at 0 while a turn was commanded
  int minOuter = 1000;    // lowest outer (left) wheel duty after cruising started
};

void runScenario(const char* name, Script script, uint32_t durationMs, uint32_t statsFromMs) {
  DriveMixer mixer;
  legacy::Drive old;
  Stats sNew, sOld;
  int prevNewL = 0, prevNewR = 0, prevOldL = 0, prevOldR = 0;
  Serial.printf("SIM %s\nSIM t_ms speed steer | old_L old_R | new_L new_R\n", name);
  for (uint32_t t = STEP_MS; t <= durationMs; t += STEP_MS) {
    int speed = 0, steering = 0;
    script(t, speed, steering);
    const uint32_t now = 100000 + t;
    old.apply(speed, steering, now);
    mixer.update(speed, steering, STEP_MS, now);
    const int nl = mixer.left(), nr = mixer.right(), ol = old.leftPercent, orr = old.rightPercent;
    if (t > STEP_MS) {
      sNew.maxStep = max(sNew.maxStep, max(abs(nl - prevNewL), abs(nr - prevNewR)));
      sOld.maxStep = max(sOld.maxStep, max(abs(ol - prevOldL), abs(orr - prevOldR)));
    }
    if (t >= statsFromMs) {
      if (steering != 0 && nl == 0 && nr == 0) sNew.bothZeroMs += STEP_MS;
      if (steering != 0 && ol == 0 && orr == 0) sOld.bothZeroMs += STEP_MS;
      sNew.minOuter = min(sNew.minOuter, nl);
      sOld.minOuter = min(sOld.minOuter, ol);
    }
    prevNewL = nl; prevNewR = nr; prevOldL = ol; prevOldR = orr;
    if (t % 50 == 0) Serial.printf("SIM %5lu %4d %4d | %4d %4d | %4d %4d\n",
                                   static_cast<unsigned long>(t), speed, steering, ol, orr, nl, nr);
  }
  Serial.printf("SIM SUMMARY %s old: max_step=%d both_zero_ms=%d min_outer=%d | "
                "new: max_step=%d both_zero_ms=%d min_outer=%d\n",
                name, sOld.maxStep, sOld.bothZeroMs, sOld.minOuter,
                sNew.maxStep, sNew.bothZeroMs, sNew.minOuter);
}

// Settled duties for a held command: shows jumps in the mixing law itself.
void printStaticTables() {
  Serial.println("SIM TABLE pivot_at_rest steer | old_L old_R | new_L new_R");
  for (int steering = 0; steering <= 40; steering += 2) {
    legacy::Drive old;
    DriveMixer settle;
    for (uint32_t t = 0; t < 3000; t += STEP_MS) {
      old.apply(0, steering, 100000 + t);
      settle.update(0, steering, STEP_MS, 100000 + t);
    }
    Serial.printf("SIM %3d | %4d %4d | %4d %4d\n", steering, old.leftPercent, old.rightPercent,
                  settle.left(), settle.right());
  }
  Serial.println("SIM TABLE speed_blend steer=30 speed | old_L old_R | new_L new_R");
  for (int speed = 0; speed <= 30; speed += 2) {
    legacy::Drive old;
    DriveMixer settle;
    for (uint32_t t = 0; t < 3000; t += STEP_MS) {
      old.apply(speed, 30, 100000 + t);
      settle.update(speed, 30, STEP_MS, 100000 + t);
    }
    Serial.printf("SIM %3d | %4d %4d | %4d %4d\n", speed, old.leftPercent, old.rightPercent,
                  settle.left(), settle.right());
  }
}

void runAll() {
  printStaticTables();
  runScenario("pivot_start", scriptPivotStart, 1000, 0);
  runScenario("turn_while_driving", scriptTurnWhileDriving, 3000, 1000);
  runScenario("start_turn_from_rest", scriptStartTurnFromRest, 2200, 0);
  Serial.println("SIM DONE");
}

void setup() {
  Serial.begin(115200);
  delay(1500);
  runAll();
}

void loop() {
  delay(8000);
  runAll();
}
