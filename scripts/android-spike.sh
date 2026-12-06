#!/data/data/com.termux/files/usr/bin/bash
# Hachi-For-Android Stage 2 spike. Run inside Termux (F-Droid/GitHub build).
# Installs nothing outside Termux. Writes spike-report.json; reads no secrets.
# Usage: bash android-spike.sh [path-to-upstream-hachi-checkout]
set -u
SRC="${1:-$HOME/hachi}"
OUT="$HOME/spike-report.json"
LOG="$HOME/spike.log"
: > "$LOG"
say(){ printf '%s\n' "$*" | tee -a "$LOG"; }

say "== device =="
say "arch: $(uname -m)  kernel: $(uname -r)"
say "android: $(getprop ro.build.version.release 2>/dev/null)  sdk: $(getprop ro.build.version.sdk 2>/dev/null)"
say "model: $(getprop ro.product.model 2>/dev/null)  rom: $(getprop ro.build.display.id 2>/dev/null)"

say "== base packages (best effort) =="
pkg update -y >>"$LOG" 2>&1
pkg install -y python git clang rust make libffi openssl libxml2 libxslt \
  python-numpy python-pillow python-cryptography sqlite >>"$LOG" 2>&1 \
  || say "WARN: some pkg installs failed, see $LOG"
python --version | tee -a "$LOG"

if [ ! -d "$SRC" ]; then
  say "== cloning upstream =="
  git clone https://github.com/OpenGigantic/hachi "$SRC" >>"$LOG" 2>&1 || { say "clone failed"; exit 1; }
fi

say "== venv =="
python -m venv --system-site-packages "$HOME/spike-venv" >>"$LOG" 2>&1
# shellcheck disable=SC1091
. "$HOME/spike-venv/bin/activate"
pip install -q -U pip wheel >>"$LOG" 2>&1

# Each dependency separately so one failure doesn't hide the rest.
DEPS="pydantic fastapi starlette python-multipart uvicorn anthropic httpx platformdirs tomlkit typer rich textual tzdata numpy tokenizers onnxruntime sqlite-vec cryptography Pillow keyring playwright"
RESULTS=""
for d in $DEPS; do
  say "-- pip install $d"
  if timeout 1500 pip install -q "$d" >>"$LOG" 2>&1; then r=ok; else r=FAIL; fi
  say "   $d: $r"
  RESULTS="$RESULTS$d=$r;"
done

say "== install upstream (no deps) and import-check =="
pip install -q --no-deps -e "$SRC" >>"$LOG" 2>&1 && IMP=ok || IMP=FAIL
python - "$RESULTS" "$IMP" "$OUT" <<'PY'
import json, sys, sqlite3, platform, importlib
res = dict(kv.split("=") for kv in sys.argv[1].split(";") if kv)
rep = {"pip": res, "upstream_editable_install": sys.argv[2],
       "python": platform.python_version(), "machine": platform.machine(), "checks": {}}
def chk(name, fn):
    try: rep["checks"][name] = fn() or "ok"
    except Exception as e: rep["checks"][name] = f"FAIL: {type(e).__name__}: {e}"
def vec():
    import sqlite_vec
    c = sqlite3.connect(":memory:"); c.enable_load_extension(True)
    sqlite_vec.load(c); return "vec_version=" + c.execute("select vec_version()").fetchone()[0]
chk("sqlite_load_extension+sqlite-vec", vec)
chk("fts5", lambda: sqlite3.connect(":memory:").execute("create virtual table t using fts5(x)") and "ok")
chk("onnxruntime", lambda: importlib.import_module("onnxruntime").__version__)
chk("pydantic_core", lambda: importlib.import_module("pydantic_core").__version__)
chk("cryptography", lambda: importlib.import_module("cryptography").__version__)
chk("hachi import", lambda: importlib.import_module("hachi") and "ok")
json.dump(rep, open(sys.argv[3], "w"), indent=2)
print(json.dumps(rep, indent=2))
PY

say "== upstream unit tests (offline-safe subset) =="
pip install -q pytest pytest-xdist >>"$LOG" 2>&1
( cd "$SRC" && timeout 1200 python -m pytest -q -x tests/unit -p no:cacheprovider 2>&1 | tail -5 ) | tee -a "$LOG"
say "Done. Send me $OUT (and the tail of $LOG if anything FAILed)."
