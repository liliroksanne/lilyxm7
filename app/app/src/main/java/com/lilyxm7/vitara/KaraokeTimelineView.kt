package com.lilyxm7.vitara

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Línea de tiempo interactiva estilo editor de video/DAW para bloques de letras karaoke:
 * - Pinch con 2 dedos para hacer zoom y scroll lateral sin mover bloques ni aguja.
 * - Carril inferior dedicado para scroll lateral rápido con 1 dedo (o en espacio vacío).
 * - Arrastrar bordes izquierdo/derecho para ampliar o reducir duración.
 * - Arrastrar cuerpo del bloque para moverlo en el tiempo.
 * - Tocar un bloque ya seleccionado (o doble tap) para editar su texto directo.
 * - Tocar/arrastrar la regla superior para hacer seek en la canción.
 */
class KaraokeTimelineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    data class LyricBlock(
        var startMs: Int,
        var endMs: Int,
        var text: String
    )

    var blocks: MutableList<LyricBlock> = mutableListOf()
        private set
    var selectedIndex: Int = -1
        private set
    var durationMs: Int = 180_000
        private set
    var playheadMs: Int = 0
        private set

    var onBlockSelected: ((Int) -> Unit)? = null
    var onBlockEditRequested: ((Int) -> Unit)? = null
    var onBlocksChanged: (() -> Unit)? = null
    var onSeekRequested: ((Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val minPxPerSec = 6f * density
    private val maxPxPerSec = 240f * density
    private var pxPerSec = 52f * density
    private var scrollPx = 0f

    private var darkMode = true
    private var accentColor = Color.parseColor("#00E5FF")
    private var secondaryColor = Color.parseColor("#9C1B57")

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rulerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val panLanePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scrollThumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1f * density }
    private val tickTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * density
        typeface = Typeface.MONOSPACE
    }
    private val panHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 9.5f * density
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }
    private val blockPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blockBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handleGripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        strokeWidth = 1.6f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val blockTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12f * density
        typeface = Typeface.MONOSPACE
    }
    private val playheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 2.4f * density
    }
    private val playheadBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private enum class DragMode { NONE, SCRUB_RULER, PAN_TIMELINE, RESIZE_START, RESIZE_END, MOVE_BLOCK, PINCH_ZOOM }
    private var dragMode = DragMode.NONE
    private var dragBlockIdx = -1
    private var wasAlreadySelectedOnDown = false
    private var downX = 0f
    private var downY = 0f
    private var origScrollPx = 0f
    private var origStartMs = 0
    private var origEndMs = 0
    private var ripplePushFollowing = false
    private var origSnapshot: List<Pair<Int, Int>> = emptyList()

    fun setRipplePush(enabled: Boolean) {
        ripplePushFollowing = enabled
        invalidate()
    }
    private var movedBeyondTap = false
    private var lastTapMs = 0L
    private var lastTapIdx = -1
    private var lastPinchFocusX = 0f

    private val rulerHeightPx = 30f * density
    private val panLaneHeightPx = 22f * density
    private val blockTopPadPx = 8f * density
    private val blockBottomPadPx = 8f * density
    private val handleHitPx = 24f * density
    private val tapSlopPx = 8f * density
    private val rectTmp = RectF()
    private val triPath = Path()

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                lastPinchFocusX = detector.focusX
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val oldPxPerSec = pxPerSec
                val newPxPerSec = (oldPxPerSec * detector.scaleFactor).coerceIn(minPxPerSec, maxPxPerSec)
                val focusX = detector.focusX
                // Mantener bajo los dedos el mismo instante de la canción mientras hacemos zoom + pan
                val focusTimeMs = ((scrollPx + focusX) / oldPxPerSec) * 1000f
                pxPerSec = newPxPerSec
                val newScroll = (focusTimeMs / 1000f) * newPxPerSec - focusX - (focusX - lastPinchFocusX)
                scrollPx = newScroll.coerceIn(0f, maxScrollPx())
                lastPinchFocusX = focusX
                invalidate()
                return true
            }
        }
    )

    fun applyTheme(isDark: Boolean, primaryAccent: Int, secondary: Int) {
        darkMode = isDark
        accentColor = primaryAccent
        secondaryColor = secondary
        invalidate()
    }

    fun setBlocks(newBlocks: MutableList<LyricBlock>, keepSelection: Int = -1) {
        blocks = newBlocks
        selectedIndex = keepSelection.coerceIn(-1, newBlocks.lastIndex)
        invalidate()
    }

    fun setSelectedIndex(index: Int, ensureVisible: Boolean = true) {
        selectedIndex = index.coerceIn(-1, blocks.lastIndex)
        if (ensureVisible && selectedIndex in blocks.indices) {
            scrollToMs(blocks[selectedIndex].startMs, center = true)
        } else {
            invalidate()
        }
    }

    fun setPlaybackState(posMs: Int, durMs: Int) {
        val safeDur = max(durMs, max(blocks.maxOfOrNull { it.endMs } ?: 60_000, 30_000))
        durationMs = safeDur
        playheadMs = posMs.coerceIn(0, safeDur)
        invalidate()
    }

    fun zoomIn() {
        val centerMs = pxToMs(scrollPx + width / 2f)
        pxPerSec = (pxPerSec * 1.35f).coerceIn(minPxPerSec, maxPxPerSec)
        scrollToMs(centerMs, center = true)
    }

    fun zoomOut() {
        val centerMs = pxToMs(scrollPx + width / 2f)
        pxPerSec = (pxPerSec / 1.35f).coerceIn(minPxPerSec, maxPxPerSec)
        scrollToMs(centerMs, center = true)
    }

    fun scrollToMs(ms: Int, center: Boolean = false) {
        val targetPx = msToPx(ms) - if (center && width > 0) width * 0.4f else 24f * density
        scrollPx = targetPx.coerceIn(0f, maxScrollPx())
        invalidate()
    }

    fun getViewportState(): Pair<Float, Float> = pxPerSec to scrollPx

    fun restoreViewportState(savedPxPerSec: Float, savedScrollPx: Float) {
        if (savedPxPerSec > 0f) {
            pxPerSec = savedPxPerSec.coerceIn(minPxPerSec, maxPxPerSec)
        }
        if (savedScrollPx >= 0f) {
            scrollPx = savedScrollPx.coerceIn(0f, maxScrollPx())
        }
        invalidate()
    }

    private fun msToPx(ms: Int): Float = (ms / 1000f) * pxPerSec

    private fun pxToMs(px: Float): Int = ((px / pxPerSec) * 1000f).toInt().coerceIn(0, durationMs)

    private fun maxScrollPx(): Float = max(0f, msToPx(durationMs) - width + 80f * density)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = (164f * density).toInt()
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val hMode = MeasureSpec.getMode(heightMeasureSpec)
        val hSize = MeasureSpec.getSize(heightMeasureSpec)
        val h = when (hMode) {
            MeasureSpec.EXACTLY -> hSize
            MeasureSpec.AT_MOST -> min(desiredH, hSize)
            else -> desiredH
        }
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        bgPaint.color = if (darkMode) Color.parseColor("#080E14") else Color.parseColor("#EEF3F7")
        rulerBgPaint.color = if (darkMode) Color.parseColor("#101B24") else Color.parseColor("#DCE6EE")
        panLanePaint.color = if (darkMode) Color.parseColor("#0D1720") else Color.parseColor("#DDE7EF")
        gridPaint.color = if (darkMode) Color.parseColor("#1B2A38") else Color.parseColor("#C8D4DF")
        tickTextPaint.color = if (darkMode) Color.parseColor("#8CA8BE") else Color.parseColor("#475C6E")
        panHintPaint.color = if (darkMode) Color.parseColor("#6A879C") else Color.parseColor("#546E7A")

        val panTop = h - panLaneHeightPx
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        canvas.drawRect(0f, 0f, w, rulerHeightPx, rulerBgPaint)
        canvas.drawLine(0f, rulerHeightPx, w, rulerHeightPx, gridPaint)

        // Ticks en la regla
        val stepSec = when {
            pxPerSec >= 100f * density -> 2
            pxPerSec >= 45f * density -> 5
            pxPerSec >= 18f * density -> 10
            else -> 20
        }
        val firstVisibleMs = pxToMs(scrollPx)
        val lastVisibleMs = pxToMs(scrollPx + w)
        val firstTickSec = max(0, (firstVisibleMs / 1000) / stepSec * stepSec)
        val lastTickSec = (lastVisibleMs / 1000) + stepSec
        for (sec in firstTickSec..lastTickSec step stepSec) {
            val x = msToPx(sec * 1000) - scrollPx
            if (x in -20f..(w + 20f)) {
                canvas.drawLine(x, rulerHeightPx * 0.55f, x, panTop, gridPaint)
                val label = String.format("%d:%02d", sec / 60, sec % 60)
                canvas.drawText(label, x + 3f * density, rulerHeightPx * 0.78f, tickTextPaint)
            }
        }

        // Bloques de letras
        val blockTop = rulerHeightPx + blockTopPadPx
        val blockBottom = panTop - blockBottomPadPx
        val blockHeight = max(20f, blockBottom - blockTop)
        val corner = 9f * density
        val handleVisualW = 12f * density

        for (i in blocks.indices) {
            val b = blocks[i]
            val left = msToPx(b.startMs) - scrollPx
            val right = msToPx(b.endMs) - scrollPx
            if (right < -20f || left > w + 20f) continue

            val isSelected = (i == selectedIndex)
            val safeRight = max(right, left + 26f * density)
            rectTmp.set(left, blockTop, safeRight, blockBottom)

            blockPaint.color = if (isSelected) {
                if (darkMode) Color.argb(190, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor))
                else Color.argb(145, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor))
            } else {
                if (darkMode) Color.parseColor("#162836") else Color.parseColor("#D4E4EE")
            }
            canvas.drawRoundRect(rectTmp, corner, corner, blockPaint)

            blockBorderPaint.color = if (isSelected) accentColor else (if (darkMode) Color.parseColor("#2F526B") else Color.parseColor("#7CA0B8"))
            blockBorderPaint.strokeWidth = if (isSelected) 2.4f * density else 1.3f * density
            canvas.drawRoundRect(rectTmp, corner, corner, blockBorderPaint)

            // Manijas laterales amplias para estirar/reducir
            handlePaint.color = if (isSelected) accentColor else Color.argb(115, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            if (safeRight - left > handleVisualW * 2.2f) {
                canvas.drawRoundRect(left, blockTop, left + handleVisualW, blockBottom, corner, corner, handlePaint)
                canvas.drawRoundRect(safeRight - handleVisualW, blockTop, safeRight, blockBottom, corner, corner, handlePaint)
                if (isSelected) {
                    val midY = (blockTop + blockBottom) / 2f
                    val gripH = 12f * density
                    canvas.drawLine(left + handleVisualW * 0.5f, midY - gripH, left + handleVisualW * 0.5f, midY + gripH, handleGripPaint)
                    canvas.drawLine(safeRight - handleVisualW * 0.5f, midY - gripH, safeRight - handleVisualW * 0.5f, midY + gripH, handleGripPaint)
                }
            }

            // Texto multilínea dentro del bloque
            val padSide = handleVisualW + 6f * density
            val innerW = (safeRight - left - padSide * 2f).toInt()
            if (innerW > (16f * density).toInt()) {
                blockTextPaint.color = if (darkMode) Color.WHITE else Color.parseColor("#0B1A24")
                blockTextPaint.typeface = if (isSelected) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
                val layout = StaticLayout.Builder.obtain(b.text.trim(), 0, b.text.trim().length, blockTextPaint, innerW)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(4)
                    .setEllipsize(android.text.TextUtils.TruncateAt.END)
                    .build()
                val textY = blockTop + max(4f * density, (blockHeight - layout.height) / 2f)
                canvas.save()
                canvas.translate(left + padSide, textY)
                canvas.clipRect(0f, 0f, innerW.toFloat(), blockHeight - 6f * density)
                layout.draw(canvas)
                canvas.restore()
            }
        }

        // Carril inferior para scroll lateral con 1 dedo + barra indicadora
        canvas.drawRect(0f, panTop, w, h, panLanePaint)
        canvas.drawLine(0f, panTop, w, panTop, gridPaint)
        val totalPx = max(w, msToPx(durationMs) + 80f * density)
        val thumbW = max(28f * density, (w / totalPx) * w)
        val maxScroll = max(1f, totalPx - w)
        val thumbX = (scrollPx / maxScroll) * (w - thumbW)
        scrollThumbPaint.color = Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        canvas.drawRoundRect(thumbX, panTop + 3f * density, thumbX + thumbW, h - 3f * density, 4f * density, 4f * density, scrollThumbPaint)
        canvas.drawText("⇄ desliza aquí para recorrer · pellizca para zoom", w / 2f, h - 6f * density, panHintPaint)

        // Playhead (aguja de reproducción actual)
        val phX = msToPx(playheadMs) - scrollPx
        if (phX in -10f..(w + 10f)) {
            playheadPaint.color = Color.parseColor("#00FF9D")
            playheadBadgePaint.color = Color.parseColor("#00FF9D")
            canvas.drawLine(phX, rulerHeightPx, phX, panTop, playheadPaint)

            triPath.reset()
            triPath.moveTo(phX - 8f * density, 2f * density)
            triPath.lineTo(phX + 8f * density, 2f * density)
            triPath.lineTo(phX, rulerHeightPx - 2f * density)
            triPath.close()
            canvas.drawPath(triPath, playheadBadgePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        scaleDetector.onTouchEvent(event)

        // Si hay 2 o más dedos, entramos en modo PINCH_ZOOM y revertimos cualquier edición accidental de 1 dedo
        if (event.pointerCount >= 2) {
            if (dragMode != DragMode.PINCH_ZOOM) {
                if ((dragMode == DragMode.MOVE_BLOCK || dragMode == DragMode.RESIZE_START || dragMode == DragMode.RESIZE_END) &&
                    dragBlockIdx in blocks.indices
                ) {
                    if (origSnapshot.size == blocks.size) {
                        for (i in blocks.indices) {
                            blocks[i].startMs = origSnapshot[i].first
                            blocks[i].endMs = origSnapshot[i].second
                        }
                    } else {
                        blocks[dragBlockIdx].startMs = origStartMs
                        blocks[dragBlockIdx].endMs = origEndMs
                    }
                    onBlocksChanged?.invoke()
                }
                dragMode = DragMode.PINCH_ZOOM
                dragBlockIdx = -1
                movedBeyondTap = true
                invalidate()
            }
            return true
        }

        val x = event.x
        val y = event.y
        val panTop = height - panLaneHeightPx

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                movedBeyondTap = false
                origScrollPx = scrollPx

                if (y >= panTop) {
                    dragMode = DragMode.PAN_TIMELINE
                    dragBlockIdx = -1
                    return true
                }

                if (y <= rulerHeightPx) {
                    dragMode = DragMode.SCRUB_RULER
                    val targetMs = pxToMs(x + scrollPx)
                    playheadMs = targetMs
                    onSeekRequested?.invoke(targetMs)
                    invalidate()
                    return true
                }

                val hitIdx = findHitBlock(x)
                if (hitIdx >= 0) {
                    dragBlockIdx = hitIdx
                    wasAlreadySelectedOnDown = (selectedIndex == hitIdx)
                    val b = blocks[hitIdx]
                    origStartMs = b.startMs
                    origEndMs = b.endMs
                    origSnapshot = blocks.map { it.startMs to it.endMs }
                    val leftPx = msToPx(b.startMs) - scrollPx
                    val rightPx = msToPx(b.endMs) - scrollPx

                    dragMode = when {
                        abs(x - leftPx) <= handleHitPx -> DragMode.RESIZE_START
                        abs(x - rightPx) <= handleHitPx -> DragMode.RESIZE_END
                        else -> DragMode.MOVE_BLOCK
                    }
                    if (selectedIndex != hitIdx) {
                        selectedIndex = hitIdx
                        onBlockSelected?.invoke(hitIdx)
                    }
                    invalidate()
                } else {
                    dragBlockIdx = -1
                    wasAlreadySelectedOnDown = false
                    dragMode = DragMode.PAN_TIMELINE
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragMode == DragMode.PINCH_ZOOM) return true
                val dx = x - downX
                if (abs(dx) > tapSlopPx) movedBeyondTap = true

                when (dragMode) {
                    DragMode.SCRUB_RULER -> {
                        val targetMs = pxToMs(x + scrollPx)
                        playheadMs = targetMs
                        invalidate()
                    }
                    DragMode.PAN_TIMELINE -> {
                        scrollPx = (origScrollPx - dx).coerceIn(0f, maxScrollPx())
                        invalidate()
                    }
                    DragMode.RESIZE_START -> {
                        if (dragBlockIdx in blocks.indices) {
                            val b = blocks[dragBlockIdx]
                            val deltaMs = ((dx / pxPerSec) * 1000f).toInt()
                            val minStart = if (dragBlockIdx > 0) blocks[dragBlockIdx - 1].endMs else 0
                            val maxStart = b.endMs - 300
                            b.startMs = (origStartMs + deltaMs).coerceIn(minStart, max(minStart, maxStart))
                            onBlocksChanged?.invoke()
                            invalidate()
                        }
                    }
                    DragMode.RESIZE_END -> {
                        if (dragBlockIdx in blocks.indices) {
                            val b = blocks[dragBlockIdx]
                            val rawDeltaMs = ((dx / pxPerSec) * 1000f).toInt()
                            if (ripplePushFollowing && origSnapshot.size == blocks.size) {
                                val minDelta = (b.startMs + 300) - origEndMs
                                val lastOrigEnd = origSnapshot.last().second
                                val maxDelta = max(minDelta, durationMs - lastOrigEnd)
                                val deltaMs = rawDeltaMs.coerceIn(minDelta, maxDelta)
                                b.endMs = origEndMs + deltaMs
                                for (j in (dragBlockIdx + 1) until blocks.size) {
                                    blocks[j].startMs = origSnapshot[j].first + deltaMs
                                    blocks[j].endMs = origSnapshot[j].second + deltaMs
                                }
                            } else {
                                val minEnd = b.startMs + 300
                                val maxEnd = if (dragBlockIdx < blocks.lastIndex) blocks[dragBlockIdx + 1].startMs else durationMs
                                b.endMs = (origEndMs + rawDeltaMs).coerceIn(minEnd, max(minEnd, maxEnd))
                            }
                            onBlocksChanged?.invoke()
                            invalidate()
                        }
                    }
                    DragMode.MOVE_BLOCK -> {
                        if (dragBlockIdx in blocks.indices && movedBeyondTap) {
                            val b = blocks[dragBlockIdx]
                            val len = origEndMs - origStartMs
                            val rawDeltaMs = ((dx / pxPerSec) * 1000f).toInt()
                            val minStart = if (dragBlockIdx > 0) blocks[dragBlockIdx - 1].endMs else 0
                            if (ripplePushFollowing && origSnapshot.size == blocks.size) {
                                val minDelta = minStart - origStartMs
                                val lastOrigEnd = origSnapshot.last().second
                                val maxDelta = max(minDelta, durationMs - lastOrigEnd)
                                val deltaMs = rawDeltaMs.coerceIn(minDelta, maxDelta)
                                for (j in dragBlockIdx until blocks.size) {
                                    blocks[j].startMs = origSnapshot[j].first + deltaMs
                                    blocks[j].endMs = origSnapshot[j].second + deltaMs
                                }
                            } else {
                                val maxEnd = if (dragBlockIdx < blocks.lastIndex) blocks[dragBlockIdx + 1].startMs else durationMs
                                val maxStart = max(minStart, maxEnd - len)
                                val newStart = (origStartMs + rawDeltaMs).coerceIn(minStart, maxStart)
                                b.startMs = newStart
                                b.endMs = newStart + len
                            }
                            onBlocksChanged?.invoke()
                            invalidate()
                        }
                    }
                    DragMode.NONE, DragMode.PINCH_ZOOM -> Unit
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragMode == DragMode.SCRUB_RULER) {
                    onSeekRequested?.invoke(playheadMs)
                } else if (dragMode != DragMode.PINCH_ZOOM && !movedBeyondTap && dragBlockIdx in blocks.indices) {
                    val now = System.currentTimeMillis()
                    val isDoubleTap = (lastTapIdx == dragBlockIdx && now - lastTapMs < 420L)
                    if (wasAlreadySelectedOnDown || isDoubleTap) {
                        onBlockEditRequested?.invoke(dragBlockIdx)
                    }
                    lastTapMs = now
                    lastTapIdx = dragBlockIdx
                }
                dragMode = DragMode.NONE
                dragBlockIdx = -1
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun findHitBlock(x: Float): Int {
        if (selectedIndex in blocks.indices) {
            val b = blocks[selectedIndex]
            val l = msToPx(b.startMs) - scrollPx - handleHitPx * 0.55f
            val r = msToPx(b.endMs) - scrollPx + handleHitPx * 0.55f
            if (x in l..r) return selectedIndex
        }
        for (i in blocks.indices) {
            val b = blocks[i]
            val l = msToPx(b.startMs) - scrollPx - handleHitPx * 0.4f
            val r = msToPx(b.endMs) - scrollPx + handleHitPx * 0.4f
            if (x in l..r) return i
        }
        return -1
    }
}
