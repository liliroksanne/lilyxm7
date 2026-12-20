"""Zero-dependency Win32 serial port driver and COM port enumerator for Windows."""

from __future__ import annotations

import ctypes
from ctypes import wintypes
import re
import time
import winreg

GENERIC_READ = 0x80000000
GENERIC_WRITE = 0x40000000
OPEN_EXISTING = 3
INVALID_HANDLE_VALUE = wintypes.HANDLE(-1).value
PURGE_RXABORT = 0x0002
PURGE_RXCLEAR = 0x0008
PURGE_TXABORT = 0x0001
PURGE_TXCLEAR = 0x0004


class DCB(ctypes.Structure):
    _fields_ = [
        ("DCBlength", wintypes.DWORD),
        ("BaudRate", wintypes.DWORD),
        ("fBinary", wintypes.DWORD, 1),
        ("fParity", wintypes.DWORD, 1),
        ("fOutxCtsFlow", wintypes.DWORD, 1),
        ("fOutxDsrFlow", wintypes.DWORD, 1),
        ("fDtrControl", wintypes.DWORD, 2),
        ("fDsrSensitivity", wintypes.DWORD, 1),
        ("fTXContinueOnXoff", wintypes.DWORD, 1),
        ("fOutX", wintypes.DWORD, 1),
        ("fInX", wintypes.DWORD, 1),
        ("fErrorChar", wintypes.DWORD, 1),
        ("fNull", wintypes.DWORD, 1),
        ("fRtsControl", wintypes.DWORD, 2),
        ("fAbortOnError", wintypes.DWORD, 1),
        ("fDummy2", wintypes.DWORD, 17),
        ("wReserved", wintypes.WORD),
        ("XonLim", wintypes.WORD),
        ("XoffLim", wintypes.WORD),
        ("ByteSize", wintypes.BYTE),
        ("Parity", wintypes.BYTE),
        ("StopBits", wintypes.BYTE),
        ("XonChar", ctypes.c_char),
        ("XoffChar", ctypes.c_char),
        ("ErrorChar", ctypes.c_char),
        ("EofChar", ctypes.c_char),
        ("EvtChar", ctypes.c_char),
        ("wReserved1", wintypes.WORD),
    ]


class COMMTIMEOUTS(ctypes.Structure):
    _fields_ = [
        ("ReadIntervalTimeout", wintypes.DWORD),
        ("ReadTotalTimeoutMultiplier", wintypes.DWORD),
        ("ReadTotalTimeoutConstant", wintypes.DWORD),
        ("WriteTotalTimeoutMultiplier", wintypes.DWORD),
        ("WriteTotalTimeoutConstant", wintypes.DWORD),
    ]


_kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
_kernel32.CreateFileW.restype = wintypes.HANDLE
_kernel32.CreateFileW.argtypes = [
    wintypes.LPCWSTR,
    wintypes.DWORD,
    wintypes.DWORD,
    wintypes.LPVOID,
    wintypes.DWORD,
    wintypes.DWORD,
    wintypes.HANDLE,
]
_kernel32.GetCommState.argtypes = [wintypes.HANDLE, ctypes.POINTER(DCB)]
_kernel32.SetCommState.argtypes = [wintypes.HANDLE, ctypes.POINTER(DCB)]
_kernel32.SetCommTimeouts.argtypes = [wintypes.HANDLE, ctypes.POINTER(COMMTIMEOUTS)]
_kernel32.SetupComm.argtypes = [wintypes.HANDLE, wintypes.DWORD, wintypes.DWORD]
_kernel32.PurgeComm.argtypes = [wintypes.HANDLE, wintypes.DWORD]
_kernel32.ReadFile.argtypes = [
    wintypes.HANDLE,
    wintypes.LPVOID,
    wintypes.DWORD,
    ctypes.POINTER(wintypes.DWORD),
    wintypes.LPVOID,
]
_kernel32.WriteFile.argtypes = [
    wintypes.HANDLE,
    wintypes.LPCVOID,
    wintypes.DWORD,
    ctypes.POINTER(wintypes.DWORD),
    wintypes.LPVOID,
]
_kernel32.CloseHandle.argtypes = [wintypes.HANDLE]


