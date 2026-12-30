package cat.narezany.margycode.phone

import android.graphics.Bitmap
import android.util.Base64
import cat.narezany.margycode.mcp.McpResult
import cat.narezany.margycode.mcp.McpTool
import cat.narezany.margycode.mcp.boolProp
import cat.narezany.margycode.mcp.intProp
import cat.narezany.margycode.mcp.stringProp
import cat.narezany.margycode.mcp.toolSchema
import cat.narezany.margycode.tr
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** The phone_* MCP tools. Every one asks PhoneControl first; the first call raises the question. */
class PhoneTools {
    private val unavailable = tr(
        "Сначала включите Ras4.Code в настройках специальных возможностей, потом вернитесь. Если система не даёт: о приложении, три точки, \"Разрешить ограниченные настройки\".",
        "First turn on Ras4.Code in the accessibility settings, then come back. If the system won't allow it: app info, three dots, \"Allow restricted settings\".",
    )
    private val denied = tr(
        "Человек не разрешил управление телефоном (или ещё не ответил). Скажите ему, зачем это нужно, и попросите разрешить; не ищите обход.",
        "The person did not allow control of the phone (or hasn't answered yet). Tell them why you need it and ask them to allow it; don't try to get around this.",
    )

    private fun schema(required: List<String> = emptyList(), vararg props: Pair<String, JSONObject>): JSONObject {
        val all = props.toMutableList()
        all.add("why" to stringProp(tr("Зачем это нужно — это увидят в вопросе о доступе.", "Why you need it, shown to the person in the permission question.")))
        return toolSchema(required, *all.toTypedArray())
    }

    private fun act(args: JSONObject, block: (PhoneService) -> McpResult): McpResult {
        val svc = PhoneService.instance ?: return McpResult.text(unavailable, true)
        val why = args.optString("why").ifBlank {
            tr("Агент хочет выполнить действие на телефоне.", "The agent wants to do something on the phone.")
        }
        if (!PhoneControl.authorize(why)) return McpResult.text(denied, true)
        return try {
            block(svc)
        } catch (e: Throwable) {
            McpResult.text(e.message ?: e.toString(), true)
        }
    }

    private fun result(text: String, okPrefix: String): McpResult =
        McpResult.text(text, !text.startsWith(okPrefix))

    fun definitions(): List<McpTool> = listOf(
        McpTool(
            "ui",
            tr(
                "Дерево интерфейса на экране: класс, текст, описание, координаты и что можно нажать. Используйте его, чтобы понять экран и найти точные места для нажатий. Требует доступ к телефону.",
                "The screen's UI tree: class, text, description, bounds and what can be tapped. Use it to read the screen and get exact positions to tap. Needs phone control.",
            ),
            schema(),
        ) { args ->
            act(args) { svc -> McpResult.text(svc.uiTree()) }
        },
        McpTool(
            "screenshot",
            tr(
                "Снимок экрана телефона, как он выглядит сейчас. В ответе также координаты экрана; для точных нажатий используйте phone_ui. Требует доступ к телефону.",
                "A picture of the phone's screen as it is now. The reply also gives the screen size; use phone_ui for exact tap positions. Needs phone control.",
            ),
            schema(),
        ) { args ->
            act(args) { svc ->
                val bmp = svc.screenshot() ?: return@act McpResult.text(
                    tr("Не удалось сделать снимок экрана.", "Couldn't take a screenshot."), true,
                )
                val sw = bmp.width
                val sh = bmp.height
                val max = 1280f
                val k = minOf(1f, max / maxOf(sw, sh))
                val outBitmap = if (k < 0.999f) Bitmap.createScaledBitmap(bmp, (sw * k).toInt(), (sh * k).toInt(), true) else bmp
                val bytes = ByteArrayOutputStream()
                outBitmap.compress(Bitmap.CompressFormat.JPEG, 75, bytes)
                if (outBitmap !== bmp) outBitmap.recycle()
                val b64 = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
                val ow = (sw * k).toInt()
                val oh = (sh * k).toInt()
                val note = if (k < 0.999f) {
                    tr(
                        "Экран ${sw}x${sh} px. Снимок уменьшен до ${ow}x${oh}; координаты с картинки умножьте на ${String.format(java.util.Locale.US, "%.3f", sw.toFloat() / ow)} для phone_tap.",
                        "Screen is ${sw}x${sh}px. The picture is scaled to ${ow}x${oh}; multiply picture coordinates by ${String.format(java.util.Locale.US, "%.3f", sw.toFloat() / ow)} for phone_tap.",
                    )
                } else {
                    tr("Экран ${sw}x${sh} px.", "Screen is ${sw}x${sh}px.")
                }
                bmp.recycle()
                McpResult.image(b64, "image/jpeg", note)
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
            act(args) { svc ->
                val ok = svc.tap(args.getInt("x"), args.getInt("y"), args.optBoolean("hold", false))
                McpResult.text(if (ok) "Tapped." else tr("Нажатие не прошло.", "The tap didn't go through."), !ok)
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
            act(args) { svc ->
                val ok = svc.swipe(
                    args.getInt("x1"), args.getInt("y1"), args.getInt("x2"), args.getInt("y2"),
                    args.optInt("ms", 300),
                )
                McpResult.text(if (ok) "Swiped." else tr("Свайп не прошёл.", "The swipe didn't go through."), !ok)
            }
        },
        McpTool(
            "tap_text",
            tr(
                "Нажать на первое на экране, в чьём тексте или описании есть эта строка. Требует доступ к телефону.",
                "Tap the first thing on the screen whose text or description contains this. Needs phone control.",
            ),
            schema(listOf("query"), "query" to stringProp("Text or content description to look for.")),
        ) { args ->
            act(args) { svc ->
                result(svc.tapText(args.optString("query")), "Tapped")
            }
        },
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
            act(args) { svc ->
                val msg = svc.writeText(args.optString("text"), args.optBoolean("append", false))
                McpResult.text(msg, msg != "Written.")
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
        ) { args ->
            act(args) { svc ->
                result(svc.key(args.optString("key")), "Pressed")
            }
        },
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
            act(args) { svc ->
                val target = args.optString("target").trim()
                val msg = svc.open(target)
                val bad = msg.startsWith("There's no") || msg.startsWith("Android didn't")
                McpResult.text(msg, bad)
            }
        },
        McpTool(
            "apps",
            tr(
                "Список приложений на телефоне, которые можно открыть, с их пакетами. Требует доступ к телефону.",
                "List the apps on the phone that can be opened, with their package names. Needs phone control.",
            ),
            schema(),
        ) { args ->
            act(args) { svc -> McpResult.text(svc.apps()) }
        },
        McpTool(
            "install_apk",
            tr(
                "Установить apk, который вы собрали, по пути на телефоне. Android попросит человека подтвердить; пусть нажмёт «Установить» (или вы через phone_tap_text). Требует доступ к телефону.",
                "Install an apk you built, from a path on the phone. Android asks the person to confirm; they (or you, with phone_tap_text) press Install. Needs phone control.",
            ),
            schema(listOf("path"), "path" to stringProp("Path to the .apk file on the phone.")),
        ) { args ->
            act(args) { svc ->
                val msg = svc.installApk(args.optString("path"))
                val bad = msg.startsWith("There's no") || msg.startsWith("Ras4.Code needs") || msg.startsWith("Couldn't")
                McpResult.text(msg, bad)
            }
        },
    )
}
