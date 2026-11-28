rootProject.name = "AutoApp"

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":shared")

// Android wird nur gebaut, wenn ein Android-SDK vorhanden ist
// (ANDROID_HOME gesetzt oder sdk.dir in local.properties).
val localProps = file("local.properties")
val hasAndroidSdk = System.getenv("ANDROID_HOME") != null ||
    (localProps.exists() && localProps.readText().contains("sdk.dir"))
if (hasAndroidSdk) include(":androidApp")
