"""OBD-II diagnostic engine tailored for 2008 Suzuki Grand Vitara 2.7L V6 (N27A)."""

from __future__ import annotations

from collections import deque
import math
import re
import threading
import time
from typing import Any

from win_serial import WinSerial, list_com_ports

VITARA_DTC_DICT: dict[str, str] = {
    "P0101": "Rango/rendimiento sensor MAF (flujo de aire)",
    "P0102": "Señal baja sensor MAF",
    "P0103": "Señal alta sensor MAF",
    "P0112": "Señal baja sensor IAT (temperatura admisión)",
    "P0113": "Señal alta sensor IAT (temperatura admisión)",
    "P0115": "Mal funcionamiento circuito sensor ECT (refrigerante)",
    "P0117": "Señal baja sensor temperatura refrigerante (ECT)",
    "P0118": "Señal alta sensor temperatura refrigerante (ECT)",
    "P0125": "Temperatura refrigerante insuficiente para lazo cerrado",
    "P0128": "Termostato: temperatura por debajo del umbral de regulación",
    "P0131": "Sensor O2 Banco 1 Sensor 1 voltaje bajo",
    "P0135": "Calefactor sensor O2 Banco 1 Sensor 1",
    "P0151": "Sensor O2 Banco 2 Sensor 1 voltaje bajo",
    "P0155": "Calefactor sensor O2 Banco 2 Sensor 1",
    "P0171": "Sistema demasiado pobre (Banco 1)",
    "P0172": "Sistema demasiado rico (Banco 1)",
    "P0174": "Sistema demasiado pobre (Banco 2)",
    "P0175": "Sistema demasiado rico (Banco 2)",
    "P0300": "Falla de encendido múltiple/aleatoria detectada (Misfire)",
    "P0301": "Falla de encendido cilindro 1",
    "P0302": "Falla de encendido cilindro 2",
    "P0303": "Falla de encendido cilindro 3",
    "P0304": "Falla de encendido cilindro 4",
    "P0305": "Falla de encendido cilindro 5",
    "P0306": "Falla de encendido cilindro 6",
    "P0335": "Sensor posición cigüeñal (CKP)",
    "P0340": "Sensor posición árbol de levas (CMP Banco 1)",
    "P0345": "Sensor posición árbol de levas (CMP Banco 2)",
    "P0420": "Eficiencia catalizador por debajo del umbral (Banco 1)",
    "P0430": "Eficiencia catalizador por debajo del umbral (Banco 2)",
    "P0442": "Fuga pequeña sistema EVAP",
    "P0455": "Fuga grande sistema EVAP / tapón gasolina",
    "P0505": "Control de marcha mínima (IAC / cuerpo aceleración)",
}


def thermal_zone(temp_c: int | None) -> str:
    if temp_c is None:
        return "SIN SEÑAL"
    if temp_c <= 59:
        return "MOTOR FRIO"
    if temp_c <= 79:
        return "CALENTANDO"
    if temp_c <= 97:
        return "OPTIMO"
    if temp_c <= 107:
        return "TEMP ALTA"
    return "PELIGRO"


def decode_dtc_pair(b1: int, b2: int) -> str | None:
    if b1 == 0 and b2 == 0:
        return None
    prefixes = ("P", "C", "B", "U")
    prefix = prefixes[(b1 >> 6) & 0x03]
    d1 = (b1 >> 4) & 0x03
    d2 = b1 & 0x0F
    d3 = (b2 >> 4) & 0x0F
    d4 = b2 & 0x0F
    return f"{prefix}{d1}{d2:X}{d3:X}{d4:X}"


def parse_dtcs_from_hex(raw: str, mode_prefix: str) -> list[dict[str, str]]:
    clean = re.sub(r"[^0-9A-F]", "", raw.upper())
    idx = clean.find(mode_prefix)
    if idx < 0:
        return []
    payload = clean[idx + 2 :]
    # En CAN 11-bit a veces viene el conteo o directamente pares de 2 bytes
    if len(payload) % 4 == 2:
        payload = payload[2:]
    codes: list[dict[str, str]] = []
    seen: set[str] = set()
    for i in range(0, len(payload) - 3, 4):
        b1 = int(payload[i : i + 2], 16)
        b2 = int(payload[i + 2 : i + 4], 16)
        code = decode_dtc_pair(b1, b2)
        if code and code not in seen:
            seen.add(code)
            codes.append(
                {
                    "code": code,
                    "desc": VITARA_DTC_DICT.get(
                        code, "Código OBD-II genérico/fabricante Suzuki"
                    ),
                }
            )
    return codes


