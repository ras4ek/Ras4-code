package com.ras4ek.ras4code.phone

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import com.ras4ek.ras4code.tr

/** The question the first phone_* call brings up: may the agent see and use the screen? */
class ConsentActivity : Activity() {
    private var requestId = -1L
    private var answered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        PhoneControl.shown()
        requestId = intent.getLongExtra("request", -1L)
        val why = intent.getStringExtra("why").orEmpty()
        if (requestId <= 0) {
            finish()
            return
        }
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val mint = Color.parseColor("#5EEAD4")
        val foreground = Color.parseColor("#E8ECEB")
        val muted = Color.parseColor("#9BA3A8")
        val card = Color.parseColor("#141518")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(24), dp(40), dp(24), dp(24))
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        root.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) })

        root.addView(TextView(this).apply {
            text = tr("Агент просит доступ к телефону", "The agent asks to use the phone")
            setTextColor(foreground)
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        })
        root.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(16)) })
        root.addView(TextView(this).apply {
            text = tr(
                "Агент хочет видеть экран и нажимать за вас 30 минут или пока вы не заберёте управление.",
                "The agent wants to see the screen and tap for you for 30 minutes, or until you take it back.",
            )
            setTextColor(muted)
            textSize = 16f
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.15f)
        })
        root.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(20)) })

        val cardView = TextView(this).apply {
            text = why
            setTextColor(foreground)
            textSize = 16f
            setLineSpacing(0f, 1.15f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(card)
                setStroke(dp(1), Color.parseColor("#2E4F49"))
            }
        }
        root.addView(cardView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(24)) })

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun button(label: String, filled: Boolean, onClick: () -> Unit): Button = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 16f
            setTextColor(if (filled) Color.parseColor("#00201C") else foreground)
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                if (filled) setColor(mint) else {
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1), Color.parseColor("#5A6468"))
                }
            }
            setOnClickListener { onClick() }
        }
        val deny = button(tr("Запретить", "Deny"), false) {
            answer(false)
        }
        val allow = button(tr("Разрешить", "Allow"), true) {
            answer(true)
        }
        buttons.addView(deny, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(6) })
        buttons.addView(allow, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginStart = dp(6) })
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(TextView(this).apply {
            text = tr("Пока агент управляет, на экране видна мятная кнопка — нажмите её, чтобы забрать управление.", "While the agent has control, a mint sign stays on screen. Tap it to take control back.")
            setTextColor(muted)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })
        root.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) })
        setContentView(root)
    }

    private fun answer(allow: Boolean) {
        if (answered) return
        answered = true
        PhoneControl.answer(requestId, allow)
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        answer(false)
    }

    override fun onDestroy() {
        if (!answered && isFinishing) {
            answered = true
            PhoneControl.answer(requestId, false)
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val id = intent.getLongExtra("request", -1L)
        if (id > 0 && id != requestId) {
            requestId = id
            answered = false
            recreate()
        }
    }
}
