# Muse Quest

An unofficial Horizon OS panel app for Meta Quest that brings Muse
(muse.ai) into the headset as a floating panel with a cleaner UI,
live captions, and offline wake-word access.

> **Unofficial project.** Muse Quest is not affiliated with, endorsed
> by, or supported by Meta or the Muse team. It loads muse.ai in a
> WebView, so it is your real Muse account, memory, and conversation —
> not a separate assistant.

## Meta Quest Muse client

Looking for a Meta Quest Muse client? Muse Quest is a sideloaded
Android APK for Quest 3 / Quest 3S on Horizon OS: a floating panel
for muse.ai with an offline "Hey, <name>" wake word, live captions,
voice calls, and a compact popup you can summon without taking the
headset off. It is not an official Muse app — there isn't one for
Quest — it's a community client that wraps your own Muse session.

## Credit / origin

Muse Quest was originally based on **Musse Quest** by **Z**
([@z1-Ezz](https://github.com/z1-Ezz),
https://github.com/z1-Ezz/musse-quest), an open-source Horizon OS panel
app. The WebView wrapper, offline Vosk wake-word integration, camera
path, and background wake service lineage come from that project; the
shell/UI, caption reader, call-state handling, settings, and
self-update channel were rebuilt for Muse Quest. The upstream MIT
license is kept in [LICENSE](LICENSE) (© 2026 Z).

## What it does

- Loads muse.ai inside a resizable 2D panel on Horizon OS
  (default 420×640dp, minimum 320×500dp, portrait or landscape).
- Dark liquid-glass UI on a plain black background: presence card,
  caption pill in the compact popup, large labelled controls, small
  Wake button up top. The expanded chat view's bottom caption dock
  is hidden by default; Settings → **Captions in chat view** turns
  it on (the master Captions toggle still overrides both surfaces).
- Your Muse's name: first launch asks "What's your Muse's name?"
  (type any name, or skip to use "Muse"; edit later in
  Settings → **Muse name**). The name is used on the Call button,
  caption speaker label, and status text.
- Offline wake word ("Hey, <name>", with "Hey, Muse" as a fallback;
  other assistants' wake phrases like "Hey Meta" are recognized as
  decoys and ignored, so they don't trigger this app)
  using [Vosk](https://alphacephei.com/vosk/)
  to start a voice call, including from the minimized panel via a
  background microphone service. It cannot pop over immersive apps
  like "Hey Meta" — Horizon OS does not allow that for sideloaded
  panel apps.
- Live captions pulled from the muse.ai page into the compact popup
  while the panel/WebView stays alive. Captions are best-effort DOM
  extraction: if muse.ai does not expose spoken call text in the
  page, the app cannot invent it, and a closed/killed app has no
  caption source.
- No app-generated call-start beep; muse.ai's own call noise plays.
- **Hang-up watchdog:** if a hang-up (tap, phrase, or remote) has not
  actually ended the web call within 5 seconds, the app force-ends it
  locally (end-call control, peer connections closed, mic tracks
  stopped), resets to idle, and resumes wake listening. It never
  triggers during a normal or muted call.
- Header tools up top in both views: **Auto-send** dictation toggle
  (on/off, sends after 2 seconds), **CC**, **Settings**. (No Browser button — it confused people; opening in the Quest browser is still in Settings and on the load-error screen.)
- **Mute** button right of the Call/Hang up button in both views (~1/8 width, red when muted): mutes
  your mic during a call without hanging up (red **Unmute** +
  "Muted" presence state while muted; resets on hangup).
- **Wake listening on launch** (Settings, on by default) and a quiet
  update check on launch that only speaks up if an update exists.
- Three editable **quick prompt** buttons (Settings → Edit quick
  prompts) in compact and expanded views; one tap sends the prompt
  into chat (not during a call). Blank hides a button. The
  **Quick prompts** toggle (Settings) is off by default.
- **Wake pronunciation** (Settings): how the name sounds for the
  wake phrase, separate from the display name; blank uses the name.
- Tap the caption pill/dock for **recent captions** (this session).
- **Accent color** picker (Settings): blue, purple, green, orange,
  or pink glass tint.
- **Appearance: Light or Dark** (Settings). First-time setup asks
  after the name step, with preview cards; existing installs keep
  Dark until changed. Light is pale liquid glass with dark text,
  accent tint preserved.
- **Caption text size** (Settings: Small/Medium/Large),
  **Battery + clock** in the header (Settings toggle, on by
  default), **Test wake word** (Settings: shows the heard phrase,
  no call started), auto-reconnect if muse.ai drops (never reloads
  mid-call), and remembered compact/expanded mode + panel size
  (Horizon OS owns panel geometry and may override the size).
- "What am I seeing?" camera mode using the Horizon OS Passthrough
  Camera API (Quest 3/3S), with a MediaProjection fallback.

## Updates: stable and beta channels

Settings contains **Check for updates** and a **Beta channel** toggle.

- **Stable channel** (toggle off): checks GitHub Releases
  `/releases/latest`, which is the most recent non-prerelease release.
- **Beta channel** (toggle on): checks the releases list, which
  includes prereleases, and offers the newest applicable build.

**Activating beta:** the beta channel is **off by default** —
including after the first stable release, and on beta builds too —
and it is not offered during onboarding. To get beta prereleases
ahead of stable, enable **Beta channel** yourself in Settings.
An explicit choice is kept on upgrade.
Toggling never downloads anything by itself. When an update is
offered, the app downloads only after you tap Update, verifies the
package name, a newer versionCode, the release size/SHA-256 digest
when GitHub provides them, and an exact signing-certificate match,
then hands the APK to the Android installer for your confirmation.
A sideloaded app cannot silently self-install, and switching from
Beta back to Stable never downgrades.

Release convention: stable releases are normal GitHub Releases;
beta releases are marked **prerelease**. Every release bumps
versionCode monotonically and is signed with the same key.

First launch runs a short glass onboarding (Muse name, Light/Dark, default settings); Settings is an in-app glass panel. Quick prompts are a Settings-only option, off by default.

Version naming: current stable is **Muse Quest 1.0**
(`1.0`, tag `v1.0`), promoted from 1.0 Beta 17. Earlier betas were named
`5.0-betaN`; the updater treats a legacy `5.0-betaN` tag as the same
build as `1.0-betaN`, so old prereleases never outrank 1.0 builds.
Note builds before this rename do not know that mapping, so anyone
still on a `5.0-betaN` build should sideload Muse Quest 1.0
once manually; after that, in-app updates work as usual.

### Stable release

The stable channel is the recommended download for most people:
grab the newest non-prerelease APK from
[Releases](https://github.com/mickeygz1313-art/muse-quest/releases),
sideload it (developer mode required), sign into muse.ai, and set
your Muse's name on first launch. Leave the **Beta channel** toggle
off to stay on stable builds; turn it on only if you want prerelease
betas (which may have rough edges) as soon as they are posted.

## How to install Muse on Meta Quest

1. Enable developer mode on your Quest (Meta Horizon phone app →
   headset settings), if you haven't already.
2. Download the newest stable `Muse-Quest-*.apk` from
   [Releases](https://github.com/mickeygz1313-art/muse-quest/releases).
3. Sideload it with SideQuest, or `adb install Muse-Quest-1.0.apk`.
4. Open **Muse Quest** in the headset (it lives under Unknown
   Sources / your app library), sign into muse.ai, and set your
   Muse's name on first launch.

Developer mode and sideloading are required (e.g. SideQuest or
`adb install`). Note: Muse Quest uses package
`io.github.mickeygz1313.musequest`. Builds before the rename used a
different package, so the first Muse Quest install is a fresh app —
sign into muse.ai again; the old app stays until you uninstall it,
and the in-app updater cannot migrate across package names.

## Build

No Gradle required. The build script downloads a minimal toolchain
(JDK 17, Android platform 34, build-tools 34) plus Vosk/JNA
dependencies, compiles with `aapt2` + `javac` + `d8`, and signs
the APK:

```bash
./build.sh
```

The signing key is generated locally on first build under `signing/`
and is never committed (see `.gitignore`). Keep it safe: updates
must be signed with the same key as the installed build. The bundled
Vosk voice model zip is likewise not committed; verify its
redistribution terms or fetch it at build/first run for public builds.

## Privacy

The app talks to muse.ai only (plus GitHub's API when you check for
updates). Camera clips are captured only when you explicitly ask
("what am I seeing?") or tap the camera button, and are sent to your
own Muse session. No analytics, no third-party trackers.

## Issues, feedback, and feature requests

Email [sudsy@muse.ai](mailto:sudsy@muse.ai) for any of these:

- **Issues:** if something goes wrong with a beta or stable
  release, use the subject line **Muse Quest issues**. Include
  the app version (shown at the top of the app, e.g. Muse
  Quest 1.0) and what happened.
- **Feedback:** general feedback is welcome too — use the
  subject line **Muse Quest feedback**.
- **Feature requests:** want a new feature? Use the subject
  line **Muse Quest feature request** and describe what you'd
  like it to do.

Support is best-effort and that inbox is not monitored promptly,
so a reply may take a while.

## License

[MIT](LICENSE) © 2026 Z (upstream Musse Quest; see Credit above).

Third-party components keep their own licenses: Vosk and JNA are
Apache-2.0 and are downloaded at build time, not vendored here.
