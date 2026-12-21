package com.cryptogrid.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Custom multi-window container holding up to 4 persistent BrowserPaneViews.
 * Switching layouts or maximizing a window never reparents or reloads WebViews,
 * keeping live trading WebSockets and logins intact.
 *
 * Supports smooth drag-to-resize dividers (including a center diagonal handle
 * in 2×2 grid mode) and double-tap on any divider to reset ratios to 50/50.
 */
class MultiWindowContainer @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ViewGroup(context, attrs, defStyleAttr) {

    enum class DragTarget {
        NONE,
        SPLIT_X,
        SPLIT_Y,
        TRIPLE_BOTTOM_X,
        GRID_CENTER
    }

    private val panes = ArrayList<BrowserPaneView>(4)

    var layoutMode: LayoutMode = LayoutMode.GRID_2X2
        set(value) {
            if (field != value) {
                field = value
                maximizedPaneIndex = null
                updatePaneVisibility()
                requestLayout()
                invalidate()
            }
        }

    var maximizedPaneIndex: Int? = null
        set(value) {
            field = value
            panes.forEachIndexed { idx, pane ->
                pane.setMaximizedState(value == idx)
            }
            updatePaneVisibility()
            requestLayout()
            invalidate()
        }

    var splitXRatio: Float = 0.5f
        set(value) {
            field = value.coerceIn(0.18f, 0.82f)
            requestLayout()
            invalidate()
        }

    var splitYRatio: Float = 0.5f
        set(value) {
            field = value.coerceIn(0.18f, 0.82f)
            requestLayout()
            invalidate()
        }

    var tripleBottomXRatio: Float = 0.5f
        set(value) {
            field = value.coerceIn(0.18f, 0.82f)
            requestLayout()
            invalidate()
        }

