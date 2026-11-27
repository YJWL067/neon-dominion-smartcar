#pragma once
#include "sil_core.h"
#define UPDATE_SIZE_UNKNOWN 0xFFFFFFFF
#define U_FLASH 0
#define U_SPIFFS 100
// The firmware receives the image, counts it and checks its target marker
// itself. The simulator never replaces the running DLL.
class UpdateClass {
 public:
  bool begin(size_t size = UPDATE_SIZE_UNKNOWN, int command = U_FLASH);
  size_t write(uint8_t* data, size_t length);
  bool end(bool evenIfRemaining = false);
  void abort();
  bool hasError() const { return error_; }
  bool isRunning() const { return running_; }
  void printError(Print& out) { out.println(error_ ? "Update error" : "No error"); }
 private:
  bool running_ = false;
  bool error_ = false;
  size_t written_ = 0;
};
extern UpdateClass Update;
