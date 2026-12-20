package com.lilyxm7.vitara

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.animation.DecelerateInterpolator

/**
 * Drawable flat cuadrado que anima el trazado del contorno poco a poco
 * (arriba → derecha → abajo → izquierda) al arrancar la app y periódicamente.
 */
class TerminalBorderDrawable(
    var fillColor: Int,
    var strokeColor: Int,
    private val strokeWidthPx: Float
) : Drawable() {

    var traceProgress: Float = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidateSelf()
        }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }
    private val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()
    private var animator: ValueAnimator? = null

    fun playTrace(durationMs: Long = 1400L, startDelayMs: Long = 0L) {
        animator?.cancel()
        traceProgress = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            startDelay = startDelayMs
            interpolator = DecelerateInterpolator(1.2f)
            addUpdateListener { anim ->
                traceProgress = anim.animatedValue as Float
            }
            start()
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val half = strokeWidthPx * 0.5f
        rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half)

        val bgAlpha = (Color.alpha(fillColor) * (0.25f + 0.75f * traceProgress)).toInt().coerceIn(0, 255)
        fillPaint.color = Color.argb(bgAlpha, Color.red(fillColor), Color.green(fillColor), Color.blue(fillColor))
        canvas.drawRect(rect, fillPaint)

        strokePaint.color = strokeColor
        strokePaint.strokeWidth = strokeWidthPx

        val p = traceProgress
        if (p >= 0.999f) {
            canvas.drawRect(rect, strokePaint)
            return
        }

        val w = rect.width()
        val h = rect.height()
        val perim = 2f * (w + h)
        if (perim <= 0f) return
        var rem = p * perim
        var tipX = rect.left
        var tipY = rect.top

        // 1. Arriba (izq -> der)
        if (rem > 0f) {
            val seg = rem.coerceAtMost(w)
            canvas.drawLine(rect.left, rect.top, rect.left + seg, rect.top, strokePaint)
            tipX = rect.left + seg
            tipY = rect.top
            rem -= seg
        }
        // 2. Derecha (arriba -> abajo)
        if (rem > 0f) {
            val seg = rem.coerceAtMost(h)
            canvas.drawLine(rect.right, rect.top, rect.right, rect.top + seg, strokePaint)
            tipX = rect.right
            tipY = rect.top + seg
            rem -= seg
        }
        // 3. Abajo (der -> izq)
        if (rem > 0f) {
            val seg = rem.coerceAtMost(w)
            canvas.drawLine(rect.right, rect.bottom, rect.right - seg, rect.bottom, strokePaint)
            tipX = rect.right - seg
            tipY = rect.bottom
            rem -= seg
        }
        // 4. Izquierda (abajo -> arriba)
        if (rem > 0f) {
            val seg = rem.coerceAtMost(h)
            canvas.drawLine(rect.left, rect.bottom, rect.left, rect.bottom - seg, strokePaint)
            tipX = rect.left
            tipY = rect.bottom - seg
        }

        tipPaint.color = Color.WHITE
        canvas.drawCircle(tipX, tipY, strokeWidthPx * 1.4f, tipPaint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