    var onRatiosChanged: ((splitX: Float, splitY: Float, tripleBottomX: Float) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val dividerThickness = (6f * density).roundToInt().coerceAtLeast(4)
    private val dividerTouchHalfWidth = 18f * density
    private val handlePillLength = 34f * density
    private val handlePillThickness = 3.5f * density
    private val centerHandleRadius = 11f * density

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.divider_bg)
        style = Paint.Style.FILL
    }
    private val handleIdlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.divider_handle)
        style = Paint.Style.FILL
    }
    private val handleActivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.accent_green)
        style = Paint.Style.FILL
    }
    private val centerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.bg_primary)
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }

    private var activeDrag: DragTarget = DragTarget.NONE
    private var lastTapTime: Long = 0L
    private var lastTapTarget: DragTarget = DragTarget.NONE

    private val pillRect = RectF()

    init {
        setWillNotDraw(false)
    }

    fun setPanes(newPanes: List<BrowserPaneView>) {
        removeAllViews()
        panes.clear()
        panes.addAll(newPanes)
        for (pane in panes) {
            addView(pane)
        }
        updatePaneVisibility()
        requestLayout()
        invalidate()
    }

    fun resetRatios() {
        splitXRatio = 0.5f
        splitYRatio = 0.5f
        tripleBottomXRatio = 0.5f
        onRatiosChanged?.invoke(splitXRatio, splitYRatio, tripleBottomXRatio)
    }

    private fun updatePaneVisibility() {
        val maxIdx = maximizedPaneIndex
        panes.forEachIndexed { index, pane ->
            val shouldShow = if (maxIdx != null) {
                index == maxIdx
            } else {
                index < layoutMode.visibleCount
            }
            pane.visibility = if (shouldShow) View.VISIBLE else View.GONE
            if (shouldShow) {
                pane.ensureLoaded()
            }
        }
    }

    private fun computeSplitX(w: Int): Int {
        val usable = (w - dividerThickness).coerceAtLeast(1)
        return (usable * splitXRatio).roundToInt()
    }

    private fun computeSplitY(h: Int): Int {
        val usable = (h - dividerThickness).coerceAtLeast(1)
        return (usable * splitYRatio).roundToInt()
    }

    private fun computeTripleBottomX(w: Int): Int {
        val usable = (w - dividerThickness).coerceAtLeast(1)
        return (usable * tripleBottomXRatio).roundToInt()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)

        if (panes.size < 4 || w <= 0 || h <= 0) return

        val maxIdx = maximizedPaneIndex
        if (maxIdx != null) {
            panes[maxIdx].measureExact(w, h)
            return
        }

        val d = dividerThickness
        when (layoutMode) {
            LayoutMode.SINGLE -> {
                panes[0].measureExact(w, h)
            }

            LayoutMode.SPLIT_VERTICAL -> {
                val topH = computeSplitY(h)
                val botH = (h - d - topH).coerceAtLeast(0)
                panes[0].measureExact(w, topH)
                panes[1].measureExact(w, botH)
            }

            LayoutMode.SPLIT_HORIZONTAL -> {
                val leftW = computeSplitX(w)
                val rightW = (w - d - leftW).coerceAtLeast(0)
                panes[0].measureExact(leftW, h)
                panes[1].measureExact(rightW, h)
            }

            LayoutMode.TRIPLE_TOP_MAIN -> {
                val topH = computeSplitY(h)
                val botH = (h - d - topH).coerceAtLeast(0)
                val botLeftW = computeTripleBottomX(w)
                val botRightW = (w - d - botLeftW).coerceAtLeast(0)
                panes[0].measureExact(w, topH)
                panes[1].measureExact(botLeftW, botH)
                panes[2].measureExact(botRightW, botH)
            }

            LayoutMode.GRID_2X2 -> {
                val leftW = computeSplitX(w)
                val rightW = (w - d - leftW).coerceAtLeast(0)
                val topH = computeSplitY(h)
                val botH = (h - d - topH).coerceAtLeast(0)
                panes[0].measureExact(leftW, topH)
                panes[1].measureExact(rightW, topH)
                panes[2].measureExact(leftW, botH)
                panes[3].measureExact(rightW, botH)
            }
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        if (panes.size < 4 || w <= 0 || h <= 0) return

        val maxIdx = maximizedPaneIndex
        if (maxIdx != null) {
            panes[maxIdx].layout(0, 0, w, h)
            return
        }

        val d = dividerThickness
        when (layoutMode) {
            LayoutMode.SINGLE -> {
                panes[0].layout(0, 0, w, h)
            }

            LayoutMode.SPLIT_VERTICAL -> {
                val topH = computeSplitY(h)
                panes[0].layout(0, 0, w, topH)
                panes[1].layout(0, topH + d, w, h)
            }

            LayoutMode.SPLIT_HORIZONTAL -> {
                val leftW = computeSplitX(w)
                panes[0].layout(0, 0, leftW, h)
                panes[1].layout(leftW + d, 0, w, h)
            }

            LayoutMode.TRIPLE_TOP_MAIN -> {
                val topH = computeSplitY(h)
                val botLeftW = computeTripleBottomX(w)
                panes[0].layout(0, 0, w, topH)
                panes[1].layout(0, topH + d, botLeftW, h)
                panes[2].layout(botLeftW + d, topH + d, w, h)
            }

            LayoutMode.GRID_2X2 -> {
                val leftW = computeSplitX(w)
                val topH = computeSplitY(h)
                panes[0].layout(0, 0, leftW, topH)
                panes[1].layout(leftW + d, 0, w, topH)
                panes[2].layout(0, topH + d, leftW, h)
                panes[3].layout(leftW + d, topH + d, w, h)
            }
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (maximizedPaneIndex != null || layoutMode == LayoutMode.SINGLE) return

        val w = width.toFloat()
        val h = height.toFloat()
        val d = dividerThickness.toFloat()

        when (layoutMode) {
            LayoutMode.SPLIT_VERTICAL -> {
                val y = computeSplitY(height).toFloat()
                canvas.drawRect(0f, y, w, y + d, linePaint)
                drawHorizontalPill(canvas, w * 0.5f, y + d * 0.5f, activeDrag == DragTarget.SPLIT_Y)
            }

            LayoutMode.SPLIT_HORIZONTAL -> {
                val x = computeSplitX(width).toFloat()
                canvas.drawRect(x, 0f, x + d, h, linePaint)
                drawVerticalPill(canvas, x + d * 0.5f, h * 0.5f, activeDrag == DragTarget.SPLIT_X)
            }

            LayoutMode.TRIPLE_TOP_MAIN -> {
                val y = computeSplitY(height).toFloat()
                val bx = computeTripleBottomX(width).toFloat()
                canvas.drawRect(0f, y, w, y + d, linePaint)
                canvas.drawRect(bx, y + d, bx + d, h, linePaint)
                drawHorizontalPill(canvas, w * 0.5f, y + d * 0.5f, activeDrag == DragTarget.SPLIT_Y)
                drawVerticalPill(
                    canvas,
                    bx + d * 0.5f,
                    (y + d + h) * 0.5f,
                    activeDrag == DragTarget.TRIPLE_BOTTOM_X
                )
            }

            LayoutMode.GRID_2X2 -> {
                val x = computeSplitX(width).toFloat()
                val y = computeSplitY(height).toFloat()
                canvas.drawRect(x, 0f, x + d, h, linePaint)
                canvas.drawRect(0f, y, w, y + d, linePaint)
                val cx = x + d * 0.5f
                val cy = y + d * 0.5f
                drawVerticalPill(canvas, cx, y * 0.5f, activeDrag == DragTarget.SPLIT_X || activeDrag == DragTarget.GRID_CENTER)
                drawVerticalPill(canvas, cx, (y + d + h) * 0.5f, activeDrag == DragTarget.SPLIT_X || activeDrag == DragTarget.GRID_CENTER)
                drawHorizontalPill(canvas, x * 0.5f, cy, activeDrag == DragTarget.SPLIT_Y || activeDrag == DragTarget.GRID_CENTER)
                drawHorizontalPill(canvas, (x + d + w) * 0.5f, cy, activeDrag == DragTarget.SPLIT_Y || activeDrag == DragTarget.GRID_CENTER)

                val centerPaint = if (activeDrag == DragTarget.GRID_CENTER) handleActivePaint else handleIdlePaint
                canvas.drawCircle(cx, cy, centerHandleRadius * 0.72f, centerPaint)
                canvas.drawCircle(cx, cy, centerHandleRadius * 0.72f, centerRingPaint)
            }

            LayoutMode.SINGLE -> Unit
        }
    }

    private fun drawHorizontalPill(canvas: Canvas, cx: Float, cy: Float, active: Boolean) {
        val hw = handlePillLength * 0.5f
        val hh = handlePillThickness * 0.5f
        pillRect.set(cx - hw, cy - hh, cx + hw, cy + hh)
        canvas.drawRoundRect(pillRect, hh, hh, if (active) handleActivePaint else handleIdlePaint)
    }

    private fun drawVerticalPill(canvas: Canvas, cx: Float, cy: Float, active: Boolean) {
        val hw = handlePillThickness * 0.5f
        val hh = handlePillLength * 0.5f
        pillRect.set(cx - hw, cy - hh, cx + hw, cy + hh)
        canvas.drawRoundRect(pillRect, hw, hw, if (active) handleActivePaint else handleIdlePaint)
    }

    private fun hitTestDivider(x: Float, y: Float): DragTarget {
        if (maximizedPaneIndex != null || layoutMode == LayoutMode.SINGLE) return DragTarget.NONE

        val d = dividerThickness.toFloat()
        val tol = dividerTouchHalfWidth

        return when (layoutMode) {
            LayoutMode.SPLIT_VERTICAL -> {
                val divY = computeSplitY(height) + d * 0.5f
                if (abs(y - divY) <= tol) DragTarget.SPLIT_Y else DragTarget.NONE
            }

            LayoutMode.SPLIT_HORIZONTAL -> {
                val divX = computeSplitX(width) + d * 0.5f
                if (abs(x - divX) <= tol) DragTarget.SPLIT_X else DragTarget.NONE
            }

            LayoutMode.TRIPLE_TOP_MAIN -> {
                val divY = computeSplitY(height) + d * 0.5f
                val botDivX = computeTripleBottomX(width) + d * 0.5f
                when {
                    abs(y - divY) <= tol -> DragTarget.SPLIT_Y
                    y > divY && abs(x - botDivX) <= tol -> DragTarget.TRIPLE_BOTTOM_X
                    else -> DragTarget.NONE
                }
            }

            LayoutMode.GRID_2X2 -> {
                val divX = computeSplitX(width) + d * 0.5f
                val divY = computeSplitY(height) + d * 0.5f
                val nearX = abs(x - divX) <= tol
                val nearY = abs(y - divY) <= tol
                when {
                    nearX && nearY -> DragTarget.GRID_CENTER
                    nearX -> DragTarget.SPLIT_X
                    nearY -> DragTarget.SPLIT_Y
                    else -> DragTarget.NONE
                }
            }

            LayoutMode.SINGLE -> DragTarget.NONE
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val hit = hitTestDivider(ev.x, ev.y)
            if (hit != DragTarget.NONE) {
                activeDrag = hit
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = hitTestDivider(ev.x, ev.y)
                if (hit == DragTarget.NONE) return false
                activeDrag = hit
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (activeDrag == DragTarget.NONE) return false
                val usableW = (width - dividerThickness).coerceAtLeast(1).toFloat()
                val usableH = (height - dividerThickness).coerceAtLeast(1).toFloat()
                val newX = (ev.x / usableW).coerceIn(0.18f, 0.82f)
                val newY = (ev.y / usableH).coerceIn(0.18f, 0.82f)

                when (activeDrag) {
                    DragTarget.SPLIT_X -> splitXRatio = newX
                    DragTarget.SPLIT_Y -> splitYRatio = newY
                    DragTarget.TRIPLE_BOTTOM_X -> tripleBottomXRatio = newX
                    DragTarget.GRID_CENTER -> {
                        splitXRatio = newX
                        splitYRatio = newY
                    }
                    DragTarget.NONE -> Unit
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (activeDrag != DragTarget.NONE) {
                    val now = System.currentTimeMillis()
                    if (ev.actionMasked == MotionEvent.ACTION_UP) {
                        if (lastTapTarget == activeDrag && (now - lastTapTime) < 320L) {
                            when (activeDrag) {
                                DragTarget.SPLIT_X -> splitXRatio = 0.5f
                                DragTarget.SPLIT_Y -> splitYRatio = 0.5f
                                DragTarget.TRIPLE_BOTTOM_X -> tripleBottomXRatio = 0.5f
                                DragTarget.GRID_CENTER -> {
                                    splitXRatio = 0.5f
                                    splitYRatio = 0.5f
                                }
                                DragTarget.NONE -> Unit
                            }
                            lastTapTarget = DragTarget.NONE
                        } else {
                            lastTapTarget = activeDrag
                            lastTapTime = now
                        }
                    }
                    activeDrag = DragTarget.NONE
                    onRatiosChanged?.invoke(splitXRatio, splitYRatio, tripleBottomXRatio)
                    invalidate()
                }
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun View.measureExact(widthPx: Int, heightPx: Int) {
        measure(
            MeasureSpec.makeMeasureSpec(widthPx.coerceAtLeast(0), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(heightPx.coerceAtLeast(0), MeasureSpec.EXACTLY)
        )
    }
}
