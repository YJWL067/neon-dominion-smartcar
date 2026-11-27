#pragma once
#include "sil_core.h"
class TwoWire : public Stream {
 public:
  bool begin(int sda = -1, int scl = -1, uint32_t frequency = 100000);
  void setTimeOut(uint16_t ms) { timeoutMs_ = ms; }
  void setClock(uint32_t frequency) { frequency_ = frequency; }
  void beginTransmission(uint8_t address);
  void beginTransmission(int address) { beginTransmission(static_cast<uint8_t>(address)); }
  size_t write(uint8_t value) override;
  size_t write(const uint8_t* data, size_t length) override;
  using Print::write;
  uint8_t endTransmission(bool sendStop = true);
  uint8_t requestFrom(uint8_t address, uint8_t quantity, bool sendStop = true);
  int available() override { return static_cast<int>(rxLength_ - rxIndex_); }
  int read() override { return rxIndex_ < rxLength_ ? rxBuffer_[rxIndex_++] : -1; }
  int peek() override { return rxIndex_ < rxLength_ ? rxBuffer_[rxIndex_] : -1; }
 private:
  uint8_t address_ = 0;
  uint8_t txBuffer_[128] = {};
  size_t txLength_ = 0;
  uint8_t rxBuffer_[128] = {};
  size_t rxLength_ = 0;
  size_t rxIndex_ = 0;
  uint16_t timeoutMs_ = 50;
  uint32_t frequency_ = 100000;
  void busTime(size_t bytes);
};
extern TwoWire Wire;
