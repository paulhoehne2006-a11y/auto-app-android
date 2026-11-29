package de.autoapp.obd

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLAuthorizationStatusRestricted
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.Foundation.NSBundle
import platform.Foundation.NSError
import platform.darwin.NSObject
import kotlin.coroutines.resume

@OptIn(ExperimentalForeignApi::class)
private class IosLocationProvider : LocationProvider {
    private val manager = CLLocationManager()
    private var onAuth: (() -> Unit)? = null
    private var onLocation: ((LocationResult) -> Unit)? = null

    private val delegate = object : NSObject(), CLLocationManagerDelegateProtocol {
        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
            if (manager.authorizationStatus != kCLAuthorizationStatusNotDetermined) {
                onAuth?.also { onAuth = null }?.invoke()
            }
        }

        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            val loc = didUpdateLocations.lastOrNull() as? CLLocation ?: return
            val (lat, lon) = loc.coordinate.useContents { latitude to longitude }
            val acc = loc.horizontalAccuracy.takeIf { it >= 0 }
            onLocation?.also { onLocation = null }?.invoke(LocationResult.Ok(lat, lon, acc))
        }

        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
            onLocation?.also { onLocation = null }
                ?.invoke(LocationResult.Unavailable("Standort konnte nicht ermittelt werden."))
        }
    }

    /** Nur setzen, wenn Info.plist den Hintergrundmodus „location“ hat, sonst stürzt iOS die App ab. */
    private val backgroundModeEnabled: Boolean =
        (NSBundle.mainBundle.objectForInfoDictionaryKey("UIBackgroundModes") as? List<*>)?.contains("location") == true

    init {
        manager.delegate = delegate
        manager.desiredAccuracy = kCLLocationAccuracyBest
    }

    /** „Immer erlauben“, damit der Parkplatz auch mit dem Handy in der Tasche gespeichert wird. */
    override fun requestBackgroundAccess() {
        val s = manager.authorizationStatus
        if (s == kCLAuthorizationStatusAuthorizedWhenInUse || s == kCLAuthorizationStatusNotDetermined) {
            manager.requestAlwaysAuthorization()
        }
    }

    override suspend fun current(): LocationResult {
        if (manager.authorizationStatus == kCLAuthorizationStatusNotDetermined) {
            withTimeoutOrNull(60_000) {
                suspendCancellableCoroutine<Unit> { cont ->
                    onAuth = { if (cont.isActive) cont.resume(Unit) }
                    cont.invokeOnCancellation { onAuth = null }
                    manager.requestWhenInUseAuthorization()
                }
            }
        }
        val status = manager.authorizationStatus
        if (status == kCLAuthorizationStatusDenied || status == kCLAuthorizationStatusRestricted) return LocationResult.Denied
        if (status != kCLAuthorizationStatusAuthorizedWhenInUse && status != kCLAuthorizationStatusAuthorizedAlways) {
            return LocationResult.Denied
        }
        // Im Hintergrund (App vom Adapter geweckt) darf die Ortung nur mit diesem Schalter laufen
        if (backgroundModeEnabled) manager.allowsBackgroundLocationUpdates = true
        return withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine<LocationResult> { cont ->
                onLocation = { if (cont.isActive) cont.resume(it) }
                cont.invokeOnCancellation { onLocation = null }
                manager.requestLocation()
            }
        } ?: LocationResult.Unavailable("Standort konnte nicht ermittelt werden (Zeitüberschreitung).")
    }
}

@Composable
actual fun rememberLocationProvider(): LocationProvider = remember { IosLocationProvider() }
