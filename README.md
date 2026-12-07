# Hachi-For-Android

Unofficial Android port of [Hachi](https://github.com/OpenGigantic/hachi) (OpenGigantic), an agent engine whose skills are ObjectGraph (`.og`) files. Not affiliated with or endorsed by Open Gigantic.

## Current status

**Initial upstream audit and Termux runtime spike are complete. Native Android gateway/chat integration is in progress. The APK has not yet been installed and verified on a physical device.**

| Area | Status |
|---|---|
| Upstream source inventory and desktop baseline | Initial audit complete; final tool/route/security inventory remains |
| Termux Python runtime | Verified on Oppo K10, Android 13 |
| Vector-memory native dependencies | SQLite-vec, ONNX Runtime and tokenizers import/tested on Oppo K10; real embedding generation still pending |
| Python launcher, gateway and app-secret bridge protocol | Engine side smoke-tested on device with a fake bridge |
| Kotlin Android app and encrypted secret vault | Implemented and CI-tested; real APK/Keystore/Termux launch verification pending |
| Native chat client | Initial authenticated session/message/history integration; Google AI Studio Gemini key setup uses Android Keystore-backed storage; launcher now selects `gemini-3.8-flash` and migrates retired 2.0 model IDs; physical-device Gemini chat verification pending |
| Full Hachi agent feature port | Not started |

See [FEATURE-PARITY.md](FEATURE-PARITY.md) for per-feature status and [docs/PORTING-ROADMAP.md](docs/PORTING-ROADMAP.md) for stage exit criteria.

## Architecture

Upstream Hachi remains untouched in `upstream/hachi` as a git submodule pinned in `UPSTREAM-PIN`. The Python agent engine runs in Termux. The native Kotlin Android app controls its lifecycle, owns the encrypted secret vault and communicates with the gateway over loopback. Android-specific integrations are implemented as adapters around upstream interfaces.

Architecture decisions and security notes: [docs/ANDROID-ARCHITECTURE.md](docs/ANDROID-ARCHITECTURE.md).

## Device spike

Install Termux from F-Droid or the official GitHub releases, clone with submodules, then run:

```bash
pkg install -y git
git clone --recurse-submodules https://github.com/sukantcodes/Hachi-For-Android
cd Hachi-For-Android
bash scripts/android-spike.sh "$PWD/upstream/hachi"
```

The report is written to `~/spike-report.json` and is designed not to contain secrets.

## Repository layout

- `upstream/hachi` — pinned original Hachi source
- `port/` — Python Android adapters and tests
- `android/` — native Kotlin application
- `contract/` — shared Kotlin/Python bridge contract
- `scripts/` — Termux installer, smoke tests and verification scripts
- `docs/` — audit, architecture and roadmap
- `FEATURE-PARITY.md` — implementation and verification tracker

## Licensing and naming

This is an unofficial community/personal port. Preserve upstream LICENSE, NOTICE and applicable attribution. The repository name does not imply endorsement by Open Gigantic. Review upstream trademark requirements before publishing an app under the Hachi name.
