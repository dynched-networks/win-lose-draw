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
        val path: Path = Path()
    ) {
        var moved = false
    }

    private val strokes = LinkedHashMap<Int, Stroke>()
    private var aspect = 4f / 3f // phone canvas width / height

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    // Must match PhoneDrawingView.PAPER_HEX so eraser strokes hide the paper.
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
        if (phoneAspect in 0.05f..20f) aspect = phoneAspect
        invalidate()
    }

    fun clear() {
        strokes.clear()
        invalidate()
    }

    fun penDown(id: Int, x: Float, y: Float, colorHex: String, width: Float) {
        val color = try {
            Color.parseColor(colorHex)
        } catch (_: Exception) {
            Color.BLACK
        }
        val stroke = Stroke(color, if (width > 0f) width else 0.012f, x, y)
        stroke.path.moveTo(x, y)
        strokes[id] = stroke
        invalidate()
    }

    fun penMove(id: Int, x: Float, y: Float) {
        val stroke = strokes[id] ?: return
        stroke.path.lineTo(x, y)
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

        canvas.drawRect(contentRect, paperPaint)
        canvas.save()
        canvas.clipRect(contentRect)
        canvas.translate(left, top)
        // Uniform scale by the box width: x in 0..1, y in 0..(1 / aspect).
        canvas.scale(rectW, rectW)

        for (stroke in strokes.values) {
            if (!stroke.moved) {
                // A single tap has no line, so draw a dot for it.
                dotPaint.color = stroke.color
                canvas.drawCircle(stroke.startX, stroke.startY, stroke.width / 2f, dotPaint)
            } else {
                strokePaint.color = stroke.color
                strokePaint.strokeWidth = stroke.width
                canvas.drawPath(stroke.path, strokePaint)
            }
        }
        canvas.restore()
    }
}
