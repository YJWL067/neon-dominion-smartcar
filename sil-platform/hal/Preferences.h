#pragma once
#include "sil_core.h"
// NVS key/value store; values persist in the host across resets and runs.
class Preferences {
 public:
  bool begin(const char* name, bool readOnly = false, const char* partition = nullptr);
  void end();
  bool clear();
  bool remove(const char* key);
  bool isKey(const char* key);
  size_t putUInt(const char* key, uint32_t value);
  uint32_t getUInt(const char* key, uint32_t defaultValue = 0);
  size_t putUShort(const char* key, uint16_t value);
  uint16_t getUShort(const char* key, uint16_t defaultValue = 0);
  size_t putInt(const char* key, int32_t value);
  int32_t getInt(const char* key, int32_t defaultValue = 0);
  size_t putBool(const char* key, bool value);
  bool getBool(const char* key, bool defaultValue = false);
  size_t putFloat(const char* key, float value);
  float getFloat(const char* key, float defaultValue = NAN);
  size_t putString(const char* key, const char* value);
  String getString(const char* key, const String& defaultValue = String());
 private:
  char ns_[16] = {};
  bool open_ = false;
  bool readOnly_ = false;
  bool getRaw(const char* key, char* out, size_t capacity);
  size_t putRaw(const char* key, const char* value);
};
