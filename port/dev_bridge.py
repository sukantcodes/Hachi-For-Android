#!/usr/bin/env python3
"""Stand-alone fake of the Android app's bridge, for on-device smoke tests without the APK.
Writes {"url","token"} to the file given as argv[1], then serves until killed. Dev tool only: secrets live in RAM."""
import json, sys, time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent / "tests"))
from fake_bridge import FakeBridge  # noqa: E402

with FakeBridge(token=sys.argv[2] if len(sys.argv) > 2 else "smoke-bridge-token",
                gateway_token="smoke-gateway-token", port=int(sys.argv[3]) if len(sys.argv) > 3 else 18787) as b:
    if len(sys.argv) > 4:  # optional NAME=VALUE secret to pre-seed under service "hachi"
        name, _, value = sys.argv[4].partition("=")
        b.store[("hachi", name)] = value
    Path(sys.argv[1]).write_text(json.dumps({"url": b.url, "token": b.token}))
    while True:
        time.sleep(3600)
