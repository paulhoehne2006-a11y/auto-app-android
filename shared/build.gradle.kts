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
if (withAndroid) apply(from = "android.gradle.kts")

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
            packageVersion = "1.0.0"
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
