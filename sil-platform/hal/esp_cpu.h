#pragma once
#include <stdint.h>
// CPU cycle counter at 240 MHz, derived from virtual time.
uint32_t esp_cpu_get_cycle_count();
