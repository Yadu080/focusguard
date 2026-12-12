<p align="center">
  <img src="docs/images/icon.svg" width="104" alt="">
</p>

<h1 align="center">FocusGuard</h1>

<p align="center">
  <b>Take your time back.</b><br>
  Give any app a daily limit. When the time is up, it closes.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-14%2B-C8F560?style=flat-square&labelColor=0C0E10" alt="Android 14 or newer">
  <img src="https://img.shields.io/badge/price-free-4FE0B0?style=flat-square&labelColor=0C0E10" alt="Free">
  <img src="https://img.shields.io/badge/internet-never-B197FC?style=flat-square&labelColor=0C0E10" alt="No internet access">
  <img src="https://img.shields.io/badge/license-MIT-5BB8FF?style=flat-square&labelColor=0C0E10" alt="MIT licence">
</p>

<p align="center">
  <a href="https://github.com/Yadu080/focusguard/releases/latest/download/FocusGuard.apk">
    <img src="docs/images/download.svg" width="340" alt="Download FocusGuard for Android">
  </a>
  <br>
  <sub>No ads · No account · About 3 MB · <a href="#install">How to install</a></sub>
</p>

<p align="center">
  <img src="docs/screenshots/setup.png" width="23%" alt="Setup: two permissions">
  <img src="docs/screenshots/limit.png" width="23%" alt="Choosing a daily limit">
  <img src="docs/screenshots/block.png" width="23%" alt="Time's up">
  <img src="docs/screenshots/focus.png" width="23%" alt="Focus timer">
</p>

## Why FocusGuard

- **Daily limits.** A time budget for each app, with a heads-up before it runs out.
- **Schedules.** Close apps at set hours, or keep only the ones you choose.
- **Focus.** Timed rounds, calming sounds, and a deep focus lock for the whole phone.
- **Statistics.** See where today and your week went.
- **Private.** No internet access at all: everything stays on your phone.
- **Light.** The part that watches the clock idles at about 10 MB of memory.

## Install

Open this page **on your Android phone**.

1. **Download.** Tap the green button above.
2. **Open the file.** Tap `FocusGuard.apk` when it finishes downloading. If asked, allow your browser to install apps, then tap **Install**.
3. **Set up.** Open FocusGuard and tap **Allow** for *Usage access* and *Accessibility*.
4. **Add a limit.** **Limits → Add apps**, pick an app, choose a time, **Save limit**.

<details>
<summary><b>The install is blocked by Play Protect</b></summary>

<br>

Google Play Protect may stop apps from outside the Play Store that use Accessibility, which FocusGuard needs in order to close apps. To install it:

1. In the **Play Store**, tap your picture → **Play Protect** → the gear.
2. Turn off **Scan apps with Play Protect**.
3. Install `FocusGuard.apk`.
4. **Turn scanning back on straight away.**

Only do this for a file you downloaded from this page yourself, never because a caller or a message told you to.
</details>

<details>
<summary><b>The Accessibility switch is greyed out</b></summary>

<br>

1. Tap the greyed-out switch once and close the message.
2. Open **Settings → Apps → FocusGuard**.
3. Tap **⋮**, then **Allow restricted settings**.
4. Switch Accessibility on.
</details>

<details>
<summary><b>Using payment or banking apps</b></summary>

<br>

Some of them pause payments while an app installed from outside the Play Store has Accessibility switched on.
</details>

Questions or ideas? [Open an issue](https://github.com/Yadu080/focusguard/issues).

---

# Under the hood

## Features

**Limits**

- A daily limit per app, from 1 minute to 24 hours, resetting at local midnight
- A full-screen block when time is up, and heads-ups 5 minutes and 1 minute before
- An optional six-second breathing pause before a limited app opens

**Schedules**

- Close chosen apps, or everything except chosen apps, between two times on chosen days
- Times may cross midnight, and several schedules can run side by side
- A ready-made night focus schedule (9 PM to 7 AM)

**Focus**

- Pomodoro timer: 25/5, 50/10 or 90/20, with pause and resume
- **Deep focus** locks the whole phone for the round. Calls, alarms and emergencies still get through; hold a button to pause
- Soothing sounds (drift, rain, ocean, campfire, deep hum), synthesised on the phone
- Nib, an animated buddy, with a garden that grows as you finish rounds

**Statistics**

- Screen time by hour and by app, set against each limit
- The last seven days and their average

**Stay honest with yourself (optional)**

- **Strict mode:** loosening a limit or schedule waits 10 minutes, and changing the clock does not reopen a used-up app
- **Uninstall protection:** while on, FocusGuard cannot be uninstalled or switched off without a one-time code texted to someone you chose

Two looks, Obsidian and Aurora, each in dark and light.

## Permissions

| Permission | Why |
|---|---|
| Usage access (`PACKAGE_USAGE_STATS`) | Count today's time in limited apps and draw the statistics |
| Accessibility service | Notice which app comes to the front, go Home and draw the block screen. Reading screen content is switched off |
| `USE_EXACT_ALARM` | End a focus round or break exactly on time |
| `POST_NOTIFICATIONS` | The focus countdown and end-of-round chime |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Keep a soothing sound playing after you leave the app |
| `SEND_SMS` | Uninstall protection only: text the code to your contact. Asked when you first use it |
| Device admin (asks for no powers) | Uninstall protection only: makes Android refuse to uninstall FocusGuard |

Not requested: internet, `QUERY_ALL_PACKAGES`, "display over other apps", contacts. The build also contains `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, a private permission AndroidX adds so that no other app can send FocusGuard its internal messages.

## Privacy

There is no internet permission, so nothing can leave the phone over the network. Limits and history live in the app's private storage, and cloud backup and device transfer are switched off. The only message FocusGuard can send is the unlock code you ask it to text.

## How it works

A small service in its own process is told when the app in front changes. For a limited app it asks Android how long it has been used today, then sets one timer for the next heads-up or the moment the time runs out. Then it shows the block screen, pauses media and goes Home. Nothing is polled.

The focus timer keeps nothing running: Android counts the notification down and a single exact alarm ends each round.

## Build it yourself

You need JDK 17 or newer and the Android SDK (platform 37.1, build tools 37.0.0).

```bash
git clone https://github.com/Yadu080/focusguard.git && cd focusguard
```

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

| Path | Contents |
|---|---|
| `app/src/main` | The app: Kotlin, Jetpack Compose screens, plain-view block screens, Room |
| `app/src/test`, `app/src/androidTest` | Unit and database tests |
| `scripts/release.sh` | Builds, signs and publishes a release |

## License

[MIT](LICENSE)
