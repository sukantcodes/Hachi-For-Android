import json, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


class FakeBridge:
    """In-memory implementation of bridge protocol v1 (stands in for the Kotlin app)."""

    def __init__(self, token="bridge-tok", gateway_token="gw-tok", port=8787):
        self.token, self.gateway_token, self.gw_port = token, gateway_token, port
        self.store: dict[tuple[str, str], str] = {}
        outer = self

        class H(BaseHTTPRequestHandler):
            def log_message(self, *a): pass

            def _send(self, code, obj):
                b = json.dumps(obj).encode()
                self.send_response(code); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)

            def _auth(self):
                if self.headers.get("Authorization") != f"Bearer {outer.token}":
                    self._send(401, {"error": "unauthorized"}); return False
                return True

            def do_GET(self):
                if not self._auth(): return
                if self.path == "/v1/ping": self._send(200, {"ok": True})
                elif self.path == "/v1/launch": self._send(200, {"v": 1, "gateway_token": outer.gateway_token, "gateway_port": outer.gw_port})
                else: self._send(404, {"error": "not found"})

            def do_POST(self):
                if not self._auth(): return
                if not self.path.startswith("/v1/secrets/"): self._send(404, {"error": "not found"}); return
                try:
                    body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                    k = (body["service"], body["username"])
                    if self.path == "/v1/secrets/set": value = body["value"]
                except (ValueError, KeyError, TypeError):
                    self._send(400, {"error": "bad request"}); return
                if self.path == "/v1/secrets/get": self._send(200, {"value": outer.store.get(k)})
                elif self.path == "/v1/secrets/set": outer.store[k] = value; self._send(200, {"ok": True})
                elif self.path == "/v1/secrets/delete": self._send(200, {"deleted": outer.store.pop(k, None) is not None})
                else: self._send(404, {"error": "not found"})

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), H)
        self.url = f"http://127.0.0.1:{self.server.server_address[1]}"
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    def __enter__(self): self.thread.start(); return self
    def __exit__(self, *a): self.server.shutdown(); self.server.server_close()
