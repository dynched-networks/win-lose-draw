package com.dynched.winlosedraw.tv

import android.app.Activity
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import org.json.JSONObject

/**
 * TV side of the prototype: finds the drawing phone on the local network
 * (or connects to the address typed on screen) and shows the live drawing.
 */
class MainActivity : Activity(), MirrorClient.Listener {

    companion object {
        private const val TAG = "WinLoseDrawTv"
    }

    private lateinit var mirrorView: MirrorView
    private lateinit var overlay: View
    private lateinit var statusText: TextView
    private lateinit var ipInput: EditText

    private val mainHandler = Handler(Looper.getMainLooper())
    private var client: MirrorClient? = null
    private var discovery: TvDiscovery? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private var connected = false
    private var connecting = false
    private var targetLabel = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        mirrorView = findViewById(R.id.mirrorView)
        overlay = findViewById(R.id.overlay)
        statusText = findViewById(R.id.statusText)
        ipInput = findViewById(R.id.ipInput)
        val connectButton = findViewById<Button>(R.id.connectButton)
        val rescanButton = findViewById<Button>(R.id.rescanButton)

        client = MirrorClient(this)
        discovery = TvDiscovery(this) { host, port ->
            if (!connected && !connecting) {
                connectTo(host, port, auto = true)
            }
        }

        connectButton.setOnClickListener { manualConnect() }
        ipInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                manualConnect()
                true
            } else {
                false
            }
        }
        rescanButton.setOnClickListener { searchAgain() }
    }

    override fun onStart() {
        super.onStart()
        acquireMulticastLock()
        discovery?.start()
    }

    override fun onStop() {
        discovery?.stop()
        releaseMulticastLock()
        super.onStop()
    }

    override fun onDestroy() {
        discovery?.stop()
        client?.disconnect()
        releaseMulticastLock()
        super.onDestroy()
    }

    private fun manualConnect() {
        val text = ipInput.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            statusText.text = "Type the address shown in the drawing app first."
            return
        }
        val parts = text.removePrefix("http://").removePrefix("https://").split(":")
        val host = parts.getOrNull(0)?.trim().orEmpty()
        val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: MirrorClient.DEFAULT_PORT
        if (host.isEmpty()) {
            statusText.text = "That address does not look right."
            return
        }
        connectTo(host, port, auto = false)
    }

    private fun connectTo(host: String, port: Int, auto: Boolean) {
        if (connected || connecting) return
        connecting = true
        targetLabel = "$host:$port"
        statusText.text = if (auto) {
            "Found a phone at $targetLabel. Connecting…"
        } else {
            "Connecting to $targetLabel…"
        }
        client?.connect(host, port)
    }

    private fun searchAgain() {
        if (connected) return
        connecting = false
        client?.disconnect()
        discovery?.stop()
        statusText.text = "Looking for a drawing phone on the same Wi-Fi…"
        discovery?.start()
    }

    // --- MirrorClient.Listener (all callbacks on the main thread) ---

    override fun onConnected(host: String, port: Int) {
        Log.i(TAG, "Connected to $host:$port")
        connected = true
        connecting = false
        overlay.visibility = View.GONE
        mirrorView.reset(4f / 3f)
    }

    override fun onDisconnected() {
        Log.i(TAG, "Disconnected")
        val wasConnected = connected
        connected = false
        connecting = false
        mirrorView.clear()
        statusText.text = if (wasConnected) {
            "The phone stopped sharing. Looking again…"
        } else {
            "Could not connect. Check both devices are on the same Wi-Fi, or type the phone's address."
        }
        overlay.visibility = View.VISIBLE
        if (wasConnected) {
            // Try to find the phone again after a short pause.
            mainHandler.postDelayed({
                if (!connected && !connecting) {
                    discovery?.stop()
                    discovery?.start()
                }
            }, 1500)
        }
    }

    override fun onMessage(message: JSONObject) {
        when (message.optString("t")) {
            "hello" -> {
                val aspect = message.optDouble("aspect", 4.0 / 3.0).toFloat()
                mirrorView.reset(aspect)
            }

            "shape" -> {
                val aspect = message.optDouble("aspect", 4.0 / 3.0).toFloat()
                mirrorView.setAspect(aspect)
            }

            "d" -> mirrorView.penDown(
                id = message.optInt("id"),
                x = message.optDouble("x", 0.0).toFloat(),
                y = message.optDouble("y", 0.0).toFloat(),
                colorHex = message.optString("c", "#111111"),
                width = message.optDouble("w", 0.012).toFloat()
            )

            "m" -> mirrorView.penMove(
                id = message.optInt("id"),
                x = message.optDouble("x", 0.0).toFloat(),
                y = message.optDouble("y", 0.0).toFloat()
            )

            "u" -> mirrorView.penUp(message.optInt("id"))

            "undo" -> mirrorView.undo(message.optInt("id", -1))

            "c" -> mirrorView.clear()
        }
    }

    private fun acquireMulticastLock() {
        if (multicastLock?.isHeld == true) return
        try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val lock = wifi?.createMulticastLock("winlosedraw-discovery") ?: return
            lock.setReferenceCounted(false)
            lock.acquire()
            multicastLock = lock
        } catch (e: Exception) {
            Log.w(TAG, "Multicast lock failed", e)
        }
    }

    private fun releaseMulticastLock() {
        try {
            multicastLock?.release()
        } catch (_: Exception) {
        }
        multicastLock = null
    }
}