def list_com_ports() -> list[dict[str, str]]:
    """Return active Windows COM ports from registry."""
    ports: list[dict[str, str]] = []
    try:
        key = winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, r"HARDWARE\DEVICEMAP\SERIALCOMM")
        try:
            idx = 0
            while True:
                name, value, _ = winreg.EnumValue(key, idx)
                port = str(value).strip()
                if re.match(r"^COM\d+$", port, re.IGNORECASE):
                    ports.append({"port": port.upper(), "device": name})
                idx += 1
        except OSError:
            pass
        finally:
            winreg.CloseKey(key)
    except OSError:
        pass

    ports.sort(key=lambda item: int(item["port"][3:]))
    return ports


class WinSerial:
    """Minimal blocking Win32 serial wrapper for ELM327 / vLinker FS USB."""

    def __init__(self, port: str, baudrate: int = 115200, timeout_ms: int = 80) -> None:
        self.port = port.upper()
        self.baudrate = baudrate
        self.timeout_ms = timeout_ms
        self._handle = None
        self.open()

    def open(self) -> None:
        path = rf"\\.\{self.port}"
        handle = _kernel32.CreateFileW(
            path,
            GENERIC_READ | GENERIC_WRITE,
            0,
            None,
            OPEN_EXISTING,
            0,
            None,
        )
        if handle == INVALID_HANDLE_VALUE:
            err = ctypes.get_last_error()
            raise OSError(err, f"No se pudo abrir {self.port} (error Win32 {err}).")

        self._handle = handle
        _kernel32.SetupComm(handle, 4096, 4096)

        dcb = DCB()
        dcb.DCBlength = ctypes.sizeof(DCB)
        if not _kernel32.GetCommState(handle, ctypes.byref(dcb)):
            self.close()
            raise OSError("GetCommState fallo")

        dcb.BaudRate = self.baudrate
        dcb.ByteSize = 8
        dcb.Parity = 0
        dcb.StopBits = 0
        dcb.fBinary = 1
        dcb.fParity = 0
        dcb.fDtrControl = 1
        dcb.fRtsControl = 1
        dcb.fOutxCtsFlow = 0
        dcb.fOutxDsrFlow = 0
        dcb.fOutX = 0
        dcb.fInX = 0
        if not _kernel32.SetCommState(handle, ctypes.byref(dcb)):
            self.close()
            raise OSError(f"SetCommState fallo a {self.baudrate} bps")

        timeouts = COMMTIMEOUTS(
            ReadIntervalTimeout=20,
            ReadTotalTimeoutMultiplier=0,
            ReadTotalTimeoutConstant=self.timeout_ms,
            WriteTotalTimeoutMultiplier=0,
            WriteTotalTimeoutConstant=500,
        )
        _kernel32.SetCommTimeouts(handle, ctypes.byref(timeouts))
        self.flush()

    def flush(self) -> None:
        if self._handle:
            _kernel32.PurgeComm(
                self._handle,
                PURGE_RXABORT | PURGE_RXCLEAR | PURGE_TXABORT | PURGE_TXCLEAR,
            )

    def write(self, data: bytes) -> int:
        if not self._handle:
            raise OSError("Puerto cerrado")
        written = wintypes.DWORD(0)
        ok = _kernel32.WriteFile(
            self._handle, data, len(data), ctypes.byref(written), None
        )
        if not ok:
            raise OSError(ctypes.get_last_error(), "Error escribiendo al puerto serie")
        return int(written.value)

    def read(self, size: int = 256) -> bytes:
        if not self._handle:
            return b""
        buf = ctypes.create_string_buffer(size)
        read_bytes = wintypes.DWORD(0)
        ok = _kernel32.ReadFile(self._handle, buf, size, ctypes.byref(read_bytes), None)
        if not ok:
            raise OSError(ctypes.get_last_error(), "Error leyendo del puerto serie")
        return buf.raw[: read_bytes.value]

    def ask_elm(self, cmd: str, timeout_s: float = 1.5) -> str:
        """Send an AT/OBD command and read until the ELM327 '>' prompt."""
        self.flush()
        self.write((cmd.strip() + "\r").encode("ascii", errors="ignore"))
        chunks: list[bytes] = []
        deadline = time.monotonic() + timeout_s
        while time.monotonic() < deadline:
            chunk = self.read(256)
            if chunk:
                chunks.append(chunk)
                if b">" in chunk:
                    break
        raw = b"".join(chunks).decode("ascii", errors="ignore")
        return raw.replace(">", "").replace("\r", "\n").strip()

    def close(self) -> None:
        if self._handle:
            _kernel32.CloseHandle(self._handle)
            self._handle = None
