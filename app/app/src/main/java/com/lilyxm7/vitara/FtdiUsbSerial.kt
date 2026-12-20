package com.lilyxm7.vitara

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.io.IOException

/**
 * Driver USB Host basado en usb-serial-for-android para Vgate vLinker FS (FTDI 0403:6015), CH340 y CP210x.
 */
class FtdiUsbSerial(
    private val usbManager: UsbManager,
    val device: UsbDevice
) {
    private var port: UsbSerialPort? = null

    fun open(baudrate: Int = 115200) {
        val driver = UsbSerialProber.getDefaultProber().probeDevice(device)
            ?: throw IOException(
                "Sin driver compatible para %04X:%04X".format(device.vendorId, device.productId)
            )
        val connection = usbManager.openDevice(device)
            ?: throw IOException("No se pudo abrir el dispositivo USB (sin permiso).")

        val serialPort = driver.ports.firstOrNull()
            ?: throw IOException("El adaptador no expone puertos serie.")

        serialPort.open(connection)
        serialPort.setParameters(
            baudrate,
            8,
            UsbSerialPort.STOPBITS_1,
            UsbSerialPort.PARITY_NONE
        )
        try {
            serialPort.dtr = true
            serialPort.rts = true
        } catch (_: UnsupportedOperationException) {
            // Algunos adaptadores no soportan DTR/RTS
        }
        port = serialPort
    }

    fun askElm(cmd: String, timeoutMs: Int = 1500): String {
        val p = port ?: throw IOException("USB desconectado")

        // Drena basura residual
        val drain = ByteArray(256)
        while (p.read(drain, 20) > 0) {
            // descartar
        }

        val payload = (cmd.trim() + "\r").toByteArray(Charsets.US_ASCII)
        p.write(payload, 500)

        val sb = StringBuilder()
        val buf = ByteArray(256)
        val deadline = System.currentTimeMillis() + timeoutMs

        while (System.currentTimeMillis() < deadline) {
            val n = p.read(buf, 100)
            if (n > 0) {
                val chunk = String(buf, 0, n, Charsets.US_ASCII)
                sb.append(chunk)
                if (chunk.contains('>')) break
            }
        }
        return sb.toString().replace(">", "").replace("\r", "\n").trim()
    }

    fun close() {
        try {
            port?.close()
        } catch (_: Exception) {
        } finally {
            port = null
        }
    }
}
