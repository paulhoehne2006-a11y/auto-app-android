package de.autoapp.obd

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

@Composable
actual fun rememberLocationProvider(): LocationProvider {
    val context = LocalContext.current
    val pending = remember { arrayOfNulls<CompletableDeferred<Boolean>>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        pending[0]?.complete(result.values.any { it })
        pending[0] = null
    }
    val launcherState = rememberUpdatedState(launcher)
    return remember(context) {
        object : LocationProvider {
            private fun granted() =
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

            override suspend fun current(): LocationResult {
                if (!granted()) {
                    val d = CompletableDeferred<Boolean>()
                    pending[0] = d
                    launcherState.value.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    )
                    if (!d.await()) return LocationResult.Denied
                }
                return try {
                    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                        .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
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
                    }
                    if (loc == null) {
                        @Suppress("MissingPermission")
                        loc = providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
                    }
                    if (loc == null) LocationResult.Unavailable("Standort konnte nicht ermittelt werden.")
                    else LocationResult.Ok(loc.latitude, loc.longitude, if (loc.hasAccuracy()) loc.accuracy.toDouble() else null)
                } catch (e: SecurityException) {
                    LocationResult.Denied
                } catch (e: Exception) {
                    LocationResult.Unavailable("Standort konnte nicht ermittelt werden.")
                }
            }
        }
    }
}
