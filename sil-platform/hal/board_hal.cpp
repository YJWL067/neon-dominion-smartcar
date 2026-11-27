// Board-side half of the simulator: the Arduino-ESP32 API used by the SmartCar
// sketches, implemented on the host interface. Compiled into each board DLL
// next to the unmodified firmware sources.
#include "Arduino.h"
#include "ESPmDNS.h"
#include "Preferences.h"
#include "Update.h"
#include "WebServer.h"
#include "WebSocketsServer.h"
#include "WiFi.h"
#include "Wire.h"
#include "esp_cpu.h"
#include "esp_ota_ops.h"
#include "esp_system.h"
#include "freertos/task.h"
#include "mbedtls/md.h"
#include "sil_crypto.h"
#include "soc/gpio_reg.h"
#include "soc/soc.h"

#include <string>
#include <vector>

const SilHostApi* sil_api = nullptr;

SilUsbSerial Serial;
EspClass ESP;
WiFiClass WiFi;
MDNSResponder MDNS;
UpdateClass Update;
TwoWire Wire;

// The sketch.
void setup();
void loop();

namespace {
void taskTrampoline(void* fn, void* arg) {
  reinterpret_cast<TaskFunction_t>(fn)(arg);
  sil_api->taskExit();  // a FreeRTOS task must never return
}
}  // namespace

extern "C" __declspec(dllexport) void sil_board_attach(const SilHostApi* api) { sil_api = api; }

extern "C" __declspec(dllexport) void sil_board_run() {
  setup();
  for (;;) {
    loop();
    sil_api->loopDone();
  }
}

// ---------------------------------------------------------------- time
unsigned long millis() {
  sil_api->consumeNs(20);
  return static_cast<unsigned long>(sil_api->nowNs() / 1000000ull);
}
unsigned long micros() {
  sil_api->consumeNs(20);
  return static_cast<unsigned long>(sil_api->nowNs() / 1000ull);
}
void delay(uint32_t ms) { sil_api->sleepUs(static_cast<uint64_t>(ms) * 1000ull); }
void delayMicroseconds(uint32_t us) { sil_api->consumeNs(us * 1000u); }  // busy wait
void yield() { sil_api->sleepUs(0); }

// ---------------------------------------------------------------- GPIO etc.
void pinMode(uint8_t pin, uint8_t mode) { sil_api->pinMode(pin, mode); }
void digitalWrite(uint8_t pin, uint8_t value) {
  sil_api->consumeNs(60);
  sil_api->digitalWrite(pin, value);
}
int digitalRead(uint8_t pin) {
  sil_api->consumeNs(60);
  return sil_api->digitalRead(pin);
}
void analogReadResolution(uint8_t) {}
void analogSetPinAttenuation(uint8_t, adc_attenuation_t) {}
uint32_t analogReadMilliVolts(uint8_t pin) {
  sil_api->consumeNs(12000);  // one calibrated one-shot conversion on ESP32-S3
  return sil_api->analogReadMilliVolts(pin);
}
int analogRead(uint8_t pin) { return static_cast<int>(analogReadMilliVolts(pin) * 4095u / 3100u); }
bool ledcAttach(uint8_t pin, uint32_t frequency, uint8_t resolution) {
  return sil_api->ledcAttach(pin, frequency, resolution) != 0;
}
bool ledcWrite(uint8_t pin, uint32_t duty) {
  sil_api->consumeNs(400);
  sil_api->ledcWrite(pin, duty);
  return true;
}
void neopixelWrite(uint8_t pin, uint8_t red, uint8_t green, uint8_t blue) {
  sil_api->consumeNs(30000);  // 24 bits of WS2812 timing through RMT
  sil_api->rgbWrite(pin, red, green, blue);
}
void rgbLedWrite(uint8_t pin, uint8_t red, uint8_t green, uint8_t blue) { neopixelWrite(pin, red, green, blue); }
void noInterrupts() {}
void interrupts() {}
void enableLoopWDT() {}  // the host watches every loop() for 5 s anyway
void disableLoopWDT() {}
void feedLoopWDT() {}
uint32_t getCpuFrequencyMhz() { return 240; }
uint32_t esp_random() { return sil_api->random32(); }
esp_reset_reason_t esp_reset_reason() { return static_cast<esp_reset_reason_t>(sil_api->resetReason()); }
void esp_restart() { sil_api->restart(ESP_RST_SW); }
esp_err_t esp_ota_mark_app_valid_cancel_rollback() { return 0; }

uint32_t esp_cpu_get_cycle_count() {
  sil_api->consumeNs(15);
  return static_cast<uint32_t>(sil_api->nowNs() * 240ull / 1000ull);
}

uint32_t sil_reg_read(uint32_t address) {
  sil_api->consumeNs(25);
  if (address == GPIO_IN_REG) return sil_api->gpioInputMask();
  return 0;
}

