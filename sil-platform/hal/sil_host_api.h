#pragma once
// Interface between the simulation host (sil.exe) and one board DLL.
//
// Each ESP32 board (main / node) is the UNMODIFIED Arduino sketch compiled into
// its own DLL together with hal/board_hal.cpp. Everything the firmware touches
// that is hardware (clock, GPIO, PWM, ADC, UART, I2C, Wi-Fi/TCP, NVS, RNG,
// reset) ends up in one of these functions, implemented by the host.
// Only plain C types cross the boundary.
#include <stddef.h>
#include <stdint.h>

#define SIL_HOST_API_VERSION 3

extern "C" {

struct SilHostApi {
  uint32_t version;
  int boardId;  // 0 = main, 1 = node

  // ---- virtual time ----
  uint64_t (*nowNs)();
  void (*consumeNs)(uint32_t ns);   // CPU time spent without yielding
  void (*sleepUs)(uint64_t us);     // delay()/vTaskDelay(): yields to other tasks
  void (*loopDone)();               // one Arduino loop() iteration finished

  // ---- FreeRTOS tasks (cooperative, run on fibers) ----
  int (*createTask)(void (*trampoline)(void*, void*), void* fn, void* arg, const char* name);
  void (*taskExit)();

  // ---- reset ----
  void (*restart)(int reason);      // never returns
  int (*resetReason)();

  // ---- USB serial log ----
  void (*log)(const char* text, size_t length);

  // ---- GPIO / PWM / ADC / RGB ----
  void (*pinMode)(int pin, int mode);
  void (*digitalWrite)(int pin, int level);
  int (*digitalRead)(int pin);
  int (*ledcAttach)(int pin, uint32_t frequency, uint8_t resolutionBits);
  void (*ledcWrite)(int pin, uint32_t duty);
  uint32_t (*analogReadMilliVolts)(int pin);
  void (*rgbWrite)(int pin, uint8_t red, uint8_t green, uint8_t blue);
  uint32_t (*gpioInputMask)();      // GPIO_IN_REG: level of GPIO0..31

  // ---- UART ----
  void (*uartBegin)(int uart, uint32_t baud, int rxPin, int txPin, size_t rxBuffer, size_t txBuffer);
  void (*uartEnd)(int uart);
  int (*uartAvailable)(int uart);
  int (*uartRead)(int uart);
  int (*uartPeek)(int uart);
  size_t (*uartWrite)(int uart, const uint8_t* data, size_t length);
  int (*uartAvailableForWrite)(int uart);

  // ---- I2C (master) ----
  int (*i2cWrite)(uint8_t address, const uint8_t* data, size_t length, int sendStop);
  size_t (*i2cRead)(uint8_t address, uint8_t* out, size_t length);

  // ---- system ----
  uint32_t (*random32)();
  uint32_t (*heapSize)();
  uint32_t (*freeHeap)();
  uint32_t (*minFreeHeap)();

  // ---- Wi-Fi soft AP ----
  int (*wifiSoftAP)(const char* ssid, const char* password, uint8_t a, uint8_t b, uint8_t c, uint8_t d, int maxClients);
  void (*wifiOff)();
  int (*wifiStations)();
  uint32_t (*wifiIp)();  // a.b.c.d packed little endian (a in the low byte), 0 when off

  // ---- TCP (host owns every socket; all calls are non-blocking) ----
  int (*tcpListen)(uint16_t port);                  // listener id or -1
  void (*tcpCloseListener)(int listener);
  int (*tcpAccept)(int listener, uint32_t* remoteIp);  // connection id or -1
  int (*tcpRecv)(int connection, uint8_t* buffer, size_t capacity);  // >0 bytes, 0 nothing yet, -1 closed
  int (*tcpSend)(int connection, const uint8_t* data, size_t length);  // -1 closed
  void (*tcpClose)(int connection);

  // ---- NVS (persists across board resets and runs) ----
  int (*nvsGet)(const char* ns, const char* key, char* out, size_t capacity);  // length or -1
  void (*nvsSet)(const char* ns, const char* key, const char* value);
  void (*nvsRemove)(const char* ns, const char* key);
  void (*nvsClear)(const char* ns);

  // ---- firmware-level events shown on the platform (OTA progress, ...) ----
  void (*event)(const char* name, const char* detail);
};

}  // extern "C"
