package com.dynched.winlosedraw.tv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Draws the mirrored picture. Strokes arrive in normalized coordinates
 * (x 0..1, y 0..1) and are placed in a letterboxed area with the same
 * aspect ratio as the phone's drawing canvas, so nothing is stretched.
 */
class MirrorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Stroke(
        val color: Int,
        val width: Float,
        val startX: Float,
        val startY: Float,
        val eraser: Boolean
    ) {
        /** Raw normalized points, kept so paths can be rebuilt when the aspect changes. */
        val xs = ArrayList<Float>().apply { add(startX) }
        val ys = ArrayList<Float>().apply { add(startY) }

        /** Path in TV unit space: x 0..1, y 0..(1 / aspect). */
        val path = Path()
        var moved = false
    }

    private val strokes = LinkedHashMap<Int, Stroke>()
    private var aspect = 4f / 3f // phone canvas width / height
    private var paperColor = Color.parseColor("#FFFDF7") // phone canvas background

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    // Paper of the drawing box; the phone can change it with "bg".
    private val paperPaint = Paint().apply { color = Color.parseColor("#FFFDF7") }
    private val backgroundPaint = Paint().apply { color = Color.parseColor("#0E1016") }
    private val contentRect = RectF()

    /** Start a new session: clear the canvas and set the phone canvas aspect. */
    fun reset(phoneAspect: Float) {
        setAspect(phoneAspect)
        strokes.clear()
        invalidate()
    }

    /** Phone canvas shape changed (for example after rotation). Keep the drawing. */
    fun setAspect(phoneAspect: Float) {
        if (phoneAspect in 0.05f..20f && phoneAspect != aspect) {
            aspect = phoneAspect
            for (stroke in strokes.values) rebuildPath(stroke)
        }
        invalidate()
    }

    fun clear() {
        strokes.clear()
        invalidate()
    }

    /** Phone canvas background color. Eraser marks follow it. */
    fun setPaperColor(hex: String) {
        paperColor = try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            return
        }
        invalidate()
    }

    fun penDown(id: Int, x: Float, y: Float, colorHex: String, width: Float, eraser: Boolean = false) {
        val color = try {
            Color.parseColor(colorHex)
        } catch (_: Exception) {
            Color.BLACK
        }
        val stroke = Stroke(color, if (width > 0f) width else 0.012f, x, y, eraser)
        rebuildPath(stroke)
        strokes[id] = stroke
        invalidate()
    }

    fun penMove(id: Int, x: Float, y: Float) {
        val stroke = strokes[id] ?: return
        stroke.xs.add(x)
        stroke.ys.add(y)
        stroke.path.lineTo(x, y / aspect)
        stroke.moved = true
        invalidate()
    }

    fun penUp(id: Int) {
        // Nothing to finish: the path is already complete.
    }

    /** Remove the most recent stroke if it is the one the phone removed. */
    fun undo(id: Int) {
        val lastId = strokes.keys.lastOrNull() ?: return
        if (lastId != id) return
        strokes.remove(lastId)
        invalidate()
    }

    /**
     * Build the path in TV unit space. The phone's y runs 0..1 over its canvas
     * height, and the box is (1 / aspect) units tall for a width of 1 unit.
     */
    private fun rebuildPath(stroke: Stroke) {
        val path = stroke.path
        path.reset()
        if (stroke.xs.isEmpty()) return
        path.moveTo(stroke.xs[0], stroke.ys[0] / aspect)
        for (i in 1 until stroke.xs.size) {
            path.lineTo(stroke.xs[i], stroke.ys[i] / aspect)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backgroundPaint)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Fit a box with the phone's aspect ratio inside the TV screen.
        val rectW: Float
        val rectH: Float
        if (w / h > aspect) {
            rectH = h
            rectW = h * aspect
        } else {
            rectW = w
            rectH = w / aspect
        }
        val left = (w - rectW) / 2f
        val top = (h - rectH) / 2f
        contentRect.set(left, top, left + rectW, top + rectH)

        paperPaint.color = paperColor
        canvas.drawRect(contentRect, paperPaint)
        canvas.save()
        canvas.clipRect(contentRect)
        canvas.translate(left, top)
        // One unit is the box width; the box is (1 / aspect) units tall, and
        // the stroke points are stored in the same unit space. Scaling both
        // axes by the box width keeps lines round.
        canvas.scale(rectW, rectW)

        for (stroke in strokes.values) {
            val color = if (stroke.eraser) paperColor else stroke.color
            if (!stroke.moved) {
                // A single tap has no line, so draw a dot for it.
                dotPaint.color = color
                canvas.drawCircle(stroke.startX, stroke.startY / aspect, stroke.width / 2f, dotPaint)
            } else {
                strokePaint.color = color
                strokePaint.strokeWidth = stroke.width
                canvas.drawPath(stroke.path, strokePaint)
            }
        }
        canvas.restore()
    }
}