void sil_reg_write(uint32_t address, uint32_t value) {
  sil_api->consumeNs(25);
  if (address != GPIO_OUT_W1TS_REG && address != GPIO_OUT_W1TC_REG) return;
  const int level = address == GPIO_OUT_W1TS_REG ? HIGH : LOW;
  for (int pin = 0; pin < 32; ++pin) {
    if (value & (1u << pin)) sil_api->digitalWrite(pin, level);
  }
}

uint32_t EspClass::getHeapSize() { return sil_api->heapSize(); }
uint32_t EspClass::getFreeHeap() { return sil_api->freeHeap(); }
uint32_t EspClass::getMinFreeHeap() { return sil_api->minFreeHeap(); }
void EspClass::restart() { sil_api->restart(ESP_RST_SW); }

// ---------------------------------------------------------------- FreeRTOS
BaseType_t xTaskCreatePinnedToCore(TaskFunction_t fn, const char* name, uint32_t, void* arg,
                                   UBaseType_t, TaskHandle_t* handle, BaseType_t) {
  const int id = sil_api->createTask(taskTrampoline, reinterpret_cast<void*>(fn), arg, name ? name : "task");
  if (id <= 0) return pdFAIL;
  if (handle) *handle = reinterpret_cast<TaskHandle_t>(static_cast<intptr_t>(id));
  return pdPASS;
}
BaseType_t xTaskCreate(TaskFunction_t fn, const char* name, uint32_t stack, void* arg,
                       UBaseType_t priority, TaskHandle_t* handle) {
  return xTaskCreatePinnedToCore(fn, name, stack, arg, priority, handle, 0);
}
void vTaskDelay(TickType_t ticks) { sil_api->sleepUs(static_cast<uint64_t>(ticks) * 1000ull); }
void vTaskDelete(TaskHandle_t) { sil_api->taskExit(); }

// ---------------------------------------------------------------- mbedtls
const mbedtls_md_info_t* mbedtls_md_info_from_type(mbedtls_md_type_t type) {
  static const mbedtls_md_info_t sha256Info = {MBEDTLS_MD_SHA256};
  return type == MBEDTLS_MD_SHA256 ? &sha256Info : nullptr;
}
int mbedtls_md_hmac(const mbedtls_md_info_t* info, const unsigned char* key, size_t keyLength,
                    const unsigned char* input, size_t inputLength, unsigned char* output) {
  if (!info || info->type != MBEDTLS_MD_SHA256) return -1;
  sil_api->consumeNs(60000);  // software HMAC-SHA256 of ~100 bytes on a 240 MHz LX7
  silcrypto::hmacSha256(key, keyLength, input, inputLength, output);
  return 0;
}

// ---------------------------------------------------------------- Print / serial
size_t Print::printf(const char* format, ...) {
  char stackBuffer[256];
  va_list args;
  va_start(args, format);
  const int length = vsnprintf(stackBuffer, sizeof(stackBuffer), format, args);
  va_end(args);
  if (length < 0) return 0;
  if (static_cast<size_t>(length) < sizeof(stackBuffer)) {
    return write(reinterpret_cast<const uint8_t*>(stackBuffer), static_cast<size_t>(length));
  }
  std::string big(static_cast<size_t>(length) + 1, '\0');
  va_start(args, format);
  vsnprintf(&big[0], big.size(), format, args);
  va_end(args);
  return write(reinterpret_cast<const uint8_t*>(big.data()), static_cast<size_t>(length));
}

size_t SilUsbSerial::write(const uint8_t* data, size_t length) {
  sil_api->log(reinterpret_cast<const char*>(data), length);
  return length;
}

void HardwareSerial::begin(unsigned long baud, uint32_t, int8_t rxPin, int8_t txPin, bool, unsigned long, uint8_t) {
  sil_api->uartBegin(uart_, static_cast<uint32_t>(baud), rxPin, txPin, rxBuffer_, txBuffer_);
}
void HardwareSerial::end() { sil_api->uartEnd(uart_); }
int HardwareSerial::available() {
  sil_api->consumeNs(80);
  return sil_api->uartAvailable(uart_);
}
int HardwareSerial::read() {
  sil_api->consumeNs(60);
  return sil_api->uartRead(uart_);
}
int HardwareSerial::peek() { return sil_api->uartPeek(uart_); }
int HardwareSerial::availableForWrite() { return sil_api->uartAvailableForWrite(uart_); }
size_t HardwareSerial::write(const uint8_t* data, size_t length) {
  sil_api->consumeNs(static_cast<uint32_t>(200 + length * 25));
  return sil_api->uartWrite(uart_, data, length);
}

