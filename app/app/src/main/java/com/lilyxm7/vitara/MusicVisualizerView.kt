package com.lilyxm7.vitara

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Ecualizador de barras fijas segmentadas en magenta predominante,
 * con picos cyan y cuadros que salen como cuetes sutiles y se rompen al caer,
 * activo únicamente cuando CarPlay está enlazado y reproduciendo.
 */
class MusicVisualizerView(context: Context) : View(context) {

    private data class FrequencyShard(
        var x: Float,
        var y: Float,
        var prevX: Float,
        var prevY: Float,
        var vx: Float,
        var vy: Float,
        var size: Float,
        var alpha: Float,
        val isCyan: Boolean,
        var burstDone: Boolean = false
    )

    private val barCount = 16
    private val levels = FloatArray(barCount) { 0f }
    private val prevLevels = FloatArray(barCount) { 0f }
    private val targets = FloatArray(barCount) { 0f }
    private val peaks = FloatArray(barCount) { 0f }
    private val peakHold = IntArray(barCount) { 0 }
    private val shards = mutableListOf<FrequencyShard>()
    private val paintBar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintPeak = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintShard = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintTrail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private var linked = false
    private var playing = false
    private var isDark = false
    private var hasRealFft = false
    private var lastFftMs = 0L
    private var phase = 0f

    fun setThemeDark(dark: Boolean) {
        isDark = dark
        invalidate()
    }

    fun setFrequencies(bands: IntArray) {
        if (!linked || !playing || bands.isEmpty()) return
        hasRealFft = true
        lastFftMs = System.currentTimeMillis()
        for (i in 0 until barCount) {
            val v = bands.getOrElse(i) { 0 }
            targets[i] = (v / 99f).coerceIn(0.03f, 1.0f)
        }
        postInvalidateOnAnimation()
    }

    fun setLinkedAndPlaying(isLinked: Boolean, isPlaying: Boolean) {
        if (linked == isLinked && playing == isPlaying) return
        linked = isLinked
        playing = isPlaying
        if (linked && playing) {
            postInvalidateOnAnimation()
        } else {
            resetState()
            invalidate()
        }
    }

    fun setPlaying(isPlaying: Boolean) {
        setLinkedAndPlaying(linked, isPlaying)
    }