class VitaraObdManager:
    """Thread-safe OBD-II scanner & simulator for 2008 Suzuki Grand Vitara 2.7L."""

    def __init__(self) -> None:
        self._lock = threading.RLock()
        self._serial: WinSerial | None = None
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None

        self.connected = False
        self.sim_mode = False
        self.port = ""
        self.baudrate = 0
        self.adapter_id = ""
        self.protocol = "ISO 15765-4 CAN (11-bit 500k)"
        self.ecu_online = False
        self.status_text = "DESCONECTADO // CONECTA VLINKER FS USB"
        self.vin = "--"
        self.mil_on = False
        self.dtc_count = 0
        self.confirmed_dtcs: list[dict[str, str]] = []
        self.pending_dtcs: list[dict[str, str]] = []
        self.logs: deque[dict[str, str]] = deque(maxlen=120)
        self.temp_history: deque[dict[str, Any]] = deque(maxlen=90)
        self._sim_start = time.monotonic()

        self.metrics: dict[str, Any] = {
            "coolant_c": None,
            "rpm": None,
            "speed_kmh": None,
            "load_pct": None,
            "iat_c": None,
            "tps_pct": None,
            "timing_deg": None,
            "maf_gs": None,
            "stft_b1": None,
            "ltft_b1": None,
            "stft_b2": None,
            "ltft_b2": None,
            "battery_v": None,
            "thermal_zone": "SIN SEÑAL",
            "updated_at": None,
        }

        self._log("SYS", "PanelWin listo para Suzuki Grand Vitara 2008 V6 2.7L (N27A).")

    def _log(self, tag: str, msg: str) -> None:
        ts = time.strftime("%H:%M:%S")
        with self._lock:
            self.logs.append({"ts": ts, "tag": tag, "msg": msg})

    def get_ports(self) -> list[dict[str, str]]:
        return list_com_ports()

    def connect(self, port: str, baudrate: int = 0) -> dict[str, Any]:
        self.disconnect()
        port = port.strip().upper()
        if not port:
            raise ValueError("Especifica un puerto COM válido.")

        bauds = [baudrate] if baudrate > 0 else [115200, 38400, 57600, 9600]
        selected_serial: WinSerial | None = None
        selected_baud = 0
        adapter_name = ""

        for b in bauds:
            self._log("USB", f"Probando {port} a {b} bps...")
            try:
                sp = WinSerial(port, baudrate=b, timeout_ms=120)
                time.sleep(0.15)
                resp = sp.ask_elm("ATZ", timeout_s=1.8)
                if any(tok in resp.upper() for tok in ("ELM327", "STN", "OBDLINK", "VLINKER", "OK")):
                    selected_serial = sp
                    selected_baud = b
                    adapter_name = resp.splitlines()[-1].strip() if resp else "ELM327/vLinker"
                    break
                sp.close()
            except OSError as exc:
                self._log("USB", f"{port}@{b}: {exc}")

        if not selected_serial:
            raise RuntimeError(
                f"No respondió el adaptador OBD en {port}. Verifica cable USB y puerto."
            )

        with self._lock:
            self._serial = selected_serial
            self.port = port
            self.baudrate = selected_baud
            self.adapter_id = adapter_name
            self.connected = True
            self.sim_mode = False
            self.status_text = f"ENLAZADO {port} ({adapter_name})"

        self._log("OBD", f"Adaptador detectado: {adapter_name} en {port} @ {selected_baud} bps")
        self._init_vitara_protocol()
        self._start_worker()
        return self.get_state()

    def _init_vitara_protocol(self) -> None:
        with self._lock:
            sp = self._serial
        if not sp:
            return

        for cmd in ("ATE0", "ATL0", "ATS0", "ATH0", "ATSP6", "ATAT0", "ATST32"):
            resp = sp.ask_elm(cmd, timeout_s=1.2)
            self._log("AT", f"{cmd} -> {resp or 'OK'}")

        r0100 = sp.ask_elm("0100", timeout_s=3.5)
        self._log("ECU", f"0100 (ATSP6) -> {r0100}")
        if "4100" not in re.sub(r"[^0-9A-F]", "", r0100.upper()):
            self._log("ECU", "ATSP6 sin 4100, intentando ATSP0 automático...")
            sp.ask_elm("ATSP0", timeout_s=1.2)
            r0100 = sp.ask_elm("0100", timeout_s=5.0)
            self._log("ECU", f"0100 (ATSP0) -> {r0100}")

        proto = sp.ask_elm("ATDP", timeout_s=1.0)
        with self._lock:
            if proto:
                self.protocol = proto
            self.ecu_online = "4100" in re.sub(r"[^0-9A-F]", "", r0100.upper())
            self.status_text = (
                f"ECU ONLINE // {self.protocol}"
                if self.ecu_online
                else "ADAPTADOR OK // ESPERANDO LLAVE EN ON"
            )

    def disconnect(self) -> dict[str, Any]:
        self._stop_event.set()
        if self._thread and self._thread.is_alive():
            self._thread.join(timeout=1.5)
        self._thread = None
        self._stop_event.clear()

        with self._lock:
            if self._serial:
                self._serial.close()
                self._serial = None
            self.connected = False
            self.sim_mode = False
            self.ecu_online = False
            self.port = ""
            self.baudrate = 0
            self.adapter_id = ""
            self.status_text = "DESCONECTADO // CONECTA VLINKER FS USB"
            for key in self.metrics:
                self.metrics[key] = None
            self.metrics["thermal_zone"] = "SIN SEÑAL"

        self._log("SYS", "Sesión OBD cerrada.")
        return self.get_state()

    def set_sim_mode(self, enabled: bool) -> dict[str, Any]:
        if enabled:
            self.disconnect()
            with self._lock:
                self.sim_mode = True
                self.connected = True
                self.ecu_online = True
                self.port = "SIM-VITARA"
                self.baudrate = 115200
                self.adapter_id = "Vgate vLinker FS (SIM)"
                self.protocol = "ISO 15765-4 CAN 11-bit 500k (SIM)"
                self.vin = "JS3TD94V084100777"
                self.status_text = "SIMULADOR VITARA 2008 V6 2.7L ACTIVO"
                self._sim_start = time.monotonic()
            self._log("SIM", "Simulador térmico Suzuki Grand Vitara 2008 N27A activado.")
            self._start_worker()
        else:
            self.disconnect()
        return self.get_state()

    def _start_worker(self) -> None:
        self._stop_event.clear()
        self._thread = threading.Thread(target=self._poll_loop, daemon=True)
        self._thread.start()

    def _poll_loop(self) -> None:
        pid_cycle = 0
        while not self._stop_event.is_set():
            if self.sim_mode:
                self._step_simulator()
                self._stop_event.wait(0.35)
                continue

            with self._lock:
                sp = self._serial
            if not sp:
                break

            try:
                self._poll_real_pid(sp, pid_cycle)
                pid_cycle = (pid_cycle + 1) % 6
            except OSError as exc:
                self._log("ERR", f"Error de comunicación USB: {exc}")
                with self._lock:
                    self.ecu_online = False
                    self.status_text = "ERROR USB // RECONECTAR ADAPTADOR"
                break
            self._stop_event.wait(0.08)

    def _step_simulator(self) -> None:
        elapsed = time.monotonic() - self._sim_start
        # Curva térmica realista desde frío (31 °C) hasta operación (91 °C)
        coolant = int(min(94, 31 + elapsed * 1.45 + math.sin(elapsed * 0.25) * 1.5))
        rpm = int(760 + abs(math.sin(elapsed * 0.7)) * 1850)
        speed = int(max(0, math.sin(elapsed * 0.35) * 78))
        load = int(18 + (rpm / 6500.0) * 58)
        iat = int(34 + math.sin(elapsed * 0.15) * 3)
        tps = round(12.5 + (rpm / 6500.0) * 34.0, 1)
        timing = round(11.0 + (rpm / 1000.0) * 4.2, 1)
        maf = round(3.8 + (rpm / 1000.0) * 6.5, 2)
        volt = round(14.1 + math.sin(elapsed * 0.5) * 0.15, 2)
        ts = time.strftime("%H:%M:%S")

        with self._lock:
            self.metrics.update(
                {
                    "coolant_c": coolant,
                    "rpm": rpm,
                    "speed_kmh": speed,
                    "load_pct": load,
                    "iat_c": iat,
                    "tps_pct": tps,
                    "timing_deg": timing,
                    "maf_gs": maf,
                    "stft_b1": round(math.sin(elapsed * 0.8) * 2.4, 1),
                    "ltft_b1": 1.6,
                    "stft_b2": round(math.cos(elapsed * 0.8) * 2.1, 1),
                    "ltft_b2": 2.3,
                    "battery_v": volt,
                    "thermal_zone": thermal_zone(coolant),
                    "updated_at": ts,
                }
            )
            self.temp_history.append({"ts": ts, "temp": coolant, "rpm": rpm})

    def _query_hex(self, sp: WinSerial, cmd: str, prefix: str) -> str | None:
        resp = sp.ask_elm(cmd, timeout_s=0.9)
        clean = re.sub(r"[^0-9A-F]", "", resp.upper())
        pos = clean.find(prefix)
        return clean[pos:] if pos >= 0 else None

    def _poll_real_pid(self, sp: WinSerial, step: int) -> None:
        ts = time.strftime("%H:%M:%S")
        got_any = False

        # Siempre priorizamos Refrigerante (0105) y RPM (010C)
        h05 = self._query_hex(sp, "0105", "4105")
        if h05 and len(h05) >= 6:
            coolant = int(h05[4:6], 16) - 40
            got_any = True
            with self._lock:
                self.metrics["coolant_c"] = coolant
                self.metrics["thermal_zone"] = thermal_zone(coolant)
                self.temp_history.append(
                    {"ts": ts, "temp": coolant, "rpm": self.metrics["rpm"] or 0}
                )

        h0c = self._query_hex(sp, "010C", "410C")
        if h0c and len(h0c) >= 8:
            rpm = int((int(h0c[4:6], 16) * 256 + int(h0c[6:8], 16)) / 4)
            got_any = True
            with self._lock:
                self.metrics["rpm"] = rpm

        # PIDs secundarios rotativos para mantener alta frecuencia en 0105/010C
        if step == 0:
            h0d = self._query_hex(sp, "010D", "410D")
            if h0d and len(h0d) >= 6:
                with self._lock:
                    self.metrics["speed_kmh"] = int(h0d[4:6], 16)
        elif step == 1:
            h04 = self._query_hex(sp, "0104", "4104")
            if h04 and len(h04) >= 6:
                with self._lock:
                    self.metrics["load_pct"] = round(int(h04[4:6], 16) * 100.0 / 255.0, 1)
        elif step == 2:
            h0f = self._query_hex(sp, "010F", "410F")
            if h0f and len(h0f) >= 6:
                with self._lock:
                    self.metrics["iat_c"] = int(h0f[4:6], 16) - 40
            h11 = self._query_hex(sp, "0111", "4111")
            if h11 and len(h11) >= 6:
                with self._lock:
                    self.metrics["tps_pct"] = round(int(h11[4:6], 16) * 100.0 / 255.0, 1)
        elif step == 3:
            h0e = self._query_hex(sp, "010E", "410E")
            if h0e and len(h0e) >= 6:
                with self._lock:
                    self.metrics["timing_deg"] = round(int(h0e[4:6], 16) / 2.0 - 64.0, 1)
            h10 = self._query_hex(sp, "0110", "4110")
            if h10 and len(h10) >= 8:
                with self._lock:
                    self.metrics["maf_gs"] = round(
                        (int(h10[4:6], 16) * 256 + int(h10[6:8], 16)) / 100.0, 2
                    )
        elif step == 4:
            for pid, key in (
                ("0106", "stft_b1"),
                ("0107", "ltft_b1"),
                ("0108", "stft_b2"),
                ("0109", "ltft_b2"),
            ):
                hx = self._query_hex(sp, pid, "41" + pid[2:])
                if hx and len(hx) >= 6:
                    with self._lock:
                        self.metrics[key] = round((int(hx[4:6], 16) - 128) * 100.0 / 128.0, 1)
        elif step == 5:
            rv = sp.ask_elm("ATRV", timeout_s=0.8)
            m = re.search(r"(\d+\.\d+)", rv)
            if m:
                with self._lock:
                    self.metrics["battery_v"] = float(m.group(1))
            h01 = self._query_hex(sp, "0101", "4101")
            if h01 and len(h01) >= 6:
                val = int(h01[4:6], 16)
                with self._lock:
                    self.mil_on = bool(val & 0x80)
                    self.dtc_count = val & 0x7F

        with self._lock:
            self.metrics["updated_at"] = ts
            if got_any:
                self.ecu_online = True
                self.status_text = f"ECU ONLINE // {self.protocol}"

    def read_dtcs_and_vin(self) -> dict[str, Any]:
        if self.sim_mode:
            with self._lock:
                self.mil_on = False
                self.dtc_count = 0
                self.confirmed_dtcs = []
                self.pending_dtcs = [
                    {
                        "code": "P0128",
                        "desc": VITARA_DTC_DICT["P0128"],
                    }
                ]
            self._log("DTC", "Lectura simulada: 0 confirmados, 1 pendiente (P0128).")
            return self.get_state()

        with self._lock:
            sp = self._serial
        if not sp:
            raise RuntimeError("Conecta primero el adaptador OBD.")

        r03 = sp.ask_elm("03", timeout_s=2.0)
        r07 = sp.ask_elm("07", timeout_s=2.0)
        r09 = sp.ask_elm("0902", timeout_s=2.5)
        confirmed = parse_dtcs_from_hex(r03, "43")
        pending = parse_dtcs_from_hex(r07, "47")

        # Decodifica VIN ASCII si llegó respuesta 4902
        vin_clean = re.sub(r"[^0-9A-F]", "", r09.upper())
        vin_str = self.vin
        if "4902" in vin_clean:
            hex_part = vin_clean.split("4902", 1)[1]
            chars = []
            for i in range(0, len(hex_part) - 1, 2):
                b = int(hex_part[i : i + 2], 16)
                if 48 <= b <= 90:
                    chars.append(chr(b))
            if len(chars) >= 11:
                vin_str = "".join(chars[-17:])

        with self._lock:
            self.confirmed_dtcs = confirmed
            self.pending_dtcs = pending
            self.dtc_count = len(confirmed)
            self.mil_on = len(confirmed) > 0
            self.vin = vin_str

        self._log("DTC", f"Confirmados: {len(confirmed)}, Pendientes: {len(pending)}")
        return self.get_state()

    def clear_dtcs(self) -> dict[str, Any]:
        if self.sim_mode:
            with self._lock:
                self.confirmed_dtcs = []
                self.pending_dtcs = []
                self.dtc_count = 0
                self.mil_on = False
            self._log("DTC", "Códigos simulados borrados (Modo 04).")
            return self.get_state()

        with self._lock:
            sp = self._serial
        if not sp:
            raise RuntimeError("Conecta primero el adaptador OBD.")

        resp = sp.ask_elm("04", timeout_s=2.5)
        self._log("DTC", f"Modo 04 (Borrar DTC) -> {resp}")
        with self._lock:
            self.confirmed_dtcs = []
            self.pending_dtcs = []
            self.dtc_count = 0
            self.mil_on = False
        return self.get_state()

    def send_raw(self, cmd: str) -> dict[str, Any]:
        cmd = cmd.strip().upper()
        if not cmd:
            raise ValueError("Comando vacío.")
        if self.sim_mode:
            reply = "ELM327 v2.3 (vLinker FS SIM)" if cmd == "ATZ" else "OK"
            self._log("TERM", f">> {cmd}  << {reply}")
            return {"cmd": cmd, "reply": reply}

        with self._lock:
            sp = self._serial
        if not sp:
            raise RuntimeError("Conecta primero el adaptador OBD.")
        reply = sp.ask_elm(cmd, timeout_s=2.5)
        self._log("TERM", f">> {cmd}  << {reply or '(sin respuesta)'}")
        return {"cmd": cmd, "reply": reply}

    def get_state(self) -> dict[str, Any]:
        with self._lock:
            return {
                "connected": self.connected,
                "sim_mode": self.sim_mode,
                "port": self.port,
                "baudrate": self.baudrate,
                "adapter_id": self.adapter_id,
                "protocol": self.protocol,
                "ecu_online": self.ecu_online,
                "status_text": self.status_text,
                "vin": self.vin,
                "mil_on": self.mil_on,
                "dtc_count": self.dtc_count,
                "confirmed_dtcs": list(self.confirmed_dtcs),
                "pending_dtcs": list(self.pending_dtcs),
                "metrics": dict(self.metrics),
                "temp_history": list(self.temp_history),
                "logs": list(self.logs),
            }
