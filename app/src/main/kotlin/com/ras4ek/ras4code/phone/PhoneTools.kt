package com.ras4ek.ras4code.phone

import android.graphics.Bitmap
import android.util.Base64
import com.ras4ek.ras4code.mcp.McpResult
import com.ras4ek.ras4code.mcp.McpTool
import com.ras4ek.ras4code.mcp.boolProp
import com.ras4ek.ras4code.mcp.intProp
import com.ras4ek.ras4code.mcp.stringProp
import com.ras4ek.ras4code.mcp.toolSchema
import com.ras4ek.ras4code.tr
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * The phone_* MCP tools. Every call goes through PhoneControl, so the first one asks the
 * person for 30 minutes of control and later calls just refresh that window as they act.
 */
class PhoneTools {
    private val accessibleHint = tr(
        "Сначала включите Ras4.Code в настройках специальных возможностей, потом вернитесь. Если система не даёт: о приложении, три точки, \"Разрешить ограниченные настройки\".",
        "First turn on Ras4.Code in the accessibility settings, then come back. If the system won't allow it: app info, three dots, \"Allow restricted settings\".",
    )
    private val deniedHint = tr(
        "Человек не разрешил управление телефоном (или ещё не ответил). Скажите ему, зачем это нужно, и попросите разрешить; не ищите обход.",
        "The person did not allow control of the phone (or hasn't answered yet). Tell them why you need it and ask them to allow it; don't try to get around this.",
    )

    private fun schema(required: List<String> = emptyList(), vararg props: Pair<String, JSONObject>): JSONObject {
        val properties = props.toMutableList()
        properties += "why" to stringProp(
            tr("Зачем это нужно — это увидят в вопросе о доступе.", "Why you need it, shown to the person in the permission question."),
        )
        return toolSchema(required, *properties.toTypedArray())
    }

    private fun act(args: JSONObject, work: (PhoneService) -> McpResult): McpResult {
        val service = PhoneService.instance ?: return McpResult.text(accessibleHint, true)
        val reason = args.optString("why").ifBlank {
            tr("Агент хочет выполнить действие на телефоне.", "The agent wants to do something on the phone.")
        }
        if (!PhoneControl.authorize(reason)) return McpResult.text(deniedHint, true)
        return try {
            work(service)
        } catch (e: Throwable) {
            McpResult.text(e.message ?: e.toString(), true)
        }
    }

    private fun expects(text: String, prefix: String): McpResult =
        McpResult.text(text, !text.startsWith(prefix))

