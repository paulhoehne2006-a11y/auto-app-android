package de.autoapp.obd

import android.app.Activity
import android.content.Context
import de.autoapp.obd.data.AndroidStorage
import kotlinx.coroutines.flow.MutableStateFlow
import java.lang.ref.WeakReference

/**
 * Verbindung zwischen der Android-Hülle (MainActivity) und dem gemeinsamen Code:
 * App-Kontext, sichtbare Activity und ob die App gerade im Vordergrund ist.
 */
object AndroidApp {
    @Volatile
    private var ctx: Context? = null
    private var activityRef: WeakReference<Activity>? = null

    /** true, solange eine Activity sichtbar ist (onStart … onStop). */
    internal val foreground = MutableStateFlow(true)

    val context: Context get() = ctx ?: error("AndroidApp.init fehlt")
    val contextOrNull: Context? get() = ctx
    val activity: Activity? get() = activityRef?.get()

    fun init(activity: Activity) {
        ctx = activity.applicationContext
        activityRef = WeakReference(activity)
        AndroidStorage.filesDir = activity.filesDir.absolutePath
    }

    fun onStart(activity: Activity) {
        activityRef = WeakReference(activity)
        foreground.value = true
    }

    fun onStop() {
        foreground.value = false
    }
}
