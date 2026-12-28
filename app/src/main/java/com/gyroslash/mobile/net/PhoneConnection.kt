package com.gyroslash.mobile.net

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import com.gyroslash.mobile.sensor.Sample
import com.gyroslash.mobile.sensor.SensorSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

private const val PC_PORT = 9000
private const val HELLO_INTERVAL_MS = 500L
private const val RECENTER_AFTER_SAMPLES = 10L

/** Joystick'in yeri: x ekranın sağı, y telefonun üst kenarı, en fazla 1 uzunlukta. */
data class Stick(val x: Float, val y: Float) {
    companion object {
        val CENTER = Stick(0f, 0f)
    }
}

enum class LinkStatus {
    IDLE,
    CONNECTING,
    CONNECTED,
    LOST
}

data class ConnectionState(
    val status: LinkStatus = LinkStatus.IDLE,
    val detail: String? = null
)

/**
 * PC'yi IP yazmadan bulur: hello yerel ağa broadcast edilir, PC ack döner,
 * PC'nin adresi ack'in geldiği yerden öğrenilir. Sonraki her şey sadece o adrese gider.
 */
class PhoneConnection(
    context: Context,
    private val sensorSource: SensorSource,
    private val onVibrate: (ms: LongArray, strength: IntArray) -> Unit
) {
    // Wi-Fi güç tasarrufunda PC'den gelen paketi 100 ms'ye kadar bekletebilir; titreşim vuruşla aynı anda gelsin.
    private val wifiLock = context.getSystemService(WifiManager::class.java).createWifiLock(
        if (Build.VERSION.SDK_INT >= 29) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        },
        "gyroslash:oyun"
    ).apply { setReferenceCounted(false) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val generation = AtomicLong()
    private val sequence = AtomicLong()
    private val _state = MutableStateFlow(ConnectionState())

    @Volatile
    private var sessionJob: Job? = null

    @Volatile
    private var outbound: Channel<String>? = null

    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _leftHanded = MutableStateFlow(false)

    /** PC'deki "Kılıç Eli" ayarı; joystick o elin başparmağının altında durur. */
    val leftHanded: StateFlow<Boolean> = _leftHanded.asStateFlow()

    @Volatile
    private var stick = Stick.CENTER

    /** Joystick'in son hali; her sensör örneğiyle birlikte gider. */
    fun moveStick(value: Stick) {
        stick = value
    }

    @Synchronized
    fun connect() {
        val session = generation.incrementAndGet()
        sessionJob?.cancel()
        outbound?.close()
        outbound = null
        sensorSource.stop()
        stick = Stick.CENTER
        _state.value = ConnectionState(LinkStatus.CONNECTING)
        sessionJob = scope.launch {
            runSession(session)
        }
    }

    @Synchronized
    fun disconnect() {
        generation.incrementAndGet()
        sessionJob?.cancel()
        sessionJob = null
        outbound?.close()
        outbound = null
        wifiLock.release()
        sensorSource.stop()
        _state.value = ConnectionState(LinkStatus.IDLE)
    }

    fun recenter(): Boolean =
        outbound?.trySend("""{"type":"recenter"}""")?.isSuccess == true

    fun close() {
        disconnect()
        scope.coroutineContext[Job]?.cancel()
    }

    private suspend fun runSession(session: Long) {
        var socket: DatagramSocket? = null
        var sampleQueue: Channel<String>? = null
        try {
            val sessionSocket = DatagramSocket()
            socket = sessionSocket
            sessionSocket.broadcast = true
            sessionSocket.soTimeout = 250
            val pcAddress = findPc(sessionSocket)

            if (generation.get() != session) return
            val queue = Channel<String>(Channel.UNLIMITED)
            sampleQueue = queue
            outbound = queue
            sequence.set(0L)
            sensorSource.start { sample ->
                if (generation.get() == session) {
                    val number = sequence.incrementAndGet()
                    queue.trySend(encodeSample(number, sample))
                    // Kalibrasyona zaten basıldı: PC'ye birkaç örnek ulaşınca bir kez ortala.
                    if (number == RECENTER_AFTER_SAMPLES) recenter()
                }
            }
            _state.value = ConnectionState(LinkStatus.CONNECTED)
            wifiLock.acquire()

            coroutineScope {
                launch(Dispatchers.IO) {
                    for (message in queue) {
                        send(sessionSocket, pcAddress, message)
                    }
                }
                launch(Dispatchers.IO) { listenToPc(sessionSocket, pcAddress) }
                awaitCancellation()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (generation.get() == session) {
                _state.value = ConnectionState(LinkStatus.LOST, error.message ?: "Bağlantı hatası.")
            }
        } finally {
            sampleQueue?.close()
            if (generation.get() == session) {
                outbound = null
                wifiLock.release()
                sensorSource.stop()
                _state.value = if (_state.value.status == LinkStatus.LOST) {
                    _state.value
                } else {
                    ConnectionState(LinkStatus.IDLE)
                }
            }
            socket?.close()
        }
    }

    /** PC ack dönene kadar hello yayınlar; ack'i yollayan adres PC'dir. */
    private suspend fun findPc(socket: DatagramSocket): InetAddress {
        val hello = """{"type":"hello","device":${JSONObject.quote(Build.MODEL)}}"""
        var lastHello = -HELLO_INTERVAL_MS
        while (true) {
            // receive() coroutine iptalini görmez, "Vazgeç" çalışsın diye elle bakıyoruz.
            currentCoroutineContext().ensureActive()

            val now = SystemClock.elapsedRealtime()
            if (now - lastHello >= HELLO_INTERVAL_MS) {
                lastHello = now
                val sent = broadcast(socket, hello)
                val detail = if (sent) null else "Yerel ağ yok. Wi-Fi'yi ya da hotspot'u aç."
                // Bu arada "Vazgeç"e basıldıysa durumu geri "aranıyor" yapma.
                _state.update { if (it.status == LinkStatus.CONNECTING) it.copy(detail = detail) else it }
            }

            try {
                val packet = receive(socket)
                if (packet.port == PC_PORT && isAck(packet.text)) return packet.address
            } catch (_: SocketTimeoutException) {
                // PC'de henüz Kalibrasyon'a basılmadı, hello'ya devam.
            }
        }
    }

    /** Oyun sırasında PC'den gelenler. Buradaki hiçbir hata bağlantıyı düşürmez, en fazla titreşim olmaz. */
    private suspend fun listenToPc(socket: DatagramSocket, pcAddress: InetAddress) {
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                val packet = receive(socket)
                if (packet.address != pcAddress || packet.port != PC_PORT) continue
                val message = JSONObject(packet.text)
                when (message.optString("type")) {
                    "v" -> {
                        val ms = message.getJSONArray("ms")
                        val strength = message.getJSONArray("amp")
                        onVibrate(
                            LongArray(ms.length()) { ms.getLong(it) },
                            IntArray(strength.length()) { strength.getInt(it) }
                        )
                    }
                    "hand" -> _leftHanded.value = message.getBoolean("left")
                    // Tanımadığımız mesajlar yok sayılır, PC daha yeni olabilir.
                }
            } catch (_: SocketTimeoutException) {
                // Vuruş yok, dinlemeye devam.
            } catch (_: JSONException) {
                // Bozuk mesaj.
            } catch (_: IOException) {
                return
            } catch (_: RuntimeException) {
                // Titreşim motoru deseni ya da çağrıyı reddetti.
            }
        }
    }

    /** En az bir ağa yollanabildiyse true. Adresler her seferinde yeniden okunur, Wi-Fi sonradan açılabilir. */
    private fun broadcast(socket: DatagramSocket, message: String): Boolean {
        var sent = false
        for (address in broadcastAddresses()) {
            try {
                send(socket, address, message)
                sent = true
            } catch (_: IOException) {
                // Bu ağdan çıkılamıyor, diğerlerini dene.
            }
        }
        return sent
    }

    /** Telefonun bağlı olduğu (veya hotspot olarak açtığı) yerel ağların broadcast adresleri. */
    private fun broadcastAddresses(): Set<InetAddress> {
        val addresses = linkedSetOf<InetAddress>()
        try {
            for (network in NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()) {
                if (!network.isUp || network.isLoopback || network.isPointToPoint) continue
                network.interfaceAddresses.mapNotNullTo(addresses) { it.broadcast }
            }
        } catch (_: IOException) {
            // Arayüzler okunamadı, genel broadcast adresi yeter.
        }
        addresses.add(InetAddress.getByName("255.255.255.255"))
        return addresses
    }

    private fun isAck(text: String): Boolean = try {
        JSONObject(text).optString("type") == "ack"
    } catch (_: JSONException) {
        false
    }

    private fun encodeSample(sequence: Long, sample: Sample): String {
        require(sample.q.size == 4) { "Quaternion must contain [x, y, z, w]." }
        require(sample.g.size == 3) { "Gyroscope vector must contain [x, y, z]." }
        require(sample.a == null || sample.a.size == 3) { "Acceleration vector must contain [x, y, z]." }
        val move = stick
        return JSONObject()
            .put("type", "s")
            .put("seq", sequence)
            .put("t", sample.t)
            .put("q", JSONArray(sample.q.toList()))
            .put("g", JSONArray(sample.g.toList()))
            .apply { sample.a?.let { put("a", JSONArray(it.toList())) } }
            .put("j", JSONArray(listOf(move.x, move.y)))
            .toString()
    }

    private fun send(socket: DatagramSocket, address: InetAddress, message: String) {
        val bytes = message.toByteArray(StandardCharsets.UTF_8)
        socket.send(DatagramPacket(bytes, bytes.size, address, PC_PORT))
    }

    private fun receive(socket: DatagramSocket): ReceivedMessage {
        val bytes = ByteArray(1_024)
        val packet = DatagramPacket(bytes, bytes.size)
        socket.receive(packet)
        return ReceivedMessage(
            address = packet.address,
            port = packet.port,
            text = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
        )
    }

    private data class ReceivedMessage(
        val address: InetAddress,
        val port: Int,
        val text: String
    )
}
