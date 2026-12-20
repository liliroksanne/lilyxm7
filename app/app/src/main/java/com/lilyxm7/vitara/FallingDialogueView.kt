package com.lilyxm7.vitara

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.ceil
import kotlin.random.Random

/**
 * Overlay de diálogo sobre el avatar ASCII:
 * - Aparece arriba del avatar con efecto máquina de escribir estilo terminal.
 * - Después de unos segundos, cada letra se desprende y cae hacia abajo rotando al azar.
 * - Si llega un diálogo nuevo antes de que termine, las letras anteriores se caen de inmediato.
 */
class FallingDialogueView(context: Context) : View(context) {

    private data class Glyph(
        val ch: String,
        val baseX: Float,
        val baseY: Float,
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var rot: Float,
        var vRot: Float,
        var alpha: Float,
        var startDelayMs: Long
    )

    private var darkMode = false
    private var headerText = ""
    private var bodyText = ""
    private val glyphs = mutableListOf<Glyph>()
    private val fallingGlyphs = mutableListOf<Glyph>()
    private val cardRect = RectF()

    private var state = STATE_IDLE
    private var stateStartMs = 0L
    private var lastFrameMs = 0L
    private var revealChars = 0
    private var holdDurationMs = 3600L

    private val density = resources.displayMetrics.density

    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = 11.5f * density
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textSize = 13.5f * density
    }

    init {
        isClickable = false
        isFocusable = false
        visibility = GONE
        applyColors()
    }

    fun setDarkMode(dark: Boolean) {
        darkMode = dark
        applyColors()
        invalidate()
    }

    private fun applyColors() {
        if (darkMode) {
            cardPaint.color = Color.argb(205, 13, 10, 26)
            borderPaint.color = Color.parseColor("#39E5B6")
            headerPaint.color = Color.parseColor("#39E5B6")
            textPaint.color = Color.parseColor("#F0EDFF")
        } else {
            cardPaint.color = Color.argb(218, 246, 243, 255)
            borderPaint.color = Color.parseColor("#0A9C6D")
            headerPaint.color = Color.parseColor("#0A9C6D")
            textPaint.color = Color.parseColor("#19142C")
        }
    }

    fun showDialogue(title: String, body: String) {
        val cleanBody = body.replace("\r", "").trim()
        if (cleanBody.isEmpty()) return

        // Si había un diálogo previo visible, suelta de inmediato sus letras hacia abajo
        if (state != STATE_IDLE && glyphs.isNotEmpty()) {
            val count = if (state == STATE_TYPING) revealChars.coerceIn(0, glyphs.size) else glyphs.size
            for (i in 0 until count) {
                val g = glyphs[i]
                if (g.alpha > 0.05f) {
                    g.startDelayMs = 0L
                    g.vy = g.vy.coerceAtLeast(110f * density)
                    fallingGlyphs.add(g)
                }
            }
        }

        headerText = "lily@vitara:~$ ${title.lowercase()}"
        bodyText = "> $cleanBody"
        revealChars = 0
        holdDurationMs = (2800L + cleanBody.length * 24L).coerceIn(3200L, 6200L)
        state = STATE_TYPING
        stateStartMs = SystemClock.uptimeMillis()
        lastFrameMs = stateStartMs
        glyphs.clear()
        visibility = VISIBLE
        if (width > 0 && height > 0) buildGlyphLayout(width, height)
        invalidate()
    }

    fun clearDialogue() {
        state = STATE_IDLE
        glyphs.clear()
        if (fallingGlyphs.isEmpty()) {
            visibility = GONE
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0 && state != STATE_IDLE && glyphs.isEmpty()) {
            buildGlyphLayout(w, h)
        }
    }

    private fun buildGlyphLayout(totalW: Int, totalH: Int) {
        glyphs.clear()
        val padH = 12f * density
        val padV = 9f * density
        val marginH = 10f * density
        val bottomMargin = 8f * density
        val maxBoxW = (totalW - marginH * 2f).coerceAtLeast(120f * density)
        val innerW = (maxBoxW - padH * 2f).coerceAtLeast(80f * density)

        val headerHeight = 15f * density
        val lineHeight = textPaint.fontSpacing.coerceAtLeast(15f * density)

        val lines = wrapLines(bodyText, innerW)
        val boxH = padV * 2f + headerHeight + 4f * density + lines.size * lineHeight
        val topY = (totalH - boxH - bottomMargin).coerceAtLeast(6f * density)
        cardRect.set(marginH, topY, totalW - marginH, topY + boxH)

        val startX = cardRect.left + padH
        var baselineY = cardRect.top + padV + headerHeight + 4f * density - textPaint.ascent()

        for (line in lines) {
            var cursorX = startX
            for (ch in line) {
                val s = ch.toString()
                val cw = textPaint.measureText(s)
                if (!ch.isWhitespace()) {
                    glyphs.add(
                        Glyph(
                            ch = s,
                            baseX = cursorX,
                            baseY = baselineY,
                            x = cursorX,
                            y = baselineY,
                            vx = Random.nextFloat() * 70f * density - 35f * density,
                            vy = Random.nextFloat() * 40f * density + 15f * density,
                            rot = 0f,
                            vRot = (Random.nextFloat() * 440f - 220f) * if (Random.nextBoolean()) 1f else -1f,
                            alpha = 1f,
                            startDelayMs = Random.nextLong(0L, 680L)
                        )
                    )
                }
                cursorX += cw
            }
            baselineY += lineHeight
        }
    }

    private fun wrapLines(text: String, maxWidth: Float): List<String> {
        val out = mutableListOf<String>()
        for (rawLine in text.split('\n')) {
            val words = rawLine.split(' ')
            var current = StringBuilder()
            for (w in words) {
                val candidate = if (current.isEmpty()) w else "$current $w"
                if (textPaint.measureText(candidate) <= maxWidth) {
                    current.clear()
                    current.append(candidate)
                } else {
                    if (current.isNotEmpty()) {
                        out.add(current.toString())
                        current.clear()
                    }
                    if (textPaint.measureText(w) <= maxWidth) {
                        current.append(w)
                    } else {
                        var chunk = StringBuilder()
                        for (c in w) {
                            chunk.append(c)
                            if (textPaint.measureText(chunk.toString()) > maxWidth && chunk.length > 1) {
                                out.add(chunk.substring(0, chunk.length - 1))
                                chunk = StringBuilder(c.toString())
                            }
                        }
                        if (chunk.isNotEmpty()) current.append(chunk)
                    }
                }
            }
            if (current.isNotEmpty()) out.add(current.toString())
        }
        return out.ifEmpty { listOf(text) }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (state == STATE_IDLE && fallingGlyphs.isEmpty()) return
        if (state != STATE_IDLE && glyphs.isEmpty() && width > 0 && height > 0) buildGlyphLayout(width, height)

        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
        lastFrameMs = now
        val gravity = 680f * density
        val maxFallY = height.toFloat() + 40f * density
        var needNextFrame = false

        // 1) Dibuja las letras de diálogos anteriores que ya van cayendo
        if (fallingGlyphs.isNotEmpty()) {
            val it = fallingGlyphs.iterator()
            while (it.hasNext()) {
                val g = it.next()
                g.vy += gravity * dt
                g.x += g.vx * dt
                g.y += g.vy * dt
                g.rot += g.vRot * dt
                val fadeStart = height * 0.65f
                if (g.y > fadeStart) {
                    g.alpha = (1f - (g.y - fadeStart) / (height * 0.35f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                }
                if (g.y < maxFallY && g.alpha > 0.02f) {
                    needNextFrame = true
                    textPaint.alpha = (g.alpha * 255f).toInt().coerceIn(0, 255)
                    canvas.save()
                    canvas.rotate(g.rot, g.x, g.y)
                    canvas.drawText(g.ch, g.x, g.y, textPaint)
                    canvas.restore()
                } else {
                    it.remove()
                }
            }
        }

        // 2) Dibuja el diálogo actual
        if (state != STATE_IDLE && glyphs.isNotEmpty()) {
            when (state) {
                STATE_TYPING -> {
                    val elapsed = now - stateStartMs
                    val totalChars = glyphs.size
                    val charsPerSec = 55f
                    revealChars = ceil(elapsed / 1000f * charsPerSec).toInt().coerceAtMost(totalChars)
                    drawCardBackdrop(canvas, 1f)
                    drawHeader(canvas, 1f)
                    textPaint.alpha = 255
                    for (i in 0 until revealChars) {
                        val g = glyphs[i]
                        canvas.drawText(g.ch, g.baseX, g.baseY, textPaint)
                    }
                    if (revealChars >= totalChars) {
                        state = STATE_HOLDING
                        stateStartMs = now
                    }
                    needNextFrame = true
                }
                STATE_HOLDING -> {
                    val elapsed = now - stateStartMs
                    drawCardBackdrop(canvas, 1f)
                    drawHeader(canvas, 1f)
                    textPaint.alpha = 255
                    for (g in glyphs) {
                        canvas.drawText(g.ch, g.baseX, g.baseY, textPaint)
                    }
                    if (elapsed >= holdDurationMs) {
                        state = STATE_FALLING
                        stateStartMs = now
                    }
                    needNextFrame = true
                }
                STATE_FALLING -> {
                    val elapsed = now - stateStartMs
                    val cardFade = (1f - elapsed / 380f).coerceIn(0f, 1f)
                    if (cardFade > 0.01f) {
                        drawCardBackdrop(canvas, cardFade)
                        drawHeader(canvas, cardFade)
                    }
                    var anyAlive = false
                    for (g in glyphs) {
                        if (elapsed < g.startDelayMs) {
                            anyAlive = true
                            textPaint.alpha = 255
                            canvas.drawText(g.ch, g.baseX, g.baseY, textPaint)
                            continue
                        }
                        g.vy += gravity * dt
                        g.x += g.vx * dt
                        g.y += g.vy * dt
                        g.rot += g.vRot * dt
                        val fadeStart = height * 0.65f
                        if (g.y > fadeStart) {
                            g.alpha = (1f - (g.y - fadeStart) / (height * 0.35f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        }
                        if (g.y < maxFallY && g.alpha > 0.02f) {
                            anyAlive = true
                            textPaint.alpha = (g.alpha * 255f).toInt().coerceIn(0, 255)
                            canvas.save()
                            canvas.rotate(g.rot, g.x, g.y)
                            canvas.drawText(g.ch, g.x, g.y, textPaint)
                            canvas.restore()
                        }
                    }
                    if (anyAlive) {
                        needNextFrame = true
                    } else {
                        state = STATE_IDLE
                        glyphs.clear()
                    }
                }
            }
        }

        if (needNextFrame) {
            postInvalidateOnAnimation()
        } else if (state == STATE_IDLE && fallingGlyphs.isEmpty()) {
            visibility = GONE
        }
    }

    private fun drawCardBackdrop(canvas: Canvas, alphaFactor: Float) {
        val prevCardAlpha = cardPaint.alpha
        val prevBorderAlpha = borderPaint.alpha
        cardPaint.alpha = (prevCardAlpha * alphaFactor).toInt().coerceIn(0, 255)
        borderPaint.alpha = (prevBorderAlpha * alphaFactor).toInt().coerceIn(0, 255)
        val r = 8f * density
        canvas.drawRoundRect(cardRect, r, r, cardPaint)
        canvas.drawRoundRect(cardRect, r, r, borderPaint)
        cardPaint.alpha = prevCardAlpha
        borderPaint.alpha = prevBorderAlpha
    }

    private fun drawHeader(canvas: Canvas, alphaFactor: Float) {
        headerPaint.alpha = (255f * alphaFactor).toInt().coerceIn(0, 255)
        val x = cardRect.left + 12f * density
        val y = cardRect.top + 10f * density - headerPaint.ascent()
        canvas.drawText(headerText, x, y, headerPaint)
    }

    companion object {
        private const val STATE_IDLE = 0
        private const val STATE_TYPING = 1
        private const val STATE_HOLDING = 2
        private const val STATE_FALLING = 3
    }
}
