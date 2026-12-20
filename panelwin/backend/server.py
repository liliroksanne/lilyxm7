"""Local HTTP JSON API server for PanelWin (Suzuki Grand Vitara 2008 OBD-II)."""

from __future__ import annotations

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import sys
from typing import Any

from vitara_obd import VitaraObdManager

MANAGER = VitaraObdManager()


class ApiHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, format: str, *args: Any) -> None:
        return

    def _send_json(self, status: int, payload: Any) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def _read_json(self) -> dict[str, Any]:
        length = int(self.headers.get("Content-Length", "0"))
        if length <= 0:
            return {}
        raw = self.rfile.read(length).decode("utf-8", errors="ignore")
        return json.loads(raw) if raw.strip() else {}

    def do_OPTIONS(self) -> None:
        self._send_json(204, {})

    def do_GET(self) -> None:
        if self.path == "/api/health":
            self._send_json(200, {"ok": True})
            return
        if self.path == "/api/ports":
            self._send_json(200, {"ports": MANAGER.get_ports()})
            return
        if self.path == "/api/state":
            self._send_json(200, MANAGER.get_state())
            return
        self._send_json(404, {"error": "Not found"})

    def do_POST(self) -> None:
        try:
            body = self._read_json()
            if self.path == "/api/connect":
                state = MANAGER.connect(
                    str(body.get("port", "")),
                    int(body.get("baudrate", 0) or 0),
                )
                self._send_json(200, state)
                return
            if self.path == "/api/disconnect":
                self._send_json(200, MANAGER.disconnect())
                return
            if self.path == "/api/sim":
                self._send_json(200, MANAGER.set_sim_mode(bool(body.get("enabled", False))))
                return
            if self.path == "/api/dtc/read":
                self._send_json(200, MANAGER.read_dtcs_and_vin())
                return
            if self.path == "/api/dtc/clear":
                self._send_json(200, MANAGER.clear_dtcs())
                return
            if self.path == "/api/raw":
                self._send_json(200, MANAGER.send_raw(str(body.get("cmd", ""))))
                return
            self._send_json(404, {"error": "Not found"})
        except Exception as exc:
            self._send_json(400, {"error": str(exc)})


def main() -> None:
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8788
    server = ThreadingHTTPServer(("127.0.0.1", port), ApiHandler)
    print(f"PanelWin Vitara OBD Backend listening on http://127.0.0.1:{port}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        MANAGER.disconnect()
        server.server_close()


if __name__ == "__main__":
    main()
