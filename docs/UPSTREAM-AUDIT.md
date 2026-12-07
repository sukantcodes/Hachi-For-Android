# UPSTREAM-AUDIT.md

Audited: https://github.com/OpenGigantic/hachi
Commit: `6a15255f01b2c6c5ad9d96db392570c2ad04f1d8` (2026-12-07), 374 commits
License: Apache-2.0 (+ NOTICE; `.og` spec and paper are CC BY 4.0). Status: upstream calls itself **pre-release** (v0.1.0).

## 1. Scale
| Item | Count |
|---|---|
| Python files under `src/hachi` | 263 (~88k lines) |
| Test files | 358 (`tests/` + `tests/unit` + `tests/integration`) |
| Bundled `.og` skills | 35 (+ 5 packs: crm, finance, inbox-sentinel, meeting-copilot, research) |
| Frontend | React 18 + Zustand + Vite 6 + TypeScript + Vitest (Node 22) |
| CI | `.github/workflows/{ci,pr,release}.yml` |

## 2. Module inventory (`src/hachi`)
| Module | Contents |
|---|---|
| `core/` (132 py) | agent loop, config, devices (browser/notifier/voice), eval, events, llm, mcp, memory, obs, providers, runtime, security, sessions, skills, storage |
| `core/security/` | permissions/PermissionGate, approvals, archive safety, credential vault, memory guard, net guard (SSRF), rate limit, sandbox, secret scanner/store, untrusted-content handling |
| `core/memory/` | backends, conversation, embeddings, episodes, gardener, **graph**, graph recall, importer, index, vectors, redaction, snapshot, writer, backup |
| `core/providers/` | anthropic, openai-compatible, registry, search (Tavily), speech |
| `tools/` (20 py) | browser, config, delegation, files, google, keyword/memory, messaging, notifications, og, os (terminal/shell/file), presentation, sandbox (python), schedule, search, vision, voice, workflow, MCP, REST |
| `og_engine/` | ObjectGraph parser, engine, serializer, linter, skill_md, graph_viz |
| `gateway/` | FastAPI app, SSE, control plane, orchestrator, provider admin, voice endpoints, slash commands, routing store |
| `channels/` | Telegram, Discord, Slack, WhatsApp, router/runner |
| `integrations/` | Google (Gmail/Docs/...), Notion, Slack, OAuth, REST adapter |
| `jobs/` | durable job queue, scheduler |
| `tui/` (30 py) | Textual "cockpit" terminal UI |
| `cli/` | Typer CLI, setup wizard, skill/memory/session/gateway/pack commands |
| `sdk/`, `client/` | SDK v0, gateway client |

## 3. Findings that contradict the porting brief
1. **ChromaDB no longer exists upstream.** ADR-0010 (accepted 2026-12-06) removed it. Memory is SQLite (`memory.backend` = `sqlite` | `fts5_only` | `in_memory`) using **sqlite-vec** + **all-MiniLM-L6-v2 on ONNX Runtime**; `.og` memory files are the source of truth. Porting target is therefore sqlite-vec/ONNX, not Chroma. (The settings `memory.graph`, `core_memory_max_entries`, `decay_half_life_days` were removed with the vault; a graph module `_graph.py` / `_graph_recall.py` remains and needs separate verification.)
2. **Hachi is pre-release**: CLI and `.og` format may change between minor versions, so upstream tracking must be designed in from day one.
3. **The model registry has no DeepSeek entries** (anthropic/openai/google/xai observed); DeepSeek is supported only as an OpenAI-compatible preset (`provider_admin.py` default `deepseek-chat`). The brief's "primary model" needs a registry entry or a custom-provider config.
4. **Sandbox tool is explicitly not a real sandbox** (process isolation only; gated by `HACHI_SANDBOX_PRODUCTION=1`). On Android this must not be presented as stronger than it is.
5. **TRADEMARK.md**: using "Hachi" as the *name of your product* needs written permission from Open Gigantic; a clearly unofficial fork may keep the name ("Hachi (my personal fork)"), and published packages must use a different package/command name than `hachi-og`. See ANDROID-ARCHITECTURE.md §7.

## 4. Baseline test run (desktop Linux x86-64, Python 3.12.3, uv-resolved deps, no API keys)
`pytest -n 4`: **4636 passed, 37 failed, 35 skipped** in 146 s.
All sampled failures (voice, skill-pack URL install, scheduler webhook, provider-admin net guard, messaging dedup) fail with `DNS resolution failed` from the upstream SSRF guard because the audit sandbox has no general DNS. **Confirmed 2026-12-07:** the `upstream-baseline` GitHub Actions job (ubuntu-latest, network available) ran the full suite on the pinned commit and exited successfully, so the 37 failures were my sandbox's lack of DNS, not upstream defects. This is the *desktop* baseline only; nothing here is evidence about Android.

