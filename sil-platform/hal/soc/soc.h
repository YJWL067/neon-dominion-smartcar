#pragma once
#include <stdint.h>
uint32_t sil_reg_read(uint32_t address);
void sil_reg_write(uint32_t address, uint32_t value);
#define REG_READ(addr) sil_reg_read(static_cast<uint32_t>(addr))
#define REG_WRITE(addr, val) sil_reg_write(static_cast<uint32_t>(addr), static_cast<uint32_t>(val))
