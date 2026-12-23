package com.dynched.winlosedraw

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {

    private lateinit var server: MirrorServer
    private var drawingView: PhoneDrawingView? = null

    private val tvConnected = mutableStateOf(false)
    private val tvAddress = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        server = MirrorServer(
            context = applicationContext,
            aspectProvider = { drawingView?.aspect() ?: 1f },
            snapshotProvider = { drawingView?.snapshotLines() ?: emptyList() },
            onStatus = { connected, address ->
                runOnUiThread {
                    tvConnected.value = connected
                    tvAddress.value = address
                }
            }
        )

        setContent {
            DrawingScreen(
                server = server,
                tvConnected = tvConnected.value,
                tvAddress = tvAddress.value,
                onDrawingViewReady = { drawingView = it }
            )
        }

        server.start()
    }

    override fun onDestroy() {
        server.stop()
        super.onDestroy()
    }
}

private val BgColor = Color(0xFF10131A)
private val PanelColor = Color(0xFF1B202B)
private val AccentColor = Color(0xFFFFC857)
private val MutedColor = Color(0xFF8A93A6)
private val PaperColor = Color(0xFFFFFDF7)

private val BrushColors = listOf(
    "#1E88E5", // blue
    "#E53935", // red
    "#43A047", // green
    "#FB8C00", // orange
    "#8E24AA", // purple
    "#111111"  // black
)

@Composable
private fun DrawingScreen(
    server: MirrorServer,
    tvConnected: Boolean,
    tvAddress: String?,
    onDrawingViewReady: (PhoneDrawingView) -> Unit
) {
    var difficulty by remember { mutableStateOf(Difficulty.EASY) }
    val indices = remember { mutableStateMapOf<Difficulty, Int>() }
    val words = remember(difficulty) { Words.forDifficulty(difficulty) }
    val index = indices[difficulty] ?: 0
    val word = words[index % words.size]
    var colorHex by remember { mutableStateOf(BrushColors.first()) }
    var drawingView by remember { mutableStateOf<PhoneDrawingView?>(null) }
    // Read on each recomposition so a Wi-Fi change shows up without a restart.
    val localAddress = MirrorServer.localAddresses().firstOrNull() ?: "no Wi-Fi address"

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

        // Actions + TV status
        Row(verticalAlignment = Alignment.CenterVertically) {
            ActionButton(
                label = "Next idea",
                primary = true,
                onClick = { indices[difficulty] = (index + 1) % words.size }
            )
            Spacer(Modifier.width(8.dp))
            ActionButton(
                label = "Clear",
                primary = false,
                onClick = { drawingView?.clear() }
            )
            Spacer(Modifier.weight(1f))
            ConnectionBadge(connected = tvConnected, address = tvAddress)
        }

        Spacer(Modifier.height(8.dp))

        // Drawing surface
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(PaperColor)
        ) {
            AndroidView(
                factory = { context ->
                    PhoneDrawingView(context).also { view ->
                        view.setBrushColor(android.graphics.Color.parseColor(colorHex))
                        view.listener = object : PhoneDrawingView.Listener {
                            override fun onStrokeStart(id: Int, x: Float, y: Float, colorHex: String, width: Float) {
                                server.sendLine(Protocol.strokeStart(id, x, y, colorHex, width))
                            }

                            override fun onStrokeMove(id: Int, x: Float, y: Float) {
                                server.sendLine(Protocol.strokeMove(id, x, y))
                            }

                            override fun onStrokeEnd(id: Int) {
                                server.sendLine(Protocol.strokeEnd(id))
                            }

                            override fun onCleared() {
                                server.sendLine(Protocol.clear())
                            }

                            override fun onCanvasShapeChanged(aspect: Float) {
                                server.sendLine(Protocol.shape(aspect))
                            }
                        }
                        drawingView = view
                        onDrawingViewReady(view)
                    }
                },
                update = { view ->
                    view.setBrushColor(android.graphics.Color.parseColor(colorHex))
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(Modifier.height(8.dp))

        // Brush colors + how the TV can find this phone
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrushColors.forEach { hex ->
                PaletteDot(
                    hex = hex,
                    selected = hex == colorHex,
                    onClick = { colorHex = hex }
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "IP $localAddress:${MirrorServer.PORT}",
                color = MutedColor,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
        )
    }
}

@Composable
private fun ConnectionBadge(connected: Boolean, address: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (connected) Color(0xFF43A047) else Color(0xFFFB8C00))
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (connected) "TV connected" else "Waiting for TV…",
            color = if (connected) Color(0xFFB7F0B9) else MutedColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun PaletteDot(hex: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(end = 6.dp)
            .size(30.dp)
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
