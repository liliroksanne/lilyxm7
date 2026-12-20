package com.lilyxm7.vitara

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.View
import kotlin.random.Random

/**
 * Vista ligera del avatar ASCII de cuerpo completo bailando según el género musical.
 */
class AsciiDancerView(context: Context) : View(context) {

    private var playing = false
    private var genre: String? = null
    private var darkMode = true
    private var moveId = 0
    private var phase = 0
    private var beats = 0

    private val handler = Handler(Looper.getMainLooper())
    private val paintBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }
    private val paintLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!playing || visibility != VISIBLE) return
            phase = (phase + 1) % 4
            beats++
            if (beats >= 8) {
                beats = 0
                moveId = AsciiDancerEngine.pickMoveForGenre(genre, Random.nextInt())
            }
            invalidate()
            val step = AsciiDancerEngine.styleForGenre(genre).stepMs
            handler.postDelayed(this, step)
        }
    }

    fun setThemeDark(dark: Boolean) {
        darkMode = dark
        invalidate()
    }

    fun setDanceState(isPlaying: Boolean, trackGenre: String?) {
        val genreChanged = trackGenre != genre
        val wasPlaying = playing
        playing = isPlaying
        genre = trackGenre
        if (isPlaying && (genreChanged || !wasPlaying)) {
            moveId = AsciiDancerEngine.pickMoveForGenre(trackGenre, Random.nextInt())
            phase = 0
            beats = 0
        }
        handler.removeCallbacks(ticker)
        if (isPlaying && visibility == VISIBLE) {
            handler.post(ticker)
        }
        invalidate()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        handler.removeCallbacks(ticker)
        if (playing && visibility == VISIBLE) {
            handler.post(ticker)
        }
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val frame = AsciiDancerEngine.frame(moveId, phase)
        val lineCount = frame.lines.size + 1
        val textSz = (height / (lineCount * 1.18f)).coerceIn(18f, 44f)
        paintBody.textSize = textSz
        paintLabel.textSize = (textSz * 0.52f).coerceIn(14f, 24f)

        paintBody.color = when {
            phase % 2 == 0 -> Color.parseColor(if (darkMode) "#39E5B6" else "#0A9C6D")
            else -> Color.parseColor(if (darkMode) "#FF2A6D" else "#D91B5C")
        }
        paintLabel.color = Color.parseColor(if (darkMode) "#FFD166" else "#B45309")

        val cx = width * 0.5f + frame.offsetX * (textSz * 0.35f)
        val lineH = textSz * 1.06f
        val startY = textSz + frame.offsetY * (textSz * 0.18f)
        frame.lines.forEachIndexed { idx, line ->
            canvas.drawText(line, cx, startY + idx * lineH, paintBody)
        }
        canvas.drawText(
            "♪ ${frame.style.label} · ${frame.moveName}",
            width * 0.5f,
            (startY + frame.lines.size * lineH + textSz * 0.35f).coerceAtMost(height - 6f),
            paintLabel
        )
    }
}
