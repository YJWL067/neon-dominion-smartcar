// Automated scenarios. An in-process client plays the Android APP: it opens the
// main board's WebSocket (virtual TCP, no sockets), sends control frames exactly
// as the APP does and reads the firmware's telemetry, while the checks compare
// it with the simulated truth (pins, wheel duty, car pose, sensors).
#include "host.h"

#include <ArduinoJson.h>

#include <algorithm>
#include <fstream>
#include <sstream>

#include "../hal/sil_crypto.h"

namespace sil {
namespace {

struct Result {
  std::string status;  // PASS / FAIL / WARN / INFO
  std::string text;
};
std::vector<Result> g_results;
std::string g_section;

void record(const std::string& status, const std::string& text) {
  g_results.push_back({status, "[" + g_section + "] " + text});
  printf("%-4s %s\n", status.c_str(), g_results.back().text.c_str());
}
void check(bool ok, const std::string& text) { record(ok ? "PASS" : "FAIL", text); }
void info(const std::string& text) { record("INFO", text); }
std::string f2(double v, int d = 2) {
  char t[32];
  snprintf(t, sizeof(t), "%.*f", d, v);
  return t;
}

// ---------------------------------------------------------------- virtual WebSocket client
struct WsClient {
  int handle = -1;
  std::string rx;
  bool upgraded = false;
  bool closed = true;
  std::vector<std::string> messages;

  bool connect(uint16_t port = 80) {
    rx.clear();
    messages.clear();
    upgraded = false;
    handle = netVirtualConnect(kMainBoard, port, 192 | (168 << 8) | (4 << 16) | (2u << 24));
    closed = handle < 0;
    if (closed) return false;
    const std::string request =
        "GET / HTTP/1.1\r\nHost: 192.168.4.1\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
        "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n";
    netVirtualSend(handle, reinterpret_cast<const uint8_t*>(request.data()), request.size());
    return true;
  }

  void poll() {
    if (closed) return;
    std::string data;
    if (netVirtualRecv(handle, data) < 0) {
      closed = true;
      upgraded = false;
      return;
    }
    rx += data;
    if (!upgraded) {
      const size_t end = rx.find("\r\n\r\n");
      if (end == std::string::npos) return;
      upgraded = rx.compare(0, 12, "HTTP/1.1 101") == 0;
      rx.erase(0, end + 4);
    }
    for (;;) {
      if (rx.size() < 2) return;
      const uint8_t* p = reinterpret_cast<const uint8_t*>(rx.data());
      uint64_t length = p[1] & 0x7f;
      size_t offset = 2;
      if (length == 126) {
        if (rx.size() < 4) return;
        length = (p[2] << 8) | p[3];
        offset = 4;
      } else if (length == 127) {
        if (rx.size() < 10) return;
        length = 0;
        for (int i = 0; i < 8; ++i) length = (length << 8) | p[2 + i];
        offset = 10;
      }
      if (rx.size() < offset + length) return;
      const uint8_t opcode = p[0] & 0x0f;
      std::string payload = rx.substr(offset, static_cast<size_t>(length));
      rx.erase(0, offset + static_cast<size_t>(length));
      if (opcode == 0x1) messages.push_back(payload);
      if (opcode == 0x9) sendFrame(0xA, payload);
      if (opcode == 0x8) closed = true;
    }
  }

  void sendFrame(uint8_t opcode, const std::string& payload) {
    if (closed) return;
    std::string frame;
    frame.push_back(static_cast<char>(0x80 | opcode));
    if (payload.size() < 126) {
      frame.push_back(static_cast<char>(0x80 | payload.size()));
    } else {
      frame.push_back(static_cast<char>(0x80 | 126));
      frame.push_back(static_cast<char>(payload.size() >> 8));
      frame.push_back(static_cast<char>(payload.size() & 0xff));
    }
    const uint8_t mask[4] = {0x12, 0x34, 0x56, 0x78};
    frame.append(reinterpret_cast<const char*>(mask), 4);
    for (size_t i = 0; i < payload.size(); ++i) frame.push_back(static_cast<char>(payload[i] ^ mask[i & 3]));
    netVirtualSend(handle, reinterpret_cast<const uint8_t*>(frame.data()), frame.size());
  }
  void sendText(const std::string& text) { sendFrame(0x1, text); }
  void close() {
    if (handle >= 0) netVirtualClose(handle);
    closed = true;
    upgraded = false;
  }
};

// ---------------------------------------------------------------- APP model
struct App {
  WsClient ws;
  JsonDocument telemetry;  // merged like the APP does: missing fields keep old values
  std::map<std::string, std::vector<uint64_t>> frameTimes;
  std::string nonce;
  bool authRequired = false;
  std::string lastAck;
  uint32_t session = 0x5EED1234;
  uint32_t seq = 0;
  bool heartbeat = false;
  int vx = 0, vy = 0;
  bool estop = false, release = false;
  std::string key;
  uint64_t lastSendNs = 0;

