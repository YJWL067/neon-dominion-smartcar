#include "motor_drive.h"
#include "config.h"

namespace {
void configureOutput(int pin) {
  pinMode(pin, OUTPUT);
  digitalWrite(pin, LOW);
}

DriveMixerConfig mixerConfig() {
  DriveMixerConfig config;
  config.speedAccelPerS = MOTOR_ACCEL_PERCENT_PER_SECOND;
  config.speedDecelPerS = MOTOR_DECEL_PERCENT_PER_SECOND;
  config.steerInPerS = STEERING_RAMP_IN_PERCENT_PER_SECOND;
  config.steerOutPerS = STEERING_RAMP_OUT_PERCENT_PER_SECOND;
  config.wheelAccelPerS = WHEEL_ACCEL_PERCENT_PER_SECOND;
  config.wheelDecelPerS = WHEEL_DECEL_PERCENT_PER_SECOND;
  config.steeringDeadzone = STEERING_DEADZONE_PERCENT;
  config.turnGainLowSpeed = TURN_GAIN_LOW_SPEED_PERCENT / 100.0f;
  config.turnGainHighSpeed = TURN_GAIN_HIGH_SPEED_PERCENT / 100.0f;
  config.pivotBlendSpeed = PIVOT_BLEND_SPEED_PERCENT;
  config.pivotActivation = PIVOT_ACTIVATION_PERCENT;
  config.pivotMinOutput = PIVOT_MIN_OUTPUT_PERCENT;
  config.outputDeadband = MOTOR_OUTPUT_DEADBAND_PERCENT;
  config.leftTrim = LEFT_MOTOR_TRIM_PERCENT / 100.0f;
  config.rightTrim = RIGHT_MOTOR_TRIM_PERCENT / 100.0f;
  config.reverseDwellMs = MOTOR_REVERSE_GUARD_MS;
  return config;
}

}

L298NDrive::L298NDrive() : mixer_(mixerConfig()) {}

void L298NDrive::begin() {
  configureOutput(PIN_FRONT_IN1);
  configureOutput(PIN_FRONT_IN2);
  configureOutput(PIN_FRONT_IN3);
  configureOutput(PIN_FRONT_IN4);
  configureOutput(PIN_REAR_IN1);
  configureOutput(PIN_REAR_IN2);
  configureOutput(PIN_REAR_IN3);
  configureOutput(PIN_REAR_IN4);
  configureOutput(PIN_BUZZER);

  const bool frontLeftPwm = ledcAttach(
      PIN_FRONT_ENA, MOTOR_PWM_FREQUENCY, MOTOR_PWM_RESOLUTION);
  const bool frontRightPwm = ledcAttach(
      PIN_FRONT_ENB, MOTOR_PWM_FREQUENCY, MOTOR_PWM_RESOLUTION);
  const bool rearLeftPwm = ledcAttach(
      PIN_REAR_ENA, MOTOR_PWM_FREQUENCY, MOTOR_PWM_RESOLUTION);
  const bool rearRightPwm = ledcAttach(
      PIN_REAR_ENB, MOTOR_PWM_FREQUENCY, MOTOR_PWM_RESOLUTION);
  pwmReady_ = frontLeftPwm && frontRightPwm && rearLeftPwm && rearRightPwm;
  Serial.printf("[MOTOR] PWM attach FL=%u FR=%u RL=%u RR=%u freq=%luHz\n",
                frontLeftPwm, frontRightPwm, rearLeftPwm, rearRightPwm,
                static_cast<unsigned long>(MOTOR_PWM_FREQUENCY));
  stop(false);
}

void L298NDrive::stop(bool brake) {
  const int directionPins[] = {
      PIN_FRONT_IN1, PIN_FRONT_IN2, PIN_FRONT_IN3, PIN_FRONT_IN4,
      PIN_REAR_IN1, PIN_REAR_IN2, PIN_REAR_IN3, PIN_REAR_IN4};
  const int enablePins[] = {
      PIN_FRONT_ENA, PIN_FRONT_ENB, PIN_REAR_ENA, PIN_REAR_ENB};

  for (int pin : directionPins) digitalWrite(pin, brake ? HIGH : LOW);
  for (int pin : enablePins) ledcWrite(pin, brake ? 255 : 0);

  leftPercent_ = 0;
  rightPercent_ = 0;
  mixer_.reset();
  lastApplyAtMs_ = millis();
  digitalWrite(PIN_BUZZER, LOW);
}

void L298NDrive::apply(const MotorCommand& cmd) {
  const uint32_t nowMs = millis();
  const uint32_t elapsedMs = lastApplyAtMs_ == 0 ? 10U : nowMs - lastApplyAtMs_;
  lastApplyAtMs_ = nowMs;
  mixer_.update(cmd.speed, cmd.steering, elapsedMs, nowMs);
  // One-to-one control: an APP limit of N% becomes an N% PWM duty once the
  // ramps settle. Steering can still make left/right differ.
  leftPercent_ = mixer_.left();
  rightPercent_ = mixer_.right();

  setMotor(PIN_FRONT_IN1, PIN_FRONT_IN2, PIN_FRONT_ENA, leftPercent_);
  setMotor(PIN_FRONT_IN3, PIN_FRONT_IN4, PIN_FRONT_ENB, rightPercent_);
  setMotor(PIN_REAR_IN1, PIN_REAR_IN2, PIN_REAR_ENA, leftPercent_);
  setMotor(PIN_REAR_IN3, PIN_REAR_IN4, PIN_REAR_ENB, rightPercent_);
  digitalWrite(PIN_BUZZER, cmd.buzzer ? HIGH : LOW);
}

void L298NDrive::setMotor(int inA, int inB, int enablePin, int16_t percent) {
  percent = static_cast<int16_t>(constrain(percent, -100, 100));
  if (percent == 0) {
    digitalWrite(inA, LOW);
    digitalWrite(inB, LOW);
    ledcWrite(enablePin, 0);
    return;
  }
  if (percent > 0) {
    digitalWrite(inA, HIGH);
    digitalWrite(inB, LOW);
  } else {
    digitalWrite(inA, LOW);
    digitalWrite(inB, HIGH);
    percent = static_cast<int16_t>(-percent);
  }
  ledcWrite(enablePin, static_cast<uint32_t>(percent * 255 / 100));
}
