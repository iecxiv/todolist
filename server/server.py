#!/usr/bin/env python3
"""Servidor minimo para iecxiv.todolist (solo libreria estandar).

Variables de entorno:
  HOST=0.0.0.0  PORT=8787  DATA_FILE=/var/lib/iecxiv-todolist/data.json
  Autenticacion (opcional, se pueden combinar; si no hay ninguna, acceso abierto):
  BASIC_USER / BASIC_PASS     -> Authorization: Basic
  TOKEN                       -> Authorization: Bearer <TOKEN>
  HEADER_NAME / HEADER_VALUE  -> cabecera personalizada (ej. X-Api-Key)
"""
import base64, hmac, json, os, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HOST = os.environ.get("HOST", "0.0.0.0")
PORT = int(os.environ.get("PORT", "8787"))
DATA = os.environ.get("DATA_FILE", "/var/lib/iecxiv-todolist/data.json")
BASIC_USER, BASIC_PASS = os.environ.get("BASIC_USER"), os.environ.get("BASIC_PASS")
TOKEN = os.environ.get("TOKEN")
H_NAME, H_VALUE = os.environ.get("HEADER_NAME"), os.environ.get("HEADER_VALUE")
TTL_MS = 30 * 24 * 3600 * 1000
LOCK = threading.Lock()


def eq(a, b):
    return hmac.compare_digest((a or "").encode(), (b or "").encode())


def authorized(h):
    checks = []
    if BASIC_USER is not None:
        exp = "Basic " + base64.b64encode(f"{BASIC_USER}:{BASIC_PASS or ''}".encode()).decode()
        checks.append(eq(h.headers.get("Authorization"), exp))
    if TOKEN:
        checks.append(eq(h.headers.get("Authorization"), "Bearer " + TOKEN))
    if H_NAME and H_VALUE:
        checks.append(eq(h.headers.get(H_NAME), H_VALUE))
    return True if not checks else any(checks)


def load():
    try:
        with open(DATA, encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {"lists": [], "items": []}


def save(doc):
    os.makedirs(os.path.dirname(DATA) or ".", exist_ok=True)
    tmp = DATA + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(doc, f, ensure_ascii=False)
    os.replace(tmp, DATA)


def merge(a, b):
    m = {x["id"]: x for x in a}
    for x in b:
        o = m.get(x["id"])
        if o is None or x.get("upd", 0) > o.get("upd", 0):
            m[x["id"]] = x
    return list(m.values())


class H(BaseHTTPRequestHandler):
    def _send(self, code, obj=None):
        body = json.dumps(obj, ensure_ascii=False).encode() if obj is not None else b""
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path == "/health":
            return self._send(200, {"ok": True})
        if not authorized(self):
            return self._send(401, {"error": "unauthorized"})
        if self.path == "/api/state":
            with LOCK:
                return self._send(200, load())
        self._send(404, {"error": "not found"})

    def do_POST(self):
        if not authorized(self):
            return self._send(401, {"error": "unauthorized"})
        if self.path != "/api/sync":
            return self._send(404, {"error": "not found"})
        try:
            n = int(self.headers.get("Content-Length", "0"))
            inc = json.loads(self.rfile.read(n) or b"{}")
        except Exception:
            return self._send(400, {"error": "bad json"})
        with LOCK:
            cur = load()
            out = {
                "lists": merge(cur.get("lists", []), inc.get("lists", [])),
                "items": merge(cur.get("items", []), inc.get("items", [])),
            }
            limit = int(time.time() * 1000) - TTL_MS
            for k in ("lists", "items"):
                out[k] = [x for x in out[k] if not (x.get("del") and x.get("upd", 0) < limit)]
            save(out)
        self._send(200, out)

    def log_message(self, fmt, *args):
        print("%s %s" % (self.address_string(), fmt % args), flush=True)


if __name__ == "__main__":
    print(f"Escuchando en {HOST}:{PORT}, datos en {DATA}", flush=True)
    ThreadingHTTPServer((HOST, PORT), H).serve_forever()
