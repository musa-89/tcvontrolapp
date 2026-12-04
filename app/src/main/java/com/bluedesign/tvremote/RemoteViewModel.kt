package com.bluedesign.tvremote

import android.app.Application
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bluedesign.tvremote.atv.ClientIdentity
import com.bluedesign.tvremote.atv.PairingSession
import com.bluedesign.tvremote.atv.RemoteSession
import com.bluedesign.tvremote.atv.TvInfo
import com.bluedesign.tvremote.atv.TvKey
import com.bluedesign.tvremote.atv.WrongCodeException
import com.bluedesign.tvremote.data.SavedTv
import com.bluedesign.tvremote.data.TvDevice
import com.bluedesign.tvremote.data.TvDiscovery
import com.bluedesign.tvremote.data.TvStore
import com.bluedesign.tvremote.ir.HisenseIr
import com.bluedesign.tvremote.ir.IrBlaster
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

enum class Screen { Devices, Pairing, Remote }

sealed interface ConnState {
    data object Idle : ConnState
    data object Connecting : ConnState
    data object Connected : ConnState
    data class Failed(val message: String, val needsPairing: Boolean) : ConnState
}

sealed interface PairState {
    data object Starting : PairState
    data class WaitingForCode(val error: String? = null) : PairState
    data object Checking : PairState
    data class Failed(val message: String) : PairState
}

data class Volume(val level: Int, val max: Int, val muted: Boolean)

class RemoteViewModel(app: Application) : AndroidViewModel(app) {

    private val store = TvStore(app)
    private val discovery = TvDiscovery(app)
    private val identityDir = File(app.filesDir, "identity")

    /** Created on first use, off the main thread (RSA key generation takes a moment). */
    private val identity: ClientIdentity by lazy { ClientIdentity.loadOrCreate(identityDir) }

    val discovered: StateFlow<List<TvDevice>> = discovery.devices
    val searching: StateFlow<Boolean> = discovery.searching

    private val _saved = MutableStateFlow(store.load())
    val saved: StateFlow<List<SavedTv>> = _saved

    private val _screen = MutableStateFlow(Screen.Devices)
    val screen: StateFlow<Screen> = _screen

    private val _current = MutableStateFlow<SavedTv?>(null)
    val current: StateFlow<SavedTv?> = _current

    private val _connection = MutableStateFlow<ConnState>(ConnState.Idle)
    val connection: StateFlow<ConnState> = _connection

    private val _pairing = MutableStateFlow<PairState>(PairState.Starting)
    val pairing: StateFlow<PairState> = _pairing

    private val _pairingTarget = MutableStateFlow<TvDevice?>(null)
    val pairingTarget: StateFlow<TvDevice?> = _pairingTarget

    private val _power = MutableStateFlow<Boolean?>(null)
    val power: StateFlow<Boolean?> = _power

    private val _volume = MutableStateFlow<Volume?>(null)
    val volume: StateFlow<Volume?> = _volume

    private val _currentApp = MutableStateFlow<String?>(null)
    val currentApp: StateFlow<String?> = _currentApp

    /** Increases each time the TV focuses a text field, so the UI can pop up the keyboard. */
    private val _keyboardRequests = MutableStateFlow(0)
    val keyboardRequests: StateFlow<Int> = _keyboardRequests

    @Volatile private var session: RemoteSession? = null
    @Volatile private var pairingSession: PairingSession? = null
    private var foreground = false

    init {
        val last = store.lastHost()?.let { host -> _saved.value.find { it.host == host } }
        if (last != null) {
            _current.value = last
            _screen.value = Screen.Remote
        }
        // Warm up the key in the background so the first pairing is quick.
        viewModelScope.launch(Dispatchers.IO) { runCatching { identity } }
    }

    // ---------- lifecycle ----------

    fun onForeground() {
        foreground = true
        if (_screen.value == Screen.Remote && _current.value != null &&
            (_connection.value == ConnState.Idle || _connection.value is ConnState.Failed)
        ) connect()
    }

    fun onBackground() {
        foreground = false
        disconnect()
        stopDiscovery()
    }

    // ---------- devices ----------

    fun startDiscovery() = discovery.start()
    fun stopDiscovery() = discovery.stop()

    fun showDevices() {
        _screen.value = Screen.Devices
    }

    fun backToRemote() {
        if (_current.value != null) _screen.value = Screen.Remote
    }

    fun choose(device: TvDevice) {
        val known = _saved.value.find { it.host == device.host }
            ?: _saved.value.find { it.name == device.name && device.name != device.host }?.let { old ->
                // Same TV, new IP address (Wi-Fi router gave it another one). The pinned certificate still proves it's the same TV.
                val moved = old.copy(host = device.host)
                store.remove(old.host)
                store.upsert(moved)
                _saved.value = store.load()
                moved
            }
        if (known != null) openRemote(known) else startPairing(device)
    }

