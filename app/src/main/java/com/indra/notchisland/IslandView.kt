package com.indra.notchisland

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

enum class IslandAction {
    TogglePlayback,
    PrevTrack,
    NextTrack,
    TurnTorchOff,
    ToggleStopwatch,
    ResetStopwatch,
    Collapse
}

/**
 * The island itself.
 *
 * Shape: when [flushTop] is true the outline is welded to the top edge — square
 * top corners, rounded bottom corners — so it reads as a wide notch rather than
 * a floating capsule. When false it is the classic capsule.
 */
class IslandView(context: Context) : View(context) {

    companion object {
        const val THEME_DARK = 0
        const val THEME_LIGHT = 1
        const val THEME_GLASS = 2
    }

    interface Callback {
        fun onLayoutSizeChanged()
        fun onCycle(delta: Int)
        fun onAction(action: IslandAction)
    }

    var callback: Callback? = null

    var items: List<IslandItem> = emptyList()
        set(value) {
            field = value
            if (index >= value.size) index = 0
            invalidate()
        }

    var index: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    var collapsedWidth = 0
    var collapsedHeight = 0
    var expandedWidth = 0
    var expandedHeight = 0

    /** Welded to the top edge instead of a floating capsule. */
    var flushTop = true

    /** Bottom corner radius in pixels, used when [flushTop]. */
    var bottomRadius = 0f

    /** Half the physical camera cutout width in pixels. Content is kept clear of it. */
    var cameraHalfWidth = 0f

    /** 0 dark, 1 light, 2 glass. */
    var themeMode = THEME_DARK

    /** 0..1, how long the outline hugs the top edge before dipping. */
    var curve = 0.2f

    private var glassShader: android.graphics.Shader? = null
    private var glassHeight = -1f

    private var fgColor = Color.WHITE
    private var subColor = 0xFF9A9AA0.toInt()

    fun applyTheme(mode: Int) {
        themeMode = mode
        when (mode) {
            THEME_LIGHT -> {
                bgPaint.color = 0xFFF5F5F8.toInt()
                fgColor = 0xFF0E0E12.toInt()
                subColor = 0xFF5B5B66.toInt()
                ringPaint.color = 0x18000000
                chipBgPaint.color = 0x14000000
                artBgPaint.color = 0xFFE3E3EA.toInt()
                btnBgPaint.color = 0xFF0E0E12.toInt()
                btnFgPaint.color = Color.WHITE
            }
            THEME_GLASS -> {
                bgPaint.color = 0xCC14141A.toInt()
                fgColor = Color.WHITE
                subColor = 0xFFC6C6CF.toInt()
                ringPaint.color = 0x45FFFFFF
                chipBgPaint.color = 0x26FFFFFF
                artBgPaint.color = 0x30FFFFFF
                btnBgPaint.color = Color.WHITE
                btnFgPaint.color = 0xFF0E0E12.toInt()
            }
            else -> {
                bgPaint.color = Color.BLACK
                fgColor = Color.WHITE
                subColor = 0xFF9A9AA0.toInt()
                ringPaint.color = 0x1FFFFFFF
                chipBgPaint.color = 0x1FFFFFFF
                artBgPaint.color = 0xFF232327.toInt()
                btnBgPaint.color = Color.WHITE
                btnFgPaint.color = Color.BLACK
            }
        }
        titlePaint.color = fgColor
        rowTitlePaint.color = fgColor
        pillPaint.color = fgColor
        chipPaint.color = fgColor
        bigPercentPaint.color = fgColor
        subPaint.color = subColor
        rowSubPaint.color = subColor
        invalidate()
    }

    var fraction = 0f
        private set

    var expanded = false
        private set