// ---------------------------------------------------------------- Wire
bool TwoWire::begin(int, int, uint32_t frequency) {
  frequency_ = frequency ? frequency : 100000;
  return true;
}
void TwoWire::beginTransmission(uint8_t address) {
  address_ = address;
  txLength_ = 0;
}
size_t TwoWire::write(uint8_t value) {
  if (txLength_ >= sizeof(txBuffer_)) return 0;
  txBuffer_[txLength_++] = value;
  return 1;
}
size_t TwoWire::write(const uint8_t* data, size_t length) {
  size_t n = 0;
  while (length-- && write(*data++)) ++n;
  return n;
}
void TwoWire::busTime(size_t bytes) {
  // START + address + data bytes, 9 clocks each, plus driver overhead.
  const uint64_t ns = (static_cast<uint64_t>(bytes) * 9ull * 1000000000ull) / frequency_ + 20000ull;
  sil_api->consumeNs(static_cast<uint32_t>(ns));
}
uint8_t TwoWire::endTransmission(bool sendStop) {
  busTime(1 + txLength_);
  const int result = sil_api->i2cWrite(address_, txBuffer_, txLength_, sendStop ? 1 : 0);
  txLength_ = 0;
  return static_cast<uint8_t>(result);
}
uint8_t TwoWire::requestFrom(uint8_t address, uint8_t quantity, bool) {
  if (quantity > sizeof(rxBuffer_)) quantity = sizeof(rxBuffer_);
  busTime(1 + quantity);
  rxLength_ = sil_api->i2cRead(address, rxBuffer_, quantity);
  rxIndex_ = 0;
  return static_cast<uint8_t>(rxLength_);
}

// ---------------------------------------------------------------- Preferences
bool Preferences::begin(const char* name, bool readOnly, const char*) {
  if (!name || strlen(name) >= sizeof(ns_)) return false;
  strcpy(ns_, name);
  readOnly_ = readOnly;
  open_ = true;
  return true;
}
void Preferences::end() { open_ = false; }
bool Preferences::clear() {
  if (!open_ || readOnly_) return false;
  sil_api->nvsClear(ns_);
  return true;
}
bool Preferences::remove(const char* key) {
  if (!open_ || readOnly_) return false;
  sil_api->nvsRemove(ns_, key);
  return true;
}
bool Preferences::isKey(const char* key) {
  char value[64];
  return getRaw(key, value, sizeof(value));
}
bool Preferences::getRaw(const char* key, char* out, size_t capacity) {
  if (!open_) return false;
  sil_api->consumeNs(30000);
  return sil_api->nvsGet(ns_, key, out, capacity) >= 0;
}
size_t Preferences::putRaw(const char* key, const char* value) {
  if (!open_ || readOnly_) return 0;
  sil_api->consumeNs(2000000);  // an NVS page write takes a few milliseconds
  sil_api->nvsSet(ns_, key, value);
  return strlen(value);
}
size_t Preferences::putUInt(const char* key, uint32_t value) {
  char text[16];
  snprintf(text, sizeof(text), "%lu", static_cast<unsigned long>(value));
  return putRaw(key, text) ? 4 : 0;
}
uint32_t Preferences::getUInt(const char* key, uint32_t defaultValue) {
  char text[32];
  return getRaw(key, text, sizeof(text)) ? static_cast<uint32_t>(strtoul(text, nullptr, 10)) : defaultValue;
}
size_t Preferences::putUShort(const char* key, uint16_t value) { return putUInt(key, value) ? 2 : 0; }
uint16_t Preferences::getUShort(const char* key, uint16_t defaultValue) {
  return static_cast<uint16_t>(getUInt(key, defaultValue));
}
size_t Preferences::putInt(const char* key, int32_t value) {
  char text[16];
  snprintf(text, sizeof(text), "%ld", static_cast<long>(value));
  return putRaw(key, text) ? 4 : 0;
}
int32_t Preferences::getInt(const char* key, int32_t defaultValue) {
  char text[32];
  return getRaw(key, text, sizeof(text)) ? static_cast<int32_t>(strtol(text, nullptr, 10)) : defaultValue;
}
size_t Preferences::putBool(const char* key, bool value) { return putRaw(key, value ? "1" : "0") ? 1 : 0; }
bool Preferences::getBool(const char* key, bool defaultValue) {
  char text[8];
  return getRaw(key, text, sizeof(text)) ? text[0] == '1' : defaultValue;
}
size_t Preferences::putFloat(const char* key, float value) {
  char text[32];
  snprintf(text, sizeof(text), "%.9g", static_cast<double>(value));
  return putRaw(key, text) ? 4 : 0;
}
float Preferences::getFloat(const char* key, float defaultValue) {
  char text[32];
  return getRaw(key, text, sizeof(text)) ? static_cast<float>(atof(text)) : defaultValue;
}
size_t Preferences::putString(const char* key, const char* value) { return putRaw(key, value ? value : ""); }
String Preferences::getString(const char* key, const String& defaultValue) {
  char text[256];
  return getRaw(key, text, sizeof(text)) ? String(text) : defaultValue;
}

