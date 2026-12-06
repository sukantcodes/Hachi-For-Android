# Hachi-For-Android

Unofficial Android port of [Hachi](https://github.com/OpenGigantic/hachi) (OpenGigantic), an agent engine whose skills are ObjectGraph (`.og`) files.
Not affiliated with or endorsed by Open Gigantic.

## Status: Stage 1 complete, Stage 2 (device spike) pending. **Nothing is verified on Android yet.**

| Stage | State |
|---|---|
| 1 Upstream audit | done, see `docs/UPSTREAM-AUDIT.md` |
| 2 Runtime foundation | needs `scripts/android-spike.sh` run on a real device |
| 3–7 | not started |

Honest limits: no Android app code exists yet, no APK, and no feature is marked VERIFIED ON ANDROID. See `FEATURE-PARITY.md`.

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
