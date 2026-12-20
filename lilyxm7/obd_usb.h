#pragma once

#include <stdint.h>

struct ObdMetric {
  const char* command;
  const char* label;
  uint32_t updatedAt;
  int value;
  bool received;
};

constexpr uint8_t OBD_METRIC_COUNT = 5;

void obdUsbInit();
void obdUsbTick();
const ObdMetric& obdMetric(uint8_t index);
bool obdFresh(const ObdMetric& metric);
uint32_t obdCoolantSamples();
const char* obdStatusText();
