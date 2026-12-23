package com.dynched.winlosedraw

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class MainActivity : ComponentActivity() {

    private lateinit var connection: MirrorConnection
    private var drawingView: PhoneDrawingView? = null

    private val tvConnected = mutableStateOf(false)
    private val connectionMessage = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        connection = MirrorConnection(
            aspectProvider = { drawingView?.aspect() ?: 1f },
            snapshotProvider = { drawingView?.snapshotLines() ?: emptyList() },
            onStatus = { connected ->
                runOnUiThread {
                    tvConnected.value = connected
                    if (connected) connectionMessage.value = null
                }
            },
            onError = { message ->
                runOnUiThread {
                    tvConnected.value = false
                    connectionMessage.value = message
                }
            }
        )

        setContent {
            DrawingScreen(
                connection = connection,
                tvConnected = tvConnected.value,
                connectionMessage = connectionMessage.value,
                onDrawingViewReady = { drawingView = it }
            )
        }
    }

    override fun onDestroy() {
        connection.disconnect()
        super.onDestroy()
    }
}

private val BgColor = Color(0xFF10131A)
private val PanelColor = Color(0xFF1B202B)
private val AccentColor = Color(0xFFFFC857)
private val MutedColor = Color(0xFF8A93A6)
private val PaperColor = Color(0xFFFFFDF7)
private val ErrorColor = Color(0xFFFFB4A9)

private val BrushColors = listOf(
    "#1E88E5", // blue
    "#E53935", // red
    "#43A047", // green
    "#FB8C00", // orange
    "#8E24AA", // purple
    "#111111"  // black
)

private fun scannerOptions(): ScanOptions = ScanOptions()
    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
    .setPrompt("Scan the QR code on the TV")
    .setBeepEnabled(false)
    .setOrientationLocked(false)
    .setBarcodeImageEnabled(false)

@Composable
private fun DrawingScreen(
    connection: MirrorConnection,
    tvConnected: Boolean,
    connectionMessage: String?,
    onDrawingViewReady: (PhoneDrawingView) -> Unit
) {
    val context = LocalContext.current

    var difficulty by remember { mutableStateOf(Difficulty.EASY) }
    val indices = remember { mutableStateMapOf<Difficulty, Int>() }
    val words = remember(difficulty) { Words.forDifficulty(difficulty) }
    val index = indices[difficulty] ?: 0
    val word = words[index % words.size]
    var colorHex by remember { mutableStateOf(BrushColors.first()) }
    var eraserMode by remember { mutableStateOf(false) }
    var drawingView by remember { mutableStateOf<PhoneDrawingView?>(null) }
    var scanMessage by remember { mutableStateOf<String?>(null) }

    // Result of the QR scanner (zxing-android-embedded).
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            val endpoint = Pairing.parse(contents)
            if (endpoint == null) {
                scanMessage = "That QR code is not a Win Lose Draw TV code."
            } else {
                scanMessage = null
                connection.connect(endpoint.first, endpoint.second)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            scanLauncher.launch(scannerOptions())
        } else {
            scanMessage = "Camera permission is needed to scan the TV's QR code."
        }
    }

    val startScan: () -> Unit = {
        scanMessage = null
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            scanLauncher.launch(scannerOptions())
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgColor)
            .systemBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // Prompt + difficulty
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "DRAW THIS",
                    color = MutedColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
                Text(
                    text = word,
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 34.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            DifficultySelector(
                selected = difficulty,
                onSelect = { difficulty = it }
            )
        }

        Spacer(Modifier.height(8.dp))

        // Actions
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ActionButton(
                label = "Next idea",
                primary = true,
                onClick = { indices[difficulty] = (index + 1) % words.size }
            )
            ActionButton(
                label = "Undo",
                primary = false,
                onClick = { drawingView?.undo() }
            )
            ActionButton(
                label = if (eraserMode) "Erasing" else "Erase",
                primary = eraserMode,
                onClick = { eraserMode = !eraserMode }
            )
            ActionButton(
                label = "Clear",
                primary = false,
                onClick = { drawingView?.clear() }
            )
        }

        Spacer(Modifier.height(8.dp))

        // TV connection: scan the QR code shown on the TV
        Row(verticalAlignment = Alignment.CenterVertically) {
            ConnectionBadge(connected = tvConnected)
            Spacer(Modifier.weight(1f))
            ActionButton(
                label = "Scan QR",
                primary = !tvConnected,
                onClick = startScan
            )
        }
        Text(
            text = scanMessage ?: connectionMessage ?: "",
            color = ErrorColor,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 3.dp)
                .height(17.dp)
        )

        // Drawing surface
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(PaperColor)
        ) {
            AndroidView(
                factory = { ctx ->
                    PhoneDrawingView(ctx).also { view ->
                        view.setBrushColor(android.graphics.Color.parseColor(colorHex))
                        view.setEraser(eraserMode)
                        view.listener = object : PhoneDrawingView.Listener {
                            override fun onStrokeStart(id: Int, x: Float, y: Float, colorHex: String, width: Float) {
                                connection.sendLine(Protocol.strokeStart(id, x, y, colorHex, width))
                            }

                            override fun onStrokeMove(id: Int, x: Float, y: Float) {
                                connection.sendLine(Protocol.strokeMove(id, x, y))
                            }

                            override fun onStrokeEnd(id: Int) {
                                connection.sendLine(Protocol.strokeEnd(id))
                            }

                            override fun onCleared() {
                                connection.sendLine(Protocol.clear())
                            }

                            override fun onUndo(id: Int) {
                                connection.sendLine(Protocol.undo(id))
                            }

                            override fun onCanvasShapeChanged(aspect: Float) {
                                connection.sendLine(Protocol.shape(aspect))
                            }
                        }
                        drawingView = view
                        onDrawingViewReady(view)
                    }
                },
                update = { view ->
                    view.setBrushColor(android.graphics.Color.parseColor(colorHex))
                    view.setEraser(eraserMode)
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(Modifier.height(8.dp))

        // Brush colors
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrushColors.forEach { hex ->
                PaletteDot(
                    hex = hex,
                    selected = !eraserMode && hex == colorHex,
                    dimmed = eraserMode,
                    onClick = {
                        colorHex = hex
                        eraserMode = false
                    }
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = if (tvConnected) "Drawing to TV" else "Not connected",
                color = MutedColor,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DifficultySelector(
    selected: Difficulty,
    onSelect: (Difficulty) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Difficulty.entries.forEach { level ->
            val isSelected = level == selected
            Surface(
                onClick = { onSelect(level) },
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) AccentColor else PanelColor
            ) {
                Text(
                    text = level.label,
                    color = if (isSelected) Color(0xFF10131A) else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ActionButton(
    label: String,
    primary: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (primary) AccentColor else PanelColor
    ) {
        Text(
            text = label,
            color = if (primary) Color(0xFF10131A) else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
        )
    }
}

@Composable
private fun ConnectionBadge(connected: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (connected) Color(0xFF43A047) else Color(0xFFFB8C00))
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (connected) "TV connected" else "No TV connected",
            color = if (connected) Color(0xFFB7F0B9) else MutedColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun PaletteDot(
    hex: String,
    selected: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .padding(end = 4.dp)
            .size(28.dp)
            .alpha(if (dimmed) 0.35f else 1f)
            .clip(CircleShape)
            .background(Color(android.graphics.Color.parseColor(hex)))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) Color.White else Color(0x33FFFFFF),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}
