package com.lilyxm7.vitara

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

/**
 * HUD Cyberpunk expandido de telemetría (Temperatura, RPM, Velocidad, Batería)
 * con barras de cuadritos y picos animados que ocupa el lugar del avatar cuando
 * Lily está en la pantalla de CarPlay.
 */
class CyberTelemetryHudView(context: Context) : View(context) {

    private var isDark = false
    private var tempC: Int? = null
    private var rpmVal: Int? = null
    private var speedVal: Int? = null
    private var batteryV: Float? = null
    private var fanThreshold: Int = 87

    private var smoothTemp = 0f
    private var smoothRpm = 0f
    private var smoothSpeed = 0f
    private var rpmPeak = 0f
    private var speedPeak = 0f
    private var rpmPeakHold = 0
    private var speedPeakHold = 0
    private var pulsePhase = 0f

    private val paintBox = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val paintLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val paintValue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val paintCell = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setThemeDark(dark: Boolean) {
        isDark = dark
        invalidate()
    }

    fun setTelemetry(tel: VitaraTelemetry, fanAlertThreshold: Int) {
        tempC = tel.coolantC
        rpmVal = tel.rpm
        speedVal = tel.speedKmh
        batteryV = tel.batteryV?.toFloat()
        fanThreshold = fanAlertThreshold
        if (visibility == VISIBLE) postInvalidateOnAnimation()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) {
            postInvalidateOnAnimation()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (visibility != VISIBLE) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val d = resources.displayMetrics.density
        pulsePhase += 0.08f

        val targetTemp = ((tempC ?: 0) / 115f).coerceIn(0f, 1f)
        val targetRpm = ((rpmVal ?: 0) / 6500f).coerceIn(0f, 1f)
        val targetSpeed = ((speedVal ?: 0) / 160f).coerceIn(0f, 1f)

        smoothTemp = smoothTemp * 0.80f + targetTemp * 0.20f
        smoothRpm = smoothRpm * 0.72f + targetRpm * 0.28f
        smoothSpeed = smoothSpeed * 0.74f + targetSpeed * 0.26f

        if (smoothRpm >= rpmPeak) {
            rpmPeak = smoothRpm
            rpmPeakHold = 18
        } else if (rpmPeakHold > 0) {
            rpmPeakHold--
        } else {
            rpmPeak = (rpmPeak - 0.008f).coerceAtLeast(smoothRpm)
        }

        if (smoothSpeed >= speedPeak) {
            speedPeak = smoothSpeed
            speedPeakHold = 18
        } else if (speedPeakHold > 0) {
            speedPeakHold--
        } else {
            speedPeak = (speedPeak - 0.008f).coerceAtLeast(smoothSpeed)
        }

        val cardBg = Color.parseColor(if (isDark) "#CC141028" else "#E6FFFFFF")
        val borderCol = Color.parseColor(if (isDark) "#2C244F" else "#CFC6E6")
        val mutedCol = Color.parseColor(if (isDark) "#8A82B0" else "#625A85")
        val textCol = Color.parseColor(if (isDark) "#F0EDFF" else "#19142C")
        val cyan = Color.parseColor(if (isDark) "#2DE2E6" else "#0097A7")
        val magenta = Color.parseColor(if (isDark) "#FF2A6D" else "#E01E63")
        val green = Color.parseColor(if (isDark) "#39E5B6" else "#0A9C6D")
        val amber = Color.parseColor("#FFB000")
        val offCell = Color.parseColor(if (isDark) "#221C3D" else "#E5DFF2")

        val pad = 8f * d
        val gap = 8f * d
        val boxH = ((h - gap * 2f) / 3f).coerceAtLeast(52f * d)

        // 1) Bloque TEMPERATURA + BATERÍA
        drawCard(canvas, 0f, 0f, w, boxH, cardBg, borderCol, d)
        val c = tempC
        val (zone, tempCol) = when {
            c == null -> "SIN SEÑAL OBD" to mutedCol
            c <= 59 -> "MOTOR FRÍO" to cyan
            c <= 79 -> "CALENTANDO" to amber
            c < fanThreshold -> "ÓPTIMO" to green
            c < 105 -> "PRENDER VENTILADOR" to magenta
            else -> "PELIGRO" to Color.parseColor("#FF1744")
        }

        paintLabel.color = mutedCol
        paintLabel.textSize = 11f * d
        canvas.drawText("COOLANT // $zone", pad, 16f * d, paintLabel)

        paintValue.color = tempCol
        paintValue.textSize = 32f * d
        val tempStr = if (c != null) "$c °C" else "-- °C"
        canvas.drawText(tempStr, pad, 50f * d, paintValue)

        // Batería arriba a la derecha
        val voltStr = batteryV?.let { String.format("%.1f V", it) } ?: "-- V"
        paintLabel.color = cyan
        paintLabel.textSize = 13f * d
        val vw = paintLabel.measureText(voltStr)
        canvas.drawText("BAT $voltStr", w - pad - vw - 30f * d, 18f * d, paintLabel)

        drawCyberBlocks(
            canvas = canvas,
            left = pad,
            top = boxH - 18f * d,
            totalW = w - pad * 2f,
            cellH = 10f * d,
            count = 22,
            ratio = smoothTemp,
            peakRatio = smoothTemp,
            offColor = offCell,
            lowColor = cyan,
            midColor = green,
            highColor = magenta,
            peakColor = textCol,
            idleScan = (c == null)
        )

        // 2) Bloque RPM con cuadritos Cyberpunk
        val y2 = boxH + gap
        drawCard(canvas, 0f, y2, w, y2 + boxH, cardBg, borderCol, d)
        paintLabel.color = mutedCol
        paintLabel.textSize = 11f * d
        canvas.drawText("ENGINE // RPM", pad, y2 + 16f * d, paintLabel)

        paintValue.color = textCol
        paintValue.textSize = 26f * d
        canvas.drawText("${rpmVal ?: "--"}", pad, y2 + 44f * d, paintValue)

        drawCyberBlocks(
            canvas = canvas,
            left = pad,
            top = y2 + boxH - 22f * d,
            totalW = w - pad * 2f,
            cellH = 13f * d,
            count = 24,
            ratio = smoothRpm,
            peakRatio = rpmPeak,
            offColor = offCell,
            lowColor = green,
            midColor = cyan,
            highColor = magenta,
            peakColor = amber,
            idleScan = (rpmVal == null)
        )

        // 3) Bloque VELOCIDAD con cuadritos Cyberpunk
        val y3 = (boxH + gap) * 2f
        drawCard(canvas, 0f, y3, w, h, cardBg, borderCol, d)
        paintLabel.color = mutedCol
        paintLabel.textSize = 11f * d
        canvas.drawText("SPEED // KM/H", pad, y3 + 16f * d, paintLabel)

        paintValue.color = cyan
        paintValue.textSize = 28f * d
        val spdStr = if (speedVal != null) "$speedVal km/h" else "-- km/h"
        canvas.drawText(spdStr, pad, y3 + 45f * d, paintValue)

        drawCyberBlocks(
            canvas = canvas,
            left = pad,
            top = y3 + boxH - 22f * d,
            totalW = w - pad * 2f,
            cellH = 13f * d,
            count = 24,
            ratio = smoothSpeed,
            peakRatio = speedPeak,
            offColor = offCell,
            lowColor = cyan,
            midColor = magenta,
            highColor = amber,
            peakColor = textCol,
            idleScan = (speedVal == null)
        )

        postInvalidateOnAnimation()
    }

