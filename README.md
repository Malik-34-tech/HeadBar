# OrbitBar

**A beautiful island around your camera — notifications, music, calls, timers and more, on any Android phone.**

[![Version 1.8.1](https://img.shields.io/badge/version-1.8.1-C6C3F7?style=for-the-badge&labelColor=1C1B22)](https://github.com/Malik-34-tech/OrbitBar/releases)
![Android 8+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
![No ads](https://img.shields.io/badge/ads-0-black?style=flat-square)

### [⬇️ Download the latest version](https://github.com/Malik-34-tech/OrbitBar/releases)

[What's new](#whats-new-in-orbitbar) · [What it does](#what-it-does) · [Get started](#get-started) · [Gestures](#gestures) · [Settings](#settings) · [For developers](#for-developers) · [Contact](#contact-the-developer)

---

## What's new in OrbitBar

### New in 1.8.1

- **One capsule per line** — every option is a full-width glass capsule, all the same size, for an even and professional layout.
- **Cleaner Main screen** — Main keeps only Preview, Island active and Access. Stay running, Banking apps and Test drive moved to Tools; Charging show and Payments live only in Tools → Events.
- **50 charging animations** — 30 new anime/cartoon styles (Cat, Rocket, Planet, Ghost, Slime, Sakura, Rainbow, Hearts, Moon, Storm, plus 20 chibi characters: Ninja, Samurai, Witch, Mage, Knight, Pirate, Astronaut, Robot, Chef, Vampire, Hero, Princess, Fairy, Elf, Dragon, Unicorn, Panda, Kitsune, Bunny, Frog). All drawn in code, so they stay sharp on any screen and the app stays light.
- **Fast vs slow charging** — the animation speed changes with charging power, and the label shows "Fast charging / Charging / Slow charging" with watts.
- **Weather** defaults to Rahim Yar Khan; the city can be changed anytime in Tools → Extra controls.

### New in 1.8.0

- **Brand-new liquid glass design** — gradient background with soft glows, glass capsules everywhere, and a floating glass capsule menu (Main / Tools / Style / Info) with renamed options and new icons.
- **Charging animations** — plug in the charger and a full-screen animation shows, with a preview gallery in Tools → Events → Charging animation; style, color, duration and percentage are customizable, tap to dismiss.
- **Separate download/upload pills** — every download and upload gets its own pill in the island with its own progress, including apps like MovieBox that draw their own notification without a standard progress bar.
- **Hotspot and VPN cards on by default** — the hotspot card stays visible while the hotspot is on, and a banner shows when a VPN connects or disconnects.
- **Pakistan payments** — JazzCash, Easypaisa, SadaPay, NayaPay, Meezan, HBL, UBL, MCB, Bank Alfalah and Allied Bank are recognised, amounts in PKR/Rs are understood, and Pakistani bank SMS counts towards "Paid". Google Wallet and Samsung Wallet stay.

- **Two activities at once** — a "Show 2 activities at once" option. The main pill stays over the camera, and the second activity gets its own bubble beside it. A third activity waits in line and steps up when a slot frees.
- **ORBIT animation** — OrbitBar's own spring island animation: a smooth expand and a gentle pop. It is the default look for fresh installs.
- **Light and fast** — still about 3.1 MB. No ads, no tracking.
- **GitHub Actions builds** — every push builds a debug APK automatically. You can download it from the Actions tab (`OrbitBar-debug-apk`).
- **Contact the developer** — my email and GitHub are in the app, in the Info section.

### New in 1.7.0

- **Liquid Glass**: updated highlights and transparency, with density and system-blur strength settings. It covers the island, expanded cards and the second activity on supported devices.
- **Apps and contacts**: a compact quick-access row under the date.
- **Summary**: clock, steps and weather on separate compact pages, with clock styles and extra controls.
- **Weather**: pick a city, a separate card or a Summary page, manual refresh and retry after errors.
- **Lyrics**: a soft, continuous highlight wave with smooth line changes; plain text stays scrollable.
- **Your own colors and fonts**: text color, HEX/HSV palette, system or custom font, weights and sizes.
- **Hotspot**: persistent state, a shortcut to settings and a client count when the system provides it.
- **Download speed** in the expanded card: per-app data or an optional approximate total network speed ↓/↑; download percents are kept.
- **Face ID · face only**: an optional animation for confirmed face recognition through a separately set up Shizuku. PIN and fingerprint are never passed off as Face ID.
- **Alarm creation**, auto-hiding an empty island, scroll-to-top in supporting apps, and keeping an expanded card open when you tap outside.
- **Battery**: an icon that fills with the current charge, plus an optional approximate charging-time estimate.
- **Notifications**: history, display options, duration, quiet messages, per-app rules and missed-notification diagnostics.
- **Languages**: Indonesian, Portuguese, Kazakh, French and Spanish, with better language switching.

> [!IMPORTANT]
> Updating from 1.6.1–1.6.5 needs no uninstall: the signature is compatible. Android may ask you to re-allow restricted settings and re-enable accessibility.

Promo pictures show sample values. Weather source: [Open-Meteo](https://open-meteo.com/) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)).

All changes are in [CHANGELOG.en.md](CHANGELOG.en.md).

## What it does

<img src="docs/preview-1.6.1.png" width="820" alt="Island: payment, paid amount, alarm and sleep dial, sent message, new version card, download with percent, updated">

| Card | In the pill | On tap |
| --- | --- | --- |
| 🎵 **Music** | Cover on the left of the camera, a sound wave in the cover's color on the right | Cover, title, synced lyrics, seek, ⏪ ⏸ ⏩, audio output |
| 📞 **Calls** | Incoming — avatar, name and buttons right away; in a call — handset with time and a wave | Name, duration, "End" |
| ⏳ **Timer** | Hourglass and countdown, the last 10 seconds in red | Remaining-time ring around pause, cancel; at the end — a ring and vibration |
| ⏱️ **Stopwatch** | Time | Pause, reset, stop |
| 🕐 **Clock** | A Clock-app timer or stopwatch — from a notification, or from the app screen when notifications are off; screen recording in red | Large time, pause, open the app |
| 🌙 **Alarm** | Within 12 hours of ringing: a moon and the wake-up time; when you set an alarm — a "Wake 7:30 · sleep 8 h 15 min" pill | A sleep dial like on iPhone: an arc from "now" to the alarm, ring time and how long you will sleep |
| ⬇️ **Downloads** | App icon and a progress ring (Google Play, Telegram…) | Name, bar and percent |
| 🔦 **Flashlight** | Yellow icon | A beam card like iOS 18: swipe for brightness (Android 13+), tap to turn off |
| 🔔 **Notifications** | A large banner: avatar with the app icon, name, text and "Reply" / "Mark read" buttons | Reply right in the island; tap opens the app, swipe up dismisses |
| 🧭 **Navigation, taxi, delivery** | A turn arrow and distance; for taxi and delivery — the arrival time | Where to turn, arrival time, how long the trip is, "Open" |
| ⚡ **Charging** | Lightning, percent and battery | Charge bar |
| 🕐 **Empty island** | A small capsule over the camera | Clock, date, charge, a 1–99 min timer, stopwatch, flashlight |

When two activities run — for example music and a timer — the second one moves into a round **bubble** next to the island. Tap the bubble to open it.

### Quick events

Short notices in the capsule, each can be turned on separately:

| | | |
| --- | --- | --- |
| ⚡ Charging started / stopped | 🪫 Low battery (5%) | 📶 Wi-Fi connected / disconnected |
| 🎧 Headphones connected / disconnected (with charge) | ✈️ Airplane mode | 🔕 Sound / vibration / silent |
| 🔆 Adaptive brightness | 🔌 USB device | 🔓 Unlock |
| 🌙 Do not disturb | 💳 Tap to pay | ✅ Paid |

## Get started

1. Download **`OrbitBar.apk`** from the [latest release](https://github.com/Malik-34-tech/OrbitBar/releases) and install it.
2. Open the app — on Main tap **"Open accessibility"** and turn on "OrbitBar".
   > On Android 13+ you will see "Restricted setting": close the window, open **App info → ⋮ → Allow restricted settings** and repeat step 2. The "⋮" menu item only appears after the first try.
3. Main → **Access**: turn on **Notification access** — without it there is no music, downloads or Clock timers.
4. In the same place tap **Calls** and allow phone, call log and contacts access — then the island shows an incoming call from any dialer.
5. On Android 12+ allow **Bluetooth** to see headphone names.
6. **Style → Position and size** — the island turns red: move it until the red sits exactly over the camera, and pick the width and height. For a teardrop camera, turn on **"As cutout"**.

> [!TIP]
> If the island disappears (Xiaomi and HyperOS, Oppo, realme, Samsung, Infinix…): **Access → Keep the island alive** — unrestricted battery, autostart, and pin it in recents.

### If it doesn't install

| What the phone says | What to do |
| --- | --- |
| **"App blocked to protect your device"** / "Potentially harmful app" (Play Protect) | This is how Google greets any app from outside the Play Store that asks for accessibility. The code is open — you can check it. Play Store → profile icon → **Play Protect** → ⚙️ → turn off "Scan apps" for a moment, install the island, and turn it back on |
| **"There was a problem parsing the package"** | The file did not download fully, or it was opened with the wrong app. Download `OrbitBar.apk` from the release page in **Chrome** and open it from Chrome's downloads or from Google **Files**, not from TikTok, Telegram or video downloaders |
| **"App not installed"** over an old version | From 1.6.0 and older — uninstall the old version once: 1.6.1+ has a new signing key |
| **"Restricted setting"** / "Access denied" when turning the service on | See step 2: **App info → ⋮ → Allow restricted settings** |
| **Installed, but no island** (Xiaomi, MIUI, HyperOS) | Turn the service on in Accessibility (step 2). Then **App info → Autostart** — on; **Activity control** ("Battery saver") → **No restrictions**; **Other permissions → "Show pop-up windows while running in the background"** — allow. And pin the island in recents: pull its card down |

New versions install over old ones, and settings are kept (from 1.6.0 and older — reinstall once, see above).

> [!TIP]
> You can update right in the island, or through [Obtainium](https://github.com/ImranR98/Obtainium): add the link `https://github.com/Malik-34-tech/OrbitBar` — the APK in releases is always called `OrbitBar.apk`.

## Gestures

| Action | Result |
| --- | --- |
| Tap | Expand (can be changed: open the app, pause, next track, nothing) |
| Double / long tap | Configurable; long tap opens the app by default |
| Pull down | Expand — the capsule stretches after your finger |
| Pull up, tap, or touch outside | Collapse |
| Push left / right | Next / previous track |
| Tap a ringing timer | Silence the ring |

## Settings

Four tabs, in a floating glass capsule menu:

- **Main** — a live preview, **Island active** (whether the island is on) and **Access** (permissions).
- **Tools** — what the island shows and how it behaves:
  - **Events** — dynamic cards, notifications and quick events; each can be turned off. Charging show, Payments and the charging-animation gallery live here.
  - **Connections** — Wi-Fi, Bluetooth, USB, airplane mode, DND, charging, Hotspot and VPN cards.
  - **App** — Stay running, Banking apps and Test drive.
  - **Show 2 activities at once** — the second activity gets its own bubble beside the island.
  - **Lyrics** — in the expanded player.
  - **Gestures and behavior** — when to show and collapse the island, the second-activity bubble, vibration, turning the screen on for calls.
  - **System banners** — quick shortcuts to Android settings where you turn off the dialer, Clock and battery pop-up banners, so only the island shows these events.
  - **Language** — English, right away for the app and the island.
- **Style** — how the island looks:
  - **Position and size** — horizontal shift, top offset, width, height and "As cutout"; the capsule changes on screen at once.
  - **Size with activity** — how much thicker and wider the capsule with an activity is than the calm one, with a live preview.
  - **Capsule color** — color, outline (color, thickness, color from the cover) and shadow.
  - **Liquid Glass** — glass island and cards, glass density.
  - **Island expand** — the style ("Orbit", "Fruit-like" with a jelly effect, "Spring", "Smooth", "No animation"), duration, springiness, "Reduce effects".
  - **Effects** — blur, live equalizer, jiggle, payment waves, cover glow and battery saving.
- **Info** — version and updates (auto-check every 3 hours, "Check now", "What's new"), guide, navigation diagnostics and "GitHub page" — a link here.

## For developers

<details>
<summary>Build and internals</summary>

<br>

Kotlin, Jetpack Compose, Material 3. You need JDK 17 and Android SDK 35.

```bash
./gradlew assembleDebug     # app/build/outputs/apk/debug/OrbitBar-debug.apk — for your own phone
./gradlew assembleRelease   # app-release-unsigned.apk — CI adds the release signature
```

Every push builds an APK in [GitHub Actions](https://github.com/Malik-34-tech/OrbitBar/actions) — the `debug-apk` job uploads `OrbitBar-debug-apk` for 7 days. To ship a new version, raise `versionName` and `versionCode` in `app/build.gradle.kts` and the version badge at the top of the README, and add a `## [x.y.z]` section in [CHANGELOG.en.md](CHANGELOG.en.md) — after a push to the main branch a release with the APK is created by itself. A `v*` tag works too.

| File | What it does |
| --- | --- |
| `service/IslandService.kt` | Accessibility service and two windows: a drawing window (full width, touches pass through it) and a touch window (invisible, exactly over the island) |
| `service/NotifListener.kt` | Notification access: calls, downloads, Clock timers from notifications |
| `service/MediaMonitor.kt` | Media sessions of any player, cover and its color, lyrics |
| `service/SystemEvents.kt` | Charging, Wi-Fi, headphones, airplane mode, sound, brightness, USB, unlock |
| `lyrics/LyricsRepo.kt` | Lyrics: [LRCLIB](https://lrclib.net), then NetEase |
| `service/CallMonitor.kt` | Calls from phone state, name and photo from contacts |
| `island/IslandOverlay.kt` | Picking the main activity and the bubble, shape, springs, gestures |
| `island/Compact.kt`, `Expanded.kt` | Collapsed and expanded card views |
| `ui/` | The settings app |

Why two windows: if the window size changes during an animation, Android shows the old picture in the new place for one frame — and the island jumps. So the drawing window never changes width, and the invisible touch window follows the island and passes touches through.

The signing key is not stored in the repository: Gradle builds the APK unsigned, and CI signs it with a key from GitHub secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`) and checks the certificate fingerprint. A local debug build is signed with the usual debug key.

</details>

## Contact the developer

- **Email:** [malikbilal3885933@gmail.com](mailto:malikbilal3885933@gmail.com)
- **GitHub:** [github.com/Malik-34-tech](https://github.com/Malik-34-tech)

## Credits

The idea and behavior come from [Dynamic Island for Windows](https://github.com/mihailkotovski/DynamicIsland) (mihailkotovski): spring animations, the player on click, a sideways push to change tracks, the ring timer, lyrics from LRCLIB. Lyrics — [LRCLIB](https://lrclib.net).

<div align="center">
<sub>Font <a href="https://github.com/rsms/inter">Inter</a> — SIL OFL 1.1 · Icons <a href="https://ionic.io/ionicons">Ionicons</a> — MIT</sub>
</div>