// ---------------------------------------------------------------- WiFi
bool WiFiClass::mode(wifi_mode_t mode) {
  mode_ = mode;
  if (mode == WIFI_OFF) sil_api->wifiOff();
  return true;
}
bool WiFiClass::softAPConfig(IPAddress local, IPAddress, IPAddress) {
  apIp_ = local;
  return true;
}
bool WiFiClass::softAP(const char* ssid, const char* password, int, int, int maxConnections) {
  sil_api->consumeNs(30000000);  // bringing the AP up takes tens of milliseconds
  const bool ok = sil_api->wifiSoftAP(ssid ? ssid : "", password ? password : "", apIp_[0], apIp_[1],
                                      apIp_[2], apIp_[3], maxConnections) != 0;
  if (ok) mode_ = WIFI_AP;
  return ok;
}
bool WiFiClass::softAPdisconnect(bool wifiOff) {
  sil_api->wifiOff();
  if (wifiOff) mode_ = WIFI_OFF;
  return true;
}
IPAddress WiFiClass::softAPIP() { return IPAddress(sil_api->wifiIp()); }
uint8_t WiFiClass::softAPgetStationNum() { return static_cast<uint8_t>(sil_api->wifiStations()); }

// ---------------------------------------------------------------- Update
bool UpdateClass::begin(size_t, int) {
  running_ = true;
  error_ = false;
  written_ = 0;
  sil_api->event("ota_begin", "");
  return true;
}
size_t UpdateClass::write(uint8_t*, size_t length) {
  if (!running_) {
    error_ = true;
    return 0;
  }
  sil_api->consumeNs(static_cast<uint32_t>(length * 900));  // flash erase/program ~1.1 MB/s
  written_ += length;
  return length;
}
bool UpdateClass::end(bool) {
  if (!running_) return false;
  running_ = false;
  char detail[32];
  snprintf(detail, sizeof(detail), "%lu", static_cast<unsigned long>(written_));
  sil_api->event(error_ ? "ota_failed" : "ota_written", detail);
  return !error_ && written_ > 0;
}
void UpdateClass::abort() {
  if (running_) sil_api->event("ota_abort", "");
  running_ = false;
}

// ---------------------------------------------------------------- WebSocketsServer
namespace {
bool headerValue(const std::string& request, const char* name, std::string& value) {
  const size_t nameLength = strlen(name);
  size_t pos = 0;
  while ((pos = request.find("\r\n", pos)) != std::string::npos) {
    pos += 2;
    if (request.size() - pos < nameLength + 1) return false;
    bool match = true;
    for (size_t i = 0; i < nameLength && match; ++i) {
      match = tolower(static_cast<unsigned char>(request[pos + i])) == tolower(static_cast<unsigned char>(name[i]));
    }
    if (!match || request[pos + nameLength] != ':') continue;
    size_t start = pos + nameLength + 1;
    while (start < request.size() && request[start] == ' ') ++start;
    const size_t end = request.find("\r\n", start);
    value = request.substr(start, end == std::string::npos ? std::string::npos : end - start);
    return true;
  }
  return false;
}
}  // namespace

WebSocketsServer::~WebSocketsServer() { close(); }

void WebSocketsServer::begin() {
  if (listener_ < 0) listener_ = sil_api->tcpListen(port_);
  if (listener_ < 0) Serial.printf("[SIL] WebSocket port %u unavailable\n", port_);
}

void WebSocketsServer::close() {
  for (uint8_t i = 0; i < WEBSOCKETS_SERVER_CLIENT_MAX; ++i) drop(i, false);
  if (listener_ >= 0) sil_api->tcpCloseListener(listener_);
  listener_ = -1;
}

void WebSocketsServer::enableHeartbeat(uint32_t pingIntervalMs, uint32_t pongTimeoutMs, uint8_t count) {
  pingInterval_ = pingIntervalMs;
  pongTimeout_ = pongTimeoutMs;
  disconnectCount_ = count;
}

int WebSocketsServer::connectedClients(bool) {
  int count = 0;
  for (const Client& client : clients_) count += client.connection >= 0 && client.upgraded ? 1 : 0;
  return count;
}

IPAddress WebSocketsServer::remoteIP(uint8_t num) {
  return num < WEBSOCKETS_SERVER_CLIENT_MAX ? IPAddress(clients_[num].remoteIp) : IPAddress();
}

void WebSocketsServer::disconnect(uint8_t num) { drop(num, true); }

