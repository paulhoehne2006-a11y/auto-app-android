import java.util.Properties
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.androidKmpLibrary) apply false
}

// Android nur, wenn settings.gradle.kts das androidApp-Modul eingebunden hat (SDK vorhanden).
val withAndroid = rootProject.findProject(":androidApp") != null
// AGP 9.x: Plugin "com.android.kotlin.multiplatform.library", DSL: kotlin { android { ... } }
if (withAndroid) {
    apply(plugin = "com.android.kotlin.multiplatform.library")
    kotlin.extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget>("android") {
        namespace = "de.autoapp.obd.shared"
        compileSdk = 36
        minSdk = 26
        // Ohne das fehlen Bilder und Schriften (composeResources) in der APK → Absturz beim Start
        androidResources { enable = true }
    }
}

// Konto & Sync: Supabase-Zugang aus supabase.properties (nicht im Repo, Vorlage: supabase.properties.example).
// Fehlt die Datei, baut die App trotzdem – der Konto-Bereich zeigt dann „nicht eingerichtet“.
val syncConfigDir = layout.buildDirectory.dir("generated/syncConfig/kotlin")
val supabaseProps = Properties().apply {
    rootProject.file("supabase.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val generateSyncConfig by tasks.registering {
    val url = supabaseProps.getProperty("supabase.url", "").trim()
    val key = supabaseProps.getProperty("supabase.key", "").trim()
    // Ein Tankerkönig-Schlüssel für alle Nutzer (optional): tankerkoenig.key in supabase.properties oder TANKERKOENIG_KEY
    val fuelKey = (supabaseProps.getProperty("tankerkoenig.key") ?: System.getenv("TANKERKOENIG_KEY") ?: "").trim()
    inputs.property("url", url)
    inputs.property("key", key)
    // Repository, dessen Releases der Update-Knopf prüft (für Forks: -PupdateRepo=besitzer/name)
    val updateRepo = (findProperty("updateRepo") as String?)?.trim().orEmpty().ifEmpty { "tn082k6/auto-app" }
    inputs.property("fuelKey", fuelKey)
    inputs.property("updateRepo", updateRepo)
    outputs.dir(syncConfigDir)
    doLast {
        val f = syncConfigDir.get().file("de/autoapp/obd/sync/SyncConfig.kt").asFile
        f.parentFile.mkdirs()
        f.writeText(
            "package de.autoapp.obd.sync\n\n" +
                "/** Erzeugt aus supabase.properties – nicht von Hand ändern. */\n" +
                "internal object SyncConfig {\n" +
                "    const val URL = \"$url\"\n" +
                "    const val KEY = \"$key\"\n" +
                "    const val TANKERKOENIG = \"$fuelKey\"\n" +
                "    const val UPDATE_REPO = \"$updateRepo\"\n" +
                "}\n"
        )
    }
}

kotlin {
    jvm("desktop")

    listOf(iosX64(), iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        all { languageSettings.optIn("kotlin.time.ExperimentalTime") }
        commonMain.get().kotlin.srcDir(generateSyncConfig)
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.io.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.ktor.network)
            implementation(libs.ktor.client.core) // Update-Prüfung (GitHub-Releases)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }

        // Bluetooth LE (Kable) gibt es nur auf Android + iOS.
        val mobileMain = create("mobileMain") {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.kable.core)
            }
        }
        // Eigene Hierarchie (commonMain → mobileMain → iosMain → iosX64Main …),
        // weil das Default-Template durch dependsOn abgeschaltet ist.
        val iosMain = iosMain.get()
        iosMain.dependsOn(mobileMain)
        iosMain.dependencies { implementation(libs.ktor.client.darwin) }
        listOf("iosX64Main", "iosArm64Main", "iosSimulatorArm64Main").forEach { getByName(it).dependsOn(iosMain) }
        listOf("iosX64Test", "iosArm64Test", "iosSimulatorArm64Test").forEach { getByName(it).dependsOn(commonTest.get()) }
        getByName("desktopMain").dependsOn(commonMain.get())
        getByName("desktopTest").dependsOn(commonTest.get())
        if (withAndroid) {
            getByName("androidMain") {
                dependsOn(mobileMain)
                dependencies {
                    implementation(libs.kotlinx.coroutines.android)
                    implementation(libs.androidx.activity.compose) // Foto- und Dateiauswahl
                    implementation(libs.ktor.client.cio)
                    // Kamera-Scan und Texterkennung über die Google-Play-Dienste (auf dem Gerät, ohne Server)
                    implementation(libs.mlkit.document.scanner)
                    implementation(libs.mlkit.text.recognition)
                }
            }
        }

        getByName("desktopMain") {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.jserialcomm)
                implementation(libs.ktor.client.cio)
            }
        }
    }
}

compose.resources {
    packageOfResClass = "de.autoapp.obd.resources"
}

compose.desktop {
    application {
        mainClass = "de.autoapp.obd.MainKt"
        nativeDistributions {
            // Msi/Exe muss auf einem Windows-PC gebaut werden, Dmg auf dem Mac.
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Dmg)
            packageName = "AutoApp OBD"
            packageVersion = "1.4.0"
            macOS { iconFile.set(project.file("icons/AutoApp.icns")) }
            windows {
                iconFile.set(project.file("icons/AutoApp.ico"))
                menu = true
                shortcut = true
            }
            linux { iconFile.set(project.file("icons/AutoApp.png")) }
        }
    }
}
