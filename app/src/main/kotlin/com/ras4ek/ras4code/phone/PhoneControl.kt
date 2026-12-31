package com.ras4ek.ras4code.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.ras4ek.ras4code.R
import com.ras4ek.ras4code.tr
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared permission gate for the phone_* and margyt_* tools. The first request opens a
 * confirmation screen; a yes lasts 30 minutes after the most recent action, and the
 * accessibility service keeps a mint "take control back" sign on screen while it lasts.
 */
object PhoneControl {
    private const val CHANNEL_ID = "phone_control"
    const val NOTIF = 7001
    private const val GRANT_WINDOW_MS = 30 * 60 * 1000L
    private const val ANSWER_TIMEOUT_SEC = 90L

    private class Request(val id: Long) {
        val finished = CountDownLatch(1)
        @Volatile var granted = false
    }

    @Volatile private var context: Context? = null
    @Volatile private var validUntil = 0L
    @Volatile private var lastActionAt = 0L
    @Volatile private var waiting: Request? = null
    private val counter = AtomicLong(SystemClock.elapsedRealtime())

    fun init(ctx: Context) {
        if (context == null) context = ctx.applicationContext
        createChannel()
    }

    fun serviceUp(): Boolean = PhoneService.instance != null

    fun active(): Boolean = SystemClock.elapsedRealtime() < validUntil

    fun remainingMinutes(): Int {
        val left = validUntil - SystemClock.elapsedRealtime()
        return if (left <= 0L) 0 else ((left + 59_999L) / 60_000L).toInt()
    }

    /** Extends the grant after an allowed action, so a long task stays covered while it runs. */
    fun touch() {
        val now = SystemClock.elapsedRealtime()
        lastActionAt = now
        validUntil = now + GRANT_WINDOW_MS
        PhoneService.setIndicator(true)
    }

    /** Ends the agent's control immediately or forgets it when the setting is turned off. */
    fun revoke() {
        validUntil = 0L
        lastActionAt = 0L
        PhoneService.setIndicator(false)
        dropNotification()
        waiting?.let { old ->
            waiting = null
            old.granted = false
            old.finished.countDown()
        }
    }

    /**
     * Waits for the person's answer. Returns true right away when control is already active,
     * or after they allow the request; false when they deny, dismiss it or do not answer in time.
     */
    fun authorize(why: String): Boolean {
        if (active()) {
            touch()
            return true
        }
        val ctx = context ?: return false
        val request = Request(counter.incrementAndGet())
        waiting?.let { previous ->
            previous.granted = false
            previous.finished.countDown()
        }
        waiting = request
        createChannel()

        val reason = why.trim().ifEmpty {
            tr("Агент просит доступ к экрану, чтобы выполнить задачу.", "The agent asks to see the screen to do the task.")
        }
        val explanation = tr(
            "Агент хочет видеть экран и нажимать за вас 30 минут или пока вы не заберёте управление.",
            "The agent wants to see the screen and tap for you for 30 minutes, or until you take it back.",
        )
        val prompt = Intent(ctx, ConsentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("why", reason)
            .putExtra("request", request.id)
        val pendingIntent = PendingIntent.getActivity(
            ctx,
            NOTIF,
            prompt,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val note = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(tr("Агент просит доступ к телефону", "The agent asks to use the phone"))
            .setContentText(reason)
            .setStyle(Notification.BigTextStyle().bigText("$reason\n\n$explanation"))
            .setPriority(Notification.PRIORITY_HIGH)
            .setCategory(Notification.CATEGORY_CALL)
            .setFullScreenIntent(pendingIntent, true)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { notificationManager(ctx)?.notify(NOTIF, note) }
        // In the foreground this opens immediately; in the background the full-screen intent
        // brings it up when Android allows it, otherwise the heads-up stays for the person to tap.
        runCatching { ctx.startActivity(prompt) }

        val answered = try {
            request.finished.await(ANSWER_TIMEOUT_SEC, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (waiting === request) waiting = null
        dropNotification()
        return answered && request.granted && active()
    }

    /** Called by ConsentActivity when the question is actually visible. */
    fun shown() {
        dropNotification()
    }

    fun answer(id: Long, allow: Boolean) {
        val request = waiting ?: return
        if (request.id != id) return
        request.granted = allow
        if (allow) {
            val now = SystemClock.elapsedRealtime()
            lastActionAt = now
            validUntil = now + GRANT_WINDOW_MS
            PhoneService.setIndicator(true)
        }
        dropNotification()
        request.finished.countDown()
    }

    private fun notificationManager(ctx: Context): NotificationManager? =
        ctx.getSystemService(NotificationManager::class.java)

    private fun createChannel() {
        val ctx = context ?: return
        val manager = notificationManager(ctx) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            tr("Доступ к телефону", "Control of the phone"),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = tr("Агент спрашивает разрешение видеть экран и нажимать", "The agent asks to see the screen and tap")
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    private fun dropNotification() {
        runCatching { context?.let { notificationManager(it)?.cancel(NOTIF) } }
    }
}
