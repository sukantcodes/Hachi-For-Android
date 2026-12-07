# FEATURE-PARITY.md

Statuses: NOT STARTED · IN PROGRESS · IMPLEMENTED · VERIFIED ON ANDROID · BLOCKED
Rule: nothing is VERIFIED ON ANDROID without a recorded test on real ARM64 hardware.
Upstream commit: `6a15255f`. Desktop baseline: 4636 pass / 37 fail (DNS, sandbox) / 35 skip.

| # | Feature | Upstream impl | Android impl | Status | Tests | Limitations / notes |
|---|---|---|---|---|---|---|
| 1 | Agent loop, budgets, iteration limits | `core/agent`, `core/runtime` | TBD (reuse) | NOT STARTED | — | |
| 2 | Planning / multi-step | `core/agent`, workflow tools | TBD | NOT STARTED | — | |
| 3 | Tool registry | `core/agent.ToolRegistry`, `tools/registration.py` | TBD | NOT STARTED | — | Android tools must register here |
| 4 | Built-in tools (browser, config, delegation, files, google, memory, messaging, notifications, og, os, presentation, rest, sandbox, schedule, search, vision, voice, workflow, MCP) | `tools/` | TBD | NOT STARTED | — | Per-tool rows to be added after tool-name inventory |
| 5 | `.og` engine (parse/lint/serialize/assertions) | `og_engine/` | TBD (pure Python) | NOT STARTED | — | Low risk |
| 6 | Bundled skills (35) + 5 packs | `default_skills/`, `packs/` | TBD | NOT STARTED | — | Test each |
| 7 | Skill install/remove/update/validate/versions | `core/skills`, `cli` | TBD | NOT STARTED | — | |
| 8 | Sub-agents / delegation | `tools/delegation_tools.py` | TBD | NOT STARTED | — | |
| 9 | Persistent memory (SQLite + .og files) | `core/memory` | TBD | NOT STARTED | — | |
| 10 | Vector search (sqlite-vec + ONNX) | `_vectors.py`, `_embeddings.py` | `sqlite_vec` shim + official Android aarch64 binary (sha256-pinned); `onnxruntime` from Termux pkg; `tokenizers` from TUR | IN PROGRESS | Desktop: shim passes own tests + upstream's 14 vector/memory tests. **Device (Oppo K10, A13): sqlite-vec loads + answers KNN; `onnxruntime` 1.32.0 (Termux `python-onnxruntime`) imports with NNAPI/XNNPACK/CPU providers; `tokenizers` 0.23.3 (TUR) imports; upstream `vector_search_supported()` = True.** | Still unproven on device: embedding model download + real embedding, and upstream vector tests (run `termux-upstream-tests.sh`). |
| 11 | Knowledge graph | `_graph.py`, `_graph_recall.py` | TBD | NOT STARTED | — | Verify it is still wired upstream |
| 12 | ChromaDB | **removed upstream (ADR-0010)** | n/a | n/a | — | Not ported; upstream decision |
| 13 | Provider abstraction (Anthropic, OpenAI-compat incl. Gemini) | `core/providers` | Android Keystore-backed `GEMINI_API_KEY` + launcher selects upstream `gemini` provider (`gemini-3.8-flash`); migrates retired 2.0 model IDs | IN PROGRESS | CI pending; physical-device key validation/chat pending | Other provider kinds remain available in upstream; no Anthropic key required for Android default |
| 14 | DeepSeek configured provider | OpenAI-compat preset | TBD | NOT STARTED | — | Identifier unconfirmed; see ANDROID-ARCHITECTURE §5 |
| 15 | Streaming + tool calling | `core/llm`, `test_streaming` | TBD | NOT STARTED | — | |
| 16 | REST API + SSE gateway | `gateway/` | Upstream gateway runs under Termux; Kotlin client currently implements authenticated sessions/messages/history (blocking response) | IN PROGRESS | Python fake-bridge device smoke covers health/readiness/auth; native session API contract covered by JVM tests (CI pending) | SSE streaming and real APK ↔ gateway verification pending |
| 17 | Web UI | `frontend/` | TBD (WebView or native) | NOT STARTED | — | |
| 18 | Voice (STT/TTS) | `tools/voice_tools`, `core/devices/_voice` | TBD | NOT STARTED | — | |
| 19 | Vision | `tools/vision_tools` | TBD | NOT STARTED | — | |
| 20 | Browser automation | `tools/browser_tools`, playwright | TBD | NOT STARTED | — | HIGH RISK |
| 21 | Permission gate / approvals | `core/security/_permissions`, `_approvals` | TBD | NOT STARTED | — | |
| 22 | Credential vault / secret store | `_credential_vault`, `_secret_store` (keyring) | `port/hachi_android` keyring backend -> loopback bridge -> app `EncryptedSecretStore` (AES-256-GCM, Android Keystore key, AAD-bound entries) | IMPLEMENTED | Python: 12 tests vs real upstream `KeyringSecretStore` (chunking, fail-closed when bridge down, canary-not-on-disk). Kotlin: JVM tests for vault + shared bridge contract over real HTTP. CI green. | Python adapter tests also pass on device (14/14, Oppo K10). **Keystore path not verified**: JVM tests use a plain AES key. Needs APK run on device. |
| 23 | Net guard / SSRF | `_net_guard.py` | TBD | NOT STARTED | — | |
| 24 | Secret scanner, untrusted-content, memory guard | `core/security` | TBD | NOT STARTED | — | |
| 25 | Python sandbox tool | `_sandbox.py`, `sandbox_tools.py` | TBD | NOT STARTED | — | Upstream: not a true sandbox |
| 26 | Terminal/shell tools | `tools/os_tools.py` | Termux/own-process adapter | NOT STARTED | — | |
| 27 | Scheduler / job queue / durable runs | `jobs/`, ADR-0004 | WorkManager bridge? | NOT STARTED | — | Doze/battery limits |
| 36 | Engine lifecycle (start/stop/health/orphan prevention) | `hachi gateway`, `/health` | Foreground `EngineService` + Termux RUN_COMMAND launch + health monitor; engine watchdog exits when bridge is gone | IMPLEMENTED | Watchdog: desktop test. Service/launch: compiles in CI; health client JVM-tested. | Engine-side watchdog verified on device (exit 22 s after bridge loss). **App service + Termux launch intent not verified.** No auto-restart/backoff yet. Intent extras follow Termux docs from memory. |
| 37 | Launch-secret hygiene | n/a (port-specific) | Bridge token passed as argv then scrubbed in `/proc/self/cmdline` | VERIFIED ON ANDROID | Desktop test + **device smoke test (Oppo K10, kernel 4.19): bridge token absent from /proc cmdline of the running engine.** | Best effort; same-uid processes can still read `/proc/<pid>/environ` (gateway token is in env, an upstream requirement). Needs shell-tool hardening, see ARCHITECTURE §0 notes. |
| 28 | Messaging channels (Telegram, Discord, Slack, WhatsApp) | `channels/` | TBD | NOT STARTED | — | |
| 29 | Integrations (Google, Notion, Slack, OAuth) | `integrations/` | TBD | NOT STARTED | — | OAuth redirect on Android |
| 30 | MCP client | `core/mcp` | TBD | NOT STARTED | — | stdio MCP servers need process spawn |
| 31 | Observability / logging / audit | `core/obs` | TBD | NOT STARTED | — | |
| 32 | CLI | `cli/` | Termux mode | NOT STARTED | — | |
| 33 | TUI cockpit | `tui/` | Termux mode only | NOT STARTED | — | |
| 34 | Backup/restore, sessions, evals | `core/memory/_backup`, `core/eval` | TBD | NOT STARTED | — | |
| 35 | Upstream test suite (358 files) | `tests/` | — | NOT STARTED | Desktop: 4636/37/35 | Android run pending |
| 38 | Termux install of core engine (Python 3.14, Rust-built pydantic-core/jiter) | upstream `pyproject` core deps | `scripts/termux-install.sh` (ANDROID_API_LEVEL, 2 jobs, LTO off) | VERIFIED ON ANDROID | Oppo K10 (CPH2373), Android 13: all 16 core deps installed; `hachi` and `hachi.cli.main` import; verifier reports core_usable=True; port adapter tests 14/14 pass on device. | One device so far; Redmi Pad SE untested. Gateway has not yet been run on device (smoke test pending). |
| 39 | Gateway start via launcher + vault-through-bridge + auth + self-shutdown | `hachi gateway`, `_secret_store` | `hachi-android` + bridge | VERIFIED ON ANDROID | **Device smoke test (Oppo K10, Android 13, Termux Py 3.14): /health after 8 s, /readiness 200, 401 without token / 200 with bridge-delivered token, provider key read through the bridge, engine exited 22 s after the bridge died.** Same test passes on desktop and in CI. | The bridge used on device was the Python fake, not the Kotlin app (Keystore) yet. Loopback-only bind: now probed by network, re-run pending. Redmi Pad SE untested. |
| 40 | Native Android chat + session history | Upstream `/sessions` and `/sessions/{id}/messages` | Kotlin `GatewayClient` + native `MainActivity`; session ID stored in app preferences; gateway token remains memory-only | IMPLEMENTED | Authenticated session/create-message-history JVM contract test passed; Android debug APK build passed in CI (run #23) | Blocking gateway response only; SSE streaming, real APK/Keystore bridge and physical-device chat test pending |
