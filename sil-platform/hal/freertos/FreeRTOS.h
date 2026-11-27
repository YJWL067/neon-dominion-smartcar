#pragma once
#include "../sil_core.h"
typedef int BaseType_t;
typedef unsigned int UBaseType_t;
typedef uint32_t TickType_t;
typedef void* TaskHandle_t;
typedef void (*TaskFunction_t)(void*);
#define pdPASS 1
#define pdFAIL 0
#define pdTRUE 1
#define pdFALSE 0
#define portTICK_PERIOD_MS 1
#define pdMS_TO_TICKS(ms) static_cast<TickType_t>(ms)
struct portMUX_TYPE { uint32_t owner; uint32_t count; };
#define portMUX_INITIALIZER_UNLOCKED {0, 0}
// Only one task runs at a time on the simulated core, so critical sections are no-ops.
#define portENTER_CRITICAL(mux) ((void)(mux))
#define portEXIT_CRITICAL(mux) ((void)(mux))
