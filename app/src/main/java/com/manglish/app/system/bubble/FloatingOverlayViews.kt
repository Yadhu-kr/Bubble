package com.manglish.app.system.bubble

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import com.manglish.app.data.preferences.BubbleDockEdge
import kotlin.math.PI
import kotlin.math.sin

enum class HandleVisualState {
    IDLE,
    LOADING,
    SUCCESS,
    ERROR
}

/**
 * Reusable geometry helper for Bubble's interlocking twin-droplet brand mark.
 */
private fun buildDropletPath(
    outPath: Path,
    rect: RectF,
    rTL: Float,
    rTR: Float,
    rBR: Float,
    rBL: Float
) {
    outPath.reset()
    val radii = floatArrayOf(rTL, rTL, rTR, rTR, rBR, rBR, rBL, rBL)
    outPath.addRoundRect(rect, radii, Path.Direction.CW)
}

/**
 * Animated twin-droplet Bubble logo mark rendered in the bottom sheet header.
 * Performs a signature interlocking bloom when the sheet opens and pulses subtly while translating.
 */
class BubbleLogoMarkView(context: Context) : View(context) {

    private var primaryColor: Int = Color.parseColor("#EFE7DC")
    private var amberColor: Int = Color.parseColor("#D9A760")
    private var lensColor: Int = Color.parseColor("#2B1E1A")

    private var spread: Float = 0f // 0f = locked interlocking Venn, 1f = parted open
    private var openAnimator: ValueAnimator? = null
    private var pulseAnimator: ValueAnimator? = null
    private var settleAnimator: ValueAnimator? = null

    private val primaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val amberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val lensPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val leftPath = Path()
    private val rightPath = Path()
    private val rect = RectF()

    fun applyPalette(primary: Int, amber: Int, lens: Int) {
        primaryColor = primary
        amberColor = amber
        lensColor = lens
        invalidate()
    }

