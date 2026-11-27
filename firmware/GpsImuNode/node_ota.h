#pragma once

#include <Arduino.h>
#include <WebServer.h>
#include "node_config.h"
#include "firmware_target.h"

class NodeOtaPortal {
 public:
  NodeOtaPortal() : server_(NODE_OTA_HTTP_PORT) {}
  void begin();
  void loop();
  void stop();
  bool active() const { return active_; }

 private:
  WebServer server_;
  bool active_ = false;
  bool uploadAccepted_ = false;
  bool uploadInProgress_ = false;
  bool restartPending_ = false;
  bool stopPending_ = false;
  uint32_t restartAtMs_ = 0;
  uint32_t stopAtMs_ = 0;
  uint32_t lastActivityMs_ = 0;
  FirmwareTargetScanner targetScanner_;
};
