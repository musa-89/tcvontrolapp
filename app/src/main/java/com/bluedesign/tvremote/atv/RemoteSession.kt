package com.bluedesign.tvremote.atv

import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket

data class TvInfo(val vendor: String, val model: String)

/**
 * Live remote-control connection to a paired Android TV / Google TV (port 6466).
 *
 * [connect] blocks until the TLS handshake is done; run it off the main thread.
 * All other calls are safe from any thread (sending happens on a background writer).
 */
class RemoteSession(
    private val host: String,
    private val identity: ClientIdentity,
    private val pinnedCertSha256: String?,
    private val listener: Listener,
    private val clientModel: String = "Phone",
    private val clientVendor: String = "Android",
    private val port: Int = DEFAULT_PORT,
) {
    interface Listener {
        /** The TV accepted us and is ready for commands. */
        fun onReady(serverCertSha256: String, info: TvInfo?)
        fun onPowerChanged(isOn: Boolean) {}
        fun onVolumeChanged(level: Int, max: Int, muted: Boolean) {}
        fun onCurrentAppChanged(packageName: String) {}
        /** A text field on the TV got focus (e.g. the search box). */
        fun onKeyboardRequested() {}
        /** [beforeReady] is true when the TV dropped us during setup, which usually means it doesn't know this phone. */
        fun onDisconnected(error: Throwable?, beforeReady: Boolean)
    }

    private var socket: SSLSocket? = null
    private var writer: ExecutorService? = null
    private val closed = AtomicBoolean(false)
    private val ready = AtomicBoolean(false)
    private var trust: PinningTrustManager? = null

    private var activeFeatures = FEATURES
    private var info: TvInfo? = null

    @Volatile private var imeCounter = 0
    @Volatile private var imeFieldCounter = 0
    private var hasImeCounter = false
    private var hasImeFieldCounter = false

    val isReady: Boolean get() = ready.get() && !closed.get()

    fun connect() {
        val t = PinningTrustManager(pinnedCertSha256)
        trust = t
        val s = Tls.connect(host, port, identity, t, CONNECT_TIMEOUT_MS)
        s.soTimeout = READ_TIMEOUT_MS // the TV pings every few seconds; silence means the link is gone
        socket = s
        writer = Executors.newSingleThreadExecutor { r -> Thread(r, "atv-writer").apply { isDaemon = true } }
        Thread({ readLoop(s) }, "atv-reader").apply { isDaemon = true }.start()
    }

    fun sendKey(keyCode: Int, direction: Int = DIRECTION_SHORT) {
        send(ProtoWriter().message(F_KEY_INJECT) { int(1, keyCode); int(2, direction) })
    }

    /** Inserts [text] at the cursor of the focused text field on the TV. */
    fun sendText(text: String) {
        if (text.isEmpty()) return
        send(ProtoWriter().message(F_IME_BATCH_EDIT) {
            int(1, imeCounter)
            int(2, imeFieldCounter)
            message(3) {
                int(1, 1) // insert
                message(2) { int(1, text.length); int(2, text.length); string(3, text) }
            }
        })
    }

    /** Opens an app through a link it handles, e.g. "https://www.youtube.com". */
    fun launchApp(link: String) {
        send(ProtoWriter().message(F_APP_LINK) { string(1, link) })
    }

    fun close() {
        if (closed.getAndSet(true)) return
        runCatching { socket?.close() }
        writer?.shutdownNow()
    }

    private fun send(msg: ProtoWriter) {
        val bytes = msg.toByteArray()
        val s = socket ?: return
        val w = writer ?: return
        if (closed.get()) return
        try {
            w.execute {
                try {
                    Framing.write(s.outputStream, bytes)
                } catch (e: IOException) {
                    fail(e)
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
        }
    }

    private fun fail(error: Throwable?) {
        val wasClosed = closed.getAndSet(true)
        runCatching { socket?.close() }
        writer?.shutdownNow()
        if (!wasClosed) listener.onDisconnected(error, !ready.get())
    }

    private fun readLoop(s: SSLSocket) {
        try {
            val input = s.inputStream
            while (!closed.get()) handle(ProtoMessage.parse(Framing.read(input)))
        } catch (e: Exception) {
            if (!closed.get()) fail(e)
        }
    }

    private fun handle(msg: ProtoMessage) {
        when {
            msg.has(F_CONFIGURE) -> {
                val cfg = msg.message(F_CONFIGURE)!!
                val supported = cfg.int(1)
                if (supported != 0) activeFeatures = FEATURES and supported
                cfg.message(2)?.let { info = TvInfo(vendor = it.string(2), model = it.string(1)) }
                send(ProtoWriter().message(F_CONFIGURE) {
                    int(1, activeFeatures)
                    message(2) {
                        string(1, clientModel)
                        string(2, clientVendor)
                        int(3, 1)
                        string(4, "1")
                        string(5, "atvremote")
                        string(6, "1.0.0")
                    }
                })
            }
            msg.has(F_SET_ACTIVE) -> send(ProtoWriter().message(F_SET_ACTIVE) { int(1, activeFeatures) })
            msg.has(F_PING_REQUEST) -> {
                val v = msg.message(F_PING_REQUEST)!!.int(1)
                send(ProtoWriter().message(F_PING_RESPONSE) { int(1, v) })
            }
            msg.has(F_START) -> {
                val on = msg.message(F_START)!!.bool(1)
                if (!ready.getAndSet(true)) listener.onReady(trust?.seenSha256 ?: "", info)
                listener.onPowerChanged(on)
            }
            msg.has(F_SET_VOLUME) -> {
                val v = msg.message(F_SET_VOLUME)!!
                listener.onVolumeChanged(v.int(7), v.int(6), v.bool(8))
            }
            msg.has(F_IME_KEY_INJECT) -> {
                val inject = msg.message(F_IME_KEY_INJECT)!!
                val app = inject.message(1)
                val field = inject.message(2)
                app?.string(12)?.takeIf { it.isNotEmpty() }?.let { listener.onCurrentAppChanged(it) }
                imeCounter = app?.int(1) ?: 0
                imeFieldCounter = field?.int(1) ?: 0
                hasImeCounter = imeCounter != 0
                hasImeFieldCounter = imeFieldCounter != 0
            }
            msg.has(F_IME_SHOW_REQUEST) -> {
                msg.message(F_IME_SHOW_REQUEST)!!.message(2)?.let {
                    imeFieldCounter = it.int(1)
                    hasImeFieldCounter = true
                }
                listener.onKeyboardRequested()
            }
            msg.has(F_IME_BATCH_EDIT) -> {
                val edit = msg.message(F_IME_BATCH_EDIT)!!
                if (!hasImeCounter) imeCounter = edit.int(1)
                if (!hasImeFieldCounter) imeFieldCounter = edit.int(2)
            }
            else -> Unit // errors and messages we don't use
        }
    }

    companion object {
        const val DEFAULT_PORT = 6466
        private const val CONNECT_TIMEOUT_MS = 8000
        private const val READ_TIMEOUT_MS = 30_000

        const val DIRECTION_START_LONG = 1
        const val DIRECTION_END_LONG = 2
        const val DIRECTION_SHORT = 3

        // Feature flags: PING | KEY | IME | POWER | VOLUME | APP_LINK
        private const val FEATURES = 1 or 2 or 4 or 32 or 64 or 512

        // RemoteMessage field numbers (remotemessage.proto)
        private const val F_CONFIGURE = 1
        private const val F_SET_ACTIVE = 2
        private const val F_PING_REQUEST = 8
        private const val F_PING_RESPONSE = 9
        private const val F_KEY_INJECT = 10
        private const val F_IME_KEY_INJECT = 20
        private const val F_IME_BATCH_EDIT = 21
        private const val F_IME_SHOW_REQUEST = 22
        private const val F_START = 40
        private const val F_SET_VOLUME = 50
        private const val F_APP_LINK = 90
    }
}

/** Key codes accepted by the TV (same numbers as android.view.KeyEvent). */
object TvKey {
    const val HOME = 3
    const val BACK = 4
    const val NUM_0 = 7 // 0..9 are 7..16
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val VOLUME_UP = 24
    const val VOLUME_DOWN = 25
    const val POWER = 26
    const val ENTER = 66
    const val DEL = 67
    const val MENU = 82
    const val SEARCH = 84
    const val MEDIA_PLAY_PAUSE = 85
    const val MEDIA_NEXT = 87
    const val MEDIA_PREVIOUS = 88
    const val MEDIA_REWIND = 89
    const val MEDIA_FAST_FORWARD = 90
    const val VOLUME_MUTE = 164
    const val INFO = 165
    const val CHANNEL_UP = 166
    const val CHANNEL_DOWN = 167
    const val GUIDE = 172
    const val SETTINGS = 176
    const val TV_INPUT = 178
    const val CAPTIONS = 175

    fun digit(n: Int) = NUM_0 + n
}
