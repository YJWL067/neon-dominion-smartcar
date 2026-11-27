#pragma once
// Demo values for the simulator. The real main_secrets.h is never copied into
// the build: this file replaces it in build/main_src/.
constexpr char WIFI_SSID[] = "CAR-WIFI";
constexpr char WIFI_PASSWORD[] = "simulated-car-ap";

// build.ps1 also builds main_board_auth.dll with SIL_CONTROL_KEY defined, to
// exercise the HMAC-SHA256 control authentication path.
#ifdef SIL_CONTROL_KEY
#define SMARTCAR_CONTROL_KEY SIL_CONTROL_KEY
#endif
