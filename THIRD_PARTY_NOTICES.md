# Third-party notices

The code in this repository is MIT licensed ([LICENSE](LICENSE)). The shared core (`vtvcore`,
`vtvsender`, from the [PintaTV](https://github.com/carlosperezco/PintaTV) repository as a git
submodule) is part of the project and also MIT. PintaCast Mobile does not decode media: it sends
files and links, and the TV decodes them.

The compiled app uses, unmodified:

| Library | Used for | License | Source |
|---|---|---|---|
| AndroidX Core, RecyclerView | Utilities and interface | Apache 2.0 | https://android.googlesource.com/platform/frameworks/support |
| AndroidX Media3 (session, common) | Notification and lock-screen controls | Apache 2.0 | https://github.com/androidx/media |
| Guava (dependency of Media3) | Utilities | Apache 2.0 | https://github.com/google/guava |
| Material Design Icons | Button icons | Apache 2.0 | https://github.com/google/material-design-icons |

**Trademarks.** DLNA® is a trademark of the Digital Living Network Alliance. PintaCast Mobile is
not DLNA-certified; it is compatible with UPnP AV / DLNA devices.

**Specifications** (public documents, implemented from scratch): UPnP Device Architecture;
UPnP AV AVTransport:1, RenderingControl:1; DIDL-Lite; IETF RFC 6455 (WebSocket).

**Logo and icons:** original work for the project (Material icons excepted), MIT licensed.
