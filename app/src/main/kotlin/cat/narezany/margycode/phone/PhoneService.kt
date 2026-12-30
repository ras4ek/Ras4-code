package cat.narezany.margycode.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import cat.narezany.margycode.R
import cat.narezany.margycode.tr
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * The accessibility service behind phone_*. It reads the UI tree, sends gestures, takes
 * screenshots and keeps a mint sign over the screen while the agent has control.
 */
class PhoneService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private var indicator: TextView? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        applyIndicator()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        hideIndicator()
        super.onDestroy()
    }

    // ---- overlay sign -------------------------------------------------------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun applyIndicator() {
        if (PhoneService.indicatorWanted && PhoneControl.active()) showIndicator() else hideIndicator()
    }

    private fun showIndicator() {
        if (indicator != null) return
        val tv = TextView(this).apply {
            text = tr("Забрать управление", "Take control back")
            contentDescription = tr("Нажмите, чтобы забрать управление у агента", "Take control back from the agent — tap to take it back")
            setTextColor(Color.parseColor("#00201C"))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#5EEAD4"))
            }
            elevation = dp(4).toFloat()
            setOnClickListener { PhoneControl.revoke() }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(72)
        }
        runCatching {
            getSystemService(WindowManager::class.java).addView(tv, lp)
            indicator = tv
        }
    }

    private fun hideIndicator() {
        val view = indicator ?: return
        indicator = null
        runCatching { getSystemService(WindowManager::class.java).removeViewImmediate(view) }
    }

    // ---- screen -------------------------------------------------------------

    fun screenSize(): Point {
        val p = Point()
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val b = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
                p.set(b.width(), b.height())
            }
        }
        if (p.x <= 0 || p.y <= 0) {
            val dm = resources.displayMetrics
            p.set(dm.widthPixels, dm.heightPixels)
        }
        return p
    }

    private fun <T> onMain(timeoutMs: Long = 5000, fallback: T, block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return try {
                block()
            } catch (_: Throwable) {
                fallback
            }
        }
        val ref = AtomicReference<T>(fallback)
        val latch = CountDownLatch(1)
        main.post {
            try {
                ref.set(block())
            } catch (_: Throwable) {
            } finally {
                latch.countDown()
            }
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return ref.get()
    }

    fun uiTree(): String = onMain(6000, "Screen is not available.") {
        val root = rootInActiveWindow ?: return@onMain "No active window."
        val size = screenSize()
        val sb = StringBuilder()
        sb.append("Screen: ${size.x}x${size.y} (tap/swipe coordinates are these pixels)\n")
        val count = IntArray(1)
        walk(root, 0, sb, count)
        if (count[0] >= 400) sb.append("… cut at 400 nodes\n")
        sb.toString()
    }

    private fun walk(node: AccessibilityNodeInfo, depth: Int, sb: StringBuilder, count: IntArray) {
        if (count[0] >= 400) return
        if (!node.isVisibleToUser) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.width() <= 0 || rect.height() <= 0) return
        count[0]++
        val cls = node.className?.toString()?.substringAfterLast('.') ?: "View"
        if (depth > 0) sb.append("  ".repeat(depth.coerceAtMost(12)))
        sb.append(cls)
        val id = node.viewIdResourceName?.substringAfterLast('/')
        if (!id.isNullOrEmpty()) sb.append(" #").append(id)
        val text = if (node.isPassword) "•••" else node.text?.toString()?.trim()?.replace(Regex("\\s+"), " ")?.take(140)
        if (!text.isNullOrEmpty()) sb.append(" \"").append(text).append('"')
        val desc = node.contentDescription?.toString()?.trim()?.replace(Regex("\\s+"), " ")?.take(140)
        if (!desc.isNullOrEmpty()) sb.append(" about=\"").append(desc).append('"')
        sb.append(" [").append(rect.left).append(',').append(rect.top).append("][")
            .append(rect.right).append(',').append(rect.bottom).append(']')
        val flags = ArrayList<String>()
        if (node.isClickable) flags += "click"
        if (node.isLongClickable) flags += "hold"
        if (node.isEditable) flags += "edit"
        if (node.isFocusable) flags += "focus"
        if (node.isFocused) flags += "focused"
        if (node.isScrollable) flags += "scroll"
        if (node.isCheckable) flags += if (node.isChecked) "checked" else "unchecked"
        if (node.isSelected) flags += "selected"
        if (!node.isEnabled) flags += "disabled"
        if (flags.isNotEmpty()) sb.append(' ').append(flags.joinToString(" "))
        sb.append('\n')
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            walk(child, depth + 1, sb, count)
            if (count[0] >= 400) break
        }
    }

    // ---- gestures -----------------------------------------------------------

    private fun sendGesture(desc: GestureDescription, timeoutMs: Long): Boolean {
        val call = CountDownLatch(1)
        val done = CountDownLatch(1)
        val ok = AtomicBoolean(false)
        main.post {
            try {
                val sent = dispatchGesture(desc, object : GestureResultCallback() {
                    override fun onCompleted(g: GestureDescription?) {
                        ok.set(true)
                        done.countDown()
                    }

                    override fun onCancelled(g: GestureDescription?) {
                        done.countDown()
                    }
                }, main)
                if (!sent) done.countDown()
            } catch (_: Throwable) {
                done.countDown()
            } finally {
                call.countDown()
            }
        }
        call.await(1500, TimeUnit.MILLISECONDS)
        return done.await(timeoutMs, TimeUnit.MILLISECONDS) && ok.get()
    }

    fun tap(x: Int, y: Int, hold: Boolean = false): Boolean {
        val size = screenSize()
        val px = x.coerceIn(0, size.x - 1).toFloat()
        val py = y.coerceIn(0, size.y - 1).toFloat()
        val path = Path().apply { moveTo(px, py) }
        val duration = if (hold) 650L else 60L
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        return sendGesture(g, duration + 4000)
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Int): Boolean {
        val size = screenSize()
        val ax = x1.coerceIn(0, size.x - 1).toFloat()
        val ay = y1.coerceIn(0, size.y - 1).toFloat()
        val bx = x2.coerceIn(0, size.x - 1).toFloat()
        val by = y2.coerceIn(0, size.y - 1).toFloat()
        val duration = ms.coerceIn(50, 3000).toLong()
        val path = Path().apply {
            moveTo(ax, ay)
            lineTo(bx, by)
        }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        return sendGesture(g, duration + 4000)
    }

    private data class Hit(val label: String, val x: Int, val y: Int, val clicked: Boolean)

    fun tapText(query: String): String {
        val hit = onMain<Hit?>(6000, null) {
            val root = rootInActiveWindow ?: return@onMain null
            val node = findText(root, query.trim()) ?: return@onMain null
            var target: AccessibilityNodeInfo? = node
            while (target != null && !target.isClickable) target = target.parent
            val chosen = target ?: node
            val rect = Rect()
            chosen.getBoundsInScreen(rect)
            val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: query).trim().take(80)
            val x = rect.centerX()
            val y = rect.centerY()
            val clicked = chosen.isClickable && runCatching {
                chosen.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }.getOrDefault(false)
            Hit(label, x, y, clicked)
        } ?: return "Nothing on the screen has \"$query\" in its text or description."
        if (hit.clicked) return "Tapped \"${hit.label}\"."
        val ok = tap(hit.x, hit.y)
        return if (ok) "Tapped \"${hit.label}\" at ${hit.x},${hit.y}." else "The tap didn't go through."
    }

    private fun findText(node: AccessibilityNodeInfo, query: String): AccessibilityNodeInfo? {
        if (query.isEmpty() || !node.isVisibleToUser) return null
        val text = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        if (text.contains(query, ignoreCase = true) || desc.contains(query, ignoreCase = true)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findText(child, query)
            if (found != null) return found
        }
        return null
    }

    fun writeText(text: String, append: Boolean): String =
        onMain(5000, "No text field has focus. Tap one first.") {
            val root = rootInActiveWindow ?: return@onMain "No text field has focus. Tap one first."
            val node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findFocusedEditable(root)
                ?: return@onMain "No text field has focus. Tap one first."
            if (!node.isEditable) return@onMain "No text field has focus. Tap one first."
            val old = if (append) node.text?.toString().orEmpty() else ""
            val args = Bundle()
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, old + text)
            if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) "Written."
            else "Couldn't write into the focused field."
        }

    private fun findFocusedEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isFocused && node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFocusedEditable(child)
            if (found != null) return found
        }
        return null
    }

    fun key(name: String): String {
        val action = when (name.trim().lowercase()) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            else -> return "Unknown key \"$name\". Use back, home, recents, notifications or quick_settings."
        }
        val ok = onMain(4000, false) { performGlobalAction(action) }
        return if (ok) "Pressed $name." else "Android didn't do $name."
    }

    // ---- apps, links, screenshots, apk -------------------------------------

    fun apps(): String {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = packageManager.queryIntentActivities(intent, 0)
        val apps = LinkedHashMap<String, String>()
        for (ri in list) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == packageName) continue
            val label = runCatching { ri.loadLabel(packageManager).toString() }.getOrDefault(pkg)
            if (pkg !in apps || label.length < apps[pkg].orEmpty().length) apps[pkg] = label
        }
        if (apps.isEmpty()) return "No apps to open."
        return apps.entries.sortedBy { it.value.lowercase() }.joinToString("\n") { "${it.value} — ${it.key}" }
    }

    private fun launchFor(target: String): Intent? {
        val t = target.trim()
        if (t.isEmpty()) return null
        if (t.startsWith("http://") || t.startsWith("https://") || t.contains("://")) {
            return Intent(Intent.ACTION_VIEW, Uri.parse(t)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return packageManager.getLaunchIntentForPackage(t)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
    }

    fun open(target: String, label: String = target): String {
        val intent = launchFor(target) ?: return "There's no such app, or it can't be opened."
        val started = runCatching { startActivity(intent) }.isSuccess
        if (started) return if (target == TIKTOK) "TikTok is in front." else "Opened $label."
        notifyToOpen(intent, label)
        return "Android didn't let this open $label from the background, so the person has a notification to tap. Tell them, then try again."
    }

    fun bringToFront(pkg: String = TIKTOK): String {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
            ?: return "There's no such app, or it can't be opened."
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val started = runCatching { startActivity(intent) }.isSuccess
        val name = if (pkg == TIKTOK) "TikTok" else "the app"
        if (started) return "$name is in front."
        notifyToOpen(intent, name)
        return "Android didn't let this open $name from the background, so the person has a notification to tap. Tell them, then try again."
    }

    private fun notifyToOpen(intent: Intent, label: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(OPEN_CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(OPEN_CHANNEL, tr("Открыть приложение", "Open an app"), NotificationManager.IMPORTANCE_HIGH))
        }
        val pi = PendingIntent.getActivity(this, OPEN_NOTIF, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, OPEN_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(tr("Нажмите, чтобы открыть ", "Tap to open ") + label)
            .setContentText(tr("Android не дал агенту открыть приложение из фона.", "Android didn't let the agent open it from the background."))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_CALL)
            .setPriority(Notification.PRIORITY_HIGH)
            .build()
        runCatching { nm.notify(OPEN_NOTIF, n) }
    }

    fun installApk(path: String): String {
        val clean = path.trim().removePrefix("file://")
        val file = File(clean)
        if (!file.isFile) return "There's no apk at $clean."
        if (!packageManager.canRequestPackageInstalls()) {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return "Ras4.Code needs permission to install apps. Allow \"Install unknown apps\" for Ras4.Code on the screen that opened, then call phone_install_apk again."
        }
        val installer = packageManager.packageInstaller
        var sessionId = -1
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setSize(file.length())
            sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { input -> input.copyTo(out) }
                    session.fsync(out)
                }
                val result = Intent(this, InstallResult::class.java)
                    .setAction(ACTION_INSTALL_RESULT)
                    .putExtra(PackageInstaller.EXTRA_SESSION_ID, sessionId)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pi = PendingIntent.getBroadcast(this, sessionId, result, flags)
                session.commit(pi.intentSender)
            }
            return "Android is now asking to confirm the install. Check with phone_ui."
        } catch (e: Throwable) {
            runCatching { if (sessionId >= 0) installer.abandonSession(sessionId) }
            return "Couldn't start the install: ${e.message ?: e}"
        }
    }

    fun screenshot(): Bitmap? {
        if (Build.VERSION.SDK_INT < 30) return null
        val latch = CountDownLatch(1)
        val result = AtomicReference<Bitmap?>(null)
        main.post {
            hideIndicator()
            try {
                takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        try {
                            val hb = screenshot.hardwareBuffer
                            val wrapped = Bitmap.wrapHardwareBuffer(hb, screenshot.colorSpace)
                            result.set(wrapped?.copy(Bitmap.Config.ARGB_8888, false))
                            hb.close()
                        } catch (_: Throwable) {
                        } finally {
                            applyIndicator()
                            latch.countDown()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        applyIndicator()
                        latch.countDown()
                    }
                })
            } catch (_: Throwable) {
                applyIndicator()
                latch.countDown()
            }
        }
        latch.await(10, TimeUnit.SECONDS)
        return result.get()
    }

    companion object {
        const val TIKTOK = "com.zhiliaoapp.musically"
        const val ACTION_INSTALL_RESULT = "com.ras4ek.ras4code.INSTALL_RESULT"
        private const val OPEN_CHANNEL = "phone_open"
        private const val OPEN_NOTIF = 7002

        @Volatile
        var instance: PhoneService? = null
            private set

        @Volatile
        private var indicatorWanted = false

        fun setIndicator(on: Boolean) {
            indicatorWanted = on
            val svc = instance ?: return
            val work = { runCatching { svc.applyIndicator() } }
            if (Looper.myLooper() == Looper.getMainLooper()) work()
            else Handler(Looper.getMainLooper()).post { work() }
        }

        fun connected(): Boolean = instance != null
    }
}