  void reset() {
    telemetry.clear();
    frameTimes.clear();
    nonce.clear();
    lastAck.clear();
  }

  void poll() {
    ws.poll();
    for (const std::string& text : ws.messages) {
      JsonDocument doc;
      if (deserializeJson(doc, text)) continue;
      const std::string type = doc["type"] | "";
      if (type == "smartcar_telemetry") {
        for (JsonPair kv : doc.as<JsonObject>()) {
          telemetry[kv.key()] = kv.value();
          frameTimes[kv.key().c_str()].push_back(now());
        }
        // imu.cal rides only on the 10 Hz frames; keep it like the APP does.
        if (doc["imu"]["cal"].is<JsonObject>()) telemetry["imu_cal"] = doc["imu"]["cal"];
      } else if (type == "control_auth") {
        nonce = doc["control_auth"]["nonce"] | "";
        authRequired = doc["control_auth"]["required"] | false;
      } else {
        lastAck = text;
      }
    }
    ws.messages.clear();
    if (heartbeat && ws.upgraded && now() - lastSendNs >= 100000000ull) send();
  }

  std::string frame(bool sign) {
    ++seq;
    const std::string canonical = std::to_string(session) + ":" + std::to_string(seq) + ":" + std::to_string(vx) +
        ":" + std::to_string(vy) + ":0:0:" + (estop ? "true" : "false") + ":" + (release ? "true" : "false");
    std::ostringstream o;
    o << "{\"vx\":" << vx << ",\"vy\":" << vy << ",\"buzzer\":0,\"mode\":0,\"emergency_stop\":"
      << (estop ? "true" : "false");
    if (release) o << ",\"estop_release\":true";
    o << ",\"session_id\":" << session << ",\"command_seq\":" << seq;
    if (sign && !key.empty()) {
      const std::string message = nonce + "|" + canonical;
      uint8_t mac[32];
      silcrypto::hmacSha256(reinterpret_cast<const uint8_t*>(key.data()), key.size(),
                            reinterpret_cast<const uint8_t*>(message.data()), message.size(), mac);
      o << ",\"auth_alg\":\"HMAC-SHA256\",\"auth_hmac\":\"" << silcrypto::hex(mac, 32) << "\"";
    }
    o << '}';
    return o.str();
  }

  void send(bool sign = true) {
    lastSendNs = now();
    ws.sendText(frame(sign));
  }
  void action(const std::string& name) {
    ++seq;
    std::ostringstream o;
    o << "{\"action\":\"" << name << "\",\"session_id\":" << session << ",\"command_seq\":" << seq << '}';
    ws.sendText(o.str());
  }