    private fun drawCard(
        canvas: Canvas,
        l: Float,
        t: Float,
        r: Float,
        b: Float,
        fill: Int,
        stroke: Int,
        d: Float
    ) {
        paintBox.color = fill
        canvas.drawRect(l, t, r, b, paintBox)
        paintBorder.color = stroke
        paintBorder.strokeWidth = 1.2f * d
        canvas.drawRect(l, t, r, b, paintBorder)
    }

    private fun drawCyberBlocks(
        canvas: Canvas,
        left: Float,
        top: Float,
        totalW: Float,
        cellH: Float,
        count: Int,
        ratio: Float,
        peakRatio: Float,
        offColor: Int,
        lowColor: Int,
        midColor: Int,
        highColor: Int,
        peakColor: Int,
        idleScan: Boolean
    ) {
        val d = resources.displayMetrics.density
        val gap = 2.5f * d
        val cellW = ((totalW - gap * (count - 1)) / count).coerceAtLeast(3f)
        val activeCount = if (idleScan) 0 else (ratio * count).toInt().coerceIn(if (ratio > 0f) 1 else 0, count)
        val peakIdx = (peakRatio * (count - 1)).toInt().coerceIn(0, count - 1)
        val edgePulse = (0.70f + 0.30f * abs(sin(pulsePhase * 1.4f)))

        for (i in 0 until count) {
            val x = left + i * (cellW + gap)
            val isLit = i < activeCount
            val isEdge = isLit && (i == activeCount - 1)
            val isPeak = !idleScan && peakRatio > 0.03f && i == peakIdx

            paintCell.color = when {
                isPeak -> peakColor
                isLit -> when {
                    i < count * 0.45f -> lowColor
                    i < count * 0.78f -> midColor
                    else -> highColor
                }
                else -> offColor
            }
            paintCell.alpha = when {
                isEdge -> (255 * edgePulse).toInt().coerceIn(140, 255)
                isPeak || isLit -> 235
                else -> 130
            }
            canvas.drawRect(x, top, x + cellW, top + cellH, paintCell)
        }
    }
}
