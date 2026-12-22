# PintaCast Mobile — Arquitectura

Paquete: `com.donatellatech.pintacastmobile`. Estado: **1.0.0**.

Transmisor de DonatellaTech para móviles y tabletas: envía vídeo, música, imágenes y enlaces a
cualquier TV o receptor DLNA de la red, y con **PintaTV** permite además elegir pistas, ajustar
los subtítulos y la velocidad, y compartir la cola con otros PintaCast.

Estado: **0.0.1 (primera versión de prueba)**.

## Qué hace

- **Enviar:** archivos del teléfono (vídeo, música, imágenes, con sus subtítulos .srt/.vtt/.ass),
  una **carpeta** entera en orden natural (episodio 2 antes que 10, con subcarpetas), **enlaces**
  y listas **.m3u / .m3u8**. También desde **«Compartir»** en la galería, el explorador o el navegador.
- **Controlar:** si el TV reproduce la cola de otro PintaCast (PC o Android), la lista muestra
  «Cola de …» y todo se aplica a esa cola (añadir, quitar, mover, elegir, anterior/siguiente).
- **Cola:** tocar para reproducir, arrastrar el asa para mover, deslizar para quitar. Con PintaTV
  solo avanza cuando el vídeo termina de verdad.
- **Notificación y pantalla de bloqueo:** pausa, anterior/siguiente y barra de tiempo (MediaSession).
- **Ajustes de la sesión** (con PintaTV): tamaño y retraso de subtítulos y velocidad.
  **Temporizador de apagado** con cualquier TV. Nada de esto se guarda.

## Diseño

```
Kotlin (app)                                         C++ (libpintacast.so)
┌────────────────────────────────┐  SenderNative   ┌───────────────────────────────────┐
│ MainActivity  (pantalla)       │ ──────────────► │ jni_sender.cpp                    │
│ MediaImport   (archivos,       │  órdenes        │  · vtv::sender::Sender            │
│   carpetas, .m3u, compartir)   │                 │    (el mismo núcleo que en PC)    │
│ SenderEngine  (estado, hilos)  │ ◄────────────── │  · ContentSource: lee content://  │
│ PlaybackService + RemotePlayer │  SenderListener │    pidiendo el descriptor a Kotlin│
│   (MediaSession, notificación) │  JSON + openFd  └───────────────────────────────────┘
└────────────────────────────────┘
```

- **El núcleo es el de PC** (biblioteca `vtvsender`): descubrimiento, control DLNA, canal con
  PintaTV, servidor de archivos con rangos, cola y cola compartida. Viene del repositorio de
  PintaTV como submódulo de git (`external/PintaTV`); no se copia.
- **Archivos:** Android no da rutas, da direcciones `content://`. El núcleo las lee con
  `ContentSource`, que pide el descriptor a Kotlin (`openFd`) la primera vez que el TV pide el
  archivo: solo quedan abiertos los que se reproducen. Los archivos elegidos o la carpeta guardan
  el permiso de lectura (`takePersistableUriPermission`). Los compartidos se abren al recibirlos,
  porque su permiso es temporal.
- **Hilos:** los avisos del núcleo llegan en su hilo; `SenderEngine` los pasa al hilo principal.
  Las órdenes solo se encolan: la interfaz nunca espera a la red.
- **Servicio:** `PlaybackService` (MediaSessionService de Media3) mantiene vivo el núcleo con la app
  cerrada, para seguir sirviendo el vídeo. Media3 lo pone en primer plano mientras el TV reproduce.
  Mientras el TV reproduce o está en pausa, se mantienen la wifi y el procesador despiertos
  (`WifiLock`, `WakeLock` con límite de 6 h). Al cerrar la app sin nada en reproducción, termina.
- **MulticastLock:** sin él, muchos teléfonos descartan el multicast de SSDP y no se ve ningún TV.

## Qué guarda

- `last_device`: el último TV elegido, para volver a elegirlo solo.
- `asked_notifications`: si ya se pidió el permiso de notificaciones.
- Los permisos de lectura de los archivos y carpetas que el usuario añadió (los gestiona Android).

No guarda historial, ni la cola, ni ajustes de reproducción.

## Abrir y compilar

1. Clonar con el núcleo: `git clone --recurse-submodules https://github.com/carlosperezco/PintaCastMobile.git`
   (o, en el espacio de trabajo local, basta con que exista `../PC/core`).
2. Android Studio → *Open* → la carpeta del proyecto.
3. Núcleo: Gradle usa, por orden, la propiedad `vtvCoreDir`, el submódulo `external/PintaTV/core`
   o la carpeta `../PC/core`.
4. Si Android Studio pregunta por la JVM de Gradle, elegir **JVM 21** (Gradle 8.11.1 no funciona con la 25).
5. *Run* en el teléfono, o *Build → Build APK(s)*.

### APK firmado
- Crear `keystore.properties` en la raíz (está en `.gitignore`), igual que en PintaTV Mobile.
- `gradlew assembleRelease` → `app/build/outputs/apk/release/PintaCastMobile-1.0.0-release.apk`.
- La versión se cambia en `appVersion` (y `versionCode`) de `app/build.gradle.kts`.

## Licencias

| Biblioteca | Uso | Licencia |
|---|---|---|
| AndroidX Core, RecyclerView | Utilidades e interfaz | Apache 2.0 |
| AndroidX Media3 (session, common) | Notificación y controles del sistema | Apache 2.0 |
| Guava (dependencia de Media3) | — | Apache 2.0 |
| Iconos de Material Design | Botones | Apache 2.0 |
| vtvcore, vtvsender (este proyecto) | Núcleo | MIT |

## Icono

La tortuga de PintaTV con la pantalla roja. Se genera con `python3 PC/tools/logo/gen.py <carpeta> --cast`
(en el repositorio de PintaTV), de donde salen `res/drawable/ic_launcher_foreground.xml`, los PNG de
`mipmap-*` y `store/icon-512.png`.
