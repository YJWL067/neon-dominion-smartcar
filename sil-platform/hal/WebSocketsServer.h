#pragma once
// Links2004 "WebSockets" server subset (RFC 6455 text frames, ping/pong).
#include "sil_core.h"
#include <vector>

#ifndef WEBSOCKETS_SERVER_CLIENT_MAX
#define WEBSOCKETS_SERVER_CLIENT_MAX 5
#endif

typedef enum {
  WStype_ERROR, WStype_DISCONNECTED, WStype_CONNECTED, WStype_TEXT, WStype_BIN,
  WStype_FRAGMENT_TEXT_START, WStype_FRAGMENT_BIN_START, WStype_FRAGMENT, WStype_FRAGMENT_FIN,
  WStype_PING, WStype_PONG
} WStype_t;

class WebSocketsServer {
 public:
  typedef std::function<void(uint8_t num, WStype_t type, uint8_t* payload, size_t length)> WebSocketServerEvent;
  explicit WebSocketsServer(uint16_t port, const String& origin = String(), const String& protocol = String("arduino"))
      : port_(port) {}
  ~WebSocketsServer();
  void begin();
  void close();
  void loop();
  void onEvent(WebSocketServerEvent callback) { callback_ = callback; }
  bool sendTXT(uint8_t num, const uint8_t* payload, size_t length = 0);
  bool sendTXT(uint8_t num, const char* payload, size_t length = 0) { return sendTXT(num, reinterpret_cast<const uint8_t*>(payload), length); }
  bool sendTXT(uint8_t num, const String& payload) { return sendTXT(num, payload.c_str(), payload.length()); }
  bool broadcastTXT(const uint8_t* payload, size_t length = 0);
  bool broadcastTXT(const char* payload, size_t length = 0) { return broadcastTXT(reinterpret_cast<const uint8_t*>(payload), length); }
  bool broadcastTXT(const String& payload) { return broadcastTXT(payload.c_str(), payload.length()); }
  int connectedClients(bool ping = false);
  IPAddress remoteIP(uint8_t num);
  void enableHeartbeat(uint32_t pingIntervalMs, uint32_t pongTimeoutMs, uint8_t disconnectTimeoutCount);
  void disconnect(uint8_t num);

 private:
  struct Client {
    int connection = -1;
    bool upgraded = false;
    std::string rx;
    uint32_t remoteIp = 0;
    uint32_t lastPingMs = 0;
    bool pongPending = false;
    uint32_t pingSentMs = 0;
    uint8_t missedPongs = 0;
  };
  uint16_t port_;
  int listener_ = -1;
  Client clients_[WEBSOCKETS_SERVER_CLIENT_MAX];
  WebSocketServerEvent callback_;
  uint32_t pingInterval_ = 0;
  uint32_t pongTimeout_ = 0;
  uint8_t disconnectCount_ = 0;
  void drop(uint8_t num, bool notify);
  bool handshake(uint8_t num);
  void processFrames(uint8_t num);
  bool sendFrame(uint8_t num, uint8_t opcode, const uint8_t* payload, size_t length);
};
