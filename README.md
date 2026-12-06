# BridgeLauncher v2.2

Launcher HOME para Android TV / TV Box (probado en Z8 MAX · Allwinner apollo · Android 12) que permite autoejecutar cualquier aplicación de consumo al encender el equipo.

## Novedades v2.2
- **Filtro de apps de consumo:** el selector y el cajón integrado muestran únicamente aplicaciones de consumo y de terceros (YouTube, Xuper, Netflix, apps instaladas por el usuario, etc.), ocultando las apps internas del sistema.
- **Control Activo / Inactivo:** guardado en `SharedPreferences`. Si está activo abre la app elegida tras la espera configurada; si está inactivo abre el launcher original (`com.google.android.tvlauncher`) o el Cajón de apps integrado si aquel está deshabilitado.
- **Preconfiguración asistida:** detecta si BridgeLauncher es el launcher HOME predeterminado; si no lo es, permite aplicarlo vía `su`/root o abrir el selector nativo del sistema en 2 clics.
- **Interfaz para televisor + panel de información:** diseño oscuro legible a distancia (sin recortes en 1080p TV) con modelo del equipo, versión de Android, IP local (para ADB) y accesos rápidos.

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
