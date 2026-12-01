plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

android {
    namespace = "de.autoapp.obd.android"
    compileSdk = 36
    defaultConfig {
        applicationId = "de.autoapp.obd"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.3.1"
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
}
