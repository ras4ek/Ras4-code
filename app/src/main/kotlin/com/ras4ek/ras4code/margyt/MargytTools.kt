package com.ras4ek.ras4code.margyt

import android.content.Context
import android.util.Base64
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.data.jsonOf
import com.ras4ek.ras4code.engine.Engine
import com.ras4ek.ras4code.mcp.McpResult
import com.ras4ek.ras4code.mcp.McpTool
import com.ras4ek.ras4code.mcp.boolProp
import com.ras4ek.ras4code.mcp.intProp
import com.ras4ek.ras4code.mcp.stringProp
import com.ras4ek.ras4code.mcp.toolSchema
import com.ras4ek.ras4code.phone.PhoneControl
import com.ras4ek.ras4code.phone.PhoneService
import com.ras4ek.ras4code.tr
import org.json.JSONObject
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException

/**
 * The `margyt_*` MCP tools. Offline plugin authoring (docs, new project, build) always works;
 * the rest talk to MargyT's DevLink inside TikTok when paired, and the screenshot/tap/swipe
 * tools additionally go through phone control.
 */
class MargytTools(
    private val context: Context,
    @Suppress("unused") private val engine: Engine,
    val link: MargytLink,
    private val builder: PluginBuilder,
) {
    private fun stringOf(obj: JSONObject, key: String): String =
        if (obj.isNull(key)) "" else obj.optString(key)

    private fun live(tool: String, args: JSONObject = JSONObject()): McpResult {
        if (!link.linked) {
            return McpResult.text(
                tr(
                    "MargyT не подключён. Официальный MargyT принимает только подпись своей официальной сборки, поэтому живое подключение с Ras4.Code не работает; сборка .mtp работает без него.",
                    "MargyT isn't connected. Official MargyT only accepts the signature of its official build, so live pairing with Ras4.Code won't work; building .mtp still works offline.",
                ),
                true,
            )
        }
        return try {
            val reply = link.call(tool, args)
            val ok = reply.optBoolean("ok", false)
            val text = stringOf(reply, "text")
            val image = stringOf(reply, "image")
            if (ok && image.isNotEmpty()) {
                McpResult.image(image, "image/jpeg", text.ifEmpty { null })
            } else {
                McpResult.text(
                    text.ifEmpty { if (ok) "Done." else "MargyT refused the call." },
                    !ok,
                )
            }
        } catch (_: SocketTimeoutException) {
            McpResult.text(
                tr(
                    "TikTok не ответил вовремя. Он, наверное, в фоне, где Android его замораживает. Попросите человека открыть TikTok и повторите.",
                    "TikTok didn't answer in time. It's probably in the background, where Android freezes it. Ask the person to bring TikTok to the front and try again.",
                ),
                true,
            )
        } catch (_: ConnectException) {
            notAnswering()
        } catch (error: Throwable) {
            val message = error.message.orEmpty()
            val refused = message.contains("ECONNREFUSED", true) ||
                message.contains("Connection refused", true) ||
                message.contains("failed to connect", true)
            if (link.linked && refused) {
                notAnswering()
            } else {
                McpResult.text("MargyT: ${message.ifEmpty { error.toString() }}", true)
            }
        }
    }

    private fun notAnswering(): McpResult = McpResult.text(
        tr(
            "TikTok не отвечает: похоже, он запущен не с MargyT 2.2.1 или новее. Попросите человека открыть TikTok.",
            "TikTok isn't answering: it doesn't seem to be running with MargyT 2.2.1 or later. Ask the person to open it.",
        ),
        true,
    )

    private fun phoneDenied(args: JSONObject): McpResult? {
        PhoneService.instance ?: return McpResult.text(
            tr(
                "Сначала включите Ras4.Code в настройках специальных возможностей, потом вернитесь. Если система не даёт: о приложении, три точки, \"Разрешить ограниченные настройки\".",
                "First turn on Ras4.Code in the accessibility settings, then come back. If the system won't allow it: app info, three dots, \"Allow restricted settings\".",
            ),
            true,
        )
        val why = args.optString("why").ifBlank {
            tr(
                "Агент хочет посмотреть экран TikTok и нажать в нём, чтобы проверить плагин.",
                "The agent wants to see and tap TikTok's screen to test a plugin.",
            )
        }
        if (!PhoneControl.authorize(why)) {
            return McpResult.text(
                tr(
                    "Человек не разрешил управление телефоном (или ещё не ответил). Скажите ему, зачем это нужно, и попросите разрешить; не ищите обход.",
                    "The person did not allow control of the phone (or hasn't answered yet). Tell them why you need it and ask them to allow it; don't try to get around this.",
                ),
                true,
            )
        }
        return null
    }

    private fun withoutWhy(args: JSONObject): JSONObject {
        val copy = JSONObject()
        val names = args.keys()
        while (names.hasNext()) {
            val key = names.next()
            if (key != "why") copy.put(key, args.get(key))
        }
        return copy
    }

    private fun phoneLive(args: JSONObject, tool: String, extra: JSONObject = JSONObject()): McpResult {
        phoneDenied(args)?.let { return it }
        val merged = withoutWhy(args)
        val names = extra.keys()
        while (names.hasNext()) {
            val key = names.next()
            merged.put(key, extra.get(key))
        }
        return live(tool, merged)
    }

    private fun folderFor(brain: Brain, raw: String): File {
        val direct = File(raw)
        return if (direct.isAbsolute) direct else File(brain.folder(), raw)
    }

    private fun schema(required: List<String> = emptyList(), vararg props: Pair<String, JSONObject>): JSONObject =
        toolSchema(required, *props)

    private fun phoneSchema(
        required: List<String> = emptyList(),
        vararg props: Pair<String, JSONObject>,
    ): JSONObject {
        val all = props.toMutableList()
        all += "why" to stringProp(
            tr(
                "Зачем это нужно — это увидят в вопросе о доступе.",
                "Why you need it, shown to the person in the permission question.",
            ),
        )
        return toolSchema(required, *all.toTypedArray())
    }

    fun definitions(brain: Brain): List<McpTool> {
        val tools = mutableListOf<McpTool>()

        // ---- always available offline: plugin authoring -----------------------

        tools += McpTool(
            "docs",
            tr(
                "Руководство по плагинам MargyT: формат, манифест, все хуки. Прочитайте перед первым плагином.",
                "The manual for MargyT plugins: the format, the manifest, every hook. Read it before writing the first one.",
            ),
            schema(),
        ) {
            try {
                McpResult.text(builder.docs())
            } catch (error: Throwable) {
                McpResult.text("Не удалось открыть руководство: ${error.message ?: error}", true)
            }
        }

        tools += McpTool(
            "plugin_new",
            tr(
                "Создать плагин: папка с manifest.json и классом, который пока ничего не делает. Лучше внутри рабочей папки.",
                "Start a plugin: makes a folder with manifest.json and a class that does nothing yet, for you to fill in. Prefer a place inside your working directory.",
            ),
            schema(
                listOf("id"),
                "id" to stringProp("The plugin's id, like me.thing"),
                "name" to stringProp("Display name; defaults to the id."),
                "description" to stringProp("One or two lines about what it does."),
                "author" to stringProp("Author name; defaults to ras4ek."),
                "folder" to stringProp("Folder to create; relative to the working directory. Defaults to <id> inside it."),
            ),
        ) { args ->
            try {
                val id = args.optString("id").trim()
                if (id.isEmpty()) {
                    McpResult.text("Введите id плагина, например me.thing.", true)
                } else {
                    val rawFolder = args.optString("folder").trim()
                    val safe = id.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    val folder = if (rawFolder.isEmpty()) {
                        File(brain.folder(), safe)
                    } else {
                        folderFor(brain, rawFolder)
                    }
                    McpResult.text(
                        builder.newPlugin(
                            folder,
                            id,
                            args.optString("name"),
                            args.optString("description"),
                            args.optString("author"),
                        ),
                    )
                }
            } catch (error: Throwable) {
                McpResult.text(error.message ?: error.toString(), true)
            }
        }

        tools += McpTool(
            "plugin_build",
            tr(
                "Собрать папку плагина (manifest.json, java/) в .mtp на телефоне. Возвращает ошибки компилятора, если они есть.",
                "Compile a plugin's folder (manifest.json, java/) into an .mtp, on the phone. Returns the compiler's errors if any.",
            ),
            schema(listOf("folder"), "folder" to stringProp("Plugin folder with manifest.json and java/.")),
        ) { args ->
            try {
                val raw = args.optString("folder").trim()
                if (raw.isEmpty()) McpResult.text("Укажите папку плагина.", true)
                else McpResult.text(builder.build(folderFor(brain, raw)))
            } catch (error: Throwable) {
                McpResult.text(error.message ?: error.toString(), true)
            }
        }

        // ---- live DevLink tools, only while paired with MargyT ----------------

        if (link.linked) {
            tools += McpTool(
                "status",
                tr(
                    "Что запущено: версии MargyT и TikTok, plugin api, аккаунт, экран впереди, плагины и почему какой-то не работает.",
                    "What's running: MargyT and TikTok versions, plugin api, the account, the screen in front, the plugins and why any of them isn't running.",
                ),
                schema(),
            ) { live("status") }

            tools += McpTool(
                "logs",
                tr(
                    "Дневник мода, куда пишет margyt().log и куда попадает падение плагина. Новые строки в конце.",
                    "The mod's diary, where margyt().log goes and where a plugin's crash is written. Newest last.",
                ),
                schema(
                    emptyList(),
                    "limit" to intProp("How many of the newest lines; default 200."),
                    "filter" to stringProp("Only lines containing this text."),
                ),
            ) { args ->
                live(
                    "logs",
                    jsonOf(
                        "limit" to args.optInt("limit", 200).coerceIn(1, 1500),
                        "filter" to args.optString("filter"),
                    ),
                )
            }

            tools += McpTool(
                "plugin_install",
                tr(
                    "Собрать плагин и установить его в запущенный MargyT, сразу включив.",
                    "Build a plugin and install it into the running MargyT, switched on right away.",
                ),
                schema(listOf("folder"), "folder" to stringProp("Plugin folder with manifest.json and java/.")),
            ) { args ->
                try {
                    val raw = args.optString("folder").trim()
                    if (raw.isEmpty()) {
                        McpResult.text("Укажите папку плагина.", true)
                    } else {
                        val dir = folderFor(brain, raw)
                        val built = builder.build(dir)
                        val mtp = Regex("Built (.+\\.mtp)").find(built)?.groupValues?.get(1)?.let { File(it) }
                            ?: File(dir, "plugin.mtp")
                        if (!link.linked) {
                            McpResult.text(
                                "$built\nMargyT не подключён, поэтому установите .mtp вручную: TikTok → Настройки → MargyT → Плагины → Установить плагин → ${mtp.absolutePath}",
                                true,
                            )
                        } else {
                            val encoded = Base64.encodeToString(mtp.readBytes(), Base64.NO_WRAP)
                            val result = live("plugin_install", JSONObject().put("mtp", encoded))
                            if (result.isError) {
                                val first = result.content.optJSONObject(0)
                                val reason = if (first != null && !first.isNull("text")) first.optString("text") else ""
                                McpResult.text(
                                    "$built\n$reason\nЕсли живая установка не удалась, установите .mtp вручную: ${mtp.absolutePath}",
                                    true,
                                )
                            } else {
                                result
                            }
                        }
                    }
                } catch (error: Throwable) {
                    McpResult.text(error.message ?: error.toString(), true)
                }
            }

            tools += McpTool(
                "plugin_enable",
                tr("Включить или выключить установленный плагин.", "Switch an installed plugin on or off."),
                schema(
                    listOf("id", "on"),
                    "id" to stringProp("The plugin's id."),
                    "on" to boolProp("True to enable, false to disable."),
                ),
            ) { args ->
                live(
                    "plugin_enable",
                    jsonOf("id" to args.optString("id"), "on" to args.optBoolean("on")),
                )
            }

            tools += McpTool(
                "plugin_remove",
                tr("Удалить установленный плагин.", "Remove an installed plugin."),
                schema(listOf("id"), "id" to stringProp("The plugin's id.")),
            ) { args ->
                live("plugin_remove", jsonOf("id" to args.optString("id")))
            }

            tools += McpTool(
                "restart",
                tr(
                    "Перезапустить TikTok. Подождите около 10 секунд перед следующим вызовом.",
                    "Restart TikTok. Wait about 10 seconds before the next call.",
                ),
                schema(),
            ) { live("restart") }

            tools += McpTool(
                "screens",
                tr(
                    "Какой экран впереди: activity и его видимые фрагменты с классами. Начните отсюда, чтобы найти, где что живёт.",
                    "Which screen is in front: the activity and its visible fragments, with their classes. Start here to find where something lives.",
                ),
                schema(),
            ) { live("screens") }

            tools += McpTool(
                "views",
                tr(
                    "Дерево view на экране: класс, id, текст, позиция, можно ли нажать. Так находят, за что зацепиться.",
                    "The views on the current screen as a tree: class, id, text, position, whether it's clickable. This is how you find what to hook.",
                ),
                schema(
                    emptyList(),
                    "under" to stringProp("Only inside this view id or class name."),
                    "depth" to intProp("How deep to walk; default 40."),
                ),
            ) { args ->
                live(
                    "views",
                    jsonOf(
                        "under" to args.optString("under"),
                        "depth" to args.optInt("depth", 40),
                    ),
                )
            }

            tools += McpTool(
                "find",
                tr(
                    "Найти на текущем экране views по тексту, id или имени класса.",
                    "Search the views on the current screen by text, id or class name.",
                ),
                schema(listOf("query"), "query" to stringProp("What to look for.")),
            ) { args -> live("find", jsonOf("query" to args.optString("query"))) }

            tools += McpTool(
                "classes",
                tr(
                    "Поиск классов TikTok и мода по имени. Имена TikTok в основном обфусцированы (X.0AbC), но экраны, модели и многое другое сохраняют настоящие имена.",
                    "Search TikTok's and the mod's classes by name. Most of TikTok's are obfuscated (X.0AbC), but screens, models and many others keep real names.",
                ),
                schema(
                    listOf("query"),
                    "query" to stringProp("Part of the class name."),
                    "limit" to intProp("At most how many names; default 100."),
                ),
            ) { args ->
                live(
                    "classes",
                    jsonOf(
                        "query" to args.optString("query"),
                        "limit" to args.optInt("limit", 100).coerceIn(1, 500),
                    ),
                )
            }

            tools += McpTool(
                "class",
                tr(
                    "Описание класса: поля, конструкторы и методы.",
                    "Describe a class: fields, constructors and methods.",
                ),
                schema(
                    listOf("name"),
                    "name" to stringProp("Full class name, like com.ss.android.ugc.aweme.main.MainActivity."),
                ),
            ) { args -> live("class", jsonOf("name" to args.optString("name"))) }

            tools += McpTool(
                "settings_open",
                tr("Открыть настройки MargyT.", "Open MargyT's settings."),
                schema(),
            ) { live("settings_open") }

            tools += McpTool(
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

        // ---- phone-assisted tools: need both a live link and phone control ----

        if (link.linked && brain.prefs.phoneControl) {
            tools += McpTool(
                "screenshot",
                tr(
                    "Снимок окна TikTok, как оно выглядит сейчас. Координаты в ответе подходят для margyt_tap. Видео-поверхности могут выйти чёрными.",
                    "A picture of TikTok's window as it is now, to check how something looks. Coordinates in the reply match margyt_tap. Video surfaces can come out black.",
                ),
                phoneSchema(),
            ) { args -> phoneLive(args, "screenshot") }

            tools += McpTool(
                "tap",
                tr("Нажать в TikTok в точке.", "Tap inside TikTok at a point."),
                phoneSchema(
                    listOf("x", "y"),
                    "x" to intProp("X in margyt_screenshot space."),
                    "y" to intProp("Y in margyt_screenshot space."),
                    "hold" to boolProp("Long press when true."),
                ),
            ) { args -> phoneLive(args, "tap") }

            tools += McpTool(
                "swipe",
                tr("Свайп внутри TikTok.", "Swipe inside TikTok."),
                phoneSchema(
                    listOf("x1", "y1", "x2", "y2"),
                    "x1" to intProp("Start X."),
                    "y1" to intProp("Start Y."),
                    "x2" to intProp("End X."),
                    "y2" to intProp("End Y."),
                    "ms" to intProp("Duration in milliseconds; default 300."),
                ),
            ) { args -> phoneLive(args, "swipe") }

            tools += McpTool(
                "type",
                tr(
                    "Вписать текст в поле, где сейчас фокус, внутри TikTok.",
                    "Write into the text field that has focus inside TikTok.",
                ),
                phoneSchema(listOf("text"), "text" to stringProp("Text to write.")),
            ) { args -> phoneLive(args, "type") }

            tools += McpTool(
                "back",
                tr("Нажать «Назад» в TikTok.", "Press back inside TikTok."),
                phoneSchema(),
            ) { args -> phoneLive(args, "back") }

            tools += McpTool(
                "open",
                tr(
                    "Открыть activity внутри TikTok или ссылку в TikTok.",
                    "Open an activity inside TikTok or a link in it.",
                ),
                phoneSchema(
                    emptyList(),
                    "activity" to stringProp("Full activity class name inside TikTok."),
                    "url" to stringProp("URL to open inside TikTok."),
                ),
            ) { args ->
                val extra = JSONObject()
                if (args.optString("activity").isNotEmpty()) extra.put("activity", args.optString("activity"))
                if (args.optString("url").isNotEmpty()) extra.put("url", args.optString("url"))
                if (extra.length() == 0) McpResult.text("Укажите activity или url.", true)
                else phoneLive(args, "open", extra)
            }

            tools += McpTool(
                "to_front",
                tr(
                    "Вывести TikTok на передний план, при необходимости через уведомление для человека.",
                    "Bring TikTok to the front, if needed through a notification for the person.",
                ),
                phoneSchema(),
            ) { args ->
                phoneDenied(args) ?: run {
                    val service = PhoneService.instance
                    if (service == null) {
                        McpResult.text("Сервис специальных возможностей выключен.", true)
                    } else {
                        McpResult.text(service.bringToFront(PhoneService.TIKTOK))
                    }
                }
            }
        }

        return tools
    }
}
