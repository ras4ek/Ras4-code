package cat.narezany.margycode.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import cat.narezany.margycode.R
import cat.narezany.margycode.tr
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Permission to use the phone for the agent, shared by the phone_* and margyt_* tools.
 * The person answers a notification the first time; a yes lasts 30 minutes from the last action.
 * The accessibility service keeps a mint sign on screen while that permission is live.
 */
object PhoneControl {
    private const val CHANNEL = "phone_control"
    const val NOTIF = 7001
    private const val GRANT_MS = 30 * 60 * 1000L
    private const val WAIT_SECONDS = 90L

    private class Pending(val id: Long) {
        val latch = CountDownLatch(1)
        @Volatile var allowed = false
    }

    @Volatile private var app: Context? = null
    @Volatile private var grantedUntil = 0L
    @Volatile private var lastAction = 0L
    @Volatile private var pending: Pending? = null
    private val ids = AtomicLong(SystemClock.elapsedRealtime())

    fun init(context: Context) {
        if (app == null) app = context.applicationContext
        ensureChannel()
    }

    fun serviceUp(): Boolean = PhoneService.instance != null

    fun active(): Boolean = SystemClock.elapsedRealtime() < grantedUntil

    fun remainingMinutes(): Int {
        val left = grantedUntil - SystemClock.elapsedRealtime()
        return if (left <= 0) 0 else ((left + 59_999L) / 60_000L).toInt()
    }

    /** Called after an allowed action: the 30 minutes start again from here. */
    fun touch() {
        val now = SystemClock.elapsedRealtime()
        lastAction = now
        grantedUntil = now + GRANT_MS
        PhoneService.setIndicator(true)
    }

    /** Take control back from the agent, or forget the grant when the setting is switched off. */
    fun revoke() {
        grantedUntil = 0L
        lastAction = 0L
        PhoneService.setIndicator(false)
        cancelNotification()
        val p = pending
        if (p != null) {
            pending = null
            p.allowed = false
            p.latch.countDown()
        }
    }

    /**
     * Blocks until the person allows or denies, or until the wait runs out. Returns true when
     * control is already granted or was just granted.
     */
    fun authorize(why: String): Boolean {
        if (active()) {
            touch()
            return true
        }
        val ctx = app ?: return false
        val id = ids.incrementAndGet()
        val p = Pending(id)
        val previous = pending
        pending = p
        if (previous != null) {
            previous.allowed = false
            previous.latch.countDown()
        }
        ensureChannel()
        val reason = why.trim().ifEmpty {
            tr("Агент просит доступ к экрану, чтобы выполнить задачу.", "The agent asks to see the screen to do the task.")
        }
        val detail = tr(
            "Агент хочет видеть экран и нажимать за вас 30 минут или пока вы не заберёте управление.",
            "The agent wants to see the screen and tap for you for 30 minutes, or until you take it back.",
        )
        val intent = Intent(ctx, ConsentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("why", reason)
            .putExtra("request", id)
        val pi = PendingIntent.getActivity(
            ctx, NOTIF, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(tr("Агент просит доступ к телефону", "The agent asks to use the phone"))
            .setContentText(reason)
            .setStyle(Notification.BigTextStyle().bigText(reason + "\n\n" + detail))
            .setPriority(Notification.PRIORITY_HIGH)
            .setCategory(Notification.CATEGORY_CALL)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(NOTIF, notification) }
        // When Ras4.Code is already in front this shows at once; in the background the full-screen
        // notification above brings it up, or waits as a heads-up for the person to tap.
        runCatching { ctx.startActivity(intent) }
        val answered = try {
            p.latch.await(WAIT_SECONDS, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (pending === p) pending = null
        cancelNotification()
        return answered && p.allowed && active()
    }

    /** Called by ConsentActivity as soon as it is on screen. */
    fun shown() {
        cancelNotification()
    }

    fun answer(id: Long, allow: Boolean) {
        val p = pending ?: return
        if (p.id != id) return
        p.allowed = allow
        if (allow) {
            val now = SystemClock.elapsedRealtime()
            lastAction = now
            grantedUntil = now + GRANT_MS
            PhoneService.setIndicator(true)
        }
        cancelNotification()
        p.latch.countDown()
    }

    private fun ensureChannel() {
        val ctx = app ?: return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    tr("Доступ к телефону", "Control of the phone"),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = tr("Агент спрашивает разрешение видеть экран и нажимать", "The agent asks to see the screen and tap")
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }
    }

    private fun cancelNotification() {
        runCatching { app?.getSystemService(NotificationManager::class.java)?.cancel(NOTIF) }
    }
}
