#pragma once

#include <Arduino.h>
#include <cctype>
#include <cstring>

// Every SmartCar image embeds "SMARTCAR_FW_TARGET=<board>;" (see the sketch's
// kSmartCarFirmwareTarget). OTA uploads are scanned for it so a node image can
// never be written to the main board or vice versa: that would boot, mark
// itself valid and leave the board recoverable only over USB.
// Keep this file identical in SmartCarMain/ and GpsImuNode/.
class FirmwareTargetScanner {
 public:
  void reset() {
    matched_ = 0;
    capturing_ = false;
    complete_ = false;
    length_ = 0;
    found_[0] = '\0';
  }

  void feed(const uint8_t* data, size_t size) {
    static constexpr char kPrefix[] = "SMARTCAR_FW_TARGET=";
    constexpr size_t kPrefixLength = sizeof(kPrefix) - 1;
    for (size_t i = 0; i < size && !complete_; ++i) {
      const char c = static_cast<char>(data[i]);
      if (capturing_) {
        if (c == ';' && length_ > 0) {
          found_[length_] = '\0';
          complete_ = true;
        } else if (length_ < sizeof(found_) - 1 && isalnum(static_cast<unsigned char>(c))) {
          found_[length_++] = c;
        } else {
          // Not a marker (e.g. this scanner's own prefix literal); keep looking.
          capturing_ = false;
          length_ = 0;
        }
        continue;
      }
      // 'S' occurs only at the start of the prefix, so restarting on it is exact.
      if (c == kPrefix[matched_]) {
        if (++matched_ == kPrefixLength) {
          capturing_ = true;
          matched_ = 0;
          length_ = 0;
        }
      } else {
        matched_ = c == kPrefix[0] ? 1 : 0;
      }
    }
  }

  bool matches(const char* expected) const {
    return complete_ && strcmp(found_, expected) == 0;
  }

  const char* found() const { return complete_ ? found_ : "none"; }

 private:
  size_t matched_ = 0;
  bool capturing_ = false;
  bool complete_ = false;
  size_t length_ = 0;
  char found_[16] = {};
};
