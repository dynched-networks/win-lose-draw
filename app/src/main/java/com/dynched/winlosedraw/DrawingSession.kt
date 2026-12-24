package com.dynched.winlosedraw

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * App-wide drawing session. It lives in the Application, not in the screen,
 * so the TV connection and the drawing stay alive while Android closes and
 * recreates the screen: rotation, a layout switch, or the system closing the
 * screen in the background while the QR scanner is open.
 *
 * The session ends when the user leaves the app (Back).
 */
class DrawingSession {

    /** True while the phone has a working connection to the TV. */
    var tvConnected by mutableStateOf(false)
        private set

    /** Last connection problem, shown on the phone screen. */
    var message by mutableStateOf<String?>(null)
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var active = false
    private var view: PhoneDrawingView? = null
    private var savedAspect = 1f
    private var savedDrawing: PhoneDrawingView.SavedDrawing? = null

    val connection = MirrorConnection(
        aspectProvider = { currentAspect() },
        snapshotProvider = { currentSnapshot() },
        onStatus = { connected ->
            mainHandler.post {
                tvConnected = connected
                if (connected) message = null
            }
        },
        onError = { text ->
            mainHandler.post {
                tvConnected = false
                message = text
            }
        }
    )

    /** A new canvas is ready: give it the drawing kept from the old canvas. */
    fun attachView(newView: PhoneDrawingView) {
        synchronized(lock) {
            active = true
            view = newView
            savedDrawing?.let { newView.restoreDrawing(it) }
            savedDrawing = null
        }
    }

    /**
     * A canvas goes away (rotation, layout switch, screen recreation). Keep
     * its drawing for the next canvas.
     */
    fun detachView(oldView: PhoneDrawingView) {
        synchronized(lock) {
            if (!active) return
            val drawing = oldView.exportDrawing()
            if (oldView.width > 0 && oldView.height > 0) savedAspect = oldView.aspect()
            val current = view
            if (current != null && current !== oldView) {
                // The new canvas was already created before the old one was
                // released: hand the drawing over directly.
                current.restoreDrawing(drawing)
            } else {
                if (current === oldView) view = null
                savedDrawing = drawing
            }
        }
    }

    /** The user left the app: close the TV connection and forget the drawing. */
    fun endSession() {
        synchronized(lock) {
            active = false
            view = null
            savedDrawing = null
        }
        connection.disconnect()
        tvConnected = false
        message = null
    }

    private fun currentAspect(): Float = synchronized(lock) {
        val v = view
        if (v != null && v.width > 0 && v.height > 0) v.aspect() else savedAspect
    }

    private fun currentSnapshot(): List<String> = synchronized(lock) {
        val v = view
        if (v != null) v.snapshotLines() else savedDrawing?.snapshotLines() ?: emptyList()
    }
}
