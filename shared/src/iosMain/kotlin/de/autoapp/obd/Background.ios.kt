package de.autoapp.obd

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid

private val foreground: MutableStateFlow<Boolean> by lazy {
    val flow = MutableStateFlow(
        UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateBackground
    )
    val center = NSNotificationCenter.defaultCenter
    center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, NSOperationQueue.mainQueue) { _ -> flow.value = false }
    center.addObserverForName(UIApplicationWillEnterForegroundNotification, null, NSOperationQueue.mainQueue) { _ -> flow.value = true }
    flow
}

actual val appInForeground: StateFlow<Boolean> get() = foreground

actual suspend fun <T> withBackgroundTime(name: String, block: suspend () -> T): T {
    val app = UIApplication.sharedApplication
    var id: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid
    fun end() {
        if (id != UIBackgroundTaskInvalid) {
            app.endBackgroundTask(id)
            id = UIBackgroundTaskInvalid
        }
    }
    id = app.beginBackgroundTaskWithName(name) { end() }
    try {
        return block()
    } finally {
        end()
    }
}
