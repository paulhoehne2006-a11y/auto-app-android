package de.autoapp.obd

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import java.io.File

/** Name der Widget-Klasse in der Android-Hülle (androidApp). */
private const val PROVIDER = "de.autoapp.obd.android.AutoWidgetProvider"

/** Legt den Stand als widget.json in den App-Ordner und lässt alle Widgets neu zeichnen. */
actual fun publishWidget(json: String) {
    val ctx = AndroidApp.contextOrNull ?: return
    runCatching {
        File(ctx.filesDir, "widget.json").writeText(json)
        val component = ComponentName(ctx.packageName, PROVIDER)
        val ids = AppWidgetManager.getInstance(ctx).getAppWidgetIds(component)
        if (ids.isEmpty()) return
        ctx.sendBroadcast(
            Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(component)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        )
    }
}