    fun definitions(): List<McpTool> = listOf(
        McpTool(
            "ui",
            tr(
                "Дерево интерфейса на экране: класс, текст, описание, координаты и что можно нажать. Используйте его, чтобы понять экран и найти точные места для нажатий. Требует доступ к телефону.",
                "The screen's UI tree: class, text, description, bounds and what can be tapped. Use it to read the screen and get exact positions to tap. Needs phone control.",
            ),
            schema(),
        ) { args -> act(args) { service -> McpResult.text(service.uiTree()) } },

        McpTool(
            "screenshot",
            tr(
                "Снимок экрана телефона, как он выглядит сейчас. В ответе также координаты экрана; для точных нажатий используйте phone_ui. Требует доступ к телефону.",
                "A picture of the phone's screen as it is now. The reply also gives the screen size; use phone_ui for exact tap positions. Needs phone control.",
            ),
            schema(),
        ) { args ->
            act(args) { service ->
                val shot = service.screenshot() ?: return@act McpResult.text(
                    tr("Не удалось сделать снимок экрана.", "Couldn't take a screenshot."), true,
                )
                val fullWidth = shot.width
                val fullHeight = shot.height
                val scale = minOf(1f, 1280f / maxOf(fullWidth, fullHeight))
                val preview = if (scale < 0.999f) {
                    Bitmap.createScaledBitmap(shot, (fullWidth * scale).toInt(), (fullHeight * scale).toInt(), true)
                } else shot
                val bytes = ByteArrayOutputStream()
                preview.compress(Bitmap.CompressFormat.JPEG, 75, bytes)
                val smallWidth = preview.width
                val smallHeight = preview.height
                if (preview !== shot) preview.recycle()
                val encoded = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
                val note = if (scale < 0.999f) {
                    val factor = String.format(Locale.US, "%.3f", fullWidth.toFloat() / smallWidth)
                    tr(
                        "Экран ${fullWidth}x${fullHeight} px. Снимок уменьшен до ${smallWidth}x${smallHeight}; координаты с картинки умножьте на $factor для phone_tap.",
                        "Screen is ${fullWidth}x${fullHeight}px. The picture is scaled to ${smallWidth}x${smallHeight}; multiply picture coordinates by $factor for phone_tap.",
                    )
                } else {
                    tr("Экран ${fullWidth}x${fullHeight} px.", "Screen is ${fullWidth}x${fullHeight}px.")
                }
                shot.recycle()
                McpResult.image(encoded, "image/jpeg", note)
            }
        },

        McpTool(
            "tap",
            tr(
                "Нажать на экран в точке. hold=true — долгое нажатие. Требует доступ к телефону.",
                "Tap the screen at a point. hold=true is a long press. Needs phone control.",
            ),
            schema(listOf("x", "y"),
                "x" to intProp("X coordinate in screen pixels."),
                "y" to intProp("Y coordinate in screen pixels."),
                "hold" to boolProp("Long press when true."),
            ),
        ) { args ->
            act(args) { service ->
                val done = service.tap(args.getInt("x"), args.getInt("y"), args.optBoolean("hold", false))
                McpResult.text(if (done) "Tapped." else tr("Нажатие не прошло.", "The tap didn't go through."), !done)
            }
        },

        McpTool(
            "swipe",
            tr(
                "Свайп из одной точки в другую. Медленные (ms=800) прокручивают, быстрые (ms=150) пролистывают. Требует доступ к телефону.",
                "Swipe from one point to another. Slow swipes (ms=800) scroll; fast ones (ms=150) fling. Needs phone control.",
            ),
            schema(listOf("x1", "y1", "x2", "y2"),
                "x1" to intProp("Start X."),
                "y1" to intProp("Start Y."),
                "x2" to intProp("End X."),
                "y2" to intProp("End Y."),
                "ms" to intProp("Duration in milliseconds; default 300."),
            ),
        ) { args ->
            act(args) { service ->
                val done = service.swipe(
                    args.getInt("x1"), args.getInt("y1"), args.getInt("x2"), args.getInt("y2"),
                    args.optInt("ms", 300),
                )
                McpResult.text(if (done) "Swiped." else tr("Свайп не прошёл.", "The swipe didn't go through."), !done)
            }
        },

        McpTool(
            "tap_text",
            tr(
                "Нажать на первое на экране, в чьём тексте или описании есть эта строка. Требует доступ к телефону.",
                "Tap the first thing on the screen whose text or description contains this. Needs phone control.",
            ),
            schema(listOf("query"), "query" to stringProp("Text or content description to look for.")),
        ) { args -> act(args) { service -> expects(service.tapText(args.optString("query")), "Tapped") } },

        McpTool(
            "type",
            tr(
                "Вписать текст в поле, где сейчас фокус (сначала нажмите на него). Заменяет текст, если append=false. Требует доступ к телефону.",
                "Write text into the field that has focus (tap it first). Replaces what's there unless append=true. Needs phone control.",
            ),
            schema(listOf("text"),
                "text" to stringProp("Text to write."),
                "append" to boolProp("Add to the end instead of replacing."),
            ),
        ) { args ->
            act(args) { service ->
                val answer = service.writeText(args.optString("text"), args.optBoolean("append", false))
                McpResult.text(answer, answer != "Written.")
            }
        },

        McpTool(
            "key",
            tr(
                "Нажать системную кнопку: back, home, recents, notifications или quick_settings. Требует доступ к телефону.",
                "Press a system key: back, home, recents, notifications or quick_settings. Needs phone control.",
            ),
            schema(listOf("key"),
                "key" to stringProp("System key.", listOf("back", "home", "recents", "notifications", "quick_settings")),
            ),
        ) { args -> act(args) { service -> expects(service.key(args.optString("key")), "Pressed") } },

        McpTool(
            "open",
            tr(
                "Открыть приложение по имени пакета или ссылку в том, что её открывает. Требует доступ к телефону.",
                "Open an app by package name, or a link in whatever handles it. Needs phone control.",
            ),
            schema(listOf("target"),
                "target" to stringProp("Package name (com.example.app) or a URL (https://...)."),
            ),
        ) { args ->
            act(args) { service ->
                val reply = service.open(args.optString("target").trim())
                val failed = reply.startsWith("There's no") || reply.startsWith("Android didn't")
                McpResult.text(reply, failed)
            }
        },

        McpTool(
            "apps",
            tr(
                "Список приложений на телефоне, которые можно открыть, с их пакетами. Требует доступ к телефону.",
                "List the apps on the phone that can be opened, with their package names. Needs phone control.",
            ),
            schema(),
        ) { args -> act(args) { service -> McpResult.text(service.apps()) } },

        McpTool(
            "install_apk",
            tr(
                "Установить apk, который вы собрали, по пути на телефоне. Android попросит человека подтвердить; пусть нажмёт «Установить» (или вы через phone_tap_text). Требует доступ к телефону.",
                "Install an apk you built, from a path on the phone. Android asks the person to confirm; they (or you, with phone_tap_text) press Install. Needs phone control.",
            ),
            schema(listOf("path"), "path" to stringProp("Path to the .apk file on the phone.")),
        ) { args ->
            act(args) { service ->
                val reply = service.installApk(args.optString("path"))
                val failed = reply.startsWith("There's no") || reply.startsWith("Ras4.Code needs") || reply.startsWith("Couldn't")
                McpResult.text(reply, failed)
            }
        },
    )
}