    fun chooseSaved(tv: SavedTv) = openRemote(tv)

    fun chooseManual(ip: String) {
        val host = ip.trim()
        if (host.isEmpty()) return
        choose(TvDevice(name = host, host = host))
    }

    fun forget(tv: SavedTv) {
        store.remove(tv.host)
        _saved.value = store.load()
        if (_current.value?.host == tv.host) {
            disconnect()
            _current.value = null
            _screen.value = Screen.Devices
        }
    }

    private fun openRemote(tv: SavedTv) {
        stopDiscovery()
        _current.value = tv
        store.setLast(tv.host)
        _screen.value = Screen.Remote
        connect()
    }

    // ---------- pairing ----------

    fun startPairing(device: TvDevice) {
        stopDiscovery()
        disconnect()
        closePairing()
        _pairingTarget.value = device
        _pairing.value = PairState.Starting
        _screen.value = Screen.Pairing
        viewModelScope.launch(Dispatchers.IO) {
            val p = PairingSession(device.host, identity, "${Build.MANUFACTURER} ${Build.MODEL}")
            pairingSession = p
            try {
                p.start()
                if (pairingSession === p) _pairing.value = PairState.WaitingForCode()
            } catch (e: Exception) {
                p.close()
                if (pairingSession === p) _pairing.value = PairState.Failed(describe(e, device.host).first)
            }
        }
    }

    fun pairCurrentTvAgain() {
        val tv = _current.value ?: return
        startPairing(TvDevice(tv.name, tv.host))
    }

    fun retryPairing() {
        _pairingTarget.value?.let { startPairing(it) }
    }

    fun submitCode(code: String) {
        val p = pairingSession ?: return
        val device = _pairingTarget.value ?: return
        _pairing.value = PairState.Checking
        viewModelScope.launch(Dispatchers.IO) {
            try {
                p.submitCode(code)
                p.close()
                pairingSession = null
                // Pairing done: the TV certificate is pinned on the first remote connection.
                val tv = SavedTv(host = device.host, name = device.name)
                store.upsert(tv)
                _saved.value = store.load()
                launch(Dispatchers.Main) { openRemote(tv) }
            } catch (e: WrongCodeException) {
                _pairing.value = PairState.WaitingForCode(e.message)
            } catch (e: Exception) {
                p.close()
                _pairing.value = PairState.Failed(e.message ?: "Pairing failed.")
            }
        }
    }

    fun cancelPairing() {
        closePairing()
        _screen.value = if (_current.value != null) Screen.Remote else Screen.Devices
        if (_screen.value == Screen.Remote) connect()
    }

    private fun closePairing() {
        val p = pairingSession
        pairingSession = null
        if (p != null) viewModelScope.launch(Dispatchers.IO) { p.close() }
    }

    // ---------- remote connection ----------

    fun connect() {
        val tv = _current.value ?: return
        disconnect()
        _connection.value = ConnState.Connecting
        viewModelScope.launch(Dispatchers.IO) {
            val callbacks = Callbacks(tv)
            val s = RemoteSession(
                host = tv.host,
                identity = identity,
                pinnedCertSha256 = tv.certSha256,
                listener = callbacks,
                clientModel = Build.MODEL,
                clientVendor = Build.MANUFACTURER,
            )
            callbacks.owner = s
            session = s
            try {
                s.connect()
            } catch (e: Exception) {
                if (session === s) {
                    session = null
                    val (msg, needsPairing) = describe(e, tv.host)
                    _connection.value = ConnState.Failed(msg, needsPairing)
                }
            }
        }
    }

    fun disconnect() {
        val s = session
        session = null
        if (s != null) viewModelScope.launch(Dispatchers.IO) { s.close() }
        _connection.value = ConnState.Idle
    }

    private inner class Callbacks(private val tv: SavedTv) : RemoteSession.Listener {
        var owner: RemoteSession? = null
        private fun live() = owner != null && session === owner

        override fun onReady(serverCertSha256: String, info: TvInfo?) {
            if (!live()) return
            if (tv.certSha256 == null && serverCertSha256.isNotEmpty()) {
                val pinned = tv.copy(certSha256 = serverCertSha256)
                store.upsert(pinned)
                _saved.value = store.load()
                _current.value = pinned
            }
            _connection.value = ConnState.Connected
        }

        override fun onPowerChanged(isOn: Boolean) {
            if (live()) _power.value = isOn
        }

        override fun onVolumeChanged(level: Int, max: Int, muted: Boolean) {
            if (live()) _volume.value = Volume(level, max, muted)
        }

        override fun onCurrentAppChanged(packageName: String) {
            if (live()) _currentApp.value = packageName
        }

        override fun onKeyboardRequested() {
            if (live()) _keyboardRequests.value = _keyboardRequests.value + 1
        }

        override fun onDisconnected(error: Throwable?, beforeReady: Boolean) {
            if (!live()) return
            session = null
            _connection.value = if (beforeReady) {
                ConnState.Failed("The TV didn't accept this phone. Pair it again.", needsPairing = true)
            } else {
                ConnState.Failed("Connection to the TV was lost.", needsPairing = false)
            }
        }
    }