    private var animator: ValueAnimator? = null
    private var phase = 0f

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = 0x1FFFFFFF
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(15f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val rowTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(13.5f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val rowSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9A9AA0.toInt()
        textSize = dp(11.5f)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9A9AA0.toInt()
        textSize = dp(12.5f)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(13f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val bigPercentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(22f)
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(11.5f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val liquidPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val artPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val artBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF232327.toInt() }
    private val chipBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1FFFFFFF }
    private val btnBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val btnFgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }

    private val clipPath = Path()
    private val wavePath = Path()
    private val glyphPath = Path()
    private val shapePath = Path()
    private val tmp = RectF()

    private val controlRect = RectF()
    private val secondaryRect = RectF()
    private val prevRect = RectF()
    private val nextRect = RectF()
    private val rowRects = ArrayList<RectF>()
    private val rowKinds = ArrayList<IslandKind>()

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L

    init {
        setWillNotDraw(false)
        isClickable = true
    }

    // ---------------------------------------------------------------- expand

    fun expand(animate: Boolean = true) = animateTo(1f, animate)

    fun collapse(animate: Boolean = true) = animateTo(0f, animate)

    fun collapseNow() {
        animator?.cancel()
        animator = null
        fraction = 0f
        expanded = false
        callback?.onLayoutSizeChanged()
        invalidate()
    }

    private fun animateTo(target: Float, animate: Boolean) {
        animator?.cancel()
        expanded = target > 0.5f
        if (!animate) {
            fraction = target
            callback?.onLayoutSizeChanged()
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(fraction, target).apply {
            duration = 260L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                fraction = it.animatedValue as Float
                callback?.onLayoutSizeChanged()
                invalidate()
            }
            start()
        }
    }

    // ----------------------------------------------------------------- touch

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downTime = System.currentTimeMillis()
                return true
            }

            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY
                val quick = System.currentTimeMillis() - downTime < 600L
                val horizontal = abs(dx) > abs(dy) * 1.4f

