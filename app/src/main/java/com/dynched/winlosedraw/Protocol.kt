package com.dynched.winlosedraw

import org.json.JSONObject
import kotlin.math.roundToLong

/**
 * Wire format between the drawing phone and the TV app.
 * One JSON object per line over TCP, UTF-8.
 *
 * Coordinates are normalized to the drawing canvas: x in 0..1 (left to right),
 * y in 0..1 (top to bottom). Width is a fraction of the canvas width.
 *
 *   hello  {"t":"hello","v":1,"aspect":0.75}
 *   shape  {"t":"shape","aspect":1.3333}
 *   down   {"t":"d","id":1,"x":0.1,"y":0.2,"c":"#1E88E5","w":0.012}
 *   move   {"t":"m","id":1,"x":0.11,"y":0.21}
 *   up     {"t":"u","id":1}
 *   undo   {"t":"undo","id":1}
 *   clear  {"t":"c"}
 *
 * An eraser stroke is a normal stroke with c = "#FFFDF7" (the paper color)
 * and a wider w, so replay and undo work the same way for pen and eraser.
 */
object Protocol {

    const val VERSION = 1

    /** Round to 4 decimals to keep lines short. */
    fun round4(value: Float): Double = (value * 10000.0).roundToLong() / 10000.0

    fun hello(aspect: Float): String = JSONObject()
        .put("t", "hello")
        .put("v", VERSION)
        .put("aspect", round4(aspect))
        .toString()

    /** Canvas shape changed (for example after rotation); keep the drawing. */
    fun shape(aspect: Float): String = JSONObject()
        .put("t", "shape")
        .put("aspect", round4(aspect))
        .toString()

    fun strokeStart(id: Int, x: Float, y: Float, colorHex: String, width: Float): String = JSONObject()
        .put("t", "d")
        .put("id", id)
        .put("x", round4(x))
        .put("y", round4(y))
        .put("c", colorHex)
        .put("w", round4(width))
        .toString()

    fun strokeMove(id: Int, x: Float, y: Float): String = JSONObject()
        .put("t", "m")
        .put("id", id)
        .put("x", round4(x))
        .put("y", round4(y))
        .toString()

    fun strokeEnd(id: Int): String = JSONObject()
        .put("t", "u")
        .put("id", id)
        .toString()

    /** Remove the most recent stroke (pen or eraser) on the TV. */
    fun undo(id: Int): String = JSONObject()
        .put("t", "undo")
        .put("id", id)
        .toString()

    fun clear(): String = JSONObject()
        .put("t", "c")
        .toString()
}
