#pragma once
// Arduino-ESP32 core, as much of it as the SmartCar firmware uses, implemented
// on top of the simulation host (see sil_host_api.h). Declarations only; the
// bodies live in board_hal.cpp, which is linked into each board DLL.
#include <stdarg.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <math.h>
#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstddef>
#include <cstring>
#include <functional>
#include <string>
#include <type_traits>

#include "sil_host_api.h"

extern const SilHostApi* sil_api;

// ---- compiler / attribute shims (GCC syntax used by the sketches) ----
#define __attribute__(x)
#define PROGMEM
#define IRAM_ATTR
#define DRAM_ATTR

#ifndef ARDUINO_RUNNING_CORE
#define ARDUINO_RUNNING_CORE 1
#endif

#define HIGH 1
#define LOW 0
#define INPUT 0x01
#define OUTPUT 0x03
#define PULLUP 0x04
#define INPUT_PULLUP 0x05
#define PULLDOWN 0x08
#define INPUT_PULLDOWN 0x09
#define OPEN_DRAIN 0x10
#define OUTPUT_OPEN_DRAIN 0x13

#ifndef PI
#define PI 3.1415926535897932384626433832795
#endif
#define DEG_TO_RAD 0.017453292519943295769236907684886
#define RAD_TO_DEG 57.295779513082320876798154814105

#define constrain(amt, low, high) ((amt) < (low) ? (low) : ((amt) > (high) ? (high) : (amt)))
using std::max;
using std::min;

typedef bool boolean;
typedef uint8_t byte;

// ---- time ----
unsigned long millis();
unsigned long micros();
void delay(uint32_t ms);
void delayMicroseconds(uint32_t us);
void yield();

// ---- GPIO / analog / PWM ----
void pinMode(uint8_t pin, uint8_t mode);
void digitalWrite(uint8_t pin, uint8_t value);
int digitalRead(uint8_t pin);
typedef enum { ADC_0db, ADC_2_5db, ADC_6db, ADC_11db } adc_attenuation_t;
void analogReadResolution(uint8_t bits);
void analogSetPinAttenuation(uint8_t pin, adc_attenuation_t attenuation);
uint32_t analogReadMilliVolts(uint8_t pin);
int analogRead(uint8_t pin);
bool ledcAttach(uint8_t pin, uint32_t frequency, uint8_t resolution);
bool ledcWrite(uint8_t pin, uint32_t duty);
void neopixelWrite(uint8_t pin, uint8_t red, uint8_t green, uint8_t blue);
void rgbLedWrite(uint8_t pin, uint8_t red, uint8_t green, uint8_t blue);

void noInterrupts();
void interrupts();
void enableLoopWDT();
void disableLoopWDT();
void feedLoopWDT();
uint32_t getCpuFrequencyMhz();
uint32_t esp_random();

// ---- Arduino String (subset) ----
class String {
 public:
  String() = default;
  String(const char* text) : s_(text ? text : "") {}
  String(const std::string& text) : s_(text) {}
  String(const String&) = default;
  String(String&&) = default;
  explicit String(char c) : s_(1, c) {}
  template <typename T, typename std::enable_if<std::is_integral<T>::value &&
                                                !std::is_same<T, char>::value &&
                                                !std::is_same<T, bool>::value, int>::type = 0>
  explicit String(T value) : s_(std::to_string(value)) {}
  explicit String(double value, unsigned decimals = 2) {
    char buffer[48];
    snprintf(buffer, sizeof(buffer), "%.*f", static_cast<int>(decimals), value);
    s_ = buffer;
  }
  String& operator=(const String&) = default;
  String& operator=(String&&) = default;
  String& operator=(const char* text) { s_ = text ? text : ""; return *this; }

  const char* c_str() const { return s_.c_str(); }
  unsigned int length() const { return static_cast<unsigned int>(s_.size()); }
  bool isEmpty() const { return s_.empty(); }
  bool endsWith(const String& suffix) const {
    return s_.size() >= suffix.s_.size() &&
        s_.compare(s_.size() - suffix.s_.size(), suffix.s_.size(), suffix.s_) == 0;
  }
  bool startsWith(const String& prefix) const { return s_.compare(0, prefix.s_.size(), prefix.s_) == 0; }
  int indexOf(const char* needle) const {
    const size_t at = s_.find(needle);
    return at == std::string::npos ? -1 : static_cast<int>(at);
  }
  String substring(unsigned from, unsigned to = 0xffffffffu) const {
    if (from > s_.size()) return String();
    return String(s_.substr(from, (to > s_.size() ? s_.size() : to) - from));
  }
  long toInt() const { return atol(s_.c_str()); }
  char operator[](unsigned index) const { return index < s_.size() ? s_[index] : '\0'; }
  bool operator==(const String& other) const { return s_ == other.s_; }
  bool operator==(const char* other) const { return s_ == (other ? other : ""); }
  bool operator!=(const String& other) const { return s_ != other.s_; }
  bool equals(const String& other) const { return s_ == other.s_; }
  bool equalsIgnoreCase(const String& other) const {
    if (s_.size() != other.s_.size()) return false;
    for (size_t i = 0; i < s_.size(); ++i) {
      if (tolower(static_cast<unsigned char>(s_[i])) != tolower(static_cast<unsigned char>(other.s_[i]))) return false;
    }
    return true;
  }