void WebSocketsServer::drop(uint8_t num, bool notify) {
  if (num >= WEBSOCKETS_SERVER_CLIENT_MAX || clients_[num].connection < 0) return;
  const bool wasUpgraded = clients_[num].upgraded;
  sil_api->tcpClose(clients_[num].connection);
  clients_[num] = Client();
  if (notify && wasUpgraded && callback_) callback_(num, WStype_DISCONNECTED, nullptr, 0);
}

bool WebSocketsServer::sendFrame(uint8_t num, uint8_t opcode, const uint8_t* payload, size_t length) {
  if (num >= WEBSOCKETS_SERVER_CLIENT_MAX || clients_[num].connection < 0) return false;
  uint8_t header[10];
  size_t headerLength = 2;
  header[0] = static_cast<uint8_t>(0x80 | opcode);
  if (length < 126) {
    header[1] = static_cast<uint8_t>(length);
  } else if (length < 65536) {
    header[1] = 126;
    header[2] = static_cast<uint8_t>(length >> 8);
    header[3] = static_cast<uint8_t>(length);
    headerLength = 4;
  } else {
    header[1] = 127;
    for (int i = 0; i < 8; ++i) header[2 + i] = static_cast<uint8_t>(static_cast<uint64_t>(length) >> (56 - 8 * i));
    headerLength = 10;
  }
  sil_api->consumeNs(static_cast<uint32_t>(15000 + length * 8));  // lwIP + Wi-Fi driver copy
  std::string frame(reinterpret_cast<const char*>(header), headerLength);
  if (length) frame.append(reinterpret_cast<const char*>(payload), length);
  if (sil_api->tcpSend(clients_[num].connection, reinterpret_cast<const uint8_t*>(frame.data()), frame.size()) < 0) {
    drop(num, true);
    return false;
  }
  return true;
}

bool WebSocketsServer::sendTXT(uint8_t num, const uint8_t* payload, size_t length) {
  if (num >= WEBSOCKETS_SERVER_CLIENT_MAX || !clients_[num].upgraded) return false;
  if (length == 0 && payload) length = strlen(reinterpret_cast<const char*>(payload));
  return sendFrame(num, 0x1, payload, length);
}

bool WebSocketsServer::broadcastTXT(const uint8_t* payload, size_t length) {
  if (length == 0 && payload) length = strlen(reinterpret_cast<const char*>(payload));
  bool ok = true;
  for (uint8_t i = 0; i < WEBSOCKETS_SERVER_CLIENT_MAX; ++i) {
    if (clients_[i].upgraded) ok = sendFrame(i, 0x1, payload, length) && ok;
  }
  return ok;
}

bool WebSocketsServer::handshake(uint8_t num) {
  Client& client = clients_[num];
  const size_t end = client.rx.find("\r\n\r\n");
  if (end == std::string::npos) return false;
  const std::string request = client.rx.substr(0, end + 2);
  client.rx.erase(0, end + 4);
  std::string key;
  std::string upgrade;
  if (request.compare(0, 4, "GET ") != 0 || !headerValue(request, "Sec-WebSocket-Key", key) ||
      !headerValue(request, "Upgrade", upgrade)) {
    static const char bad[] = "HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n";
    sil_api->tcpSend(client.connection, reinterpret_cast<const uint8_t*>(bad), sizeof(bad) - 1);
    drop(num, false);
    return false;
  }
  const std::string response =
      "HTTP/1.1 101 Switching Protocols\r\nServer: arduino-WebSocketsServer\r\nUpgrade: websocket\r\n"
      "Connection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Accept: " +
      silcrypto::websocketAccept(key) + "\r\n\r\n";
  sil_api->tcpSend(client.connection, reinterpret_cast<const uint8_t*>(response.data()), response.size());
  client.upgraded = true;
  client.lastPingMs = static_cast<uint32_t>(millis());
  const size_t pathEnd = request.find(' ', 4);
  std::string path = request.substr(4, pathEnd == std::string::npos ? 1 : pathEnd - 4);
  if (callback_) callback_(num, WStype_CONNECTED, reinterpret_cast<uint8_t*>(&path[0]), path.size());
  return true;
}

