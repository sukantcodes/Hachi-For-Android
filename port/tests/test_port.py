import json, os, subprocess, sys, textwrap, threading, urllib.request, urllib.error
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
    # Provider selection is covered separately; this test isolates bridge wiring.
    monkeypatch.setattr(launcher, "configure_gemini_default", lambda: None)
    monkeypatch.delenv("HACHI_GATEWAY_API_TOKEN", raising=False)
    scrubbed = []
    rc = launcher.main(["--bridge-url", bridge.url, "--bridge-token", bridge.token],
                       run_gateway=lambda h, p: seen.update(host=h, port=p, tok=os.environ["HACHI_GATEWAY_API_TOKEN"],
                                                            kr=type(keyring.get_keyring()).__name__),
                       scrub=lambda: scrubbed.append(1) or True)
    assert rc == 0 and scrubbed
    assert seen == {"host": "127.0.0.1", "port": 8787, "tok": "gw-tok", "kr": "AndroidBridgeKeyring"}



def test_configure_gemini_default_uses_android_keyring(monkeypatch):
    from types import SimpleNamespace

    monkeypatch.setattr(keyring, "get_password", lambda service, username: (
        "test-gemini-key" if (service, username) == ("hachi", "GEMINI_API_KEY") else None
    ))
    monkeypatch.delenv("ANTHROPIC_API_KEY", raising=False)
    config = SimpleNamespace(provider=SimpleNamespace(kind="anthropic"))
    written = []
    monkeypatch.setattr(launcher, "load_effective_config", lambda: config)
    monkeypatch.setattr(launcher, "write_global_config", lambda cfg: written.append(cfg))

    launcher.configure_gemini_default()

    assert os.environ["GEMINI_API_KEY"] == "test-gemini-key"
    assert config.provider.kind == "gemini"
    assert config.provider.model == launcher.ANDROID_GEMINI_DEFAULT_MODEL
    assert config.provider.api_key_ref == "GEMINI_API_KEY"
    assert config.provider.api_key_env == "GEMINI_API_KEY"
    assert written == [config]


@pytest.mark.parametrize(
    "old_model",
    ["gemini-2.0-flash", "gemini-2.0-flash-lite", "claude-haiku-4-5"],
)
def test_configure_gemini_default_migrates_legacy_model_without_losing_key_ref(monkeypatch, old_model):
    from types import SimpleNamespace

    monkeypatch.setattr(keyring, "get_password", lambda *_: "test-gemini-key")
    monkeypatch.delenv("ANTHROPIC_API_KEY", raising=False)
    config = SimpleNamespace(provider=SimpleNamespace(
        kind="gemini", model=old_model,
        api_key_ref="GEMINI_API_KEY", api_key_env="GEMINI_API_KEY",
    ))
    written = []
    monkeypatch.setattr(launcher, "load_effective_config", lambda: config)
    monkeypatch.setattr(launcher, "write_global_config", lambda cfg: written.append(cfg))

    launcher.configure_gemini_default()

    assert config.provider.kind == "gemini"
    assert config.provider.model == launcher.ANDROID_GEMINI_DEFAULT_MODEL
    assert config.provider.api_key_ref == "GEMINI_API_KEY"
    assert config.provider.api_key_env == "GEMINI_API_KEY"
    assert written == [config]


def test_configure_gemini_default_fails_without_key(monkeypatch):
    monkeypatch.setattr(keyring, "get_password", lambda *_: None)
    with pytest.raises(RuntimeError, match="Google AI Studio Gemini key"):
        launcher.configure_gemini_default()


def test_launcher_rejects_bad_token_and_public_host(bridge):
    assert launcher.main(["--bridge-url", bridge.url, "--bridge-token", "bad"], run_gateway=lambda *a: None, scrub=lambda: True) == 3
    assert launcher.main(["--bridge-url", bridge.url, "--bridge-token", bridge.token, "--host", "0.0.0.0"],
                         run_gateway=lambda *a: None, scrub=lambda: True) == 2


def test_watchdog_fires_when_bridge_dies():
    with FakeBridge() as b:
        c = BridgeClient(b.url, b.token, timeout=0.5)
        fired = threading.Event()
        t = launcher.start_watchdog(c, on_dead=fired.set, interval=0.05, max_failures=3)
        assert not fired.wait(0.4), "must not fire while bridge is healthy"
    assert fired.wait(5), "must fire after bridge disappears"
    t.join(2)


CONTRACT = json.loads((Path(__file__).parents[2] / "contract" / "bridge_v1.json").read_text())


def test_fake_bridge_matches_shared_contract():
    """The same fixture is executed by the Kotlin suite against the real handler."""
    st = CONTRACT["setup"]
    with FakeBridge(token=st["bridge_token"], gateway_token=st["gateway_token"], port=st["gateway_port"]) as b:
        for case in CONTRACT["cases"]:
            req = urllib.request.Request(b.url + case["path"], method=case["method"],
                                         data=None if case["body"] is None else case["body"].encode())
            if case["auth"]:
                req.add_header("Authorization", f"Bearer {st['bridge_token']}")
            if case["body"] is not None:
                req.add_header("Content-Type", "application/json")
            try:
                with urllib.request.urlopen(req, timeout=5) as r:
                    status, body = r.status, r.read()
            except urllib.error.HTTPError as e:
                status, body = e.code, e.read()
            assert status == case["status"], case["name"]
            assert json.loads(body) == case["json"], case["name"]


def test_configure_gemini_default_migrates_generic_model_fallback(monkeypatch):
    from types import SimpleNamespace

    monkeypatch.setattr(keyring, "get_password", lambda *_: "test-gemini-key")
    monkeypatch.delenv("ANTHROPIC_API_KEY", raising=False)
    config = SimpleNamespace(provider=SimpleNamespace(
        kind="gemini", model="claude-haiku-4-5",
        api_key_ref="GEMINI_API_KEY", api_key_env="GEMINI_API_KEY",
    ))
    written = []
    monkeypatch.setattr(launcher, "load_effective_config", lambda: config)
    monkeypatch.setattr(launcher, "write_global_config", lambda cfg: written.append(cfg))

    launcher.configure_gemini_default()

    assert config.provider.kind == "gemini"
    assert config.provider.model == launcher.ANDROID_GEMINI_DEFAULT_MODEL
    assert config.provider.api_key_ref == "GEMINI_API_KEY"
    assert config.provider.api_key_env == "GEMINI_API_KEY"
    assert written == [config]
