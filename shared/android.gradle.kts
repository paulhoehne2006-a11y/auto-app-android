// Wird nur angewendet, wenn ein Android-SDK vorhanden ist (siehe shared/build.gradle.kts).
// AGP 9.x: Plugin "com.android.kotlin.multiplatform.library", DSL: kotlin { android { ... } }
// (Typ com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget; androidLibrary { } ist deprecated.)
// Die Plugin-Klassen sind ueber das Root-Projekt (alias(...) apply false) auf dem Classpath.
apply(plugin = "com.android.kotlin.multiplatform.library")

configure<org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension> {
    extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget>("android") {
        namespace = "de.autoapp.obd.shared"
        compileSdk = 36
        minSdk = 26
    }
}
