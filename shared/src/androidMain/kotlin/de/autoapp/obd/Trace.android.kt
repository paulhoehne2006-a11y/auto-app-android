package de.autoapp.obd

actual fun trace(message: String) {
    android.util.Log.i("AutoApp", message)
}
