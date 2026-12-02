package de.autoapp.obd

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

private class AndroidNotifier(private val ctx: Context, private val ask: () -> Unit) : Notifier {
    override fun requestPermission() { if (Build.VERSION.SDK_INT >= 33) ask() }

    override fun notify(id: String, title: String, body: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm?.getNotificationChannel(CHANNEL) == null) {
            nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Auto", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(smallIcon(ctx))
            .setColor(0xFF818CF8.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(id.hashCode(), n) } catch (_: SecurityException) { /* nicht erlaubt */ }
    }

    companion object { const val CHANNEL = "auto" }
}

@Composable
actual fun rememberNotifier(): Notifier {
    val ctx = LocalContext.current.applicationContext
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return remember { AndroidNotifier(ctx) { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) } }
}
