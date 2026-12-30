package cat.narezany.margycode.margyt

import android.content.Context
import android.util.Base64
import cat.narezany.margycode.Brain
import cat.narezany.margycode.data.jsonOf
import cat.narezany.margycode.engine.Engine
import cat.narezany.margycode.mcp.McpResult
import cat.narezany.margycode.mcp.McpTool
import cat.narezany.margycode.mcp.boolProp
import cat.narezany.margycode.mcp.intProp
import cat.narezany.margycode.mcp.stringProp
import cat.narezany.margycode.mcp.toolSchema
import cat.narezany.margycode.phone.PhoneControl
import cat.narezany.margycode.phone.PhoneService
import cat.narezany.margycode.tr
import org.json.JSONObject
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException

/** The margyt_* MCP tools: offline plugin building plus the live DevLink connection when paired. */
class MargytTools(
    private val context: Context,
    private val engine: Engine,
    val link: MargytLink,
    private val builder: PluginBuilder,
) {
    private fun jsonStr(o: JSONObject, key: String): String = if (o.isNull(key)) "" else o.optString(key)

    private fun live(tool: String, args: JSONObject = JSONObject()): McpResult {
        if (!link.linked) {
            return McpResult.text(
                tr(
                    "MargyT не подключён. Официальный MargyT принимает только подпись MargyCode, поэтому живое подключение с Ras4.Code не работает; сборка .mtp работает без него.",
                    "MargyT isn't connected. Official MargyT only accepts MargyCode's signature, so live pairing with Ras4.Code won't work; building .mtp still works offline.",
                ), true,
            )
        }
        return try {
            val o = link.call(tool, args)
            val ok = o.optBoolean("ok", false)
            val text = jsonStr(o, "text")
            val image = jsonStr(o, "image")
            if (ok && image.isNotEmpty()) {
                McpResult.image(image, "image/jpeg", text.ifEmpty { null })
            } else {
                McpResult.text(text.ifEmpty { if (ok) "Done." else "MargyT refused the call." }, !ok)
            }
        } catch (e: SocketTimeoutException) {
            McpResult.text(
                tr(
                    "TikTok не ответил вовремя. Он, наверное, в фоне, где Android его замораживает. Попросите человека открыть TikTok и повторите.",
                    "TikTok didn't answer in time. It's probably in the background, where Android freezes it. Ask the person to bring TikTok to the front and try again.",
                ), true,
            )
        } catch (e: ConnectException) {
            notAnswering()
        } catch (e: Throwable) {
            val msg = e.message.orEmpty()
            if (link.linked && (msg.contains("ECONNREFUSED", true) || msg.contains("Connection refused", true) || msg.contains("failed to connect", true))) {
                notAnswering()
            } else {
                McpResult.text("MargyT: ${msg.ifEmpty { e.toString() }}", true)
            }
        }
    }

    private fun notAnswering() = McpResult.text(
        tr(
            "TikTok не отвечает: похоже, он запущен не с MargyT 2.2.1 или новее. Попросите человека открыть TikTok.",
            "TikTok isn't answering: it doesn't seem to be running with MargyT 2.2.1 or later. Ask the person to open it.",
        ), true,
    )

    private fun phoneError(args: JSONObject): McpResult? {
        val svc = PhoneService.instance ?: return McpResult.text(
            tr(
                "Сначала включите Ras4.Code в настройках специальных возможностей, потом вернитесь. Если система не даёт: о приложении, три точки, \"Разрешить ограниченные настройки\".",
                "First turn on Ras4.Code in the accessibility settings, then come back. If the system won't allow it: app info, three dots, \"Allow restricted settings\".",
            ), true,
        )
        val why = args.optString("why").ifBlank {
            tr("Агент хочет посмотреть экран TikTok и нажать в нём, чтобы проверить плагин.", "The agent wants to see and tap TikTok's screen to test a plugin.")
        }
        if (!PhoneControl.authorize(why)) return McpResult.text(
            tr(
                "Человек не разрешил управление телефоном (или ещё не ответил). Скажите ему, зачем это нужно, и попросите разрешить; не ищите обход.",
                "The person did not allow control of the phone (or hasn't answered yet). Tell them why you need it and ask them to allow it; don't try to get around this.",
            ), true,
        )
        return null
    }

    private fun withoutWhy(args: JSONObject): JSONObject {
        val out = JSONObject()
        val keys = args.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k != "why") out.put(k, args.get(k))
        }
        return out
    }

    private fun phoneLive(args: JSONObject, tool: String, extra: JSONObject = JSONObject()): McpResult {
        phoneError(args)?.let { return it }
        val all = withoutWhy(args)
        val keys = extra.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            all.put(k, extra.get(k))
        }
        return live(tool, all)
    }

    private fun resolveFolder(brain: Brain, raw: String): File {
        val f = File(raw)
        return if (f.isAbsolute) f else File(brain.folder(), raw)
    }

    private fun schema(required: List<String> = emptyList(), vararg props: Pair<String, JSONObject>): JSONObject =
        toolSchema(required, *props)

    private fun phoneSchema(required: List<String> = emptyList(), vararg props: Pair<String, JSONObject>): JSONObject {
        val all = props.toMutableList()
        all.add("why" to stringProp(tr("Зачем это нужно — это увидят в вопросе о доступе.", "Why you need it, shown in the permission question.")))
        return toolSchema(required, *all.toTypedArray())
    }

    fun definitions(brain: Brain): List<McpTool> {
        val out = mutableListOf<McpTool>()

        out += McpTool(
            "docs",
            tr(
                "Руководство по плагинам MargyT: формат, манифест, все хуки. Прочитайте перед первым плагином.",
                "The manual for MargyT plugins: the format, the manifest, every hook. Read it before writing the first one.",
            ),
            schema(),
        ) {
            try {
                McpResult.text(builder.docs())
            } catch (e: Throwable) {
                McpResult.text("Не удалось открыть руководство: ${e.message ?: e}", true)
            }
        }

        out += McpTool(
            "plugin_new",
            tr(
                "Создать плагин: папка с manifest.json и классом, который пока ничего не делает. Лучше внутри рабочей папки.",
                "Start a plugin: makes a folder with manifest.json and a class that does nothing yet, for you to fill in. Prefer a place inside your working directory.",
            ),
            schema(listOf("id"),
                "id" to stringProp("The plugin's id, like me.thing"),
                "name" to stringProp("Display name; defaults to the id."),
                "description" to stringProp("One or two lines about what it does."),
                "author" to stringProp("Author name; defaults to ras4ek."),
                "folder" to stringProp("Folder to create; relative to the working directory. Defaults to <id> inside it."),
            ),
            fun(args: JSONObject): McpResult {
                return try {
                    val id = args.optString("id").trim()
                    if (id.isEmpty()) {
                        McpResult.text("Введите id плагина, например me.thing.", true)
                    } else {
                        val raw = args.optString("folder").trim()
                        val safe = id.replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val folder = if (raw.isEmpty()) File(brain.folder(), safe) else resolveFolder(brain, raw)
                        val name = args.optString("name")
                        val description = args.optString("description")
                        val author = args.optString("author")
                        McpResult.text(builder.newPlugin(folder, id, name, description, author))
                    }
                } catch (e: Throwable) {
                    McpResult.text(e.message ?: e.toString(), true)
                }
            },
        )

        out += McpTool(
            "plugin_build",
            tr(
                "Собрать папку плагина (manifest.json, java/) в .mtp на телефоне. Возвращает ошибки компилятора, если они есть.",
                "Compile a plugin's folder (manifest.json, java/) into an .mtp, on the phone. Returns the compiler's errors if any.",
            ),
            schema(listOf("folder"), "folder" to stringProp("Plugin folder with manifest.json and java/.")),
            fun(args: JSONObject): McpResult {
                return try {
                    val raw = args.optString("folder").trim()
                    if (raw.isEmpty()) McpResult.text("Укажите папку плагина.", true)
                    else McpResult.text(builder.build(resolveFolder(brain, raw)))
                } catch (e: Throwable) {
                    McpResult.text(e.message ?: e.toString(), true)
                }
            },
        )

        if (link.linked) {
            out += McpTool(
                "status",
                tr(
                    "Что запущено: версии MargyT и TikTok, plugin api, аккаунт, экран впереди, плагины и почему какой-то не работает.",
                    "What's running: MargyT and TikTok versions, plugin api, the account, the screen in front, the plugins and why any of them isn't running.",
                ),
                schema(),
            ) { live("status") }

            out += McpTool(
                "logs",
                tr(
                    "Дневник мода, куда пишет margyt().log и куда попадает падение плагина. Новые строки в конце.",
                    "The mod's diary, where margyt().log goes and where a plugin's crash is written. Newest last.",
                ),
                schema(emptyList(),
                    "limit" to intProp("How many of the newest lines; default 200."),
                    "filter" to stringProp("Only lines containing this text."),
                ),
            ) { args ->
                live("logs", jsonOf(
                    "limit" to args.optInt("limit", 200).coerceIn(1, 1500),
                    "filter" to args.optString("filter"),
                ))
            }

            out += McpTool(
                "plugin_install",
                tr(
                    "Собрать плагин и установить его в запущенный MargyT, сразу включив.",
                    "Build a plugin and install it into the running MargyT, switched on right away.",
                ),
                schema(listOf("folder"), "folder" to stringProp("Plugin folder with manifest.json and java/.")),
                fun(args: JSONObject): McpResult {
                    return try {
                        val raw = args.optString("folder").trim()
                        if (raw.isEmpty()) {
                            McpResult.text("Укажите папку плагина.", true)
                        } else {
                            val dir = resolveFolder(brain, raw)
                            val built = builder.build(dir)
                            val mtp = Regex("Built (.+\\.mtp)").find(built)?.groupValues?.get(1)?.let { File(it) }
                                ?: File(dir, "plugin.mtp")
                            if (!link.linked) {
                                McpResult.text(
                                    "$built\nMargyT не подключён, поэтому установите .mtp вручную: TikTok → Настройки → MargyT → Плагины → Установить плагин → ${mtp.absolutePath}",
                                    true,
                                )
                            } else {
                                val b64 = Base64.encodeToString(mtp.readBytes(), Base64.NO_WRAP)
                                val result = live("plugin_install", JSONObject().put("mtp", b64))
                                if (result.isError) {
                                    val first = result.content.optJSONObject(0)
                                    val text = if (first != null && !first.isNull("text")) first.optString("text") else ""
                                    McpResult.text(
                                        "$built\n$text\nЕсли живая установка не удалась, установите .mtp вручную: ${mtp.absolutePath}",
                                        true,
                                    )
                                } else result
                            }
                        }
                    } catch (e: Throwable) {
                        McpResult.text(e.message ?: e.toString(), true)
                    }
                },
            )

            out += McpTool(
                "plugin_enable",
                tr("Включить или выключить установленный плагин.", "Switch an installed plugin on or off."),
                schema(listOf("id", "on"),
                    "id" to stringProp("The plugin's id."),
                    "on" to boolProp("True to enable, false to disable."),
                ),
            ) { args ->
                live("plugin_enable", jsonOf("id" to args.optString("id"), "on" to args.optBoolean("on")))
            }

            out += McpTool(
                "plugin_remove",
                tr("Удалить установленный плагин.", "Remove an installed plugin."),
                schema(listOf("id"), "id" to stringProp("The plugin's id.")),
            ) { args ->
                live("plugin_remove", jsonOf("id" to args.optString("id")))
            }

            out += McpTool(
                "restart",
                tr("Перезапустить TikTok. Подождите около 10 секунд перед следующим вызовом.", "Restart TikTok. Wait about 10 seconds before the next call."),
                schema(),
            ) { live("restart") }

            out += McpTool(
                "screens",
                tr(
                    "Какой экран впереди: activity и его видимые фрагменты с классами. Начните отсюда, чтобы найти, где что живёт.",
                    "Which screen is in front: the activity and its visible fragments, with their classes. Start here to find where something lives.",
                ),
                schema(),
            ) { live("screens") }

            out += McpTool(
                "views",
                tr(
                    "Дерево view на экране: класс, id, текст, позиция, можно ли нажать. Так находят, за что зацепиться.",
                    "The views on the current screen as a tree: class, id, text, position, whether it's clickable. This is how you find what to hook.",
                ),
                schema(emptyList(),
                    "under" to stringProp("Only inside this view id or class name."),
                    "depth" to intProp("How deep to walk; default 40."),
                ),
            ) { args ->
                live("views", jsonOf("under" to args.optString("under"), "depth" to args.optInt("depth", 40)))
            }

            out += McpTool(
                "find",
                tr("Найти на текущем экране views по тексту, id или имени класса.", "Search the views on the current screen by text, id or class name."),
                schema(listOf("query"), "query" to stringProp("What to look for.")),
            ) { args -> live("find", jsonOf("query" to args.optString("query"))) }

            out += McpTool(
                "classes",
                tr(
                    "Поиск классов TikTok и мода по имени. Имена TikTok в основном обфусцированы (X.0AbC), но экраны, модели и многое другое сохраняют настоящие имена.",
                    "Search TikTok's and the mod's classes by name. Most of TikTok's are obfuscated (X.0AbC), but screens, models and many others keep real names.",
                ),
                schema(listOf("query"),
                    "query" to stringProp("Part of the class name."),
                    "limit" to intProp("At most how many names; default 100."),
                ),
            ) { args ->
                live("classes", jsonOf("query" to args.optString("query"), "limit" to args.optInt("limit", 100).coerceIn(1, 500)))
            }

            out += McpTool(
                "class",
                tr("Описание класса: поля, конструкторы и методы.", "Describe a class: fields, constructors and methods."),
                schema(listOf("name"), "name" to stringProp("Full class name, like com.ss.android.ugc.aweme.main.MainActivity.")),
            ) { args -> live("class", jsonOf("name" to args.optString("name"))) }

            out += McpTool(
                "settings_open",
                tr("Открыть настройки MargyT.", "Open MargyT's settings."),
                schema(),
            ) { live("settings_open") }

            out += McpTool(
                "unlink",
                tr("Отключить Ras4.Code от MargyT.", "Disconnect Ras4.Code from MargyT."),
                schema(),
            ) {
                runCatching { link.call("unlink", JSONObject()) }
                link.clear()
                brain.refreshRuntime()
                McpResult.text("Disconnected.")
            }
        }

        if (link.linked && brain.prefs.phoneControl) {
            out += McpTool(
                "screenshot",
                tr(
                    "Снимок окна TikTok, как оно выглядит сейчас. Координаты в ответе подходят для margyt_tap. Видео-поверхности могут выйти чёрными.",
                    "A picture of TikTok's window as it is now, to check how something looks. Coordinates in the reply match margyt_tap. Video surfaces can come out black.",
                ),
                phoneSchema(),
            ) { args -> phoneLive(args, "screenshot") }

            out += McpTool(
                "tap",
                tr("Нажать в TikTok в точке.", "Tap inside TikTok at a point."),
                phoneSchema(listOf("x", "y"),
                    "x" to intProp("X in margyt_screenshot space."),
                    "y" to intProp("Y in margyt_screenshot space."),
                    "hold" to boolProp("Long press when true."),
                ),
            ) { args -> phoneLive(args, "tap") }

            out += McpTool(
                "swipe",
                tr("Свайп внутри TikTok.", "Swipe inside TikTok."),
                phoneSchema(listOf("x1", "y1", "x2", "y2"),
                    "x1" to intProp("Start X."),
                    "y1" to intProp("Start Y."),
                    "x2" to intProp("End X."),
                    "y2" to intProp("End Y."),
                    "ms" to intProp("Duration in milliseconds; default 300."),
                ),
            ) { args -> phoneLive(args, "swipe") }

            out += McpTool(
                "type",
                tr("Вписать текст в поле, где сейчас фокус, внутри TikTok.", "Write into the text field that has focus inside TikTok."),
                phoneSchema(listOf("text"), "text" to stringProp("Text to write.")),
            ) { args -> phoneLive(args, "type") }

            out += McpTool(
                "back",
                tr("Нажать «Назад» в TikTok.", "Press back inside TikTok."),
                phoneSchema(),
            ) { args -> phoneLive(args, "back") }

            out += McpTool(
                "open",
                tr("Открыть activity внутри TikTok или ссылку в TikTok.", "Open an activity inside TikTok or a link in it."),
                phoneSchema(emptyList(),
                    "activity" to stringProp("Full activity class name inside TikTok."),
                    "url" to stringProp("URL to open inside TikTok."),
                ),
                fun(args: JSONObject): McpResult {
                    val extra = JSONObject()
                    if (args.optString("activity").isNotEmpty()) extra.put("activity", args.optString("activity"))
                    if (args.optString("url").isNotEmpty()) extra.put("url", args.optString("url"))
                    return if (extra.length() == 0) McpResult.text("Укажите activity или url.", true)
                    else phoneLive(args, "open", extra)
                },
            )

            out += McpTool(
                "to_front",
                tr(
                    "Вывести TikTok на передний план, при необходимости через уведомление для человека.",
                    "Bring TikTok to the front, if needed through a notification for the person.",
                ),
                phoneSchema(),
            ) { args ->
                phoneError(args) ?: run {
                    val svc = PhoneService.instance
                    if (svc == null) McpResult.text("Сервис специальных возможностей выключен.", true)
                    else McpResult.text(svc.bringToFront(PhoneService.TIKTOK))
                }
            }
        }

        return out
    }
}
