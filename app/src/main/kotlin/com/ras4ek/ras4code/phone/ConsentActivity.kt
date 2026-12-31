package com.ras4ek.ras4code.phone

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import com.ras4ek.ras4code.tr

/**
 * The consent screen raised by the first phone tool. It stays deliberately plain Android
 * views rather than Compose, because it has to appear fast from a notification.
 */
class ConsentActivity : Activity() {
    private var request = -1L
    private var done = false

    private val density get() = resources.displayMetrics.density
    private fun px(value: Int): Int = (value * density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        PhoneControl.shown()
        request = intent.getLongExtra("request", -1L)
        val reason = intent.getStringExtra("why").orEmpty()
        if (request <= 0L) {
            finish()
            return
        }
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        setContentView(buildScreen(reason))
    }

    private fun buildScreen(reason: String): View {
        val ink = Color.parseColor("#E8ECEB")
        val dim = Color.parseColor("#9BA3A8")
        val mint = Color.parseColor("#5EEAD4")
        val mintInk = Color.parseColor("#00201C")
        val panel = Color.parseColor("#141518")
        val mintEdge = Color.parseColor("#2E4F49")
        val greyEdge = Color.parseColor("#5A6468")

        fun label(text: String, size: Float, colour: Int, bold: Boolean = false): TextView =
            TextView(this).apply {
                this.text = text
                setTextColor(colour)
                textSize = size
                if (bold) setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                setLineSpacing(0f, 1.15f)
            }

        fun gap(height: Int, weight: Float = 0f): Space =
            Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, if (height > 0) px(height) else 0, weight) }

        fun roundButton(text: String, filled: Boolean, action: () -> Unit): Button =
            Button(this).apply {
                this.text = text
                isAllCaps = false
                textSize = 16f
                setTextColor(if (filled) mintInk else ink)
                background = GradientDrawable().apply {
                    cornerRadius = px(24).toFloat()
                    if (filled) {
                        setColor(mint)
                    } else {
                        setColor(Color.TRANSPARENT)
                        setStroke(px(1), greyEdge)
                    }
                }
                setOnClickListener { action() }
            }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(px(24), px(40), px(24), px(24))
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        root.addView(gap(0, 1f))
        root.addView(label(tr("Агент просит доступ к телефону", "The agent asks to use the phone"), 24f, ink, bold = true))
        root.addView(gap(16))
        root.addView(label(
            tr(
                "Агент хочет видеть экран и нажимать за вас 30 минут или пока вы не заберёте управление.",
                "The agent wants to see the screen and tap for you for 30 minutes, or until you take it back.",
            ),
            16f, dim,
        ))
        root.addView(gap(20))

        val card = label(reason, 16f, ink).apply {
            gravity = Gravity.START
            setPadding(px(16), px(14), px(16), px(14))
            background = GradientDrawable().apply {
                cornerRadius = px(16).toFloat()
                setColor(panel)
                setStroke(px(1), mintEdge)
            }
        }
        root.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(gap(24))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val deny = roundButton(tr("Запретить", "Deny"), filled = false) { answer(false) }
        val allow = roundButton(tr("Разрешить", "Allow"), filled = true) { answer(true) }
        buttons.addView(deny, LinearLayout.LayoutParams(0, px(50), 1f).apply { marginEnd = px(6) })
        buttons.addView(allow, LinearLayout.LayoutParams(0, px(50), 1f).apply { marginStart = px(6) })
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(label(
            tr(
                "Пока агент управляет, на экране видна мятная кнопка — нажмите её, чтобы забрать управление.",
                "While the agent has control, a mint sign stays on screen. Tap it to take control back.",
            ),
            13f, dim,
        ).apply { setPadding(0, px(16), 0, 0) })
        root.addView(gap(0, 1f))
        return root
    }

    private fun answer(allow: Boolean) {
        if (done) return
        done = true
        PhoneControl.answer(request, allow)
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        answer(false)
    }

    override fun onDestroy() {
        if (!done && isFinishing) {
            done = true
            PhoneControl.answer(request, false)
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val fresh = intent.getLongExtra("request", -1L)
        if (fresh > 0L && fresh != request) {
            request = fresh
            done = false
            recreate()
        }
    }
}
