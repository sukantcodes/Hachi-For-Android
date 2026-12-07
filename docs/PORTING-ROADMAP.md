# PORTING-ROADMAP.md

Gate rule: a stage ends only when its exit criteria are met and recorded in FEATURE-PARITY.md. A successful desktop build is not Android device verification.

## Stage 1 — Upstream audit (IN PROGRESS)

Completed:
- Pinned original Hachi source and inventoried the repository.
- Recorded the desktop baseline (4,636 passed / 37 DNS-related failures in the restricted audit environment / 35 skipped); network-enabled upstream CI passed.
- Identified dependency and platform risks, current ObjectGraph skills/packs, declared tools and REST routes.
- Documented upstream changes: ChromaDB removal, current memory stack, pre-release status and trademark requirements.

Remaining:
- Finish permission-tier extraction for each tool.
- Enumerate dynamically registered tools from a live gateway.
- Complete frontend/QA test inventory and read remaining architecture decision records.
- Reconcile the final audit inventory against the pinned source.

Exit: all upstream modules, tools, routes, skills, tests and security boundaries have an auditable inventory.

## Stage 2 — Runtime foundation (ENGINE SPIKE VERIFIED; APP DEVICE VERIFICATION PENDING)

Completed:
- Selected Termux-hosted Python runtime with native Kotlin controller (ADR in docs/ANDROID-ARCHITECTURE.md).
- Termux installer and Python adapter package.
- Python launcher, loopback bridge, Android-backed keyring adapter and bridge watchdog.
- SQLite-vec Android shim and device dependency spike.
- Native Kotlin foreground service, encrypted secret store and Termux RUN_COMMAND launcher.
- Authenticated native gateway client for session creation, message submission and transcript retrieval.
- Basic native chat surface wired to the gateway client.
- JVM contract tests and CI Android debug build.

Device evidence already recorded:
- Oppo K10 / Android 13: core Hachi dependencies installed and Hachi CLI imports.
- Vector dependencies import and SQLite-vec KNN smoke test works.
- Python gateway smoke test passed using a fake bridge: health/readiness, auth and watchdog shutdown.
- Bridge token was not visible in the running engine's process command line.

Still pending:
1. Install the actual debug APK on the Oppo K10.
2. Verify the Android Keystore-backed vault on-device.
3. Verify the real Kotlin BridgeServer ↔ Termux Python BridgeClient handshake.
4. Verify RUN_COMMAND launches the installed hachi-android command from the app.
5. Verify authenticated health/readiness, session creation, chat and transcript restore through the real Android app.
6. Re-run the device smoke test with loopback-only binding checks and repeat on the Redmi Pad SE.

Exit: the real APK starts/stops the real Hachi gateway on-device, authenticates to it, and survives a stop/restart cycle without orphan processes or lost secrets.

## Stage 3 — Core Hachi port (NOT STARTED)

Port and verify the original execution loop, budgets, planning, tool registry, ObjectGraph engine, bundled skills, delegation, SQLite memory, vector embeddings, knowledge graph, provider abstraction, streaming and tool calling. Keep upstream modules unchanged where possible; implement adapters through upstream interfaces.

Exit: original agent can complete a multi-step task using registered tools, skills, memory and a configured model on Android.

## Stage 4 — Android adapters (NOT STARTED)

Implement SAF files, permission-gated Termux shell, notifications, scheduler/job queue, browser, voice, vision, OAuth and Android device adapters. Each adapter needs positive, negative and permission-boundary tests.

## Stage 5 — Native interface (FOUNDATION STARTED)

A basic native chat screen now submits authenticated messages to the Hachi gateway and restores persisted session messages. It currently uses the gateway's blocking message response; streaming/SSE, tool/delegation timeline, approvals, skills/memory/model/permission/log screens and WebView frontend remain.

Exit: a usable Android interface exposes the original Hachi capabilities without duplicating or bypassing the engine.

## Stage 6 — Verification (NOT STARTED)

Run compatible upstream tests on-device; add per-tool and per-skill tests; test interruption/recovery, persistence, malicious-skill and prompt-injection fixtures, security boundaries, performance and battery impact.

## Stage 7 — Release (NOT STARTED)

Produce debug/release APKs, reproducible build instructions, install guide, feature-parity report, known limitations and release notes. CI should include lint, JVM tests, Android build and instrumented tests.

## External requirements

- Physical device access is needed for APK installation, Termux RUN_COMMAND and Keystore verification; CI cannot substitute for these.
- A DeepSeek API key must be entered by the owner in the app before live provider streaming/tool-call tests. Never request the key in chat or commit it.
- Any platform restriction must be recorded as a limitation and paired with the closest safe Android equivalent; never mark it as parity without a test.
