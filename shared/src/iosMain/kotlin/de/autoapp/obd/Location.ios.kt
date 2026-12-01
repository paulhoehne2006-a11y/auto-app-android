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
import platform.CoreLocation.CLGeocoder
import platform.CoreLocation.CLPlacemark
import platform.CoreLocation.kCLDistanceFilterNone
import platform.CoreLocation.kCLLocationAccuracyHundredMeters
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.NSBundle
import platform.Foundation.NSError
import platform.darwin.NSObject
import kotlin.coroutines.resume

@OptIn(ExperimentalForeignApi::class)
private class IosLocationProvider : LocationProvider {
    private val manager = CLLocationManager()
    private var onAuth: (() -> Unit)? = null
    private var onLocation: ((LocationResult) -> Unit)? = null
    private var fix: TimedFix? = null
    private var mode = Tracking.OFF
    override val lastFix: TimedFix? get() = fix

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
            fix = TimedFix(lat, lon, acc, (loc.timestamp.timeIntervalSince1970 * 1000).toLong())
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

    override val backgroundAllowed: Boolean get() = manager.authorizationStatus == kCLAuthorizationStatusAuthorizedAlways

    override fun setTracking(mode: Tracking) {
        if (mode == this.mode) return
        val s = manager.authorizationStatus
        val allowed = s == kCLAuthorizationStatusAuthorizedAlways || s == kCLAuthorizationStatusAuthorizedWhenInUse
        when (mode) {
            Tracking.DRIVING, Tracking.STANDBY -> {
                if (!allowed) return
                if (backgroundModeEnabled) manager.allowsBackgroundLocationUpdates = true
                manager.pausesLocationUpdatesAutomatically = false
                manager.showsBackgroundLocationIndicator = false
                // Nicht stoppen und neu starten: einmal laufende Ortung darf im Hintergrund weiterlaufen
                // (auch mit „Beim Verwenden“), ein Neustart aus dem Hintergrund bräuchte „Immer“.
                if (mode == Tracking.DRIVING) {
                    manager.desiredAccuracy = kCLLocationAccuracyBest
                    manager.distanceFilter = 10.0
                } else {
                    manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
                    manager.distanceFilter = 200.0
                }
                manager.stopMonitoringSignificantLocationChanges()
                manager.startUpdatingLocation()
            }
            Tracking.WAITING -> {
                manager.stopUpdatingLocation()
                manager.desiredAccuracy = kCLLocationAccuracyBest
                manager.distanceFilter = kCLDistanceFilterNone
                if (s == kCLAuthorizationStatusAuthorizedAlways) manager.startMonitoringSignificantLocationChanges()
            }
            Tracking.OFF -> {
                manager.stopUpdatingLocation()
                manager.stopMonitoringSignificantLocationChanges()
                manager.desiredAccuracy = kCLLocationAccuracyBest
                manager.distanceFilter = kCLDistanceFilterNone
            }
        }
        this.mode = mode
    }

    private val geocoder = CLGeocoder()

    override suspend fun address(lat: Double, lon: Double): String? = withTimeoutOrNull(10_000) {
        suspendCancellableCoroutine<String?> { cont ->
            geocoder.reverseGeocodeLocation(CLLocation(latitude = lat, longitude = lon)) { marks, _ ->
                val p = marks?.firstOrNull() as? CLPlacemark
                val street = listOfNotNull(p?.thoroughfare, p?.subThoroughfare).joinToString(" ")
                val text = listOfNotNull(street.ifEmpty { null }, p?.locality).joinToString(", ").ifEmpty { null }
                if (cont.isActive) cont.resume(text)
            }
        }
    }

    override suspend fun current(): LocationResult {
        // Laufende Ortung: frische Position ist schon da
        if (mode == Tracking.DRIVING || mode == Tracking.STANDBY) {
            fix?.takeIf { nowMs() - it.timeMs < 30_000 }?.let { return LocationResult.Ok(it.lat, it.lon, it.accuracyM) }
        }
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

private fun nowMs(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()

@Composable
actual fun rememberLocationProvider(): LocationProvider = remember { IosLocationProvider() }
