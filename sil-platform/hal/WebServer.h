#pragma once
// Arduino-ESP32 WebServer subset: routes, multipart upload callbacks, headers.
#include "sil_core.h"
#include <vector>

typedef enum { HTTP_ANY = 0, HTTP_GET = 1, HTTP_HEAD, HTTP_POST, HTTP_PUT, HTTP_PATCH, HTTP_DELETE, HTTP_OPTIONS } HTTPMethod;
typedef enum { UPLOAD_FILE_START, UPLOAD_FILE_WRITE, UPLOAD_FILE_END, UPLOAD_FILE_ABORTED } HTTPUploadStatus;
#define HTTP_UPLOAD_BUFLEN 1436

struct HTTPUpload {
  HTTPUploadStatus status = UPLOAD_FILE_START;
  String filename;
  String name;
  String type;
  size_t totalSize = 0;
  size_t currentSize = 0;
  uint8_t buf[HTTP_UPLOAD_BUFLEN] = {};
};

class WebServer {
 public:
  typedef std::function<void(void)> THandlerFunction;
  explicit WebServer(int port = 80) : port_(static_cast<uint16_t>(port)) {}
  ~WebServer();
  void begin();
  void stop();
  void close() { stop(); }
  void handleClient();
  void on(const char* uri, HTTPMethod method, THandlerFunction handler);
  void on(const char* uri, HTTPMethod method, THandlerFunction handler, THandlerFunction uploadHandler);
  void onNotFound(THandlerFunction handler) { notFound_ = handler; }
  void send(int code, const char* contentType = nullptr, const String& content = String());
  void send(int code, const char* contentType, const char* content) { send(code, contentType, String(content)); }
  void send_P(int code, const char* contentType, const char* content) { send(code, contentType, String(content)); }
  void collectHeaders(const char* headerKeys[], size_t count);
  String header(const char* name);
  bool hasHeader(const char* name);
  String uri() const { return String(path_.c_str()); }
  HTTPMethod method() const { return method_; }
  HTTPUpload& upload() { return upload_; }

 private:
  struct Route { std::string uri; HTTPMethod method; THandlerFunction handler; THandlerFunction upload; };
  struct Client {
    int connection = -1;
    std::string buffer;
    uint32_t startedMs = 0;
  };
  uint16_t port_;
  int listener_ = -1;
  std::vector<Route> routes_;
  THandlerFunction notFound_;
  std::vector<std::string> collect_;
  std::vector<std::pair<std::string, std::string>> headers_;
  std::vector<Client> clients_;
  int current_ = -1;
  bool responded_ = false;
  std::string path_;
  HTTPMethod method_ = HTTP_GET;
  HTTPUpload upload_;
  bool processRequest(Client& client);
  void handleMultipart(const Route& route, const std::string& body, const std::string& boundary);
};
