#!/usr/bin/env bash
# Run gradle, and re-emit error lines as GitHub annotations so failures are readable without raw logs.
set -uo pipefail
gradle --no-daemon --console=plain "$@" 2>&1 | tee /tmp/gradle.log
rc=${PIPESTATUS[0]}
if [ "$rc" -ne 0 ]; then
  grep -E "^e: |error:|FAILED|Exception|What went wrong|Could not|> Task .* FAILED|AssertionError|expected" /tmp/gradle.log | sort -u | head -25 | while IFS= read -r l; do
    echo "::error::${l:0:900}"
  done
fi
exit "$rc"
