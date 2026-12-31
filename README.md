# enjaz-care-testers — automated UI testers for «إنجاز» (Enjaz Care)

A copy of [mobile-agent-testers](https://github.com/pierridotite/mobile-agent-testers)
set up to test the Android app «إنجاز» (Enjaz Care) — a pharmacy-counter app that
builds a patient's account statement of drugs and medical supplies in Arabic and
prints it on A4 landscape.

## What is in this repo

- `app/` — the Android app source under test: **Enjaz Care 2.0.65
  (versionCode 160)**. It is the same app, built for testing only:
  - **debug signing only**; no release key, no keystore, no password is here;
  - **every price in the item catalogue (432) is replaced with a made-up value**
    (1.25 to 50.00 EGP), so the real price list is not in this repository;
  - **screen capture is allowed in this build** (`FLAG_SECURE` not set), so the
    testers' screenshots are not black. The real app keeps capture blocked by
    default, with the in-app «تصوير وتسجيل الشاشة» switch in «الأمان»;
  - no patient data and no user data. The app keeps its normal client
    configuration for its own Firebase projects, because the server screens are
    part of what is tested; the testers are told never to upload or publish.
- everything else — the testers themselves, from the template above (MIT licence).

## How a run works

`Actions → Agent testers → Run workflow` with:

- `app_dir`: `app`
- `app_id`: `eg.enjaz.next`
- `android_build`: `bash build-ci.sh`
- `apk_path`: `out/app-debug.apk`
- `android_personas`: the personas to run (see `personas.json`)
- `ios_personas`: `none`
- `brief`: `briefs/enjaz-care.md`
- `model`: the model the testers run on (a key goes in the `GEMINI_API_KEY`
  secret for Gemini, `ANTHROPIC_API_KEY` or `CLAUDE_CODE_OAUTH_TOKEN` for Claude)

`app/build-ci.sh` builds the APK on the runner with the Android SDK's own
`aapt2`, `d8`, `zipalign` and `apksigner` (this app has no Gradle build).

Results (reports, screenshots, traces) are encrypted with `results_public.pem`
before upload. Decrypt them with the private key held outside this repository:

```bash
bash scripts/collect.sh <run id> /path/to/results_private.pem
```

## Licence

The testers are MIT licensed, see `LICENSE`. The app in `app/` is not part of
that licence.

## Two changes made only in this test copy of the app

1. **Every price is a made-up number** (2.5 to 286.0), so the real price list
   is not in this public repository.
2. **Screenshots are allowed** (`FLAG_SECURE` is off in `MainActivity.onCreate`):
   the app blocks screenshots by default, and the testers see the phone's screen
   only through screenshots. Nothing else about the app is changed.
