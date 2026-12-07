#!/usr/bin/env bash
# On-device smoke test, no APK needed: fake bridge + real `hachi-android` launcher + real upstream gateway.
# Checks: gateway comes up, launch token is hidden from /proc cmdline, engine exits when the bridge dies.
# Usage: bash scripts/termux-smoke.sh        (VENV=~/hachi-venv by default)
set -u
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; ROOT="$(dirname "$HERE")"
VENV="${VENV:-$HOME/hachi-venv}"; PORT="${PORT:-18787}"
OUT="${SMOKE_REPORT:-$HOME/smoke-report.txt}"
. "$VENV/bin/activate" || exit 1
W="$(mktemp -d)"; : > "$OUT"
res(){ printf '%-34s %s\n' "$1" "$2" | tee -a "$OUT"; }
cleanup(){ kill "${BPID:-}" "${EPID:-}" 2>/dev/null; rm -rf "$W"; }; trap cleanup EXIT
TOKEN="smoke-$(head -c 12 /dev/urandom | od -An -tx1 | tr -d ' \n')"

# Dummy provider key lives ONLY in the fake bridge (never in env/disk): proves the vault->bridge path.
python "$ROOT/port/dev_bridge.py" "$W/bridge.json" "$TOKEN" "$PORT" "ANTHROPIC_API_KEY=sk-ant-smoke-dummy" & BPID=$!
for _ in $(seq 1 50); do [ -s "$W/bridge.json" ] && break; sleep 0.2; done
[ -s "$W/bridge.json" ] || { res "fake bridge starts" FAIL; exit 1; }
URL="$(python -c "import json,sys;print(json.load(open(sys.argv[1]))['url'])" "$W/bridge.json")"
res "fake bridge starts" "ok ($URL)"

mkdir -p "$W/home"
HOME="$W/home" python -m hachi_android.launcher --bridge-url "$URL" --bridge-token "$TOKEN" --port "$PORT" >"$W/engine.log" 2>&1 & EPID=$!
UP=""; for i in $(seq 1 120); do
  kill -0 "$EPID" 2>/dev/null || { res "engine process alive" "FAIL (exited early)"; tail -15 "$W/engine.log" | tee -a "$OUT"; exit 1; }
  curl -fsS "http://127.0.0.1:$PORT/health" -o "$W/health.json" 2>/dev/null && { UP=$i; break; }; sleep 1
done
if [ -n "$UP" ]; then res "gateway /health" "ok after ${UP}s: $(head -c 200 "$W/health.json")"; else res "gateway /health" "FAIL (no answer in 120s)"; tail -20 "$W/engine.log" | tee -a "$OUT"; exit 1; fi
RC=$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$PORT/readiness"); res "gateway /readiness HTTP" "$RC (200=ready, 503=up but not ready)"
AC=$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$PORT/capabilities"); res "protected route without token" "HTTP $AC (expect 401/403)"
AC2=$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer smoke-gateway-token" "http://127.0.0.1:$PORT/capabilities"); res "protected route with token" "HTTP $AC2 (expect 200)"

if tr '\0' ' ' < "/proc/$EPID/cmdline" | grep -q "$TOKEN"; then res "bridge token hidden from cmdline" "FAIL (visible)"; else res "bridge token hidden from cmdline" "ok"; fi
# Loopback-only bind: inspect the LOCAL address column ($4) of ss/netstat (the peer column always shows 0.0.0.0:*).
LADDR="$( (ss -ltn 2>/dev/null || netstat -ltn 2>/dev/null) | awk -v p=":$PORT\$" '$4 ~ p {print $4}' )"
if [ -z "$LADDR" ]; then
  # Android denies ss/netstat to apps, so probe instead: connect to the gateway port on this device's outward-facing IP.
  PROBE="$(python - "$PORT" <<'PY'
import socket, sys
port = int(sys.argv[1])
try:
    u = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); u.connect(("192.0.2.1", 9)); ip = u.getsockname()[0]; u.close()  # no packet is sent
except OSError:
    print("noip"); raise SystemExit
if ip.startswith("127."):
    print("noip"); raise SystemExit
try:
    socket.create_connection((ip, port), timeout=3).close(); print(f"OPEN {ip}")
except OSError:
    print(f"closed {ip}")
PY
)"
  case "$PROBE" in
    closed*) res "gateway bound to loopback only" "ok (refused on ${PROBE#closed })" ;;
    OPEN*)   res "gateway bound to loopback only" "FAIL (reachable on ${PROBE#OPEN })" ;;
    *)       res "gateway bound to loopback only" "unchecked (no network address to probe; try with Wi-Fi/mobile data on)" ;;
  esac
elif printf '%s\n' "$LADDR" | grep -qvE '^(127\.0\.0\.1|\[::1\]|::1):'; then res "gateway bound to loopback only" "FAIL (listening on: $(echo $LADDR))"
else res "gateway bound to loopback only" "ok ($(echo $LADDR))"; fi

kill "$BPID" 2>/dev/null; wait "$BPID" 2>/dev/null; T0=$(date +%s)
for i in $(seq 1 120); do kill -0 "$EPID" 2>/dev/null || { res "engine exits after bridge dies" "ok after $(( $(date +%s)-T0 ))s"; DONE=1; break; }; sleep 1; done
[ "${DONE:-}" = 1 ] || res "engine exits after bridge dies" "FAIL (still running after 120s)"
echo; echo "Report saved to $OUT"