    // ---------- commands ----------

    private val ir = IrBlaster(app)

    /** True when this phone has an IR blaster (most Redmi/Xiaomi phones do). */
    val hasIr: Boolean get() = ir.available

    private fun ready(): RemoteSession? = session?.takeIf { it.isReady }

    fun key(code: Int) {
        val s = ready()
        if (s == null) {
            if (_connection.value is ConnState.Failed || _connection.value == ConnState.Idle) connect()
            return
        }
        s.sendKey(code)
    }

    fun digit(n: Int) = key(TvKey.digit(n))

    fun text(value: String) {
        ready()?.sendText(value)
    }

    fun launchApp(link: String) {
        ready()?.launchApp(link)
    }

    // Press-and-hold over Wi-Fi: the TV sees the key held down until holdEnd().
    private val holdStarts = HashMap<Int, Long>()

    fun holdStart(code: Int) {
        val s = ready() ?: run { key(code); return }
        holdStarts[code] = SystemClock.elapsedRealtime()
        s.sendKey(code, RemoteSession.DIRECTION_START_LONG)
    }

    fun holdEnd(code: Int) {
        val started = holdStarts.remove(code) ?: return
        val s = session ?: return
        // Keep it held long enough for the TV to treat it as a long press.
        val wait = MIN_HOLD_MS - (SystemClock.elapsedRealtime() - started)
        viewModelScope.launch {
            if (wait > 0) delay(wait)
            s.sendKey(code, RemoteSession.DIRECTION_END_LONG)
        }
    }

    /** Tap: standby on/off. Uses IR when Wi-Fi can't reach the TV (deep standby). */
    fun powerTap() {
        val s = ready()
        when {
            s != null -> s.sendKey(TvKey.POWER)
            ir.available -> {
                ir.send(HisenseIr.POWER)
                // The TV joins Wi-Fi again a few seconds after waking up.
                viewModelScope.launch {
                    delay(7000)
                    if (_connection.value !is ConnState.Connected && _connection.value != ConnState.Connecting) connect()
                }
            }
            else -> key(TvKey.POWER)
        }
    }

    /** Hold: same as holding the real remote's power button (the TV's power-off menu). */
    fun powerHoldStart() {
        when {
            ready() != null -> holdStart(TvKey.POWER)
            ir.available -> ir.send(HisenseIr.POWER, holdMs = 1800)
            else -> key(TvKey.POWER)
        }
    }

    fun powerHoldEnd() = holdEnd(TvKey.POWER)

    /** Input source: the Wi-Fi protocol doesn't carry this key, so it goes by IR. */
    fun input() {
        if (ir.available) ir.send(HisenseIr.INPUT) else noIr("Input")
    }

    fun settings() {
        if (ir.available) ir.send(HisenseIr.SETTINGS) else noIr("Settings")
    }

    fun menu() {
        if (ir.available) ir.send(HisenseIr.MENU) else key(TvKey.MENU)
    }

    /** Without IR: open the Google TV dashboard (same as holding Home), which has Settings and Inputs. */
    private fun noIr(what: String) {
        val s = ready()
        if (s == null) {
            key(TvKey.HOME)
            return
        }
        s.sendKey(TvKey.HOME, RemoteSession.DIRECTION_START_LONG)
        viewModelScope.launch {
            delay(MIN_HOLD_MS)
            s.sendKey(TvKey.HOME, RemoteSession.DIRECTION_END_LONG)
        }
        Toast.makeText(getApplication(), "$what needs an IR blaster. Opened the TV dashboard instead.", Toast.LENGTH_LONG).show()
    }

    override fun onCleared() {
        session?.close()
        pairingSession?.close()
        discovery.stop()
    }

    private companion object {
        const val MIN_HOLD_MS = 1200L
    }

    private fun describe(e: Throwable, host: String): Pair<String, Boolean> {
        val text = generateSequence(e) { it.cause }.joinToString(" ") { it.message.orEmpty() }
        return when {
            e is ConnectException || e is NoRouteToHostException || e is SocketTimeoutException || e is UnknownHostException ->
                "Can't reach the TV at $host. Check that it's on and on the same Wi-Fi as this phone." to false
            text.contains("certificate changed", ignoreCase = true) ->
                "The TV's identity changed (it may have been reset). Pair it again." to true
            e is SSLException ->
                "The TV didn't accept this phone. Pair it again." to true
            else -> (e.message ?: "Couldn't connect to the TV.") to false
        }
    }
}