  String& operator+=(const String& other) { s_ += other.s_; return *this; }
  String& operator+=(const char* other) { s_ += other ? other : ""; return *this; }
  String& operator+=(char c) { s_ += c; return *this; }
  template <typename T, typename std::enable_if<std::is_integral<T>::value &&
                                                !std::is_same<T, char>::value &&
                                                !std::is_same<T, bool>::value, int>::type = 0>
  String& operator+=(T value) { s_ += std::to_string(value); return *this; }

  const std::string& std() const { return s_; }

 private:
  std::string s_;
};

inline String operator+(const String& a, const String& b) { String r(a); r += b; return r; }
inline String operator+(const String& a, const char* b) { String r(a); r += b; return r; }
inline String operator+(const char* a, const String& b) { String r(a); r += b; return r; }
inline String operator+(const String& a, char b) { String r(a); r += b; return r; }
template <typename T, typename std::enable_if<std::is_integral<T>::value &&
                                              !std::is_same<T, char>::value &&
                                              !std::is_same<T, bool>::value, int>::type = 0>
inline String operator+(const String& a, T b) { String r(a); r += b; return r; }

// ---- Print / Stream ----
class Print {
 public:
  virtual ~Print() = default;
  virtual size_t write(uint8_t value) = 0;
  virtual size_t write(const uint8_t* data, size_t length) {
    size_t n = 0;
    while (length--) n += write(*data++);
    return n;
  }
  size_t write(const char* text) { return text ? write(reinterpret_cast<const uint8_t*>(text), strlen(text)) : 0; }
  size_t print(const char* text) { return write(text); }
  size_t print(const String& text) { return write(text.c_str()); }
  size_t print(char c) { return write(static_cast<uint8_t>(c)); }
  size_t print(long value) { return printf("%ld", value); }
  size_t print(int value) { return printf("%d", value); }
  size_t print(unsigned long value) { return printf("%lu", value); }
  size_t print(unsigned int value) { return printf("%u", value); }
  size_t print(double value, int decimals = 2) { return printf("%.*f", decimals, value); }
  size_t println() { return write("\r\n"); }
  template <typename T>
  size_t println(const T& value) { const size_t n = print(value); return n + println(); }
  size_t printf(const char* format, ...);
};

class Stream : public Print {
 public:
  virtual int available() = 0;
  virtual int read() = 0;
  virtual int peek() = 0;
  virtual void flush() {}
  void setTimeout(unsigned long) {}
};

#define SERIAL_8N1 0x800001c

class HardwareSerial : public Stream {
 public:
  explicit HardwareSerial(int uart) : uart_(uart) {}
  void begin(unsigned long baud, uint32_t config = SERIAL_8N1, int8_t rxPin = -1, int8_t txPin = -1,
             bool invert = false, unsigned long timeoutMs = 20000UL, uint8_t rxfifoFullThreshold = 112);
  void end();
  size_t setRxBufferSize(size_t size) { rxBuffer_ = size; return size; }
  size_t setTxBufferSize(size_t size) { txBuffer_ = size; return size; }
  int available() override;
  int read() override;
  int peek() override;
  int availableForWrite();
  size_t write(uint8_t value) override { return write(&value, 1); }
  size_t write(const uint8_t* data, size_t length) override;
  using Print::write;
  void flush() override {}
  operator bool() const { return true; }

 private:
  int uart_;
  size_t rxBuffer_ = 256;
  size_t txBuffer_ = 0;
};

// USB CDC console ("Serial"): output goes to the platform's firmware log.
class SilUsbSerial : public Stream {
 public:
  void begin(unsigned long) {}
  void end() {}
  int available() override { return 0; }
  int read() override { return -1; }
  int peek() override { return -1; }
  size_t write(uint8_t value) override { return write(&value, 1); }
  size_t write(const uint8_t* data, size_t length) override;
  using Print::write;
  operator bool() const { return true; }
};
extern SilUsbSerial Serial;

// ---- IPAddress ----
class IPAddress {
 public:
  IPAddress() = default;
  IPAddress(uint8_t a, uint8_t b, uint8_t c, uint8_t d) : bytes_{a, b, c, d} {}
  explicit IPAddress(uint32_t packed)
      : bytes_{static_cast<uint8_t>(packed), static_cast<uint8_t>(packed >> 8),
               static_cast<uint8_t>(packed >> 16), static_cast<uint8_t>(packed >> 24)} {}
  uint8_t operator[](int index) const { return bytes_[index & 3]; }
  bool operator==(const IPAddress& other) const { return memcmp(bytes_, other.bytes_, 4) == 0; }
  bool operator!=(const IPAddress& other) const { return !(*this == other); }
  String toString() const {
    char text[16];
    snprintf(text, sizeof(text), "%u.%u.%u.%u", bytes_[0], bytes_[1], bytes_[2], bytes_[3]);
    return String(text);
  }
  uint32_t packed() const {
    return bytes_[0] | (bytes_[1] << 8) | (bytes_[2] << 16) | (static_cast<uint32_t>(bytes_[3]) << 24);
  }

 private:
  uint8_t bytes_[4] = {0, 0, 0, 0};
};

// ---- ESP ----
class EspClass {
 public:
  uint32_t getHeapSize();
  uint32_t getFreeHeap();
  uint32_t getMinFreeHeap();
  void restart();
  uint32_t getCpuFreqMHz() { return 240; }
};
extern EspClass ESP;

#include "esp_system.h"
