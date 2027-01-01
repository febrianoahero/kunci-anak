![Kunci Anak](docs/gambar/banner.png)

# Kunci Anak (Kids Lock)

An Android app that locks the screen while your child watches a video. The video keeps playing, but touches, navigation, and volume keys do nothing until a parent unlocks it.

Android 8.0+ · No ads · No internet permission · [Bahasa Indonesia](README.md)

## Features

- Lock with one tap from Quick Settings.
- Two-step unlock: hold the padlock, then slide up. Hold time and padlock corner are adjustable.
- Optional 3–8 digit PIN.
- Reopens the locked app if your child manages to leave it.
- Indonesian and English.

<details>
<summary>Settings screen</summary>

![Settings screen in English](docs/gambar/main-screen-en.png)

*Preview rendered from the app's layout, not a device screenshot.*

</details>

## Install

1. Download the APK from [Releases](../../releases) and open it on your device.
2. Tap **Enable Service** and turn on the accessibility service. If Android shows "Restricted setting", open the app's info page → ⋮ → **Allow restricted settings**, then try again.
3. Tap **Add** to add the Quick Settings tile.

To unlock, hold 🔒 for 1 second until the slider appears, lift your finger, then drag 🔒 up to 🔓 within 5 seconds. If you get stuck, restart the device.

## Limits

The power button cannot be fully blocked, and the Home gesture may get through on some devices. This app prevents accidental touches; it does not replace parental controls or supervision.

## Privacy

The accessibility service cannot read screen content. It uses the package and class name of the app in front, in memory only, to reopen it. The app has no `INTERNET` permission.

## Credits and license

A fork of [Baby Touch Lock](https://github.com/dmici/baby-touch-lock) by Davide Micieli, licensed under [GPL-3.0-or-later](LICENSE). Build steps are in the [Indonesian README](README.md#build).
