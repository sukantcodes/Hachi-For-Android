# ANDROID-ARCHITECTURE.md

## 0. Decisions (owner delegated the choices; recorded 2026-12-07)
| # | Decision | Reasoning |
|---|---|---|
| D1 | **Runtime = Termux-hosted Hachi engine (option B) + native Kotlin app as controller/UI.** Embedded Python (A) is deferred, to be re-evaluated after v1. | Owner accepts a Termux dependency. Termux gives a real Linux userland where upstream runs near-unmodified, which best serves "preserve, don't rewrite". Embedded wheels for pydantic-core/cryptography/onnxruntime are a larger unknown. |
| D2 | Repo name `Hachi-For-Android` stays. App display name: **"Hachi for Android (unofficial port)"**; Termux command `hachi-android`; own applicationId; no Hachi logo. | Trademark policy permits clearly unofficial forks; avoids needing permission. Courtesy email to legal@opengigantic.com still advised before public release. |
| D3 | **Secrets stay in the app.** Keys are encrypted with Android Keystore; the engine gets them via an `AndroidBridgeSecretStore` that asks the app over an authenticated loopback bridge, held in memory only. No keys written to Termux home. | Implements the Keystore requirement even though the engine runs in Termux. Exact IPC (loopback bridge vs RUN_COMMAND env) to be security-reviewed in the Stage 2 spike. |
| D4 | **Model: DeepSeek via upstream's OpenAI-compatible provider**, base `https://api.deepseek.com`, id chosen from the live `/models` list. Interim editable default `deepseek-v4-flash` (named by multiple independent sources; first-party "V4.1" id unconfirmed). No key needed from you in chat; enter it in the app's settings later. | Avoids hardcoding an unverified id. |
| D5 | **v1 scope** = agent loop/budgets, core tools (os, files, memory, og/skills, delegation, schedule, notifications, search, vision, basic voice), 35 skills, SQLite memory, gateway+SSE, upstream web UI in WebView, full security layer, Kotlin UI. **v1.1** = messaging channels, Google/Notion/Slack OAuth integrations, browser automation, presentation tool, TUI. | Deferral is scheduling, not removal; every deferred item stays in FEATURE-PARITY as NOT STARTED. |
| D6 | Vector search: try sqlite-vec in Termux's SQLite; if it fails, ship `fts5_only` labeled reduced parity. | Never silently fall back to in-memory. |

