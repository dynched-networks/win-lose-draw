package com.dynched.winlosedraw.tv

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import org.json.JSONObject

/**
 * TV side of the prototype. The TV listens for a phone and shows a QR code
 * with its address. The phone scans the code, connects, and sends strokes
 * live. The TV never shows the word.
 */
class MainActivity : Activity(), TvServer.Listener {

    companion object {
        private const val TAG = "WinLoseDrawTv"
    }

    private lateinit var mirrorView: MirrorView
    private lateinit var overlay: View
    private lateinit var statusText: TextView
    private lateinit var qrImage: ImageView
    private lateinit var addressText: TextView

    private var server: TvServer? = null
    private var connected = false
    private var updateButton: TextView? = null
    private var updateDialog: AlertDialog? = null

    private val updater: AppUpdater by lazy {
        AppUpdater(
            context = applicationContext,
            assetName = UPDATE_ASSET,
            listener = object : AppUpdater.Listener {
                override fun onUpdateChecking() {
                    showBusyDialog("Checking for updates…")
                }

                override fun onUpdateAvailable(release: UpdateRelease, currentVersionName: String) {
                    showChoiceDialog(
                        message = "New version: ${release.tag}\nYou have: $currentVersionName\n\nDownload it and open the install screen?",
                        confirm = "Download and install",
                        onConfirm = { updater.downloadAndInstall(release) },
                        dismiss = "Later"
                    )
                }

                override fun onUpdateUpToDate(currentVersionName: String) {
                    showMessageDialog("You have the newest version ($currentVersionName).")
                }

                override fun onUpdateDownloading(release: UpdateRelease) {
                    showBusyDialog("Downloading ${release.tag}…")
                }

                override fun onUpdateInstalling() {
                    updateDialog?.dismiss()
                    updateDialog = null
                }

                override fun onUpdateNeedsPermission(message: String) {
                    showMessageDialog(message)
                }

                override fun onUpdateError(message: String) {
                    showMessageDialog(message)
                }
            }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        mirrorView = findViewById(R.id.mirrorView)
        overlay = findViewById(R.id.overlay)
        statusText = findViewById(R.id.statusText)
        qrImage = findViewById(R.id.qrImage)
        addressText = findViewById(R.id.addressText)
        updateButton = findViewById(R.id.updateButton)
        updateButton?.setOnClickListener { updater.check() }

        server = TvServer(listener = this)
    }

    override fun onStart() {
        super.onStart()
        showPairing()
        server?.start()
    }

    override fun onStop() {
        server?.stop()
        connected = false
        super.onStop()
    }

    override fun onDestroy() {
        updateDialog?.dismiss()
        updateDialog = null
        updater.shutdown()
        server?.stop()
        super.onDestroy()
    }

    // --- Update dialogs ---

    private fun showMessageDialog(message: String) {
        if (isFinishing || isDestroyed) return
        updateDialog?.dismiss()
        updateDialog = AlertDialog.Builder(this)
            .setTitle("Update")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showBusyDialog(message: String) {
        if (isFinishing || isDestroyed) return
        updateDialog?.dismiss()
        updateDialog = AlertDialog.Builder(this)
            .setTitle("Update")
            .setMessage(message)
            .setCancelable(false)
            .show()
    }

    private fun showChoiceDialog(
        message: String,
        confirm: String,
        onConfirm: () -> Unit,
        dismiss: String
    ) {
        if (isFinishing || isDestroyed) return
        updateDialog?.dismiss()
        updateDialog = AlertDialog.Builder(this)
            .setTitle("Update")
            .setMessage(message)
            .setPositiveButton(confirm) { _, _ -> onConfirm() }
            .setNegativeButton(dismiss, null)
            .show()
    }

    /** Show the QR code with this TV's address (called whenever no phone is connected). */
    private fun showPairing() {
        connected = false
        overlay.visibility = View.VISIBLE
        updateButton?.visibility = View.VISIBLE
        val ip = Pairing.localIpv4().firstOrNull()
        if (ip == null) {
            qrImage.setImageDrawable(null)
            qrImage.visibility = View.GONE
            addressText.text = ""
            statusText.text = "This TV is not on Wi-Fi. Connect it to Wi-Fi, then reopen this app."
            return
        }
        val content = Pairing.qrContent(ip, TvServer.DEFAULT_PORT)
        val qr = QrCode.bitmap(content, 560)
        if (qr == null) {
            qrImage.setImageDrawable(null)
            qrImage.visibility = View.GONE
            addressText.text = content
            statusText.text = "Could not make the pairing code. Check the TV log."
        } else {
            qrImage.visibility = View.VISIBLE
            qrImage.setImageBitmap(qr)
            addressText.text = content
            statusText.text = "Open Win Lose Draw on your phone and scan this code to connect."
        }
    }

    // --- TvServer.Listener (all callbacks on the main thread) ---

    override fun onClientConnected(address: String?) {
        Log.i(TAG, "Phone connected: $address")
        connected = true
        overlay.visibility = View.GONE
        updateButton?.visibility = View.GONE
        mirrorView.reset(4f / 3f)
    }

    override fun onClientDisconnected() {
        Log.i(TAG, "Phone disconnected")
        mirrorView.clear()
        showPairing()
    }

    override fun onServerError(message: String) {
        Log.w(TAG, "Server error: $message")
        qrImage.setImageDrawable(null)
        qrImage.visibility = View.GONE
        addressText.text = ""
        statusText.text = "Could not start the TV receiver. Close other TV apps and reopen this app."
        overlay.visibility = View.VISIBLE
        updateButton?.visibility = View.VISIBLE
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

            "bg" -> mirrorView.setPaperColor(message.optString("c", "#FFFDF7"))

            "d" -> mirrorView.penDown(
                id = message.optInt("id"),
                x = message.optDouble("x", 0.0).toFloat(),
                y = message.optDouble("y", 0.0).toFloat(),
                colorHex = message.optString("c", "#111111"),
                width = message.optDouble("w", 0.012).toFloat(),
                eraser = message.optBoolean("e", false)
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
}
