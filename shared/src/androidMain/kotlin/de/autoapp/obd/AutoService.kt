package de.autoapp.obd

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Hält die App am Leben, solange sie aufs Auto wartet oder verbunden ist (Android beendet Apps im
 * Hintergrund sonst nach kurzer Zeit). Zeigt eine ruhige, dauerhafte Mitteilung. Mehr macht der Dienst nicht:
 * Verbinden, Auslesen und Orten laufen im gemeinsamen Code weiter.
 */
class AutoService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = intent?.getStringExtra(EXTRA_TEXT) ?: lastText
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE.takeIf { Build.VERSION.SDK_INT >= 29 } ?: 0
        if (Build.VERSION.SDK_INT >= 29 && hasLocation(this)) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        val n = notification(this, text)
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, n, types)
        } catch (e: Exception) {
            // z. B. Standort nicht erlaubt: dann nur als „verbundenes Gerät“ (muss klappen, sonst beendet Android die App)
            trace("AutoService: Vordergrund mit Standort ging nicht (${e.message})")
            try {
                val basic = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE.takeIf { Build.VERSION.SDK_INT >= 29 } ?: 0
                ServiceCompat.startForeground(this, NOTIFICATION_ID, n, basic)
            } catch (e2: Exception) {
                trace("AutoService: Start im Vordergrund nicht erlaubt (${e2.message})")
                running = false
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // App weggewischt: ohne Oberfläche läuft nichts mehr, also auch keine Mitteilung stehen lassen
        stopSelf()
    }

    companion object {
        private const val CHANNEL = "auto_hintergrund"
        private const val NOTIFICATION_ID = 4711
        private const val EXTRA_TEXT = "text"
        @Volatile private var running = false
        @Volatile private var lastText = "Wartet aufs Auto"

        private fun hasLocation(ctx: Context) =
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Startet den Dienst (nur aus dem Vordergrund erlaubt) oder ändert nur den Text der Mitteilung. */
        fun show(ctx: Context, text: String) {
            lastText = text
            if (running) {
                runCatching { ctx.getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(ctx, text)) }
                return
            }
            if (!AndroidApp.foreground.value) return
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, AutoService::class.java).putExtra(EXTRA_TEXT, text))
                running = true
            } catch (e: Exception) {
                trace("AutoService: Start fehlgeschlagen (${e.message})")
            }
        }

        fun hide(ctx: Context) {
            if (!running) return
            running = false
            runCatching { ctx.stopService(Intent(ctx, AutoService::class.java)) }
        }

        private fun notification(ctx: Context, text: String): Notification {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26 && nm?.getNotificationChannel(CHANNEL) == null) {
                nm?.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Verbindung zum Auto", NotificationManager.IMPORTANCE_MIN).apply {
                        description = "Hält die App bereit, damit sie sich mit dem Adapter verbindet und den Parkplatz merkt."
                        setShowBadge(false)
                    }
                )
            }
            val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
                PendingIntent.getActivity(ctx, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            return NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(smallIcon(ctx))
                .setContentTitle(text)
                .setContentText("Auto App bleibt bereit")
                .setContentIntent(open)
                .setOngoing(true)
                .setSilent(true)
                .setColor(0xFF818CF8.toInt())
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .build()
        }
    }
}

/** Eigenes Mitteilungs-Symbol aus der App (Auto), sonst ein System-Symbol. */
internal fun smallIcon(ctx: Context): Int =
    ctx.resources.getIdentifier("ic_stat_auto", "drawable", ctx.packageName).takeIf { it != 0 } ?: android.R.drawable.ic_dialog_info