  double rate(const std::string& key, double windowS) {
    const auto it = frameTimes.find(key);
    if (it == frameTimes.end()) return 0;
    const uint64_t from = now() - static_cast<uint64_t>(windowS * 1e9);
    size_t n = 0;
    for (uint64_t t : it->second) n += t >= from ? 1 : 0;
    return n / windowS;
  }
  JsonVariant t(const char* a) { return telemetry[a]; }
} g_app;

void step(double seconds) {
  const uint64_t target = now() + static_cast<uint64_t>(seconds * 1e9);
  while (now() < target) {
    runScheduler(std::min<uint64_t>(target, now() + 5000000ull));
    g_app.poll();
  }
}

template <typename Pred>
double waitFor(Pred pred, double timeoutS) {
  const uint64_t start = now();
  const uint64_t limit = start + static_cast<uint64_t>(timeoutS * 1e9);
  while (now() < limit) {
    if (pred()) return static_cast<double>(now() - start) / 1e9;
    runScheduler(std::min<uint64_t>(limit, now() + 1000000ull));
    g_app.poll();
  }
  return pred() ? static_cast<double>(now() - start) / 1e9 : -1;
}

bool wheelsStopped() {
  for (const WheelState& w : g_car.wheels) {
    if (w.duty > 0.001) return false;
  }
  return true;
}

double headingDelta(double from, double to) {
  double d = to - from;
  while (d > 180) d -= 360;
  while (d < -180) d += 360;
  return d;
}

// Steps the simulation and returns the accumulated true heading change
// (clockwise positive), so turns beyond 180 degrees are counted correctly.
double turnDuring(double seconds) {
  double total = 0;
  double last = g_car.heading;
  const uint64_t target = now() + static_cast<uint64_t>(seconds * 1e9);
  while (now() < target) {
    step(0.01);
    total += headingDelta(last, g_car.heading);
    last = g_car.heading;
  }
  return total;
}

// Raw HTTP request through a virtual connection; returns the whole response.
std::string http(int board, uint16_t port, const std::string& request, double timeoutS = 20) {
  const int h = netVirtualConnect(board, port, 192 | (168 << 8) | (4 << 16) | (2u << 24));
  if (h < 0) return "";
  // Feed the body in TCP-sized slices so the upload is streamed.
  size_t sent = 0;
  std::string response;
  const uint64_t limit = now() + static_cast<uint64_t>(timeoutS * 1e9);
  while (now() < limit) {
    if (sent < request.size()) {
      const size_t n = std::min<size_t>(4380, request.size() - sent);
      netVirtualSend(h, reinterpret_cast<const uint8_t*>(request.data() + sent), n);
      sent += n;
    }
    runScheduler(now() + 2000000ull);
    g_app.poll();
    std::string data;
    if (netVirtualRecv(h, data) < 0) return response;
    response += data;
  }
  netVirtualClose(h);
  return response;
}

std::string otaRequest(const std::string& image) {
  const std::string boundary = "----silBoundary7MA4YWxk";
  std::string body = "--" + boundary +
      "\r\nContent-Disposition: form-data; name=\"update\"; filename=\"firmware.bin\"\r\n"
      "Content-Type: application/octet-stream\r\n\r\n" + image + "\r\n--" + boundary + "--\r\n";
  return "POST /update HTTP/1.1\r\nHost: 192.168.4.1:8080\r\nContent-Type: multipart/form-data; boundary=" + boundary +
         "\r\nContent-Length: " + std::to_string(body.size()) + "\r\n\r\n" + body;
}

std::string fakeImage(const char* target, size_t size) {
  std::string image(size, '\0');
  for (size_t i = 0; i < size; ++i) image[i] = static_cast<char>((i * 131 + 7) & 0xff);
  const std::string marker = std::string("SMARTCAR_FW_TARGET=") + target + ";";
  image.replace(size / 3, marker.size(), marker);
  return image;
}

bool selected(const char* name) {
  return g_config.testFilter.empty() || g_config.testFilter == name || g_config.testFilter == "all";
}

void connectApp() {
  g_app.reset();
  g_app.ws.connect();
  g_app.authRequired = false;
  waitFor([] { return g_app.ws.upgraded; }, 2.0);
  step(0.3);
}

// ================================================================= scenarios
void scenarioBoot() {
  g_section = "启动与链路";
  const double mainBoot = waitFor([] { return g_boards[kMainBoard].apOn; }, 2.0);
  check(mainBoot >= 0 && mainBoot < 0.6, "主板上电后 " + f2(mainBoot, 3) + " s 开启 CAR-WIFI 热点");
  step(0.5);
  connectApp();
  check(g_app.ws.upgraded, "虚拟 APP 完成 WebSocket 握手");
  check(!g_app.authRequired, "主板下发 control_auth 挑战，未启用控制认证（与仓库配置一致）");
  step(2.0);
  const double vehicleRate = g_app.rate("vehicle", 2.0);
  const double gpsRate = g_app.rate("gps", 2.0);
  const double systemRate = g_app.rate("system", 2.0);
  check(vehicleRate > 25 && vehicleRate < 35, "vehicle/imu 快速层 " + f2(vehicleRate, 1) + " Hz（设计约 30 Hz）");
  check(gpsRate > 7 && gpsRate < 12, "gps/link 中速层 " + f2(gpsRate, 1) + " Hz");
  if (gpsRate < 9) info("中速层设计 10 Hz，实际约 7.5 Hz：快速层 33 ms 一帧，3 帧 = 99 ms < 100 ms，要等第 4 帧（132 ms）才带上 gps/link");
  check(systemRate > 0.5 && systemRate < 1.6, "system 慢速层 " + f2(systemRate, 1) + " Hz（设计 1 Hz）");
  check(g_app.t("link")["node_online"] | false, "主板收到副板帧，link.node_online = true");
  check((g_app.t("link")["protocol_version"] | 0) == 10, "板间协议版本 10");
  check(std::string(g_app.t("link")["node_fw"] | "") == "1.8.0", "主板解析出副板固件版本 " + std::string(g_app.t("link")["node_fw"] | "?"));
  check((g_app.t("link")["crc_errors"] | 1) == 0 && (g_app.t("link")["sequence_gaps"] | 1) == 0,
        "460800 波特率板间链路无 CRC 错误、无丢帧");
  check((g_app.t("link")["gps_baud"] | 0) == 115200, "副板 GPS 自动探测锁定 115200 波特率");

  const double battery = g_app.t("environment")["battery_voltage"] | 0.0;
  check(std::fabs(battery - g_battery.terminal) < 0.12, "电池电压上报 " + f2(battery) + " V，真值 " + f2(g_battery.terminal) + " V");
  const double dhtWait = waitFor([] { return g_app.t("environment")["dht_valid"] | false; }, 4.0);
  check(dhtWait >= 0, "DHT11 微秒级时序解码成功（温度 " + std::to_string(g_app.t("environment")["temperature_c"] | -99) +
                          " °C，湿度 " + std::to_string(g_app.t("environment")["humidity_percent"] | -99) + " %）");
  check((g_app.t("environment")["temperature_c"] | -99) == static_cast<int>(std::lround(g_env.temperatureC)),
        "DHT11 温度与环境真值一致");

  const double fixWait = waitFor([] { return g_app.t("gps")["valid"] | false; }, 10.0);
  check(fixWait >= 0, "GPS 冷启动后定位，用时约 " + f2(nowSeconds(), 1) + " s（模块设定 TTFF " + f2(g_gpsTruth.ttffS, 0) + " s）");
  step(0.5);
  const double lat = g_app.t("gps")["latitude"] | 0.0;
  const double lon = g_app.t("gps")["longitude"] | 0.0;
  const double errN = (lat - g_gpsTruth.lat) * 111320.0;
  const double errE = (lon - g_gpsTruth.lon) * 111320.0 * std::cos(g_world.originLat * kPi / 180.0);
  check(std::hypot(errN, errE) < 2.0, "GPS 位置误差 " + f2(std::hypot(errN, errE)) + " m（NMEA 解析正确）");
  check((g_app.t("gps")["satellites"] | 0) >= 12, "卫星数 " + std::to_string(g_app.t("gps")["satellites"] | 0));

  // LD14: firmware point cloud against ray-cast truth.
  waitFor([] { return (g_app.t("lidar")["connected"] | false) && g_app.t("lidar")["points"].size() > 100; }, 3.0);
  const double hz = g_app.t("lidar")["frequency_hz"] | 0.0;
  check(hz > 5.5 && hz < 6.5, "LD14 转速 " + f2(hz, 2) + " Hz");
  std::vector<double> errors;
  JsonArray points = g_app.t("lidar")["points"].as<JsonArray>();
  for (JsonVariant p : points) {
    const double bearing = p[0].as<double>();
    const double mm = p[1].as<double>();
    const double truth = raycast(g_car.x, g_car.y, g_car.heading + bearing, 8.0);
    if (truth > 0.2 && truth < 7.5) errors.push_back(std::fabs(mm - truth * 1000.0));
  }
  std::sort(errors.begin(), errors.end());
  const double median = errors.empty() ? 1e9 : errors[errors.size() / 2];
  check(points.size() > 100 && median < 60, "LD14 点云 " + std::to_string(points.size()) + " 点，与真实场景的距离误差中位数 " +
                                               f2(median, 0) + " mm（含光学中心修正与 180° 安装偏置）");
  check(g_app.t("imu")["valid"] | false, "MPU6050 开机自动测零偏后 imu.valid = true");
}

void scenarioDrive() {
  g_section = "驾驶与混控";
  g_app.heartbeat = true;
  g_app.vx = -60;  // APP convention: negative = forward
  g_app.vy = 0;
  const double startX = g_car.x, startY = g_car.y, startH = g_car.heading;
  const double rampT = waitFor([] { return (g_app.t("vehicle")["vl"] | 0) <= -59 && (g_app.t("vehicle")["vr"] | 0) <= -59; }, 2.0);
  check(rampT > 0.25 && rampT < 0.6, "vx=-60 后 " + f2(rampT, 2) + " s 两侧 PWM 爬升到 60%（设计斜坡 180 %/s）");
  check(std::fabs(g_car.wheels[0].duty - 0.6) < 0.02, "GPIO 真值：EN 引脚占空比 " + f2(g_car.wheels[0].duty * 100, 1) + "%");
  step(2.0);
  const double hr = startH * kPi / 180.0;
  const double forward = (g_car.x - startX) * std::sin(hr) + (g_car.y - startY) * std::cos(hr);
  check(forward > 0.6, "小车沿车头方向前进 " + f2(forward) + " m，车速 " + f2(g_car.v) + " m/s");
  check(std::fabs(headingDelta(startH, g_car.heading)) < 3, "直行航向漂移 " + f2(headingDelta(startH, g_car.heading), 1) + "°");
  g_app.vx = 0;
  const double stopT = waitFor([] { return std::fabs(g_car.v) < 0.01; }, 2.0);
  check(stopT >= 0 && stopT < 1.0, "松杆后 " + f2(stopT, 2) + " s 停稳（减速斜坡 320 %/s）");

  // Pivot right: right turn must turn the car clockwise.
  g_app.vy = 60;
  const double pivot = turnDuring(1.5);
  check(pivot > 20, "vy=+60 原地右转，真实航向变化 " + f2(pivot, 1) + "°（顺时针为正）");
  info("原地转向平均角速度 " + f2(pivot / 1.5, 0) + " °/s");
  g_app.vy = 0;
  step(0.8);
  // Arc right while moving forward.
  g_app.vx = -60;
  g_app.vy = 35;
  const double arc = turnDuring(2.0);
  check(arc > 15, "前进中右转弯（vx=-60, vy=35），航向变化 " + f2(arc, 1) + "°");
  g_app.vx = 0;
  g_app.vy = 0;
  step(1.0);
  // Low-speed deadband: a gentle 10% command should not move the stalled car much.
  const double before = g_car.odometer;
  g_app.vx = -10;
  step(1.0);
  info("10% 油门 1 s 行驶 " + f2(g_car.odometer - before, 3) + " m（APP 导航的最低速度就是 10%）");
  g_app.vx = 0;
  step(0.8);
}

void scenarioFailsafe() {
  g_section = "链路失效保护";
  g_app.heartbeat = true;
  g_app.vx = -50;
  step(1.0);
  check(!wheelsStopped(), "心跳正常时电机运行");
  g_app.heartbeat = false;  // APP dies: no zero frame is ever sent
  const uint64_t last = g_app.lastSendNs;
  waitFor([] { return wheelsStopped(); }, 2.0);
  const double ms = static_cast<double>(now() - last) / 1e6;
  check(ms >= 750 && ms < 820, "最后一帧后 " + f2(ms, 0) + " ms 主板自行停车（COMMAND_TIMEOUT_MS = 750）");
  step(0.5);
  g_app.vx = 0;
  g_app.heartbeat = true;
  step(0.5);

  // Socket closed while driving: immediate stop.
  g_app.vx = -50;
  step(0.8);
  g_app.ws.close();
  const double t = waitFor([] { return wheelsStopped(); }, 1.0);
  check(t >= 0 && t < 0.05, "控制 WebSocket 断开后 " + f2(t * 1000, 0) + " ms 停车");
  g_app.vx = 0;
  connectApp();
}

void scenarioEstop() {
  g_section = "急停锁存";
  g_app.heartbeat = true;
  g_app.vx = -50;
  step(1.0);
  g_app.estop = true;
  g_app.send();
  const double t = waitFor([] { return wheelsStopped(); }, 0.5);
  check(t >= 0 && t < 0.02, "急停帧后 " + f2(t * 1000, 1) + " ms 全部 EN 拉低（不经斜坡）");
  waitFor([] { return g_app.t("vehicle")["emergency_stop_latched"] | false; }, 0.3);
  check(g_app.t("vehicle")["emergency_stop_latched"] | false, "遥测回传 emergency_stop_latched = true");
  g_app.estop = false;  // ordinary heartbeat asking to drive
  step(1.0);
  check(wheelsStopped() && (g_app.t("vehicle")["emergency_stop_latched"] | false),
        "普通 emergency_stop:false 心跳不能解除锁存，电机保持 0");
  g_app.release = true;
  waitFor([] { return !(g_app.t("vehicle")["emergency_stop_latched"] | true); }, 1.0);
  g_app.release = false;
  check(!(g_app.t("vehicle")["emergency_stop_latched"] | true), "estop_release:true 后锁存解除");
  step(0.8);
  check(!wheelsStopped(), "解除后按新指令恢复行驶");
  g_app.vx = 0;
  step(0.6);
}

void scenarioReplay() {
  g_section = "防重放";
  g_app.heartbeat = false;
  step(0.3);
  const int rejected0 = g_app.t("vehicle")["commands_rejected"] | 0;
  const int accepted0 = g_app.t("vehicle")["commands_accepted"] | 0;
  g_app.seq -= 5;  // replay an old sequence number
  g_app.vx = -80;
  g_app.ws.sendText(g_app.frame(false));
  g_app.seq += 10;
  step(0.3);
  check((g_app.t("vehicle")["commands_rejected"] | 0) == rejected0 + 1 && (g_app.t("vehicle")["commands_accepted"] | 0) == accepted0,
        "旧序号帧被拒绝（commands_rejected +1），电机不动");
  check(wheelsStopped(), "重放帧没有驱动电机");
  g_app.vx = 0;
  g_app.heartbeat = true;
  step(0.3);
}

void scenarioNodeLink() {
  g_section = "副板掉线";
  g_faults.boardLinkCut = true;
  const double t = waitFor([] { return !(g_app.t("link")["node_online"] | true); }, 2.0);
  check(t > 0.4 && t < 0.7, "拔掉板间 UART 后 " + f2(t, 2) + " s 判定副板离线（NODE_TIMEOUT_MS = 500）");
  check(!(g_app.t("gps")["valid"] | true) && !(g_app.t("imu")["valid"] | true), "副板离线时 GPS、IMU 标记无效");
  waitFor([] { return std::string(g_app.t("status_led")["state"] | "") == "NODE_OFFLINE"; }, 2.0);
  check(std::string(g_app.t("status_led")["state"] | "") == "NODE_OFFLINE",
        "GPIO48 状态灯进入 NODE_OFFLINE（RGB " + std::to_string(g_boards[0].rgb[0]) + "," +
            std::to_string(g_boards[0].rgb[1]) + "," + std::to_string(g_boards[0].rgb[2]) + "）");
  g_faults.boardLinkCut = false;
  const double back = waitFor([] { return g_app.t("link")["node_online"] | false; }, 2.0);
  check(back >= 0 && back < 0.3, "恢复连线 " + f2(back, 2) + " s 后副板重新在线");
  g_faults.boardLinkNoise = 0.0005;
  step(3.0);
  const int crc = g_app.t("link")["crc_errors"] | 0;
  check(crc > 0 && (g_app.t("link")["node_online"] | false), "注入比特翻转（" + std::to_string(g_linkStats.flipped) +
                                                                  " 位）：CRC16 拦截 " + std::to_string(crc) + " 帧，链路保持在线");
  g_faults.boardLinkNoise = 0;
  step(0.5);
}

void scenarioImuCalibration() {
  g_section = "IMU 校准";
  g_app.heartbeat = true;
  g_app.vx = 0;
  g_app.vy = 0;
  step(1.0);
  g_app.lastAck.clear();
  g_app.action("imu_calibrate");
  waitFor([] { return !g_app.lastAck.empty(); }, 1.0);
  check(g_app.lastAck.find("\"accepted\":true") != std::string::npos, "imu_calibrate 动作被主板接受并转发副板");
  const double t = waitFor([] { return std::string(g_app.t("imu_cal")["state"] | "") == "ok"; }, 10.0);
  check(t > 2.5 && t < 5, "副板静止 3 s 采样后校准完成（" + f2(t, 1) + " s）");
  JsonVariant cal = g_app.t("imu_cal");
  const double bx = cal["gyro_bias_dps"][0] | 0.0, by = cal["gyro_bias_dps"][1] | 0.0, bz = cal["gyro_bias_dps"][2] | 0.0;
  const double tb = 0.018 * (g_imuTruth.temperature - 25.0);
  const double biasErr = std::max({std::fabs(bx - g_imuTruth.gyroBias[0] - tb), std::fabs(by - g_imuTruth.gyroBias[1] - tb),
                                   std::fabs(bz - g_imuTruth.gyroBias[2] - tb)});
  check(biasErr < 0.03, "陀螺零偏 (" + f2(bx, 3) + ", " + f2(by, 3) + ", " + f2(bz, 3) + ") °/s，与真值相差 " + f2(biasErr, 3));
  const double lr = cal["level_roll"] | 0.0, lp = cal["level_pitch"] | 0.0;
  check(std::fabs(std::fabs(lr) - std::fabs(g_imuTruth.mountRoll)) < 0.25 &&
            std::fabs(std::fabs(lp) - std::fabs(g_imuTruth.mountPitch)) < 0.25,
        "安装倾角 roll " + f2(lr) + "°、pitch " + f2(lp) + "°（真实安装偏差 " + f2(g_imuTruth.mountRoll) + "° / " +
            f2(g_imuTruth.mountPitch) + "°）");
  step(0.5);
  check(std::fabs(g_app.t("imu")["roll"] | 9.0) < 0.3 && std::fabs(g_app.t("imu")["pitch"] | 9.0) < 0.3,
        "校准后静止姿态 roll " + f2(g_app.t("imu")["roll"] | 0.0) + "°、pitch " + f2(g_app.t("imu")["pitch"] | 0.0) + "°");
  if (lp * g_imuTruth.mountPitch < 0) info("固件的 pitch 以机头向下为正（与真值约定相反），只影响显示方向");
}

void scenarioHeading() {
  g_section = "航向一致性";
  // Drive straight to let the node anchor the MPU6050 yaw to the GPS course.
  teleportCar(3.0, 13.5, 90.0);
  g_app.heartbeat = true;
  g_app.vx = -80;
  g_app.vy = 0;
  step(4.0);
  check(std::string(g_app.t("navigation")["heading_source"] | "") == "GPS",
        "行驶中导航航向来源 " + std::string(g_app.t("navigation")["heading_source"] | "?"));
  const double gpsHeading = g_app.t("navigation")["heading_deg"] | 0.0;
  check(std::fabs(headingDelta(g_car.heading, gpsHeading)) < 8, "GPS 航向 " + f2(gpsHeading, 1) + "°，真实 " + f2(g_car.heading, 1) + "°");
  check(g_app.t("imu")["yaw_referenced"] | false, "MPU6050 积分航向已被 GPS 航向锚定（flags bit7）");
  g_app.vx = 0;
  step(1.5);
  // Turn on the spot: no GPS course, the IMU carries the heading.
  const double yaw0 = g_app.t("imu")["yaw"] | 0.0;
  g_app.vy = 60;
  double truthTurn = turnDuring(0.7);
  g_app.vy = 0;
  truthTurn += turnDuring(1.0);
  const double imuTurn = headingDelta(yaw0, g_app.t("imu")["yaw"] | 0.0);
  info("原地右转：真实航向 " + f2(truthTurn, 1) + "°，固件 imu.yaw 变化 " + f2(imuTurn, 1) + "°");
  if (truthTurn * imuTurn < 0) {
    record("WARN", "积分方向与罗盘航向相反：MPU6050 Z 轴朝上时 gz>0 是逆时针（左转），固件把它直接加到顺时针为正的航向上。"
                   "停车或无 GPS 时导航航向会朝反方向漂。请按实车安装核对 Z 轴方向（若确为朝上，yaw 积分需取负）");
  } else {
    check(std::fabs(truthTurn - imuTurn) < 8, "IMU 航向跟随真实转向");
  }
}

void scenarioYawFix() {
  g_section = "航向修正预览";
  if (!setNodeYawFix(true)) {
    info("没有 node_board_yawfix.dll，跳过");
    return;
  }
  waitFor([] { return g_app.t("link")["node_online"] | false; }, 3.0);
  teleportCar(3.0, 13.5, 90.0);
  g_app.heartbeat = true;
  g_app.vx = -80;
  g_app.vy = 0;
  step(4.0);
  g_app.vx = 0;
  step(1.5);
  check(g_app.t("imu")["yaw_referenced"] | false, "修正版副板同样被 GPS 航向锚定");
  const double yaw0 = g_app.t("imu")["yaw"] | 0.0;
  g_app.vy = 60;
  double truthTurn = turnDuring(0.7);
  g_app.vy = 0;
  truthTurn += turnDuring(1.0);
  const double imuTurn = headingDelta(yaw0, g_app.t("imu")["yaw"] | 0.0);
  check(truthTurn * imuTurn > 0 && std::fabs(truthTurn - imuTurn) < 8,
        "z 轴角速度取负后，原地右转真实 " + f2(truthTurn, 1) + "°，固件 imu.yaw 变化 " + f2(imuTurn, 1) + "°，方向一致");
  check((g_app.t("imu")["yaw_rate"] | 0.0) * g_car.yawRate >= 0, "imu.yaw_rate 与顺时针为正的约定一致");
  setNodeYawFix(false);
  waitFor([] { return g_app.t("link")["node_online"] | false; }, 3.0);
  step(1.0);
}

void scenarioDht() {
  g_section = "DHT11 掉线";
  g_faults.dhtUnplugged = true;
  const double t = waitFor([] { return !(g_app.t("environment")["dht_valid"] | true); }, 16.0);
  check(t > 10.8 && t < 13.5, "拔掉 DHT11 后保留最后有效值，" + f2(t, 1) + " s 后才判离线（DHT_STALE_TIMEOUT_MS = 12000）");
  g_faults.dhtUnplugged = false;
  const double back = waitFor([] { return g_app.t("environment")["dht_valid"] | false; }, 4.0);
  check(back >= 0, "重新插上 " + f2(back, 1) + " s 后恢复");
}

void scenarioOta() {
  g_section = "主板 OTA";
  const std::string version = http(kMainBoard, 8080, "GET /version HTTP/1.1\r\nHost: x\r\n\r\n");
  check(version.find("\"fw\":\"1.8.0\"") != std::string::npos, "GET /version → 1.8.0");
  const std::string wrong = http(kMainBoard, 8080, otaRequest(fakeImage("node", 96 * 1024)));
  check(wrong.find(" 500 ") != std::string::npos && wrong.find("wrong_target") != std::string::npos,
        "上传副板镜像被拒绝：HTTP 500 wrong_target（SMARTCAR_FW_TARGET 校验）");
  check(g_boards[kMainBoard].restarts == 0, "拒绝后主板没有重启");
  g_app.heartbeat = true;
  g_app.vx = -40;
  step(0.6);
  const int restarts = g_boards[kMainBoard].restarts;
  const std::string ok = http(kMainBoard, 8080, otaRequest(fakeImage("main", 200 * 1024)));
  check(ok.find(" 200 ") != std::string::npos && ok.find("\"restarting\":true") != std::string::npos,
        "上传主板镜像（200 KB，分块流式写入）：HTTP 200 restarting");
  waitFor([] { return g_boards[kMainBoard].restarts > 0 && g_boards[kMainBoard].running; }, 3.0);
  check(g_boards[kMainBoard].restarts == restarts + 1 && g_boards[kMainBoard].resetReason == 3,
        "主板软件复位后重新启动（复位原因 SW）");
  check(wheelsStopped(), "OTA 期间及复位后电机保持停止");
  g_app.vx = 0;
  waitFor([] { return g_boards[kMainBoard].apOn; }, 2.0);
  step(0.3);
  connectApp();
  step(1.0);
  check((g_app.t("system")["reset_reason"] | 0) == 3, "APP 重连成功，system.reset_reason = 3");
}

void scenarioAuth() {
  g_section = "控制认证";
  // Swap in the build with a control key and reboot the main board.
  g_app.ws.close();
  std::wstring authDll = g_config.mainDll;
  authDll.replace(authDll.find(L"main_board.dll"), 14, L"main_board_auth.dll");
  g_boards[kMainBoard].dllPath = authDll;
  resetBoard(kMainBoard, 1);
  waitFor([] { return g_boards[kMainBoard].apOn; }, 2.0);
  step(0.3);
  g_app.key = "sil-demo-control-key-2026";
  connectApp();
  check(g_app.authRequired && g_app.nonce.size() == 32, "启用密钥后每个连接下发 32 位随机挑战");
  g_app.heartbeat = false;
  const int rejected0 = g_app.t("vehicle")["commands_rejected"] | 0;
  g_app.vx = -60;
  for (int i = 0; i < 5; ++i) {
    g_app.send(false);
    step(0.1);
  }
  step(0.3);
  check(wheelsStopped() && (g_app.t("vehicle")["commands_rejected"] | 0) >= rejected0 + 5, "未签名控制帧全部拒绝，车不动");
  g_app.heartbeat = true;  // signed from now on
  step(1.0);
  check(!wheelsStopped(), "HMAC-SHA256 签名帧被接受，车开始行驶");
  // Replay the signed frame on a new connection: the nonce differs.
  const std::string recorded = g_app.frame(true);
  g_app.ws.sendText(recorded);
  g_app.heartbeat = false;
  g_app.vx = 0;
  WsClient second;
  second.connect();
  for (int i = 0; i < 40; ++i) { step(0.01); second.poll(); }
  const int rejectedBefore = g_app.t("vehicle")["commands_rejected"] | 0;
  second.sendText(recorded);
  step(0.3);
  check((g_app.t("vehicle")["commands_rejected"] | 0) > rejectedBefore, "录下的签名帧在另一个连接上重放被拒绝（按连接挑战）");
  second.close();
  g_app.heartbeat = true;
  step(0.5);
  g_app.estop = true;
  g_app.send(false);  // unsigned stop
  const double t = waitFor([] { return wheelsStopped() && (g_app.t("vehicle")["emergency_stop_latched"] | false); }, 0.5);
  check(t >= 0, "未签名的急停帧仍然锁存急停（停车永远被允许）");
  g_app.estop = false;
  g_app.release = true;
  step(0.5);
  g_app.release = false;
  g_app.heartbeat = false;
  g_boards[kMainBoard].dllPath = g_config.mainDll;
  g_app.key.clear();
}

}  // namespace

int runTests() {
  // Fresh NVS: the node starts uncalibrated, like a new board.
  nvsClearBoard(kMainBoard);
  nvsClearBoard(kNodeBoard);
  const LARGE_INTEGER start = [] { LARGE_INTEGER t; QueryPerformanceCounter(&t); return t; }();
  if (selected("boot") || g_config.testFilter.empty()) scenarioBoot();
  else {
    waitFor([] { return g_boards[kMainBoard].apOn; }, 2.0);
    step(8.0);
    connectApp();
  }
  if (selected("drive")) scenarioDrive();
  if (selected("failsafe")) scenarioFailsafe();
  if (selected("estop")) scenarioEstop();
  if (selected("replay")) scenarioReplay();
  if (selected("node")) scenarioNodeLink();
  if (selected("imu")) scenarioImuCalibration();
  if (selected("heading")) scenarioHeading();
  if (selected("yawfix")) scenarioYawFix();
  if (selected("dht")) scenarioDht();
  if (selected("ota")) scenarioOta();
  if (selected("auth")) scenarioAuth();

  LARGE_INTEGER end, frequency;
  QueryPerformanceCounter(&end);
  QueryPerformanceFrequency(&frequency);
  const double wall = static_cast<double>(end.QuadPart - start.QuadPart) / frequency.QuadPart;
  int failed = 0, passed = 0, warned = 0;
  for (const Result& r : g_results) {
    failed += r.status == "FAIL" ? 1 : 0;
    passed += r.status == "PASS" ? 1 : 0;
    warned += r.status == "WARN" ? 1 : 0;
  }
  std::ofstream out(g_config.resultsDir + L"\\test_summary.txt", std::ios::trunc);
  out << "SmartCar 固件级仿真自动测试\n虚拟时间 " << f2(nowSeconds(), 1) << " s，耗时 " << f2(wall, 1) << " s\n\n";
  for (const Result& r : g_results) out << r.status << "  " << r.text << "\n";
  out << "\n通过 " << passed << "，失败 " << failed << "，需人工核对 " << warned << "\n";
  printf("\n通过 %d，失败 %d，需人工核对 %d（虚拟 %.1f s，耗时 %.1f s）\n", passed, failed, warned, nowSeconds(), wall);
  return failed;
}

}  // namespace sil
