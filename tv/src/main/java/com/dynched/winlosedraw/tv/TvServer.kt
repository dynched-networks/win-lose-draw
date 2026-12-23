package com.dynched.winlosedraw.tv

import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * TCP server on the TV. The phone scans the TV's QR code and connects here.
 * One phone is supported at a time; a new phone replaces the old one.
 * All listener callbacks run on the main thread.
 */
class TvServer(
    private val listener: Listener,
    private val port: Int = DEFAULT_PORT
) {

    interface Listener {
        fun onClientConnected(address: String?)
        fun onClientDisconnected()
        fun onMessage(message: JSONObject)
        fun onServerError(message: String)
    }

    companion object {
        const val DEFAULT_PORT = 45678
        private const val TAG = "TvServer"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val running = AtomicBoolean(false)

    private var serverSocket: ServerSocket? = null
    private var client: Socket? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        Thread({ acceptLoop() }, "tv-server").start()
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        synchronized(lock) { closeClientLocked() }
        val ss = serverSocket
        serverSocket = null
        try {
            ss?.close()
        } catch (_: Exception) {
        }
    }

    private fun acceptLoop() {
        val ss = ServerSocket()
        try {
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(port))
        } catch (e: Exception) {
            try {
                ss.close()
            } catch (_: Exception) {
            }
            Log.w(TAG, "Could not bind port $port", e)
            if (running.compareAndSet(true, false)) {
                mainHandler.post {
                    listener.onServerError(e.message ?: "Could not open port $port")
                }
            }
            return
        }
        synchronized(lock) {
            if (!running.get()) {
                try {
                    ss.close()
                } catch (_: Exception) {
                }
                return
            }
            serverSocket = ss
        }
        Log.i(TAG, "Listening on port $port")
        try {
            while (running.get()) {
                val socket = try {
                    ss.accept()
                } catch (e: Exception) {
                    if (running.get()) Log.w(TAG, "Accept failed", e)
                    break
                }
                startReader(socket)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Server loop ended", e)
        }
    }

    private fun startReader(socket: Socket) {
        synchronized(lock) {
            closeClientLocked()
            client = socket
            try {
                socket.tcpNoDelay = true
            } catch (_: Exception) {
            }
        }
        mainHandler.post {
            if (client === socket) listener.onClientConnected(socket.inetAddress?.hostAddress)
        }
        Thread({
            try {
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                while (running.get() && client === socket) {
                    val line = reader.readLine() ?: break
                    val message = try {
                        JSONObject(line)
                    } catch (_: Exception) {
                        null
                    }
                    if (message != null) {
                        mainHandler.post {
                            if (client === socket) listener.onMessage(message)
                        }
                    }
                }
            } catch (_: Exception) {
                // Phone closed the connection or the server stopped.
            } finally {
                var notify = false
                synchronized(lock) {
                    if (client === socket) {
                        closeClientLocked()
                        notify = true
                    }
                }
                if (notify) mainHandler.post { listener.onClientDisconnected() }
            }
        }, "tv-client-reader").start()
    }

    private fun closeClientLocked() {
        try {
            client?.close()
        } catch (_: Exception) {
        }
        client = null
    }
}
