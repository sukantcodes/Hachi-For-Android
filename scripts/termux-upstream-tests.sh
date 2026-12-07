#!/usr/bin/env bash
# Runs the UPSTREAM Hachi test suite on this device (Android baseline for FEATURE-PARITY row 35).
# Long: ~15-40 min on a phone. Keep Termux in foreground, charger on. Results: ~/upstream-tests.txt
# Usage: bash scripts/termux-upstream-tests.sh [pytest-args...]   e.g.  -k memory   or   tests/unit
set -u
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; ROOT="$(dirname "$HERE")"
VENV="${VENV:-$HOME/hachi-venv}"; UP="$ROOT/upstream/hachi"; OUT="${OUT:-$HOME/upstream-tests.txt}"
. "$VENV/bin/activate" || exit 1
command -v termux-wake-lock >/dev/null 2>&1 && termux-wake-lock
pip install -q pytest pytest-xdist >/dev/null 2>&1 || { echo "could not install pytest"; exit 1; }
cd "$UP" || exit 1
echo "device: $(getprop ro.product.model 2>/dev/null) android $(getprop ro.build.version.release 2>/dev/null) python $(python --version 2>&1)" | tee "$OUT"
echo "upstream commit: $(git rev-parse HEAD)" | tee -a "$OUT"
START=$(date +%s)
python -m pytest -q -p no:cacheprovider -n "${WORKERS:-2}" -rfE --tb=line "${@:-tests}" 2>&1 | tee "$HOME/upstream-tests.full.log" | tail -n 400 > "$HOME/upstream-tests.tail.log"
echo "elapsed: $(( $(date +%s)-START ))s" | tee -a "$OUT"
{ echo "--- summary line"; grep -E "[0-9]+ (passed|failed)" "$HOME/upstream-tests.tail.log" | tail -1
  echo "--- failures/errors (first 80)"; grep -E "^(FAILED|ERROR) " "$HOME/upstream-tests.tail.log" | cut -c1-220 | head -80; } | tee -a "$OUT"
echo; echo "Send me: cat $OUT"
