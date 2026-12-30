package cat.narezany.margycode.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import cat.narezany.margycode.R
import cat.narezany.margycode.Ras4App
import cat.narezany.margycode.tr
import cat.narezany.margycode.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val WORK_CHANNEL = "work"
private const val WORK_NOTIF = 1

private fun notice(context: Context, busy: Boolean): Notification {
    val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val title = if (busy) tr("Модель отвечает", "The model is answering")
        else tr("Ras4.Code работает в фоне", "Ras4.Code is running in the background")
    val text = if (busy) tr("Ответ продолжится с выключенным экраном", "The answer continues with the screen off")
        else tr("Движок готов, можно вернуться в приложение", "The engine is ready, come back any time")
    return Notification.Builder(context, WORK_CHANNEL)
        .setSmallIcon(R.drawable.ic_launcher_monochrome)
        .setContentTitle(title)
        .setContentText(text)
        .setContentIntent(open)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .build()
}

/**
 * A sticky foreground service that keeps the process, and opencode inside it, alive while the
 * screen is off or the app is in the background. The notification says whether a model is
 * writing right now. When Android restarts the service after killing the process, it brings
 * opencode back with the environment saved on disk so the app can reconnect.
 */
class EngineService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(WORK_CHANNEL, tr("Работа в фоне", "Background work"), NotificationManager.IMPORTANCE_LOW))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        on = true
        val n = notice(this, working)
        if (Build.VERSION.SDK_INT >= 29) startForeground(WORK_NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(WORK_NOTIF, n)
        val app = application as? Ras4App
        if (app != null && !app.engine.running) {
            scope.launch {
                runCatching { app.engine.start() }
                if (app.engine.running) runCatching {
                    getSystemService(NotificationManager::class.java).notify(WORK_NOTIF, notice(this@EngineService, working))
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        on = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile private var on = false
        @Volatile private var working = false

        /** Starts the sticky foreground service (idempotent). */
        fun start(context: Context) {
            if (on) return
            on = true
            runCatching { context.startForegroundService(Intent(context, EngineService::class.java)) }
        }

        /** Updates the notification: a model is answering or the engine is just staying awake. */
        fun setBusy(context: Context, busy: Boolean) {
            val changed = working != busy
            working = busy
            if (!on) {
                if (busy) start(context)
                return
            }
            if (changed) runCatching {
                context.getSystemService(NotificationManager::class.java).notify(WORK_NOTIF, notice(context, busy))
            }
        }

        fun stop(context: Context) {
            on = false
            working = false
            runCatching { context.stopService(Intent(context, EngineService::class.java)) }
        }
    }
}
