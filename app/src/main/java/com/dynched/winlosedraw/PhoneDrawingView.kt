package com.dynched.winlosedraw

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import java.util.Locale

/**
 * Canvas that the drawer touches. It keeps every stroke in normalized
 * coordinates (0..1) so it can draw on screen and replay to a TV of any size.
 */
class PhoneDrawingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onStrokeStart(id: Int, x: Float, y: Float, colorHex: String, width: Float, eraser: Boolean)
        fun onStrokeMove(id: Int, x: Float, y: Float)
        fun onStrokeEnd(id: Int)
        fun onCleared()
        fun onUndo(id: Int)
        fun onCanvasShapeChanged(aspect: Float)
    }

    companion object {
        /** Default paper colors: light paper and a dark board for "invert". */
        const val PAPER_HEX = "#FFFDF7"
        const val DARK_PAPER_HEX = "#14171F"
        const val PEN_WIDTH = 0.012f
        const val ERASER_WIDTH = 0.045f
    }

    /** Plain copy of one stroke, so a drawing can outlive this view. */
    class SavedStroke(
        val id: Int,
        val colorHex: String,
        val width: Float,
        val eraser: Boolean,
        val xs: FloatArray,
        val ys: FloatArray
    )

    /** Plain copy of a whole drawing, its paper color and the next stroke id. */
    class SavedDrawing(
        val nextId: Int,
        val strokes: List<SavedStroke>,
        val paperHex: String
    ) {
        /** Protocol lines that redraw this picture on the TV. */
        fun snapshotLines(): List<String> {
            val lines = ArrayList<String>()
            lines.add(Protocol.background(paperHex))
            for (s in strokes) {
                if (s.xs.isEmpty()) continue
                lines.add(Protocol.strokeStart(s.id, s.xs[0], s.ys[0], s.colorHex, s.width, s.eraser))
                for (i in 1 until s.xs.size) {
                    lines.add(Protocol.strokeMove(s.id, s.xs[i], s.ys[i]))
                }
                lines.add(Protocol.strokeEnd(s.id))
            }
            return lines
        }
    }

    private class Stroke(
        val id: Int,
        val color: Int,
        val colorHex: String,
        val width: Float,
        val eraser: Boolean,
        val xs: ArrayList<Float>,
        val ys: ArrayList<Float>
    ) {
        val path = Path()
    }

    var listener: Listener? = null

    /** Brush color as a #RRGGBB string, which is also what goes to the TV. */
    var brushColorHex: String = "#1E88E5"
        private set

    /** Pen width as a fraction of the canvas width. */
    var brushWidth: Float = PEN_WIDTH

    /** Background color of the canvas as a #RRGGBB string. */
    var paperColorHex: String = PAPER_HEX
        private set

    /** When true, new strokes paint with the paper color at a wider size. */
    var eraserMode: Boolean = false
        private set

    private val strokes = ArrayList<Stroke>()
    private var active: Stroke? = null
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var nextId = 1

    private var paperColor = Color.parseColor(PAPER_HEX)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    /** Set the current pen color. */
    fun setBrushColor(color: Int) {
        brushColorHex = String.format(Locale.US, "#%06X", 0xFFFFFF and color)
    }

    /** Switch between the pen and the eraser. The pen color is kept. */
    fun setEraser(enabled: Boolean) {
        eraserMode = enabled
    }

    /**
     * Change the paper color. Eraser strokes are stored as eraser marks, not
     * as a color, so they keep matching the paper after a change.
     */
    fun setPaperColor(hex: String) {
        val parsed = try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            return
        }
        paperColor = parsed
        paperColorHex = String.format(Locale.US, "#%06X", 0xFFFFFF and parsed)
        invalidate()
    }

    /** Remove the last stroke (pen or eraser) and tell the listener. */
    fun undo() {
        val removedId: Int
        synchronized(strokes) {
            if (strokes.isEmpty()) return
            removedId = strokes.removeAt(strokes.size - 1).id
        }
        if (active?.id == removedId) {
            active = null
            activePointerId = MotionEvent.INVALID_POINTER_ID
        }
        invalidate()
        listener?.onUndo(removedId)
    }

    /** Canvas width / height, or 1 until the view is laid out. */
    fun aspect(): Float {
        if (width <= 0 || height <= 0) return 1f
        return width.toFloat() / height.toFloat()
    }

    fun clear() {
        synchronized(strokes) { strokes.clear() }
        active = null
        activePointerId = MotionEvent.INVALID_POINTER_ID
        invalidate()
        listener?.onCleared()
    }

    /**
     * Protocol lines that redraw the current picture on a newly connected TV.
     * Built while holding the stroke lock so a stroke that is being drawn at
     * the same moment cannot change the point lists mid-replay. The server
     * already holds its own lock, so live events wait until this replay is sent.
     */
    fun snapshotLines(): List<String> {
        val lines = ArrayList<String>()
        synchronized(strokes) {
            lines.add(Protocol.background(paperColorHex))
            for (s in strokes) {
                if (s.xs.isEmpty()) continue
                lines.add(Protocol.strokeStart(s.id, s.xs[0], s.ys[0], s.colorHex, s.width, s.eraser))
                for (i in 1 until s.xs.size) {
                    lines.add(Protocol.strokeMove(s.id, s.xs[i], s.ys[i]))
                }
                lines.add(Protocol.strokeEnd(s.id))
            }
        }
        return lines
    }

    /** Copy of the current drawing, so a new canvas can restore it. */
    fun exportDrawing(): SavedDrawing {
        synchronized(strokes) {
            val copy = ArrayList<SavedStroke>(strokes.size)
            for (s in strokes) {
                copy.add(
                    SavedStroke(s.id, s.colorHex, s.width, s.eraser, s.xs.toFloatArray(), s.ys.toFloatArray())
                )
            }
            return SavedDrawing(nextId, copy, paperColorHex)
        }
    }

    /** Put back a drawing that was copied with [exportDrawing]. */
    fun restoreDrawing(saved: SavedDrawing) {
        val w = width.toFloat()
        val h = height.toFloat()
        synchronized(strokes) {
            strokes.clear()
            var maxId = 0
            for (s in saved.strokes) {
                val stroke = Stroke(
                    id = s.id,
                    color = Color.parseColor(s.colorHex),
                    colorHex = s.colorHex,
                    width = s.width,
                    eraser = s.eraser,
                    xs = ArrayList<Float>(s.xs.size).apply { for (x in s.xs) add(x) },
                    ys = ArrayList<Float>(s.ys.size).apply { for (y in s.ys) add(y) }
                )
                // The view may not be laid out yet; onSizeChanged builds the
                // paths later in that case.
                if (w > 0f && h > 0f) rebuildPath(stroke, w, h)
                strokes.add(stroke)
                if (s.id > maxId) maxId = s.id
            }
            nextId = maxOf(saved.nextId, maxId + 1)
        }
        setPaperColor(saved.paperHex)
        active = null
        activePointerId = MotionEvent.INVALID_POINTER_ID
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val copy: List<Stroke>
        synchronized(strokes) { copy = ArrayList(strokes) }
        for (s in copy) rebuildPath(s, w.toFloat(), h.toFloat())

        // Tell the TV the canvas shape. This also runs on the first layout of
        // a new canvas (after rotation or screen recreation), where oldw and
        // oldh are 0.
        if (w > 0 && h > 0) {
            val oldAspect = if (oldw > 0 && oldh > 0) oldw.toFloat() / oldh.toFloat() else 0f
            val newAspect = w.toFloat() / h.toFloat()
            if (oldAspect != newAspect) listener?.onCanvasShapeChanged(newAspect)
        }
    }

    private fun rebuildPath(stroke: Stroke, w: Float, h: Float) {
        stroke.path.reset()
        if (stroke.xs.isEmpty()) return
        stroke.path.moveTo(stroke.xs[0] * w, stroke.ys[0] * h)
        for (i in 1 until stroke.xs.size) {
            stroke.path.lineTo(stroke.xs[i] * w, stroke.ys[i] * h)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(paperColor)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        synchronized(strokes) {
            for (s in strokes) {
                val widthPx = s.width * w
                // Eraser marks always take the current paper color.
                val color = if (s.eraser) paperColor else s.color
                strokePaint.color = color
                strokePaint.strokeWidth = widthPx
                if (s.xs.size == 1) {
                    dotPaint.color = color
                    canvas.drawCircle(s.xs[0] * w, s.ys[0] * h, widthPx / 2f, dotPaint)
                } else {
                    canvas.drawPath(s.path, strokePaint)
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                activePointerId = event.getPointerId(0)
                startStroke(event.x, event.y, w, h)
            }

            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(activePointerId)
                val stroke = active
                if (index < 0 || stroke == null) return true
                for (i in 0 until event.historySize) {
                    val nx = event.getHistoricalX(index, i) / w
                    val ny = event.getHistoricalY(index, i) / h
                    addPoint(stroke, nx, ny)
                    listener?.onStrokeMove(stroke.id, nx, ny)
                }
                val nx = event.getX(index) / w
                val ny = event.getY(index) / h
                addPoint(stroke, nx, ny)
                listener?.onStrokeMove(stroke.id, nx, ny)
                invalidate()
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                endStroke()
                invalidate()
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // If the finger that owns the stroke lifts, finish the stroke.
                if (event.getPointerId(event.actionIndex) == activePointerId) {
                    endStroke()
                    invalidate()
                }
            }
        }
        return true
    }

    private fun startStroke(x: Float, y: Float, w: Float, h: Float) {
        val nx = x / w
        val ny = y / h
        val erasing = eraserMode
        val stroke = Stroke(
            id = nextId++,
            color = if (erasing) paperColor else Color.parseColor(brushColorHex),
            colorHex = if (erasing) paperColorHex else brushColorHex,
            width = if (erasing) ERASER_WIDTH else brushWidth,
            eraser = erasing,
            xs = ArrayList<Float>().apply { add(nx) },
            ys = ArrayList<Float>().apply { add(ny) }
        )
        rebuildPath(stroke, w, h)
        synchronized(strokes) { strokes.add(stroke) }
        active = stroke
        listener?.onStrokeStart(stroke.id, nx, ny, stroke.colorHex, stroke.width, stroke.eraser)
        invalidate()
    }

    private fun addPoint(stroke: Stroke, nx: Float, ny: Float) {
        synchronized(strokes) {
            stroke.xs.add(nx)
            stroke.ys.add(ny)
        }
        stroke.path.lineTo(nx * width, ny * height)
    }

    private fun endStroke() {
        val stroke = active ?: return
        active = null
        activePointerId = MotionEvent.INVALID_POINTER_ID
        listener?.onStrokeEnd(stroke.id)
    }
}
