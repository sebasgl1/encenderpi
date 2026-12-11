#!/usr/bin/env python3
"""EncenderPi: servidor pequeño para encender el PC con Wake on LAN.

Endpoints (todos piden el header X-Token):
  GET  /status -> {"pc": "on" | "off"}
  POST /wake   -> {"ok": true}

Solo usa la librería estándar de Python.
"""
import hmac
import json
import os
import socket
import subprocess
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

CONFIG_PATHS = [
    os.environ.get("ENCENDERPI_CONFIG", ""),
    "/etc/encenderpi.conf",
    os.path.expanduser("~/.config/encenderpi.json"),
]

DEFAULTS = {
    "mac": "D8:5E:D3:01:C3:79",
    "pc_ip": "192.168.1.4",
    "broadcast": "192.168.1.255",
    "wol_port": 9,
    "listen": "0.0.0.0",
    "port": 8765,
    "check_ports": [3389, 445],
    "token": "",
}


def load_config():
    for path in CONFIG_PATHS:
        if path and os.path.isfile(path):
            with open(path, encoding="utf-8") as f:
                cfg = dict(DEFAULTS)
                cfg.update(json.load(f))
                cfg["_path"] = path
                return cfg
    sys.exit("No encontré la config (/etc/encenderpi.conf). Corre install.sh.")


CFG = load_config()
if not CFG["token"]:
    sys.exit(f"La config {CFG['_path']} no tiene 'token'.")


def magic_packet(mac):
    clean = mac.replace(":", "").replace("-", "").strip()
    raw = bytes.fromhex(clean)
    if len(raw) != 6:
        raise ValueError(f"MAC inválida: {mac}")
    return b"\xff" * 6 + raw * 16


def send_wol():
    packet = magic_packet(CFG["mac"])
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
        s.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        for _ in range(3):
            for target in (CFG["broadcast"], "255.255.255.255"):
                s.sendto(packet, (target, int(CFG["wol_port"])))


def pc_is_on():
    ip = CFG["pc_ip"]
    # 1) Chequeo TCP rápido (Escritorio remoto / carpetas compartidas).
    for port in CFG["check_ports"]:
        try:
            with socket.create_connection((ip, int(port)), timeout=0.8):
                return True
        except OSError:
            pass
    # 2) Ping (Windows bloquea el ping por defecto, por eso va de segundo).
    try:
        r = subprocess.run(
            ["ping", "-c", "1", "-W", "1", ip],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            timeout=3,
        )
        return r.returncode == 0
    except Exception:
        return False


class Handler(BaseHTTPRequestHandler):
    server_version = "EncenderPi/1.0"

    def _send(self, code, body):
        data = json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def _authorized(self):
        token = self.headers.get("X-Token", "")
        if hmac.compare_digest(token.encode(), CFG["token"].encode()):
            return True
        self._send(401, {"error": "token incorrecto"})
        return False

    def do_GET(self):
        if self.path.split("?")[0] != "/status":
            return self._send(404, {"error": "no existe"})
        if self._authorized():
            self._send(200, {"pc": "on" if pc_is_on() else "off"})

    def do_POST(self):
        length = int(self.headers.get("Content-Length") or 0)
        if length:
            self.rfile.read(min(length, 4096))
        if self.path.split("?")[0] != "/wake":
            return self._send(404, {"error": "no existe"})
        if not self._authorized():
            return
        try:
            send_wol()
            self._send(200, {"ok": True})
        except Exception as e:
            self._send(500, {"ok": False, "error": str(e)})

    def log_message(self, fmt, *args):
        sys.stderr.write("%s %s\n" % (self.address_string(), fmt % args))


def main():
    addr = (CFG["listen"], int(CFG["port"]))
    print(f"EncenderPi escuchando en {addr[0]}:{addr[1]} (config: {CFG['_path']})", flush=True)
    ThreadingHTTPServer(addr, Handler).serve_forever()


if __name__ == "__main__":
    main()
