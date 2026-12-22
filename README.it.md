<p align="center"><img src="store/icon-512.png" width="128" alt="Logo di PintaCast Mobile"></p>

# PintaCast Mobile

**Invia video, musica, immagini e link dal telefono o tablet Android ai televisori della rete locale.**
Funziona con qualsiasi TV o ricevitore compatibile con UPnP AV / DLNA, con funzioni in più quando il
ricevitore è PintaTV. Fa parte di [DonatellaTech](https://donatellatech.com/).

[English](README.md) · [Español](README.es.md) · Sito: <https://donatellatech.com/PintaMobile/>

---

## Cosa fa

- Trova i televisori e i ricevitori della rete e riconosce PintaTV.
- Invia file del telefono senza copiarli (con i loro sottotitoli), cartelle intere in ordine naturale,
  link e liste `.m3u`. Anche dal menu *Condividi* di altre app.
- Coda di riproduzione: tocca per riprodurre, trascina per riordinare, scorri per rimuovere; salva e
  apri liste.
- Con PintaTV: tracce audio e sottotitoli, dimensione e ritardo dei sottotitoli, velocità,
  spegnimento programmato e una coda condivisa con altri PintaCast su PC o telefoni.
- Controlli nella notifica e nella schermata di blocco; continua a servire i file con l'app chiusa
  mentre il TV riproduce.
- Interfaccia in italiano, inglese e spagnolo.

<p align="center"><img src="screenshots/pintacastmobile.png" width="300" alt="PintaCast Mobile con la sua coda di riproduzione"></p>

## Download

L'APK firmato è nella pagina [Releases](https://github.com/carlosperezco/PintaCastMobile/releases/latest)
(`PintaCastMobile-X.Y.Z-release.apk`). Android 7.0 o successivo. Per installarlo, consenti al browser o
al gestore di file di *installare app sconosciute* quando Android lo chiede.

## Privacy: il minimo indispensabile

Nessun account, cloud, telemetria o pubblicità. PintaCast Mobile comunica solo con i dispositivi della
rete locale.

- **Non salva la coda, la cronologia né nulla di ciò che si invia.** Una lista viene salvata solo
  quando scegli di salvarla, nel file che scegli.
- Un file è raggiungibile solo mentre è in coda, tramite un indirizzo con un codice casuale, e solo
  nella tua rete.
- Conserva l'ultimo TV scelto e se ha già chiesto il permesso per le notifiche. L'accesso ai file che
  aggiungi è concesso e gestito da Android.

Permessi: accesso alla rete e multicast Wi-Fi (per trovare i televisori), notifiche e servizio
multimediale in primo piano (controlli, e servire i file mentre il TV riproduce), e mantenere attivo
il dispositivo mentre il TV riproduce.

## Compilare

```bash
git clone --recurse-submodules https://github.com/carlosperezco/PintaCastMobile.git
```

Apri la cartella in Android Studio (JVM di Gradle 21, NDK e CMake 3.22.1) ed eseguila. Il nucleo C++
condiviso proviene dal repository [PintaTV](https://github.com/carlosperezco/PintaTV) come submodule
git in `external/PintaTV`. APK firmato: vedi [ARQUITECTURA.md](ARQUITECTURA.md) (in spagnolo).

Il prefisso interno `vtv` (`vtvcore`, `vtv::`) deriva dal nome di lavoro del progetto, *VirtualTV*.

*DLNA® è un marchio della Digital Living Network Alliance. PintaCast Mobile non è certificato DLNA; è
compatibile con dispositivi UPnP AV / DLNA.*

## Il nome

*Pinta* rende omaggio a *Chelonoidis abingdonii*, la tartaruga gigante dell'isola Pinta, nelle
Galápagos. Il logo è la tartaruga di PintaTV con lo schermo rosso.

## Licenza

[MIT](LICENSE) — Copyright (c) 2026 Carlos N. Perez-Montenegro (DonatellaTech).
Librerie di terze parti: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Errori e suggerimenti: [issues](https://github.com/carlosperezco/PintaCastMobile/issues) ·
contatto: contacto@donatellatech.com
