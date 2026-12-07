"""`hachi-android`: start the unmodified upstream gateway with Android-bridge secrets.

The Android app starts this via Termux RUN_COMMAND, passing the bridge URL and a one-time bridge token.
Flow: scrub argv -> fetch launch info (gateway token) -> install bridge keyring -> run `hachi gateway`.
"""
from __future__ import annotations

import argparse
import os
import signal
import sys
import threading
from collections.abc import Callable

import keyring

from hachi.core.config import ProviderSettings, load_effective_config, write_global_config

from hachi_android.argv_scrub import scrub_argv
from hachi_android.bridge_client import BridgeClient, BridgeError
from hachi_android.keyring_backend import AndroidBridgeKeyring
from hachi_android.resilience_compat import install_resilience_compatibility_patch


ANDROID_GEMINI_DEFAULT_MODEL = "gemini-3.8-flash"
_RETIRED_GEMINI_MODELS = {"gemini-2.0-flash", "gemini-2.0-flash-lite"}


def configure_gemini_default() -> None:
    """Use the app's encrypted Gemini key and select Hachi's native Gemini provider.

    Preserve any explicitly configured non-Anthropic provider. The app's keyring
    backend maps Hachi's default service name ("hachi") to Android Keystore storage.
    """
    key = keyring.get_password("hachi", "GEMINI_API_KEY")
    if not key or not key.strip():
        raise RuntimeError(
            "Google AI Studio Gemini key is missing from Android secure storage. "
            "Add it in Hachi for Android → AI provider setup."
        )

    os.environ["GEMINI_API_KEY"] = key.strip()
    config = load_effective_config()
    # A fresh install inherits Hachi's Anthropic default. This Android port
    # uses Google AI Studio by default and must not require an Anthropic key.
    changed = False
    if config.provider.kind == "anthropic" and not os.environ.get("ANTHROPIC_API_KEY"):
        config.provider = ProviderSettings(
            kind="gemini",
            model=ANDROID_GEMINI_DEFAULT_MODEL,
            api_key_ref="GEMINI_API_KEY",
            api_key_env="GEMINI_API_KEY",
        )
        changed = True
    elif config.provider.kind == "gemini" and (
        config.provider.model in _RETIRED_GEMINI_MODELS
        or config.provider.model == "claude-haiku-4-5"
    ):
        # Migrate retired Gemini IDs and Hachi's generic Anthropic default.
        # Upstream maps the latter to the retired gemini-2.0-flash fallback.
        # Keep the provider kind and credential reference; only replace model ID.
        config.provider.model = ANDROID_GEMINI_DEFAULT_MODEL
        config.provider.api_key_ref = config.provider.api_key_ref or "GEMINI_API_KEY"
        config.provider.api_key_env = config.provider.api_key_env or "GEMINI_API_KEY"
        changed = True
    if changed:
        write_global_config(config)


def _run_upstream_gateway(host: str, port: int) -> None:
    from hachi.cli.main import app  # imported late: needs the keyring backend installed first

    app(["gateway", "--host", host, "--port", str(port)], standalone_mode=False)


def _terminate_self() -> None:
    os.kill(os.getpid(), signal.SIGTERM)  # graceful: lets uvicorn shut down


def start_watchdog(
    client: BridgeClient,
    on_dead: Callable[[], None] = _terminate_self,
    interval: float = 10.0,
    max_failures: int = 3,
) -> threading.Thread:
    """Exit the engine when the app's bridge disappears (app stopped/killed), so no orphan gateway keeps running."""

    def loop() -> None:
        failures = 0
        while True:
            try:
                failures = 0 if client.ping() else failures + 1
            except BridgeError:
                failures += 1
            if failures >= max_failures:
                on_dead()
                return
            threading.Event().wait(interval)

    t = threading.Thread(target=loop, name="bridge-watchdog", daemon=True)
    t.start()
    return t


def main(
    argv: list[str] | None = None,
    run_gateway: Callable[[str, int], None] = _run_upstream_gateway,
    scrub: Callable[[], bool] = scrub_argv,
) -> int:
    p = argparse.ArgumentParser(prog="hachi-android")
    p.add_argument("--bridge-url", required=True)
    p.add_argument("--bridge-token", required=True)
    p.add_argument("--host", default="127.0.0.1")
    p.add_argument("--port", type=int, default=None, help="default: gateway_port from the app")
    args = p.parse_args(argv)

    if args.host not in ("127.0.0.1", "localhost", "::1"):
        print("refusing non-loopback gateway host on Android", file=sys.stderr)
        return 2

    token = args.bridge_token
    scrub()  # token is now only in this process's memory
    try:
        client = BridgeClient(args.bridge_url, token)
        launch = client.launch()
    except BridgeError as exc:
        print(f"bridge error: {exc}", file=sys.stderr)
        return 3

    keyring.set_keyring(AndroidBridgeKeyring(client))
    try:
        install_resilience_compatibility_patch()
        configure_gemini_default()
    except Exception as exc:
        print(f"provider setup error: {exc}", file=sys.stderr)
        return 4
    os.environ["HACHI_GATEWAY_API_TOKEN"] = launch["gateway_token"]
    start_watchdog(client)
    run_gateway(args.host, args.port or int(launch.get("gateway_port", 8787)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