    private fun resetState() {
        hasRealFft = false
        lastFftMs = 0L
        shards.clear()
        for (i in 0 until barCount) {
            levels[i] = 0f
            prevLevels[i] = 0f
            targets[i] = 0f
            peaks[i] = 0f
            peakHold[i] = 0
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!linked || !playing) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val gap = 3.5f * density
        val barW = ((w - gap * (barCount - 1)) / barCount).coerceAtLeast(3f)
        val magenta = Color.parseColor(if (isDark) "#A82D6C" else "#8F265C")
        val cyan = Color.parseColor(if (isDark) "#2DE2E6" else "#00B8D4")

        val now = System.currentTimeMillis()
        val usingReal = hasRealFft && (now - lastFftMs < 1400L)

        if (!usingReal) {
            // Pulso mínimo mientras llegan los primeros FFT reales (sin cuetes ni ondas locas)
            phase += 0.06f
            for (i in 0 until barCount) {
                targets[i] = 0.05f + 0.07f * abs(sin(phase + i * 0.45f))
            }
        }

        val spawnedThisFrame = mutableListOf<FrequencyShard>()
        for (i in 0 until barCount) {
            prevLevels[i] = levels[i]
            levels[i] = levels[i] * 0.72f + targets[i] * 0.28f

            // Lanzar "cuetes" sutiles solo cuando hay música con FFT real
            val delta = levels[i] - prevLevels[i]
            if (usingReal && (delta > 0.06f || (levels[i] > 0.62f && Random.nextFloat() < 0.10f)) &&
                shards.size + spawnedThisFrame.size < 26
            ) {
                val left = i * (barW + gap)
                val sx = left + barW * (0.25f + Random.nextFloat() * 0.5f)
                val sy = (h - h * levels[i]).coerceIn(6f, h - 6f)
                spawnedThisFrame.add(
                    FrequencyShard(
                        x = sx,
                        y = sy,
                        prevX = sx,
                        prevY = sy + 4f * density,
                        vx = (Random.nextFloat() - 0.5f) * 1.4f * density,
                        vy = -(2.4f + Random.nextFloat() * 2.6f) * density,
                        size = (3.0f * density).coerceAtLeast(3f),
                        alpha = 205f,
                        isCyan = Random.nextFloat() < 0.5f
                    )
                )
            }

            if (levels[i] >= peaks[i]) {
                peaks[i] = levels[i]
                peakHold[i] = 12
            } else {
                if (peakHold[i] > 0) {
                    peakHold[i]--
                } else {
                    peaks[i] = (peaks[i] - 0.012f).coerceAtLeast(levels[i])
                }
            }
        }
        shards.addAll(spawnedThisFrame)

        val segH = (4.0f * density).coerceAtLeast(3f)
        val segGap = (1.8f * density).coerceAtLeast(1.4f)
        val stepY = segH + segGap

        for (i in 0 until barCount) {
            val left = i * (barW + gap)
            val level = levels[i]
            if (level <= 0.01f) continue
            val activeH = (h * level).coerceAtLeast(segH)

            paintBar.color = when {
                level > 0.72f -> Color.parseColor(if (isDark) "#C23B80" else "#A62E6B")
                level > 0.42f -> magenta
                else -> Color.parseColor(if (isDark) "#731E4A" else "#6E1A45")
            }
            paintBar.alpha = 175

            var y = h - segH
            val minY = h - activeH
            while (y >= minY && y >= 0f) {
                canvas.drawRoundRect(left, y, left + barW, y + segH, 2f, 2f, paintBar)
                y -= stepY
            }

            paintPeak.color = cyan
            paintPeak.alpha = 215
            val peakY = (h - h * peaks[i]).coerceIn(0f, h - segH)
            canvas.drawRoundRect(left, peakY, left + barW, peakY + segH, 2f, 2f, paintPeak)
        }

        // Cuadros tipo cuete que suben con estela, se rompen arriba y caen suavemente
        val microSparks = mutableListOf<FrequencyShard>()
        val it = shards.iterator()
        paintTrail.strokeWidth = 1.6f * density
        while (it.hasNext()) {
            val s = it.next()
            s.prevX = s.x
            s.prevY = s.y
            s.x += s.vx
            s.y += s.vy
            s.vy += 0.19f * density

            // Al frenar en el ápice, se rompe en 2 microcuadros sutiles
            if (!s.burstDone && s.vy >= -0.2f * density && s.size > 2.2f * density) {
                s.burstDone = true
                if (shards.size + microSparks.size < 30) {
                    for (side in intArrayOf(-1, 1)) {
                        microSparks.add(
                            FrequencyShard(
                                x = s.x,
                                y = s.y,
                                prevX = s.x,
                                prevY = s.y,
                                vx = side * (0.9f + Random.nextFloat() * 0.9f) * density,
                                vy = -(0.6f + Random.nextFloat() * 0.8f) * density,
                                size = (s.size * 0.6f).coerceAtLeast(2f),
                                alpha = s.alpha * 0.85f,
                                isCyan = !s.isCyan,
                                burstDone = true
                            )
                        )
                    }
                }
                s.alpha -= 14f
            } else {
                s.alpha -= 5.2f
            }

            if (s.alpha <= 8f || s.y > h + 8f) {
                it.remove()
                continue
            }

            val col = if (s.isCyan) cyan else magenta
            paintTrail.color = col
            paintTrail.alpha = (s.alpha * 0.45f).toInt().coerceIn(0, 255)
            canvas.drawLine(s.prevX + s.size * 0.5f, s.prevY + s.size * 0.5f, s.x + s.size * 0.5f, s.y + s.size * 0.5f, paintTrail)

            paintShard.color = col
            paintShard.alpha = s.alpha.toInt().coerceIn(0, 255)
            canvas.drawRoundRect(s.x, s.y, s.x + s.size, s.y + s.size, 1.5f, 1.5f, paintShard)
        }
        shards.addAll(microSparks)

        postInvalidateOnAnimation()
    }
}