                if (abs(dx) > dp(28f) && horizontal) {
                    if (!expanded) callback?.onCycle(if (dx < 0f) 1 else -1)
                } else if (expanded && dy > dp(26f) && abs(dy) > abs(dx)) {
                    collapse(true)
                } else if (abs(dx) < dp(22f) && abs(dy) < dp(22f) && quick) {
                    handleTap(event.x, event.y)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> return true
        }
        return super.onTouchEvent(event)
    }

    private fun handleTap(x: Float, y: Float) {
        if (!expanded) {
            if (items.isNotEmpty()) expand(true)
            return
        }

        // stacked list: tap a row to run its action
        if (items.size > 1) {
            for (i in rowRects.indices) {
                if (rowRects[i].contains(x, y)) {
                    callback?.onAction(actionFor(rowKinds[i], items[i]))
                    return
                }
            }
            collapse(true)
            return
        }

        val item = items.getOrNull(index) ?: return
        if (prevRect.contains(x, y)) {
            callback?.onAction(IslandAction.PrevTrack)
            return
        }
        if (nextRect.contains(x, y)) {
            callback?.onAction(IslandAction.NextTrack)
            return
        }
        if (controlRect.contains(x, y)) {
            callback?.onAction(actionFor(item.kind, item))
            return
        }
        if (secondaryRect.contains(x, y)) {
            callback?.onAction(IslandAction.ResetStopwatch)
            return
        }
        collapse(true)
    }

    private fun actionFor(kind: IslandKind, item: IslandItem): IslandAction = when (kind) {
        IslandKind.MEDIA -> IslandAction.TogglePlayback
        IslandKind.TORCH -> IslandAction.TurnTorchOff
        IslandKind.STOPWATCH -> IslandAction.ToggleStopwatch
        IslandKind.CHARGING -> IslandAction.Collapse
        IslandKind.NOTIFICATION -> IslandAction.Collapse
    }

    // ------------------------------------------------------------------ draw

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val stacked = items.size > 1
        val capsuleRadius = collapsedHeight / 2f + (dp(26f) - collapsedHeight / 2f) * fraction
        val radius = if (flushTop) bottomRadius else capsuleRadius

        // One outline while collapsed; it dissolves as the separate slabs fade in.
        val shapeAlpha = if (stacked) (1f - fraction * 1.4f).coerceIn(0f, 1f) else 1f
        // glass gets a vertical gradient so it reads as a pane, not flat paint
        if (themeMode == THEME_GLASS) {
            if (glassShader == null || glassHeight != h) {
                glassShader = android.graphics.LinearGradient(
                    0f, 0f, 0f, h,
                    0xE03A3A46.toInt(), 0xC208080C.toInt(),
                    android.graphics.Shader.TileMode.CLAMP
                )
                glassHeight = h
            }
            bgPaint.shader = glassShader
        } else {
            bgPaint.shader = null
        }

        if (shapeAlpha > 0.01f) {
            buildShape(w, h, radius)
            val savedBg = bgPaint.alpha
            val savedRing = ringPaint.alpha
            bgPaint.alpha = (savedBg * shapeAlpha).toInt()
            ringPaint.alpha = (savedRing * shapeAlpha).toInt()
            canvas.drawPath(shapePath, bgPaint)
            if (!flushTop || themeMode != THEME_DARK) {
                canvas.drawPath(shapePath, ringPaint)
                if (themeMode == THEME_GLASS) {
                    val saved = ringPaint.strokeWidth
                    ringPaint.strokeWidth = dp(0.8f)
                    ringPaint.color = 0x66FFFFFF
                    canvas.drawPath(shapePath, ringPaint)
                    ringPaint.color = 0x45FFFFFF
                    ringPaint.strokeWidth = saved
                }
            }
            bgPaint.alpha = savedBg
            ringPaint.alpha = savedRing
        }

        val item = items.getOrNull(index)
        if (item == null) return

        if (fraction < 0.92f) {
            val layer = canvas.saveLayerAlpha(0f, 0f, w, h, ((1f - fraction) * 255f).toInt())
            drawCollapsed(canvas, item, w, h)
            canvas.restoreToCount(layer)
        }
        if (fraction > 0.08f) {
            val layer = canvas.saveLayerAlpha(0f, 0f, w, h, (fraction * 255f).toInt())
            if (stacked) {
                drawSlabs(canvas, w, h)
            } else {
                drawExpanded(canvas, item, w, h, radius)
            }
            canvas.restoreToCount(layer)
        }

        if (needsAnimation(item)) {
            phase += 0.10f
            if (phase > 1000f) phase = 0f
            postInvalidateOnAnimation()
        }
    }

    /**
     * Wide notch that melts into the frame: the outline leaves the top edge
     * horizontally, eases to the deepest point at the centre and comes back
     * up the same way. No corner anywhere.
     */
    private fun buildShape(w: Float, h: Float, radius: Float) {
        shapePath.reset()
        if (!flushTop) {
            shapePath.addRoundRect(RectF(0f, 0f, w, h), radius, radius, Path.Direction.CW)
            return
        }
        // A wide notch: flat against the top edge, straight sides, generous rounded
        // bottom corners. A 2.5dp taper on each side is just enough that the sides
        // ease into the frame instead of meeting it at a hard right angle.
        val r = radius.coerceIn(0f, minOf(h * 0.9f, w * 0.30f))
        val t = minOf(dp(2.5f), w * 0.02f)
        shapePath.moveTo(0f, 0f)
        shapePath.lineTo(w, 0f)
        shapePath.lineTo(w - t, h - r)
        shapePath.quadTo(w - t, h, w - t - r, h)
        shapePath.lineTo(t + r, h)
        shapePath.quadTo(t, h, t, h - r)
        shapePath.close()
    }

    private fun needsAnimation(item: IslandItem): Boolean {
        if (fraction > 0.02f && fraction < 0.98f) return false
        if (item.kind == IslandKind.CHARGING && fraction > 0.5f) return true
        if (item.kind == IslandKind.MEDIA && item.playing && fraction < 0.5f) return true
        return false
    }

    // ------------------------------------------------------- collapsed pill

    private fun drawCollapsed(c: Canvas, item: IslandItem, w: Float, h: Float) {
        val cy = h / 2f
        val pad = dp(12f)
        val gap = dp(10f)

        // The camera is dead centre. Everything lives in the two lanes beside it,
        // and the collapsed state is icon-only so nothing can be clipped.
        val leftEnd = w / 2f - cameraHalfWidth - gap
        val rightStart = w / 2f + cameraHalfWidth + gap
        val leftW = leftEnd - pad
        val rightW = (w - pad) - rightStart

        if (leftW >= dp(10f)) {
            val iconSize = minOf(h * 0.5f, dp(24f), leftW)
            when (item.kind) {
                IslandKind.MEDIA -> {
                    val artSize = minOf(h * 0.52f, leftW)
                    drawArt(
                        c, item.art,
                        RectF(leftEnd - artSize, cy - artSize / 2f, leftEnd, cy + artSize / 2f),
                        artSize / 2f
                    )
                }
                IslandKind.CHARGING -> drawBolt(c, leftEnd - iconSize / 2f, cy, iconSize)
                IslandKind.TORCH -> drawTorch(c, leftEnd - iconSize / 2f, cy, iconSize)
                IslandKind.STOPWATCH -> drawClock(c, leftEnd - iconSize / 2f, cy, iconSize)
                IslandKind.NOTIFICATION -> drawBell(c, leftEnd - iconSize / 2f, cy, iconSize)
            }
        }

        if (rightW >= dp(10f)) {
            when (item.kind) {
                IslandKind.MEDIA -> drawWaveform(c, rightStart, cy, item.playing)
                IslandKind.CHARGING -> {
                    val label = "${(item.progress.coerceIn(0f, 1f) * 100f).roundToInt()}%"
                    c.drawText(fit(label, pillPaint, rightW), rightStart, baseline(cy, pillPaint), pillPaint)
                }
                IslandKind.STOPWATCH ->
                    c.drawText(fit(item.title, pillPaint, rightW), rightStart, baseline(cy, pillPaint), pillPaint)
                else -> {
                }
            }
        }

        // stack hint
        if (items.size > 1) {
            val n = minOf(items.size, 3)
            val spacing = dp(7f)
            val startX = (w - (n - 1) * spacing) / 2f
            for (i in 0 until n) {
                glyphPaint.color = withAlpha(fgColor, if (i == index) 0xCC else 0x44)
                c.drawCircle(startX + i * spacing, h - dp(5f), dp(1.6f), glyphPaint)
            }
        }
    }

    private fun iconWithLabel(
        c: Canvas,
        w: Float,
        cy: Float,
        iconSize: Float,
        label: String,
        icon: (Canvas, Float, Float, Float) -> Unit
    ) {
        val gap = dp(7f)
        val tw = if (label.isEmpty()) 0f else pillPaint.measureText(label)
        val total = iconSize + if (label.isEmpty()) 0f else gap + tw
        var x = (w - total) / 2f
        icon(c, x + iconSize / 2f, cy, iconSize)
        x += iconSize
        if (label.isNotEmpty()) {
            x += gap
            c.drawText(label, x, baseline(cy, pillPaint), pillPaint)
        }
    }

    private fun drawWaveform(c: Canvas, x: Float, cy: Float, playing: Boolean) {
        val barW = dp(3f)
        val gap = dp(3.5f)
        accentPaint.color = fgColor
        for (i in 0 until 4) {
            val bx = x + i * (barW + gap)
            val amp = if (playing) {
                val s = sin(phase.toDouble() + i * 0.9).toFloat()
                0.35f + 0.65f * abs(s)
            } else {
                0.42f
            }
            val hh = dp(16f) * amp
            tmp.set(bx, cy - hh / 2f, bx + barW, cy + hh / 2f)
            c.drawRoundRect(tmp, barW / 2f, barW / 2f, accentPaint)
        }
    }

    // -------------------------------------------------------- expanded card

    private fun drawExpanded(c: Canvas, item: IslandItem, w: Float, h: Float, radius: Float) {
        if (item.kind == IslandKind.CHARGING) drawLiquid(c, w, h, radius, item.progress)

        controlRect.setEmpty()
        secondaryRect.setEmpty()
        prevRect.setEmpty()
        nextRect.setEmpty()

        val pad = dp(16f)
        val cy = h / 2f
        val iconSize = dp(46f)
        val iconRect = RectF(pad, cy - iconSize / 2f, pad + iconSize, cy + iconSize / 2f)
        drawKindIcon(c, item, iconRect)

        val textLeft = iconRect.right + dp(13f)
        val textRight: Float = when (item.kind) {
            IslandKind.MEDIA -> {
                val btn = dp(34f)
                val bgap = dp(6f)
                val next = RectF(w - pad - btn, cy - btn / 2f, w - pad, cy + btn / 2f)
                val play = RectF(next.left - bgap - btn, cy - btn / 2f, next.left - bgap, cy + btn / 2f)
                val prev = RectF(play.left - bgap - btn, cy - btn / 2f, play.left - bgap, cy + btn / 2f)
                drawSkip(c, prev, false)
                drawPlayPause(c, play, item.playing)
                drawSkip(c, next, true)
                controlRect.set(play)
                prevRect.set(prev)
                nextRect.set(next)
                prev.left
            }

            IslandKind.TORCH -> {
                val label = "Turn off"
                val tw = chipPaint.measureText(label)
                val cw = tw + dp(24f)
                val ch = dp(30f)
                val r = RectF(w - pad - cw, cy - ch / 2f, w - pad, cy + ch / 2f)
                c.drawRoundRect(r, ch / 2f, ch / 2f, chipBgPaint)
                c.drawText(label, r.centerX(), baseline(r.centerY(), chipPaint), chipPaint)
                controlRect.set(r)
                r.left
            }

            IslandKind.CHARGING -> {
                val label = "${(item.progress.coerceIn(0f, 1f) * 100f).roundToInt()}%"
                bigPercentPaint.color = item.accent
                c.drawText(label, w - pad, baseline(cy, bigPercentPaint), bigPercentPaint)
                w - pad - dp(56f)
            }

            IslandKind.STOPWATCH -> {
                val btn = dp(40f)
                val r = RectF(w - pad - btn, cy - btn / 2f, w - pad, cy + btn / 2f)
                drawPlayPause(c, r, item.playing)
                controlRect.set(r)
                val rr = dp(26f)
                val reset = RectF(r.left - dp(10f) - rr, cy - rr / 2f, r.left - dp(10f), cy + rr / 2f)
                trackPaint.color = withAlpha(fgColor, 0x22)
                c.drawRoundRect(reset, rr / 2f, rr / 2f, trackPaint)
                drawSquareStop(c, reset)
                secondaryRect.set(reset)
                reset.left
            }

            IslandKind.NOTIFICATION -> w - pad
        }

        val avail = (textRight - dp(10f)) - textLeft
        if (avail > dp(20f)) {
            val title = fit(item.title, titlePaint, avail)
            c.drawText(title, textLeft, baseline(cy - dp(7f), titlePaint), titlePaint)
            if (item.subtitle.isNotEmpty()) {
                val sub = fit(item.subtitle, subPaint, avail)
                c.drawText(sub, textLeft, baseline(cy + dp(11f), subPaint), subPaint)
            }
        }

        if (item.progress in 0f..1f) {
            val barY = h - dp(11f)
            val left = pad
            val right = w - pad
            tmp.set(left, barY - dp(1.5f), right, barY + dp(1.5f))
            trackPaint.color = withAlpha(fgColor, 0x22)
            c.drawRoundRect(tmp, dp(1.5f), dp(1.5f), trackPaint)
            tmp.right = left + (right - left) * item.progress
            accentPaint.color = if (item.kind == IslandKind.CHARGING) item.accent else fgColor
            c.drawRoundRect(tmp, dp(1.5f), dp(1.5f), accentPaint)
        }
    }

    // ------------------------------------------------------- stacked cards

    private fun drawSlabs(c: Canvas, w: Float, h: Float) {
        rowRects.clear()
        rowKinds.clear()
        val shown = minOf(items.size, 3)
        val gap = dp(6f)
        val slabH = (h - dp(8f) - gap * (shown - 1)) / shown
        var y = dp(4f)

        for (i in 0 until shown) {
            val item = items[i]
            val slab = RectF(dp(4f), y, w - dp(4f), y + slabH)
            c.drawRoundRect(slab, dp(18f), dp(18f), bgPaint)
            if (themeMode != THEME_DARK) c.drawRoundRect(slab, dp(18f), dp(18f), ringPaint)

            val cy = slab.centerY()
            val pad = dp(12f)
            val iconSize = dp(34f)
            val iconRect = RectF(
                slab.left + pad, cy - iconSize / 2f,
                slab.left + pad + iconSize, cy + iconSize / 2f
            )
            drawKindIcon(c, item, iconRect)

            val textLeft = iconRect.right + dp(11f)
            val label = actionLabel(item)
            val chipW = chipPaint.measureText(label) + dp(18f)
            val chipH = dp(25f)
            val chipRect = RectF(slab.right - pad - chipW, cy - chipH / 2f, slab.right - pad, cy + chipH / 2f)
            c.drawRoundRect(chipRect, chipH / 2f, chipH / 2f, chipBgPaint)
            c.drawText(label, chipRect.centerX(), baseline(chipRect.centerY(), chipPaint), chipPaint)

            val avail = (chipRect.left - dp(8f)) - textLeft
            if (avail > dp(20f)) {
                c.drawText(
                    fit(item.title, rowTitlePaint, avail),
                    textLeft, baseline(cy - dp(6f), rowTitlePaint), rowTitlePaint
                )
                if (item.subtitle.isNotEmpty()) {
                    c.drawText(
                        fit(item.subtitle, rowSubPaint, avail),
                        textLeft, baseline(cy + dp(9f), rowSubPaint), rowSubPaint
                    )
                }
            }

            if (item.progress in 0f..1f) {
                val barLeft = textLeft
                val barRight = chipRect.left - dp(8f)
                tmp.set(barLeft, cy + dp(15f), barRight, cy + dp(17f))
                trackPaint.color = withAlpha(fgColor, 0x22)
                c.drawRoundRect(tmp, dp(1f), dp(1f), trackPaint)
                tmp.right = barLeft + (barRight - barLeft) * item.progress
                accentPaint.color = if (item.kind == IslandKind.CHARGING) item.accent else fgColor
                c.drawRoundRect(tmp, dp(1f), dp(1f), accentPaint)
            }

            rowRects.add(RectF(slab.left, slab.top, slab.right, slab.bottom))
            rowKinds.add(item.kind)
            y += slabH + gap
        }
    }

    private fun actionLabel(item: IslandItem): String = when (item.kind) {
        IslandKind.MEDIA -> if (item.playing) "Pause" else "Play"
        IslandKind.TORCH -> "Off"
        IslandKind.STOPWATCH -> if (item.playing) "Pause" else "Start"
        IslandKind.CHARGING -> "Hide"
        IslandKind.NOTIFICATION -> "Hide"
    }

    private fun drawKindIcon(c: Canvas, item: IslandItem, rect: RectF) {
        when (item.kind) {
            IslandKind.MEDIA -> drawArt(c, item.art, rect, dp(11f))
            IslandKind.CHARGING -> drawIconBox(c, rect) { _, cx, cyy, s -> drawBolt(c, cx, cyy, s * 0.72f) }
            IslandKind.TORCH -> drawIconBox(c, rect) { _, cx, cyy, s -> drawTorch(c, cx, cyy, s * 0.68f) }
            IslandKind.STOPWATCH -> drawIconBox(c, rect) { _, cx, cyy, s -> drawClock(c, cx, cyy, s * 0.66f) }
            IslandKind.NOTIFICATION -> drawIconBox(c, rect) { _, cx, cyy, s -> drawBell(c, cx, cyy, s * 0.62f) }
        }
    }

    private fun drawLiquid(c: Canvas, w: Float, h: Float, radius: Float, progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f) return
        val top = h * (1f - p)
        wavePath.reset()
        wavePath.moveTo(0f, h)
        wavePath.lineTo(0f, top)
        val amp = dp(4f)
        val waveLen = w / 1.7f
        var x = 0f
        while (x <= w) {
            val y = top + amp * sin((x / waveLen * 2.0 * PI) + phase.toDouble()).toFloat()
            wavePath.lineTo(x, y)
            x += dp(3f)
        }
        wavePath.lineTo(w, h)
        wavePath.close()

        c.save()
        clipPath.reset()
        clipPath.addRoundRect(RectF(0f, 0f, w, h), radius, radius, Path.Direction.CW)
        c.clipPath(clipPath)
        liquidPaint.color = withAlpha(0xFFFFFF, 0x40)
        c.drawPath(wavePath, liquidPaint)
        liquidPaint.color = withAlpha(0xFFFFFF, 0x14)
        c.translate(0f, dp(10f))
        c.drawPath(wavePath, liquidPaint)
        c.restore()
    }

    private fun withAlpha(color: Int, alpha: Int): Int = (alpha shl 24) or (color and 0x00FFFFFF)

    // --------------------------------------------------------------- glyphs

    private fun drawArt(c: Canvas, bmp: Bitmap?, rect: RectF, radius: Float) {
        if (bmp != null) {
            c.save()
            clipPath.reset()
            clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
            c.clipPath(clipPath)
            c.drawBitmap(bmp, null, rect, artPaint)
            c.restore()
        } else {
            c.drawRoundRect(rect, radius, radius, artBgPaint)
            drawNote(c, rect.centerX(), rect.centerY(), rect.width() * 0.5f)
        }
    }

    private fun drawIconBox(c: Canvas, rect: RectF, icon: (Canvas, Float, Float, Float) -> Unit) {
        c.drawRoundRect(rect, dp(11f), dp(11f), artBgPaint)
        icon(c, rect.centerX(), rect.centerY(), rect.width())
    }

    private fun drawPlayPause(c: Canvas, r: RectF, playing: Boolean) {
        c.drawCircle(r.centerX(), r.centerY(), r.width() / 2f, btnBgPaint)
        val s = r.width() * 0.34f
        if (playing) {
            val bw = s * 0.34f
            tmp.set(r.centerX() - s * 0.5f, r.centerY() - s * 0.6f, r.centerX() - s * 0.5f + bw, r.centerY() + s * 0.6f)
            c.drawRoundRect(tmp, bw / 3f, bw / 3f, btnFgPaint)
            tmp.set(r.centerX() + s * 0.16f, r.centerY() - s * 0.6f, r.centerX() + s * 0.16f + bw, r.centerY() + s * 0.6f)
            c.drawRoundRect(tmp, bw / 3f, bw / 3f, btnFgPaint)
        } else {
            glyphPath.reset()
            glyphPath.moveTo(r.centerX() - s * 0.42f, r.centerY() - s * 0.62f)
            glyphPath.lineTo(r.centerX() + s * 0.62f, r.centerY())
            glyphPath.lineTo(r.centerX() - s * 0.42f, r.centerY() + s * 0.62f)
            glyphPath.close()
            c.drawPath(glyphPath, btnFgPaint)
        }
    }

    private fun drawSkip(c: Canvas, r: RectF, forward: Boolean) {
        val s = r.width() * 0.26f
        glyphPaint.color = withAlpha(fgColor, 0xCC)
        val cx = r.centerX()
        val cy = r.centerY()
        glyphPath.reset()
        if (forward) {
            glyphPath.moveTo(cx - s * 0.5f, cy - s * 0.9f)
            glyphPath.lineTo(cx + s * 0.5f, cy)
            glyphPath.lineTo(cx - s * 0.5f, cy + s * 0.9f)
            glyphPath.close()
            c.drawPath(glyphPath, glyphPaint)
            tmp.set(cx + s * 0.55f, cy - s * 0.9f, cx + s * 0.85f, cy + s * 0.9f)
        } else {
            glyphPath.moveTo(cx + s * 0.5f, cy - s * 0.9f)
            glyphPath.lineTo(cx - s * 0.5f, cy)
            glyphPath.lineTo(cx + s * 0.5f, cy + s * 0.9f)
            glyphPath.close()
            c.drawPath(glyphPath, glyphPaint)
            tmp.set(cx - s * 0.85f, cy - s * 0.9f, cx - s * 0.55f, cy + s * 0.9f)
        }
        c.drawRoundRect(tmp, dp(1f), dp(1f), glyphPaint)
    }

    private fun drawSquareStop(c: Canvas, r: RectF) {
        val s = r.width() * 0.30f
        tmp.set(r.centerX() - s / 2f, r.centerY() - s / 2f, r.centerX() + s / 2f, r.centerY() + s / 2f)
        glyphPaint.color = fgColor
        c.drawRoundRect(tmp, dp(1.5f), dp(1.5f), glyphPaint)
    }

    private fun drawBolt(c: Canvas, cx: Float, cy: Float, size: Float) {
        val s = size * 0.62f
        glyphPath.reset()
        glyphPath.moveTo(cx + s * 0.14f, cy - s * 0.55f)
        glyphPath.lineTo(cx - s * 0.30f, cy + s * 0.06f)
        glyphPath.lineTo(cx - s * 0.02f, cy + s * 0.06f)
        glyphPath.lineTo(cx - s * 0.14f, cy + s * 0.55f)
        glyphPath.lineTo(cx + s * 0.30f, cy - s * 0.08f)
        glyphPath.lineTo(cx + s * 0.02f, cy - s * 0.08f)
        glyphPath.close()
        glyphPaint.color = 0xFFFFD60A.toInt()
        c.drawPath(glyphPath, glyphPaint)
    }

    private fun drawTorch(c: Canvas, cx: Float, cy: Float, size: Float) {
        val s = size * 0.62f
        glyphPaint.color = fgColor
        tmp.set(cx - s * 0.20f, cy - s * 0.30f, cx + s * 0.20f, cy + s * 0.34f)
        c.drawRoundRect(tmp, s * 0.08f, s * 0.08f, glyphPaint)
        glyphPath.reset()
        glyphPath.moveTo(cx - s * 0.24f, cy - s * 0.34f)
        glyphPath.lineTo(cx - s * 0.46f, cy - s * 0.52f)
        glyphPath.lineTo(cx - s * 0.46f, cy + s * 0.10f)
        glyphPath.lineTo(cx - s * 0.24f, cy - s * 0.06f)
        glyphPath.close()
        glyphPaint.color = withAlpha(fgColor, 0x88)
        c.drawPath(glyphPath, glyphPaint)
    }

    private fun drawClock(c: Canvas, cx: Float, cy: Float, size: Float) {
        val s = size * 0.62f
        glyphPaint.color = fgColor
        glyphPaint.style = Paint.Style.STROKE
        glyphPaint.strokeWidth = dp(2f)
        c.drawCircle(cx, cy + s * 0.06f, s * 0.42f, glyphPaint)
        glyphPaint.style = Paint.Style.FILL
        tmp.set(cx - s * 0.08f, cy - s * 0.52f, cx + s * 0.08f, cy - s * 0.38f)
        c.drawRoundRect(tmp, dp(1f), dp(1f), glyphPaint)
        glyphPaint.style = Paint.Style.STROKE
        glyphPaint.strokeWidth = dp(2f)
        c.drawLine(cx, cy + s * 0.06f, cx, cy - s * 0.20f, glyphPaint)
        c.drawLine(cx, cy + s * 0.06f, cx + s * 0.18f, cy + s * 0.16f, glyphPaint)
        glyphPaint.style = Paint.Style.FILL
    }

    private fun drawBell(c: Canvas, cx: Float, cy: Float, size: Float) {
        val s = size * 0.62f
        glyphPaint.color = fgColor
        glyphPath.reset()
        glyphPath.moveTo(cx - s * 0.34f, cy + s * 0.20f)
        glyphPath.lineTo(cx - s * 0.26f, cy + s * 0.10f)
        glyphPath.lineTo(cx - s * 0.26f, cy - s * 0.10f)
        glyphPath.quadTo(cx - s * 0.26f, cy - s * 0.44f, cx, cy - s * 0.44f)
        glyphPath.quadTo(cx + s * 0.26f, cy - s * 0.44f, cx + s * 0.26f, cy - s * 0.10f)
        glyphPath.lineTo(cx + s * 0.26f, cy + s * 0.10f)
        glyphPath.lineTo(cx + s * 0.34f, cy + s * 0.20f)
        glyphPath.close()
        c.drawPath(glyphPath, glyphPaint)
        c.drawCircle(cx, cy + s * 0.34f, s * 0.10f, glyphPaint)
    }

    private fun drawNote(c: Canvas, cx: Float, cy: Float, size: Float) {
        glyphPaint.color = withAlpha(fgColor, 0x66)
        val s = size * 0.5f
        c.drawCircle(cx - s * 0.18f, cy + s * 0.30f, s * 0.20f, glyphPaint)
        tmp.set(cx - s * 0.02f, cy - s * 0.45f, cx + s * 0.05f, cy + s * 0.30f)
        c.drawRect(tmp, glyphPaint)
        glyphPaint.strokeWidth = dp(2.5f)
        glyphPaint.style = Paint.Style.STROKE
        c.drawLine(cx + s * 0.02f, cy - s * 0.45f, cx + s * 0.42f, cy - s * 0.30f, glyphPaint)
        glyphPaint.style = Paint.Style.FILL
    }

    // --------------------------------------------------------------- helpers

    private fun baseline(cy: Float, paint: Paint): Float {
        val fm = paint.fontMetrics
        return cy - (fm.ascent + fm.descent) / 2f
    }

    private fun fit(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f) return ""
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
        return text.substring(0, end) + "…"
    }
}
