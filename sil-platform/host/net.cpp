// TCP for the boards: every listener the firmware opens is published on a real
// Windows port (so the Android APP and the web page connect for real) and can
// also take in-process "virtual" clients for the automated tests.
#include "host.h"

#include <algorithm>
#include <set>

namespace sil {
namespace {

struct Listener {
  int id = 0;
  int board = 0;
  uint16_t boardPort = 0;
  uint16_t realPort = 0;
  SOCKET socket = INVALID_SOCKET;
  std::deque<int> pending;
};

struct Connection {
  int id = 0;
  int board = 0;
  uint16_t boardPort = 0;
  SOCKET socket = INVALID_SOCKET;
  bool isVirtual = false;
  std::string rx;        // bytes from the peer, not yet read by the firmware
  std::string tx;        // bytes from the firmware, not yet accepted by the OS
  bool peerClosed = false;
  bool accepted = false;
  uint32_t remoteIp = 0;
  std::string toClient;  // virtual: bytes for the in-process client
};

std::map<int, Listener> g_listeners;
std::map<int, Connection> g_connections;
struct Closing { SOCKET socket; std::string tx; uint64_t deadlineTicks; };
std::vector<Closing> g_closing;
int g_nextId = 1;
bool g_winsock = false;

uint16_t realPortFor(int board, uint16_t boardPort) {
  if (board == kMainBoard && boardPort == 80) return g_config.mainWsPort;
  if (board == kMainBoard && boardPort == 8080) return g_config.mainHttpPort;
  if (board == kNodeBoard && boardPort == 8080) return g_config.nodeHttpPort;
  return static_cast<uint16_t>(boardPort + 10000 + board * 1000);
}

void setNonBlocking(SOCKET s) {
  u_long mode = 1;
  ioctlsocket(s, FIONBIO, &mode);
}

bool flush(SOCKET s, std::string& tx) {
  while (!tx.empty()) {
    const int n = send(s, tx.data(), static_cast<int>(std::min<size_t>(tx.size(), 65536)), 0);
    if (n > 0) {
      tx.erase(0, static_cast<size_t>(n));
      continue;
    }
    return WSAGetLastError() == WSAEWOULDBLOCK;  // false: the peer is gone
  }
  return true;
}

void closeConnection(Connection& c) {
  if (c.socket != INVALID_SOCKET) {
    if (!c.tx.empty() && flush(c.socket, c.tx) && !c.tx.empty()) {
      g_closing.push_back({c.socket, c.tx, GetTickCount64() + 3000});
    } else {
      shutdown(c.socket, SD_SEND);
      closesocket(c.socket);
    }
    c.socket = INVALID_SOCKET;
  }
}

}  // namespace

bool netInit() {
  WSADATA data;
  g_winsock = WSAStartup(MAKEWORD(2, 2), &data) == 0;
  return g_winsock;
}

int netListen(int board, uint16_t boardPort) {
  Listener l;
  l.id = g_nextId++;
  l.board = board;
  l.boardPort = boardPort;
  l.realPort = realPortFor(board, boardPort);
  if (!g_config.test && g_winsock) {
    SOCKET s = socket(AF_INET, SOCK_STREAM, IPPROTO_TCP);
    BOOL reuse = TRUE;
    setsockopt(s, SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<const char*>(&reuse), sizeof(reuse));
    sockaddr_in addr = {};
    addr.sin_family = AF_INET;
    addr.sin_addr.s_addr = htonl(INADDR_ANY);
    addr.sin_port = htons(l.realPort);
    if (s != INVALID_SOCKET && bind(s, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) == 0 &&
        listen(s, 8) == 0) {
      setNonBlocking(s);
      l.socket = s;
      char text[96];
      snprintf(text, sizeof(text), "[SIL] 端口 %u 已映射到电脑端口 %u", boardPort, l.realPort);
      hostLog(board, text);
    } else {
      if (s != INVALID_SOCKET) closesocket(s);
      char text[128];
      snprintf(text, sizeof(text), "[SIL] 电脑端口 %u 被占用，板上端口 %u 只接受内部客户端", l.realPort, boardPort);
      hostLog(board, text);
    }
  }
  g_listeners[l.id] = l;
  return l.id;
}

void netCloseListener(int id) {
  auto it = g_listeners.find(id);
  if (it == g_listeners.end()) return;
  if (it->second.socket != INVALID_SOCKET) closesocket(it->second.socket);
  for (int pending : it->second.pending) {
    auto c = g_connections.find(pending);
    if (c != g_connections.end()) {
      closeConnection(c->second);
      g_connections.erase(c);
    }
  }
  g_listeners.erase(it);
}

int netAccept(int listener, uint32_t* remoteIp) {
  auto it = g_listeners.find(listener);
  if (it == g_listeners.end() || it->second.pending.empty()) return -1;
  const int id = it->second.pending.front();
  it->second.pending.pop_front();
  auto c = g_connections.find(id);
  if (c == g_connections.end()) return -1;
  c->second.accepted = true;
  if (remoteIp) *remoteIp = c->second.remoteIp;
  return id;
}

int netRecv(int id, uint8_t* buffer, size_t capacity) {
  auto it = g_connections.find(id);
  if (it == g_connections.end()) return -1;
  Connection& c = it->second;
  if (c.rx.empty()) return c.peerClosed ? -1 : 0;
  const size_t n = std::min(capacity, c.rx.size());
  memcpy(buffer, c.rx.data(), n);
  c.rx.erase(0, n);
  return static_cast<int>(n);
}

int netSend(int id, const uint8_t* data, size_t length) {
  auto it = g_connections.find(id);
  if (it == g_connections.end()) return -1;
  Connection& c = it->second;
  if (c.peerClosed) return -1;
  if (c.isVirtual) {
    c.toClient.append(reinterpret_cast<const char*>(data), length);
    return static_cast<int>(length);
  }
  if (c.tx.size() > 4 * 1024 * 1024) return -1;  // the peer stopped reading
  c.tx.append(reinterpret_cast<const char*>(data), length);
  if (!flush(c.socket, c.tx)) {
    c.peerClosed = true;
    return -1;
  }
  return static_cast<int>(length);
}

void netClose(int id) {
  auto it = g_connections.find(id);
  if (it == g_connections.end()) return;
  closeConnection(it->second);
  if (it->second.isVirtual) {
    // Keep the record until the in-process client has drained it.
    it->second.board = -1;
    it->second.peerClosed = true;
    return;
  }
  g_connections.erase(it);
}

void netCloseBoard(int board) {
  for (auto it = g_connections.begin(); it != g_connections.end();) {
    if (it->second.board == board) {
      closeConnection(it->second);
      if (it->second.isVirtual) {
        it->second.board = -1;
        it->second.peerClosed = true;
        ++it;
      } else {
        it = g_connections.erase(it);
      }
    } else {
      ++it;
    }
  }
  for (auto it = g_listeners.begin(); it != g_listeners.end();) {
    if (it->second.board == board) {
      if (it->second.socket != INVALID_SOCKET) closesocket(it->second.socket);
      it = g_listeners.erase(it);
    } else {
      ++it;
    }
  }
}

void netPoll() {
  if (!g_winsock) return;
  for (auto& entry : g_listeners) {
    Listener& l = entry.second;
    if (l.socket == INVALID_SOCKET) continue;
    for (;;) {
      sockaddr_in addr = {};
      int length = sizeof(addr);
      SOCKET s = accept(l.socket, reinterpret_cast<sockaddr*>(&addr), &length);
      if (s == INVALID_SOCKET) break;
      setNonBlocking(s);
      BOOL noDelay = TRUE;
      setsockopt(s, IPPROTO_TCP, TCP_NODELAY, reinterpret_cast<const char*>(&noDelay), sizeof(noDelay));
      if (!g_boards[l.board].apOn || l.pending.size() > 8) {
        closesocket(s);  // no Wi-Fi AP right now: the station cannot reach the board
        continue;
      }
      Connection c;
      c.id = g_nextId++;
      c.board = l.board;
      c.boardPort = l.boardPort;
      c.socket = s;
      const uint8_t* ip = reinterpret_cast<const uint8_t*>(&addr.sin_addr.s_addr);
      c.remoteIp = ip[0] | (ip[1] << 8) | (ip[2] << 16) | (static_cast<uint32_t>(ip[3]) << 24);
      g_connections[c.id] = c;
      l.pending.push_back(c.id);
    }
  }
  char buffer[16384];
  for (auto& entry : g_connections) {
    Connection& c = entry.second;
    if (c.isVirtual || c.socket == INVALID_SOCKET || c.peerClosed) continue;
    for (int rounds = 0; rounds < 8; ++rounds) {
      const int n = recv(c.socket, buffer, sizeof(buffer), 0);
      if (n > 0) {
        c.rx.append(buffer, static_cast<size_t>(n));
        continue;
      }
      if (n == 0 || WSAGetLastError() != WSAEWOULDBLOCK) c.peerClosed = true;
      break;
    }
    if (!c.peerClosed && !flush(c.socket, c.tx)) c.peerClosed = true;
  }
  const uint64_t tick = GetTickCount64();
  for (size_t i = 0; i < g_closing.size();) {
    Closing& item = g_closing[i];
    const bool alive = flush(item.socket, item.tx);
    if (!alive || item.tx.empty() || tick > item.deadlineTicks) {
      shutdown(item.socket, SD_SEND);
      closesocket(item.socket);
      g_closing.erase(g_closing.begin() + static_cast<long>(i));
    } else {
      ++i;
    }
  }
}

int netStations(int board) {
  std::set<uint32_t> ips;
  for (const auto& entry : g_connections) {
    if (entry.second.board == board && !entry.second.peerClosed) ips.insert(entry.second.remoteIp);
  }
  return static_cast<int>(ips.size());
}

std::vector<NetClientInfo> netClients() {
  std::vector<NetClientInfo> out;
  for (const auto& entry : g_connections) {
    const Connection& c = entry.second;
    if (c.board < 0 || c.peerClosed) continue;
    char text[32];
    snprintf(text, sizeof(text), "%u.%u.%u.%u", c.remoteIp & 255, (c.remoteIp >> 8) & 255,
             (c.remoteIp >> 16) & 255, c.remoteIp >> 24);
    out.push_back({c.board, c.boardPort, text, c.isVirtual});
  }
  return out;
}

int netVirtualConnect(int board, uint16_t boardPort, uint32_t remoteIp) {
  if (!g_boards[board].apOn) return -1;
  for (auto& entry : g_listeners) {
    Listener& l = entry.second;
    if (l.board != board || l.boardPort != boardPort) continue;
    Connection c;
    c.id = g_nextId++;
    c.board = board;
    c.boardPort = boardPort;
    c.isVirtual = true;
    c.remoteIp = remoteIp;
    g_connections[c.id] = c;
    l.pending.push_back(c.id);
    return c.id;
  }
  return -1;
}

int netVirtualSend(int client, const uint8_t* data, size_t length) {
  auto it = g_connections.find(client);
  if (it == g_connections.end() || it->second.board < 0) return -1;
  it->second.rx.append(reinterpret_cast<const char*>(data), length);
  return static_cast<int>(length);
}

int netVirtualRecv(int client, std::string& out) {
  auto it = g_connections.find(client);
  if (it == g_connections.end()) return -1;
  out.swap(it->second.toClient);
  it->second.toClient.clear();
  if (out.empty() && it->second.board < 0) {
    g_connections.erase(it);
    return -1;
  }
  return static_cast<int>(out.size());
}

void netVirtualClose(int client) {
  auto it = g_connections.find(client);
  if (it == g_connections.end()) return;
  if (it->second.board < 0) {
    g_connections.erase(it);
    return;
  }
  it->second.peerClosed = true;
}

}  // namespace sil
