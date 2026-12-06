# BridgeLauncher v2

Launcher HOME para Android TV / TV Box (probado en Z8 MAX · Allwinner apollo · Android 12) que permite autoejecutar cualquier aplicación instalada al encender el equipo.

## Novedades v2
- **Control Activo / Inactivo:** guardado en `SharedPreferences`. Si está activo abre la app elegida tras la espera configurada; si está inactivo abre el launcher original (`com.google.android.tvlauncher`).
- **Selector dinámico de app:** lista todas las apps instaladas (Android TV / Leanback y móviles) con ícono y paquete, navegable con el D-Pad.
- **Preconfiguración asistida:** detecta si BridgeLauncher es el launcher HOME predeterminado; si no lo es, permite aplicarlo vía `su`/root o abrir el selector nativo del sistema en 2 clics.
- **Interfaz para televisor + panel de información:** diseño oscuro legible a distancia con modelo del equipo, versión de Android, IP local (para ADB) y accesos rápidos a Probar app, Launcher original, Ajustes y Preconfigurar.

## Guía completa de instalación y preconfiguración
Consulta [`MANUAL_PRECONFIGURACION.txt`](MANUAL_PRECONFIGURACION.txt) en la raíz del proyecto.

## Compilar
```powershell
.\gradlew.bat assembleDebug      # Windows
./gradlew assembleDebug          # Linux / macOS
```

APK generados:
- `app/build/outputs/apk/debug/BridgeLauncher-debug.apk`
- `app/build/outputs/apk/release/BridgeLauncher-release.apk`
