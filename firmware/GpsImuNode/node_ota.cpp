#include "node_ota.h"

#include <Update.h>
#include <WiFi.h>

#include "node_config.h"
#include "sensor_node.h"

namespace {
const char OTA_PAGE[] PROGMEM = R"HTML(
<!doctype html><html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>CAR-NODE OTA</title><style>
body{font-family:sans-serif;background:#070a12;color:#e6fbff;margin:24px}
.card{max-width:560px;margin:auto;padding:24px;border:1px solid #00e5ff;border-radius:14px;background:#10172a}
h2{color:#00e5ff}button{background:#ff2b91;color:white;border:0;border-radius:8px;padding:12px 22px}
input{margin:18px 0;width:100%}</style></head><body><div class="card">
<h2>副板 OTA 升级</h2><p>选择 GpsImuNode 编译生成的 .bin 固件。升级完成后副板会自动重启。</p>
<form method="POST" action="/update" enctype="multipart/form-data">
<input type="file" name="update" accept=".bin" required><button type="submit">开始升级</button></form>
</div></body></html>)HTML";
}

void NodeOtaPortal::begin() {
  if (active_) return;
  WiFi.mode(WIFI_AP);
  WiFi.setSleep(false);
  WiFi.softAPConfig(IPAddress(192, 168, 5, 1), IPAddress(192, 168, 5, 1),
                    IPAddress(255, 255, 255, 0));
  if (!WiFi.softAP(NODE_OTA_AP_SSID, NODE_OTA_AP_PASSWORD, 11, false, 1)) return;
  lastActivityMs_ = millis();
  uploadAccepted_ = false;
  uploadInProgress_ = false;

  server_.on("/", HTTP_GET, [this]() {
    lastActivityMs_ = millis();
    server_.send_P(200, "text/html; charset=utf-8", OTA_PAGE);
  });
  server_.on("/version", HTTP_GET, [this]() {
    lastActivityMs_ = millis();
    String body = String("{\"target\":\"node\",\"fw\":\"") +
        NODE_FIRMWARE_VERSION + "\",\"protocol_version\":" +
        SENSOR_NODE_PROTOCOL_VERSION + ",\"busy\":" +
        (uploadInProgress_ ? "true" : "false") + "}";
    server_.send(200, "application/json", body);
  });
  server_.on("/stop", HTTP_POST, [this]() {
    lastActivityMs_ = millis();
    if (uploadInProgress_ || Update.isRunning()) {
      server_.send(409, "application/json", "{\"ok\":false,\"error\":\"upload_in_progress\"}");
      return;
    }
    server_.send(200, "application/json", "{\"ok\":true,\"stopping\":true}");
    stopPending_ = true;
    stopAtMs_ = millis() + 350U;
  });
  server_.on("/update", HTTP_POST, [this]() {
    lastActivityMs_ = millis();
    // Refuse a main-board image: written here it would boot, mark itself valid
    // and leave the node recoverable only over USB.
    const bool targetOk = targetScanner_.matches("node");
    if (uploadAccepted_ && !targetOk) Update.abort();
    const bool ok = uploadAccepted_ && targetOk && !Update.hasError() && Update.end(true);
    uploadInProgress_ = false;
    uploadAccepted_ = false;
    server_.send(ok ? 200 : 500, "application/json",
                 ok ? "{\"ok\":true,\"restarting\":true}" :
                 !targetOk ? "{\"ok\":false,\"error\":\"wrong_target\"}" :
                      "{\"ok\":false,\"error\":\"update_failed\"}");
    if (ok) {
      restartPending_ = true;
      restartAtMs_ = millis() + 800;
    }
  }, [this]() {
    HTTPUpload& upload = server_.upload();
    if (upload.status == UPLOAD_FILE_START) {
      lastActivityMs_ = millis();
      targetScanner_.reset();
      uploadAccepted_ = upload.filename.endsWith(".bin") &&
          Update.begin(UPDATE_SIZE_UNKNOWN, U_FLASH);
      uploadInProgress_ = uploadAccepted_;
    } else if (upload.status == UPLOAD_FILE_WRITE) {
      lastActivityMs_ = millis();
      targetScanner_.feed(upload.buf, upload.currentSize);
      if (uploadAccepted_ && !Update.hasError() &&
          Update.write(upload.buf, upload.currentSize) != upload.currentSize) {
        Update.abort();
        uploadAccepted_ = false;
        uploadInProgress_ = false;
      }
    } else if (upload.status == UPLOAD_FILE_END) {
      lastActivityMs_ = millis();
      uploadInProgress_ = false;
    } else if (upload.status == UPLOAD_FILE_ABORTED) {
      Update.abort();
      uploadAccepted_ = false;
      uploadInProgress_ = false;
      lastActivityMs_ = millis();
    }
  });
  server_.begin();
  active_ = true;
}

void NodeOtaPortal::loop() {
  if (!active_) return;
  server_.handleClient();
  if (restartPending_ && static_cast<int32_t>(millis() - restartAtMs_) >= 0) ESP.restart();
  if (stopPending_ && static_cast<int32_t>(millis() - stopAtMs_) >= 0) {
    stop();
    return;
  }
  if (!uploadInProgress_ && !restartPending_ &&
      static_cast<uint32_t>(millis() - lastActivityMs_) >= NODE_OTA_IDLE_TIMEOUT_MS) {
    stop();
  }
}

void NodeOtaPortal::stop() {
  if (!active_) return;
  if (Update.isRunning()) Update.abort();
  server_.stop();
  WiFi.softAPdisconnect(true);
  WiFi.mode(WIFI_OFF);
  uploadAccepted_ = false;
  uploadInProgress_ = false;
  restartPending_ = false;
  stopPending_ = false;
  active_ = false;
}
