<p align="center"><img src="store/icon-512.png" width="128" alt="PintaCast Mobile logo"></p>

# PintaCast Mobile

**Send videos, music, pictures and links from your Android phone or tablet to the TVs on your local
network.** Works with any UPnP AV / DLNA-compatible TV or receiver, with extra functions when the
receiver is PintaTV. It is part of [DonatellaTech](https://donatellatech.com/).

[Español](README.es.md) · [Italiano](README.it.md) · Website: <https://donatellatech.com/PintaMobile/>

---

## What it does

- Finds the TVs and receivers on the network and recognises PintaTV.
- Sends files from the phone without copying them (with their subtitles), whole folders in natural
  order, links and `.m3u` lists. Also from the *Share* menu of other apps.
- Play queue: tap to play, drag to reorder, swipe to remove; save and open lists.
- With PintaTV: audio and subtitle tracks, subtitle size and delay, speed, sleep timer, and a queue
  shared with other PintaCast on PCs or phones.
- Controls in the notification and on the lock screen; keeps serving files with the app closed
  while the TV plays.
- Interface in English, Spanish and Italian.

<p align="center"><img src="screenshots/pintacastmobile.png" width="300" alt="PintaCast Mobile with its play queue"></p>

## Download

The signed APK is on the [Releases](https://github.com/carlosperezco/PintaCastMobile/releases/latest)
page (`PintaCastMobile-X.Y.Z-release.apk`). Android 7.0 or later. To install it, allow your browser
or file manager to *install unknown apps* when Android asks.

## Privacy: the minimum indispensable

No accounts, no cloud, no telemetry, no ads. It only talks to devices on your local network.

- It **does not store the queue, history or anything about what you send**. A list is saved only
  when you choose to save it, to the file you choose.
- A file is reachable only while it is in the queue, through an address with a random code, and
  only on your network.
- It keeps the last TV chosen and whether it already asked for the notification permission. Access
  to the files you add is granted and managed by Android.

Permissions: network access and Wi-Fi multicast (to find TVs), notifications and a media foreground
service (playback controls, and serving files while the TV plays), and keeping the device awake
while the TV plays.

## Build

```bash
git clone --recurse-submodules https://github.com/carlosperezco/PintaCastMobile.git
```

Open the folder in Android Studio (Gradle JVM 21, NDK and CMake 3.22.1) and run it. The shared C++
core comes from the [PintaTV](https://github.com/carlosperezco/PintaTV) repository as a git
submodule in `external/PintaTV`. Signed builds: see [ARQUITECTURA.md](ARQUITECTURA.md) (Spanish).

The internal prefix `vtv` (`vtvcore`, `vtv::`) comes from the project's working name, *VirtualTV*.

*DLNA® is a trademark of the Digital Living Network Alliance. PintaCast Mobile is not DLNA-certified;
it is compatible with UPnP AV / DLNA devices.*

## The name

*Pinta* honours *Chelonoidis abingdonii*, the Pinta Island giant tortoise of the Galápagos. The logo
is PintaTV's tortoise with a red screen.

## License

[MIT](LICENSE) — Copyright (c) 2026 Carlos N. Perez-Montenegro (DonatellaTech).
Third-party libraries: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Bugs and suggestions: [issues](https://github.com/carlosperezco/PintaCastMobile/issues) ·
contact: contacto@donatellatech.com
