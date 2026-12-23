package com.dynched.winlosedraw.tv

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket

/**
 * TCP client that receives drawing events from the phone.
 * All listener callbacks run on the main thread.
 */
class MirrorClient(private val listener: Listener) {

    interface Listener {
        fun onConnected(host: String, port: Int)
        fun onDisconnected()
        fun onMessage(message: JSONObject)
    }

    companion object {
        const val DEFAULT_PORT = 45678
        const val SERVICE_TYPE = "_wldraw._tcp."
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    @Volatile
    private var generation = 0
    @Volatile
    private var socket: Socket? = null

    /** Connect to a phone. Any old connection is closed first. */
    fun connect(host: String, port: Int) {
        val myGeneration: Int
        synchronized(lock) {
            disconnectLocked()
            myGeneration = ++generation
        }
        Thread({
            try {
                val s = Socket()
                s.connect(InetSocketAddress(host, port), 4000)
                s.tcpNoDelay = true
                synchronized(lock) {
                    if (myGeneration != generation) {
                        try {
                            s.close()
                        } catch (_: Exception) {
                        }
                        return@Thread
                    }
                    socket = s
                }
                mainHandler.post {
                    if (myGeneration == generation) listener.onConnected(host, port)
                }

                val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
                while (myGeneration == generation) {
                    val line = reader.readLine() ?: break
                    val message = try {
                        JSONObject(line)
                    } catch (_: Exception) {
                        null
                    }
                    if (message != null) {
                        mainHandler.post {
                            if (myGeneration == generation) listener.onMessage(message)
                        }
                    }
                }
            } catch (_: Exception) {
                // Connection failed or was closed.
            } finally {
                synchronized(lock) {
                    if (myGeneration == generation) {
                        try {
                            socket?.close()
                        } catch (_: Exception) {
                        }
                        socket = null
                        mainHandler.post {
                            if (myGeneration == generation) listener.onDisconnected()
                        }
                    }
                }
            }
        }, "mirror-client").start()
    }

    fun disconnect() {
        synchronized(lock) { disconnectLocked() }
    }

    private fun disconnectLocked() {
        generation++
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
    }
}
