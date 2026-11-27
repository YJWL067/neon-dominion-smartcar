// Platform web UI server: static files from web/, and a WebSocket (/ws) that
// streams the simulated world and takes fault-injection commands. Driving is
// NOT done here: the page connects to the main board's own WebSocket (port 80)
// and speaks the firmware protocol, exactly like the Android APP.
#include "host.h"

#include <ArduinoJson.h>

#include <algorithm>
#include <fstream>
#include <sstream>

#include "../hal/sil_crypto.h"

namespace sil {
void nvsClearBoard(int board);

namespace {

struct UiClient {
  SOCKET socket = INVALID_SOCKET;
  std::string rx;
  std::string tx;
  bool ws = false;
  bool closed = false;
  bool finished = false;  // HTTP response queued; close once sent
  size_t logCursor = 0;
  size_t eventCursor = 0;
  ULONGLONG lastStateTick = 0;
  int frames = 0;
};

SOCKET g_listener = INVALID_SOCKET;
std::vector<UiClient> g_clients;

std::string readFile(const std::wstring& path, bool& ok) {
  std::ifstream in(path, std::ios::binary);
  ok = static_cast<bool>(in);
  std::ostringstream s;
  s << in.rdbuf();
  return s.str();
}

const char* contentType(const std::string& path) {
  auto ends = [&](const char* ext) {
    const size_t n = strlen(ext);
    return path.size() >= n && path.compare(path.size() - n, n, ext) == 0;
  };
  if (ends(".html")) return "text/html; charset=utf-8";
  if (ends(".js")) return "application/javascript; charset=utf-8";
  if (ends(".css")) return "text/css; charset=utf-8";
  if (ends(".svg")) return "image/svg+xml";
  if (ends(".png")) return "image/png";
  if (ends(".json")) return "application/json";
  return "application/octet-stream";
}

void sendRaw(UiClient& c, const std::string& data) {
  c.tx += data;
  while (!c.tx.empty()) {
    const int n = send(c.socket, c.tx.data(), static_cast<int>(std::min<size_t>(c.tx.size(), 65536)), 0);
    if (n > 0) {
      c.tx.erase(0, static_cast<size_t>(n));
      continue;
    }
    if (WSAGetLastError() != WSAEWOULDBLOCK) c.closed = true;
    break;
  }
  if (c.tx.size() > 8 * 1024 * 1024) c.closed = true;  // the page stopped reading
}

void sendWs(UiClient& c, const std::string& text) {
  std::string frame;
  frame.push_back(static_cast<char>(0x81));
  if (text.size() < 126) {
    frame.push_back(static_cast<char>(text.size()));
  } else if (text.size() < 65536) {
    frame.push_back(static_cast<char>(126));
    frame.push_back(static_cast<char>(text.size() >> 8));
    frame.push_back(static_cast<char>(text.size() & 0xff));
  } else {
    frame.push_back(static_cast<char>(127));
    for (int i = 7; i >= 0; --i) frame.push_back(static_cast<char>((static_cast<uint64_t>(text.size()) >> (8 * i)) & 0xff));
  }
  frame += text;
  sendRaw(c, frame);
}

std::string httpResponse(int code, const char* type, const std::string& body) {
  std::ostringstream o;
  o << "HTTP/1.1 " << code << (code == 200 ? " OK" : " Not Found") << "\r\nContent-Type: " << type
    << "\r\nContent-Length: " << body.size() << "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n" << body;
  return o.str();
}

std::string num(double value, int decimals = 3) {
  char text[32];
  snprintf(text, sizeof(text), "%.*f", decimals, value);
  return text;
}

std::string stateJson(UiClient& c) {
  std::ostringstream o;
  o << "{\"type\":\"state\",\"t\":" << num(static_cast<double>(now()) / 1e9) << ",\"rate\":" << num(g_config.rate, 2);
  const CarState& car = g_car;
  o << ",\"car\":{\"x\":" << num(car.x) << ",\"y\":" << num(car.y) << ",\"h\":" << num(car.heading, 2)
    << ",\"v\":" << num(car.v) << ",\"w\":" << num(car.yawRate, 2) << ",\"roll\":" << num(car.roll, 2)
    << ",\"pitch\":" << num(car.pitch, 2) << ",\"odo\":" << num(car.odometer, 2)
    << ",\"buzzer\":" << (car.buzzer ? "true" : "false") << ",\"hit\":" << (car.collided ? "true" : "false")
    << ",\"wheels\":[";
  for (int i = 0; i < 4; ++i) {
    const WheelState& w = car.wheels[i];
    if (i) o << ',';
    o << '[' << num(w.duty, 3) << ',' << w.direction << ',' << num(w.omega * 60.0 / (2 * kPi), 1) << ','
      << num(w.current, 3) << ']';
  }
  o << "]},\"bat\":{\"v\":" << num(g_battery.terminal) << ",\"i\":" << num(g_battery.current)
    << ",\"soc\":" << num(g_battery.soc) << '}';
  o << ",\"boards\":[";
  for (int i = 0; i < 2; ++i) {
    const Board& b = g_boards[i];
    if (i) o << ',';
    o << "{\"powered\":" << (b.powered ? "true" : "false") << ",\"running\":" << (b.running ? "true" : "false")
      << ",\"reason\":" << b.resetReason << ",\"restarts\":" << b.restarts << ",\"loops\":" << num(b.loopsPerSecond, 0)
      << ",\"cpu\":" << num(b.cpuLoad, 3) << ",\"ap\":" << (b.apOn ? "true" : "false") << ",\"ssid\":\""
      << jsonEscape(b.apSsid) << "\",\"stations\":" << (b.apOn ? netStations(i) : 0) << ",\"rgb\":[" << int(b.rgb[0])
      << ',' << int(b.rgb[1]) << ',' << int(b.rgb[2]) << "],\"tasks\":" << b.tasks.size() << ",\"uart\":[";
    for (int u = 0; u < 3; ++u) {
      const UartPort& p = b.uart[u];
      if (u) o << ',';
      o << "{\"open\":" << (p.open ? "true" : "false") << ",\"baud\":" << p.baud << ",\"rx\":" << p.rxPin
        << ",\"tx\":" << p.txPin << ",\"in\":" << p.bytesIn << ",\"out\":" << p.bytesOut << ",\"ovf\":" << p.overflow << '}';
    }
    o << "]}";
  }
  o << ']';
  o << ",\"nodeVariant\":\"" << (g_config.nodeYawFix ? "yawfix" : "original") << "\"";
  o << ",\"gps\":{\"fix\":" << (g_gpsTruth.fix ? "true" : "false") << ",\"sats\":" << g_gpsTruth.satellites
    << ",\"hdop\":" << num(g_gpsTruth.hdop, 2) << ",\"lat\":" << num(g_gpsTruth.lat, 7) << ",\"lon\":"
    << num(g_gpsTruth.lon, 7) << ",\"err\":" << num(g_gpsTruth.errorM, 2) << ",\"baud\":" << g_gpsTruth.moduleBaud
    << ",\"ttff\":" << num(g_gpsTruth.ttffS, 1) << '}';
  o << ",\"imu\":{\"temp\":" << num(g_imuTruth.temperature, 2) << ",\"bias\":[" << num(g_imuTruth.gyroBias[0]) << ','
    << num(g_imuTruth.gyroBias[1]) << ',' << num(g_imuTruth.gyroBias[2]) << "],\"mount\":[" << num(g_imuTruth.mountRoll, 2)
    << ',' << num(g_imuTruth.mountPitch, 2) << "]}";
  o << ",\"env\":{\"t\":" << num(g_env.temperatureC, 1) << ",\"h\":" << num(g_env.humidity, 1) << '}';
  o << ",\"link\":{\"m2n\":" << g_linkStats.mainToNode << ",\"n2m\":" << g_linkStats.nodeToMain
    << ",\"gps\":" << g_linkStats.gpsBytes << ",\"lidar\":" << g_linkStats.lidarBytes << ",\"flip\":" << g_linkStats.flipped << '}';
  const Faults& f = g_faults;
  o << ",\"faults\":{\"boardLinkCut\":" << f.boardLinkCut << ",\"boardLinkNoise\":" << num(f.boardLinkNoise, 4)
    << ",\"gpsBlocked\":" << f.gpsBlocked << ",\"gpsAntennaOpen\":" << f.gpsAntennaOpen
    << ",\"lidarUnplugged\":" << f.lidarUnplugged << ",\"lidarDirty\":" << f.lidarDirty
    << ",\"imuUnplugged\":" << f.imuUnplugged << ",\"dhtUnplugged\":" << f.dhtUnplugged << ",\"dhtNoisy\":" << f.dhtNoisy
    << ",\"movingObstacle\":" << f.movingObstacle << ",\"bumpyGround\":" << f.bumpyGround << '}';
  o << ",\"movers\":[";
  for (size_t i = 0; i < g_world.movers.size(); ++i) {
    const Mover& m = g_world.movers[i];
    if (i) o << ',';
    o << '[' << num(m.x) << ',' << num(m.y) << ',' << num(m.r) << ']';
  }
  o << "],\"clients\":[";
  const auto clients = netClients();
  for (size_t i = 0; i < clients.size(); ++i) {
    if (i) o << ',';
    o << "{\"board\":" << clients[i].board << ",\"port\":" << clients[i].port << ",\"remote\":\""
      << clients[i].remote << "\",\"virtual\":" << (clients[i].virtualClient ? "true" : "false") << '}';
  }
  o << "],\"logs\":[";
  const auto logs = takeNewLogs(c.logCursor);
  size_t start = logs.size() > 200 ? logs.size() - 200 : 0;
  for (size_t i = start; i < logs.size(); ++i) {
    if (i > start) o << ',';
    o << '[' << num(static_cast<double>(logs[i].timeNs) / 1e9) << ',' << logs[i].board << ",\""
      << jsonEscape(logs[i].text) << "\"]";
  }
  o << "],\"events\":[";
  const auto& ev = events();
  const size_t total = eventTotal();
  const size_t first = total - ev.size();
  if (c.eventCursor < first) c.eventCursor = first;
  bool comma = false;
  for (size_t i = c.eventCursor; i < total; ++i) {
    const PlatformEvent& e = ev[i - first];
    if (comma) o << ',';
    comma = true;
    o << '[' << num(static_cast<double>(e.timeNs) / 1e9) << ',' << e.board << ",\"" << jsonEscape(e.name) << "\",\""
      << jsonEscape(e.detail) << "\"]";
  }
  c.eventCursor = total;
  o << ']';
  if (c.frames % 3 == 0) o << ",\"lidarTruth\":" << lidarTruthJson();
  o << '}';
  c.frames++;
  return o.str();
}

void handleCommand(const std::string& text) {
  JsonDocument doc;
  if (deserializeJson(doc, text)) return;
  const std::string cmd = doc["cmd"] | "";
  if (cmd == "fault") {
    const std::string name = doc["name"] | "";
    const bool on = doc["value"].is<bool>() ? doc["value"].as<bool>() : doc["value"].as<double>() != 0;
    Faults& f = g_faults;
    if (name == "boardLinkCut") f.boardLinkCut = on;
    else if (name == "boardLinkNoise") f.boardLinkNoise = doc["value"].as<double>();
    else if (name == "gpsBlocked") f.gpsBlocked = on;
    else if (name == "gpsAntennaOpen") f.gpsAntennaOpen = on;
    else if (name == "lidarUnplugged") f.lidarUnplugged = on;
    else if (name == "lidarDirty") f.lidarDirty = on;
    else if (name == "imuUnplugged") f.imuUnplugged = on;
    else if (name == "dhtUnplugged") f.dhtUnplugged = on;
    else if (name == "dhtNoisy") f.dhtNoisy = on;
    else if (name == "movingObstacle") f.movingObstacle = on;
    else if (name == "bumpyGround") f.bumpyGround = on;
    else return;
    hostLog(-1, "故障注入 " + name + (on ? " 开" : " 关"));
    pushEvent(-1, "fault", name + (on ? "=1" : "=0"));
  } else if (cmd == "power") {
    const int board = doc["board"] | 0;
    if (board == 0 || board == 1) powerBoard(board, doc["on"] | true);
  } else if (cmd == "reset") {
    const int board = doc["board"] | 0;
    if ((board == 0 || board == 1) && g_boards[board].powered) resetBoard(board, 2);  // ESP_RST_EXT (EN button)
  } else if (cmd == "apCrash") {
    Board& main = g_boards[kMainBoard];
    if (main.apOn) {
      main.apOn = false;
      main.apIp = 0;
      netCloseBoard(kMainBoard);
      hostLog(kMainBoard, "[SIL] 故障注入：CAR-WIFI 热点异常掉线");
      pushEvent(kMainBoard, "fault", "apCrash");
    }
  } else if (cmd == "teleport") {
    teleportCar(doc["x"] | g_car.x, doc["y"] | g_car.y, doc["h"] | g_car.heading);
  } else if (cmd == "env") {
    g_env.temperatureC = doc["t"] | g_env.temperatureC;
    g_env.humidity = doc["h"] | g_env.humidity;
  } else if (cmd == "battery") {
    g_battery.soc = std::max(0.0, std::min(1.0, doc["soc"] | g_battery.soc));
  } else if (cmd == "rate") {
    g_config.rate = std::max(0.1, std::min(4.0, doc["value"] | 1.0));
  } else if (cmd == "gpsBaud") {
    g_gpsTruth.moduleBaud = doc["value"] | 115200u;
    hostLog(-1, "GPS 模块波特率改为 " + std::to_string(g_gpsTruth.moduleBaud));
  } else if (cmd == "nvsClear") {
    const int board = doc["board"] | 1;
    if (board == 0 || board == 1) {
      nvsClearBoard(board);
      hostLog(board, "[SIL] NVS 已擦除（下次启动生效）");
    }
  } else if (cmd == "nodeFirmware") {
    const std::string variant = doc["variant"] | "original";
    if (!setNodeYawFix(variant == "yawfix")) hostLog(-1, "没有找到 node_board_yawfix.dll（重新运行 build.ps1）");
  } else if (cmd == "imu") {
    if (doc["mountRoll"].is<double>()) g_imuTruth.mountRoll = doc["mountRoll"].as<double>();
    if (doc["mountPitch"].is<double>()) g_imuTruth.mountPitch = doc["mountPitch"].as<double>();
  }
}

void processHttp(UiClient& c) {
  const size_t end = c.rx.find("\r\n\r\n");
  if (end == std::string::npos) {
    if (c.rx.size() > 16384) c.closed = true;
    return;
  }
  const std::string head = c.rx.substr(0, end + 2);
  c.rx.erase(0, end + 4);
  const size_t sp1 = head.find(' '), sp2 = head.find(' ', sp1 + 1);
  std::string path = head.substr(sp1 + 1, sp2 - sp1 - 1);
  const size_t q = path.find('?');
  if (q != std::string::npos) path.resize(q);
  if (path == "/ws") {
    std::string key;
    size_t k = head.find("Sec-WebSocket-Key:");
    if (k == std::string::npos) k = head.find("sec-websocket-key:");
    if (k != std::string::npos) {
      size_t s = k + 18;
      while (s < head.size() && head[s] == ' ') ++s;
      key = head.substr(s, head.find("\r\n", s) - s);
    }
    sendRaw(c, "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " +
                   silcrypto::websocketAccept(key) + "\r\n\r\n");
    c.ws = true;
    c.logCursor = 0;
    c.eventCursor = 0;
    std::ostringstream hello;
    hello << "{\"type\":\"hello\",\"mainWsPort\":" << g_config.mainWsPort << ",\"mainHttpPort\":" << g_config.mainHttpPort
          << ",\"nodeHttpPort\":" << g_config.nodeHttpPort << "}";
    sendWs(c, hello.str());
    sendWs(c, worldJson());
    return;
  }
  if (path == "/") path = "/index.html";
  if (path.find("..") != std::string::npos) {
    sendRaw(c, httpResponse(404, "text/plain", "not found"));
    c.finished = true;
    return;
  }
  std::wstring file = g_config.webRoot;
  for (char ch : path) file.push_back(ch == '/' ? L'\\' : static_cast<wchar_t>(static_cast<unsigned char>(ch)));
  bool ok = false;
  const std::string body = readFile(file, ok);
  sendRaw(c, ok ? httpResponse(200, contentType(path), body) : httpResponse(404, "text/plain", "not found"));
  c.finished = true;
}

void processWs(UiClient& c) {
  for (;;) {
    if (c.rx.size() < 2) return;
    const uint8_t* p = reinterpret_cast<const uint8_t*>(c.rx.data());
    const uint8_t opcode = p[0] & 0x0f;
    const bool masked = (p[1] & 0x80) != 0;
    uint64_t length = p[1] & 0x7f;
    size_t offset = 2;
    if (length == 126) {
      if (c.rx.size() < 4) return;
      length = (p[2] << 8) | p[3];
      offset = 4;
    } else if (length == 127) {
      c.closed = true;
      return;
    }
    if (c.rx.size() < offset + (masked ? 4 : 0) + length) return;
    uint8_t mask[4] = {0, 0, 0, 0};
    if (masked) {
      memcpy(mask, p + offset, 4);
      offset += 4;
    }
    std::string payload = c.rx.substr(offset, static_cast<size_t>(length));
    c.rx.erase(0, offset + static_cast<size_t>(length));
    for (size_t i = 0; i < payload.size(); ++i) payload[i] = static_cast<char>(payload[i] ^ mask[i & 3]);
    if (opcode == 0x8) {
      c.closed = true;
      return;
    }
    if (opcode == 0x1) handleCommand(payload);
  }
}

}  // namespace

bool uiInit() {
  g_listener = socket(AF_INET, SOCK_STREAM, IPPROTO_TCP);
  BOOL reuse = TRUE;
  setsockopt(g_listener, SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<const char*>(&reuse), sizeof(reuse));
  sockaddr_in addr = {};
  addr.sin_family = AF_INET;
  addr.sin_addr.s_addr = htonl(INADDR_ANY);
  addr.sin_port = htons(g_config.uiPort);
  if (bind(g_listener, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) != 0 || listen(g_listener, 8) != 0) {
    closesocket(g_listener);
    g_listener = INVALID_SOCKET;
    return false;
  }
  u_long mode = 1;
  ioctlsocket(g_listener, FIONBIO, &mode);
  return true;
}

void uiService() {
  if (g_listener == INVALID_SOCKET) return;
  for (;;) {
    SOCKET s = accept(g_listener, nullptr, nullptr);
    if (s == INVALID_SOCKET) break;
    u_long mode = 1;
    ioctlsocket(s, FIONBIO, &mode);
    BOOL noDelay = TRUE;
    setsockopt(s, IPPROTO_TCP, TCP_NODELAY, reinterpret_cast<const char*>(&noDelay), sizeof(noDelay));
    UiClient c;
    c.socket = s;
    g_clients.push_back(c);
  }
  const ULONGLONG tick = GetTickCount64();
  char buffer[8192];
  for (UiClient& c : g_clients) {
    if (c.closed) continue;
    for (;;) {
      const int n = recv(c.socket, buffer, sizeof(buffer), 0);
      if (n > 0) {
        c.rx.append(buffer, static_cast<size_t>(n));
        continue;
      }
      if (n == 0 || WSAGetLastError() != WSAEWOULDBLOCK) c.closed = true;
      break;
    }
    if (c.closed) continue;
    if (!c.ws) {
      if (!c.finished) processHttp(c);
      if (c.finished) {
        sendRaw(c, "");
        if (c.tx.empty()) c.closed = true;
      }
      continue;
    }
    processWs(c);
    if (!c.tx.empty()) sendRaw(c, "");
    if (tick - c.lastStateTick >= 40 && c.tx.size() < 256 * 1024) {
      c.lastStateTick = tick;
      sendWs(c, stateJson(c));
    }
  }
  for (size_t i = 0; i < g_clients.size();) {
    if (g_clients[i].closed) {
      closesocket(g_clients[i].socket);
      g_clients.erase(g_clients.begin() + static_cast<long>(i));
    } else {
      ++i;
    }
  }
}

}  // namespace sil