void WebSocketsServer::processFrames(uint8_t num) {
  for (;;) {
    Client& client = clients_[num];
    if (client.connection < 0 || client.rx.size() < 2) return;
    const uint8_t* p = reinterpret_cast<const uint8_t*>(client.rx.data());
    const bool fin = (p[0] & 0x80) != 0;
    const uint8_t opcode = p[0] & 0x0f;
    const bool masked = (p[1] & 0x80) != 0;
    uint64_t length = p[1] & 0x7f;
    size_t offset = 2;
    if (length == 126) {
      if (client.rx.size() < 4) return;
      length = (static_cast<uint64_t>(p[2]) << 8) | p[3];
      offset = 4;
    } else if (length == 127) {
      if (client.rx.size() < 10) return;
      length = 0;
      for (int i = 0; i < 8; ++i) length = (length << 8) | p[2 + i];
      offset = 10;
    }
    if (length > 64 * 1024) {  // the firmware never expects frames this large
      drop(num, true);
      return;
    }
    uint8_t mask[4] = {0, 0, 0, 0};
    if (masked) {
      if (client.rx.size() < offset + 4) return;
      memcpy(mask, p + offset, 4);
      offset += 4;
    }
    if (client.rx.size() < offset + length) return;
    std::string payload = client.rx.substr(offset, static_cast<size_t>(length));
    client.rx.erase(0, offset + static_cast<size_t>(length));
    if (masked) {
      for (size_t i = 0; i < payload.size(); ++i) payload[i] = static_cast<char>(payload[i] ^ mask[i & 3]);
    }
    if (!fin) continue;  // fragmented messages are not used by the APP
    switch (opcode) {
      case 0x1:
      case 0x2: {
        sil_api->consumeNs(static_cast<uint32_t>(8000 + payload.size() * 10));
        // Links2004 hands the payload over NUL-terminated.
        std::vector<uint8_t> buffer(payload.begin(), payload.end());
        buffer.push_back(0);
        if (callback_) callback_(num, opcode == 0x1 ? WStype_TEXT : WStype_BIN, buffer.data(), payload.size());
        break;
      }
      case 0x8:
        sendFrame(num, 0x8, reinterpret_cast<const uint8_t*>(payload.data()), payload.size() > 2 ? 2 : payload.size());
        drop(num, true);
        return;
      case 0x9:
        sendFrame(num, 0xA, reinterpret_cast<const uint8_t*>(payload.data()), payload.size());
        break;
      case 0xA:
        clients_[num].pongPending = false;
        clients_[num].missedPongs = 0;
        break;
      default:
        break;
    }
  }
}

void WebSocketsServer::loop() {
  if (listener_ < 0) return;
  sil_api->consumeNs(3000);
  uint32_t remoteIp = 0;
  int connection;
  while ((connection = sil_api->tcpAccept(listener_, &remoteIp)) >= 0) {
    int slot = -1;
    for (int i = 0; i < WEBSOCKETS_SERVER_CLIENT_MAX; ++i) {
      if (clients_[i].connection < 0) { slot = i; break; }
    }
    if (slot < 0) {
      sil_api->tcpClose(connection);
      continue;
    }
    clients_[slot] = Client();
    clients_[slot].connection = connection;
    clients_[slot].remoteIp = remoteIp;
  }
  const uint32_t nowMs = static_cast<uint32_t>(millis());
  for (uint8_t i = 0; i < WEBSOCKETS_SERVER_CLIENT_MAX; ++i) {
    if (clients_[i].connection < 0) continue;
    uint8_t buffer[2048];
    for (;;) {
      const int n = sil_api->tcpRecv(clients_[i].connection, buffer, sizeof(buffer));
      if (n < 0) {
        drop(i, true);
        break;
      }
      if (n == 0) break;
      clients_[i].rx.append(reinterpret_cast<const char*>(buffer), static_cast<size_t>(n));
    }
    if (clients_[i].connection < 0) continue;
    if (!clients_[i].upgraded) {
      if (clients_[i].rx.size() > 4096) drop(i, false);
      else handshake(i);
    }
    if (clients_[i].connection >= 0 && clients_[i].upgraded) processFrames(i);
    if (clients_[i].connection < 0 || !clients_[i].upgraded || pingInterval_ == 0) continue;
    Client& client = clients_[i];
    if (!client.pongPending && nowMs - client.lastPingMs >= pingInterval_) {
      client.pongPending = true;
      client.pingSentMs = nowMs;
      client.lastPingMs = nowMs;
      sendFrame(i, 0x9, nullptr, 0);
    } else if (client.pongPending && nowMs - client.pingSentMs >= pongTimeout_) {
      client.pongPending = false;
      if (++client.missedPongs >= disconnectCount_) drop(i, true);
    }
  }
}

// ---------------------------------------------------------------- WebServer
WebServer::~WebServer() { stop(); }

void WebServer::begin() {
  if (listener_ < 0) listener_ = sil_api->tcpListen(port_);
  if (listener_ < 0) Serial.printf("[SIL] HTTP port %u unavailable\n", port_);
}

void WebServer::stop() {
  for (Client& client : clients_) sil_api->tcpClose(client.connection);
  clients_.clear();
  if (listener_ >= 0) sil_api->tcpCloseListener(listener_);
  listener_ = -1;
}

