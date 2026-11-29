package com.biaruuu.kiro.data

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * The live channel every open phone keeps to the Kiro server (the same server as the watch party).
 * The developer's announcements arrive on it the moment they are sent, and the likes and dislikes
 * people tap come back on it, so the totals move on every screen in real time.
 *
 * It is connected only while the app is on screen, and reconnects by itself (1 s, 2 s ... up to 30 s).
 */
object GlobalSocket {
    data class Live(
        val id: String,
        val text: String,
        val username: String,
        val durationMs: Long,
        /** How much of the prompt was left when it arrived (a late joiner sees only the rest). */
        val remainingMs: Long,
        val likes: Int,
        val dislikes: Int,
    )

    private const val URL = "wss://kiro-watchparty.onrender.com/ws"
    private const val PREFS = "kiro_global"

    /** The announcement on screen right now, or null. */
    val current = MutableStateFlow<Live?>(null)

    /** This phone's own pick for [current]: "like", "dislike" or null. */
    val myChoice = MutableStateFlow<String?>(null)

    /** True while a video player is open: the prompt then shrinks to a thin bar so the picture stays visible. */
    val inPlayer = MutableStateFlow(false)

    /** Phones connected right now. */
    val online = MutableStateFlow(0)

    /** One signed-in person connected right now, as the server reports them to the developer. */
    class Peer(
        val uid: String, val name: String, val avatar: String, val decoration: String, val version: String,
        val title: String, val episode: Int, val since: Long,
    )

    class Roster(val total: Int, val users: List<Peer>)

    /** Developer only: who is online, pushed live by the server while [adminWatch] is on. */
    val roster = MutableStateFlow<Roster?>(null)
    val rosterError = MutableStateFlow<String?>(null)
    private var watchToken: String? = null
    private var lastPresence: JSONObject? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected

    private val client: OkHttpClient by lazy {
        HttpClientProvider.get().newBuilder()
            .connectTimeout(60, TimeUnit.SECONDS) // the free server may be asleep
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .build()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var socket: WebSocket? = null
    private var wanted = false
    private var generation = 0
    private var retry = 0
    private var reconnect: Job? = null
    private var voter = ""
    private var pending: ((String?) -> Unit)? = null

    @Synchronized
    private fun voterId(context: Context): String {
        if (voter.isEmpty()) {
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            voter = p.getString("voter", null) ?: UUID.randomUUID().toString().also { p.edit().putString("voter", it).apply() }
        }
        return voter
    }

    fun start(context: Context) {
        CommunityChat.attach(context)
        voterId(context)
        synchronized(lock) {
            wanted = true
            if (socket != null) return
        }
        connect()
    }

    fun stop() {
        synchronized(lock) {
            wanted = false
            generation++
            reconnect?.cancel()
            socket?.close(1000, "bye")
            socket = null
        }
        _connected.value = false
    }

    private fun connect() {
        val gen: Int
        synchronized(lock) {
            if (!wanted) return
            gen = ++generation
        }
        val ws = client.newWebSocket(Request.Builder().url(URL).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (gen != generation) return
                retry = 0
                _connected.value = true
                webSocket.send(JSONObject().put("type", "global_join").toString())
                lastPresence?.let { webSocket.send(it.toString()) }
                watchToken?.let { webSocket.send(JSONObject().put("type", "admin_watch").put("token", it).toString()) }
                CommunityChat.onConnected()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (gen != generation) return
                runCatching { handle(JSONObject(text)) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(gen)
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost(gen)
        })
        synchronized(lock) { socket = ws }
    }

    private fun lost(gen: Int) {
        if (gen != generation) return
        _connected.value = false
        synchronized(lock) { socket = null }
        val wait = minOf(30_000L, 1_000L shl minOf(retry, 5))
        retry++
        reconnect?.cancel()
        reconnect = scope.launch {
            delay(wait)
            connect()
        }
    }

    private fun handle(m: JSONObject) {
        when (m.optString("type")) {
            "global_ready" -> online.value = m.optInt("online")
            "announcement" -> {
                online.value = m.optInt("online", online.value)
                val remaining = m.optLong("remainingMs")
                if (remaining <= 0) return
                myChoice.value = null
                current.value = Live(
                    m.optString("id"), m.optString("text"), m.optString("username"),
                    m.optLong("durationMs", 12_000), remaining, m.optInt("likes"), m.optInt("dislikes"),
                )
            }
            "announcement_counts" -> {
                online.value = m.optInt("online", online.value)
                val c = current.value ?: return
                if (c.id == m.optString("id")) current.value = c.copy(likes = m.optInt("likes"), dislikes = m.optInt("dislikes"))
            }
            "announcement_end" -> if (current.value?.id == m.optString("id")) current.value = null
            "announce_ok" -> pending?.invoke(null).also { pending = null }
            "chat_msg", "chat_mention", "chat_typing", "chat_deleted", "chat_new" -> CommunityChat.onSocket(m.optString("type"), m)
            "presence_list" -> {
                val arr = m.optJSONArray("users")
                val list = ArrayList<Peer>()
                if (arr != null) for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    list.add(Peer(
                        o.optString("uid"), o.optString("name"), o.optString("avatar"), o.optString("decoration"), o.optString("version"),
                        o.optString("title"), o.optInt("episode"), o.optLong("since"),
                    ))
                }
                rosterError.value = null
                roster.value = Roster(m.optInt("total"), list)
            }
            "error" -> {
                if (watchToken != null && (m.optString("code") == "forbidden" || m.optString("code") == "announce_disabled")) {
                    rosterError.value = if (m.optString("code") == "forbidden") "That admin token is wrong." else "ADMIN_TOKEN is not set on the server."
                    watchToken = null
                } else pending?.invoke(m.optString("message", "failed")).also { pending = null }
            }
        }
    }