    fun playOpenAnimation() {
        openAnimator?.cancel()
        pulseAnimator?.cancel()
        settleAnimator?.cancel()
        animate().cancel()
        spread = 1f
        scaleX = 0.72f
        scaleY = 0.72f
        rotation = -10f
        alpha = 0f

        animate()
            .scaleX(1f)
            .scaleY(1f)
            .rotation(0f)
            .alpha(1f)
            .setDuration(340L)
            .setInterpolator(PathInterpolator(0.16f, 1f, 0.3f, 1f))
            .start()

        openAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 380L
            interpolator = PathInterpolator(0.16f, 1f, 0.3f, 1f)
            addUpdateListener { anim ->
                spread = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun playCloseAnimation() {
        openAnimator?.cancel()
        pulseAnimator?.cancel()
        settleAnimator?.cancel()
        animate().cancel()
        animate()
            .scaleX(0.8f)
            .scaleY(0.8f)
            .rotation(8f)
            .alpha(0.3f)
            .setDuration(170L)
            .setInterpolator(PathInterpolator(0.4f, 0f, 1f, 1f))
            .start()
        openAnimator = ValueAnimator.ofFloat(spread, 0.55f).apply {
            duration = 170L
            addUpdateListener { anim ->
                spread = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun setLoading(loading: Boolean) {
        if (loading) {
            if (pulseAnimator?.isRunning == true) return
            settleAnimator?.cancel()
            settleAnimator = null
            pulseAnimator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
                duration = 950L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    val phase = anim.animatedValue as Float
                    spread = ((sin(phase.toDouble()).toFloat() + 1f) * 0.5f) * 0.28f
                    invalidate()
                }
                start()
            }
        } else {
            pulseAnimator?.cancel()
            pulseAnimator = null
            settleAnimator?.cancel()
            if (spread > 0.005f) {
                settleAnimator = ValueAnimator.ofFloat(spread, 0f).apply {
                    duration = 180L
                    interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
                    addUpdateListener { anim ->
                        spread = anim.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animate().cancel()
        openAnimator?.cancel()
        pulseAnimator?.cancel()
        settleAnimator?.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val side = minOf(w, h)
        val ox = (w - side) / 2f
        val oy = (h - side) / 2f
        val u = side / 72f // design unit in 72x72 normalized space

        val offset = spread * 5.5f * u
        val dSize = 36f * u
        val rLarge = 18f * u
        val rTail = 5f * u

        // Right-lower amber droplet
        rect.set(
            ox + 28f * u + offset,
            oy + 23f * u + offset * 0.5f,
            ox + 28f * u + dSize + offset,
            oy + 23f * u + dSize + offset * 0.5f
        )
        buildDropletPath(rightPath, rect, rLarge, rLarge, rTail, rLarge)
        amberPaint.color = amberColor
        canvas.drawPath(rightPath, amberPaint)

        // Left-upper primary droplet
        rect.set(
            ox + 8f * u - offset,
            oy + 13f * u - offset * 0.5f,
            ox + 8f * u + dSize - offset,
            oy + 13f * u + dSize - offset * 0.5f
        )
        buildDropletPath(leftPath, rect, rLarge, rLarge, rLarge, rTail)
        primaryPaint.color = primaryColor
        canvas.drawPath(leftPath, primaryPaint)

        // Crisp Venn intersection lens
        canvas.save()
        canvas.clipPath(leftPath)
        canvas.clipPath(rightPath)
        lensPaint.color = lensColor
        canvas.drawRect(0f, 0f, w, h, lensPaint)
        canvas.restore()
    }
}

/**
 * Sleek edge-hugged floating Bubble handle matching the new interlocking twin-droplet emblem.
 * Docks flush to LEFT or RIGHT screen edges and morphs smoothly into a floating rounded pill while dragged.
 */
class DotMatrixHandleView(context: Context) : View(context) {

    private var bgColor: Int = Color.parseColor("#F5140E0E")
    private var strokeColor: Int = Color.parseColor("#5C4B48")
    private var inkColor: Int = Color.parseColor("#EFE7DC")
    private var amberColor: Int = Color.parseColor("#D9A760")
    private var lensColor: Int = Color.parseColor("#2B1E1A")
    private var okColor: Int = Color.parseColor("#8AC492")
    private var errColor: Int = Color.parseColor("#D96B5E")

    private var dockEdge: BubbleDockEdge = BubbleDockEdge.RIGHT
    private var detached: Boolean = false
    private var visualState: HandleVisualState = HandleVisualState.IDLE
    private var phase: Float = 0f
    private var spinAnimator: ValueAnimator? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val primaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val amberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val lensPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val statusStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val shapePath = Path()
    private val leftPath = Path()
    private val rightPath = Path()
    private val rectF = RectF()
    private val dropletRect = RectF()

    private val density: Float = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    fun applyPalette(
        bg: Int,
        border: Int,
        ink: Int,
        amber: Int,
        lens: Int,
        ok: Int,
        err: Int
    ) {
        bgColor = bg
        strokeColor = border
        inkColor = ink
        amberColor = amber
        lensColor = lens
        okColor = ok
        errColor = err
        invalidate()
    }

    fun setDockEdge(edge: BubbleDockEdge, isDetached: Boolean) {
        if (dockEdge == edge && detached == isDetached) return
        dockEdge = edge
        detached = isDetached
        invalidate()
    }

    fun setDetached(isDetached: Boolean) {
        if (detached == isDetached) return
        detached = isDetached
        invalidate()
    }

    fun setVisualState(state: HandleVisualState) {
        if (visualState == state) return
        visualState = state
        if (state == HandleVisualState.LOADING) {
            startSpin()
        } else {
            stopSpin()
            phase = 0f
        }
        invalidate()
    }

    private fun startSpin() {
        spinAnimator?.cancel()
        spinAnimator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
            duration = 950L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                phase = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopSpin() {
        spinAnimator?.cancel()
        spinAnimator = null
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopSpin()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val sw = dp(1f)
        strokePaint.strokeWidth = sw
        val inset = sw / 2f
        val r = dp(15f)

        val radii = when {
            detached || dockEdge == BubbleDockEdge.FREE -> floatArrayOf(r, r, r, r, r, r, r, r)
            dockEdge == BubbleDockEdge.RIGHT -> floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
            else -> floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
        }

        val left = if (!detached && dockEdge == BubbleDockEdge.LEFT) -sw else inset
        val right = if (!detached && dockEdge == BubbleDockEdge.RIGHT) w + sw else w - inset
        rectF.set(left, inset, right, h - inset)

        shapePath.reset()
        shapePath.addRoundRect(rectF, radii, Path.Direction.CW)

        bgPaint.color = bgColor
        canvas.drawPath(shapePath, bgPaint)

        strokePaint.color = when (visualState) {
            HandleVisualState.SUCCESS -> okColor
            HandleVisualState.ERROR -> errColor
            HandleVisualState.LOADING -> amberColor
            HandleVisualState.IDLE -> strokeColor
        }
        canvas.drawPath(shapePath, strokePaint)

        when (visualState) {
            HandleVisualState.SUCCESS -> drawCheckMark(canvas, w, h)
            HandleVisualState.ERROR -> drawExclamationMark(canvas, w, h)
            HandleVisualState.IDLE, HandleVisualState.LOADING -> drawTwinBubbleMark(canvas, w, h)
        }
    }

    private fun drawTwinBubbleMark(canvas: Canvas, w: Float, h: Float) {
        val side = minOf(w, h) * 0.72f
        val shiftX = when {
            !detached && dockEdge == BubbleDockEdge.RIGHT -> dp(1.2f)
            !detached && dockEdge == BubbleDockEdge.LEFT -> -dp(1.2f)
            else -> 0f
        }
        val ox = (w - side) / 2f + shiftX
        val oy = (h - side) / 2f
        val u = side / 72f

        val pulseOffset = if (visualState == HandleVisualState.LOADING) {
            ((sin(phase.toDouble()).toFloat() + 1f) * 0.5f) * 3.8f * u
        } else {
            0f
        }

        val dSize = 36f * u
        val rLarge = 18f * u
        val rTail = 5f * u

        dropletRect.set(
            ox + 28f * u + pulseOffset,
            oy + 23f * u + pulseOffset * 0.45f,
            ox + 28f * u + dSize + pulseOffset,
            oy + 23f * u + dSize + pulseOffset * 0.45f
        )
        buildDropletPath(rightPath, dropletRect, rLarge, rLarge, rTail, rLarge)
        amberPaint.color = amberColor
        canvas.drawPath(rightPath, amberPaint)

        dropletRect.set(
            ox + 8f * u - pulseOffset,
            oy + 13f * u - pulseOffset * 0.45f,
            ox + 8f * u + dSize - pulseOffset,
            oy + 13f * u + dSize - pulseOffset * 0.45f
        )
        buildDropletPath(leftPath, dropletRect, rLarge, rLarge, rLarge, rTail)
        primaryPaint.color = inkColor
        canvas.drawPath(leftPath, primaryPaint)

        canvas.save()
        canvas.clipPath(leftPath)
        canvas.clipPath(rightPath)
        lensPaint.color = lensColor
        canvas.drawRect(0f, 0f, w, h, lensPaint)
        canvas.restore()
    }

    private fun drawCheckMark(canvas: Canvas, w: Float, h: Float) {
        statusStrokePaint.color = okColor
        statusStrokePaint.strokeWidth = dp(2.2f)
        val cx = w / 2f
        val cy = h / 2f
        val s = minOf(w, h) * 0.22f
        canvas.drawLine(cx - s, cy + s * 0.1f, cx - s * 0.2f, cy + s * 0.85f, statusStrokePaint)
        canvas.drawLine(cx - s * 0.2f, cy + s * 0.85f, cx + s * 1.05f, cy - s * 0.7f, statusStrokePaint)
    }

    private fun drawExclamationMark(canvas: Canvas, w: Float, h: Float) {
        statusStrokePaint.color = errColor
        statusStrokePaint.strokeWidth = dp(2.2f)
        val cx = w / 2f
        val cy = h / 2f
        val s = minOf(w, h) * 0.24f
        canvas.drawLine(cx, cy - s, cx, cy + s * 0.25f, statusStrokePaint)
        primaryPaint.color = errColor
        canvas.drawCircle(cx, cy + s * 0.9f, dp(1.6f), primaryPaint)
    }
}

/**
 * Sleek full-width Bottom Sheet Deck docked in the keyboard area (inspired by Grammarly's bottom panel),
 * styled cleanly in Bubble's Espresso/Parchment Matrix palette with generous rounded top corners,
 * subtle dot-matrix texture (no harsh boxy outline or heavy corner brackets), grab pill,
 * outside-touch dismiss, and Back key dismiss.
 */
class MatrixSheetContainer(context: Context) : LinearLayout(context) {

    var onDismissRequested: (() -> Unit)? = null

    private var bgColor: Int = Color.parseColor("#FF140E0E")
    private var dotColor: Int = Color.parseColor("#2A201F")
    private var topBorderColor: Int = Color.parseColor("#473836")
    private var pillColor: Int = Color.parseColor("#5C4E4A")

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val sheetPath = Path()
    private val topEdgePath = Path()
    private val rectF = RectF()
    private val pillRect = RectF()
    private var dotPoints: FloatArray = FloatArray(0)

    private val density: Float = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    init {
        setWillNotDraw(false)
        orientation = VERTICAL
    }

    fun applyPalette(bg: Int, dot: Int, topBorder: Int, pill: Int) {
        bgColor = bg
        dotColor = dot
        topBorderColor = topBorder
        pillColor = pill
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) {
            dotPoints = FloatArray(0)
            return
        }
        val wf = w.toFloat()
        val hf = h.toFloat()
        val topR = dp(24f)
        val radii = floatArrayOf(topR, topR, topR, topR, 0f, 0f, 0f, 0f)
        rectF.set(0f, 0f, wf, hf)
        sheetPath.reset()
        sheetPath.addRoundRect(rectF, radii, Path.Direction.CW)

        val sw = dp(1f)
        val inset = sw / 2f
        topEdgePath.reset()
        topEdgePath.moveTo(inset, topR)
        topEdgePath.arcTo(inset, inset, topR * 2f - inset, topR * 2f - inset, 180f, 90f, false)
        topEdgePath.lineTo(wf - topR, inset)
        topEdgePath.arcTo(wf - topR * 2f + inset, inset, wf - inset, topR * 2f - inset, 270f, 90f, false)

        val pillW = dp(38f)
        val pillH = dp(4f)
        val pillTop = dp(8f)
        pillRect.set((wf - pillW) / 2f, pillTop, (wf + pillW) / 2f, pillTop + pillH)

        // Precompute subtle micro-dot grid once on size change (single drawPoints call in onDraw)
        val step = dp(22f)
        val cols = ((wf - step) / step).toInt().coerceAtLeast(0)
        val rows = ((hf - step) / step).toInt().coerceAtLeast(0)
        val pts = FloatArray(cols * rows * 2)
        var idx = 0
        var y = step
        for (r in 0 until rows) {
            var x = step
            for (c in 0 until cols) {
                pts[idx++] = x
                pts[idx++] = y
                x += step
            }
            y += step
        }
        dotPoints = pts
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Smooth bottom sheet fill
        bgPaint.color = bgColor
        canvas.drawPath(sheetPath, bgPaint)

        // Subtle, airy micro-dot matrix texture clipped to sheet (single batched GPU drawPoints call)
        if (dotPoints.isNotEmpty()) {
            canvas.save()
            canvas.clipPath(sheetPath)
            dotPaint.color = dotColor
            dotPaint.strokeWidth = dp(1.8f)
            canvas.drawPoints(dotPoints, dotPaint)
            canvas.restore()
        }

        // Crisp subtle top-arch hairline border only (open at sides & bottom — zero boxy cage)
        borderPaint.color = topBorderColor
        borderPaint.strokeWidth = dp(1f)
        canvas.drawPath(topEdgePath, borderPaint)

        // Subtle centered grab handle pill at top
        val pillRadius = pillRect.height() / 2f
        pillPaint.color = pillColor
        canvas.drawRoundRect(pillRect, pillRadius, pillRadius, pillPaint)

        super.onDraw(canvas)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            onDismissRequested?.invoke()
            return true
        }
        return super.onTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            onDismissRequested?.invoke()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