void WebServer::on(const char* uri, HTTPMethod method, THandlerFunction handler) {
  routes_.push_back({uri, method, handler, nullptr});
}
void WebServer::on(const char* uri, HTTPMethod method, THandlerFunction handler, THandlerFunction uploadHandler) {
  routes_.push_back({uri, method, handler, uploadHandler});
}

void WebServer::collectHeaders(const char* headerKeys[], size_t count) {
  collect_.clear();
  for (size_t i = 0; i < count; ++i) collect_.push_back(headerKeys[i]);
}

namespace {
bool sameText(const std::string& a, const std::string& b) {
  if (a.size() != b.size()) return false;
  for (size_t i = 0; i < a.size(); ++i) {
    if (tolower(static_cast<unsigned char>(a[i])) != tolower(static_cast<unsigned char>(b[i]))) return false;
  }
  return true;
}
}  // namespace

String WebServer::header(const char* name) {
  bool collected = false;
  for (const std::string& key : collect_) collected = collected || sameText(key, name);
  if (!collected) return String();
  for (const auto& h : headers_) {
    if (sameText(h.first, name)) return String(h.second.c_str());
  }
  return String();
}

bool WebServer::hasHeader(const char* name) { return header(name).length() > 0; }

void WebServer::send(int code, const char* contentType, const String& content) {
  if (current_ < 0 || responded_) return;
  const char* reason = code == 200 ? "OK" : code == 403 ? "Forbidden" : code == 404 ? "Not Found" :
      code == 409 ? "Conflict" : code == 500 ? "Internal Server Error" : "Status";
  char head[256];
  snprintf(head, sizeof(head),
           "HTTP/1.1 %d %s\r\nContent-Type: %s\r\nContent-Length: %u\r\nConnection: close\r\n\r\n", code, reason,
           contentType ? contentType : "text/plain", content.length());
  std::string response(head);
  response += content.c_str();
  sil_api->consumeNs(static_cast<uint32_t>(20000 + response.size() * 8));
  sil_api->tcpSend(current_, reinterpret_cast<const uint8_t*>(response.data()), response.size());
  responded_ = true;
}

void WebServer::handleClient() {
  if (listener_ < 0) return;
  sil_api->consumeNs(2000);
  uint32_t remoteIp = 0;
  int connection;
  while ((connection = sil_api->tcpAccept(listener_, &remoteIp)) >= 0) {
    if (clients_.size() >= 4) {
      sil_api->tcpClose(connection);
      continue;
    }
    Client client;
    client.connection = connection;
    client.startedMs = static_cast<uint32_t>(millis());
    clients_.push_back(client);
  }
  for (size_t i = 0; i < clients_.size();) {
    Client& client = clients_[i];
    uint8_t buffer[2920];  // about two TCP segments per call, like the ESP32 stack
    const int n = sil_api->tcpRecv(client.connection, buffer, sizeof(buffer));
    bool closed = n < 0;
    if (n > 0) client.buffer.append(reinterpret_cast<const char*>(buffer), static_cast<size_t>(n));
    if (!closed) closed = processRequest(client);
    if (!closed && static_cast<uint32_t>(millis()) - client.startedMs > 30000) closed = true;
    if (closed) {
      sil_api->tcpClose(client.connection);
      clients_.erase(clients_.begin() + static_cast<long>(i));
    } else {
      ++i;
    }
  }
}

