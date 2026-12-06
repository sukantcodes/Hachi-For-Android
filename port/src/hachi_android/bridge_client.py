"""Client for the Android app's loopback bridge (the app owns the Keystore).

Protocol v1, JSON over HTTP on 127.0.0.1, every call carries ``Authorization: Bearer <token>``:
  GET  /v1/ping                       -> {"ok": true}
  GET  /v1/launch                     -> {"v":1,"gateway_token":str,"gateway_port":int}
  POST /v1/secrets/get    {service,username}        -> {"value": str|null}
  POST /v1/secrets/set    {service,username,value}  -> {"ok": true}
  POST /v1/secrets/delete {service,username}        -> {"deleted": bool}
"""
from __future__ import annotations

import json
import urllib.error
import urllib.request
from urllib.parse import urlparse


class BridgeError(RuntimeError):
    """The bridge was unreachable, rejected the token, or answered unexpectedly."""


class BridgeClient:
    def __init__(self, base_url: str, token: str, timeout: float = 5.0) -> None:
        host = urlparse(base_url).hostname
        # Secrets must never leave the device: refuse anything but loopback.
        if host not in ("127.0.0.1", "localhost", "::1"):
            raise BridgeError(f"bridge URL must be loopback, got host {host!r}")
        if not token:
            raise BridgeError("bridge token is empty")
        self._base = base_url.rstrip("/")
        self._token = token
        self._timeout = timeout

    def _call(self, method: str, path: str, body: dict | None = None) -> dict:
        data = None if body is None else json.dumps(body).encode()
        req = urllib.request.Request(self._base + path, data=data, method=method)
        req.add_header("Authorization", f"Bearer {self._token}")
        if data is not None:
            req.add_header("Content-Type", "application/json")
        try:
            with urllib.request.urlopen(req, timeout=self._timeout) as resp:  # noqa: S310 (loopback only, checked in __init__)
                payload = json.loads(resp.read() or b"{}")
        except urllib.error.HTTPError as exc:
            raise BridgeError(f"bridge {path} -> HTTP {exc.code}") from None
        except (urllib.error.URLError, OSError, ValueError) as exc:
            raise BridgeError(f"bridge {path} unreachable: {exc}") from None
        if not isinstance(payload, dict):
            raise BridgeError(f"bridge {path} returned non-object")
        return payload

    def ping(self) -> bool:
        return self._call("GET", "/v1/ping").get("ok") is True

    def launch(self) -> dict:
        info = self._call("GET", "/v1/launch")
        if info.get("v") != 1 or not info.get("gateway_token"):
            raise BridgeError("unsupported or incomplete launch response")
        return info

    def get(self, service: str, username: str) -> str | None:
        value = self._call("POST", "/v1/secrets/get", {"service": service, "username": username}).get("value")
        return value if isinstance(value, str) else None

    def set(self, service: str, username: str, value: str) -> None:
        if self._call("POST", "/v1/secrets/set", {"service": service, "username": username, "value": value}).get("ok") is not True:
            raise BridgeError("bridge refused to store secret")

    def delete(self, service: str, username: str) -> bool:
        return bool(self._call("POST", "/v1/secrets/delete", {"service": service, "username": username}).get("deleted"))
