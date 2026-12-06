plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ============================================================
//  App de inicio POR DEFECTO (se puede cambiar desde la propia app
//  o por ADB; ver MANUAL_PRECONFIGURACION.txt).
// ============================================================
val defaultTargetPackage = "com.lite.fczx".removePrefix("package:").trim()
val originalLauncherPackage = "com.google.android.tvlauncher"
val originalLauncherActivity = "com.google.android.tvlauncher.MainActivity"

android {
    namespace = "com.bridge.launcher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.bridge.launcher"
        minSdk = 23
        targetSdk = 34
        versionCode = 3
        versionName = "2.1"

        manifestPlaceholders["targetPackage"] = defaultTargetPackage
        manifestPlaceholders["originalLauncherPackage"] = originalLauncherPackage

        resValue("string", "default_target_package", defaultTargetPackage)
        resValue("string", "original_launcher_package", originalLauncherPackage)
        resValue("string", "original_launcher_activity", originalLauncherActivity)
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Firmado con la clave debug para que assembleRelease genere un APK
            // instalable directamente por ADB (uso privado en el TV Box).
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

// Nombre de los APK generados: BridgeLauncher-debug.apk / BridgeLauncher-release.apk
base {
    archivesName.set("BridgeLauncher")
}
