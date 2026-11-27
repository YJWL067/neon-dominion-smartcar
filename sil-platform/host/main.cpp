// sil.exe — SmartCar firmware-in-the-loop demo platform.
//   sil.exe                 live platform (real time), web UI on http://localhost:8090
//   sil.exe --test [name]   automated scenarios as fast as possible, results/test_*.txt
#include "host.h"

#include <timeapi.h>
#include <io.h>
#include <fcntl.h>

namespace {
std::wstring directoryOf(const std::wstring& path) {
  const size_t slash = path.find_last_of(L"\\/");
  return slash == std::wstring::npos ? L"." : path.substr(0, slash);
}
}  // namespace

int wmain(int argc, wchar_t** argv) {
  SetConsoleOutputCP(CP_UTF8);
  timeBeginPeriod(1);
  using namespace sil;
  wchar_t exe[MAX_PATH];
  GetModuleFileNameW(nullptr, exe, MAX_PATH);
  const std::wstring buildDir = directoryOf(exe);
  const std::wstring root = directoryOf(buildDir);
  g_config.mainDll = buildDir + L"\\main_board.dll";
  g_config.nodeDll = buildDir + L"\\node_board.dll";
  g_config.webRoot = root + L"\\web";
  g_config.resultsDir = root + L"\\results";
  CreateDirectoryW(g_config.resultsDir.c_str(), nullptr);
  double runSeconds = 0;

  for (int i = 1; i < argc; ++i) {
    const std::wstring arg = argv[i];
    if (arg == L"--test") {
      g_config.test = true;
      g_config.realtime = false;
      if (i + 1 < argc && argv[i + 1][0] != L'-') {
        const std::wstring name = argv[++i];
        g_config.testFilter.assign(name.begin(), name.end());
      }
    } else if (arg == L"--ws-port" && i + 1 < argc) {
      g_config.mainWsPort = static_cast<uint16_t>(_wtoi(argv[++i]));
    } else if (arg == L"--ui-port" && i + 1 < argc) {
      g_config.uiPort = static_cast<uint16_t>(_wtoi(argv[++i]));
    } else if (arg == L"--fast") {
      g_config.realtime = false;
    } else if (arg == L"--seconds" && i + 1 < argc) {
      runSeconds = _wtof(argv[++i]);
    }
  }

  netInit();
  devicesInit();
  boardsInit();
  if (g_config.test) {
    const int failed = runTests();
    timeEndPeriod(1);
    return failed ? 1 : 0;
  }

  if (uiInit()) {
    char text[160];
    snprintf(text, sizeof(text), "演示平台已启动：浏览器打开 http://127.0.0.1:%u", g_config.uiPort);
    hostLog(-1, text);
  } else {
    hostLog(-1, "网页端口 " + std::to_string(g_config.uiPort) + " 被占用，演示界面不可用");
  }
  hostLog(-1, "主板 WebSocket 发布在电脑端口 " + std::to_string(g_config.mainWsPort) +
                  "，APP 通过 192.168.4.1 访问时请参阅 README 的热点设置");
  if (runSeconds > 0) {
    const uint64_t until = static_cast<uint64_t>(runSeconds * 1e9);
    while (now() < until) runScheduler(until);
    return 0;
  }
  for (;;) runScheduler(UINT64_MAX);
}
