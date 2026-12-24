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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class MainActivity : ComponentActivity() {

    private val session: DrawingSession
        get() = (application as GuessturesApp).session

    private var drawingView: PhoneDrawingView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        setContent {
            DrawingScreen(
                session = session,
                onDrawingViewReady = { drawingView = it }
            )
        }
    }

    override fun onDestroy() {
        // The TV connection and the drawing live in the app-wide session, so
        // they survive rotation and a screen that Android closes and
        // recreates (for example while the QR scanner is open).
        drawingView?.let { session.detachView(it) }
        drawingView = null
        // Leave the TV only when the user really leaves the app (Back).
        if (isFinishing) session.endSession()
        super.onDestroy()
    }
}

private val BgColor = Color(0xFF10131A)
private val PanelColor = Color(0xFF1B202B)
private val AccentColor = Color(0xFFFFC857)
private val MutedColor = Color(0xFF8A93A6)
private val ErrorColor = Color(0xFFFFB4A9)

private val BrushColors = listOf(
    "#1E88E5", // blue
    "#E53935", // red
    "#43A047", // green
    "#FB8C00", // orange
    "#8E24AA", // purple
    "#111111", // black
    "#FFFFFF"  // white, for dark and black paper
)

// Background choices: paper, off white, tan, gray, sky blue, dark board,
// black, green chalkboard and blueprint blue.
private val PaperColors = listOf(
    PhoneDrawingView.PAPER_HEX,
    "#F2ECDE",
    "#D2B48C",
    "#B8C0CC",
    "#BFD9E8",
    PhoneDrawingView.DARK_PAPER_HEX,
    "#000000",
    "#1F4033",
    "#0F2D4A"
)

// Pen widths as fractions of the canvas width. Thin is a very fine line.
private val PenWidths = floatArrayOf(0.003f, 0.012f, 0.026f)
private val PenSizeLabels = listOf("Thin", "Medium", "Thick")

private fun isLightColor(hex: String): Boolean {
    val color = android.graphics.Color.parseColor(hex)
    val luminance = 0.299f * android.graphics.Color.red(color) +
        0.587f * android.graphics.Color.green(color) +
        0.114f * android.graphics.Color.blue(color)
    return luminance > 128f
}

private val ideaWordsSaver = listSaver<Array<String>, String>(
    save = { it.toList() },
    restore = { it.toTypedArray() }
)

private fun scannerOptions(): ScanOptions = ScanOptions()
    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
    .setPrompt("Scan the QR code on the TV")
    .setBeepEnabled(false)
    .setOrientationLocked(false)
    .setBarcodeImageEnabled(false)

private data class UpdateDialogState(
    val title: String,
    val message: String,
    val busy: Boolean = false,
    val release: UpdateRelease? = null
)

