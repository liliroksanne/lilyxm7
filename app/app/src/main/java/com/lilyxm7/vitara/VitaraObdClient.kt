package com.lilyxm7.vitara

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import kotlin.concurrent.thread
import kotlin.math.sin

data class VitaraTelemetry(
    val connected: Boolean = false,
    val simMode: Boolean = false,
    val ecuOnline: Boolean = false,
    val statusText: String = "CONECTA EL VLINKER FS POR OTG",
    val coolantC: Int? = null,
    val rpm: Int? = null,
    val speedKmh: Int? = null,
    val loadPct: Int? = null,
    val batteryV: Double? = null
)

class VitaraObdClient(
    private val onUpdate: (VitaraTelemetry) -> Unit,
    private val onLog: (String) -> Unit
) {
    @Volatile
    private var running = false
    private var worker: Thread? = null
    private var usbSerial: FtdiUsbSerial? = null
    private val pendingRawProbes = java.util.concurrent.ConcurrentLinkedQueue<Pair<String, (String) -> Unit>>()

    fun sendRawObdCommand(cmd: String, onResult: (String) -> Unit) {
        val clean = cmd.trim().uppercase()
        if (clean.isEmpty()) {
            onResult("COMANDO VACIO")
            return
        }
        if (!running) {
            onResult("SIN CONEXION OBD")
            return
        }
        pendingRawProbes.add(clean to onResult)
    }

    private fun simProbeReply(cmd: String): String = when (cmd) {
        "010F" -> "41 0F 28" // Aire admisión ~0°C..40°C
        "0111" -> "41 11 26" // Posición mariposa TPS ~15%
        "0142" -> "41 42 36 B0" // Voltaje módulo control 14.0V
        "ATRV" -> "14.1V"
        "010B" -> "41 0B 24" // MAP 36 kPa
        "010E" -> "41 0E 90" // Avance encendido
        "0100" -> "41 00 BE 3E B8 13" // PIDs soportados 01-20
        "0120" -> "41 20 80 01 A0 01" // PIDs soportados 21-40
        else -> "NO DATA"
    }

    fun startUsb(usbManager: UsbManager, device: UsbDevice) {
        stop()
        running = true
        worker = thread(name = "VitaraObdUsb") {
            try {
                val bauds = intArrayOf(115200, 38400)
                var opened: FtdiUsbSerial? = null
                var activeBaud = 115200

                for (b in bauds) {
                    if (!running) break
                    onLog("Probando USB %04X:%04X @ %d bps...".format(device.vendorId, device.productId, b))
                    val cand = FtdiUsbSerial(usbManager, device)
                    cand.open(b)
                    Thread.sleep(350)
                    val atz = cand.askElm("ATZ", 2000)
                    onLog("ATZ ($b) -> '${atz.replace("\n", " ")}'")
                    if (atz.contains("ELM", true) || atz.contains("STN", true) ||
                        atz.contains("VLINKER", true) || atz.contains("OK", true)
                    ) {
                        opened = cand
                        activeBaud = b
                        onLog("Adaptador OK ($b bps): $atz")
                        break
                    }
                    cand.close()
                }

                if (opened == null) {
                    onUpdate(VitaraTelemetry(statusText = "ELM/vLinker no respondió a ATZ"))
                    return@thread
                }

                usbSerial = opened
                for (cmd in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATSP6", "ATAT1", "ATST64")) {
                    val r = opened.askElm(cmd, 1200)
                    onLog("$cmd -> $r")
                }

                var ecuOnline = false
                var cycle = 0
                var loggedRv = false

                while (running) {
                    if (!ecuOnline) {
                        val rv = opened.askElm("ATRV", 800)
                        if (!loggedRv) {
                            loggedRv = true
                            onLog("ATRV -> $rv")
                        }
                        val battWait = Regex("(\\d+\\.\\d+)").find(rv)?.groupValues?.get(1)?.toDoubleOrNull()
                        onUpdate(
                            VitaraTelemetry(
                                connected = true,
                                ecuOnline = false,
                                statusText = "Esperando que encienda el carro...",
                                batteryV = battWait
                            )
                        )
                        opened.askElm("ATSP6", 1000)
                        val raw0100 = opened.askElm("0100", 3500)
                        onLog("0100(SP6) -> $raw0100")
                        val r0100 = raw0100.uppercase().replace(Regex("[^0-9A-F]"), "")
                        if (r0100.contains("4100")) {
                            ecuOnline = true
                            onLog("ECU Vitara 2008 en línea ($activeBaud bps)")
                        } else {
                            opened.askElm("ATSP0", 1000)
                            val rawAuto = opened.askElm("0100", 6500)
                            onLog("0100(SP0) -> $rawAuto")
                            val rAuto = rawAuto.uppercase().replace(Regex("[^0-9A-F]"), "")
                            if (rAuto.contains("4100")) {
                                ecuOnline = true
                                val proto = opened.askElm("ATDP", 1000)
                                onLog("ECU en línea ($proto)")
                            } else {
                                // Prueba directa de 0105 por si la ECU omite 0100
                                val raw05 = opened.askElm("0105", 2000)
                                onLog("0105 -> $raw05")
                                val r05 = raw05.uppercase().replace(Regex("[^0-9A-F]"), "")
                                if (r05.contains("4105")) {
                                    ecuOnline = true
                                    onLog("ECU respondió directo a 0105")
                                } else {
                                    Thread.sleep(700)
                                    continue
                                }
                            }
                        }
                    }

                    val coolant = queryHex(opened, "0105", "4105")?.let {
                        if (it.length >= 6) it.substring(4, 6).toInt(16) - 40 else null
                    }
                    val rpm = queryHex(opened, "010C", "410C")?.let {
                        if (it.length >= 8) {
                            (it.substring(4, 6).toInt(16) * 256 + it.substring(6, 8).toInt(16)) / 4
                        } else null
                    }

                    var speed: Int? = null
                    var load: Int? = null
                    var batt: Double? = null

                    when (cycle % 3) {
                        0 -> speed = queryHex(opened, "010D", "410D")?.let {
                            if (it.length >= 6) it.substring(4, 6).toInt(16) else null
                        }
                        1 -> load = queryHex(opened, "0104", "4104")?.let {
                            if (it.length >= 6) (it.substring(4, 6).toInt(16) * 100) / 255 else null
                        }
                        2 -> {
                            val rv = opened.askElm("ATRV", 800)
                            batt = Regex("(\\d+\\.\\d+)").find(rv)?.groupValues?.get(1)?.toDoubleOrNull()
                        }
                    }

                    if (coolant == null && rpm == null) {
                        ecuOnline = false
                        onLog("Se perdió respuesta de la ECU")
                    } else {
                        onUpdate(
                            VitaraTelemetry(
                                connected = true,
                                ecuOnline = true,
                                statusText = "ECU VITARA 2008 EN LÍNEA",
                                coolantC = coolant,
                                rpm = rpm,
                                speedKmh = speed,
                                loadPct = load,
                                batteryV = batt
                            )
                        )
                    }

                    while (true) {
                        val probe = pendingRawProbes.poll() ?: break
                        val reply = runCatching { opened.askElm(probe.first, 1100).trim() }.getOrElse { "ERROR: ${it.message}" }
                        onLog("OBD PROBE [${probe.first}] -> $reply")
                        probe.second(reply.ifEmpty { "NO DATA" })
                    }

                    cycle++
                    Thread.sleep(250)
                }
            } catch (e: Exception) {
                onLog("Error USB: ${e.message}")
                onUpdate(VitaraTelemetry(statusText = "Error: ${e.message}"))
            } finally {
                usbSerial?.close()
                usbSerial = null
            }
        }
    }

    fun startSimulator() {
        stop()
        running = true
        worker = thread(name = "VitaraSim") {
            val start = System.currentTimeMillis()
            onLog("Simulador Vitara 2008 activado")
            while (running) {
                val sec = (System.currentTimeMillis() - start) / 1000.0
                val temp = (35 + sec * 2.2).toInt().coerceAtMost(103)
                val rpm = (820 + kotlin.math.abs(sin(sec * 0.8)) * 1900).toInt()
                val speed = (kotlin.math.max(0.0, sin(sec * 0.4)) * 75).toInt()
                val load = 20 + (rpm * 55 / 6500)
                onUpdate(
                    VitaraTelemetry(
                        connected = true,
                        simMode = true,
                        ecuOnline = true,
                        statusText = "SIMULADOR VITARA 2008 ACTIVO",
                        coolantC = temp,
                        rpm = rpm,
                        speedKmh = speed,
                        loadPct = load,
                        batteryV = 14.1
                    )
                )
                while (true) {
                    val probe = pendingRawProbes.poll() ?: break
                    val reply = simProbeReply(probe.first)
                    onLog("OBD SIM PROBE [${probe.first}] -> $reply")
                    probe.second(reply)
                }
                Thread.sleep(500)
            }
        }
    }

    private fun queryHex(sp: FtdiUsbSerial, cmd: String, prefix: String): String? {
        val raw = sp.askElm(cmd, 900).uppercase().replace(Regex("[^0-9A-F]"), "")
        val idx = raw.indexOf(prefix)
        return if (idx >= 0) raw.substring(idx) else null
    }

    fun stop() {
        running = false
        usbSerial?.close()
        worker?.join(600)
        worker = null
        onUpdate(VitaraTelemetry())
    }
}
