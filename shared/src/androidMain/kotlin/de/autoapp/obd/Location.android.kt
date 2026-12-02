package de.autoapp.obd

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Android: Ortung über den LocationManager (ohne Google-Dienste).
 * Laufende Ortung während der Fahrt (GPS), grob im Stand; der Vordergrund-Dienst [AutoService]
 * hält die App dabei wach – so klappt der Parkplatz auch mit dem Handy in der Tasche.
 */
private class AndroidLocationProvider(
    private val context: Context,
    private val askPermission: suspend () -> Boolean,
) : LocationProvider {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    @Volatile private var fix: TimedFix? = null
    private var mode = Tracking.OFF

    override val lastFix: TimedFix? get() = fix

    private val listener = LocationListener { l -> keep(l) }

    private fun keep(l: Location) {
        val acc = if (l.hasAccuracy()) l.accuracy.toDouble() else null
        val old = fix
        // Ungenaue Werte (Funkzelle) überschreiben keinen frischen genauen GPS-Wert
        if (old != null && acc != null && old.accuracyM != null && acc > old.accuracyM * 3 &&
            System.currentTimeMillis() - old.timeMs < 60_000
        ) return
        fix = TimedFix(l.latitude, l.longitude, acc, System.currentTimeMillis())
    }

    private fun granted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun enabled(p: String) = runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    override fun setTracking(mode: Tracking) {
        if (mode == this.mode) return
        this.mode = mode
        runCatching { lm.removeUpdates(listener) }
        when (mode) {
            Tracking.OFF -> AutoService.hide(context)
            Tracking.WAITING -> AutoService.show(context, "Wartet aufs Auto")
            Tracking.STANDBY -> AutoService.show(context, "Adapter verbunden · Motor aus")
            Tracking.DRIVING -> AutoService.show(context, "Fahrt läuft")
        }
        if (!granted() || mode == Tracking.OFF) return
        try {
            when (mode) {
                Tracking.DRIVING -> {
                    if (enabled(LocationManager.GPS_PROVIDER)) {
                        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2_000L, 5f, listener, Looper.getMainLooper())
                    }
                    if (enabled(LocationManager.NETWORK_PROVIDER)) {
                        lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10_000L, 20f, listener, Looper.getMainLooper())
                    }
                }
                Tracking.STANDBY -> if (enabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 30_000L, 50f, listener, Looper.getMainLooper())
                }
                Tracking.WAITING -> lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 60_000L, 200f, listener, Looper.getMainLooper())
                Tracking.OFF -> Unit
            }
        } catch (e: Exception) {
            trace("Ortung: laufende Ortung nicht möglich (${e.message})")
        }
    }

    /** Android: Mit dem Vordergrund-Dienst reicht „Beim Verwenden der App“. */
    override val backgroundAllowed: Boolean get() = true

    override suspend fun address(lat: Double, lon: Double): String? = withTimeoutOrNull(10_000) {
        if (!Geocoder.isPresent()) return@withTimeoutOrNull null
        val geocoder = Geocoder(context, Locale.GERMANY)
        val a = if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<android.location.Address>) {
                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                    }
                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(null)
                    }
                })
            }
        } else {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                runCatching { geocoder.getFromLocation(lat, lon, 1)?.firstOrNull() }.getOrNull()
            }
        } ?: return@withTimeoutOrNull null
        val street = listOfNotNull(a.thoroughfare, a.subThoroughfare).joinToString(" ")
        listOfNotNull(street.ifEmpty { null }, a.locality).joinToString(", ").ifEmpty { null }
    }

    @SuppressLint("MissingPermission")
    override suspend fun current(): LocationResult {
        // Laufende Ortung: frische Position ist schon da
        if (mode == Tracking.DRIVING || mode == Tracking.STANDBY) {
            fix?.takeIf { System.currentTimeMillis() - it.timeMs < 30_000 }?.let { return LocationResult.Ok(it.lat, it.lon, it.accuracyM) }
        }
        if (!granted() && !askPermission()) return LocationResult.Denied
        return try {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { enabled(it) }
            if (providers.isEmpty()) return LocationResult.Unavailable("Standortdienste sind ausgeschaltet.")
            var loc: Location? = null
            if (Build.VERSION.SDK_INT >= 30) {
                for (p in providers) {
                    loc = withTimeoutOrNull(15_000) {
                        suspendCancellableCoroutine<Location?> { cont ->
                            val cancel = android.os.CancellationSignal()
                            cont.invokeOnCancellation { cancel.cancel() }
                            lm.getCurrentLocation(p, cancel, ContextCompat.getMainExecutor(context)) { l ->
                                if (cont.isActive) cont.resume(l)
                            }
                        }
                    }
                    if (loc != null) break
                }
            } else {
                loc = withTimeoutOrNull(15_000) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        val once = object : LocationListener {
                            override fun onLocationChanged(l: Location) {
                                lm.removeUpdates(this)
                                if (cont.isActive) cont.resume(l)
                            }
                        }
                        cont.invokeOnCancellation { lm.removeUpdates(once) }
                        @Suppress("DEPRECATION")
                        lm.requestSingleUpdate(providers.first(), once, Looper.getMainLooper())
                    }
                }
            }
            if (loc == null) loc = providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
            if (loc == null) LocationResult.Unavailable("Standort konnte nicht ermittelt werden.")
            else {
                keep(loc)
                LocationResult.Ok(loc.latitude, loc.longitude, if (loc.hasAccuracy()) loc.accuracy.toDouble() else null)
            }
        } catch (e: SecurityException) {
            LocationResult.Denied
        } catch (e: Exception) {
            LocationResult.Unavailable("Standort konnte nicht ermittelt werden.")
        }
    }
}

@Composable
actual fun rememberLocationProvider(): LocationProvider {
    val context = LocalContext.current.applicationContext
    val pending = remember { arrayOfNulls<CompletableDeferred<Boolean>>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        pending[0]?.complete(result.values.any { it })
        pending[0] = null
    }
    val launcherState = rememberUpdatedState(launcher)
    return remember(context) {
        AndroidLocationProvider(context) {
            val d = CompletableDeferred<Boolean>()
            pending[0] = d
            launcherState.value.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            d.await()
        }
    }
}