@Composable
private fun DrawingScreen(
    session: DrawingSession,
    onDrawingViewReady: (PhoneDrawingView) -> Unit
) {
    val context = LocalContext.current
    val connection = session.connection

    val deck = (context.applicationContext as GuessturesApp).wordDeck
    var difficulty by rememberSaveable { mutableStateOf(Difficulty.EASY) }
    // Current random idea for each difficulty, in Difficulty.entries order.
    var ideaWords by rememberSaveable(stateSaver = ideaWordsSaver) {
        mutableStateOf(Difficulty.entries.map { deck.next(it) }.toTypedArray())
    }
    val word = ideaWords[difficulty.ordinal]
    var colorHex by rememberSaveable { mutableStateOf(BrushColors.first()) }
    var eraserMode by rememberSaveable { mutableStateOf(false) }
    var penSizeIndex by rememberSaveable { mutableStateOf(1) }
    var paperHex by rememberSaveable { mutableStateOf(PhoneDrawingView.PAPER_HEX) }
    var drawingView by remember { mutableStateOf<PhoneDrawingView?>(null) }
    var scanMessage by remember { mutableStateOf<String?>(null) }
    var updateDialog by remember { mutableStateOf<UpdateDialogState?>(null) }
    val updater = remember {
        AppUpdater(
            context = context.applicationContext,
            assetName = UPDATE_ASSET,
            listener = object : AppUpdater.Listener {
                override fun onUpdateChecking() {
                    updateDialog = UpdateDialogState("Update", "Checking for updates…", busy = true)
                }

                override fun onUpdateAvailable(release: UpdateRelease, currentVersionName: String) {
                    updateDialog = UpdateDialogState(
                        title = "Update available",
                        message = "New version: ${release.tag}\nYou have: $currentVersionName\n\nDownload it and open the install screen?",
                        release = release
                    )
                }

                override fun onUpdateUpToDate(currentVersionName: String) {
                    updateDialog = UpdateDialogState("Update", "You have the newest version ($currentVersionName).")
                }

                override fun onUpdateDownloading(release: UpdateRelease) {
                    updateDialog = UpdateDialogState("Update", "Downloading ${release.tag}…", busy = true)
                }

                override fun onUpdateInstalling() {
                    updateDialog = null
                }

                override fun onUpdateNeedsPermission(message: String) {
                    updateDialog = UpdateDialogState("Update", message)
                }

                override fun onUpdateError(message: String) {
                    updateDialog = UpdateDialogState("Update", message)
                }
            }
        )
    }
    DisposableEffect(updater) { onDispose { updater.shutdown() } }

    // Tell a connected TV when the paper color changes. Replays send it too.
    LaunchedEffect(paperHex) {
        connection.sendLine(Protocol.background(paperHex))
    }

    // Result of the QR scanner (zxing-android-embedded).
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            val endpoint = Pairing.parse(contents)
            if (endpoint == null) {
                scanMessage = "That QR code is not a Guesstures TV code."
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

    val newWord: () -> Unit = {
        val next = ideaWords.copyOf()
        next[difficulty.ordinal] = deck.next(difficulty, avoid = ideaWords[difficulty.ordinal])
        ideaWords = next
    }
    val checkForUpdates: () -> Unit = { updater.check() }
    val undo: () -> Unit = { drawingView?.undo() }
    val toggleEraser: () -> Unit = { eraserMode = !eraserMode }
    val clear: () -> Unit = { drawingView?.clear() }
    val selectColor: (String) -> Unit = { hex ->
        colorHex = hex
        eraserMode = false
    }
    val selectPaper: (String) -> Unit = { hex -> paperHex = hex }
    val invertPaper: () -> Unit = {
        paperHex = if (isLightColor(paperHex)) {
            PhoneDrawingView.DARK_PAPER_HEX
        } else {
            PhoneDrawingView.PAPER_HEX
        }
    }
    val penWidth = PenWidths[penSizeIndex.coerceIn(0, PenWidths.lastIndex)]
    val onViewReady: (PhoneDrawingView) -> Unit = { view ->
        drawingView = view
        onDrawingViewReady(view)
    }
    val message = scanMessage ?: session.message

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(BgColor)
            .systemBarsPadding()
    ) {
        if (maxWidth > maxHeight) {
            // Landscape: controls on the left, a tall canvas on the right.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.36f)
                        .fillMaxHeight()
                ) {
                    // Main controls stay fixed at the top, so "New word",
                    // Undo, Erase, Clear and the colors never scroll out of
                    // view on short phone screens.
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 27.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        DifficultySelector(
                            selected = difficulty,
                            onSelect = { difficulty = it },
                            compact = true
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ActionButton(
                                label = "New word",
                                primary = true,
                                onClick = newWord,
                                modifier = Modifier.weight(1f),
                                compact = true,
                                fill = true
                            )
                            ActionButton(
                                label = "Undo",
                                primary = false,
                                onClick = undo,
                                modifier = Modifier.weight(1f),
                                compact = true,
                                fill = true
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ActionButton(
                                label = if (eraserMode) "Erasing" else "Erase",
                                primary = eraserMode,
                                onClick = toggleEraser,
                                modifier = Modifier.weight(1f),
                                compact = true,
                                fill = true
                            )
                            ActionButton(
                                label = "Clear",
                                primary = false,
                                onClick = clear,
                                modifier = Modifier.weight(1f),
                                compact = true,
                                fill = true
                            )
                        }
                    }
                    // Colors, pen size, paper, connection and update scroll
                    // when the screen is too short for them.
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = 6.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BrushPaletteRow(
                            colorHex = colorHex,
                            eraserMode = eraserMode,
                            onColor = selectColor,
                            tvConnected = session.tvConnected,
                            showStatus = false
                        )
                        PenSizeSelector(
                            selectedIndex = penSizeIndex,
                            onSelect = { penSizeIndex = it },
                            compact = true
                        )
                        BackgroundSelector(
                            paperHex = paperHex,
                            onSelect = selectPaper,
                            onInvert = invertPaper
                        )
                        ConnectionRow(
                            tvConnected = session.tvConnected,
                            onScan = startScan,
                            compact = true
                        )
                        MessageLine(text = message)
                        ActionButton(
                            label = "Update app",
                            primary = false,
                            onClick = checkForUpdates,
                            modifier = Modifier.fillMaxWidth(),
                            compact = true,
                            fill = true
                        )
                    }
                }
                DrawingCanvas(
                    modifier = Modifier
                        .weight(0.64f)
                        .fillMaxHeight(),
                    session = session,
                    colorHex = colorHex,
                    eraserMode = eraserMode,
                    paperHex = paperHex,
                    penWidth = penWidth,
                    onViewReady = onViewReady
                )
            }
        } else {
            // Portrait: stacked layout.
            Column(
                modifier = Modifier
                    .fillMaxSize()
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
                    ActionButton(label = "New word", primary = true, onClick = newWord)
                    ActionButton(label = "Undo", primary = false, onClick = undo)
                    ActionButton(
                        label = if (eraserMode) "Erasing" else "Erase",
                        primary = eraserMode,
                        onClick = toggleEraser
                    )
                    ActionButton(label = "Clear", primary = false, onClick = clear)
                }

                Spacer(Modifier.height(8.dp))

                // TV connection: scan the QR code shown on the TV
                ConnectionRow(tvConnected = session.tvConnected, onScan = startScan)
                MessageLine(
                    text = message,
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .fillMaxWidth()
                )

                ActionButton(
                    label = "Update app",
                    primary = false,
                    onClick = checkForUpdates,
                    modifier = Modifier.fillMaxWidth(),
                    compact = true,
                    fill = true
                )

                // Drawing surface
                DrawingCanvas(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    session = session,
                    colorHex = colorHex,
                    eraserMode = eraserMode,
                    paperHex = paperHex,
                    penWidth = penWidth,
                    onViewReady = onViewReady
                )

                Spacer(Modifier.height(8.dp))

                // Brush colors
                BrushPaletteRow(
                    colorHex = colorHex,
                    eraserMode = eraserMode,
                    onColor = selectColor,
                    tvConnected = session.tvConnected,
                    showStatus = true
                )

                Spacer(Modifier.height(6.dp))

                // Paper color and invert
                BackgroundSelector(
                    paperHex = paperHex,
                    onSelect = selectPaper,
                    onInvert = invertPaper
                )

                Spacer(Modifier.height(6.dp))

                // Pen size
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Pen size",
                        color = MutedColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(6.dp))
                    PenSizeSelector(
                        selectedIndex = penSizeIndex,
                        onSelect = { penSizeIndex = it },
                        compact = true
                    )
                }
            }
        }
    }

    updateDialog?.let { dialog ->
        AlertDialog(
            onDismissRequest = { if (!dialog.busy) updateDialog = null },
            title = { Text(dialog.title) },
            text = { Text(dialog.message) },
            confirmButton = {
                when {
                    dialog.release != null -> TextButton(onClick = {
                        val release = dialog.release
                        updateDialog = null
                        updater.downloadAndInstall(release)
                    }) {
                        Text("Download and install")
                    }

                    !dialog.busy -> TextButton(onClick = { updateDialog = null }) {
                        Text("OK")
                    }
                }
            },
            dismissButton = {
                if (dialog.release != null) {
                    TextButton(onClick = { updateDialog = null }) { Text("Later") }
                }
            }
        )
    }
}

