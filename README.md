# Hachi-For-Android

Unofficial Android port of [Hachi](https://github.com/OpenGigantic/hachi) (OpenGigantic), an agent engine whose skills are ObjectGraph (`.og`) files.
Not affiliated with or endorsed by Open Gigantic.

## Status: Stage 1 complete; Stage 2 code written and CI-tested; **engine side verified on one device; the app side is not.**

| Stage | State |
|---|---|
| 1 Upstream audit | done, see `docs/UPSTREAM-AUDIT.md` |
| 2 Runtime foundation | engine adapters + Kotlin app skeleton built and tested off-device (CI); device spike results and Termux install script pending |
| 3–7 | not started |

Device-verified so far (Oppo K10, Android 13): Termux install of the core engine, vector-memory stack, and gateway start/auth/self-shutdown through a fake bridge. Not yet verified: the APK itself (never installed), Keystore storage, real agent chat. See `FEATURE-PARITY.md`.

On-device scripts: `termux-install.sh`, `termux_verify.py`, `termux-smoke.sh`, `termux-upstream-tests.sh`. See `FEATURE-PARITY.md`.

## Design in one paragraph
Upstream lives untouched in `upstream/hachi` (git submodule, pinned in `UPSTREAM-PIN`). The engine runs in Termux; a native Kotlin app (in `android/`) is the UI/controller and holds secrets in Android Keystore. Details and decisions: `docs/ANDROID-ARCHITECTURE.md`.

## Try the device spike (Termux from F-Droid/GitHub)
```bash
pkg install -y git && git clone --recurse-submodules https://github.com/sukantcodes/Hachi-For-Android
bash Hachi-For-Android/scripts/android-spike.sh Hachi-For-Android/upstream/hachi
```
It writes `~/spike-report.json`; share that file (it contains no secrets).

## Layout
`upstream/hachi` pinned upstream · `docs/` audit, architecture, roadmap · `FEATURE-PARITY.md` · `scripts/` · `android/` (app, to come) · `.github/workflows/`
