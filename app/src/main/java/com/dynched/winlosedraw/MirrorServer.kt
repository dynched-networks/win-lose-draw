package com.dynched.winlosedraw

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hosts the drawing session on the local Wi-Fi network.
 *
 * The phone is a small TCP server. The TV app finds it through network
 * service discovery (mDNS) or connects with the IP shown on the phone.
 * Only one TV is supported in this prototype; a new TV replaces the old one.
 */
class MirrorServer(
    context: Context,
    private val port: Int = PORT,
    private val aspectProvider: () -> Float,
    private val snapshotProvider: () -> List<String>,
    private val onStatus: (connected: Boolean, clientAddress: String?) -> Unit
) {

    companion object {
        const val PORT = 45678
        const val SERVICE_TYPE = "_wldraw._tcp."
        private const val TAG = "MirrorServer"

        /** IPv4 addresses of this phone on local networks, Wi-Fi first. */
        fun localAddresses(): List<String> {
            val result = ArrayList<String>()
            try {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return result
                for (ni in interfaces) {
                    if (!ni.isUp || ni.isLoopback) continue
                    val name = ni.name ?: ""
                    val addresses = ni.inetAddresses
                    val found = ArrayList<String>()
                    while (addresses.hasMoreElements()) {
                        val addr = addresses.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            addr.hostAddress?.let { found.add(it) }
                        }
                    }
                    // Wi-Fi is the normal path; put it before cellular or VPN addresses.
                    if (name.startsWith("wlan") || name.startsWith("eth")) {
                        result.addAll(0, found)
                    } else {
                        result.addAll(found)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not list addresses", e)
            }
            return result
        }
    }

    private val appContext = context.applicationContext
    private val running = AtomicBoolean(false)
    private val lock = Any()

    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var clientSocket: Socket? = null
    @Volatile
    private var writer: BufferedWriter? = null

    private val nsdManager: NsdManager?
        get() = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var nsdListener: NsdManager.RegistrationListener? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        Thread({ acceptLoop() }, "mirror-server").start()
        registerNsd()
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        unregisterNsd()
        synchronized(lock) { closeClientLocked(notify = false) }
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        onStatus(false, null)
    }

    /** Send one protocol line to the TV, if a TV is connected. */
    fun sendLine(line: String) {
        synchronized(lock) {
            if (writer == null) return
            try {
                sendLineLocked(line)
            } catch (e: Exception) {
                Log.w(TAG, "Send failed, dropping TV", e)
                closeClientLocked()
            }
        }
    }

    private fun sendLineLocked(line: String) {
        val w = writer ?: return
        w.write(line)
        w.write("\n")
        w.flush()
    }

    private fun acceptLoop() {
        try {
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(port))
            serverSocket = ss
            Log.i(TAG, "Listening on port $port")
            while (running.get()) {
                val socket = try {
                    ss.accept()
                } catch (e: Exception) {
                    if (running.get()) Log.w(TAG, "Accept failed", e)
                    break
                }
                startClient(socket)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Server error", e)
            if (running.compareAndSet(true, false)) onStatus(false, null)
        }
    }

    private fun startClient(socket: Socket) {
        val accepted: Boolean
        synchronized(lock) {
            closeClientLocked(notify = false)
            try {
                socket.tcpNoDelay = true
                clientSocket = socket
                writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                sendLineLocked(Protocol.hello(aspectProvider()))
                for (line in snapshotProvider()) sendLineLocked(line)
                onStatus(true, socket.inetAddress?.hostAddress)
                accepted = true
            } catch (e: Exception) {
                Log.w(TAG, "Client setup failed", e)
                closeClientLocked(notify = false)
                onStatus(false, null)
                try {
                    socket.close()
                } catch (_: Exception) {
                }
                return
            }
        }
        if (!accepted) return

        // Wait for the TV to close the connection so the status stays correct.
        Thread({
            try {
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                while (running.get() && reader.readLine() != null) {
                    // The TV sends nothing in this prototype.
                }
            } catch (_: Exception) {
            } finally {
                synchronized(lock) {
                    if (clientSocket === socket) closeClientLocked()
                }
            }
        }, "mirror-tv-watch").start()
    }

    private fun closeClientLocked(notify: Boolean = true) {
        val hadClient = clientSocket != null || writer != null
        try {
            writer?.close()
        } catch (_: Exception) {
        }
        try {
            clientSocket?.close()
        } catch (_: Exception) {
        }
        writer = null
        clientSocket = null
        if (notify && hadClient) onStatus(false, null)
    }

    private fun registerNsd() {
        val manager = nsdManager ?: return
        val model = (Build.MODEL ?: "phone").replace(Regex("[^A-Za-z0-9-]"), "")
        val name = "WinLoseDraw-" + model.takeLast(10).ifEmpty { "phone" }
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = SERVICE_TYPE
            port = this@MirrorServer.port
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                Log.i(TAG, "NSD registered as ${serviceInfo.serviceName}")
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "NSD registration failed: $errorCode")
            }

            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
            }
        }
        nsdListener = listener
        try {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.w(TAG, "NSD register error", e)
        }
    }

    private fun unregisterNsd() {
        val manager = nsdManager ?: return
        val listener = nsdListener ?: return
        nsdListener = null
        try {
            manager.unregisterService(listener)
        } catch (_: Exception) {
        }
    }
}
