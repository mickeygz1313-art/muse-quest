# Contributing

Thanks for your interest in Muse Quest, an unofficial Horizon OS
panel app for muse.ai (see the README for credit/origin — it was
originally based on Musse Quest by Z, MIT licensed).

- Open an issue before large changes so we can agree on direction.
  Issues, feedback, and feature requests can also go to
  sudsy@muse.ai (see the README).
- Keep the UI clean dark liquid glass, with large labelled
  controls that work in both expanded and compact views.
- Never commit signing keys, keystore passwords, API keys, APKs,
  or personal data. `signing/`, `toolchain/`, and `build/` are
  git-ignored for a reason.
- Build with `./build.sh` (no Gradle; it downloads a minimal
  JDK 17 / Android platform 34 / build-tools 34 toolchain plus
  Vosk/JNA, and signs with a locally generated key under
  `signing/` — updates must use the same key as the installed
  build). The bundled Vosk voice model zip is not committed.
- Test on a real Quest 3/3S when possible and say in the pull
  request what you verified in-headset versus only in code.
- Bump `versionCode` monotonically for every release; beta
  releases are GitHub prereleases and the beta channel is
  Settings-only, off by default.
