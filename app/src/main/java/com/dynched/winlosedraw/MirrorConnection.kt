package com.dynched.winlosedraw

import android.util.Log
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

/**
 * TCP client on the phone. The TV app is the server: it shows a QR code with
 * its address, the phone scans it and connects here.
 *
 * On every successful connection the phone sends "hello" with the canvas
 * shape and then every stroke drawn so far, so the TV catches up. Live
 * strokes wait on the same lock until that replay is sent.
 */
class MirrorConnection(
    private val aspectProvider: () -> Float,
    private val snapshotProvider: () -> List<String>,
    private val onStatus: (connected: Boolean) -> Unit,
    private val onError: (message: String) -> Unit
) {

    companion object {
        const val DEFAULT_PORT = 45678
        private const val TAG = "MirrorConnection"
        private const val CONNECT_TIMEOUT_MS = 4000
    }

    private val lock = Any()
    @Volatile
    private var generation = 0
    @Volatile
    private var writerReady = false
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null

    /**
     * Socket writes must never run on the UI thread: Android throws
     * NetworkOnMainThreadException for network calls on the main thread.
     * One background thread sends every line, in order.
     */
    private val writerExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "mirror-writer").apply { isDaemon = true }
    }

    /** Connect to a TV (or switch to another one). Returns at once. */
    fun connect(host: String, port: Int) {
        val myGeneration: Int
        synchronized(lock) {
            disconnectLocked()
            myGeneration = ++generation
        }
        Thread({ runConnection(host, port, myGeneration) }, "mirror-connection").start()
    }

    /** Close the current TV connection, if any. */
    fun disconnect() {
        synchronized(lock) {
            generation++
            disconnectLocked()
        }
    }

    /**
     * Send one protocol line to the TV, if connected. Returns at once: the
     * line is written on the background writer thread, so the UI thread
     * never touches the socket.
     */
    fun sendLine(line: String) {
        if (!writerReady) return
        val myGeneration = generation
        writerExecutor.execute {
            synchronized(lock) {
                if (myGeneration != generation) return@synchronized
                val w = writer ?: return@synchronized
                try {
                    w.write(line)
                    w.write("\n")
                    w.flush()
                } catch (e: Exception) {
                    Log.w(TAG, "Send failed, closing connection", e)
                    disconnectLocked()
                    onStatus(false)
                }
            }
        }
    }

    private fun runConnection(host: String, port: Int, myGeneration: Int) {
        var connected = false
        try {
            val s = Socket()
            s.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            s.tcpNoDelay = true
            synchronized(lock) {
                if (myGeneration != generation) {
                    try {
                        s.close()
                    } catch (_: Exception) {
                    }
                    return
                }
                socket = s
                writer = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                // Lines from the UI thread now wait on the lock until the
                // replay below is sent, then go out in order.
                writerReady = true
                try {
                    // Replay first. Live lines queued by the UI thread wait on
                    // this lock in the writer thread until the replay is sent.
                    sendLocked(Protocol.hello(aspectProvider()))
                    for (line in snapshotProvider()) sendLocked(line)
                } catch (e: Exception) {
                    Log.w(TAG, "Handshake failed", e)
                    disconnectLocked()
                    try {
                        s.close()
                    } catch (_: Exception) {
                    }
                    onError("The TV closed the connection. Try scanning its code again.")
                    return
                }
            }
            connected = true
            onStatus(true)

            // The TV sends nothing; reading just waits until it closes.
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            while (myGeneration == generation && reader.readLine() != null) {
                // Ignore anything the TV might send in future.
            }
        } catch (e: Exception) {
            Log.i(TAG, "Connection failed or ended: ${e.message}")
            if (!connected) {
                onError("Could not connect to the TV. Keep the TV app open and check that both devices use the same Wi-Fi.")
            }
        } finally {
            var notify = false
            synchronized(lock) {
                if (myGeneration == generation) {
                    disconnectLocked()
                    notify = connected
                }
            }
            if (notify) onStatus(false)
        }
    }

    private fun sendLocked(line: String) {
        val w = writer ?: throw IllegalStateException("Not connected")
        w.write(line)
        w.write("\n")
        w.flush()
    }

    private fun disconnectLocked() {
        writerReady = false
        writer = null
        val s = socket
        socket = null
        try {
            // Close the socket only. Closing the writer would flush it, and
            // this method can run on the main thread (for example in
            // onDestroy), where network writes are not allowed.
            s?.close()
        } catch (_: Exception) {
        }
    }
}
