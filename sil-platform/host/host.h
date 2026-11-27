#pragma once
// SmartCar firmware-in-the-loop host: shared declarations.
#ifndef NOMINMAX
#define NOMINMAX
#endif
#define WIN32_LEAN_AND_MEAN
#include <winsock2.h>
#include <ws2tcpip.h>
#include <windows.h>

#include <cmath>
#include <cstdint>
#include <cstdio>
#include <deque>
#include <functional>
#include <map>
#include <memory>
#include <random>
#include <string>
#include <vector>

#include "../hal/sil_host_api.h"

namespace sil {

constexpr int kMainBoard = 0;
constexpr int kNodeBoard = 1;
constexpr double kPi = 3.14159265358979323846;
constexpr double kGravity = 9.80665;

// ------------------------------------------------------------------ config
struct Config {
  std::wstring mainDll;
  std::wstring nodeDll;
  std::wstring webRoot;
  std::wstring resultsDir;
  uint16_t mainWsPort = 80;      // where the main board's WebSocket port 80 is published
  uint16_t mainHttpPort = 8080;  // main board OTA server
  uint16_t nodeHttpPort = 8081;  // node OTA portal (its own port 8080 on 192.168.5.1)
  uint16_t uiPort = 8090;
  bool realtime = true;
  double rate = 1.0;
  bool test = false;
  std::string testFilter;
  uint32_t seed = 20261127;
  bool nodeYawFix = false;  // node runs the yaw-direction preview build
};
extern Config g_config;

// ------------------------------------------------------------------ logging
struct LogLine {
  uint64_t timeNs;
  int board;  // -1 = simulator
  std::string text;
};
void hostLog(int board, const std::string& text);
std::vector<LogLine> takeNewLogs(size_t& cursor);
struct PlatformEvent {
  uint64_t timeNs;
  int board;
  std::string name;
  std::string detail;
};
void pushEvent(int board, const std::string& name, const std::string& detail);
const std::deque<PlatformEvent>& events();
size_t eventTotal();  // events ever pushed (events() keeps the newest 500)
void nvsClearBoard(int board);

// ------------------------------------------------------------------ time
uint64_t now();  // the running task's local clock, or the scheduler time
double nowSeconds();

// ------------------------------------------------------------------ boards
struct Task {
  int id = 0;
  std::string name;
  LPVOID fiber = nullptr;
  uint64_t clock = 0;      // local virtual time of this task
  uint64_t wakeNs = 0;     // runnable at
  bool isLoop = false;
  bool exited = false;
  void (*trampoline)(void*, void*) = nullptr;
  void* fn = nullptr;
  void* arg = nullptr;
  struct Board* board = nullptr;
};

struct UartByte {
  uint8_t value;
  uint64_t arriveNs;
};

struct UartPort {
  bool open = false;
  uint32_t baud = 0;
  int rxPin = -1;
  int txPin = -1;
  size_t rxCapacity = 256;
  size_t txCapacity = 0;
  std::deque<UartByte> rx;
  std::deque<uint8_t> tx;
  uint64_t txBusyUntilNs = 0;  // when the byte currently on the wire is done
  uint64_t bytesIn = 0;
  uint64_t bytesOut = 0;
  uint64_t overflow = 0;
};

struct LedcChannel {
  bool attached = false;
  uint32_t frequency = 0;
  uint8_t bits = 8;
  uint32_t duty = 0;
};

struct Board {
  int id = 0;
  std::string name;
  std::wstring dllPath;
  std::wstring loadedCopy;
  HMODULE dll = nullptr;
  void (*attach)(const SilHostApi*) = nullptr;
  void (*run)() = nullptr;
  SilHostApi api = {};
  std::vector<std::unique_ptr<Task>> tasks;
  int nextTaskId = 1;

  bool powered = true;
  bool running = false;       // firmware loaded and executing
  uint64_t bootAtNs = 0;      // power-on / reset release time
  int resetReason = 1;        // ESP_RST_POWERON
  int pendingRestart = -1;
  int restarts = 0;
  uint64_t cpuFreeAtNs = 0;   // single core: tasks of one board never overlap
  uint64_t loopIterationStartNs = 0;
  uint64_t loopCount = 0;
  double loopsPerSecond = 0;
  uint64_t lastLoopRateNs = 0;
  uint64_t lastLoopRateCount = 0;
  uint64_t busyNs = 0;
  double cpuLoad = 0;
  uint64_t lastBusyNs = 0;

  int pinModeOf[49] = {};
  int pinOut[49] = {};
  LedcChannel ledc[49];
  uint8_t rgb[3] = {0, 0, 0};
  UartPort uart[3];

  bool apOn = false;
  std::string apSsid;
  uint32_t apIp = 0;
  int apMaxClients = 4;

