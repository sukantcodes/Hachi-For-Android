#!/data/data/com.termux/files/usr/bin/bash
# Hachi-For-Android: Termux installer. Idempotent; safe to re-run. Log: ~/install.log, report: ~/install-report.json
# Fixes found by the first device spike (Oppo CPH2373, Android 13, Python 3.14, Rust 1.100):
#   * Rust crates (pydantic-core, jiter, ...) need ANDROID_API_LEVEL for maturin.
#   * No Android wheels exist for sqlite-vec / onnxruntime / tokenizers on PyPI:
#       - onnxruntime -> Termux package; tokenizers -> TUR package; sqlite-vec -> official Android binary + shim.
# Rust compiles take a long time on a phone (10-40 min). Keep Termux in the foreground, charger on, screen awake.
set -u
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(dirname "$HERE")"
UP="$ROOT/upstream/hachi"
VENV="${HACHI_ANDROID_VENV:-$HOME/hachi-venv}"
LOG="$HOME/install.log"
REPORT="$HOME/install-report.json"
SVEC_VER=0.1.9
SVEC_URL="https://github.com/asg017/sqlite-vec/releases/download/v${SVEC_VER}/sqlite-vec-${SVEC_VER}-loadable-android-aarch64.tar.gz"
SVEC_SHA256=76f60d4d2d89d2e5070ef8f1868c52b140a10200dbe98b0c2ca7a4d02d483eaa
: > "$LOG"
say(){ printf '%s\n' "$*" | tee -a "$LOG"; }
step(){ say ""; say "=== $* ==="; }

[ "$(uname -m)" = aarch64 ] || { say "This installer targets aarch64 only (got $(uname -m))."; exit 1; }
[ -d "$UP/src/hachi" ] || { say "Upstream submodule missing. Run: git -C $ROOT submodule update --init"; exit 1; }
command -v termux-wake-lock >/dev/null 2>&1 && termux-wake-lock && say "wake lock acquired"

# --- build environment for Rust/C extensions -------------------------------------------------
export ANDROID_API_LEVEL="$(getprop ro.build.version.sdk)"
export CARGO_BUILD_JOBS="${CARGO_BUILD_JOBS:-2}"                 # phones run out of RAM with more
export CARGO_PROFILE_RELEASE_LTO="${CARGO_PROFILE_RELEASE_LTO:-off}"            # fat LTO needs several GB
export CARGO_PROFILE_RELEASE_CODEGEN_UNITS="${CARGO_PROFILE_RELEASE_CODEGEN_UNITS:-8}"
say "ANDROID_API_LEVEL=$ANDROID_API_LEVEL CARGO_BUILD_JOBS=$CARGO_BUILD_JOBS (LTO off)"

step "1/6 Termux packages (one at a time so a bad name cannot skip the rest)"
pkg update -y >>"$LOG" 2>&1
for p in python rust clang make binutils libffi openssl git curl python-numpy python-pillow python-cryptography; do
  if pkg install -y "$p" >>"$LOG" 2>&1; then say "  ok   $p"; else say "  FAIL $p"; fi
done
# Optional vector-memory packages. Failures here only reduce memory to keyword search.
if pkg install -y python-onnxruntime >>"$LOG" 2>&1; then say "  ok   python-onnxruntime (Termux package: C++ lib + Python bindings)"; else say "  FAIL python-onnxruntime (optional)"; fi
if pkg install -y tur-repo >>"$LOG" 2>&1; then
  pkg update -y >>"$LOG" 2>&1
  if pkg install -y python-tokenizers >>"$LOG" 2>&1; then say "  ok   python-tokenizers (TUR)"; else say "  FAIL python-tokenizers (optional)"; fi
else say "  FAIL tur-repo (optional; needed for tokenizers)"; fi

step "2/6 Python venv ($VENV) that can see Termux-provided packages"
python -m venv --system-site-packages "$VENV" >>"$LOG" 2>&1 || { say "venv creation failed, see $LOG"; exit 1; }
# shellcheck disable=SC1091
. "$VENV/bin/activate"
pip install -q -U pip wheel setuptools >>"$LOG" 2>&1
say "python $(python --version 2>&1), pip $(pip --version | cut -d' ' -f2)"

step "3/6 Hachi core dependencies (this is the long step: pydantic-core and jiter compile from source)"
# Same list as upstream pyproject, except `uvicorn[standard]` -> `uvicorn` (its extras are speed-ups; see below).
python - "$UP/pyproject.toml" > "$HOME/hachi-core-deps.txt" <<'PY'
import sys, tomllib
deps = tomllib.load(open(sys.argv[1], "rb"))["project"]["dependencies"]
print("\n".join(d.replace("uvicorn[standard]", "uvicorn") for d in deps))
PY
if pip install -r "$HOME/hachi-core-deps.txt" >>"$LOG" 2>&1; then
  say "  ok   all core dependencies installed together"
else
  say "  bulk install failed; retrying one by one to find the culprit(s)"
  while IFS= read -r d; do
    if pip install "$d" >>"$LOG" 2>&1; then say "  ok   $d"; else say "  FAIL $d"; fi
  done < "$HOME/hachi-core-deps.txt"
fi
# Speed-up extras of uvicorn[standard], best effort only (uvloop/httptools are C builds and may not compile).
for d in httptools watchfiles websockets python-dotenv pyyaml; do
  pip install -q "$d" >>"$LOG" 2>&1 && say "  ok   (optional) $d" || say "  skip (optional) $d"
done

step "4/6 Hachi + Android adapters"
pip install --no-deps -e "$UP" >>"$LOG" 2>&1 && say "  ok   hachi (editable, from pinned submodule)" || say "  FAIL hachi editable install"
pip install --no-deps -e "$ROOT/port" >>"$LOG" 2>&1 && say "  ok   hachi-android-port" || say "  FAIL hachi-android-port"

step "5/6 sqlite-vec (official Android aarch64 binary + shim; PyPI has no Android wheel)"
TMPD="$(mktemp -d)"
if curl -fsSL -o "$TMPD/svec.tgz" "$SVEC_URL" && echo "$SVEC_SHA256  $TMPD/svec.tgz" | sha256sum -c - >>"$LOG" 2>&1; then
  tar -xzf "$TMPD/svec.tgz" -C "$TMPD" && \
  pip install --no-deps "$ROOT/port/shims/sqlite_vec_android" >>"$LOG" 2>&1 && \
  cp "$TMPD/vec0.so" "$(python -c 'import sqlite_vec,os;print(os.path.dirname(sqlite_vec.__file__))')/vec0.so" && \
  say "  ok   sqlite-vec ${SVEC_VER} binary verified (sha256) and installed" || say "  FAIL sqlite-vec install"
else say "  FAIL sqlite-vec download or checksum"; fi
rm -rf "$TMPD"

step "6/6 Verification"
python "$HERE/termux_verify.py" "$REPORT" | tee -a "$LOG"; VRC=${PIPESTATUS[0]}
pip install -q pytest >>"$LOG" 2>&1
say ""; say "--- adapter tests on this device (port/tests) ---"
( cd "$ROOT/port" && python -m pytest -q -p no:cacheprovider tests 2>&1 | tail -8 ) | tee -a "$LOG"

say ""
say "Install finished (core usable exit code: $VRC). Send me: cat $REPORT   and   grep -E '^  (ok|FAIL|skip)' $LOG"
exit "$VRC"
