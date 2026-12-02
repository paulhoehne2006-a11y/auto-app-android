package de.autoapp.obd.android

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import org.json.JSONObject
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Homescreen-Widget: Reichweite, Tank und wo das Auto steht – im ruhigen Anthrazit-Look der App.
 * Die App schreibt widget.json (siehe publishWidget), das Widget liest nur.
 */
class AutoWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = render(context)
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    private fun render(ctx: Context): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_auto)
        val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        v.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
        val json = runCatching { JSONObject(File(ctx.filesDir, "widget.json").readText()) }.getOrNull() ?: return v

        json.optString("name").takeIf { it.isNotBlank() }?.let { v.setTextViewText(R.id.widget_name, it) }
        val range = json.optInt("rangeKm", -1)
        v.setTextViewText(R.id.widget_range, if (range >= 0) "$range km" else "– km")
        val low = json.optBoolean("lowRange", false)
        val fuelPct = json.optInt("fuelPct", -1)
        val fuelL = json.optDouble("fuelL", Double.NaN)
        v.setTextViewText(
            R.id.widget_range_label,
            listOfNotNull("Reichweite", fuelPct.takeIf { it >= 0 }?.let { "Tank $it %" }).joinToString(" · "),
        )
        v.setViewVisibility(R.id.widget_fuel, if (low) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.widget_fuel_warn, if (low) View.VISIBLE else View.GONE)
        val pct = fuelPct.coerceAtLeast(0)
        v.setProgressBar(R.id.widget_fuel, 100, pct, false)
        v.setProgressBar(R.id.widget_fuel_warn, 100, pct, false)

        val status = when {
            json.has("warning") -> "⚠ " + json.optString("warning")
            json.has("drivingSince") -> "Unterwegs seit " + time(json.optString("drivingSince"))
            json.has("parkedSince") -> {
                val where = json.optString("parkAddress").takeIf { it.isNotBlank() } ?: "Parkplatz"
                "$where · seit ${time(json.optString("parkedSince"))}"
            }
            !fuelL.isNaN() -> "%.1f l im Tank".format(java.util.Locale.GERMANY, fuelL)
            else -> "Antippen zum Öffnen"
        }
        v.setTextViewText(R.id.widget_status, status)
        return v
    }

    /** „14:02“ heute, „gestern 18:30“, sonst „Mo. 02.12.“ */
    private fun time(iso: String): String = runCatching {
        val t = LocalDateTime.parse(iso.take(19))
        val today = LocalDate.now()
        when {
            t.toLocalDate() == today -> t.format(DateTimeFormatter.ofPattern("HH:mm"))
            t.toLocalDate() == today.minusDays(1) -> "gestern " + t.format(DateTimeFormatter.ofPattern("HH:mm"))
            Duration.between(t, LocalDateTime.now()).toDays() < 7 ->
                t.format(DateTimeFormatter.ofPattern("EE dd.MM.", java.util.Locale.GERMANY))
            else -> t.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        }
    }.getOrDefault(iso)
}
