# Changelog

Formato basado en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/); versionado semántico.

## [1.0.0] — 2026-12-22
- Captura de pantalla en `screenshots/` y en los README.
- Primera versión pública con el nombre **PintaCast Mobile** (paquete `com.donatellatech.pintacastmobile`).
- Logo propio: la tortuga con la pantalla roja.
- El núcleo se toma del submódulo `external/PintaTV` (o de `../PC/core`).
- Firma de la versión release con `keystore.properties` (fuera de git); APK `PintaCastMobile-X.Y.Z-release.apk`.
- README en inglés, español e italiano.

### 0.0.1 — desarrollo (resumen del trabajo previo)
- Primera versión: descubrimiento de TV y receptores DLNA, detección de PintaTV.
- Enviar archivos del teléfono (con sus subtítulos), carpetas en orden natural, enlaces y listas .m3u.
- «Compartir» desde otras apps (archivos y enlaces).
- Cola: reproducir, mover, quitar, vaciar; guardar y abrir como lista .m3u8.
- Modo «controlar»: ver y manejar la cola de otro PintaCast (PC o Android).
- Pistas de audio y subtítulos, tamaño y retraso de subtítulos y velocidad (con PintaTV); temporizador de apagado.
- Controles en la notificación y en la pantalla de bloqueo (Media3 MediaSession).
- Servicio en primer plano mientras el TV reproduce, para seguir sirviendo los archivos con la app cerrada.
- Interfaz en español, inglés e italiano.
