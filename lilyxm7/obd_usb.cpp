#include "obd_usb.h"

#include <Arduino.h>
#include <freertos/FreeRTOS.h>
#include <freertos/semphr.h>
#include <freertos/task.h>
#include <string.h>
#include <usb/usb_host.h>

namespace {

constexpr uint32_t STALE_MS = 5000;
constexpr uint32_t ELM_CMD_TIMEOUT_MS = 1800;
constexpr uint32_t ELM_INIT_TIMEOUT_MS = 2500;
constexpr uint32_t POLL_GAP_MS = 120;

ObdMetric metrics[OBD_METRIC_COUNT] = {
    {"0105", "Refrig. C", 0, 0, false},
    {"010C", "Motor rpm", 0, 0, false},
    {"010D", "Vel. km/h", 0, 0, false},
    {"010F", "Admision C", 0, 0, false},
    {"0104", "Carga %", 0, 0, false},
};

enum class ChipType : uint8_t {
  UNKNOWN = 0,
  CH340,
  CP210X,
  FTDI,
  PL2303,
  CDC_ACM
};

enum class ElmState : uint8_t {
  WAIT_USB = 0,
  INIT_CHIP,
  SEND_AT,
  WAIT_AT,
  POLL_SEND,
  POLL_WAIT
};

// Estado compartido entre la tarea USB Host (Core 0) y loop() (Core 1)
SemaphoreHandle_t g_rxMutex = nullptr;
char g_rxRing[512];
size_t g_rxHead = 0;
size_t g_rxTail = 0;

usb_host_client_handle_t g_client = nullptr;
usb_device_handle_t g_dev = nullptr;
volatile bool g_devReady = false;
volatile bool g_needClose = false;
uint8_t g_devAddr = 0;
uint16_t g_vid = 0;
uint16_t g_pid = 0;
ChipType g_chip = ChipType::UNKNOWN;
uint8_t g_ifaceNum = 0;
uint8_t g_ctrlIfaceNum = 0;
uint8_t g_epIn = 0;
uint8_t g_epOut = 0;
uint16_t g_epInMps = 64;
uint16_t g_epOutMps = 64;

usb_transfer_t* g_inXfer = nullptr;
usb_transfer_t* g_outXfer = nullptr;
volatile bool g_outBusy = false;

// Estado del protocolo ELM327 en loop()
ElmState g_elmState = ElmState::WAIT_USB;
const uint32_t BAUD_LIST[] = {115200, 38400, 9600};
uint8_t g_baudIdx = 0;
const char* const INIT_CMDS[] = {
    "ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP6", "ATAT0", "ATST32", "0100"
};
constexpr uint8_t INIT_CMD_COUNT = sizeof(INIT_CMDS) / sizeof(INIT_CMDS[0]);
uint8_t g_initStep = 0;
uint8_t g_currentMetric = 0;
uint32_t g_stateAt = 0;
uint32_t g_coolantSamples = 0;

char g_respBuf[192];
size_t g_respLen = 0;
bool g_hostOk = false;
char g_statusText[40] = "OTG: iniciando...";
uint32_t g_lastUsbDiagMs = 0;

void pushRxBytes(const uint8_t* data, size_t len) {
  if (!g_rxMutex || len == 0) return;
  if (xSemaphoreTake(g_rxMutex, pdMS_TO_TICKS(10)) == pdTRUE) {
    for (size_t i = 0; i < len; ++i) {
      size_t next = (g_rxHead + 1) % sizeof(g_rxRing);
      if (next != g_rxTail) {
        g_rxRing[g_rxHead] = static_cast<char>(data[i]);
        g_rxHead = next;
      }
    }
    xSemaphoreGive(g_rxMutex);
  }
}

int popRxByte() {
  int ch = -1;
  if (!g_rxMutex) return -1;
  if (xSemaphoreTake(g_rxMutex, pdMS_TO_TICKS(5)) == pdTRUE) {
    if (g_rxTail != g_rxHead) {
      ch = static_cast<uint8_t>(g_rxRing[g_rxTail]);
      g_rxTail = (g_rxTail + 1) % sizeof(g_rxRing);
    }
    xSemaphoreGive(g_rxMutex);
  }
  return ch;
}

void clearRxRing() {
  if (!g_rxMutex) return;
  if (xSemaphoreTake(g_rxMutex, pdMS_TO_TICKS(10)) == pdTRUE) {
    g_rxHead = 0;
    g_rxTail = 0;
    xSemaphoreGive(g_rxMutex);
  }
}

const char* chipName(ChipType chip) {
  switch (chip) {
    case ChipType::CH340: return "CH340";
    case ChipType::CP210X: return "CP210x";
    case ChipType::FTDI: return "FTDI";
    case ChipType::PL2303: return "PL2303";
    case ChipType::CDC_ACM: return "CDC-ACM";
    default: return "Desconocido";
  }
}

ChipType detectChip(uint16_t vid, uint16_t pid, uint8_t devClass) {
  if (vid == 0x1A86 && (pid == 0x7523 || pid == 0x5523 || pid == 0x7522)) return ChipType::CH340;
  if (vid == 0x10C4 && (pid == 0xEA60 || pid == 0xEA70 || pid == 0xEA71)) return ChipType::CP210X;
  if (vid == 0x0403 && (pid == 0x6001 || pid == 0x6010 || pid == 0x6011 || pid == 0x6014 || pid == 0x6015)) return ChipType::FTDI;
  if (vid == 0x067B && (pid == 0x2303 || pid == 0x23A3 || pid == 0x23B3 || pid == 0x23C3)) return ChipType::PL2303;
  if (devClass == USB_CLASS_COMM || devClass == USB_CLASS_MISC) return ChipType::CDC_ACM;
  return ChipType::UNKNOWN;
}

void ctrlCb(usb_transfer_t* xfer) {
  // Transferencia de control síncrona usa semáforo en contexto
  SemaphoreHandle_t done = static_cast<SemaphoreHandle_t>(xfer->context);
  if (done) xSemaphoreGive(done);
}

bool sendControl(uint8_t bmRequestType, uint8_t bRequest, uint16_t wValue,
                 uint16_t wIndex, const uint8_t* data, uint16_t wLength) {
  if (!g_dev) return false;
  usb_transfer_t* xfer = nullptr;
  if (usb_host_transfer_alloc(sizeof(usb_setup_packet_t) + wLength, 0, &xfer) != ESP_OK) {
    return false;
  }
  SemaphoreHandle_t done = xSemaphoreCreateBinary();
  if (!done) {
    usb_host_transfer_free(xfer);
    return false;
  }

  auto* setup = reinterpret_cast<usb_setup_packet_t*>(xfer->data_buffer);
  setup->bmRequestType = bmRequestType;
  setup->bRequest = bRequest;
  setup->wValue = wValue;
  setup->wIndex = wIndex;
  setup->wLength = wLength;
  if (data && wLength > 0 && (bmRequestType & 0x80) == 0) {
    memcpy(xfer->data_buffer + sizeof(usb_setup_packet_t), data, wLength);
  }

  xfer->device_handle = g_dev;
  xfer->bEndpointAddress = 0;
  xfer->num_bytes = sizeof(usb_setup_packet_t) + wLength;
  xfer->callback = ctrlCb;
  xfer->context = done;

  bool ok = (usb_host_transfer_submit_control(g_client, xfer) == ESP_OK);
  if (ok) {
    ok = (xSemaphoreTake(done, pdMS_TO_TICKS(500)) == pdTRUE) &&
         (xfer->status == USB_TRANSFER_STATUS_COMPLETED);
  }
  vSemaphoreDelete(done);
  usb_host_transfer_free(xfer);
  return ok;
}

bool configureUartChip(uint32_t baud) {
  if (!g_devReady) return false;
  Serial.printf("[OBD-OTG] Configurando %s a %lu bps...\n",
                chipName(g_chip), static_cast<unsigned long>(baud));

  if (g_chip == ChipType::CH340) {
    uint16_t baudIndex = 0x6483; // 38400 por defecto (6MHz / 156)
    if (baud == 115200) baudIndex = 0xCC83;
    else if (baud == 9600) baudIndex = 0xB282;

    sendControl(0x40, 0xA1, 0x0000, 0x0000, nullptr, 0);
    bool ok = sendControl(0x40, 0x9A, 0x1312, baudIndex, nullptr, 0);
    sendControl(0x40, 0x9A, 0x2518, 0x00C3, nullptr, 0); // 8N1 + RX/TX
    sendControl(0x40, 0xA4, 0x009F, 0x0000, nullptr, 0); // DTR/RTS
    return ok;
  }

  if (g_chip == ChipType::CP210X) {
    uint8_t br[4] = {
        static_cast<uint8_t>(baud & 0xFF),
        static_cast<uint8_t>((baud >> 8) & 0xFF),
        static_cast<uint8_t>((baud >> 16) & 0xFF),
        static_cast<uint8_t>((baud >> 24) & 0xFF),
    };
    sendControl(0x41, 0x00, 0x0001, g_ifaceNum, nullptr, 0);     // IFC_ENABLE
    bool ok = sendControl(0x41, 0x1E, 0x0000, g_ifaceNum, br, 4); // SET_BAUDRATE
    sendControl(0x41, 0x03, 0x0800, g_ifaceNum, nullptr, 0);     // 8N1
    sendControl(0x41, 0x07, 0x0303, g_ifaceNum, nullptr, 0);     // DTR+RTS
    return ok;
  }

  if (g_chip == ChipType::FTDI) {
    uint16_t div = 78; // 3000000 / 38400
    if (baud == 115200) div = 26;
    else if (baud == 9600) div = 312;
    sendControl(0x40, 0x00, 0x0000, 0, nullptr, 0);      // Reset
    bool ok = sendControl(0x40, 0x03, div, 0, nullptr, 0); // Baud
    sendControl(0x40, 0x04, 0x0008, 0, nullptr, 0);      // 8N1
    sendControl(0x40, 0x01, 0x0303, 0, nullptr, 0);      // DTR+RTS
    return ok;
  }

  // PL2303 y CDC-ACM estándar
  uint8_t lineCoding[7] = {
      static_cast<uint8_t>(baud & 0xFF),
      static_cast<uint8_t>((baud >> 8) & 0xFF),
      static_cast<uint8_t>((baud >> 16) & 0xFF),
      static_cast<uint8_t>((baud >> 24) & 0xFF),
      0x00, // 1 stop bit
      0x00, // No parity
      0x08  // 8 data bits
  };
  bool ok = sendControl(0x21, 0x20, 0x0000, g_ctrlIfaceNum, lineCoding, 7);
  sendControl(0x21, 0x22, 0x0003, g_ctrlIfaceNum, nullptr, 0); // DTR+RTS
  return ok;
}

void inCb(usb_transfer_t* xfer) {
  if (xfer->status == USB_TRANSFER_STATUS_COMPLETED && xfer->actual_num_bytes > 0) {
    const uint8_t* buf = xfer->data_buffer;
    size_t len = static_cast<size_t>(xfer->actual_num_bytes);
    if (g_chip == ChipType::FTDI) {
      // FTDI antepone 2 bytes de estado de módem en cada paquete IN
      if (len > 2) pushRxBytes(buf + 2, len - 2);
    } else {
      pushRxBytes(buf, len);
    }
  }
  if (g_devReady && g_dev && !g_needClose &&
      xfer->status != USB_TRANSFER_STATUS_CANCELED) {
    usb_host_transfer_submit(xfer);
  }
}

void outCb(usb_transfer_t* xfer) {
  (void)xfer;
  g_outBusy = false;
}

bool sendRawUsb(const char* text) {
  if (!g_devReady || !g_outXfer || g_outBusy) return false;
  size_t len = strlen(text);
  if (len == 0 || len > g_epOutMps) return false;
  memcpy(g_outXfer->data_buffer, text, len);
  g_outXfer->num_bytes = len;
  g_outBusy = true;
  if (usb_host_transfer_submit(g_outXfer) != ESP_OK) {
    g_outBusy = false;
    return false;
  }
  return true;
}

bool findEndpoints(const usb_config_desc_t* cfg) {
  int offset = 0;
  const uint8_t* raw = reinterpret_cast<const uint8_t*>(cfg);
  uint16_t total = cfg->wTotalLength;
  uint8_t curIface = 0;
  uint8_t curAlt = 0;
  bool foundCtrl = false;
  uint8_t bestIn = 0, bestOut = 0, bestIface = 0;
  uint16_t bestInMps = 64, bestOutMps = 64;

  while (offset + 2 <= total) {
    uint8_t bLen = raw[offset];
    uint8_t bType = raw[offset + 1];
    if (bLen == 0) break;

    if (bType == USB_B_DESCRIPTOR_TYPE_INTERFACE && bLen >= 9) {
      const auto* iface = reinterpret_cast<const usb_intf_desc_t*>(raw + offset);
      curIface = iface->bInterfaceNumber;
      curAlt = iface->bAlternateSetting;
      if (!foundCtrl && iface->bInterfaceClass == USB_CLASS_COMM) {
        g_ctrlIfaceNum = curIface;
        foundCtrl = true;
      }
    } else if (bType == USB_B_DESCRIPTOR_TYPE_ENDPOINT && bLen >= 7 && curAlt == 0) {
      const auto* ep = reinterpret_cast<const usb_ep_desc_t*>(raw + offset);
      uint8_t xferType = ep->bmAttributes & USB_BM_ATTRIBUTES_XFERTYPE_MASK;
      if (xferType == USB_BM_ATTRIBUTES_XFER_BULK) {
        if (ep->bEndpointAddress & 0x80) {
          if (!bestIn) {
            bestIn = ep->bEndpointAddress;
            bestInMps = ep->wMaxPacketSize ? ep->wMaxPacketSize : 64;
            bestIface = curIface;
          }
        } else {
          if (!bestOut) {
            bestOut = ep->bEndpointAddress;
            bestOutMps = ep->wMaxPacketSize ? ep->wMaxPacketSize : 64;
            bestIface = curIface;
          }
        }
      }
    }
    offset += bLen;
  }

  if (!bestIn || !bestOut) return false;
  g_ifaceNum = bestIface;
  if (!foundCtrl) g_ctrlIfaceNum = bestIface;
  g_epIn = bestIn;
  g_epOut = bestOut;
  g_epInMps = bestInMps;
  g_epOutMps = bestOutMps;
  return true;
}

void closeUsbDevice() {
  g_devReady = false;
  g_outBusy = false;
  if (g_inXfer) {
    usb_host_transfer_free(g_inXfer);
    g_inXfer = nullptr;
  }
  if (g_outXfer) {
    usb_host_transfer_free(g_outXfer);
    g_outXfer = nullptr;
  }
  if (g_dev) {
    usb_host_interface_release(g_client, g_dev, g_ifaceNum);
    if (g_ctrlIfaceNum != g_ifaceNum) {
      usb_host_interface_release(g_client, g_dev, g_ctrlIfaceNum);
    }
    usb_host_device_close(g_client, g_dev);
    g_dev = nullptr;
  }
  g_needClose = false;
  Serial.println("[OBD-OTG] Dispositivo USB desconectado.");
}

void openUsbDevice(uint8_t addr) {
  if (g_dev) closeUsbDevice();
  if (usb_host_device_open(g_client, addr, &g_dev) != ESP_OK) {
    Serial.println("[OBD-OTG] Error al abrir dispositivo USB.");
    return;
  }

  const usb_device_desc_t* devDesc = nullptr;
  const usb_config_desc_t* cfgDesc = nullptr;
  if (usb_host_get_device_descriptor(g_dev, &devDesc) != ESP_OK ||
      usb_host_get_active_config_descriptor(g_dev, &cfgDesc) != ESP_OK) {
    Serial.println("[OBD-OTG] No se pudo leer descriptor USB.");
    usb_host_device_close(g_client, g_dev);
    g_dev = nullptr;
    return;
  }

  g_vid = devDesc->idVendor;
  g_pid = devDesc->idProduct;
  g_chip = detectChip(g_vid, g_pid, devDesc->bDeviceClass);

  if (!findEndpoints(cfgDesc)) {
    Serial.printf("[OBD-OTG] USB %04X:%04X sin endpoints Bulk IN/OUT.\n", g_vid, g_pid);
    usb_host_device_close(g_client, g_dev);
    g_dev = nullptr;
    return;
  }

  if (g_chip == ChipType::UNKNOWN) {
    // Fallback a CDC-ACM si tiene endpoints bulk serie
    g_chip = ChipType::CDC_ACM;
  }

  if (g_ctrlIfaceNum != g_ifaceNum) {
    usb_host_interface_claim(g_client, g_dev, g_ctrlIfaceNum, 0);
  }
  if (usb_host_interface_claim(g_client, g_dev, g_ifaceNum, 0) != ESP_OK) {
    Serial.println("[OBD-OTG] No se pudo reclamar interfaz USB.");
    usb_host_device_close(g_client, g_dev);
    g_dev = nullptr;
    return;
  }

  if (usb_host_transfer_alloc(g_epInMps, 0, &g_inXfer) != ESP_OK ||
      usb_host_transfer_alloc(g_epOutMps, 0, &g_outXfer) != ESP_OK) {
    Serial.println("[OBD-OTG] Sin memoria para transferencias USB.");
    closeUsbDevice();
    return;
  }

  g_inXfer->device_handle = g_dev;
  g_inXfer->bEndpointAddress = g_epIn;
  g_inXfer->num_bytes = g_epInMps;
  g_inXfer->callback = inCb;
  g_inXfer->context = nullptr;

  g_outXfer->device_handle = g_dev;
  g_outXfer->bEndpointAddress = g_epOut;
  g_outXfer->callback = outCb;
  g_outXfer->context = nullptr;

  g_devReady = true;
  Serial.printf("[OBD-OTG] Conectado VID=%04X PID=%04X (%s) EP_IN=0x%02X EP_OUT=0x%02X\n",
                g_vid, g_pid, chipName(g_chip), g_epIn, g_epOut);

  if (usb_host_transfer_submit(g_inXfer) != ESP_OK) {
    Serial.println("[OBD-OTG] Error al iniciar lectura USB IN.");
    closeUsbDevice();
  }
}

void clientEventCb(const usb_host_client_event_msg_t* event, void* arg) {
  (void)arg;
  if (event->event == USB_HOST_CLIENT_EVENT_NEW_DEV) {
    g_devAddr = event->new_dev.address;
    openUsbDevice(g_devAddr);
  } else if (event->event == USB_HOST_CLIENT_EVENT_DEV_GONE) {
    g_needClose = true;
  }
}

void usbHostTask(void* arg) {
  (void)arg;
  const usb_host_client_config_t clientCfg = {
      .is_synchronous = false,
      .max_num_event_msg = 5,
      .async = {
          .client_event_callback = clientEventCb,
          .callback_arg = nullptr,
      },
  };
  if (usb_host_client_register(&clientCfg, &g_client) != ESP_OK) {
    Serial.println("[OBD-OTG] Error al registrar cliente USB Host.");
    vTaskDelete(nullptr);
    return;
  }

  while (true) {
    uint32_t flags = 0;
    usb_host_lib_handle_events(pdMS_TO_TICKS(10), &flags);
    usb_host_client_handle_events(g_client, pdMS_TO_TICKS(10));
    if (g_needClose) closeUsbDevice();
  }
}

int nibble(char c) {
  if (c >= '0' && c <= '9') return c - '0';
  if (c >= 'A' && c <= 'F') return c - 'A' + 10;
  return -1;
}

int byteAt(const char* text) {
  const int hi = nibble(text[0]);
  const int lo = nibble(text[1]);
  return (hi < 0 || lo < 0) ? -1 : (hi * 16 + lo);
}

bool parseElmHexResponse(uint8_t metricIdx, const char* raw) {
  ObdMetric& metric = metrics[metricIdx];
  const char* pidHex = metric.command + 2; // ej. "05", "0C"
  const bool isRpm = (metricIdx == 1);
  const size_t expectedHexLen = isRpm ? 8 : 6;

  // Normaliza quitando espacios/CR/LF a mayúsculas y busca "41<PID>"
  char clean[128];
  size_t clen = 0;
  for (size_t i = 0; raw[i] != '\0' && clen < sizeof(clean) - 1; ++i) {
    char c = raw[i];
    if (c >= 'a' && c <= 'f') c -= 32;
    if ((c >= '0' && c <= '9') || (c >= 'A' && c <= 'F')) {
      clean[clen++] = c;
    }
  }
  clean[clen] = '\0';

  char prefix[5] = {'4', '1', pidHex[0], pidHex[1], '\0'};
  const char* pos = strstr(clean, prefix);
  if (!pos || strlen(pos) < expectedHexLen) return false;

  const int a = byteAt(pos + 4);
  const int b = isRpm ? byteAt(pos + 6) : 0;
  if (a < 0 || b < 0) return false;

  switch (metricIdx) {
    case 0:
      ++g_coolantSamples;
      metric.value = a - 40;
      break;
    case 1: metric.value = (a * 256 + b) / 4; break;
    case 2: metric.value = a; break;
    case 3: metric.value = a - 40; break;
    case 4: metric.value = (a * 100 + 127) / 255; break;
  }
  metric.received = true;
  metric.updatedAt = millis();
  return true;
}

bool readUntilPrompt() {
  int ch;
  while ((ch = popRxByte()) >= 0) {
    char c = static_cast<char>(ch);
    if (c == '>') {
      g_respBuf[g_respLen] = '\0';
      return true;
    }
    if (g_respLen < sizeof(g_respBuf) - 1) {
      g_respBuf[g_respLen++] = c;
    }
  }
  return false;
}

} // namespace