@Composable
private fun DrawingCanvas(
    modifier: Modifier,
    session: DrawingSession,
    colorHex: String,
    eraserMode: Boolean,
    paperHex: String,
    penWidth: Float,
    onViewReady: (PhoneDrawingView) -> Unit
) {
    val connection = session.connection
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(android.graphics.Color.parseColor(paperHex)))
    ) {
        AndroidView(
            factory = { ctx ->
                PhoneDrawingView(ctx).also { view ->
                    view.setBrushColor(android.graphics.Color.parseColor(colorHex))
                    view.setEraser(eraserMode)
                    view.setPaperColor(paperHex)
                    view.brushWidth = penWidth
                    view.listener = object : PhoneDrawingView.Listener {
                        override fun onStrokeStart(id: Int, x: Float, y: Float, colorHex: String, width: Float, eraser: Boolean) {
                            connection.sendLine(Protocol.strokeStart(id, x, y, colorHex, width, eraser))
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
                    // Restore the drawing kept from the old canvas, if any.
                    session.attachView(view)
                    onViewReady(view)
                }
            },
            update = { view ->
                view.setBrushColor(android.graphics.Color.parseColor(colorHex))
                view.setEraser(eraserMode)
                view.setPaperColor(paperHex)
                view.brushWidth = penWidth
            },
            onRelease = { view ->
                // Keep the drawing when this canvas goes away (rotation,
                // layout switch, screen recreation).
                session.detachView(view)
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun ConnectionRow(
    tvConnected: Boolean,
    onScan: () -> Unit,
    compact: Boolean = false
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ConnectionBadge(connected = tvConnected)
        Spacer(Modifier.weight(1f))
        ActionButton(
            label = "Scan QR",
            primary = !tvConnected,
            onClick = onScan,
            compact = compact
        )
    }
}

@Composable
private fun MessageLine(
    text: String?,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    Text(
        text = text.orEmpty(),
        color = ErrorColor,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.height(17.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrushPaletteRow(
    colorHex: String,
    eraserMode: Boolean,
    onColor: (String) -> Unit,
    tvConnected: Boolean,
    showStatus: Boolean
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // FlowRow lets the dots wrap to a second row in a narrow column.
        FlowRow(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BrushColors.forEach { hex ->
                PaletteDot(
                    hex = hex,
                    selected = !eraserMode && hex == colorHex,
                    dimmed = eraserMode,
                    size = 26.dp,
                    onClick = { onColor(hex) }
                )
            }
        }
        if (showStatus) {
            Spacer(Modifier.width(6.dp))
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
    onSelect: (Difficulty) -> Unit,
    compact: Boolean = false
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
                    fontSize = if (compact) 12.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(
                        horizontal = if (compact) 9.dp else 10.dp,
                        vertical = if (compact) 7.dp else 8.dp
                    )
                )
            }
        }
    }
}

@Composable
private fun PenSizeSelector(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    compact: Boolean = false
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PenSizeLabels.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            Surface(
                onClick = { onSelect(index) },
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) AccentColor else PanelColor
            ) {
                Text(
                    text = label,
                    color = if (isSelected) Color(0xFF10131A) else Color.White,
                    fontSize = if (compact) 11.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(
                        horizontal = if (compact) 7.dp else 10.dp,
                        vertical = if (compact) 6.dp else 8.dp
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackgroundSelector(
    paperHex: String,
    onSelect: (String) -> Unit,
    onInvert: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "Paper",
            color = MutedColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.width(4.dp))
        // FlowRow lets the swatches wrap to a second row when the column is
        // narrow, for example in landscape on a phone.
        FlowRow(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            PaperColors.forEach { hex ->
                PaletteDot(
                    hex = hex,
                    selected = hex.equals(paperHex, ignoreCase = true),
                    dimmed = false,
                    size = 20.dp,
                    onClick = { onSelect(hex) }
                )
            }
        }
        Spacer(Modifier.width(2.dp))
        ActionButton(
            label = "Invert",
            primary = false,
            onClick = onInvert,
            compact = true
        )
    }
}

@Composable
private fun ActionButton(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    fill: Boolean = false
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (primary) AccentColor else PanelColor,
        modifier = modifier
    ) {
        Text(
            text = label,
            color = if (primary) Color(0xFF10131A) else Color.White,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = FontWeight.Bold,
            textAlign = if (fill) TextAlign.Center else TextAlign.Start,
            maxLines = 1,
            modifier = Modifier
                .then(if (fill) Modifier.fillMaxWidth() else Modifier)
                .padding(horizontal = 10.dp, vertical = if (compact) 8.dp else 9.dp)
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
    onClick: () -> Unit,
    size: Dp = 28.dp
) {
    Box(
        modifier = Modifier
            .padding(end = 4.dp)
            .size(size)
            .alpha(if (dimmed) 0.35f else 1f)
            .clip(CircleShape)
            .background(Color(android.graphics.Color.parseColor(hex)))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) AccentColor else Color(0x33FFFFFF),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}
