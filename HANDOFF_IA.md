# Notas de estado y traspaso para IA (`lilyxm7` + `panelwin`)

**Última actualización:** 2026-12-19 08:25 (GMT-6)
**Vehículo objetivo:** Suzuki Grand Vitara 2008 V6 2.7 L (motor N27A, protocolo confirmado **ISO 15765-4 CAN 11-bit 500 kbps**, `ATSP6`, pines OBD-II 6 CAN-H / 14 CAN-L).

---

## 1. Qué SÍ funciona y está verificado al 100 %

1. **Adaptador OBD-II real (`Vgate vLinker FS USB`):**
   - El adaptador azul/naranja anterior (etiqueta `V1.5`, pero `ATZ` respondía `ELM327 v2.1`) era un clon incompatible y **no conectaba** con la Vitara 2008 (`UNABLE TO CONNECT` en todos los protocolos `ATSP0`/`3`/`4`/`5`/`6`/`7`).
   - El usuario compró un **Vgate vLinker FS USB** (`VID_0403&PID_6015`, chip **FTDI FT231X**, driver `USB Serial Port (COM6)` en Windows, baudios por defecto **`115200`**).
   - **Verificado en campo:** El **vLinker FS + el adaptador USB-C OTG** conectados a la laptop Windows **sí leen correctamente la Suzuki Grand Vitara 2008** con `panelwin`.
   - Esto confirma que **el puerto OBD-II de la Vitara, el vLinker FS USB y el adaptador USB-C OTG están 100 % funcionales**.

2. **Aplicación de escritorio Windows (`panelwin/`):**
   - Ubicación: `panelwin/` (Backend **Python 3.15** sin dependencias pip externas usando Win32 `ctypes` en `panelwin/backend/win_serial.py`, lógica Vitara en `panelwin/backend/vitara_obd.py`, servidor HTTP en `panelwin/backend/server.py` puerto `127.0.0.1:8788`).
   - Frontend **Vue 3 + Wails v2.17.1** (`panelwin/main.go`, `panelwin/app.go`, `panelwin/frontend/src/App.vue`, `panelwin/frontend/src/style.css`).
   - Ejecutable compilado: `panelwin/build/bin/panelwin.exe`.
   - Incluye: ventana sin marco con controles nativos (`MinimizeWindow`, `ToggleMaximizeWindow`, `CloseWindow`), icono estilo **Hyper Light Drifter** (`panelwin/build/appicon.png`, `panelwin/build/windows/icon.ico`), tema **Light por defecto con botón toggle a Dark**, gauges de Refrigerante (`0105`) y RPM (`010C`), curva térmica, sensores V6 Banco 1/2 (`STFT`/`LTFT`), escáner DTC (`03`/`07`/`04`), terminal AT y modo simulador (`SIM VITARA`).

3. **Puerto USB-C derecho de la placa LAFVIN ESP32-S3 (`303A:1001`):**
   - En sesiones previas (`logs/carga_esp32_20261217-103943-53612.log` y `logs/panel_usb-20261217-093015-39268.log`), el USB-C derecho funcionó correctamente como dispositivo `303A:1001` (`COM4`) para compilar y flashear, lo que demuestra que sus pines físicos (`D+`, `D-`, `VBUS IN`, `GND`) funcionan en modo dispositivo.

---

## 2. Qué NO funciona todavía (Bloqueo actual y prioridad URGENTE)

**Objetivo urgente del usuario:** Que la placa **LAFVIN "Retro Game Emulator" (ESP32-S3)** lea la Vitara **conectando el `Vgate vLinker FS USB` directo al puerto USB-C derecho por OTG (sin laptop en medio)**, y sin comprar módulos CAN extra si no es necesario.

### Estado exacto del firmware (`lilyxm7/`):
1. **Cambios ya escritos y compilados (`build_real/`, aún NO flasheados a la placa):**
   - `lilyxm7/obd_usb.cpp` fue reescrito de `HWCDC` (modo dispositivo para puente PC) a **ESP32-S3 USB Host (`usb/usb_host.h`)** con soporte para `FTDI` (`0403:6015` incluido), `CH340`, `CP210x`, `PL2303` y `CDC-ACM`, probando **`115200` baudios primero** (velocidad del vLinker FS), secuencia `ATZ -> ATE0 -> ATL0 -> ATS0 -> ATH0 -> ATSP6 -> ATAT0 -> ATST32 -> 0100 -> 0105/010C/010D/010F/0104`.
   - `lilyxm7/lilyxm7.ino` ahora imprime versión y fecha de compilación (`lilyxm7 v2.0-OTG - OBD-II Vitara`).
   - `lilyxm7/obd_usb.cpp` y `lilyxm7/ui_lily.cpp` muestran el estado del USB derecho en pantalla (`obdStatusText()`) y en `Serial` (`COM3`) cada 3 s con `[USB-DER] host_ok=... dev_ready=...`.
2. **Por qué la placa sigue corriendo la versión anterior (sin `[USB-DER]` ni `115200` primero):**
   - Al intentar flashear en `COM3` (`10C4:EA60`), falló con **`Acceso denegado`** porque el usuario tenía abierto el monitor serial de `placa.bat` (opción `[3]`) en `COM3`.
   - El último log real de la placa (`08:19:29`) mostraba todavía `lilyxm7 v1.0 - OBD-II Vitara` y `[OBD-OTG] USB Host OTG iniciado. Conecta el ELM327 en el USB derecho.` sin ningún evento `NEW_DEV`.

3. **Sospecha principal de hardware en la placa LAFVIN ESP32-S3:**
   - Aun con `v2.0-OTG` flasheado, si el USB-C derecho de esta placa LAFVIN tiene un diodo de entrada en `VBUS` y **no entrega 5 V hacia afuera en modo Host**, el chip FTDI (`0403:6015`) del vLinker FS (que es *bus-powered* por los 5 V del USB, no por los 12 V del OBD-II) nunca encenderá y `dev_ready` seguirá en `0`.
   - **Importante investigar/verificar para la siguiente IA:**
     1. Flashear `lilyxm7 v2.0-OTG` en `COM3` (pidiendo cerrar el monitor `placa.bat`) y confirmar qué imprime `[USB-DER]`.
     2. Verificar si el puerto USB-C derecho de esta LAFVIN entrega 5 V en VBUS o requiere **cable OTG en Y con inyección de 5 V / hub alimentado** (o si algún GPIO de la placa habilita un MOSFET/switch de `VBUS_EN`, o si `usb_host_install` necesita algún flag o configuración de pines `GPIO 19/20` / `USB PHY` distinta en `esp32:esp32 4.0.0`).
     3. Probar también si al encender el vLinker FS con 5 V externos (OTG en Y) el `FT231X` (`0403:6015`) enumera y responde `ATZ` a `115200` bps en `obd_usb.cpp` (revisar que `FT231X` acepte el comando de baudios `0x40, 0x03, 26, 0` o requiera `0x40, 0x03, 0x001A, 0` / sub-divisor en `wIndex` para `FT231X`).

---

## 3. Archivos clave del repo
- Firmware ESP32-S3: `lilyxm7/lilyxm7.ino`, `lilyxm7/obd_usb.h`, `lilyxm7/obd_usb.cpp`, `lilyxm7/ui_lily.cpp`, `lilyxm7/board_config.h`
- Herramientas de carga/monitor: `placa.bat`, `tools/cargar_placa.ps1`
- Escáner rápido de consola PC: `tools/escaner_pc.ps1`
- App escritorio Windows (Python + Vue 3 + Wails): `panelwin/` -> `panelwin/build/bin/panelwin.exe`
