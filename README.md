# Muse Quest

An unofficial Horizon OS panel app for Meta Quest that brings Muse
(muse.ai) into the headset as a floating panel with a cleaner UI,
offline wake-word access.

> **Unofficial project.** Muse Quest is not affiliated with, endorsed
> by, or supported by Meta or the Muse team. It loads muse.ai in a
> WebView, so it is your real Muse account, memory, and conversation —
> not a separate assistant.

## Meta Quest Muse client

Looking for a Meta Quest Muse client? Muse Quest is a sideloaded
Android APK for Quest 3 / Quest 3S on Horizon OS: a floating panel
for muse.ai with an offline "Hey, <name>" wake word,
voice calls, and a compact popup you can summon without taking the
headset off. It is not an official Muse app — there isn't one for
Quest — it's a community client that wraps your own Muse session.

## Credit / origin

Muse Quest was originally based on **Musse Quest** by **Z**
([@z1-Ezz](https://github.com/z1-Ezz),
https://github.com/z1-Ezz/musse-quest), an open-source Horizon OS panel
app. The WebView wrapper, offline Vosk wake-word integration, camera
path, and background wake service lineage come from that project; the
shell/UI, call-state handling, settings, and
self-update channel were rebuilt for Muse Quest. The upstream MIT
license is kept in [LICENSE](LICENSE) (© 2026 Z).

## What it does

- Loads muse.ai inside a resizable 2D panel on Horizon OS
  (landscape by default, 800×620dp; minimum 320×500dp).
- Dark liquid-glass UI on a plain black background: presence card,
  large labelled controls, small Wake button up top, and a header
  pill combining the app name/version with a bigger clock + battery.
- Your Muse's name: first launch asks "What's your Muse's name?"
  (type any name, or skip to use "Muse"; edit later in
  Settings → **Muse name**). The name is used on the Call button,
  status text, and the wake phrase.
- Offline wake word ("Hey, <name>", with "Hey, Muse" as a fallback;
  other assistants' wake phrases like "Hey Meta" are recognized as
  decoys and ignored, so they don't trigger this app)
  using [Vosk](https://alphacephei.com/vosk/)
  to start a voice call, including from the minimized panel via a
  background microphone service. It cannot pop over immersive apps
  like "Hey Meta" — Horizon OS does not allow that for sideloaded
  panel apps.
- No app-generated call-start beep; muse.ai's own call noise plays.
- **Hang-up watchdog:** if a hang-up (tap, phrase, or remote) has not
  actually ended the web call within 5 seconds, the app force-ends it
  locally (end-call control, peer connections closed, mic tracks
  stopped), resets to idle, and resumes wake listening. It never
  triggers during a normal or muted call.
- Header tools up top in both views: **Auto-send** dictation toggle
  (on/off, sends after 2 seconds) and **Settings**. (No Browser button — it confused people; opening in the Quest browser is still in Settings and on the load-error screen.)
- **Mute** button right of the Call/Hang up button in both views (~1/8 width, red when muted): mutes
  your mic during a call without hanging up (red **Unmute** +
  "Muted" presence state while muted; resets on hangup).
- **1.2 Beta 7** (prerelease): Mute fix — muting from the app
  could also mute your Muse's voice; mute now touches only
  your microphone. Panel size presets removed (they fought
  Horizon OS for the panel size). Midnight/noon scheduled
  update checks removed; manual Check for updates and the
  quiet launch check stay. versionCode: 59
- **1.2 Beta 6** (prerelease): Restored a couple of things
  removed in Beta 4 now that the in-call freeze is fixed,
  including panel size presets and a hidden extra for anyone
  who names their Muse just right; the wake-phrase
  sensitivity slider stays removed. Call timer no longer
  sticks after returning to the panel mid-call and ticks
  smoothly each second. Settings reorganized into
  expandable categories with Back; onboarding includes
  background listening and wake-phrase-opens. versionCode: 58
- **1.2 Beta 5** (prerelease): In-call freeze follow-up. The
  Beta 4 timer fix was in the published APK but the panel still
  froze ~17 s into calls, so Beta 5 cuts the remaining in-call
  main-thread load: the 2 s call-state poll JS no longer forces
  page layout on every button/node (label match first, ended-text
  scan only when no in-call signal), poll chains are
  generation-guarded so a stale in-flight callback can't stack a
  second chain, the call timer touches only the visible pill,
  identical status refreshes are no-ops, and the avatar redraw
  is capped at ~12 fps instead of every vsync. versionCode: 57
- **1.2 Beta 4** (prerelease): Removed the wake-phrase
  sensitivity slider, panel size presets, and a hidden extra
  (crash/unresponsiveness suspects; the slider
  also didn't change anything in testing). Wake recognition is
  back to exact pre-1.2 behavior. Wake-phrase-opens setting and
  call timer + mute indicator stay. Added quiet scheduled
  Fixed the call timer handler doubling its runnables every
  second (panel froze ~16 s into a call); call-state poll is
  now every 2 s. Added quiet scheduled
  update checks at midnight and noon local time (while the app
  process is alive, with catch-up on resume). versionCode: 56
- **1.2 Beta 3** (prerelease): Same as 1.2 Beta 2, with a
  higher versionCode so the beta channel offers it again
  (1.1.2 stable had a higher code than Beta 2 and hid it).
  versionCode: 55
- **1.2 Beta 2** (prerelease): New hand-drawn app logo, plus
  everything from 1.2 Beta 1. versionCode: 53
- **1.2 Beta 1** (prerelease): **Wake phrase opens** setting
  (Panel only, default, or Straight into call), wake-phrase
  sensitivity slider, call timer + mute indicator in the header
  pill, and panel size presets (Small/Medium/Large).
  versionCode: 52
- **1.1.2 (stable)**: New hand-drawn app logo; otherwise the
  same as 1.1.1. versionCode: 54
- **1.0.1 (stable)**: Fixes in-app updates (visible update sheets
  and the installer fix), plus everything from the 1.1 betas: new
  logo, whole-view Screenshot (including during a call),
  Background listening toggle, Settings scroll position, and
  pop-ups that fit their text. 1.0 users: install 1.0.1 manually
  once, because the 1.0 updater is broken; after that in-app
  updates work. versionCode: 41
- **1.1.1 (stable)**: Button text sized right in both
  expanded and compact views — Call/Hang up, Mute, Dictate,
  Compact/Chat, Camera, and Screenshot labels are a touch
  bigger than 1.1 without shouting (Beta 1 overshot, Beta 2
  nailed it). versionCode: 51
- **1.1.1 Beta 2**: Button text dialed back to a normal
  size — Beta 1's was a little too big, so Call/Hang up,
  Mute, Dictate, Compact/Chat, Camera, and Screenshot now
  sit midway between 1.1 and Beta 1, in both expanded and
  compact views. versionCode: 50
- **1.1.1 Beta 1**: Bigger button text in both expanded
  and compact views — Call/Hang up, Mute, Dictate,
  Compact/Chat, Camera, and Screenshot labels now fill
  their buttons. versionCode: 49
- **1.1 (stable)**: Everything from the 1.1 betas, now stable:
  6-step onboarding with a real sign-in step, guided tour with
  **Skip tour**, Run onboarding again, accent picker in
  onboarding plus Black/Red/Cyan/Gold accents (deep navy
  default), landscape panel by default (800x620), header
  clock/battery pill, compact big clock/battery, whole-view
  Screenshot, Camera, Dictate listening state, quick prompts
  fixed, calls that wait for the page to load, faster status
  banners, centered reload icon, Hang up/Mute clipping fixed,
  and captions removed (they never worked). versionCode: 48
- **1.1 Beta 14**: **Skip tour** button on the onboarding
  "You're set" screen — finish setup without starting the
  guided tour (Start the tour and Back are still there, and
  the tour can be replayed any time from Settings → Take the
  tour). versionCode: 47
- **1.1 Beta 13**: **Guided tour** after onboarding (and via
  Settings → Take the tour, or Run onboarding again): dims the
  panel, highlights each real button — clock/battery, Wake/Auto,
  Settings, Reload, Call/Mute, Dictate, Compact, Camera,
  Screenshot, and the muse.ai chat area — with a short explainer
  and Next/Back/Skip/Done. The tour eats all taps, so it can
  never start a call, screenshot, or camera. Reload icon redrawn
  properly centered (Beta 12's arrow sat crammed at the top).
  versionCode: 46
- **1.1 Beta 12**: Settings gains **Run onboarding again**
  (replays the full 6-step setup for testing, current settings
  prefilled, sign-in and data kept; Cancel on the first step);
  reload icon is now drawn centered instead of a font glyph that
  sat off-center; Hang up/Mute top corners no longer look
  clipped (extra top room, no child clipping, both views).
  versionCode: 45
- **1.1 Beta 11**: Header pill and reload button shrink to fit
  (no huge empty space, reload icon centered); taller/bigger
  landscape default (800x620); calls wait until muse.ai finishes
  loading (tap/wake during load queues the call, with a timeout
  fallback); accent color picker in onboarding plus new Black,
  Red, Cyan, and Gold accents in Settings and onboarding;
  compact view shows a big clock and battery; status banners
  dismiss faster and sit out of the way of the Call/Hang up
  buttons. versionCode: 44
- **1.1 Beta 10**: Landscape by default; sign-in onboarding is
  banner-buttons only (no auto-advance); quick prompts actually
  send (with press feedback); expanded Dictate shows a listening
  state; reload resets call state and reopening re-arms wake;
  large buttons follow the accent color and the default blue is
  deep navy; header pill with bigger clock/battery; captions
  removed entirely (they never worked). versionCode: 43
- **1.1 Beta 9**: Onboarding now includes a real **Sign in to
  Muse** step (step 5 of 6): muse.ai's own sign-in runs in the
  panel, with an "I'm signed in" / "Skip for now" banner.
  The app never sees your password. versionCode: 42
- **1.1 Beta 8**: Background-listening toggle really stops
  minimized wake listening (no wake-through, no pill flash);
  Settings keeps its scroll position; sheets wrap their content
  instead of filling the panel; Screenshot works during a call
  (sent during the call, or held until it ends if the composer
  is unavailable).
- **1.1 Beta 7**: Updater install fix \u2014 the PackageInstaller
  session stream is now closed before commit (Beta 2\u20136 threw
  `SecurityException: Files still open`, so the installer never
  opened).
- **1.1 Beta 6**: Screenshot crash fix \u2014 failures now show a
  visible sheet instead of crashing or vanishing into the hidden
  caption pill; the screen-sharing service waits until it is
  actually foreground before using the consent token.
- **Screenshot** button (expanded + compact): shares one frame of
  your **whole Quest view** (not just this panel) into the chat,
  using Horizon OS screen sharing (MediaProjection) with the
  system consent dialog each time. The projection stops right
  after the frame is captured. If the dialog ever offers a
  choice, pick the whole screen / entire display, not a single app.
- **Wake listening on launch** (Settings, on by default) and a quiet
  update check on launch that only speaks up if an update exists.
- **Background listening** (Settings, on by default): keep listening
  for the wake phrase while the panel is minimized. Turn it off and
  the wake word only works with the panel open; no background
  listener service or notification runs.
- Three editable **quick prompt** buttons (Settings → Edit quick
  prompts) in compact and expanded views; one tap sends the prompt
  into chat. Blank hides a button. The
  **Quick prompts** toggle (Settings) is off by default.
- **Wake pronunciation** (Settings): how the name sounds for the
  wake phrase, separate from the display name; blank uses the name.
- **Accent color** picker (Settings and onboarding): deep navy
  default, plus Black, Red, Cyan, Gold, and other glass tints.
- **Appearance: Light or Dark** (Settings). First-time setup asks
  after the name step, with preview cards; existing installs keep
  Dark until changed. Light is pale liquid glass with dark text,
  accent tint preserved.
- **Battery + clock** in the header (Settings toggle, on by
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

First launch runs a short glass onboarding (Muse name, Light/Dark, default settings, sign in to muse.ai in the panel); Settings is an in-app glass panel. Quick prompts are a Settings-only option, off by default.

Version naming: current stable is **Muse Quest 1.1.2**
(`1.1.2`, tag `v1.1.2`, versionCode 54). 1.0 was promoted from
1.0 Beta 17. Earlier betas were named
`5.0-betaN`; the updater treats a legacy `5.0-betaN` tag as the same
build as `1.0-betaN`, so old prereleases never outrank 1.0 builds.
Note builds before this rename do not know that mapping, so anyone
still on a `5.0-betaN` build should sideload Muse Quest 1.0
once manually; after that, in-app updates work as usual.

### Stable release

The stable channel is the recommended download for most people:
grab the newest non-prerelease APK from
[Releases](https://github.com/Real-Micke/muse-quest/releases),
sideload it (developer mode required), sign into muse.ai, and set
your Muse's name on first launch. Leave the **Beta channel** toggle
off to stay on stable builds; turn it on only if you want prerelease
betas (which may have rough edges) as soon as they are posted.

## How to install Muse on Meta Quest

1. Enable developer mode on your Quest (Meta Horizon phone app →
   headset settings), if you haven't already.
2. Download the newest stable `Muse-Quest-*.apk` from
   [Releases](https://github.com/Real-Micke/muse-quest/releases).
3. Sideload it with SideQuest, or `adb install Muse-Quest-1.1.2.apk`.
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
  Quest 1.1.2) and what happened.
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
