<p align="center">
  <img src="docs/icon.png" width="112" alt="Knock-Off icon: a carrier bag in sunglasses, grinning with a gold tooth">
</p>

<h1 align="center">Knock-Off</h1>

<p align="center">A little app store for my own Android apps. Installs them, updates them, asks no questions.</p>

## What it does

- Lists every app in my public GitHub repos that publishes an APK, with the version you have and the newest one
- Installs and updates in a tap, with **Update all**
- Shows what's changed since your version, taken from the commits
- Keeps the last ten versions of each app
- Checks every six hours or so and notifies you once per new version
- Updates itself

New repos show up by themselves, as long as a release has an `.apk` attached and a version number in its tag (`v0.1.12`, `android-v1.0.3`).

## Install

1. On your phone, open the **[latest release](https://github.com/wellsey001/knock-off/releases/latest)** and tap **KnockOff.apk**.
2. Open Knock-Off. The first time you install something, Android asks you to allow installs from it.

Android asks you to confirm the first update of an app that Knock-Off didn't install. After that it can usually update without asking, though some phones always ask.

## Safety checks

Before installing, Knock-Off checks that the download matches GitHub's checksum (when GitHub gives one), is the app it should be, and is signed with the same key as the copy on your phone.

## Good to know

- GitHub allows 60 checks an hour without signing in. Pulling to refresh uses about one per app.
- Android won't install an older version over a newer one. You have to uninstall first, which deletes the app's data.

## Building

Every push to `main` builds a signed APK and publishes it as a release. Add two secrets under **Settings → Secrets and variables → Actions**: `SIGNING_KEYSTORE_BASE64` and `SIGNING_PASSWORD`.

The font is [Bricolage Grotesque](https://fonts.google.com/specimen/Bricolage+Grotesque) ([SIL Open Font License](docs/font-licence.txt)).
