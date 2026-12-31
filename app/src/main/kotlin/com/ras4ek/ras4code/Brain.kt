package com.ras4ek.ras4code

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ras4ek.ras4code.data.Ask
import com.ras4ek.ras4code.data.ChatFile
import com.ras4ek.ras4code.data.Integration
import com.ras4ek.ras4code.data.Message
import com.ras4ek.ras4code.data.Model
import com.ras4ek.ras4code.data.Part
import com.ras4ek.ras4code.data.Prefs
import com.ras4ek.ras4code.data.Session
import com.ras4ek.ras4code.data.jsonOf
import com.ras4ek.ras4code.data.objects
import com.ras4ek.ras4code.data.str
import com.ras4ek.ras4code.engine.Api
import com.ras4ek.ras4code.engine.ClaudeCode
import com.ras4ek.ras4code.engine.Engine
import com.ras4ek.ras4code.engine.Linux
import com.ras4ek.ras4code.engine.EngineService
import com.ras4ek.ras4code.margyt.MargytLink
import com.ras4ek.ras4code.margyt.MargytTools
import com.ras4ek.ras4code.margyt.PluginBuilder
import com.ras4ek.ras4code.phone.PhoneControl
import com.ras4ek.ras4code.phone.PhoneService
import com.ras4ek.ras4code.phone.PhoneTools
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Everything the screens show and do. The work itself is opencode's, running inside the app. */
class Brain(app: Application) : AndroidViewModel(app) {
    private val ctx: Application get() = getApplication()
    val engine: Engine = (app as Ras4App).engine
    val api = Api(engine)
    val claude = ClaudeCode(app, engine)
    val margy = com.ras4ek.ras4code.data.Margy(app)
    /** The Margy Store profile, when signed in. */
    var margyMe by mutableStateOf<com.ras4ek.ras4code.data.MargyMe?>(null)
    val linux = Linux(app, engine)
    val local = com.ras4ek.ras4code.engine.Local(app)
    val phoneTools = PhoneTools()
    val pluginBuilder = PluginBuilder(app)
    val margytLink = MargytLink(app)
    val margytTools = MargytTools(app, engine, margytLink, pluginBuilder)
    /** Whether the accessibility service is connected; refreshed when the app comes back. */
    var phoneConnected by mutableStateOf(PhoneService.connected())
        private set
    var margytLinked by mutableStateOf(margytLink.linked)
        private set
    /** What went wrong starting the models on the phone, if anything. */
    var localError by mutableStateOf<String?>(null)
        private set

    init {
        (app as Ras4App).builtin.bind(this)
        engine.extraEnv = { claude.env() + linux.env(prefs.linux) + mapOf("OPENCODE_CONFIG_CONTENT" to builtIn()) }
        engine.beforeStart = {
            claude.writeResolv()
            linux.writeResolv(claude.dns())
            writePrompt()
        }
    }

    val linuxActive get() = prefs.linux && linux.installed

    /** null while starting, "" when ready, else what went wrong. */
    var engineError by mutableStateOf<String?>(null)
        private set
    val ready get() = engineError == ""

    var prefs by mutableStateOf(Prefs.load(app))
        private set
    var integrations by mutableStateOf<List<Integration>>(emptyList())
        private set
    var models by mutableStateOf<List<Model>>(emptyList())
        private set
    var defaultModel by mutableStateOf<String?>(null)
        private set
    val sessions = mutableStateListOf<Session>()
    var open by mutableStateOf<String?>(null)
        private set
    var messages by mutableStateOf<List<Message>>(emptyList())
        private set
    val busy = mutableStateMapOf<String, Boolean>()
    var asks by mutableStateOf<List<Ask>>(emptyList())
        private set
    var forms by mutableStateOf<List<JSONObject>>(emptyList())
        private set
    /** Errors from actions (sending, connecting), shown once. */
    var notice by mutableStateOf<String?>(null)

    val screens = mutableStateListOf<String>()
    var shared by mutableStateOf<Pair<String, List<String>>?>(null)

    /**
     * Text streamed for the answer being written, in the order it began. Text and reasoning
     * are counted apart in opencode (each starts at ordinal 0), so a piece is known by all three.
     */
    private class Live(val message: String, val reasoning: Boolean, val ordinal: Int, val text: String)
    private val live = mutableStateListOf<Live>()
    private var refetchMessages: Job? = null
    private var refetchSessions: Job? = null
    private var listenJob: Job? = null

    init {
        viewModelScope.launch { boot() }
        viewModelScope.launch { runCatching { margyMe = margy.me() }; syncSoon(1500) }
    }

    suspend fun margySignIn(google: Boolean, open: (String) -> Unit) {
        margyMe = if (google) margy.google(open) else margy.telegram(open)
        syncSoon(500)
    }

    suspend fun margyEdit(display: String? = null, nick: String? = null, bio: String? = null, dmOpen: Boolean? = null) {
        margyMe = margy.edit(display, nick, bio, dmOpen)
    }

    suspend fun margyAvatar(uri: Uri) {
        val bytes = withContext(Dispatchers.IO) { File(importPicture(uri) ?: error("?")).readBytes() }
        margy.setAvatar(bytes, "image/jpeg")
        margyMe = margy.me()
    }

