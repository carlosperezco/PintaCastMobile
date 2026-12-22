<p align="center"><img src="store/icon-512.png" width="128" alt="Logo de PintaCast Mobile"></p>

# PintaCast Mobile

**Envía vídeos, música, imágenes y enlaces desde el móvil o la tableta Android a los televisores de
la red local.** Funciona con cualquier TV o receptor compatible con UPnP AV / DLNA, y ofrece funciones
extra cuando el receptor es PintaTV. Forma parte de [DonatellaTech](https://donatellatech.com/).

[English](README.md) · [Italiano](README.it.md) · Página: <https://donatellatech.com/PintaMobile/>

---

## Qué hace

- Encuentra los televisores y receptores de la red y reconoce PintaTV.
- Envía archivos del teléfono sin copiarlos (con sus subtítulos), carpetas enteras en orden natural,
  enlaces y listas `.m3u`. También desde el menú *Compartir* de otras aplicaciones.
- Cola de reproducción: tocar para reproducir, arrastrar para ordenar, deslizar para quitar; guardar y
  abrir listas.
- Con PintaTV: pistas de audio y subtítulos, tamaño y retraso de subtítulos, velocidad, apagado
  programado y una cola compartida con otros PintaCast en PC o móviles.
- Controles en la notificación y en la pantalla de bloqueo; sigue sirviendo los archivos con la app
  cerrada mientras el TV reproduce.
- Interfaz en español, inglés e italiano.

<p align="center"><img src="screenshots/pintacastmobile.png" width="300" alt="PintaCast Mobile con su cola de reproducción"></p>

## Descarga

El APK firmado está en la página de [Releases](https://github.com/carlosperezco/PintaCastMobile/releases/latest)
(`PintaCastMobile-X.Y.Z-release.apk`). Android 7.0 o posterior. Para instalarlo, permita al navegador o
al gestor de archivos *instalar aplicaciones desconocidas* cuando Android lo pida.

## Privacidad: lo mínimo indispensable

Sin cuentas, nube, telemetría ni publicidad. PintaCast Mobile solo se comunica con aparatos de su red local.

- **No guarda la cola, el historial ni nada sobre lo que se envía.** Una lista solo se guarda cuando
  usted elige guardarla, en el archivo que usted elige.
- Un archivo solo es accesible mientras está en la cola, por una dirección con un código aleatorio,
  y solo en su red.
- Conserva el último TV elegido y si ya pidió el permiso de notificaciones. El acceso a los archivos
  que usted añade lo concede y gestiona Android.

Permisos: acceso a la red y multidifusión Wi-Fi (para encontrar los televisores), notificaciones y
servicio multimedia en primer plano (controles, y servir los archivos mientras el TV reproduce), y
mantener el aparato activo mientras el TV reproduce.

## Compilar

```bash
git clone --recurse-submodules https://github.com/carlosperezco/PintaCastMobile.git
```

Abra la carpeta en Android Studio (JVM de Gradle 21, NDK y CMake 3.22.1) y ejecútela. El núcleo C++
compartido viene del repositorio [PintaTV](https://github.com/carlosperezco/PintaTV) como submódulo de
git en `external/PintaTV`. APK firmado: ver [ARQUITECTURA.md](ARQUITECTURA.md).

El prefijo interno `vtv` (`vtvcore`, `vtv::`) viene del nombre de trabajo del proyecto, *VirtualTV*.

*DLNA® es una marca de la Digital Living Network Alliance. PintaCast Mobile no está certificado por
DLNA; es compatible con dispositivos UPnP AV / DLNA.*

## El nombre

*Pinta* rinde homenaje a *Chelonoidis abingdonii*, la tortuga gigante de la isla Pinta, en Galápagos.
El logo es la tortuga de PintaTV con la pantalla roja.

## Licencia

[MIT](LICENSE) — Copyright (c) 2026 Carlos N. Perez-Montenegro (DonatellaTech).
Bibliotecas de terceros: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Errores y sugerencias: [issues](https://github.com/carlosperezco/PintaCastMobile/issues) ·
contacto: contacto@donatellatech.com
