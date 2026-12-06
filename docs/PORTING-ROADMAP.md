# PORTING-ROADMAP.md

Gate rule: a stage ends only when its exit criteria are met and recorded in FEATURE-PARITY.md.

## Stage 1 — Audit (IN PROGRESS)
Done: clone, structure inventory, desktop baseline (4636/37/35), dependency risk list, upstream contradictions found (ChromaDB removed, trademark, DeepSeek id).
Remaining: tool-by-tool + route inventory; run frontend/qa tests; re-run 37 DNS failures with network; read ADRs; fix this doc set after review.
Exit: user approves audit and the open decisions below.

## Stage 2 — Runtime foundation (code done off-device; device verification pending)
Done (CI-tested, not on device): Keystore bridge + keyring backend, launcher, watchdog, foreground service, Termux launch, health monitor, debug APK.
Pending: dependency spike results -> Termux install script; first on-device run of the APK + engine.
Original plan:
1. Spike on a physical ARM64 device: Termux `pip install` + Chaquopy build of all deps; record per-wheel result.
2. Run upstream test subset on device.
3. Pick runtime (A/B/C) and write ADR.
4. Kotlin shell: foreground service, loopback gateway start/stop/health, token handling.
Exit: gateway answers `/health` on device and survives kill/restart.

## Stage 3 — Core port
Pin upstream (subtree), minimal patch series; storage backend choice proven (sqlite-vec vs fts5); streaming + tool calling against real provider; delegation; persistence across restarts.

## Stage 4 — Adapters
Keystore secret store → SAF files → shell → notifications → scheduler → browser → voice; each with a permission-enforcement test.

## Stage 5 — UI
Chat/stream, tool + delegation timeline, approvals, memory/skills/model/permission/log screens, WebView of upstream frontend.

## Stage 6 — Verification
Full upstream tests on device; per-tool and per-skill tests; kill/interrupt recovery; security tests (malicious skill, prompt injection fixtures from upstream); performance/battery.

## Stage 7 — Release
Debug/release APK, CI (GitHub Actions: lint, JVM tests, instrumented tests on emulator + device farm if available), reproducible build doc, install guide, parity report, known limitations.

## Decisions (see ANDROID-ARCHITECTURE §0)
Runtime Termux-hosted + Kotlin controller; unofficial-port naming; Keystore via bridge; DeepSeek via OpenAI-compat with discovered id; v1 vs v1.1 scope split.

## Still needs the owner (cannot be done by me)
1. Create/point me to the GitHub repo access for commits; I can only hand over files here.
2. Run the Stage 2 spike on the devices (Termux install + a script I provide) and paste results back.
3. Later: enter a DeepSeek key in the app for live streaming/tool-call tests.