## 5. Android-risk assessment of runtime dependencies  (ALL UNVERIFIED — no Android device or Termux available in this audit)
| Dependency | Used for | Risk | Note |
|---|---|---|---|
| pydantic-core, cryptography, Pillow, numpy, tokenizers | core | Medium | Native/Rust wheels; need Android/Termux builds. Check Termux packages / Chaquopy wheel index per version. |
| onnxruntime | embeddings (`_embeddings.py`) | **High** | No assumed Android wheel; upstream already degrades to keyword search without it. Alternatives: ORT Mobile via Kotlin, or keep fts5_only. |
| sqlite-vec | vectors (`_vectors.py`) | **High** | Needs loadable-extension support in the SQLite build; Android system SQLite typically disallows it. |
| keyring | secret store | **High** | No Android backend. Replace with Keystore-backed adapter behind same interface. |
| uvicorn[standard] (uvloop, httptools) | gateway | Medium | Fall back to pure-Python asyncio/h11. |
| playwright | browser tools | **High** | No Android Chromium driver. Options: Android WebView/CDP, or Termux Chromium. Needs spike. |
| textual / rich / typer | TUI/CLI | Low | Pure Python; TUI not needed in the app but keep for Termux mode. |
| fcntl/subprocess/pty use | os/sandbox tools, jobs | Medium | 38 modules reference platform/subprocess primitives; each needs review. |

## 5b. Inventory completed (2026-12-07)
**REST API:** `openapi/hachi-openapi.json` v1.0.0 declares 88 paths / 101 operations: config 22, runtime 17, sessions 11, integrations 7, system 7, authoring 6, voice 4, memory 4, runs 4, files 4, skills 3, spend 2, setup 2, openai 2, approvals 2, interactions 2, channels 1, og 1.
**Statically declared tools: 60** (parsed from tool schemas), by module:
- browser: browse_web, browser_act, browser_screenshot
- config: add_mcp_server, remove_mcp_server, list_mcp_servers, get_agent_config, set_agent_config
- delegation: delegate_task, delegate_parallel_tasks, list_roles
- files: attach_file, list_attachments, read_attachment
- memory/session: core_save_memory, core_search_memory, core_delete_memory, core_save/search/delete_user_profile (+structured), core_search_sessions
- messaging: send_discord/slack/telegram/whatsapp_message
- notifications: notify_user, buffer_notification, flush_notification_digest, send_email_digest
- og/skills: list_skills, search_skills, peek_skill, load_skill, save_skill, skill_changelog, skill_dependencies, skill_traverse_hints, check_skill_assertions, use_tools
- os: read_file, write_file, rollback_changes, run_terminal_command, run_shell_script
- presentation: generate_presentation · sandbox: python_sandbox · schedule: create/list/delete_schedule · search: web_search, extract_url · vision: view_image · voice: transcribe_audio, speak_text, play_audio, get_audio_info, transcribe_and_summarize · workflow: core_suspend_workflow
- Registered dynamically at boot (not counted above): Google, Notion/Slack integration tools, REST-adapter tools, and tools from MCP servers. These need a boot-time enumeration on a live instance.

## 6. Still open in this audit
- Permission tier per tool (names are listed; tiers are not yet extracted).
- Boot-time enumeration of dynamic tools.
- Run the 35 `.og` skills / `qa/` suite and `frontend` tests.
- Read ADRs 0001–0009, `docs/architecture/README.md`, `core/AGENTS.md`.

## 7. Device spike #1 (2026-12-07, Oppo K10 CPH2373, aarch64, Android 13/SDK 33, Termux Python 3.14.10, Rust 1.100.1, 5.6 GB RAM)
Real results (from `spike-report.json`):
- **pip OK:** starlette, python-multipart, uvicorn, httpx, platformdirs, tomlkit, rich, textual, tzdata, numpy, cryptography 51.0.1, Pillow, keyring, playwright (pip install only, not run). `fts5` OK. `hachi` imports (editable, no deps).
- **pip FAIL:** pydantic, fastapi, anthropic, typer, tokenizers, onnxruntime, sqlite-vec. Rust builds failed with maturin: *"Failed to determine Android API level. Please set ANDROID_API_LEVEL"* (an environment variable, not a real incompatibility). The cause of the `typer` failure is not yet identified.
- **Not Rust-related:** sqlite-vec, onnxruntime and tokenizers belong to upstream's optional `memory` extra (core deps are: pydantic, fastapi, starlette, python-multipart, uvicorn[standard], anthropic, httpx, platformdirs, keyring, cryptography, tomlkit, typer, rich, textual, Pillow, tzdata).
- **Package sources found (from the termux-packages and TUR repos on GitHub, not yet installed on device):** Termux `onnxruntime` (recipe builds Python bindings), TUR `python-tokenizers` 0.23.3. No prebuilt pydantic-core. sqlite-vec publishes an official `loadable-android-aarch64` binary (v0.1.9, verified here as AArch64 ELF linking bionic libc/libm/libdl).
- Phone RAM was ~4 GB used / 112 MB free during the spike; Rust builds use `CARGO_BUILD_JOBS=2` and LTO off in the installer.