void obdUsbInit() {
  g_rxMutex = xSemaphoreCreateMutex();
  const usb_host_config_t hostCfg = {
      .skip_phy_setup = false,
      .intr_flags = ESP_INTR_FLAG_LEVEL1,
  };
  esp_err_t err = usb_host_install(&hostCfg);
  if (err != ESP_OK) {
    g_hostOk = false;
    snprintf(g_statusText, sizeof(g_statusText), "OTG: error host (%d)", static_cast<int>(err));
    Serial.printf("[OBD-OTG] Error usb_host_install: %d\n", static_cast<int>(err));
    return;
  }
  g_hostOk = true;
  snprintf(g_statusText, sizeof(g_statusText), "OTG: esperando USB...");
  Serial.println("[OBD-OTG] USB Host OTG iniciado. Conecta el ELM327 en el USB derecho.");
  xTaskCreatePinnedToCore(usbHostTask, "usb_host_elm", 4096, nullptr, 5, nullptr, 0);
}

void obdUsbTick() {
  const uint32_t now = millis();
  if (!g_hostOk) {
    if (now - g_lastUsbDiagMs >= 3000) {
      g_lastUsbDiagMs = now;
      Serial.printf("[USB-DER] %s (host_ok=0)\n", g_statusText);
    }
    return;
  }
  if (!g_devReady) {
    if (g_elmState != ElmState::WAIT_USB) {
      g_elmState = ElmState::WAIT_USB;
      g_baudIdx = 0;
      g_initStep = 0;
      clearRxRing();
    }
    snprintf(g_statusText, sizeof(g_statusText), "OTG: sin USB en puerto der.");
    if (now - g_lastUsbDiagMs >= 3000) {
      g_lastUsbDiagMs = now;
      Serial.println("[USB-DER] host_ok=1 dev_ready=0 | Sin dispositivo USB (revisar 5V VBUS / OTG)");
    }
    return;
  }

  switch (g_elmState) {
    case ElmState::WAIT_USB:
      g_elmState = ElmState::INIT_CHIP;
      g_stateAt = now;
      break;

    case ElmState::INIT_CHIP:
      if (now - g_stateAt < 250) return; // Espera estabilización tras enumerar
      configureUartChip(BAUD_LIST[g_baudIdx]);
      clearRxRing();
      g_initStep = 0;
      g_elmState = ElmState::SEND_AT;
      g_stateAt = now;
      break;

    case ElmState::SEND_AT: {
      if (now - g_stateAt < 100) return;
      char cmd[16];
      snprintf(cmd, sizeof(cmd), "%s\r", INIT_CMDS[g_initStep]);
      g_respLen = 0;
      if (sendRawUsb(cmd)) {
        snprintf(g_statusText, sizeof(g_statusText), "OTG:%04X:%04X -> %s",
                 g_vid, g_pid, INIT_CMDS[g_initStep]);
        Serial.printf("[OBD-OTG] >> %s\n", INIT_CMDS[g_initStep]);
        g_elmState = ElmState::WAIT_AT;
        g_stateAt = now;
      }
      break;
    }

    case ElmState::WAIT_AT:
      if (readUntilPrompt()) {
        Serial.printf("[OBD-OTG] << %s\n", g_respBuf);
        if (g_initStep == 0 &&
            !strstr(g_respBuf, "ELM") &&
            !strstr(g_respBuf, "OK") &&
            !strstr(g_respBuf, "OBD") &&
            !strstr(g_respBuf, "VLINKER") &&
            !strstr(g_respBuf, "STN")) {
          // Respuesta rara (baudios incorrectos); intenta siguiente velocidad
          g_baudIdx = (g_baudIdx + 1) % (sizeof(BAUD_LIST) / sizeof(BAUD_LIST[0]));
          g_elmState = ElmState::INIT_CHIP;
          g_stateAt = now;
          return;
        }
        ++g_initStep;
        if (g_initStep >= INIT_CMD_COUNT) {
          snprintf(g_statusText, sizeof(g_statusText), "ELM327 OK (%s)", chipName(g_chip));
          Serial.println("[OBD-OTG] ELM327 listo (ISO 15765-4 CAN 500k). Leyendo PIDs...");
          g_currentMetric = 0;
          g_elmState = ElmState::POLL_SEND;
        } else {
          g_elmState = ElmState::SEND_AT;
        }
        g_stateAt = now;
      } else if (now - g_stateAt >= ELM_INIT_TIMEOUT_MS) {
        Serial.printf("[OBD-OTG] Timeout en %s a %lu bps.\n",
                      INIT_CMDS[g_initStep],
                      static_cast<unsigned long>(BAUD_LIST[g_baudIdx]));
        g_baudIdx = (g_baudIdx + 1) % (sizeof(BAUD_LIST) / sizeof(BAUD_LIST[0]));
        g_elmState = ElmState::INIT_CHIP;
        g_stateAt = now;
      }
      break;

    case ElmState::POLL_SEND: {
      if (now - g_stateAt < POLL_GAP_MS) return;
      char cmd[12];
      snprintf(cmd, sizeof(cmd), "%s\r", metrics[g_currentMetric].command);
      g_respLen = 0;
      if (sendRawUsb(cmd)) {
        g_elmState = ElmState::POLL_WAIT;
        g_stateAt = now;
      }
      break;
    }

    case ElmState::POLL_WAIT:
      if (readUntilPrompt()) {
        if (parseElmHexResponse(g_currentMetric, g_respBuf)) {
          Serial.printf("[OBD-OTG] %s = %d\n",
                        metrics[g_currentMetric].label,
                        metrics[g_currentMetric].value);
        } else {
          Serial.printf("[OBD-OTG] %s sin dato (%s)\n",
                        metrics[g_currentMetric].command, g_respBuf);
        }
        g_currentMetric = (g_currentMetric + 1) % OBD_METRIC_COUNT;
        g_elmState = ElmState::POLL_SEND;
        g_stateAt = now;
      } else if (now - g_stateAt >= ELM_CMD_TIMEOUT_MS) {
        Serial.printf("[OBD-OTG] Timeout PID %s\n", metrics[g_currentMetric].command);
        g_currentMetric = (g_currentMetric + 1) % OBD_METRIC_COUNT;
        g_elmState = ElmState::POLL_SEND;
        g_stateAt = now;
      }
      break;
  }
}

const ObdMetric& obdMetric(uint8_t index) { return metrics[index]; }

bool obdFresh(const ObdMetric& metric) {
  return metric.received && millis() - metric.updatedAt < STALE_MS;
}

uint32_t obdCoolantSamples() { return g_coolantSamples; }

const char* obdStatusText() { return g_statusText; }
