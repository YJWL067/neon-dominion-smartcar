// Scheduler, board lifecycle and the host side of SilHostApi.
//
// Each board is one ESP32-S3 core: its FreeRTOS tasks (loopTask and any task
// the firmware creates) run on Win32 fibers and never overlap in time. The two
// boards run in parallel: every task has its own virtual clock, and the
// scheduler always resumes the task whose clock is furthest behind, so the
// boards, the UART wires and the physics advance together.
#include "host.h"

#include <algorithm>
#include <fstream>
#include <sstream>

namespace sil {

Config g_config;
Board g_boards[2];
Board* g_currentBoard = nullptr;
Task* g_currentTask = nullptr;

namespace {
LPVOID g_schedulerFiber = nullptr;
uint64_t g_schedulerNow = 0;
// Bumped whenever tasks are created or destroyed by a reset, power change or
// boot, so the scheduler never resumes a Task* chosen before the change.
uint64_t g_boardGeneration = 0;
std::deque<LogLine> g_logs;
size_t g_logBase = 0;  // index of g_logs.front() in the global sequence
std::deque<PlatformEvent> g_events;
size_t g_eventTotal = 0;
std::map<std::string, std::string> g_nvs[2];
std::mt19937 g_rng;

constexpr uint64_t kBootDelayNs = 320ull * 1000000ull;      // ROM + 2nd stage bootloader
constexpr uint64_t kLoopOverheadNs = 2000;                    // loopTask bookkeeping
constexpr uint64_t kLoopWatchdogNs = 5ull * 1000000000ull;    // enableLoopWDT(): 5 s
constexpr size_t kMaxLogs = 6000;

std::wstring nvsPath(int board) {
  return g_config.resultsDir + (board == kMainBoard ? L"\\nvs_main.txt" : L"\\nvs_node.txt");
}

void loadNvs(int board) {
  g_nvs[board].clear();
  std::ifstream in(nvsPath(board));
  std::string line;
  while (std::getline(in, line)) {
    const size_t eq = line.find('=');
    if (eq != std::string::npos) g_nvs[board][line.substr(0, eq)] = line.substr(eq + 1);
  }
}

void saveNvs(int board) {
  std::ofstream out(nvsPath(board), std::ios::trunc);
  for (const auto& kv : g_nvs[board]) out << kv.first << '=' << kv.second << '\n';
}

void switchToScheduler() { SwitchToFiber(g_schedulerFiber); }

Board& cur() { return *g_currentBoard; }

// ---------------------------------------------------------------- API bodies
uint64_t apiNowNs() { return g_currentTask ? g_currentTask->clock : g_schedulerNow; }

void apiRestart(int reason);

void apiConsumeNs(uint32_t ns) {
  Task* task = g_currentTask;
  if (!task) return;
  task->clock += ns;
  task->board->busyNs += ns;
  if (task->isLoop && task->clock - task->board->loopIterationStartNs > kLoopWatchdogNs) {
    hostLog(task->board->id, "[SIL] loop() 超过 5 秒未返回：任务看门狗复位");
    apiRestart(6);  // ESP_RST_TASK_WDT
  }
}

void apiSleepUs(uint64_t us) {
  Task* task = g_currentTask;
  if (!task) return;
  task->wakeNs = task->clock + us * 1000ull;
  switchToScheduler();
}

void apiLoopDone() {
  Task* task = g_currentTask;
  if (!task) return;
  Board& board = *task->board;
  board.loopCount++;
  task->clock += kLoopOverheadNs;
  board.busyNs += kLoopOverheadNs;
  board.loopIterationStartNs = task->clock;
  task->wakeNs = task->clock;
  switchToScheduler();
}

VOID CALLBACK fiberMain(LPVOID parameter) {
  Task* task = static_cast<Task*>(parameter);
  if (task->isLoop) task->board->run();
  else task->trampoline(task->fn, task->arg);
  task->exited = true;
  for (;;) switchToScheduler();
}

int apiCreateTask(void (*trampoline)(void*, void*), void* fn, void* arg, const char* name) {
  Board& board = cur();
  auto task = std::make_unique<Task>();
  task->id = ++board.nextTaskId;
  task->name = name ? name : "task";
  task->board = &board;
  task->trampoline = trampoline;
  task->fn = fn;
  task->arg = arg;
  task->clock = apiNowNs();
  task->wakeNs = task->clock;
  task->fiber = CreateFiber(256 * 1024, fiberMain, task.get());
  if (!task->fiber) return 0;
  const int id = task->id;
  hostLog(board.id, "[SIL] FreeRTOS 任务已创建: " + task->name);
  board.tasks.push_back(std::move(task));
  return id;
}

void apiTaskExit() {
  if (!g_currentTask) return;
  g_currentTask->exited = true;
  for (;;) switchToScheduler();
}

void apiRestart(int reason) {
  Board& board = cur();
  board.pendingRestart = reason;
  if (!g_currentTask) return;  // called outside a task: handled by the scheduler
  for (;;) switchToScheduler();
}

int apiResetReason() { return cur().resetReason; }

void apiLog(const char* text, size_t length) {
  Board& board = cur();
  for (size_t i = 0; i < length; ++i) {
    const char c = text[i];
    if (c == '\r') continue;
    if (c == '\n') {
      hostLog(board.id, board.logPartial);
      board.logPartial.clear();
    } else if (board.logPartial.size() < 1000) {
      board.logPartial.push_back(c);
    }
  }
}

void apiPinMode(int pin, int mode) {
  if (pin >= 0 && pin < 49) cur().pinModeOf[pin] = mode;
}

void apiDigitalWrite(int pin, int level) {
  if (pin < 0 || pin >= 49) return;
  devicesSyncTo(apiNowNs());
  cur().pinOut[pin] = level ? 1 : 0;
  devicesPinWrite(cur().id, pin, level ? 1 : 0);
}

int apiDigitalRead(int pin) {
  if (pin < 0 || pin >= 49) return 0;
  devicesSyncTo(apiNowNs());
  if (pin < 32) return (devicesGpioInputMask(cur().id) >> pin) & 1u;
  return cur().pinOut[pin];
}

int apiLedcAttach(int pin, uint32_t frequency, uint8_t bits) {
  if (pin < 0 || pin >= 49) return 0;
  LedcChannel& ch = cur().ledc[pin];
  ch.attached = true;
  ch.frequency = frequency;
  ch.bits = bits;
  ch.duty = 0;
  return 1;
}

void apiLedcWrite(int pin, uint32_t duty) {
  if (pin < 0 || pin >= 49 || !cur().ledc[pin].attached) return;
  devicesSyncTo(apiNowNs());
  cur().ledc[pin].duty = duty;
}

uint32_t apiAdc(int pin) {
  devicesSyncTo(apiNowNs());
  return devicesAdcMilliVolts(cur().id, pin);
}

void apiRgb(int pin, uint8_t r, uint8_t g, uint8_t b) {
  if (pin != 48) return;
  cur().rgb[0] = r;
  cur().rgb[1] = g;
  cur().rgb[2] = b;
}

uint32_t apiGpioMask() {
  devicesSyncTo(apiNowNs());
  return devicesGpioInputMask(cur().id);
}

void apiUartBegin(int uart, uint32_t baud, int rx, int tx, size_t rxCap, size_t txCap) {
  devicesSyncTo(apiNowNs());
  uartBegin(cur().id, uart, baud, rx, tx, rxCap, txCap);
}
void apiUartEnd(int uart) { uartEnd(cur().id, uart); }
int apiUartAvailable(int uart) {
  devicesSyncTo(apiNowNs());
  return uartAvailable(cur().id, uart);
}
int apiUartRead(int uart) {
  devicesSyncTo(apiNowNs());
  return uartRead(cur().id, uart, false);
}
int apiUartPeek(int uart) {
  devicesSyncTo(apiNowNs());
  return uartRead(cur().id, uart, true);
}
size_t apiUartWrite(int uart, const uint8_t* data, size_t length) {
  devicesSyncTo(apiNowNs());
  return uartWrite(cur().id, uart, data, length);
}
int apiUartAvailableForWrite(int uart) {
  devicesSyncTo(apiNowNs());
  return uartAvailableForWrite(cur().id, uart);
}

int apiI2cWrite(uint8_t address, const uint8_t* data, size_t length, int) {
  devicesSyncTo(apiNowNs());
  return devicesI2cWrite(cur().id, address, data, length);
}
size_t apiI2cRead(uint8_t address, uint8_t* out, size_t length) {
  devicesSyncTo(apiNowNs());
  return devicesI2cRead(cur().id, address, out, length);
}

uint32_t apiRandom() { return g_rng(); }
uint32_t apiHeapSize() { return cur().heapSize; }
uint32_t apiFreeHeap() {
  Board& board = cur();
  // Typical numbers for these sketches on an ESP32-S3 without PSRAM: Wi-Fi,
  // lwIP and the WebSocket clients take most of it.
  uint32_t used = board.id == kMainBoard ? 118000u : 64000u;
  if (board.apOn) used += 38000u + static_cast<uint32_t>(netStations(board.id)) * 7200u;
  used += g_rng() % 900u;
  const uint32_t free = board.heapSize - used;
  if (board.minFreeHeap == 0 || free < board.minFreeHeap) board.minFreeHeap = free;
  return free;
}
uint32_t apiMinFreeHeap() {
  if (cur().minFreeHeap == 0) apiFreeHeap();
  return cur().minFreeHeap;
}

int apiWifiSoftAP(const char* ssid, const char*, uint8_t a, uint8_t b, uint8_t c, uint8_t d, int maxClients) {
  Board& board = cur();
  board.apOn = true;
  board.apSsid = ssid ? ssid : "";
  board.apIp = a | (b << 8) | (c << 16) | (static_cast<uint32_t>(d) << 24);
  board.apMaxClients = maxClients;
  char text[96];
  snprintf(text, sizeof(text), "[SIL] Wi-Fi 热点 %s 已开启 %u.%u.%u.%u", board.apSsid.c_str(), a, b, c, d);
  hostLog(board.id, text);
  pushEvent(board.id, "wifi_ap", board.apSsid);
  return 1;
}

void apiWifiOff() {
  Board& board = cur();
  if (!board.apOn) return;
  board.apOn = false;
  board.apIp = 0;
  netCloseBoard(board.id);
  hostLog(board.id, "[SIL] Wi-Fi 热点已关闭");
  pushEvent(board.id, "wifi_off", board.apSsid);
}

int apiWifiStations() { return cur().apOn ? netStations(cur().id) : 0; }
uint32_t apiWifiIp() { return cur().apOn ? cur().apIp : 0; }

int apiTcpListen(uint16_t port) { return netListen(cur().id, port); }
void apiTcpCloseListener(int listener) { netCloseListener(listener); }
int apiTcpAccept(int listener, uint32_t* remoteIp) {
  if (!cur().apOn) return -1;  // no AP, no stations
  return netAccept(listener, remoteIp);
}
int apiTcpRecv(int connection, uint8_t* buffer, size_t capacity) { return netRecv(connection, buffer, capacity); }
int apiTcpSend(int connection, const uint8_t* data, size_t length) { return netSend(connection, data, length); }
void apiTcpClose(int connection) { netClose(connection); }

std::string nvsKey(const char* ns, const char* key) { return std::string(ns) + "/" + key; }
int apiNvsGet(const char* ns, const char* key, char* out, size_t capacity) {
  auto& store = g_nvs[cur().id];
  const auto it = store.find(nvsKey(ns, key));
  if (it == store.end() || capacity == 0) return -1;
  const size_t n = std::min(capacity - 1, it->second.size());
  memcpy(out, it->second.data(), n);
  out[n] = '\0';
  return static_cast<int>(n);
}
void apiNvsSet(const char* ns, const char* key, const char* value) {
  g_nvs[cur().id][nvsKey(ns, key)] = value ? value : "";
  saveNvs(cur().id);
}
void apiNvsRemove(const char* ns, const char* key) {
  g_nvs[cur().id].erase(nvsKey(ns, key));
  saveNvs(cur().id);
}
void apiNvsClear(const char* ns) {
  auto& store = g_nvs[cur().id];
  const std::string prefix = std::string(ns) + "/";
  for (auto it = store.begin(); it != store.end();) {
    it = it->first.compare(0, prefix.size(), prefix) == 0 ? store.erase(it) : std::next(it);
  }
  saveNvs(cur().id);
}

void apiEvent(const char* name, const char* detail) {
  pushEvent(cur().id, name ? name : "", detail ? detail : "");
}

void fillApi(Board& board) {
  SilHostApi& a = board.api;
  a.version = SIL_HOST_API_VERSION;
  a.boardId = board.id;
  a.nowNs = apiNowNs;
  a.consumeNs = apiConsumeNs;
  a.sleepUs = apiSleepUs;
  a.loopDone = apiLoopDone;
  a.createTask = apiCreateTask;
  a.taskExit = apiTaskExit;
  a.restart = apiRestart;
  a.resetReason = apiResetReason;
  a.log = apiLog;
  a.pinMode = apiPinMode;
  a.digitalWrite = apiDigitalWrite;
  a.digitalRead = apiDigitalRead;
  a.ledcAttach = apiLedcAttach;
  a.ledcWrite = apiLedcWrite;
  a.analogReadMilliVolts = apiAdc;
  a.rgbWrite = apiRgb;
  a.gpioInputMask = apiGpioMask;
  a.uartBegin = apiUartBegin;
  a.uartEnd = apiUartEnd;
  a.uartAvailable = apiUartAvailable;
  a.uartRead = apiUartRead;
  a.uartPeek = apiUartPeek;
  a.uartWrite = apiUartWrite;
  a.uartAvailableForWrite = apiUartAvailableForWrite;
  a.i2cWrite = apiI2cWrite;
  a.i2cRead = apiI2cRead;
  a.random32 = apiRandom;
  a.heapSize = apiHeapSize;
  a.freeHeap = apiFreeHeap;
  a.minFreeHeap = apiMinFreeHeap;
  a.wifiSoftAP = apiWifiSoftAP;
  a.wifiOff = apiWifiOff;
  a.wifiStations = apiWifiStations;
  a.wifiIp = apiWifiIp;
  a.tcpListen = apiTcpListen;
  a.tcpCloseListener = apiTcpCloseListener;
  a.tcpAccept = apiTcpAccept;
  a.tcpRecv = apiTcpRecv;
  a.tcpSend = apiTcpSend;
  a.tcpClose = apiTcpClose;
  a.nvsGet = apiNvsGet;
  a.nvsSet = apiNvsSet;
  a.nvsRemove = apiNvsRemove;
  a.nvsClear = apiNvsClear;
  a.event = apiEvent;
}

void clearBoardHardware(Board& board) {
  for (int pin = 0; pin < 49; ++pin) {
    board.pinModeOf[pin] = 0;
    board.pinOut[pin] = 0;
    board.ledc[pin] = LedcChannel();
  }
  board.rgb[0] = board.rgb[1] = board.rgb[2] = 0;
  for (UartPort& port : board.uart) port = UartPort();
  board.apOn = false;
  board.apIp = 0;
  board.logPartial.clear();
  board.minFreeHeap = 0;
}

void unloadBoard(Board& board) {
  for (auto& task : board.tasks) {
    if (task->fiber) DeleteFiber(task->fiber);
  }
  board.tasks.clear();
  if (board.dll) {
    // Static destructors may still call into the API (closing sockets).
    Board* previous = g_currentBoard;
    g_currentBoard = &board;
    FreeLibrary(board.dll);
    g_currentBoard = previous;
  }
  board.dll = nullptr;
  board.attach = nullptr;
  board.run = nullptr;
  board.running = false;
  netCloseBoard(board.id);
}

bool bootBoard(Board& board) {
  ++g_boardGeneration;
  // Load a private copy so the build can replace the DLL while a run is open,
  // and so every boot starts the firmware from fresh static storage.
  wchar_t copy[MAX_PATH];
  swprintf(copy, MAX_PATH, L"%s\\run_%s_%d.dll", g_config.resultsDir.c_str(),
           board.id == kMainBoard ? L"main" : L"node", board.restarts % 4);
  CopyFileW(board.dllPath.c_str(), copy, FALSE);
  board.loadedCopy = copy;
  board.dll = LoadLibraryW(copy);
  if (!board.dll) {
    hostLog(board.id, "[SIL] 无法加载固件 DLL");
    board.powered = false;
    return false;
  }
  board.attach = reinterpret_cast<void (*)(const SilHostApi*)>(GetProcAddress(board.dll, "sil_board_attach"));
  board.run = reinterpret_cast<void (*)()>(GetProcAddress(board.dll, "sil_board_run"));
  if (!board.attach || !board.run) {
    hostLog(board.id, "[SIL] 固件 DLL 缺少入口");
    FreeLibrary(board.dll);
    board.dll = nullptr;
    board.powered = false;
    return false;
  }
  fillApi(board);
  board.attach(&board.api);
  clearBoardHardware(board);
  auto task = std::make_unique<Task>();
  task->id = 1;
  task->name = "loopTask";
  task->isLoop = true;
  task->board = &board;
  task->clock = g_schedulerNow;
  task->wakeNs = g_schedulerNow;
  task->fiber = CreateFiber(512 * 1024, fiberMain, task.get());
  board.tasks.push_back(std::move(task));
  board.nextTaskId = 1;
  board.cpuFreeAtNs = g_schedulerNow;
  board.loopIterationStartNs = g_schedulerNow;
  board.running = true;
  board.pendingRestart = -1;
  devicesBoardBoot(board.id);
  static const char* const kReasons[] = {"未知", "上电", "外部复位", "软件复位", "异常", "中断看门狗",
                                         "任务看门狗", "看门狗", "深睡唤醒", "欠压", "SDIO"};
  const int reason = board.resetReason >= 0 && board.resetReason <= 10 ? board.resetReason : 0;
  hostLog(board.id, std::string("[SIL] 固件启动，复位原因：") + kReasons[reason]);
  pushEvent(board.id, "boot", kReasons[reason]);
  return true;
}

}  // namespace

// ---------------------------------------------------------------- public
uint64_t now() { return g_currentTask ? g_currentTask->clock : g_schedulerNow; }
double nowSeconds() { return static_cast<double>(now()) / 1e9; }
std::mt19937& rng() { return g_rng; }
double gaussian(double sigma) {
  std::normal_distribution<double> dist(0.0, sigma);
  return dist(g_rng);
}
double uniform(double low, double high) {
  std::uniform_real_distribution<double> dist(low, high);
  return dist(g_rng);
}

void hostLog(int board, const std::string& text) {
  g_logs.push_back({now(), board, text});
  while (g_logs.size() > kMaxLogs) {
    g_logs.pop_front();
    ++g_logBase;
  }
  if (!g_config.test || board < 0) {
    const char* tag = board == kMainBoard ? "主板" : board == kNodeBoard ? "副板" : "平台";
    printf("[%9.3f][%s] %s\n", static_cast<double>(now()) / 1e9, tag, text.c_str());
  }
}

std::vector<LogLine> takeNewLogs(size_t& cursor) {
  std::vector<LogLine> out;
  if (cursor < g_logBase) cursor = g_logBase;
  for (size_t i = cursor - g_logBase; i < g_logs.size(); ++i) out.push_back(g_logs[i]);
  cursor = g_logBase + g_logs.size();
  return out;
}

void pushEvent(int board, const std::string& name, const std::string& detail) {
  g_events.push_back({now(), board, name, detail});
  ++g_eventTotal;
  while (g_events.size() > 500) g_events.pop_front();
}
const std::deque<PlatformEvent>& events() { return g_events; }
size_t eventTotal() { return g_eventTotal; }

std::string jsonEscape(const std::string& text) {
  std::string out;
  out.reserve(text.size() + 8);
  for (unsigned char c : text) {
    switch (c) {
      case '"': out += "\\\""; break;
      case '\\': out += "\\\\"; break;
      case '\n': out += "\\n"; break;
      case '\r': break;
      case '\t': out += "\\t"; break;
      default:
        if (c < 0x20) {
          char buf[8];
          snprintf(buf, sizeof(buf), "\\u%04x", c);
          out += buf;
        } else {
          out.push_back(static_cast<char>(c));
        }
    }
  }
  return out;
}

void boardsInit() {
  g_rng.seed(g_config.seed);
  g_schedulerFiber = ConvertThreadToFiber(nullptr);
  const std::wstring dlls[2] = {g_config.mainDll, g_config.nodeDll};
  for (int i = 0; i < 2; ++i) {
    Board& board = g_boards[i];
    board.id = i;
    board.name = i == kMainBoard ? "main" : "node";
    board.dllPath = dlls[i];
    board.powered = true;
    board.resetReason = 1;
    // The node is powered from the same switch; its LD14/GPS start with it.
    board.bootAtNs = kBootDelayNs + (i == kNodeBoard ? 40ull * 1000000ull : 0);
    loadNvs(i);
  }
}

void resetBoard(int id, int reason) {
  ++g_boardGeneration;
  Board& board = g_boards[id];
  if (board.running) unloadBoard(board);
  clearBoardHardware(board);
  devicesBoardReset(id);
  board.restarts++;
  board.resetReason = reason;
  board.pendingRestart = -1;
  board.bootAtNs = g_schedulerNow + kBootDelayNs;
  static const char* const kReasons[] = {"未知", "上电", "外部复位", "软件复位", "异常", "中断看门狗",
                                         "任务看门狗", "看门狗", "深睡唤醒", "欠压", "SDIO"};
  hostLog(id, std::string("[SIL] 复位：") + kReasons[reason >= 0 && reason <= 10 ? reason : 0]);
}

void powerBoard(int id, bool on) {
  ++g_boardGeneration;
  Board& board = g_boards[id];
  if (!on) {
    if (board.running) unloadBoard(board);
    clearBoardHardware(board);
    devicesBoardReset(id);
    board.powered = false;
    hostLog(id, "[SIL] 断电");
    pushEvent(id, "power_off", "");
    return;
  }
  if (board.powered) return;
  board.powered = true;
  board.resetReason = 1;
  board.bootAtNs = g_schedulerNow + kBootDelayNs;
  hostLog(id, "[SIL] 上电");
}

bool setNodeYawFix(bool on) {
  std::wstring path = g_config.nodeDll;
  if (on) {
    path.replace(path.find(L"node_board.dll"), 14, L"node_board_yawfix.dll");
    if (GetFileAttributesW(path.c_str()) == INVALID_FILE_ATTRIBUTES) return false;
  }
  g_config.nodeYawFix = on;
  g_boards[kNodeBoard].dllPath = path;
  hostLog(kNodeBoard, on ? "[SIL] 换成航向修正预览版固件（z 轴角速度取负），重启副板"
                         : "[SIL] 换回原版副板固件，重启副板");
  pushEvent(kNodeBoard, "fw_variant", on ? "航向修正预览版" : "原版");
  if (g_boards[kNodeBoard].powered) resetBoard(kNodeBoard, 1);
  return true;
}

void nvsClearBoard(int id) {
  g_nvs[id].clear();
  saveNvs(id);
}

bool runScheduler(uint64_t untilNs, const std::function<bool()>& stop) {
  LARGE_INTEGER frequency, start, counter;
  QueryPerformanceFrequency(&frequency);
  QueryPerformanceCounter(&start);
  const uint64_t virtualStart = g_schedulerNow;
  double rate = g_config.rate;
  uint64_t lastServiceTicks = 0;
  uint64_t lastStatsNs = g_schedulerNow;
  for (;;) {
    if (stop && stop()) return true;

    // Earliest runnable thing: a task, or a board coming out of reset.
    Task* best = nullptr;
    uint64_t bestStart = UINT64_MAX;
    int bootBoardId = -1;
    for (Board& board : g_boards) {
      if (!board.powered) continue;
      if (!board.running) {
        if (board.bootAtNs < bestStart) {
          bestStart = board.bootAtNs;
          best = nullptr;
          bootBoardId = board.id;
        }
        continue;
      }
      for (auto& task : board.tasks) {
        if (task->exited) continue;
        const uint64_t startAt = std::max(task->wakeNs, board.cpuFreeAtNs);
        // Ties go to the task that has waited longest: otherwise loopTask,
        // which is always runnable, would starve a task whose delay expired.
        if (startAt < bestStart || (startAt == bestStart && best && task->wakeNs < best->wakeNs)) {
          bestStart = startAt;
          best = task.get();
          bootBoardId = -1;
        }
      }
    }
    uint64_t next = std::min(bestStart, untilNs);
    if (next < g_schedulerNow) next = g_schedulerNow;
    const uint64_t generation = g_boardGeneration;

    // Real-time pacing and I/O service.
    QueryPerformanceCounter(&counter);
    const uint64_t ticks = static_cast<uint64_t>(counter.QuadPart - start.QuadPart);
    if (g_config.realtime) {
      if (rate != g_config.rate) {  // re-anchor on a speed change
        rate = g_config.rate;
        return false;
      }
      for (;;) {
        QueryPerformanceCounter(&counter);
        const double wallS = static_cast<double>(counter.QuadPart - start.QuadPart) / frequency.QuadPart;
        const uint64_t target = virtualStart + static_cast<uint64_t>(wallS * rate * 1e9);
        // Run in bursts of up to ~1.5 ms of virtual time, then sleep until the
        // wall clock catches up (timeBeginPeriod(1) makes Sleep(1) ~1 ms).
        if (next <= target + 1500000ull) break;
        netPoll();
        uiService();
        if (stop && stop()) return true;
        Sleep(1);
      }
    }
    if (ticks - lastServiceTicks > static_cast<uint64_t>(frequency.QuadPart / 1000)) {
      lastServiceTicks = ticks;
      netPoll();
      if (!g_config.test) uiService();
    }
    // A UI command may have reset or powered a board: pick again.
    if (generation != g_boardGeneration) continue;

    if (next >= untilNs && bestStart >= untilNs) {
      g_schedulerNow = untilNs;
      devicesSyncTo(untilNs);
      return false;
    }
    g_schedulerNow = next;
    devicesSyncTo(next);

    if (next - lastStatsNs >= 500000000ull) {
      const double dt = static_cast<double>(next - lastStatsNs) / 1e9;
      for (Board& board : g_boards) {
        board.loopsPerSecond = (board.loopCount - board.lastLoopRateCount) / dt;
        board.lastLoopRateCount = board.loopCount;
        board.cpuLoad = std::min(1.0, static_cast<double>(board.busyNs - board.lastBusyNs) / (dt * 1e9));
        board.lastBusyNs = board.busyNs;
      }
      lastStatsNs = next;
    }

    if (bootBoardId >= 0) {
      bootBoard(g_boards[bootBoardId]);
      continue;
    }
    if (!best) continue;

    Board& board = *best->board;
    best->clock = std::max(best->clock, bestStart);
    g_currentBoard = &board;
    g_currentTask = best;
    SwitchToFiber(best->fiber);
    g_currentTask = nullptr;
    g_currentBoard = nullptr;
    board.cpuFreeAtNs = std::max(board.cpuFreeAtNs, best->clock);
    if (best->exited) {
      for (size_t i = 0; i < board.tasks.size(); ++i) {
        if (board.tasks[i].get() == best) {
          DeleteFiber(best->fiber);
          board.tasks.erase(board.tasks.begin() + static_cast<long>(i));
          break;
        }
      }
    }
    if (board.pendingRestart >= 0) {
      g_schedulerNow = std::max(g_schedulerNow, board.cpuFreeAtNs);
      resetBoard(board.id, board.pendingRestart);
    }
  }
}

}  // namespace sil
