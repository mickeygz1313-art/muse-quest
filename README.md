# Muse Quest

Unofficial Meta Quest panel for Muse with wake-word access and live captions.

> **Unofficial project.** Muse Quest is not affiliated with, endorsed by, or
> supported by Meta. It is a community panel app that loads
> [muse.ai](https://muse.ai) in a Quest window, so you talk to your own
> Muse, with your own account and memory.

## Based on Musse Quest

This project was originally based on
[**Musse Quest**](https://github.com/z1-Ezz/musse-quest) by
[z1-Ezz](https://github.com/z1-Ezz) (MIT licensed, copyright Z). The shell,
UI, captions, and updater have since been rebuilt, but the original project is
where this started — thank you. See [LICENSE](LICENSE).

## Features

- **Clean Quest panel** around muse.ai — dark liquid-glass UI, resizable
  portrait or landscape, compact popup and expanded chat views.
- **"Hey, Suds" wake word** (offline, on-device) to start a call hands-free,
  including a background listening service while the panel is minimized.
- **Live captions** pulled into the compact popup while you talk, so you can
  read replies without opening the full chat.
- **Call controls**: call/hang up, dictation, camera, captions toggle, and a
  Settings menu.
- **In-app updates** from this repo's GitHub Releases (see below).

## Install

Muse Quest is sideloaded — it is not on the Meta Horizon Store.

1. Enable **developer mode** on your Quest (Meta Horizon mobile app →
   your headset → Developer mode) and set up
   [SideQuest](https://sidequestvr.com/) or `adb`.
2. Download the latest APK from
   [Releases](https://github.com/mickeygz1313-art/muse-quest/releases).
3. Sideload it, then launch it from **Unknown Sources** in your Quest library.
4. Sign in to muse.ai inside the panel.

Package name: `io.github.mickeygz1313.musequest`

## Updates: stable and beta channels

The app can check this repo for updates in **Settings → Check for updates**.
When a newer release exists it offers to download it and opens the Quest
installer — you tap Install/Update once (sideloaded apps cannot install
silently).

- **Stable channel** (default): normal GitHub releases only.
- **Beta channel**: turn on **Settings → Beta channel** to also receive
  prerelease builds. Betas land here first and may be rough.

Releases are signed with the same key, so updates install over the previous
version and keep your sign-in.

## Honest limits

- **Captions are best-effort.** There is no caption stream from muse.ai; the
  app reads live conversation text out of the page. If Muse changes its page
  layout, captions can break until the app is updated. Captions only work
  while the panel/web app is alive — a fully closed app has nothing to read.
- **Background wake word cannot pop over immersive apps** the way "Hey Meta"
  does. Horizon OS may suspend the listening service in games or sleep. While
  a call is running, wake-word listening is off — the call owns the mic.
- This is a panel around the website, not a native Muse client. Anything the
  website can't do in a Quest browser window, this app can't do either.

## Building from source

Source is being cleaned up for public release and will land in this repo.
You will need an Android SDK/JDK setup for Quest (arm64), your own signing
key, and the offline wake-word model, which is **not** included in this repo.
Never commit signing keys, keystore passwords, APKs, or model archives —
see [.gitignore](.gitignore).

## License

MIT — see [LICENSE](LICENSE). Original Musse Quest code remains copyright Z.
