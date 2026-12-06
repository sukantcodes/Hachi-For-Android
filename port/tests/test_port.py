import os, subprocess, sys, textwrap
from pathlib import Path

import keyring, pytest
from keyring.errors import PasswordDeleteError

from fake_bridge import FakeBridge
from hachi_android.bridge_client import BridgeClient, BridgeError
from hachi_android.keyring_backend import AndroidBridgeKeyring
from hachi_android import launcher


@pytest.fixture
def bridge():
    with FakeBridge() as b:
        yield b


@pytest.fixture
def client(bridge):
    return BridgeClient(bridge.url, bridge.token)


@pytest.fixture(autouse=True)
def restore_keyring():
    prev = keyring.get_keyring()
    yield
    keyring.set_keyring(prev)


def test_ping_and_launch(client):
    assert client.ping() is True
    assert client.launch()["gateway_token"] == "gw-tok"


def test_wrong_token_rejected(bridge):
    with pytest.raises(BridgeError, match="401"):
        BridgeClient(bridge.url, "nope").ping()


def test_refuses_non_loopback():
    with pytest.raises(BridgeError, match="loopback"):
        BridgeClient("http://192.168.1.5:9000", "t")


def test_backend_roundtrip_and_delete_missing(client):
    kr = AndroidBridgeKeyring(client)
    kr.set_password("hachi", "k", "v")
    assert kr.get_password("hachi", "k") == "v"
    kr.delete_password("hachi", "k")
    assert kr.get_password("hachi", "k") is None
    with pytest.raises(PasswordDeleteError):
        kr.delete_password("hachi", "k")


def test_upstream_keyring_store_runs_on_bridge_incl_chunking(client, bridge):
    """Upstream's real KeyringSecretStore on our backend: small, large (chunked), overwrite, delete, health."""
    from hachi.core.security._secret_store import KeyringSecretStore
    keyring.set_keyring(AndroidBridgeKeyring(client))
    s = KeyringSecretStore(service_name="hachi")
    assert s.healthcheck()["status"] == "ok"
    s.set("api", "sk-small")
    assert s.get("api") == "sk-small"
    big = "x" * 9000  # exceeds upstream's per-entry blob limit -> chunked
    s.set("big", big)
    assert s.get("big") == big
    assert len([k for k in bridge.store if k[1].startswith("big")]) > 1
    s.set("big", "short")  # shrink: stale chunks must be cleaned
    assert s.get("big") == "short"
    assert [k for k in bridge.store if k[1].startswith("big") and k[1] != "big"] == []
    s.delete("api"); assert s.get("api") is None


def test_bridge_down_is_unavailable_and_fails_closed(bridge, client, tmp_path, monkeypatch):
    """No bridge + no passphrase: secret must NOT be silently stored somewhere else."""
    from hachi.core.security import _secret_store as ss
    monkeypatch.setenv("HOME", str(tmp_path)); monkeypatch.delenv("HACHI_SECRET_PASSPHRASE", raising=False)
    monkeypatch.delenv("HACHI_HOME", raising=False)
    keyring.set_keyring(AndroidBridgeKeyring(client))
    bridge.__exit__()  # kill the bridge
    store = ss.create_default_secret_store(ss.get_hachi_paths())
    assert store.healthcheck()["status"] == "unavailable"
    with pytest.raises(Exception):
        store.set("api", "sk-LEAK-CANARY")
    for p in Path(tmp_path).rglob("*"):
        if p.is_file():
            assert b"sk-LEAK-CANARY" not in p.read_bytes(), f"secret leaked to {p}"


def test_secret_never_written_to_disk_when_bridge_up(client, bridge, tmp_path, monkeypatch):
    from hachi.core.security import _secret_store as ss
    monkeypatch.setenv("HOME", str(tmp_path)); monkeypatch.delenv("HACHI_HOME", raising=False)
    keyring.set_keyring(AndroidBridgeKeyring(client))
    store = ss.create_default_secret_store(ss.get_hachi_paths())
    store.set("api", "sk-CANARY-123")
    assert store.get("api") == "sk-CANARY-123"
    assert any(p.is_file() for p in tmp_path.rglob("*")), "scan would be vacuous: nothing written under HOME"
    for p in Path(tmp_path).rglob("*"):
        if p.is_file():
            assert b"sk-CANARY-123" not in p.read_bytes(), f"secret leaked to {p}"


@pytest.mark.skipif(not Path("/proc/self/stat").exists(), reason="Linux/Android only")
def test_argv_scrub_hides_token_from_cmdline():
    code = textwrap.dedent("""
        import sys
        from hachi_android.argv_scrub import scrub_argv
        before = open('/proc/self/cmdline','rb').read()
        ok = scrub_argv()
        after = open('/proc/self/cmdline','rb').read()
        print(ok, b'SECRET-TOKEN' in before, b'SECRET-TOKEN' in after)
    """)
    out = subprocess.run([sys.executable, "-c", code, "SECRET-TOKEN"], capture_output=True, text=True, check=True).stdout.split()
    assert out == ["True", "True", "False"]


def test_launcher_wires_everything(bridge, monkeypatch):
    seen = {}
    monkeypatch.delenv("HACHI_GATEWAY_API_TOKEN", raising=False)
    scrubbed = []
    rc = launcher.main(["--bridge-url", bridge.url, "--bridge-token", bridge.token],
                       run_gateway=lambda h, p: seen.update(host=h, port=p, tok=os.environ["HACHI_GATEWAY_API_TOKEN"],
                                                            kr=type(keyring.get_keyring()).__name__),
                       scrub=lambda: scrubbed.append(1) or True)
    assert rc == 0 and scrubbed
    assert seen == {"host": "127.0.0.1", "port": 8787, "tok": "gw-tok", "kr": "AndroidBridgeKeyring"}


def test_launcher_rejects_bad_token_and_public_host(bridge):
    assert launcher.main(["--bridge-url", bridge.url, "--bridge-token", "bad"], run_gateway=lambda *a: None, scrub=lambda: True) == 3
    assert launcher.main(["--bridge-url", bridge.url, "--bridge-token", bridge.token, "--host", "0.0.0.0"],
                         run_gateway=lambda *a: None, scrub=lambda: True) == 2
