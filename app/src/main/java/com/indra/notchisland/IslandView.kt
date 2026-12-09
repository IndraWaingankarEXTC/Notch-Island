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

enum class IslandAction { TogglePlayback, TurnTorchOff, ToggleStopwatch, ResetStopwatch, Collapse }

/**
 * The capsule itself. The view is sized by the window (see IslandService), so it
 * always draws a rounded rect filling its own bounds: a capsule at fraction 0,
 * a squircle card at fraction 1.
 */
class IslandView(context: Context) : View(context) {

    interface Callback {
        /** The view grew/shrank; the window needs new layout params. */
        fun onLayoutSizeChanged()

        /** Swipe on the collapsed pill. delta is +1 (next) or -1 (previous). */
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
        textSize = dp(12.5f)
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
    private val tmp = RectF()

    private val controlRect = RectF()
    private val secondaryRect = RectF()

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
                if (abs(dx) > dp(28f) && abs(dx) > abs(dy) * 1.4f) {
                    if (!expanded) callback?.onCycle(if (dx < 0f) 1 else -1)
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
        val item = items.getOrNull(index) ?: return
        if (!expanded) {
            expand(true)
            return
        }
        if (controlRect.contains(x, y)) {
            callback?.onAction(
                when (item.kind) {
                    IslandKind.MEDIA -> IslandAction.TogglePlayback
                    IslandKind.TORCH -> IslandAction.TurnTorchOff
                    IslandKind.STOPWATCH -> IslandAction.ToggleStopwatch
                    IslandKind.CHARGING -> IslandAction.Collapse
                }
            )
            return
        }
        if (secondaryRect.contains(x, y)) {
            callback?.onAction(IslandAction.ResetStopwatch)
            return
        }
        collapse(true)
    }

    // ------------------------------------------------------------------ draw

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val baseRadius = collapsedHeight / 2f
        val radius = baseRadius + (dp(26f) - baseRadius) * fraction

        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, bgPaint)
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, ringPaint)

        val item = items.getOrNull(index)
        if (item == null) return

        if (fraction < 0.92f) {
            val layer = canvas.saveLayerAlpha(0f, 0f, w, h, ((1f - fraction) * 255f).toInt())
            drawCollapsed(canvas, item, w, h)
            canvas.restoreToCount(layer)
        }
        if (fraction > 0.08f) {
            val layer = canvas.saveLayerAlpha(0f, 0f, w, h, (fraction * 255f).toInt())
            drawExpanded(canvas, item, w, h, radius)
            canvas.restoreToCount(layer)
        }

        if (needsAnimation(item)) {
            phase += 0.10f
            if (phase > 1000f) phase = 0f
            postInvalidateOnAnimation()
        }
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
        when (item.kind) {
            IslandKind.MEDIA -> {
                val artSize = h * 0.58f
                val barsW = dp(22.5f)
                val gap = dp(10f)
                val total = artSize + gap + barsW
                var x = (w - total) / 2f
                drawArt(c, item.art, RectF(x, cy - artSize / 2f, x + artSize, cy + artSize / 2f), artSize / 2f)
                x += artSize + gap
                drawWaveform(c, x, cy, item.playing)
            }

            IslandKind.CHARGING -> {
                val label = "${(item.progress.coerceIn(0f, 1f) * 100f).roundToInt()}%"
                iconWithLabel(c, w, cy, h * 0.52f, label) { _, cx, cyy, size -> drawBolt(c, cx, cyy, size) }
            }

            IslandKind.TORCH -> {
                iconWithLabel(c, w, cy, h * 0.52f, "") { _, cx, cyy, size -> drawTorch(c, cx, cyy, size) }
            }

            IslandKind.STOPWATCH -> {
                val label = item.title
                val tw = pillPaint.measureText(label)
                c.drawText(label, (w - tw) / 2f, baseline(cy, pillPaint), pillPaint)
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
        accentPaint.color = Color.WHITE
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

        val pad = dp(16f)
        val cy = h / 2f
        val iconSize = dp(46f)
        val iconRect = RectF(pad, cy - iconSize / 2f, pad + iconSize, cy + iconSize / 2f)

        when (item.kind) {
            IslandKind.MEDIA -> drawArt(c, item.art, iconRect, dp(13f))
            IslandKind.CHARGING -> drawIconBox(c, iconRect) { _, cx, cyy, s -> drawBolt(c, cx, cyy, s * 0.72f) }
            IslandKind.TORCH -> drawIconBox(c, iconRect) { _, cx, cyy, s -> drawTorch(c, cx, cyy, s * 0.68f) }
            IslandKind.STOPWATCH -> drawIconBox(c, iconRect) { _, cx, cyy, s -> drawClock(c, cx, cyy, s * 0.66f) }
        }

        val textLeft = iconRect.right + dp(13f)
        val textRight: Float = when (item.kind) {
            IslandKind.MEDIA -> {
                val btn = dp(40f)
                val r = RectF(w - pad - btn, cy - btn / 2f, w - pad, cy + btn / 2f)
                drawPlayPause(c, r, item.playing)
                controlRect.set(r)
                r.left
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
                trackPaint.color = 0x33FFFFFF
                c.drawRoundRect(reset, rr / 2f, rr / 2f, trackPaint)
                drawSquareStop(c, reset)
                secondaryRect.set(reset)
                reset.left
            }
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

        if (item.kind == IslandKind.MEDIA && item.progress in 0f..1f) {
            val barY = h - dp(11f)
            val left = pad
            val right = w - pad
            tmp.set(left, barY - dp(1.5f), right, barY + dp(1.5f))
            trackPaint.color = 0x33FFFFFF
            c.drawRoundRect(tmp, dp(1.5f), dp(1.5f), trackPaint)
            tmp.right = left + (right - left) * item.progress
            accentPaint.color = Color.WHITE
            c.drawRoundRect(tmp, dp(1.5f), dp(1.5f), accentPaint)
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

    private fun withAlpha(color: Int, alpha: Int): Int =
        (alpha shl 24) or (color and 0x00FFFFFF)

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
        c.drawRoundRect(rect, dp(13f), dp(13f), artBgPaint)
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

    private fun drawSquareStop(c: Canvas, r: RectF) {
        val s = r.width() * 0.30f
        tmp.set(r.centerX() - s / 2f, r.centerY() - s / 2f, r.centerX() + s / 2f, r.centerY() + s / 2f)
        glyphPaint.color = Color.WHITE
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
        glyphPaint.color = Color.WHITE
        tmp.set(cx - s * 0.20f, cy - s * 0.30f, cx + s * 0.20f, cy + s * 0.34f)
        c.drawRoundRect(tmp, s * 0.08f, s * 0.08f, glyphPaint)
        glyphPath.reset()
        glyphPath.moveTo(cx - s * 0.24f, cy - s * 0.34f)
        glyphPath.lineTo(cx - s * 0.46f, cy - s * 0.52f)
        glyphPath.lineTo(cx - s * 0.46f, cy + s * 0.10f)
        glyphPath.lineTo(cx - s * 0.24f, cy - s * 0.06f)
        glyphPath.close()
        glyphPaint.color = withAlpha(0xFFFFFF, 0x88)
        c.drawPath(glyphPath, glyphPaint)
    }

    private fun drawClock(c: Canvas, cx: Float, cy: Float, size: Float) {
        val s = size * 0.62f
        glyphPaint.color = Color.WHITE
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

    private fun drawNote(c: Canvas, cx: Float, cy: Float, size: Float) {
        glyphPaint.color = withAlpha(0xFFFFFF, 0x66)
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