    /** Sends one message to the server if connected; false when it could not be sent. */
    fun sendJson(o: JSONObject): Boolean {
        val ws = socket ?: return false
        return _connected.value && ws.send(o.toString())
    }

    /** Tap on like or dislike; tapping the same one again takes it back. Shown at once, confirmed by the server. */
    fun react(choice: String) {
        val c = current.value ?: return
        val before = myChoice.value
        val now = if (before == choice) null else choice
        myChoice.value = now
        var likes = c.likes
        var dislikes = c.dislikes
        if (before == "like") likes--
        if (before == "dislike") dislikes--
        if (now == "like") likes++
        if (now == "dislike") dislikes++
        current.value = c.copy(likes = maxOf(0, likes), dislikes = maxOf(0, dislikes))
        socket?.send(
            JSONObject().put("type", "react").put("id", c.id).put("choice", now ?: "none").put("voter", voter).toString(),
        )
    }

    /** Developer only: the server checks [token] against its ADMIN_TOKEN. [done] gets null on success or the reason. */
    fun announce(token: String, text: String, username: String, durationMs: Long, done: (String?) -> Unit) {
        val ws = socket
        if (ws == null || !_connected.value) {
            done("Not connected to the server yet. Wait a moment and try again.")
            return
        }
        pending = done
        ws.send(
            JSONObject().put("type", "announce").put("token", token).put("text", text)
                .put("username", username).put("durationMs", durationMs).toString(),
        )
        val sentAt = SystemClock.elapsedRealtime()
        scope.launch {
            delay(8_000)
            if (pending === done && SystemClock.elapsedRealtime() - sentAt >= 8_000) {
                pending = null
                done("No answer from the server.")
            }
        }
    }

    /** Tells the server who this phone's user is and what they are watching (null clears it, e.g. when signed out). */
    fun sendPresence(o: JSONObject?) {
        val msg = o ?: JSONObject().put("type", "presence_clear")
        lastPresence = o
        sendJson(msg)
    }

    /** Developer only: start receiving the live list of who is online. */
    fun adminWatch(token: String) {
        watchToken = token
        rosterError.value = null
        sendJson(JSONObject().put("type", "admin_watch").put("token", token))
    }

    fun adminStop() {
        watchToken = null
        sendJson(JSONObject().put("type", "admin_unwatch"))
    }

    fun hide(token: String) {
        socket?.send(JSONObject().put("type", "announce_clear").put("token", token).toString())
    }
}
