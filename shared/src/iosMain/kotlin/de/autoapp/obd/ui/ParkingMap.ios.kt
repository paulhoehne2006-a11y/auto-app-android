package de.autoapp.obd.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreLocation.CLLocationCoordinate2DMake
import platform.MapKit.MKCoordinateRegionMakeWithDistance
import platform.MapKit.MKMapView
import platform.MapKit.MKPointAnnotation
import platform.UIKit.UIUserInterfaceStyle

/** Apple Karten mit Stecknadel „Mein Auto“. Im Vollbild auch der eigene Standort. */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun ParkingMap(lat: Double, lon: Double, modifier: Modifier, interactive: Boolean) {
    val dark = colors().isDark
    UIKitView(
        factory = {
            MKMapView().apply {
                zoomEnabled = interactive
                scrollEnabled = interactive
                rotateEnabled = interactive
                pitchEnabled = interactive
                showsCompass = interactive
                showsUserLocation = interactive
                userInteractionEnabled = interactive
            }
        },
        update = { map ->
            // Vollbild liegt in einem eigenen Fenster: Hell/Dunkel wie die App
            map.overrideUserInterfaceStyle = if (dark) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight
            val center = CLLocationCoordinate2DMake(lat, lon)
            map.removeAnnotations(map.annotations.filterIsInstance<MKPointAnnotation>())
            map.addAnnotation(MKPointAnnotation().apply {
                setCoordinate(center)
                setTitle("Mein Auto")
            })
            val meters = if (interactive) 600.0 else 400.0
            map.setRegion(MKCoordinateRegionMakeWithDistance(center, meters, meters), animated = false)
        },
        modifier = modifier,
        properties = UIKitInteropProperties(
            interactionMode = if (interactive) UIKitInteropInteractionMode.NonCooperative else null,
            isNativeAccessibilityEnabled = false,
        ),
    )
}
