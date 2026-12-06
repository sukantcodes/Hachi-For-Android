"""A ``keyring`` backend that stores secrets in the Android app (Keystore-encrypted).

Upstream's KeyringSecretStore (chunking, metadata, fallback) runs on top unchanged.
Secrets are never written to Termux storage by this backend.
"""
from __future__ import annotations

from keyring.backend import KeyringBackend
from keyring.errors import PasswordDeleteError

from hachi_android.bridge_client import BridgeClient, BridgeError


class AndroidBridgeKeyring(KeyringBackend):
    priority = 100  # type: ignore[assignment]  (keyring expects a class-level number)

    def __init__(self, client: BridgeClient) -> None:
        super().__init__()
        self._client = client

    def get_password(self, service: str, username: str) -> str | None:
        return self._client.get(service, username)  # BridgeError propagates -> upstream healthcheck marks store unavailable

    def set_password(self, service: str, username: str, password: str) -> None:
        self._client.set(service, username, password)

    def delete_password(self, service: str, username: str) -> None:
        try:
            deleted = self._client.delete(service, username)
        except BridgeError:
            raise
        if not deleted:
            raise PasswordDeleteError("no such secret")
