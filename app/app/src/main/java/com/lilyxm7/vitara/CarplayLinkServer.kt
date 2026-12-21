package com.lilyxm7.vitara

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONArray
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

data class CarplayTrack(
    val pos: Int,
    val title: String,
    val genre: String
)

enum class LinkPhase {
    WAITING,
    HANDSHAKING,
    CONNECTED
}

/**
 * Servidor TCP en puerto 8790 para recibir el catálogo de MonCarPlay y enviar comandos de música + ducking.
 */
class CarplayLinkServer(
    private val onPhase: (LinkPhase, String) -> Unit,
    private val onTracksUpdated: (List<CarplayTrack>, Boolean) -> Unit,
    private val onState: (playing: Boolean, vol: Int, posMs: Int, durMs: Int, title: String) -> Unit,
    private val onPosition: (posMs: Int, durMs: Int) -> Unit,
    private val onCover: (Bitmap?) -> Unit,
    private val onAck: (action: String, title: String, playing: Boolean, vol: Int, posMs: Int, durMs: Int) -> Unit,
    private val onLog: (String) -> Unit,
    private val onFft: (posMs: Int, bands: IntArray) -> Unit = { _, _ -> },
    private val onSoloStatus: (aloneSec: Long, avatarHidden: Boolean, summary: String) -> Unit = { _, _, _ -> },
    private val onLyricsHave: (trackTitle: String) -> Unit = {}
) {
    companion object {
        const val PORT = 8790
    }

    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var writer: BufferedWriter? = null
    private val writeLock = Any()
    private var announcedConnected = false

    @Volatile
    var currentVolume: Int = 80
        private set

    @Volatile
    var isConnected: Boolean = false
        private set

    fun start() {
        if (running) return
        running = true
        onPhase(LinkPhase.WAITING, "CARPLAY: ESPERANDO CONEXIÓN ($PORT)")
        thread(name = "CarplayLinkServer") {
            try {
                val ss = ServerSocket(PORT)
                ss.reuseAddress = true
                serverSocket = ss
                onLog("Servidor CarPlay activo en puerto $PORT")

                while (running) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    handleClient(client)
                }
            } catch (e: Exception) {
                onLog("Error servidor CarPlay: ${e.message}")
            }
        }
    }

    private fun handleClient(client: Socket) {
        runCatching { clientSocket?.close() }
        clientSocket = client
        announcedConnected = false
        isConnected = false
        val remoteIp = client.inetAddress.hostAddress ?: "CarPlay"
        onLog("Conexión entrante desde $remoteIp, esperando saludo...")

        try {
            client.soTimeout = 2500
            writer = BufferedWriter(OutputStreamWriter(client.getOutputStream(), Charsets.UTF_8))
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
            sendLine("WELCOME|LilyXM7")

            // Exigir saludo explícito HELLO|MonCarPlay antes de asumir que tiene la app
            val helloLine = reader.readLine()?.trim()
            if (helloLine != "HELLO|MonCarPlay") {
                onLog("Dispositivo $remoteIp ignorado (sin saludo MonCarPlay: '$helloLine')")
                return
            }

            isConnected = true
            onPhase(LinkPhase.HANDSHAKING, "CARPLAY: ENLAZANDO ($remoteIp)...")
            sendLine("GET_TRACKS")
            var lastRxMs = android.os.SystemClock.elapsedRealtime()

            while (running) {
                val line = try {
                    reader.readLine()
                } catch (_: SocketTimeoutException) {
                    val idleMs = android.os.SystemClock.elapsedRealtime() - lastRxMs
                    if (idleMs > 4500L) {
                        onLog("Timeout sin respuesta de CarPlay (${idleMs / 1000}s) -> desconectando")
                        break
                    }
                    sendLine("PING")
                    continue
                } ?: break
                val trimmed = line.trim()
                if (trimmed == "BYE") {
                    onLog("CarPlay cerró sesión (BYE).")
                    break
                }
                lastRxMs = android.os.SystemClock.elapsedRealtime()
                processClientLine(trimmed, remoteIp)
            }
        } catch (e: Exception) {
            onLog("Enlace CarPlay cerrado: ${e.message}")
        } finally {
            isConnected = false
            synchronized(writeLock) { writer = null }
            runCatching { client.close() }
            clientSocket = null
            onPhase(LinkPhase.WAITING, "CARPLAY DESCONECTADO // ESPERANDO ($PORT)")
            if (announcedConnected) {
                onLog("Se perdió la conexión con CarPlay.")
            }
            announcedConnected = false
        }
    }

    private fun processClientLine(line: String, remoteIp: String) {
        if (line.isEmpty() || line == "HB" || line == "PONG") return
        when {
            line.startsWith("HELLO|") -> {
                onPhase(LinkPhase.HANDSHAKING, "CARPLAY: RECIBIENDO BIBLIOTECA...")
            }
            line.startsWith("TRACKS|") -> {
                val rawJson = line.substringAfter("TRACKS|")
                val parsed = mutableListOf<CarplayTrack>()
                runCatching {
                    val arr = JSONArray(rawJson)
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        parsed.add(
                            CarplayTrack(
                                pos = obj.optInt("pos", i),
                                title = obj.optString("title", "Pista ${i + 1}"),
                                genre = obj.optString("genre", "")
                            )
                        )
                    }
                }
                val firstConnect = !announcedConnected
                announcedConnected = true
                onPhase(LinkPhase.CONNECTED, "CARPLAY ENLAZADO ($remoteIp · ${parsed.size} rolas)")
                onTracksUpdated(parsed, firstConnect)
            }
            line.startsWith("STATE|") -> {
                val parts = line.split("|", limit = 6)
                if (parts.size >= 6) {
                    val playing = parts[1] == "1"
                    val vol = parts[2].toIntOrNull() ?: currentVolume
                    val pos = parts[3].toIntOrNull() ?: 0
                    val dur = parts[4].toIntOrNull() ?: 0
                    currentVolume = vol
                    onState(playing, vol, pos, dur, parts[5])
                } else if (parts.size >= 4) {
                    val playing = parts[1] == "1"
                    val vol = parts[2].toIntOrNull() ?: currentVolume
                    currentVolume = vol
                    onState(playing, vol, 0, 0, parts[3])
                }
            }
            line.startsWith("POS|") -> {
                val parts = line.split("|", limit = 3)
                if (parts.size >= 3) {
                    onPosition(parts[1].toIntOrNull() ?: 0, parts[2].toIntOrNull() ?: 0)
                }
            }
            line.startsWith("LYRICS_HAVE|") -> {
                val title = line.substringAfter("LYRICS_HAVE|").trim()
                if (title.isNotEmpty()) onLyricsHave(title)
            }
            line.startsWith("SOLO_STATUS|") -> {
                val parts = line.split("|", limit = 4)
                val sec = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                val hid = parts.getOrNull(2) == "1"
                val sum = parts.getOrNull(3)?.trim().orEmpty().ifEmpty { "ninguno" }
                onSoloStatus(sec, hid, sum)
            }
            line.startsWith("FFT|") -> {
                val raw = line.substringAfter("FFT|")
                if (raw.isNotBlank()) {
                    val pipeIdx = raw.indexOf('|')
                    val posMs = if (pipeIdx > 0) raw.substring(0, pipeIdx).toIntOrNull() ?: -1 else -1
                    val bandStr = if (pipeIdx > 0) raw.substring(pipeIdx + 1) else raw
                    val vals = bandStr.split(",").mapNotNull { it.toIntOrNull() }.toIntArray()
                    if (vals.isNotEmpty()) onFft(posMs, vals)
                }
            }
            line.startsWith("COVER|") -> {
                val b64 = line.substringAfter("COVER|")
                val bmp = if (b64.isNotBlank()) {
                    runCatching {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }.getOrNull()
                } else null
                onCover(bmp)
            }
            line.startsWith("ACK|") -> {
                val parts = line.split("|", limit = 7)
                if (parts.size >= 7) {
                    val action = parts[1]
                    val title = parts[2]
                    val playing = parts[3] == "1"
                    val vol = parts[4].toIntOrNull() ?: currentVolume
                    val pos = parts[5].toIntOrNull() ?: 0
                    val dur = parts[6].toIntOrNull() ?: 0
                    currentVolume = vol
                    onAck(action, title, playing, vol, pos, dur)
                } else if (parts.size >= 5) {
                    val action = parts[1]
                    val title = parts[2]
                    val playing = parts[3] == "1"
                    val vol = parts[4].toIntOrNull() ?: currentVolume
                    currentVolume = vol
                    onAck(action, title, playing, vol, 0, 0)
                }
            }
        }
    }

    fun sendCommand(cmd: String) {
        thread(name = "CarplayCmd") {
            sendLine(cmd)
        }
    }

    private fun sendLine(text: String) {
        synchronized(writeLock) {
            runCatching {
                writer?.let {
                    it.write(text)
                    it.newLine()
                    it.flush()
                }
            }.onFailure {
                runCatching { clientSocket?.close() }
            }
        }
    }

    fun stop() {
        running = false
        runCatching { clientSocket?.close() }
        runCatching { serverSocket?.close() }
        clientSocket = null
        serverSocket = null
    }
}
