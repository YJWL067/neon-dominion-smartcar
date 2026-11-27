// The car around the two boards: wiring, sensors at the byte/register level,
// motors, battery and a 2D world with a skid-steer vehicle.
//
// Hardware model (see 完整接线文档.md and config.h):
//   main GPIO4/5/8   FRONT_IN1/IN2/ENA   GPIO6/7/9    FRONT_IN3/IN4/ENB
//   main GPIO10/11/14 REAR_IN1/IN2/ENA   GPIO12/13/21 REAR_IN3/IN4/ENB
//   main GPIO1 buzzer, GPIO2 DHT11 (open drain), GPIO3 battery divider 30k/7.5k
//   main GPIO16 TX -> node GPIO16 RX,  node GPIO15 TX -> main GPIO15 RX (460800)
//   node GPIO18 RX <- GPS TX, node GPIO4 RX <- LD14 TX, node I2C MPU6050 @0x68
// The APP convention (vx < 0 forward, vy > 0 right turn) fixes how the motors
// face the chassis: an L298N channel's IN2/IN4 high drives the car forward and
// the channels labelled "left" in config.h turn the car's right-hand wheels.
#include "host.h"

#include <algorithm>
#include <sstream>

namespace sil {

World g_world;
CarState g_car;
BatteryState g_battery;
Environment g_env;
Faults g_faults;
GpsTruth g_gpsTruth;
ImuTruth g_imuTruth;
UartLinkStats g_linkStats;

namespace {

// ---------------------------------------------------------------- vehicle parameters
struct VehicleParams {
  double mass = 2.0;           // kg (two ESP32 boards, LD14, 3S pack, 4 gear motors)
  double inertia = 0.022;      // kg m^2 about the vertical axis
  double track = 0.17;         // m, left-right wheel distance
  double wheelRadius = 0.0325; // m
  double stallTorque = 0.60;   // N m per wheel at 12 V (after the gearbox)
  double noLoadOmega = 25.0;   // rad/s at 12 V (~240 rpm)
  double motorR = 7.0;         // ohm
  double gearFriction = 0.025; // N m per wheel, Coulomb: starts rolling at ~6% PWM (the APP navigates down to 10%)
  double rolling = 0.03;       // rolling resistance coefficient
  double viscous = 0.6;        // N per m/s
  double yawStatic = 2.9;      // N m, tyre scrub: a pivot starts near 60% PWM, matching PIVOT_MIN_OUTPUT_PERCENT = 65 in config.h
  double yawKinetic = 2.6;
  double yawViscous = 1.0;     // N m per rad/s: ~27 deg/s at 65% pivot PWM, ~76 deg/s at full
  double driverDrop = 2.0;     // V lost in the L298N bridge
  double radius = 0.16;        // m, collision footprint
} P;

struct Channel {
  int inA, inB, en;
  bool rightSide;   // which chassis side this channel drives
  int wheelIndex;   // index in g_car.wheels (FL, FR, RL, RR of the real chassis)
};
// config.h labels -> chassis (car's real front is the end the APP drives towards).
const Channel kChannels[4] = {
    {4, 5, 8, true, 3},     // FRONT_IN1/IN2/ENA  -> rear-right wheel
    {6, 7, 9, false, 2},    // FRONT_IN3/IN4/ENB  -> rear-left wheel
    {10, 11, 14, true, 1},  // REAR_IN1/IN2/ENA   -> front-right wheel
    {12, 13, 21, false, 0}, // REAR_IN3/IN4/ENB   -> front-left wheel
};
constexpr int kPinBuzzer = 1;
constexpr int kPinDht = 2;
constexpr int kPinBattery = 3;

uint64_t g_deviceNs = 0;
uint64_t g_physicsNs = 0;
double g_omega = 0;  // rad/s, counter-clockwise (math convention)
double g_prevRoll = 0, g_prevPitch = 0;
double g_rollRate = 0, g_pitchRate = 0;  // deg/s
double g_vibration = 0;
double g_filteredCurrent = 0;

// ---------------------------------------------------------------- UART wiring
struct ExternalTx {
  std::deque<UartByte> queue;
  uint64_t lastCompleteNs = 0;
  uint32_t baud = 115200;
};
std::deque<UartByte> g_boardTx[2][3];
ExternalTx g_gpsTx, g_lidarTx;

uint64_t byteNs(uint32_t baud) { return baud ? 10ull * 1000000000ull / baud : 1000000ull; }

void deliver(int board, int pin, uint8_t value, uint64_t arriveNs, uint32_t senderBaud, bool boardLink) {
  if (board < 0 || !g_boards[board].powered || !g_boards[board].running) return;
  for (UartPort& port : g_boards[board].uart) {
    if (!port.open || port.rxPin != pin) continue;
    uint8_t byte = value;
    const double mismatch = std::fabs(static_cast<double>(port.baud) - senderBaud) / std::max<uint32_t>(senderBaud, 1);
    if (mismatch > 0.03) {
      // Wrong baud: framing errors and garbage, exactly what makes the node's
      // GPS auto-baud probe move on.
      if (uniform(0, 1) < 0.35) return;
      byte = static_cast<uint8_t>(rng()());
    }
    if (boardLink && g_faults.boardLinkNoise > 0 && uniform(0, 1) < g_faults.boardLinkNoise) {
      byte ^= static_cast<uint8_t>(1u << (rng()() % 8));
      g_linkStats.flipped++;
    }
    if (port.rx.size() >= port.rxCapacity + 128) {
      port.overflow++;
      return;
    }
    port.rx.push_back({byte, arriveNs});
    port.bytesIn++;
  }
}

// Board TX pin -> (board, rx pin) on the other end of the wire.
void route(int board, int txPin, uint8_t value, uint64_t arriveNs, uint32_t baud) {
  if (board == kMainBoard && txPin == 16) {
    if (g_faults.boardLinkCut) return;
    g_linkStats.mainToNode++;
    deliver(kNodeBoard, 16, value, arriveNs, baud, true);
  } else if (board == kNodeBoard && txPin == 15) {
    if (g_faults.boardLinkCut) return;
    g_linkStats.nodeToMain++;
    deliver(kMainBoard, 15, value, arriveNs, baud, true);
  }
  // node GPIO17 -> GPS RX: the module ignores configuration traffic here.
}

void externalEnqueue(ExternalTx& tx, const uint8_t* data, size_t length, uint64_t atNs) {
  uint64_t t = std::max(tx.lastCompleteNs, atNs);
  const uint64_t step = byteNs(tx.baud);
  for (size_t i = 0; i < length; ++i) {
    t += step;
    tx.queue.push_back({data[i], t});
  }
  tx.lastCompleteNs = t;
}

void pumpExternal(ExternalTx& tx, int pin, uint64_t ns, uint64_t& counter) {
  while (!tx.queue.empty() && tx.queue.front().arriveNs <= ns) {
    deliver(kNodeBoard, pin, tx.queue.front().value, tx.queue.front().arriveNs, tx.baud, false);
    tx.queue.pop_front();
    counter++;
  }
}

// ---------------------------------------------------------------- GPS module (DX-GP21-A, NMEA)
struct GpsModule {
  bool powered = false;
  uint64_t poweredAtNs = 0;
  uint64_t nextEpochNs = 0;
  uint64_t lastTxtNs = 0;
  uint64_t reacquireAtNs = 0;
  bool hadFix = false;
  double errE = 0, errN = 0;
  double course = 0;
  int satellites = 0;
} g_gps;

std::string nmeaChecksum(const std::string& body) {
  uint8_t sum = 0;
  for (char c : body) sum ^= static_cast<uint8_t>(c);
  char text[8];
  snprintf(text, sizeof(text), "*%02X\r\n", sum);
  return "$" + body + text;
}

std::string nmeaCoord(double value, bool latitude) {
  const double absolute = std::fabs(value);
  const int degrees = static_cast<int>(absolute);
  const double minutes = (absolute - degrees) * 60.0;
  char text[32];
  if (latitude) snprintf(text, sizeof(text), "%02d%08.5f,%c", degrees, minutes, value >= 0 ? 'N' : 'S');
  else snprintf(text, sizeof(text), "%03d%08.5f,%c", degrees, minutes, value >= 0 ? 'E' : 'W');
  return text;
}

void gpsEpoch(uint64_t ns) {
  const bool sky = !g_faults.gpsBlocked && !g_faults.gpsAntennaOpen;
  const double sincePower = static_cast<double>(ns - g_gps.poweredAtNs) / 1e9;
  if (!sky) {
    g_gps.hadFix = false;
    g_gps.reacquireAtNs = 0;
  } else if (!g_gps.hadFix && g_gps.reacquireAtNs == 0) {
    // Cold start on power-up, hot start (~2 s) after losing the sky.
    const double wait = sincePower < g_gpsTruth.ttffS ? g_gpsTruth.ttffS - sincePower : 2.0;
    g_gps.reacquireAtNs = ns + static_cast<uint64_t>(wait * 1e9);
  }
  if (sky && !g_gps.hadFix && g_gps.reacquireAtNs != 0 && ns >= g_gps.reacquireAtNs) {
    g_gps.hadFix = true;
    g_gps.satellites = std::max(g_gps.satellites, 11);  // a 3D fix needs a decent constellation
  }
  const bool fix = g_gps.hadFix;
  const int targetSats = fix ? 16 : (sky ? std::min(6, static_cast<int>(sincePower)) : 1);
  if (g_gps.satellites < targetSats && uniform(0, 1) < 0.2) g_gps.satellites++;
  if (g_gps.satellites > targetSats && uniform(0, 1) < 0.3) g_gps.satellites--;
  if (fix && uniform(0, 1) < 0.02) g_gps.satellites = std::max(13, std::min(20, g_gps.satellites + static_cast<int>(rng()() % 3) - 1));

  // Correlated position error (~0.5 m), a little worse right after acquisition.
  g_gps.errE = 0.96 * g_gps.errE + gaussian(0.13);
  g_gps.errN = 0.96 * g_gps.errN + gaussian(0.13);
  const double east = g_car.x + g_gps.errE;
  const double north = g_car.y + g_gps.errN;
  const double lat = g_world.originLat + north / 111320.0;
  const double lon = g_world.originLon + east / (111320.0 * std::cos(g_world.originLat * kPi / 180.0));
  const double alt = g_world.originAlt + gaussian(0.4);
  const double speed = std::max(0.0, std::fabs(g_car.v) + gaussian(0.03));
  double trackDeg = g_car.v >= 0 ? g_car.heading : g_car.heading + 180.0;
  if (std::fabs(g_car.v) < 0.3) {
    g_gps.course += gaussian(8.0);  // course is noise while standing still
  } else {
    g_gps.course = trackDeg + gaussian(1.5);
  }
  while (g_gps.course < 0) g_gps.course += 360;
  while (g_gps.course >= 360) g_gps.course -= 360;
  const double hdop = fix ? 0.78 + 0.1 * std::fabs(gaussian(1)) : 99.99;

  g_gpsTruth.fix = fix;
  g_gpsTruth.satellites = g_gps.satellites;
  g_gpsTruth.hdop = fix ? hdop : 0;
  g_gpsTruth.lat = g_world.originLat + g_car.y / 111320.0;
  g_gpsTruth.lon = g_world.originLon + g_car.x / (111320.0 * std::cos(g_world.originLat * kPi / 180.0));
  g_gpsTruth.errorM = std::hypot(g_gps.errE, g_gps.errN);

  const double clockS = 4 * 3600 + 30 * 60 + static_cast<double>(ns) / 1e9;  // 04:30 UTC = 12:30 Beijing
  const int hh = static_cast<int>(clockS / 3600) % 24;
  const int mm = static_cast<int>(clockS / 60) % 60;
  const double ss = std::fmod(clockS, 60.0);
  char utc[16];
  snprintf(utc, sizeof(utc), "%02d%02d%05.2f", hh, mm, ss);
  char buf[160];
  std::string out;
  if (fix) {
    snprintf(buf, sizeof(buf), "GNRMC,%s,A,%s,%s,%.3f,%.2f,271126,,,A,V", utc, nmeaCoord(lat, true).c_str(),
             nmeaCoord(lon, false).c_str(), speed / 0.514444, g_gps.course);
    out += nmeaChecksum(buf);
    snprintf(buf, sizeof(buf), "GNGGA,%s,%s,%s,1,%02d,%.2f,%.1f,M,-3.2,M,,", utc, nmeaCoord(lat, true).c_str(),
             nmeaCoord(lon, false).c_str(), g_gps.satellites, hdop, alt);
    out += nmeaChecksum(buf);
    snprintf(buf, sizeof(buf), "GNVTG,%.2f,T,,M,%.3f,N,%.3f,K,A", g_gps.course, speed / 0.514444, speed * 3.6);
    out += nmeaChecksum(buf);
  } else {
    snprintf(buf, sizeof(buf), "GNRMC,%s,V,,,,,,,271126,,,N,V", utc);
    out += nmeaChecksum(buf);
    snprintf(buf, sizeof(buf), "GNGGA,%s,,,,,0,%02d,99.99,,,,,,", utc, g_gps.satellites);
    out += nmeaChecksum(buf);
    out += nmeaChecksum("GNVTG,,,,,,,,,N");
  }
  if (ns - g_gps.lastTxtNs >= 1000000000ull) {
    g_gps.lastTxtNs = ns;
    out += nmeaChecksum(g_faults.gpsAntennaOpen ? "GPTXT,01,01,01,ANTENNA OPEN" : "GPTXT,01,01,01,ANTENNA OK");
  }
  g_gpsTx.baud = g_gpsTruth.moduleBaud;
  externalEnqueue(g_gpsTx, reinterpret_cast<const uint8_t*>(out.data()), out.size(), ns);
}

// ---------------------------------------------------------------- LD14
struct Ld14 {
  bool powered = false;
  uint64_t poweredAtNs = 0;
  uint64_t nextPacketNs = 0;
  double deviceAngle = 0;  // deg
} g_ld14;

uint8_t ld14Crc(const uint8_t* data, size_t length) {
  uint8_t crc = 0;
  while (length--) {
    crc ^= *data++;
    for (int bit = 0; bit < 8; ++bit) crc = (crc & 0x80) ? static_cast<uint8_t>((crc << 1) ^ 0x4D) : static_cast<uint8_t>(crc << 1);
  }
  return crc;
}

double ld14Correction(double distanceMm) {
  const double x = distanceMm + 5.9;
  const double y = distanceMm * 0.11923 - 20.14;
  return std::atan2(y, x) * 180.0 / kPi;
}

void ld14Packet(uint64_t ns) {
  const double spin = static_cast<double>(ns - g_ld14.poweredAtNs) / 1e9;
  if (spin < 0.4) return;  // motor not turning yet
  double speedDps = spin < 1.6 ? 2160.0 * (spin - 0.4) / 1.2 : 2160.0 + gaussian(12.0);
  if (speedDps < 400.0) return;  // the LD14 only starts streaming once the head spins
  speedDps = std::max(0.0, speedDps);
  const double period = 12.0 / 2300.0;
  const double span = speedDps * period;
  const double start = g_ld14.deviceAngle;
  uint8_t packet[47];
  packet[0] = 0x54;
  packet[1] = 0x2C;
  const uint16_t speed = static_cast<uint16_t>(std::lround(speedDps));
  packet[2] = speed & 0xff;
  packet[3] = speed >> 8;
  const uint16_t startCdeg = static_cast<uint16_t>(std::lround(std::fmod(start, 360.0) * 100.0)) % 36000;
  packet[4] = startCdeg & 0xff;
  packet[5] = startCdeg >> 8;
  for (int i = 0; i < 12; ++i) {
    const double device = start + span * i / 11.0 * (11.0 / 12.0);
    // Physical forward model of the sensor: the firmware turns the reported
    // device angle into a bearing with the 180 deg mount offset and the
    // LDROBOT optical-centre correction; pick the ray that makes that exact.
    double distance = 2000.0;
    double incidence = 1.0;
    for (int iter = 0; iter < 2; ++iter) {
      const double bearing = device + 180.0 - ld14Correction(distance);
      const double hit = raycast(g_car.x, g_car.y, g_car.heading + bearing, 8.5, &incidence);
      distance = hit > 0 ? hit * 1000.0 : 0.0;
      if (distance == 0) break;
    }
    uint16_t mm = 0;
    uint8_t confidence = 0;
    if (distance > 0 && distance <= 8000.0) {
      mm = static_cast<uint16_t>(std::lround(std::max(0.0, distance + gaussian(6.0 + distance * 0.004))));
      double conf = 232.0 - distance / 45.0 - (1.0 - incidence) * 120.0 + gaussian(6.0);
      if (g_faults.lidarDirty) conf = uniform(6, 40);
      confidence = static_cast<uint8_t>(std::max(0.0, std::min(255.0, conf)));
    }
    if (uniform(0, 1) < 0.002) {  // sparkle the firmware must filter
      mm = static_cast<uint16_t>(uniform(200, 6000));
      confidence = static_cast<uint8_t>(uniform(20, 70));
    }
    packet[6 + i * 3] = mm & 0xff;
    packet[7 + i * 3] = mm >> 8;
    packet[8 + i * 3] = confidence;
  }
  const uint16_t endCdeg = static_cast<uint16_t>(std::lround(std::fmod(start + span * 11.0 / 12.0, 360.0) * 100.0)) % 36000;
  packet[42] = endCdeg & 0xff;
  packet[43] = endCdeg >> 8;
  const uint16_t stamp = static_cast<uint16_t>((ns / 1000000ull) % 30000ull);
  packet[44] = stamp & 0xff;
  packet[45] = stamp >> 8;
  packet[46] = ld14Crc(packet, 46);
  g_ld14.deviceAngle = std::fmod(start + span, 360.0);
  externalEnqueue(g_lidarTx, packet, sizeof(packet), ns);
}

// ---------------------------------------------------------------- MPU6050
struct Mpu6050 {
  uint8_t regs[128] = {};
  uint8_t pointer = 0;
  uint64_t lastSampleNs = 0;
  void reset() {
    memset(regs, 0, sizeof(regs));
    regs[0x6B] = 0x40;  // asleep after power-on
    regs[0x75] = 0x68;  // WHO_AM_I
    pointer = 0;
  }
} g_mpu;

void put16(uint8_t* p, int value) {
  value = std::max(-32768, std::min(32767, value));
  p[0] = static_cast<uint8_t>((value >> 8) & 0xff);
  p[1] = static_cast<uint8_t>(value & 0xff);
}

void mpuSample() {
  if (g_mpu.regs[0x6B] & 0x40) return;  // sleeping: data registers hold
  const double accelLsb = 16384.0 / (1 << ((g_mpu.regs[0x1C] >> 3) & 3));
  static const double kGyroLsb[4] = {131.0, 65.5, 32.8, 16.4};
  const double gyroLsb = kGyroLsb[(g_mpu.regs[0x1B] >> 3) & 3];

  // True specific force in the chassis frame (x forward, y left, z up), in g.
  const double th = g_car.pitch * kPi / 180.0;  // nose up
  const double ph = g_car.roll * kPi / 180.0;   // right side down
  const double aFwd = g_car.accelForward / kGravity;
  const double aLeft = (g_car.v * g_omega) / kGravity;
  double f[3] = {std::sin(th) + aFwd * std::cos(th), std::sin(ph) * std::cos(th) + aLeft,
                 std::cos(th) * std::cos(ph) - aFwd * std::sin(th)};
  // Body rates (rad/s about x fwd, y left, z up).
  double w[3] = {g_rollRate * kPi / 180.0, -g_pitchRate * kPi / 180.0, g_omega};
  // Sensor mounted with a small tilt: rotate both vectors into the sensor frame.
  const double mr = g_imuTruth.mountRoll * kPi / 180.0;
  const double mp = g_imuTruth.mountPitch * kPi / 180.0;
  auto mount = [&](double v[3]) {
    // R = Rx(mr) * Ry(-mp)  (sensor tilted right-side-down by mr, nose-up by mp); apply R^T.
    const double cy = std::cos(-mp), sy = std::sin(-mp), cx = std::cos(mr), sx = std::sin(mr);
    const double a = cy * v[0] - sy * v[2];
    const double c0 = sy * v[0] + cy * v[2];
    const double b = cx * v[1] + sx * c0;
    const double c = -sx * v[1] + cx * c0;
    v[0] = a; v[1] = b; v[2] = c;
  };
  mount(f);
  mount(w);
  const double vib = g_vibration;
  int16_t raw[7];
  for (int i = 0; i < 3; ++i) {
    raw[i] = static_cast<int16_t>(std::lround((f[i] + gaussian(0.0035 + vib * 0.02)) * accelLsb));
  }
  raw[3] = static_cast<int16_t>(std::lround((g_imuTruth.temperature - 36.53) * 340.0));
  for (int i = 0; i < 3; ++i) {
    const double bias = g_imuTruth.gyroBias[i] + 0.018 * (g_imuTruth.temperature - 25.0);
    const double dps = w[i] * 180.0 / kPi + bias + gaussian(0.05 + vib * 0.4);
    raw[4 + i] = static_cast<int16_t>(std::max(-32768.0, std::min(32767.0, std::round(dps * gyroLsb))));
  }
  for (int i = 0; i < 7; ++i) put16(&g_mpu.regs[0x3B + i * 2], raw[i]);
}

// ---------------------------------------------------------------- DHT11 (open-drain line on main GPIO2)
struct Dht11 {
  int lastDrive = 1;
  uint64_t fallNs = 0;
  uint64_t lastFrameNs = 0;
  std::vector<std::pair<uint64_t, int>> edges;  // (time, level) of the sensor's answer
} g_dht;

int dhtLineLevel(uint64_t ns) {
  if (g_boards[kMainBoard].pinOut[kPinDht] == 0) return 0;  // MCU pulls the bus low
  if (g_dht.edges.empty() || ns < g_dht.edges.front().first) return 1;
  int level = 1;
  for (const auto& e : g_dht.edges) {
    if (e.first > ns) break;
    level = e.second;
  }
  return level;
}

void dhtRelease(uint64_t ns) {
  const uint64_t lowNs = ns - g_dht.fallNs;
  if (g_faults.dhtUnplugged || lowNs < 18000000ull || ns - g_dht.lastFrameNs < 900000000ull) return;
  g_dht.lastFrameNs = ns;
  uint8_t data[5];
  data[0] = static_cast<uint8_t>(std::lround(std::max(5.0, std::min(95.0, g_env.humidity))));
  data[1] = 0;
  data[2] = static_cast<uint8_t>(std::lround(std::max(0.0, std::min(50.0, g_env.temperatureC))));
  data[3] = static_cast<uint8_t>(std::lround((g_env.temperatureC - std::floor(g_env.temperatureC)) * 9.0));
  data[4] = static_cast<uint8_t>(data[0] + data[1] + data[2] + data[3]);
  if (g_faults.dhtNoisy && uniform(0, 1) < 0.4) data[rng()() % 4] ^= static_cast<uint8_t>(1u << (rng()() % 8));
  g_dht.edges.clear();
  uint64_t t = ns + static_cast<uint64_t>(uniform(20, 40) * 1000);
  auto edge = [&](int level, double us) {
    g_dht.edges.push_back({t, level});
    t += static_cast<uint64_t>(us * 1000.0);
  };
  edge(0, 80 + gaussian(2));
  edge(1, 80 + gaussian(2));
  for (int bit = 0; bit < 40; ++bit) {
    const bool one = (data[bit / 8] >> (7 - bit % 8)) & 1;
    edge(0, 50 + gaussian(1.5));
    edge(1, one ? 70 + gaussian(1.5) : 27 + gaussian(1.0));
  }
  edge(0, 50);
  edge(1, 0);  // release; the pull-up holds the bus high
}

// ---------------------------------------------------------------- geometry
double raySegment(double ox, double oy, double dx, double dy, double ax, double ay, double bx, double by, double* cosInc) {
  const double ex = bx - ax, ey = by - ay;
  const double den = dx * ey - dy * ex;
  if (std::fabs(den) < 1e-12) return -1;
  const double t = ((ax - ox) * ey - (ay - oy) * ex) / den;
  const double u = ((ax - ox) * dy - (ay - oy) * dx) / den;
  if (t <= 1e-6 || u < 0 || u > 1) return -1;
  if (cosInc) {
    const double len = std::hypot(ex, ey);
    const double nx = -ey / len, ny = ex / len;
    *cosInc = std::fabs(dx * nx + dy * ny);
  }
  return t;
}

double rayCircle(double ox, double oy, double dx, double dy, double cx, double cy, double r, double* cosInc) {
  const double fx = ox - cx, fy = oy - cy;
  const double b = fx * dx + fy * dy;
  const double c = fx * fx + fy * fy - r * r;
  const double disc = b * b - c;
  if (disc < 0) return -1;
  const double t = -b - std::sqrt(disc);
  if (t <= 1e-6) return -1;
  if (cosInc) {
    const double hx = ox + dx * t - cx, hy = oy + dy * t - cy;
    *cosInc = std::fabs((hx * dx + hy * dy) / r);
  }
  return t;
}

bool overlaps(double x, double y, double radius) {
  if (x - radius < 0 || y - radius < 0 || x + radius > g_world.width || y + radius > g_world.height) return true;
  for (const Obstacle& o : g_world.obstacles) {
    if (o.kind == 0) {
      const double nx = std::max(o.x - o.w / 2, std::min(x, o.x + o.w / 2));
      const double ny = std::max(o.y - o.h / 2, std::min(y, o.y + o.h / 2));
      if (std::hypot(x - nx, y - ny) < radius) return true;
    } else if (std::hypot(x - o.x, y - o.y) < radius + o.r) {
      return true;
    }
  }
  if (g_faults.movingObstacle) {
    for (const Mover& m : g_world.movers) {
      if (std::hypot(x - m.x, y - m.y) < radius + m.r) return true;
    }
  }
  return false;
}

// ---------------------------------------------------------------- physics
double ocv(double soc) {
  static const double table[][2] = {{0.0, 9.6}, {0.05, 10.2}, {0.10, 10.7}, {0.20, 11.1}, {0.30, 11.3},
                                    {0.40, 11.45}, {0.50, 11.55}, {0.60, 11.7}, {0.70, 11.85},
                                    {0.80, 12.05}, {0.90, 12.3}, {1.0, 12.6}};
  soc = std::max(0.0, std::min(1.0, soc));
  for (int i = 1; i < 12; ++i) {
    if (soc <= table[i][0]) {
      const double u = (soc - table[i - 1][0]) / (table[i][0] - table[i - 1][0]);
      return table[i - 1][1] + u * (table[i][1] - table[i - 1][1]);
    }
  }
  return 12.6;
}

void physicsStep(double dt) {
  Board& main = g_boards[kMainBoard];
  const double vb = g_battery.terminal;
  const double vl = g_car.v - g_omega * P.track / 2;  // left side ground speed
  const double vr = g_car.v + g_omega * P.track / 2;
  double forceLeft = 0, forceRight = 0, totalCurrent = 0;
  bool anyDrive = false;
  for (const Channel& ch : kChannels) {
    WheelState& wheel = g_car.wheels[ch.wheelIndex];
    const int a = main.running ? main.pinOut[ch.inA] : 0;
    const int b = main.running ? main.pinOut[ch.inB] : 0;
    const LedcChannel& pwm = main.ledc[ch.en];
    const double duty = main.running && pwm.attached
        ? std::min(1.0, static_cast<double>(pwm.duty) / ((1u << pwm.bits) - 1)) : 0.0;
    const double omega = (ch.rightSide ? vr : vl) / P.wheelRadius;
    wheel.omega = omega;
    wheel.duty = duty;
    double torque = 0, current = 0;
    const double kt = P.stallTorque / P.noLoadOmega;  // N m per rad/s of back-EMF damping
    if (a != b && duty > 0) {
      const int dir = b ? 1 : -1;  // IN2/IN4 high drives forward
      wheel.direction = dir;
      const double vApplied = dir * std::max(0.0, vb - P.driverDrop);
      torque = duty * (vApplied / 12.0 * P.stallTorque - kt * omega);
      current = duty * std::fabs(vApplied - 12.0 / P.noLoadOmega * omega) / P.motorR;
      anyDrive = true;
    } else if (a && b && duty > 0) {
      wheel.direction = 2;  // short brake
      torque = -duty * kt * omega;
    } else {
      wheel.direction = 0;  // coast
    }
    wheel.current = current;
    totalCurrent += current;
    if (ch.rightSide) forceRight += torque / P.wheelRadius;
    else forceLeft += torque / P.wheelRadius;
  }

  // Longitudinal motion with static friction.
  const double force = forceLeft + forceRight - P.viscous * g_car.v;
  const double coulomb = P.rolling * P.mass * kGravity + 4 * P.gearFriction / P.wheelRadius;
  double accel = 0;
  if (std::fabs(g_car.v) < 0.002 && std::fabs(force) <= coulomb) {
    g_car.v = 0;
  } else {
    const double sign = std::fabs(g_car.v) >= 0.002 ? (g_car.v > 0 ? 1.0 : -1.0) : (force > 0 ? 1.0 : -1.0);
    accel = (force - sign * coulomb) / P.mass;
    const double before = g_car.v;
    g_car.v += accel * dt;
    if (before != 0 && (before > 0) != (g_car.v > 0) && std::fabs(force) <= coulomb) g_car.v = 0;
  }
  // Yaw: skid steering has to scrub the tyres sideways.
  // Rolling tyres build lateral force through slip angle instead of sliding,
  // and wheels that already turn no longer have to break gearbox stiction.
  const double scrubScale = 1.0 / (1.0 + std::fabs(g_car.v) / 0.035);
  // Sideways tyre damping also fades once the wheels roll.
  const double moment = (forceRight - forceLeft) * P.track / 2 - P.yawViscous * (0.15 + 0.85 * scrubScale) * g_omega;
  const double gearYaw = 4 * P.gearFriction / P.wheelRadius * P.track / 2;
  const double yawStatic = (P.yawStatic + gearYaw) * scrubScale;
  const double yawKinetic = (P.yawKinetic + gearYaw) * scrubScale;
  if (std::fabs(g_omega) < 0.005 && std::fabs(moment) <= yawStatic) {
    g_omega = 0;
  } else {
    const double sign = std::fabs(g_omega) >= 0.005 ? (g_omega > 0 ? 1.0 : -1.0) : (moment > 0 ? 1.0 : -1.0);
    const double before = g_omega;
    g_omega += (moment - sign * yawKinetic) / P.inertia * dt;
    if (before != 0 && (before > 0) != (g_omega > 0) && std::fabs(moment) <= yawStatic) g_omega = 0;
  }

  // Integrate the pose; walls and obstacles stop the car.
  double heading = g_car.heading - g_omega * 180.0 / kPi * dt;
  while (heading < 0) heading += 360;
  while (heading >= 360) heading -= 360;
  const double hr = heading * kPi / 180.0;
  const double nx = g_car.x + g_car.v * std::sin(hr) * dt;
  const double ny = g_car.y + g_car.v * std::cos(hr) * dt;
  if (overlaps(nx, ny, P.radius)) {
    if (!g_car.collided) pushEvent(-1, "collision", "");
    g_car.collided = true;
    accel = -g_car.v / dt * 0.5;
    g_car.v = 0;
  } else {
    g_car.collided = false;
    g_car.odometer += std::fabs(g_car.v * dt);
    g_car.x = nx;
    g_car.y = ny;
  }
  g_car.heading = heading;
  g_car.yawRate = -g_omega * 180.0 / kPi;
  g_car.accelForward += (accel - g_car.accelForward) * std::min(1.0, dt / 0.03);
  g_car.buzzer = main.running && main.pinOut[kPinBuzzer] != 0;

  // Body attitude: squat/dive and lean on the suspension, plus vibration.
  const double vibTarget = (anyDrive ? 0.12 + std::fabs(g_car.v) * 0.25 : 0.0) * (g_faults.bumpyGround ? 6.0 : 1.0);
  g_vibration += (vibTarget - g_vibration) * std::min(1.0, dt / 0.2);
  const double lateral = g_car.v * g_omega;
  const double targetPitch = 0.55 * g_car.accelForward + gaussian(g_vibration) * 0.6;
  const double targetRoll = 0.45 * lateral + gaussian(g_vibration) * 0.6;
  const double newPitch = g_car.pitch + (targetPitch - g_car.pitch) * std::min(1.0, dt / 0.05);
  const double newRoll = g_car.roll + (targetRoll - g_car.roll) * std::min(1.0, dt / 0.05);
  g_pitchRate = (newPitch - g_car.pitch) / dt;
  g_rollRate = (newRoll - g_car.roll) / dt;
  g_car.pitch = newPitch;
  g_car.roll = newRoll;

  // Battery: two ESP32-S3 + LD14 + GPS through the 5 V buck, plus the motors.
  const bool anyBoard = g_boards[0].powered || g_boards[1].powered;
  const double base = anyBoard ? (g_boards[0].powered ? 0.17 : 0) + (g_boards[1].powered ? 0.21 : 0) : 0.0;
  const double current = base + totalCurrent;
  g_filteredCurrent += (current - g_filteredCurrent) * std::min(1.0, dt / 0.02);
  g_battery.current = g_filteredCurrent;
  g_battery.soc = std::max(0.0, g_battery.soc - current * dt / 3600.0 / g_battery.capacityAh);
  g_battery.terminal = ocv(g_battery.soc) - 0.12 * g_filteredCurrent;

  // MPU6050 die warms up over the first minutes.
  g_imuTruth.temperature += (31.5 - g_imuTruth.temperature) * dt / 240.0;

  // Pedestrian-like moving obstacle walking its loop.
  for (Mover& m : g_world.movers) {
    if (!g_faults.movingObstacle || m.path.size() < 2) continue;
    const auto& target = m.path[m.target];
    const double dx = target.first - m.x, dy = target.second - m.y;
    const double d = std::hypot(dx, dy);
    if (d < 0.05) {
      m.target = (m.target + 1) % m.path.size();
      continue;
    }
    // Walk around the car instead of waiting for it: try the direct line, then
    // veer off by growing angles. (Both waiting for each other would deadlock
    // a navigation run that pauses for obstacles.)
    const double clearance = m.r + P.radius + 0.25;
    const double base = std::atan2(dy, dx);
    static const double kVeer[] = {0.0, 0.6, -0.6, 1.1, -1.1, 1.6, -1.6};
    for (double veer : kVeer) {
      const double a = base + veer;
      const double nx = m.x + std::cos(a) * m.speed * dt, ny = m.y + std::sin(a) * m.speed * dt;
      const double before = std::hypot(m.x - g_car.x, m.y - g_car.y);
      const double after = std::hypot(nx - g_car.x, ny - g_car.y);
      if (after < clearance && after <= before) continue;
      if (nx < m.r || ny < m.r || nx > g_world.width - m.r || ny > g_world.height - m.r) continue;
      m.x = nx;
      m.y = ny;
      break;
    }
  }
}

}  // namespace

// ---------------------------------------------------------------- public API
double raycast(double x, double y, double bearingDeg, double maxRange, double* incidence) {
  const double b = bearingDeg * kPi / 180.0;
  const double dx = std::sin(b), dy = std::cos(b);
  double best = -1, bestCos = 1;
  auto consider = [&](double t, double c) {
    if (t > 0 && (best < 0 || t < best)) { best = t; bestCos = c; }
  };
  double c = 1;
  const double W = g_world.width, H = g_world.height;
  consider(raySegment(x, y, dx, dy, 0, 0, W, 0, &c), c);
  consider(raySegment(x, y, dx, dy, W, 0, W, H, &c), c);
  consider(raySegment(x, y, dx, dy, W, H, 0, H, &c), c);
  consider(raySegment(x, y, dx, dy, 0, H, 0, 0, &c), c);
  for (const Obstacle& o : g_world.obstacles) {
    if (o.kind == 0) {
      const double x0 = o.x - o.w / 2, x1 = o.x + o.w / 2, y0 = o.y - o.h / 2, y1 = o.y + o.h / 2;
      consider(raySegment(x, y, dx, dy, x0, y0, x1, y0, &c), c);
      consider(raySegment(x, y, dx, dy, x1, y0, x1, y1, &c), c);
      consider(raySegment(x, y, dx, dy, x1, y1, x0, y1, &c), c);
      consider(raySegment(x, y, dx, dy, x0, y1, x0, y0, &c), c);
    } else {
      consider(rayCircle(x, y, dx, dy, o.x, o.y, o.r, &c), c);
    }
  }
  if (g_faults.movingObstacle) {
    for (const Mover& m : g_world.movers) consider(rayCircle(x, y, dx, dy, m.x, m.y, m.r, &c), c);
  }
  if (incidence) *incidence = bestCos;
  return best > 0 && best <= maxRange ? best : -1;
}

void devicesInit() {
  World& w = g_world;
  w.obstacles = {
      {0, 6.0, 11.5, 2.4, 0.6, 0, "长椅"},
      {0, 17.5, 4.0, 1.2, 1.2, 0, "箱子"},
      {0, 19.5, 11.0, 0.6, 3.0, 0, "隔板"},
      {0, 3.0, 3.0, 1.0, 1.6, 0, "工具柜"},
      {1, 11.0, 8.0, 0, 0, 0.35, "立柱"},
      {1, 13.0, 11.0, 0, 0, 0.30, "立柱"},
      {1, 8.5, 4.5, 0, 0, 0.22, "锥桶"},
      {1, 13.5, 3.0, 0, 0, 0.22, "锥桶"},
  };
  Mover walker;
  walker.r = 0.25;
  walker.speed = 0.8;
  walker.path = {{8.0, 9.5}, {15.5, 9.5}, {15.5, 6.0}, {8.0, 6.0}};
  walker.x = walker.path[0].first;
  walker.y = walker.path[0].second;
  w.movers = {walker};
  g_car = CarState();
  g_car.x = 4.0;
  g_car.y = 7.5;
  g_car.heading = 90.0;  // facing east
  g_mpu.reset();
}

void teleportCar(double x, double y, double heading) {
  if (overlaps(x, y, P.radius)) return;
  g_car.x = x;
  g_car.y = y;
  g_car.heading = std::fmod(heading + 360.0, 360.0);
  g_car.v = 0;
  g_omega = 0;
}

void devicesBoardBoot(int) {}

void devicesBoardReset(int board) {
  for (auto& q : g_boardTx[board]) q.clear();
  if (board == kNodeBoard && !g_boards[kNodeBoard].powered) {
    g_gps.powered = false;
    g_ld14.powered = false;
    g_gpsTx.queue.clear();
    g_lidarTx.queue.clear();
    g_mpu.reset();
  }
}

void devicesPinWrite(int board, int pin, int level) {
  if (board != kMainBoard || pin != kPinDht) return;
  const uint64_t t = now();
  if (g_dht.lastDrive == 1 && level == 0) g_dht.fallNs = t;
  if (g_dht.lastDrive == 0 && level == 1) dhtRelease(t);
  g_dht.lastDrive = level;
}

uint32_t devicesGpioInputMask(int board) {
  const Board& b = g_boards[board];
  uint32_t mask = 0;
  for (int pin = 0; pin < 32; ++pin) {
    if (b.pinOut[pin]) mask |= 1u << pin;
  }
  if (board == kMainBoard) {
    mask &= ~(1u << kPinDht);
    if (dhtLineLevel(now())) mask |= 1u << kPinDht;
  }
  return mask;
}

uint32_t devicesAdcMilliVolts(int board, int pin) {
  if (board != kMainBoard || pin != kPinBattery) return static_cast<uint32_t>(std::max(0.0, gaussian(3)));
  double mv = g_battery.terminal / 5.0 * 1000.0 + gaussian(6.0);
  const bool motors = g_battery.current > 0.5;
  if (motors && uniform(0, 1) < 0.04) mv += (uniform(0, 1) < 0.5 ? -1 : 1) * uniform(80, 260);  // PWM spikes
  return static_cast<uint32_t>(std::max(0.0, std::min(3150.0, mv)));
}

int devicesI2cWrite(int board, uint8_t address, const uint8_t* data, size_t length) {
  if (board != kNodeBoard || address != 0x68 || g_faults.imuUnplugged) return 2;  // NACK
  if (length == 0) return 0;
  g_mpu.pointer = data[0] & 0x7f;
  for (size_t i = 1; i < length; ++i) {
    const uint8_t reg = g_mpu.pointer;
    if (reg == 0x6B && (data[i] & 0x80)) {
      g_mpu.reset();
    } else if (reg != 0x75 && (reg < 0x3B || reg > 0x60)) {
      g_mpu.regs[reg] = data[i];
    }
    g_mpu.pointer = (g_mpu.pointer + 1) & 0x7f;
  }
  return 0;
}

size_t devicesI2cRead(int board, uint8_t address, uint8_t* out, size_t length) {
  if (board != kNodeBoard || address != 0x68 || g_faults.imuUnplugged) return 0;
  for (size_t i = 0; i < length; ++i) {
    out[i] = g_mpu.regs[g_mpu.pointer];
    g_mpu.pointer = (g_mpu.pointer + 1) & 0x7f;
  }
  return length;
}

// ---------------------------------------------------------------- UART API
void uartBegin(int board, int uart, uint32_t baud, int rxPin, int txPin, size_t rxCapacity, size_t txCapacity) {
  if (uart < 0 || uart > 2) return;
  UartPort& p = g_boards[board].uart[uart];
  p.open = true;
  p.baud = baud;
  p.rxPin = rxPin;
  p.txPin = txPin;
  p.rxCapacity = std::max<size_t>(rxCapacity, 256);
  p.txCapacity = txCapacity;
  p.rx.clear();
  g_boardTx[board][uart].clear();
  p.txBusyUntilNs = now();
}

void uartEnd(int board, int uart) {
  if (uart < 0 || uart > 2) return;
  UartPort& p = g_boards[board].uart[uart];
  p.open = false;
  p.rx.clear();
  g_boardTx[board][uart].clear();
}

int uartAvailable(int board, int uart) {
  if (uart < 0 || uart > 2) return 0;
  const UartPort& p = g_boards[board].uart[uart];
  const uint64_t t = now();
  int count = 0;
  for (const UartByte& b : p.rx) {
    if (b.arriveNs > t) break;
    ++count;
  }
  return count;
}

int uartRead(int board, int uart, bool peek) {
  if (uart < 0 || uart > 2) return -1;
  UartPort& p = g_boards[board].uart[uart];
  if (p.rx.empty() || p.rx.front().arriveNs > now()) return -1;
  const int value = p.rx.front().value;
  if (!peek) p.rx.pop_front();
  return value;
}

size_t uartWrite(int board, int uart, const uint8_t* data, size_t length) {
  if (uart < 0 || uart > 2) return 0;
  UartPort& p = g_boards[board].uart[uart];
  if (!p.open) return 0;
  auto& q = g_boardTx[board][uart];
  const uint64_t t = now();
  const uint64_t step = byteNs(p.baud);
  uint64_t done = std::max(p.txBusyUntilNs, t);
  for (size_t i = 0; i < length; ++i) {
    done += step;
    q.push_back({data[i], done});
  }
  p.txBusyUntilNs = done;
  p.bytesOut += length;
  // Without a TX ring buffer the driver blocks until the bytes fit the 128 B FIFO.
  const size_t capacity = p.txCapacity + 128;
  size_t pending = 0;
  for (const UartByte& b : q) pending += b.arriveNs > t ? 1 : 0;
  if (pending > capacity && g_currentTask) {
    const uint64_t wait = (pending - capacity) * step;
    g_currentTask->clock += wait;
  }
  return length;
}

int uartAvailableForWrite(int board, int uart) {
  if (uart < 0 || uart > 2) return 0;
  const UartPort& p = g_boards[board].uart[uart];
  const uint64_t t = now();
  size_t pending = 0;
  for (const UartByte& b : g_boardTx[board][uart]) pending += b.arriveNs > t ? 1 : 0;
  const size_t capacity = p.txCapacity + 128;
  return static_cast<int>(pending >= capacity ? 0 : capacity - pending);
}

void uartPump(uint64_t ns) {
  for (int board = 0; board < 2; ++board) {
    for (int uart = 0; uart < 3; ++uart) {
      auto& q = g_boardTx[board][uart];
      const UartPort& p = g_boards[board].uart[uart];
      while (!q.empty() && q.front().arriveNs <= ns) {
        route(board, p.txPin, q.front().value, q.front().arriveNs, p.baud);
        q.pop_front();
      }
    }
  }
  pumpExternal(g_gpsTx, 18, ns, g_linkStats.gpsBytes);
  pumpExternal(g_lidarTx, 4, ns, g_linkStats.lidarBytes);
}

void devicesSyncTo(uint64_t ns) {
  if (ns <= g_deviceNs) return;
  const uint64_t stepNs = 1000000ull;  // 1 kHz physics
  while (g_physicsNs + stepNs <= ns) {
    g_physicsNs += stepNs;
    physicsStep(1e-3);
  }

  // Sensor power follows the node board's supply.
  const bool nodePower = g_boards[kNodeBoard].powered;
  if (nodePower && !g_gps.powered) {
    g_gps = GpsModule();
    g_gps.powered = true;
    g_gps.poweredAtNs = ns;
    g_gps.nextEpochNs = ns + 900000000ull;  // first sentences after ~0.9 s
    g_gps.lastTxtNs = ns;
  }
  if (nodePower && !g_ld14.powered) {
    g_ld14.powered = true;
    g_ld14.poweredAtNs = ns;
    g_ld14.nextPacketNs = ns;
  }
  if (g_gps.powered) {
    while (g_gps.nextEpochNs <= ns) {
      gpsEpoch(g_gps.nextEpochNs);
      g_gps.nextEpochNs += 100000000ull;  // 10 Hz
    }
  }
  if (g_ld14.powered && !g_faults.lidarUnplugged) {
    while (g_ld14.nextPacketNs <= ns) {
      ld14Packet(g_ld14.nextPacketNs);
      g_ld14.nextPacketNs += static_cast<uint64_t>(12.0 / 2300.0 * 1e9);
    }
  } else if (g_ld14.powered) {
    g_ld14.nextPacketNs = ns;
  }
  // MPU6050 output data rate: 1 kHz / (1 + SMPLRT_DIV).
  const uint64_t odr = 1000000ull * (1u + g_mpu.regs[0x19]);
  if (nodePower && ns - g_mpu.lastSampleNs >= odr) {
    g_mpu.lastSampleNs = ns - (ns - g_mpu.lastSampleNs) % odr;
    mpuSample();
  }
  uartPump(ns);
  g_deviceNs = ns;
}

std::string worldJson() {
  std::ostringstream o;
  o.setf(std::ios::fixed);
  o.precision(3);
  o << "{\"type\":\"world\",\"width\":" << g_world.width << ",\"height\":" << g_world.height;
  o.precision(8);  // the GPS origin needs ~1 cm resolution, not 3 decimals (~100 m)
  o << ",\"originLat\":" << g_world.originLat << ",\"originLon\":" << g_world.originLon;
  o.precision(3);
  o
    << ",\"carRadius\":" << P.radius << ",\"track\":" << P.track << ",\"obstacles\":[";
  for (size_t i = 0; i < g_world.obstacles.size(); ++i) {
    const Obstacle& ob = g_world.obstacles[i];
    if (i) o << ',';
    o << "{\"kind\":" << ob.kind << ",\"x\":" << ob.x << ",\"y\":" << ob.y << ",\"w\":" << ob.w << ",\"h\":" << ob.h
      << ",\"r\":" << ob.r << ",\"label\":\"" << jsonEscape(ob.label) << "\"}";
  }
  o << "]}";
  return o.str();
}

std::string lidarTruthJson() {
  std::ostringstream o;
  o << '[';
  for (int i = 0; i < 180; ++i) {
    const double d = raycast(g_car.x, g_car.y, g_car.heading + i * 2.0, 8.0);
    if (i) o << ',';
    o << (d > 0 ? static_cast<int>(d * 1000) : 0);
  }
  o << ']';
  return o.str();
}

}  // namespace sil