// Returns true when the request is finished and the connection can close.
// Multipart uploads are streamed to the route's upload handler as the bytes
// arrive (START, WRITE chunks of HTTP_UPLOAD_BUFLEN, END), like the real class.
bool WebServer::processRequest(Client& client) {
  struct Pending { bool headersDone; size_t bodyStart; size_t contentLength; bool multipart; std::string boundary;
                   int phase; size_t routeIndex; };
  // Per-connection parse state lives in a small side table keyed by connection id.
  static std::vector<std::pair<int, Pending>> states;
  Pending* state = nullptr;
  for (auto& entry : states) {
    if (entry.first == client.connection) state = &entry.second;
  }
  if (!state) {
    states.push_back({client.connection, Pending{false, 0, 0, false, std::string(), 0, 0}});
    state = &states.back().second;
  }
  auto finish = [&](bool result) {
    for (size_t i = 0; i < states.size(); ++i) {
      if (states[i].first == client.connection) { states.erase(states.begin() + static_cast<long>(i)); break; }
    }
    return result;
  };

  if (!state->headersDone) {
    const size_t end = client.buffer.find("\r\n\r\n");
    if (end == std::string::npos) return client.buffer.size() > 8192 ? finish(true) : false;
    const std::string head = client.buffer.substr(0, end + 2);
    const size_t firstSpace = head.find(' ');
    const size_t secondSpace = head.find(' ', firstSpace + 1);
    if (firstSpace == std::string::npos || secondSpace == std::string::npos) return finish(true);
    const std::string method = head.substr(0, firstSpace);
    path_ = head.substr(firstSpace + 1, secondSpace - firstSpace - 1);
    const size_t query = path_.find('?');
    if (query != std::string::npos) path_.resize(query);
    method_ = method == "GET" ? HTTP_GET : method == "POST" ? HTTP_POST : method == "PUT" ? HTTP_PUT :
              method == "DELETE" ? HTTP_DELETE : method == "HEAD" ? HTTP_HEAD : HTTP_OPTIONS;
    headers_.clear();
    size_t pos = head.find("\r\n");
    while (pos != std::string::npos && pos + 2 < head.size()) {
      pos += 2;
      const size_t lineEnd = head.find("\r\n", pos);
      const std::string line = head.substr(pos, lineEnd - pos);
      const size_t colon = line.find(':');
      if (colon != std::string::npos) {
        size_t valueStart = colon + 1;
        while (valueStart < line.size() && line[valueStart] == ' ') ++valueStart;
        headers_.push_back({line.substr(0, colon), line.substr(valueStart)});
      }
      pos = lineEnd;
    }
    state->headersDone = true;
    state->bodyStart = end + 4;
    for (const auto& h : headers_) {
      if (sameText(h.first, "Content-Length")) state->contentLength = static_cast<size_t>(strtoul(h.second.c_str(), nullptr, 10));
      if (sameText(h.first, "Content-Type") && h.second.find("multipart/form-data") != std::string::npos) {
        const size_t b = h.second.find("boundary=");
        if (b != std::string::npos) {
          state->multipart = true;
          state->boundary = h.second.substr(b + 9);
          if (!state->boundary.empty() && state->boundary[0] == '"') {
            state->boundary = state->boundary.substr(1, state->boundary.find('"', 1) - 1);
          }
        }
      }
    }
    state->routeIndex = routes_.size();
    for (size_t r = 0; r < routes_.size(); ++r) {
      if (routes_[r].uri == path_ && (routes_[r].method == HTTP_ANY || routes_[r].method == method_)) {
        state->routeIndex = r;
        break;
      }
    }
    client.buffer.erase(0, state->bodyStart);
    state->bodyStart = 0;
  }

  current_ = client.connection;
  responded_ = false;
  const bool haveRoute = state->routeIndex < routes_.size();
  const Route route = haveRoute ? routes_[state->routeIndex] : Route{};

  if (haveRoute && state->multipart && route.upload) {
    const std::string delimiter = "\r\n--" + state->boundary;
    for (;;) {
      if (state->phase == 0) {  // expect "--boundary\r\n<part headers>\r\n\r\n"
        const size_t headersEnd = client.buffer.find("\r\n\r\n");
        if (headersEnd == std::string::npos) return false;
        const std::string partHead = client.buffer.substr(0, headersEnd);
        client.buffer.erase(0, headersEnd + 4);
        upload_ = HTTPUpload();
        const size_t nameAt = partHead.find("name=\"");
        if (nameAt != std::string::npos) upload_.name = String(partHead.substr(nameAt + 6, partHead.find('"', nameAt + 6) - nameAt - 6).c_str());
        const size_t fileAt = partHead.find("filename=\"");
        if (fileAt != std::string::npos) upload_.filename = String(partHead.substr(fileAt + 10, partHead.find('"', fileAt + 10) - fileAt - 10).c_str());
        upload_.status = UPLOAD_FILE_START;
        route.upload();
        state->phase = 1;
      }
      if (state->phase == 1) {
        const size_t at = client.buffer.find(delimiter);
        const size_t available = at == std::string::npos
            ? (client.buffer.size() > delimiter.size() ? client.buffer.size() - delimiter.size() : 0)
            : at;
        size_t used = 0;
        while (used < available) {
          const size_t chunk = std::min<size_t>(HTTP_UPLOAD_BUFLEN, available - used);
          memcpy(upload_.buf, client.buffer.data() + used, chunk);
          upload_.currentSize = chunk;
          upload_.totalSize += chunk;
          upload_.status = UPLOAD_FILE_WRITE;
          route.upload();
          used += chunk;
        }
        client.buffer.erase(0, used);
        if (at == std::string::npos) return false;
        client.buffer.erase(0, delimiter.size());
        upload_.status = UPLOAD_FILE_END;
        upload_.currentSize = 0;
        route.upload();
        route.handler();
        if (!responded_) send(200, "text/plain", String(""));
        current_ = -1;
        return finish(true);
      }
    }
  }

  if (client.buffer.size() < state->contentLength) return false;
  if (haveRoute) {
    route.handler();
  } else if (notFound_) {
    notFound_();
  }
  if (!responded_) send(404, "text/plain", String("Not found"));
  current_ = -1;
  return finish(true);
}
