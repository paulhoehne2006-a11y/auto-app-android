plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

android {
    namespace = "de.autoapp.obd.android"
    compileSdk = 36
    // Fester Schlüssel für alle Builds (lokal und GitHub). Sonst unterschreibt jeder Build anders und
    // Android verweigert das Update („App nicht installiert“). Die Datei ist nicht im Repo (geheim);
    // GitHub bekommt sie als Secret ANDROID_KEYSTORE_BASE64 (siehe README → Neue Version veröffentlichen).
    val keystore = file("autoapp.keystore")
    if (keystore.exists()) {
        signingConfigs {
            getByName("debug") {
                storeFile = keystore
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: "autoapp"
                keyAlias = "autoapp"
                keyPassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: "autoapp"
            }
        }
    }
    // Optional eine zweite App neben der normalen, z. B. zum Ausprobieren eines Designs:
    // ./gradlew :androidApp:assembleDebug -PappSuffix=docflow  →  de.autoapp.obd.docflow, „Auto App (docflow)“
    val appSuffix = (findProperty("appSuffix") as String?)?.trim()?.takeIf { it.isNotEmpty() }
    defaultConfig {
        applicationId = "de.autoapp.obd" + (appSuffix?.let { ".$it" } ?: "")
        manifestPlaceholders["appLabel"] = if (appSuffix != null) "Auto App ($appSuffix)" else "Auto App"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "1.3.2"
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
}