    suspend fun margyUnlink(what: String) {
        margy.unlink(what)
        margyMe = margy.me()
    }

    // ---- chats on the Margy server ----

    var syncing by mutableStateOf(false)
        private set
    var syncError by mutableStateOf<String?>(null)
        private set
    private var syncJob: Job? = null
    private val syncFile get() = File(ctx.filesDir, "sync.json")

    /** What each chat looked like at the last sync, here and on the server: chat id to (local, remote) update times. */
    private fun syncState(): MutableMap<String, Pair<Long, Long>> = runCatching {
        val o = JSONObject(syncFile.readText())
        o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { it.getLong(0) to it.getLong(1) } }.toMutableMap()
    }.getOrDefault(mutableMapOf())

    private fun saveSync(state: Map<String, Pair<Long, Long>>) {
        val o = JSONObject()
        for ((k, v) in state) o.put(k, JSONArray().put(v.first).put(v.second))
        syncFile.writeText(o.toString())
    }

    fun syncSoon(delayMs: Long = 4000) {
        if (!prefs.sync || margyMe == null) return
        syncJob?.cancel()
        syncJob = viewModelScope.launch { delay(delayMs); syncNow() }
    }

    /**
     * Two-way, by update times: what changed here goes up, what changed elsewhere comes down
     * (opencode's own export and import), and a chat deleted on one side goes on the other.
     */
    suspend fun syncNow() {
        if (!prefs.sync || margyMe == null || !ready || syncing) return
        syncing = true
        syncError = null
        try {
            loadSessions()
            val state = syncState()
            val remote = margy.chats().associateBy { it.id }
            val local = sessions.toList().associateBy { it.id }
            for ((id, s) in local) {
                if (busy[id] == true) continue
                val was = state[id]
                val r = remote[id]
                val changedHere = was == null || s.updated > was.first
                val changedThere = r != null && (was == null || r.updated > was.second)
                when {
                    r == null && was != null -> { api.delete("/api/session/$id"); state.remove(id) }
                    changedThere && (!changedHere || r!!.updated > s.updated) -> {
                        val got = pull(id)
                        if (got != null) state[id] = got to r!!.updated
                    }
                    changedHere -> {
                        val data = api.get("/api/experimental/session/$id/export").getJSONObject("data")
                        margy.putChat(id, s.title, s.updated, data.toString().toByteArray())
                        state[id] = s.updated to s.updated
                    }
                }
            }
            for ((id, r) in remote) {
                if (id in local) continue
                if (id in state) { margy.deleteChat(id); state.remove(id); continue }
                val got = pull(id)
                if (got != null) state[id] = got to r.updated
            }
            saveSync(state)
            loadSessions()
            open?.let { loadMessages(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            syncError = e.message ?: e.toString()
        } finally {
            syncing = false
        }
    }

    /** Brings one chat down from the server in place of the local one; returns its new local update time. */
    private suspend fun pull(id: String): Long? {
        val o = JSONObject(margy.getChat(id).toString(Charsets.UTF_8)).let { it.optJSONObject("data") ?: it }
        runCatching { api.delete("/api/session/$id") }
        val made = api.post("/api/experimental/session/import", jsonOf("info" to o.getJSONObject("info"),
            "messages" to o.getJSONArray("messages"), "location" to jsonOf("directory" to folder().absolutePath)))
        return made.optJSONObject("data")?.optJSONObject("time")?.optLong("updated")
    }

    fun margySignOut() = viewModelScope.launch {
        margy.signOut()
        margyMe = null
    }

    private suspend fun boot() {
        engineError = if (engine.running) "" else null
        withContext(Dispatchers.IO) { runCatching { (ctx as? Ras4App)?.builtin?.start() } }
        // the local server goes first: opencode is told its address when it starts
        localError = runCatching { local.start(prefs.localContext, 0) }.exceptionOrNull()?.message
        if (!engine.running) {
            try {
                engine.start()
            } catch (e: Exception) {
                engineError = e.message ?: e.toString()
                return
            }
        }
        engineError = ""
        EngineService.start(ctx)
        refreshAll()
        resumeLast()
        listenJob?.cancel()
        listenJob = viewModelScope.launch { listen() }
        syncSoon(1000)
    }

    /** After the app comes back, reopen the chat that was on screen so a running answer is visible again. */
    private fun resumeLast() {
        val last = prefs.lastSession
        if (open == null && last.isNotBlank() && sessions.any { it.id == last }) openSession(last)
    }

    fun restart() {
        listenJob?.cancel()
        engine.stop()
        local.stop()
        viewModelScope.launch { boot() }
    }

    /** Re-read the state of the accessibility service and the MargyT link after returning to the app. */
    fun refreshRuntime() {
        phoneConnected = PhoneService.connected()
        margytLinked = margytLink.linked
    }

    fun setPhoneControl(on: Boolean) {
        if (prefs.phoneControl == on) return
        update { it.copy(phoneControl = on) }
        if (!on) PhoneControl.revoke()
        restart()
    }

    /** The person pressed "take control back" while the agent had the phone. */
    fun revokePhoneControl() {
        PhoneControl.revoke()
        phoneConnected = PhoneService.connected()
    }

    /** Opens MargyT's DevLink pairing screen. */
    fun margytPairIntent(): android.content.Intent =
        android.content.Intent().setClassName("cat.narezany.margyt", "cat.narezany.margyt.DevLinkActivity")

    fun onMargytPaired(resultCode: Int, data: android.content.Intent?) {
        if (resultCode == android.app.Activity.RESULT_OK && data != null) {
            val port = data.getIntExtra("port", 0)
            val token = data.getStringExtra("token").orEmpty()
            if (port > 0 && token.isNotEmpty()) {
                margytLink.pair(port, token)
                margytLinked = true
                restart()
                return
            }
        }
        margytPairFailed()
    }

    fun margytPairFailed() {
        notice = tr(
            "MargyT не подключился. Официальный MargyT принимает только подпись MargyCode, поэтому живое подключение с Ras4.Code не работает; плагины .mtp всё равно собираются на телефоне и ставятся вручную.",
            "MargyT didn't pair. Official MargyT only accepts MargyCode's signature, so live pairing with Ras4.Code won't work; .mtp plugins are still built on the phone and installed by hand.",
        )
    }

    fun disconnectMargyt() {
        margytLink.clear()
        margytLinked = false
        restart()
    }

    override fun onCleared() {
        listenJob?.cancel()
        if (busy.values.any { it }) {
            // keep the engine and the foreground service alive so the running answer finishes with the screen off
            EngineService.setBusy(ctx, true)
        } else {
            engine.stop()
            local.stop()
            EngineService.stop(ctx)
            (ctx as? Ras4App)?.builtin?.stop()
        }
    }

    private suspend fun guard(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            notice = e.message ?: e.toString()
        }
    }

    suspend fun refreshAll() {
        guard { loadProviders() }
        guard { loadSessions() }
        guard { loadAsks() }
    }

    suspend fun loadProviders() {
        integrations = api.get("/api/integration").optJSONArray("data").objects().map { Integration.from(it) }
            .sortedBy { it.name.lowercase() }
        models = api.get("/api/model").optJSONArray("data").objects().map { Model.from(it) }
            .sortedWith(compareBy<Model> { it.provider }.thenByDescending { it.released })
        defaultModel = runCatching { api.get("/api/model/default").optJSONObject("data") }.getOrNull()
            ?.let { "${it.str("providerID")}/${it.str("id")}" }
    }

    private suspend fun loadSessions() {
        val list = api.get("/api/session").optJSONArray("data").objects()
            .filter { it.str("parentID") == null }
            .map { Session.from(it) }
        sessions.clear()
        sessions.addAll(list.sortedByDescending { it.updated })
        for (s in list) busy[s.id] = s.busy
        updateService()
    }

    private suspend fun loadMessages(id: String) {
        val raw = api.get("/api/session/$id/message?limit=200").optJSONArray("data").objects()
        val list = withContext(Dispatchers.IO) { raw.mapNotNull { Message.from(it, ::attachment) }.reversed() }
        if (open == id) messages = list
    }

    /** The file itself when it is still on the phone, else its bytes from opencode written to the cache once. */
    private fun attachment(message: String, index: Int, f: JSONObject): ChatFile? {
        val sourceName = f.str("name")?.takeIf { it.isNotBlank() } ?: "file"
        val mime = f.str("mime")?.takeIf { it.isNotBlank() } ?: ChatFile.mimeOf(sourceName)
        val src = f.optJSONObject("source")?.str("uri")?.takeIf { it.startsWith("file://") }?.removePrefix("file://")
        if (src != null) {
            val existing = File(src)
            if (existing.isFile) return ChatFile(existing.absolutePath, sourceName, mime, existing.length())
        }
        val data = f.str("data") ?: return null
        val safe = safeName(sourceName)
        val out = File(ctx.cacheDir, "attachments/${message}_$index/$safe")
        if (!out.exists()) runCatching {
            out.parentFile?.mkdirs()
            out.writeBytes(android.util.Base64.decode(data, android.util.Base64.DEFAULT))
        }
        return if (out.isFile) ChatFile(out.absolutePath, sourceName, mime, out.length()) else null
    }

    private suspend fun loadAsks() {
        asks = api.get("/api/permission/request").optJSONArray("data").objects().map { Ask.from(it) }
        val id = open
        forms = if (id == null) emptyList() else runCatching {
            api.get("/api/session/$id/form").optJSONArray("data").objects()
        }.getOrDefault(emptyList())
    }

    private fun soonMessages(settled: Boolean = false) {
        val id = open ?: return
        refetchMessages?.cancel()
        refetchMessages = viewModelScope.launch {
            delay(120)
            guard { loadMessages(id) }
            // once a turn is over the stored messages hold everything that streamed
            if (settled && busy[id] != true) live.clear()
        }
    }

    private fun soonSessions() {
        refetchSessions?.cancel()
        refetchSessions = viewModelScope.launch {
            delay(300)
            guard { loadSessions() }
        }
    }

    /** opencode's event stream: reconnects by itself after a drop, and restarts a dead engine. */
    private suspend fun listen() {
        while (true) {
            try {
                api.events { e -> viewModelScope.launch { onEvent(e) } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            delay(1000)
            if (!engine.running) {
                engineError = tr("Переподключаюсь к opencode…", "Reconnecting to opencode…")
                val ok = runCatching { engine.start() }.isSuccess
                if (!ok) {
                    engineError = tr("opencode остановился", "opencode stopped") + "\n" + engine.log.readText().takeLast(1200)
                    delay(3000)
                    continue
                }
                engineError = ""
                refreshAll()
                resumeLast()
            } else {
                guard { loadSessions(); loadAsks() }
            }
            soonMessages()
        }
    }

    private fun onEvent(e: JSONObject) {
        val type = e.str("type") ?: return
        val data = e.optJSONObject("data") ?: JSONObject()
        val sid = data.str("sessionID")
        when {
            type == "session.text.delta" || type == "session.reasoning.delta" -> {
                if (sid != open) return
                val message = data.str("assistantMessageID") ?: return
                val reasoning = type == "session.reasoning.delta"
                val ordinal = data.optInt("ordinal")
                val delta = data.str("delta") ?: ""
                val at = live.indexOfFirst { it.message == message && it.reasoning == reasoning && it.ordinal == ordinal }
                if (at < 0) live += Live(message, reasoning, ordinal, delta)
                else live[at] = Live(message, reasoning, ordinal, live[at].text + delta)
                return
            }
            type == "session.execution.started" && sid != null -> { busy[sid] = true; updateService() }
            type.startsWith("session.execution.") && sid != null -> {
                busy[sid] = false
                syncSoon()
                updateService()
                soonSessions()
                if (sid == open) { soonMessages(settled = true); return }
            }
            type == "session.created" || type == "session.renamed" || type == "session.deleted" ||
                type == "session.model.selected" -> soonSessions()
            type.startsWith("permission.") || type.startsWith("form.") || type.startsWith("session.form") -> {
                viewModelScope.launch { guard { loadAsks() } }
            }
            type.startsWith("integration.") || type.startsWith("credential.") || type.startsWith("config.") ||
                type.startsWith("provider.") || type.startsWith("model.") || type.startsWith("catalog.") -> {
                viewModelScope.launch { guard { loadProviders() } }
            }
        }
        if (sid != null && sid == open && type.startsWith("session.")) soonMessages()
    }

    private fun updateService() {
        EngineService.setBusy(ctx, busy.values.any { it })
    }

    /** The open chat's messages with whatever is still streaming laid over them. */
    fun shown(): List<Message> {
        if (live.isEmpty()) return messages
        val byMessage = live.toList().groupBy { it.message }
        fun part(l: Live): Part = if (l.reasoning) Part.Reasoning(l.text, 0) else Part.Text(l.text)
        val out = messages.map { m ->
            val pieces = byMessage[m.id] ?: return@map m
            val parts = m.parts.toMutableList()
            for (l in pieces) {
                // the ordinal-th stored part of the same kind, if opencode has kept it already
                val same = parts.withIndex().filter { (_, p) -> if (l.reasoning) p is Part.Reasoning else p is Part.Text }
                val stored = same.getOrNull(l.ordinal)
                if (stored == null) parts += part(l)
                else {
                    val old = when (val p = stored.value) { is Part.Text -> p.text; is Part.Reasoning -> p.text; else -> "" }
                    if (old.length < l.text.length) parts[stored.index] = part(l)
                }
            }
            Message(m.id, m.role, parts = parts, model = m.model, error = m.error, tokensIn = m.tokensIn,
                tokensOut = m.tokensOut, done = m.done)
        }.toMutableList()
        for ((id, pieces) in byMessage) if (out.none { it.id == id }) {
            out += Message(id, "assistant", parts = pieces.map { part(it) }, done = false)
        }
        return out
    }

    // ---- models ----

    fun model(ref: String?) = models.firstOrNull { it.ref == ref }

    fun providerName(id: String) = if (id == com.ras4ek.ras4code.engine.Local.PROVIDER) tr("На телефоне", "On the phone")
        else integrations.firstOrNull { it.id == id }?.name ?: id

    fun session(id: String? = open) = sessions.firstOrNull { it.id == id }

    fun currentModel(): Model? = model(session()?.model) ?: model(prefs.model) ?: model(defaultModel) ?: models.firstOrNull()

    fun variantOf(m: Model) = prefs.variants[m.ref]?.takeIf { it in m.variants } ?: ""

    fun update(change: (Prefs) -> Prefs) {
        prefs = change(prefs)
        val now = prefs
        viewModelScope.launch(Dispatchers.IO) { Prefs.save(ctx, now) }
    }

    private fun ref(m: Model) = jsonOf("id" to m.id, "providerID" to m.provider, "variant" to variantOf(m).ifEmpty { null })

    fun pick(m: Model) {
        update { it.copy(model = m.ref, recent = (listOf(m.ref) + it.recent.filter { r -> r != m.ref }).take(8)) }
        val id = open ?: return
        viewModelScope.launch { guard { api.post("/api/session/$id/model", jsonOf("model" to ref(m))); loadSessions() } }
    }

    fun setVariant(m: Model, v: String) {
        update { it.copy(variants = if (v.isEmpty()) it.variants - m.ref else it.variants + (m.ref to v)) }
        val id = open ?: return
        if (session()?.model == m.ref) viewModelScope.launch { guard { api.post("/api/session/$id/model", jsonOf("model" to ref(m))) } }
    }

    fun isLocal(m: Model) = m.provider == com.ras4ek.ras4code.engine.Local.PROVIDER

    /** opencode's own agent with tools, or the plain chat for models on the phone unless asked otherwise. */
    fun agentFor(m: Model) = if (isLocal(m) && !prefs.localTools) "chat" else "build"

    fun setLocalTools(on: Boolean) {
        update { it.copy(localTools = on) }
        val id = open ?: return
        val m = currentModel() ?: return
        viewModelScope.launch { guard { api.post("/api/session/$id/agent", jsonOf("agent" to agentFor(m))); loadSessions() } }
    }

    fun favourite(m: Model) = update {
        it.copy(favourites = if (m.ref in it.favourites) it.favourites - m.ref else it.favourites + m.ref)
    }

    // ---- chats ----

    fun openSession(id: String?) {
        open = id
        update { it.copy(lastSession = id.orEmpty()) }
        messages = emptyList()
        live.clear()
        if (id != null) viewModelScope.launch { guard { loadMessages(id); loadAsks() } }
    }

    fun rename(s: Session, title: String) = viewModelScope.launch {
        guard { api.call("PATCH", "/api/session/${s.id}", jsonOf("title" to title.trim())); loadSessions() }
    }

    fun togglePin(id: String) = update {
        it.copy(pinned = if (id in it.pinned) it.pinned - id else it.pinned + id)
    }

    fun delete(s: Session) = viewModelScope.launch {
        guard {
            api.delete("/api/session/${s.id}")
            if (s.id in prefs.pinned) update { it.copy(pinned = it.pinned - s.id) }
            if (prefs.sync && margyMe != null) runCatching {
                margy.deleteChat(s.id)
                saveSync(syncState().also { it.remove(s.id) })
            }
            if (open == s.id) openSession(null)
            loadSessions()
        }
    }

    fun send(text: String, files: List<String>) {
        val m = currentModel() ?: return
        viewModelScope.launch {
            guard {
                var id = open
                if (id == null) {
                    val dir = folder()
                    id = api.post("/api/session", jsonOf("model" to ref(m), "agent" to agentFor(m),
                        "location" to jsonOf("directory" to dir.absolutePath))).getJSONObject("data").getString("id")
                    open = id
                    update { it.copy(lastSession = id.orEmpty()) }
                    messages = emptyList()
                    live.clear()
                } else if (session(id)?.model != m.ref || session(id)?.variant.orEmpty() != variantOf(m)) {
                    api.post("/api/session/$id/model", jsonOf("model" to ref(m)))
                }
                if (session(id)?.agent != null && session(id)?.agent != agentFor(m)) {
                    runCatching { api.post("/api/session/$id/agent", jsonOf("agent" to agentFor(m))) }
                }
                prompt(id, text, files)
                loadSessions()
                loadMessages(id)
            }
        }
    }

    private suspend fun prompt(id: String, text: String, files: List<String>) {
        val list = JSONArray()
        for (p in files) list.put(jsonOf("uri" to "file://$p", "name" to File(p).name))
        busy[id] = true
        api.post("/api/session/$id/prompt", jsonOf("text" to text.trim(), "files" to list.takeIf { it.length() > 0 }))
    }

    fun stop() {
        val id = open ?: return
        viewModelScope.launch { guard { api.post("/api/session/$id/interrupt") } }
    }

    /** Rolls the chat back to before a message of the person's, then sends it again, changed or not. */
    fun resend(user: Message, text: String = user.text) {
        val id = open ?: return
        viewModelScope.launch {
            guard {
                api.post("/api/session/$id/revert/stage", jsonOf("messageID" to user.id))
                api.post("/api/session/$id/revert/commit")
                live.clear()
                prompt(id, text, user.files.map { it.path }.filter { File(it).isFile })
                loadMessages(id)
            }
        }
    }

    fun again() {
        val last = messages.lastOrNull { it.user } ?: return
        resend(last)
    }

    fun reply(ask: Ask, decision: String) = viewModelScope.launch {
        guard {
            api.post("/api/session/${ask.session}/permission/${ask.id}/reply", jsonOf("decision" to decision))
            loadAsks()
        }
    }

    fun answer(form: JSONObject, answer: JSONObject) = viewModelScope.launch {
        guard {
            api.post("/api/session/${form.str("sessionID")}/form/${form.str("id")}/reply", jsonOf("answer" to answer))
            loadAsks()
        }
    }

    fun dismiss(form: JSONObject) = viewModelScope.launch {
        guard {
            api.delete("/api/session/${form.str("sessionID")}/form/${form.str("id")}")
            loadAsks()
        }
    }

    // ---- export and import, in opencode's own transfer format ----

    suspend fun exportSession(id: String, to: Uri) {
        val data = api.get("/api/experimental/session/$id/export").getJSONObject("data")
        withContext(Dispatchers.IO) {
            ctx.contentResolver.openOutputStream(to, "wt")!!.use { it.write(data.toString(1).toByteArray()) }
        }
    }

    fun importSession(from: Uri) = viewModelScope.launch {
        guard {
            val text = withContext(Dispatchers.IO) {
                ctx.contentResolver.openInputStream(from)!!.use { it.readBytes().toString(Charsets.UTF_8) }
            }
            val o = JSONObject(text).let { it.optJSONObject("data") ?: it }
            if (!o.has("info") || !o.has("messages")) error(tr("Это не выгрузка диалога opencode", "This isn't an opencode chat export"))
            val body = jsonOf("info" to o.getJSONObject("info"), "messages" to o.getJSONArray("messages"),
                "location" to jsonOf("directory" to folder().absolutePath))
            val made = try {
                api.post("/api/experimental/session/import", body)
            } catch (e: com.ras4ek.ras4code.engine.ApiError) {
                if (e.code == 409) error(tr("Этот диалог уже есть в приложении", "This chat is already in the app")) else throw e
            }
            loadSessions()
            made.optJSONObject("data")?.str("id")?.let { openSession(it) }
        }
    }

    // ---- providers ----

    suspend fun connectKey(integration: String, key: String) {
        api.post("/api/integration/${Api.enc(integration)}/connect/key", jsonOf("key" to key.trim()))
        loadProviders()
    }

    /** Writes an OpenAI- or Anthropic-compatible provider into opencode.json and reloads opencode. */
    suspend fun saveCustomProvider(id: String, displayName: String, adapter: String, baseUrl: String, apiKey: String, modelsText: String) {
        val clean = id.trim().lowercase().replace(Regex("[^a-z0-9._-]+"), "-").trim('-')
        if (clean.isEmpty()) error(tr("Введите id провайдера (латиницей)", "Enter a provider id (letters and digits)"))
        if (baseUrl.isBlank()) error(tr("Введите адрес API (base URL)", "Enter the API base URL"))
        val c = readConfig()
        val providers = c.optJSONObject("providers") ?: JSONObject().also { c.put("providers", it) }
        val p = providers.optJSONObject(clean) ?: JSONObject()
        p.put("name", displayName.trim().ifBlank { clean })
        p.put("package", adapter)
        val settings = p.optJSONObject("settings") ?: JSONObject().also { p.put("settings", it) }
        settings.put("baseURL", baseUrl.trim().trimEnd('/'))
        if (apiKey.isNotBlank()) settings.put("apiKey", apiKey.trim())
        val models = p.optJSONObject("models") ?: JSONObject().also { p.put("models", it) }
        for (line in modelsText.split('\n', ',')) {
            val mid = line.trim()
            if (mid.isEmpty()) continue
            if (!models.has(mid)) models.put(mid, JSONObject().put("name", mid))
        }
        providers.put(clean, p)
        saveConfig(c.toString(2))
    }

    suspend fun disconnect(integration: String) {
        val creds = api.get("/api/credential").optJSONArray("data").objects().filter { it.str("integrationID") == integration }
        for (c in creds) api.delete("/api/credential/${Api.enc(c.str("id") ?: continue)}")
        loadProviders()
    }

    /** Starts a sign-in through the browser; returns the attempt (url, instructions, mode). */
    suspend fun oauth(integration: String, method: String?): JSONObject =
        api.post("/api/integration/${Api.enc(integration)}/connect/oauth", jsonOf("methodID" to method)).getJSONObject("data")

    suspend fun oauthStatus(integration: String, attempt: String): String =
        api.get("/api/integration/${Api.enc(integration)}/connect/oauth/${Api.enc(attempt)}").optJSONObject("data")?.str("status") ?: "pending"

    suspend fun oauthComplete(integration: String, attempt: String, code: String) {
        api.post("/api/integration/${Api.enc(integration)}/connect/oauth/${Api.enc(attempt)}/complete", jsonOf("code" to code.trim()))
    }

    /** Tells opencode the person chose Claude Code, once `claude auth login` has gone through. */
    suspend fun connectClaude() {
        api.post("/api/integration/${ClaudeCode.ID}/connect/external", jsonOf("methodID" to ClaudeCode.METHOD))
        // opencode asks Claude Code for its models in the background; they come a few seconds later
        repeat(20) {
            loadProviders()
            if (models.any { it.provider == ClaudeCode.ID }) return
            delay(1500)
        }
    }

    /** opencode's own limits: the Go allowance and Console budgets, when signed in to an opencode account. */
    suspend fun opencodeLimits(): JSONObject? = api.get("/api/experimental/usage/limits").optJSONObject("data")

    // ---- skills and MCP servers ----

    val skillsDir get() = File(engine.config, "skills")

    suspend fun skills(): List<JSONObject> = api.get("/api/skill").optJSONArray("data").objects()

    suspend fun mcpServers(): List<JSONObject> = api.get("/api/mcp").optJSONArray("data").objects()

    /** A skill from a file: a SKILL.md alone, or a zip with one (and its scripts and references). */
    suspend fun installSkill(uri: Uri, name: String) {
        withContext(Dispatchers.IO) {
            val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            if (name.endsWith(".zip", true) || (bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte())) {
                val entries = mutableListOf<Pair<String, ByteArray>>()
                java.util.zip.ZipInputStream(bytes.inputStream()).use { z ->
                    while (true) {
                        val e = z.nextEntry ?: break
                        if (!e.isDirectory && !e.name.contains("..")) entries += e.name to z.readBytes()
                    }
                }
                val skill = entries.map { it.first }.filter { it.substringAfterLast('/') == "SKILL.md" }.minByOrNull { it.count { c -> c == '/' } }
                    ?: error(tr("В архиве нет SKILL.md", "There's no SKILL.md in the archive"))
                val root = skill.substringBeforeLast('/', "")
                val folder = File(skillsDir, root.substringAfterLast('/').ifEmpty { name.substringBeforeLast('.') })
                folder.deleteRecursively()
                for ((path, data) in entries) {
                    if (root.isNotEmpty() && !path.startsWith("$root/")) continue
                    val out = File(folder, path.removePrefix(if (root.isEmpty()) "" else "$root/"))
                    out.parentFile?.mkdirs()
                    out.writeBytes(data)
                }
            } else {
                val text = bytes.toString(Charsets.UTF_8)
                val title = Regex("(?m)^name:\\s*[\"']?([^\"'\\n]+)").find(text)?.groupValues?.get(1)?.trim()
                    ?: name.substringBeforeLast('.').takeIf { it != "SKILL" } ?: "skill"
                val folder = File(skillsDir, title.lowercase().replace(Regex("[^a-z0-9._-]+"), "-"))
                folder.mkdirs()
                File(folder, "SKILL.md").writeText(text)
            }
        }
        reload()
    }

    /** Only the skills that live in the app's own skills folder can be removed from here. */
    fun removable(skillPath: String) = File(skillPath).absolutePath.startsWith(skillsDir.absolutePath + "/")

    suspend fun removeSkill(skillPath: String) {
        if (!removable(skillPath)) return
        withContext(Dispatchers.IO) { File(skillPath).parentFile?.deleteRecursively() }
        reload()
    }

    private suspend fun readConfig(): JSONObject = withContext(Dispatchers.IO) {
        val text = configFile.takeIf { it.exists() }?.readText().orEmpty()
        if (text.isBlank()) JSONObject().put("\$schema", "https://opencode.ai/config.json")
        else JSONObject(text.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n"))
    }

    suspend fun addMcp(name: String, server: JSONObject) {
        val c = readConfig()
        val mcp = c.optJSONObject("mcp") ?: JSONObject().also { c.put("mcp", it) }
        val servers = mcp.optJSONObject("servers") ?: JSONObject().also { mcp.put("servers", it) }
        servers.put(name, server)
        saveConfig(c.toString(2))
    }

    suspend fun removeMcp(name: String) {
        val c = readConfig()
        c.optJSONObject("mcp")?.optJSONObject("servers")?.remove(name)
        saveConfig(c.toString(2))
    }

    // ---- the app's own instructions ----

    private val promptFile get() = File(engine.home, ".config/ras4code/ras4code.md")

    /** What the model is told about Ras4.Code, kept apart from the person's own AGENTS.md. */
    private fun writePrompt() {
        promptFile.parentFile?.mkdirs()
        val base = ctx.assets.open("ras4code.md").use { it.readBytes().toString(Charsets.UTF_8) }
        val extra = ctx.assets.open(if (linuxActive) "linux.md" else "android.md").use { it.readBytes().toString(Charsets.UTF_8) }
        val phone = ctx.assets.open(if (prefs.phoneControl) "phone.md" else "phone_off.md").use { it.readBytes().toString(Charsets.UTF_8) }
        val margyt = ctx.assets.open(if (margytLinked) "margyt.md" else "margyt_off.md").use { it.readBytes().toString(Charsets.UTF_8) }
        promptFile.writeText(base + "\n" + extra + "\n" + phone + "\n" + margyt)
    }

    private fun builtIn(): String {
        val o = jsonOf("instructions" to JSONArray().put(promptFile.absolutePath))
        local.provider(prefs.localContext)?.let { o.put("providers", jsonOf(com.ras4ek.ras4code.engine.Local.PROVIDER to it)) }
        val servers = (ctx as? Ras4App)?.builtin?.serversConfig()
        if (servers != null && servers.length() > 0) o.put("mcp", jsonOf("servers" to servers))
        // A plain conversation without tools: opencode then sends ~600 tokens instead of ~6000, which on a
        // phone's processor is the difference between seconds and minutes before the first word.
        o.put("agents", jsonOf("chat" to jsonOf(
            "description" to "Conversation without tools",
            "mode" to "primary",
            "permissions" to JSONArray().put(jsonOf("action" to "*", "resource" to "*", "effect" to "deny")),
        )))
        return o.toString()
    }

    // ---- folders ----

    /** The phone's shared storage, where the person's own files are. */
    val phone: File get() = android.os.Environment.getExternalStorageDirectory()

    /** Whether the app may reach every file; re-read when the person comes back from the system settings. */
    var filesGranted by mutableStateOf(allFiles())
        private set

    fun checkFiles() { filesGranted = allFiles() }

    private fun allFiles() = Build.VERSION.SDK_INT < 30 || android.os.Environment.isExternalStorageManager()

    /** Where a new chat works: the chosen folder when the app may reach it, else its own workspace. */
    fun folder(): File {
        val f = prefs.folder.takeIf { it.isNotBlank() }?.let { File(it) }
        return if (f != null && filesGranted && (f.isDirectory || f.mkdirs())) f else engine.workspace
    }

    fun folderLabel(path: String?): String = when {
        path == null || path == engine.workspace.absolutePath -> tr("Папка приложения", "App folder")
        path == phone.absolutePath -> tr("Память телефона", "Phone storage")
        path.startsWith(phone.absolutePath + "/") -> path.removePrefix(phone.absolutePath + "/")
        else -> path
    }

    // ---- opencode's own files ----

    val configFile get() = File(engine.config, "opencode.json")
    val rulesFile get() = File(engine.config, "AGENTS.md")

    suspend fun saveConfig(text: String) {
        if (text.isNotBlank()) JSONObject(text.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n"))
        withContext(Dispatchers.IO) { engine.config.mkdirs(); configFile.writeText(text) }
        reload()
    }

    suspend fun saveRules(text: String) {
        withContext(Dispatchers.IO) { engine.config.mkdirs(); rulesFile.writeText(text) }
        reload()
    }

    suspend fun reload() {
        runCatching { api.post("/api/location/reload") }
        loadProviders()
    }

    // ---- attached files ----

    private fun displayName(uri: Uri): String? = runCatching {
        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun safeName(raw: String): String {
        val cleaned = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1F<>:\"|?*]"), "_").trim().trim('.')
        return cleaned.ifBlank { "file" }.take(120)
    }

    /** Copies a picture into the app, downscaled to what models look at anyway, keeping a readable file name. */
    suspend fun importPicture(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                    val side = maxOf(info.size.width, info.size.height)
                    if (side > 1568) {
                        val k = 1568f / side
                        d.setTargetSize((info.size.width * k).toInt(), (info.size.height * k).toInt())
                    }
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val raw = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }
                val side = maxOf(raw.width, raw.height)
                if (side > 1568) Bitmap.createScaledBitmap(raw, raw.width * 1568 / side, raw.height * 1568 / side, true) else raw
            }
            val base = displayName(uri)?.substringBeforeLast('.')?.let { safeName(it) }?.takeIf { it.isNotBlank() && it != "file" } ?: "image"
            val dir = File(ctx.filesDir, "chat_uploads/${UUID.randomUUID()}").apply { mkdirs() }
            val out = File(dir, "$base.jpg")
            out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            out.absolutePath
        }.getOrNull()
    }

    // ---- wallpapers ----

    private val wallpaperDir get() = File(ctx.filesDir, "wallpapers")

    /** Keeps a chosen gallery picture as the chat wallpaper, downscaled so it stays light on RAM. */
    suspend fun setWallpaper(uri: Uri) {
        val saved = withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                    val side = maxOf(info.size.width, info.size.height)
                    if (side > 1600) {
                        val k = 1600f / side
                        d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
                    }
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                val dir = wallpaperDir.apply { mkdirs() }
                val out = File(dir, "wall-${System.currentTimeMillis()}.jpg")
                out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                bitmap.recycle()
                out.absolutePath
            }.getOrNull()
        }
        if (saved == null) {
            notice = tr("Не удалось поставить эту картинку. Попробуйте другую.", "Couldn't use that picture. Try another one.")
            return
        }
        val old = prefs.wallpaper
        update { it.copy(wallpaper = saved) }
        withContext(Dispatchers.IO) {
            runCatching {
                if (old.isNotBlank() && old != saved && File(old).parentFile?.absolutePath == wallpaperDir.absolutePath) File(old).delete()
            }
        }
    }

    /** Removes the gallery wallpaper, leaving the built-in background choice in charge. */
    fun clearWallpaper() {
        val old = prefs.wallpaper
        update { it.copy(wallpaper = "") }
        if (old.isNotBlank()) viewModelScope.launch(Dispatchers.IO) {
            runCatching { if (File(old).parentFile?.absolutePath == wallpaperDir.absolutePath) File(old).delete() }
        }
    }

    /** Picks a built-in live background; a custom gallery picture is turned off so the choice is visible. */
    fun setBackground(kind: String) {
        val old = prefs.wallpaper
        update { it.copy(background = kind, wallpaper = "") }
        if (old.isNotBlank()) viewModelScope.launch(Dispatchers.IO) {
            runCatching { if (File(old).parentFile?.absolutePath == wallpaperDir.absolutePath) File(old).delete() }
        }
    }

    /** Copies any file the person picked into the app (opencode attachments are limited to 20 MB). */
    suspend fun importFile(uri: Uri): String? = withContext(Dispatchers.IO) {
        val original = displayName(uri)?.let { safeName(it) } ?: "file-${System.currentTimeMillis()}"
        val dir = File(ctx.filesDir, "chat_uploads/${UUID.randomUUID()}").apply { mkdirs() }
        val out = File(dir, original)
        try {
            val limit = 20L * 1024 * 1024
            val input = ctx.contentResolver.openInputStream(uri) ?: error(tr("Не удалось открыть файл", "Couldn't open the file"))
            var tooBig = false
            input.use { ins ->
                out.outputStream().use { outs ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > limit) { tooBig = true; break }
                        outs.write(buf, 0, n)
                    }
                }
            }
            if (tooBig) {
                out.parentFile?.deleteRecursively()
                withContext(Dispatchers.Main) {
                    notice = tr("Файл больше 20 МБ: opencode не принимает такие вложения.",
                        "The file is over 20 MB: opencode doesn't accept attachments that big.")
                }
                null
            } else out.absolutePath
        } catch (e: Throwable) {
            out.parentFile?.deleteRecursively()
            withContext(Dispatchers.Main) {
                notice = tr("Не получилось прикрепить файл: ${e.message ?: "ошибка"}",
                    "Couldn't attach the file: ${e.message ?: "error"}")
            }
            null
        }
    }
}