  std::string logPartial;
  uint32_t heapSize = 327680;
  uint32_t minFreeHeap = 0;
};

extern Board g_boards[2];
extern Board* g_currentBoard;
extern Task* g_currentTask;

void boardsInit();
void powerBoard(int board, bool on);
bool setNodeYawFix(bool on);  // swap the node DLL and reboot it
void resetBoard(int board, int reason);
bool runScheduler(uint64_t untilNs, const std::function<bool()>& stop = nullptr);
void schedulerYieldPoint();  // network/UI service hook, called by the scheduler

// ------------------------------------------------------------------ network
int netListen(int board, uint16_t boardPort);
void netCloseListener(int listener);
int netAccept(int listener, uint32_t* remoteIp);
int netRecv(int connection, uint8_t* buffer, size_t capacity);
int netSend(int connection, const uint8_t* data, size_t length);
void netClose(int connection);
void netCloseBoard(int board);
void netPoll();
int netStations(int board);
bool netInit();
struct NetClientInfo {
  int board;
  uint16_t port;
  std::string remote;
  bool virtualClient;
};
std::vector<NetClientInfo> netClients();
// In-process client used by the automated tests (no sockets involved).
int netVirtualConnect(int board, uint16_t boardPort, uint32_t remoteIp);  // client handle or -1
int netVirtualSend(int client, const uint8_t* data, size_t length);
int netVirtualRecv(int client, std::string& out);  // -1 closed
void netVirtualClose(int client);

// Host-side server sockets (the platform UI).
struct HostServer {
  SOCKET listener = INVALID_SOCKET;
};

// ------------------------------------------------------------------ devices / world
struct Faults {
  bool appLinkPaused = false;   // platform control client stops its heartbeat
  bool boardLinkCut = false;    // main <-> node UART wires unplugged
  double boardLinkNoise = 0;    // probability of a flipped bit per byte
  bool gpsBlocked = false;      // indoors: no fix
  bool gpsAntennaOpen = false;
  bool lidarUnplugged = false;
  bool lidarDirty = false;      // weak returns
  bool imuUnplugged = false;
  bool dhtUnplugged = false;
  bool dhtNoisy = false;
  bool wifiApCrash = false;     // main AP drops (firmware should restart it)
  bool movingObstacle = true;
  bool bumpyGround = false;
};
extern Faults g_faults;

struct WheelState {
  double duty = 0;      // 0..1 PWM on EN
  int direction = 0;    // +1 IN1 high, -1 IN2 high, 0 coast, 2 brake
  double omega = 0;     // rad/s, + = forward
  double current = 0;   // A
};

struct CarState {
  double x = 0, y = 0;          // m, east / north
  double heading = 0;           // deg, compass (clockwise from north)
  double v = 0;                 // m/s forward
  double yawRate = 0;           // deg/s, clockwise positive
  double accelForward = 0;      // m/s^2
  double roll = 0, pitch = 0;   // deg, true attitude (right side down, nose up)
  WheelState wheels[4];         // FL, FR, RL, RR
  bool buzzer = false;
  double odometer = 0;
  bool collided = false;
};

struct BatteryState {
  double soc = 0.86;
  double terminal = 12.1;
  double current = 0;
  double capacityAh = 2.2;
};

struct Obstacle {
  int kind;  // 0 box, 1 cylinder
  double x, y, w, h, r;  // box: centre, size; cylinder: centre, radius
  std::string label;
};

struct Mover {
  double x, y;
  double r;
  std::vector<std::pair<double, double>> path;
  size_t target = 1;
  double speed;
};

struct World {
  double width = 24.0, height = 16.0;  // arena, origin at south-west corner
  double originLat = 22.6066835;       // GPS of the arena origin
  double originLon = 113.8289120;
  double originAlt = 14.2;
  std::vector<Obstacle> obstacles;
  std::vector<Mover> movers;
};
extern World g_world;
extern CarState g_car;
extern BatteryState g_battery;

struct Environment {
  double temperatureC = 26.0;
  double humidity = 58.0;
};
extern Environment g_env;

void devicesInit();
void devicesSyncTo(uint64_t ns);         // advance physics + device streams
void devicesBoardReset(int board);       // a board lost power or reset
void devicesBoardBoot(int board);
uint32_t devicesAdcMilliVolts(int board, int pin);
uint32_t devicesGpioInputMask(int board);
void devicesPinWrite(int board, int pin, int level);
int devicesI2cWrite(int board, uint8_t address, const uint8_t* data, size_t length);
size_t devicesI2cRead(int board, uint8_t address, uint8_t* out, size_t length);
double raycast(double x, double y, double bearingDeg, double maxRange, double* incidence = nullptr);
void teleportCar(double x, double y, double heading);
std::string lidarTruthJson();
std::string worldJson();

// UART wiring (pins are nets between boards and devices).
void uartBegin(int board, int uart, uint32_t baud, int rxPin, int txPin, size_t rxCapacity, size_t txCapacity);
void uartEnd(int board, int uart);
int uartAvailable(int board, int uart);
int uartRead(int board, int uart, bool peek);
size_t uartWrite(int board, int uart, const uint8_t* data, size_t length);
int uartAvailableForWrite(int board, int uart);
void uartPump(uint64_t ns);
struct UartLinkStats {
  uint64_t mainToNode = 0, nodeToMain = 0, gpsBytes = 0, lidarBytes = 0, flipped = 0;
};
extern UartLinkStats g_linkStats;

// truth summaries for the UI
struct GpsTruth {
  bool fix = false;
  int satellites = 0;
  double hdop = 0;
  double lat = 0, lon = 0;
  double errorM = 0;
  uint32_t moduleBaud = 115200;
  double ttffS = 6.0;
};
extern GpsTruth g_gpsTruth;
struct ImuTruth {
  double gyroBias[3] = {0.82, -0.55, 0.64};  // deg/s
  double mountRoll = 1.6, mountPitch = -1.1;  // deg
  double temperature = 24.0;
};
extern ImuTruth g_imuTruth;

// ------------------------------------------------------------------ UI
bool uiInit();
void uiService();
// Platform-side control client (the web page drives through the firmware's
// real WebSocket like the APP does; this only tracks counters for the UI).

// ------------------------------------------------------------------ tests
int runTests();

// ------------------------------------------------------------------ helpers
std::string jsonEscape(const std::string& text);
std::mt19937& rng();
double gaussian(double sigma);
double uniform(double low, double high);

}  // namespace sil