**Security notes from implementation (open items, not solved):**
- Any app on the device can connect to loopback ports; the bridge therefore requires a per-launch random bearer token, compared in constant time.
- The bridge token travels to Termux as a command-line argument, which the launcher blanks in `/proc/self/cmdline` immediately. This narrows, not eliminates, exposure to same-uid processes (including agent-run shell commands). TODO: block `/proc/*/cmdline` and `/proc/*/environ` reads in the shell-tool permission policy; evaluate a stdin/file handoff if Termux supports it.
- If the bridge is unreachable the secret store reports `unavailable` and writes fail unless `HACHI_SECRET_PASSPHRASE` is set (upstream's encrypted-file fallback); secrets are never silently stored in plaintext.

**Device matrix** (as reported): Oppo K10 and Redmi Pad SE, Android 13 and Android 16 (which device runs which version to be recorded when testing begins). Known platform factors to verify on-device, not assume: Termux must come from F-Droid or GitHub (not Play Store); `allow-external-apps=true` is required for RUN_COMMAND; Android 12+ may kill Termux child processes in the background ("phantom process killer") and ColorOS/HyperOS add their own battery limits; Android 13+ needs the POST_NOTIFICATIONS runtime permission. The app will detect and explain these states instead of silently working around them.

---
(Sections below were written before D1–D6 and remain the option analysis. Where they conflict, §0 wins.)


## 1. Principle
Keep upstream `src/hachi` untouched (git subtree/submodule at a pinned commit). All Android code lives beside it as adapters that plug into upstream's existing interfaces (`ToolRegistry`, `PermissionGate`, secret store, memory backends, provider registry). Patches to upstream are minimized, kept as a reviewable patch series, and ideally sent upstream.

## 2. Runtime options for the Python engine  (OPEN — spike required)
| Option | How | Pros | Cons / unknowns |
|---|---|---|---|
| A. **Embedded CPython (Chaquopy or similar)** inside the APK | Kotlin app hosts Python, runs gateway on loopback | Self-contained, installable APK, Keystore access via Java bridge | Native wheels (pydantic-core, cryptography, numpy, tokenizers, Pillow) must exist for the chosen Python/ABI; onnxruntime/sqlite-vec doubtful; licensing/cost of tooling to check |
| B. **Termux-hosted** | App talks to Hachi running in Termux (RUN_COMMAND intent / local HTTP) | Real Linux userland, pip/pkg, shell tools work naturally | Not standalone (requires Termux install); Termux from F-Droid only; RUN_COMMAND needs user opt-in permission |
| C. **Hybrid** | A for engine + optional B for shell/Node/Chromium tools | Best parity story | Most complex |
Recommendation to test first: **C**, with an explicit spike that tries `pip install` of every dependency in §5 of UPSTREAM-AUDIT on a physical ARM64 device under both A and B. No option is chosen until that spike produces results.

## 3. Process & IPC
Kotlin app ⇄ Hachi **gateway on 127.0.0.1** (FastAPI/SSE already exists upstream) with a per-install random bearer token (upstream already refuses unauthenticated non-loopback). Foreground Service owns the engine process lifecycle (start, health probe via upstream readiness endpoint, restart with backoff, diagnostics export). This reuses upstream's API instead of inventing a new protocol.

## 4. Adapters (each registered through upstream interfaces)
| Desktop capability | Android adapter | Notes |
|---|---|---|
| keyring secret store | Android Keystore-wrapped store implementing upstream secret-store interface | key never leaves app |
| files tools | SAF (`ContentResolver`) scoped grants, mapped to PermissionGate path scopes | no blanket storage access |
| terminal/shell | Termux RUN_COMMAND adapter, or app-private shell | tiered approval; timeouts |
| notifications | `NotificationManager` + POST_NOTIFICATIONS | |
| scheduler | WorkManager triggers into engine job queue | Doze/standby limits apply; document, don't circumvent |
| browser | OPEN: WebView/CDP vs Termux Chromium | playwright unlikely to work as-is |
| voice | Android STT/TTS or upstream HTTP providers | RECORD_AUDIO runtime permission |
| OAuth redirect | custom-tab + app link | |
| web UI | WebView on loopback of built `frontend/`, plus native screens | |

## 5. Model provider (Google Gemini default)
Do not hardcode. Pinned upstream implementation and Google documentation checked 2026-12-07 (**live key validation on the Android device is still pending**):
- DeepSeek's official docs describe `GET https://api.deepseek.com/models` as the authoritative list; examples there show ids such as `deepseek-v4-pro` and a flash id (an official example uses `deepseek-flash`, third-party sources show `deepseek-v4-flash`) — **sources disagree**.
- "V4.1 Flash" appears on third-party hosts (e.g. `DeepSeek-V4.1-Flash` on inference aggregators and Google Model Garden) but I did **not** find it on DeepSeek's own list. Whether a first-party "V4.1 Flash" id exists is unconfirmed.
- The pinned upstream supports `kind="gemini"`, uses `https://generativelanguage.googleapis.com/v1beta/openai/`, and resolves `GEMINI_API_KEY`. The Android launcher selects `gemini-3.8-flash` and migrates the retired `gemini-2.0-flash` / `gemini-2.0-flash-lite` IDs on startup. Model availability should be rechecked against Google's live catalogue; real-device chat validation is still pending.
- Android stores `GEMINI_API_KEY` as the `hachi` keyring entry through the authenticated loopback bridge. The Termux launcher reads it from the Android-backed keyring and converts a fresh Anthropic default config to Gemini without writing the raw key to Termux storage.
- Verify a real `/models` probe, chat, streaming and tool calls on-device before marking Gemini verified.

## 6. Security on Android
Reuse upstream PermissionGate tiers; add Android permission mapping; user approval UI for sensitive tiers; audit log viewer; no accessibility-service-based device control and no hidden background actions. Skill install keeps upstream archive-safety and lint checks. Be explicit in docs that the python sandbox tool is process isolation only (upstream's own warning).

## 7. Naming / legal
Upstream TRADEMARK.md: naming a product "Hachi" requires written permission; unofficial forks must be clearly marked and use different package/command names. Proposed: repo `Hachi-For-Android` is fine as a repo; app/package name should be distinct and carry an "unofficial port" label (e.g. `…hachi.android` → decide), keep LICENSE/NOTICE, add a port NOTICE, and consider emailing legal@opengigantic.com before any public release.

## 8. Storage
Primary: SQLite in app-private storage. Vector: sqlite-vec if loadable, else `fts5_only` (upstream-supported fallback, must be labeled as reduced parity in FEATURE-PARITY). Embeddings: ONNX runtime only if a working Android build is proven. Never silently fall to `in_memory`.
