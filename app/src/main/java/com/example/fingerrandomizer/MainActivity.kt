package com.example.fingerrandomizer

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import kotlin.random.Random

import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.*

// --- CONSTANTS ---
object AppConstants {
    val CyanAccent = Color(0xFF00F2FF)
    val VibrantColors = listOf(
        Color(0xFFFF3D00), Color(0xFF00E676), Color(0xFF2979FF),
        Color(0xFFFFEA00), Color(0xFFD500F9), Color(0xFF00E5FF), Color(0xFFFF1744),
        Color(0xFFBA68C8), Color(0xFFFF8A65), Color(0xFF90A4AE)
    )
    const val RESET_ANIMATION_MS = 1500
    const val COUNTDOWN_START = 3
    const val MIN_SPIN_COUNT = 18
    const val TYPICAL_MAX_FINGERS = 10

    fun colorForIndex(index: Int): Color {
        return if (index < VibrantColors.size) {
            VibrantColors[index]
        } else {
            val hue = ((index - VibrantColors.size) * 137.508f + 25f) % 360f
            Color.hsv(hue, 0.9f, 1.0f)
        }
    }
}

enum class Mode(val label: String, val icon: ImageVector) {
    PICK_WINNER("Winner", Icons.Default.EmojiEvents),
    GROUPS("Groups", Icons.Default.Groups),
    RANK("Rank", Icons.Default.FormatListNumbered),
    PAIRS("Pairs", Icons.Default.People)
}

data class FingerInfo(
    val id: PointerId,
    val position: Offset,
    val color: Color,
    val label: String = "",
    val isRevealed: Boolean = false,
    val isWinner: Boolean = false,
    val isHighlighted: Boolean = false,
    val group: Int = -1,
    val pairedWith: PointerId? = null,
    val breatheOffset: Float = Random.nextFloat() * 2f * PI.toFloat()
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color.Black,
                    surface = Color(0xFF121212),
                    primary = AppConstants.CyanAccent
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
                    FingerFingerApp()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FingerFingerApp() {
    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }
    
    // --- AUDIO SYSTEM ---
    val soundPool = remember {
        SoundPool.Builder()
            .setMaxStreams(5)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            .build()
    }

    // Sound IDs (Placeholders for res/raw/ filenames)
    // To use real sounds, add tick.wav, reveal.wav, etc. to res/raw
    val soundIds = remember { mutableMapOf<String, Int>() }
    LaunchedEffect(Unit) {
        val tickId = context.resources.getIdentifier("tick", "raw", context.packageName)
        val revealId = context.resources.getIdentifier("reveal", "raw", context.packageName)
        val touchId = context.resources.getIdentifier("touch", "raw", context.packageName)
        
        if (tickId != 0) soundIds["tick"] = soundPool.load(context, tickId, 1)
        if (revealId != 0) soundIds["reveal"] = soundPool.load(context, revealId, 1)
        if (touchId != 0) soundIds["touch"] = soundPool.load(context, touchId, 1)
    }
    
    DisposableEffect(Unit) { onDispose { soundPool.release() } }

    fun playSound(name: String, volume: Float = 0.5f) {
        soundIds[name]?.let { id ->
            soundPool.play(id, volume, volume, 1, 0, 1f)
        }
    }

    // --- STATE ---
    var mode by remember { mutableStateOf(settingsManager.getMode()) }
    var groupCount by remember { mutableIntStateOf(settingsManager.getGroupCount()) }
    var animationsEnabled by remember { mutableStateOf(settingsManager.getAnimationsEnabled()) }
    var showMenu by remember { mutableStateOf(false) }

    // Persistence Effects
    LaunchedEffect(mode) { settingsManager.saveMode(mode) }
    LaunchedEffect(groupCount) { settingsManager.saveGroupCount(groupCount) }
    LaunchedEffect(animationsEnabled) { settingsManager.saveAnimationsEnabled(animationsEnabled) }
    
    val fingers = remember { mutableStateMapOf<PointerId, FingerInfo>() }
    val physicalTouchIds = remember { mutableStateListOf<PointerId>() }
    val entranceScales = remember { mutableStateMapOf<PointerId, Animatable<Float, AnimationVector1D>>() }
    
    var resultReady by remember { mutableStateOf(false) }
    var revealInProgress by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var waitForAllLifted by remember { mutableStateOf(false) }
    var touchAlertMessage by remember { mutableStateOf<String?>(null) }
    var settledFingerCount by remember { mutableIntStateOf(0) }

    // Undo State
    val lastFingers = remember { mutableStateMapOf<PointerId, FingerInfo>() }
    var canUndo by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    // --- ANIMATIONS ---
    val targetRadius = when {
        fingers.size <= 3 -> 72.dp
        fingers.size <= 6 -> 60.dp
        else -> 48.dp
    }
    val animatedRadius by animateDpAsState(
        targetValue = targetRadius,
        animationSpec = if (animationsEnabled) spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow) else snap(),
        label = "radius"
    )

    val shakeOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val explosionAlpha = remember { Animatable(0f) }
    val explosionScale = remember { Animatable(0f) }
    var explosionPos by remember { mutableStateOf(Offset.Zero) }
    var explosionColor by remember { mutableStateOf(Color.White) }
    
    val infiniteTransition = rememberInfiniteTransition(label = "bg")
    val bgTime by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 1000f,
        animationSpec = infiniteRepeatable(tween(50000, easing = LinearEasing)), label = "time"
    )
    val resetPulse by infiniteTransition.animateFloat(
        initialValue = 0.2f, targetValue = 0.5f,
        animationSpec = infiniteRepeatable(tween(AppConstants.RESET_ANIMATION_MS, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "resetPulse"
    )
    val breatheTime by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 2f * PI.toFloat(),
        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "breatheTime"
    )
    val winnerPulse by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearOutSlowInEasing)), label = "winnerPulse"
    )
    val lineFlowPhase by infiniteTransition.animateFloat(
        initialValue = 0f, targetValue = 100f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "lineFlow"
    )
    val winnerSweep by infiniteTransition.animateFloat(
        initialValue = -1f, targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "winnerSweep"
    )
    
    val syncPulse = remember { Animatable(0f) }

    // --- HELPER FUNCTIONS ---
    fun triggerSyncPulse(type: HapticFeedbackType = HapticFeedbackType.LongPress) {
        haptic.performHapticFeedback(type)
        if (type == HapticFeedbackType.TextHandleMove) {
            playSound("tick", volume = 0.3f)
        } else {
            playSound("tick", volume = 0.6f)
        }
        if (animationsEnabled) {
            scope.launch {
                syncPulse.snapTo(1f)
                syncPulse.animateTo(0f, animationSpec = tween(400))
            }
        }
    }

    fun resetApp() {
        if (resultReady) {
            lastFingers.clear()
            fingers.forEach { (id, info) -> lastFingers[id] = info }
            canUndo = true
        }
        waitForAllLifted = physicalTouchIds.isNotEmpty()
        fingers.clear()
        entranceScales.clear()
        settledFingerCount = 0
        resultReady = false
        revealInProgress = false
        countdown = 0
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun undoReset() {
        if (!canUndo) return
        fingers.clear()
        lastFingers.forEach { (id, info) -> 
            fingers[id] = info
            val anim = Animatable(1f)
            entranceScales[id] = anim
        }
        resultReady = true
        canUndo = false
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun triggerExplosion(pos: Offset, color: Color, size: Float = 6f) {
        explosionPos = pos
        explosionColor = color
        playSound("reveal", volume = 0.8f)
        if (!animationsEnabled) return // Skip visual explosion if disabled
        scope.launch {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            launch {
                repeat(4) {
                    val intensity = 15f
                    shakeOffset.snapTo(Offset((Random.nextFloat() - 0.5f) * intensity, (Random.nextFloat() - 0.5f) * intensity))
                    delay(30)
                }
                shakeOffset.animateTo(Offset.Zero)
            }
            launch {
                explosionAlpha.snapTo(1f)
                explosionAlpha.animateTo(0f, animationSpec = tween(1000, easing = LinearOutSlowInEasing))
            }
            launch {
                explosionScale.snapTo(0.5f)
                explosionScale.animateTo(size, animationSpec = tween(1000, easing = LinearOutSlowInEasing))
            }
        }
    }

    // Auto-dismiss transient hardware/palm-rejection alert
    LaunchedEffect(touchAlertMessage) {
        if (touchAlertMessage != null) {
            delay(3000)
            touchAlertMessage = null
        }
    }

    // Debounce brief multi-touch digitizer flickers when 2+ fingers are on screen
    LaunchedEffect(fingers.size, resultReady, revealInProgress) {
        if (resultReady || revealInProgress) return@LaunchedEffect
        val currentSize = fingers.size
        if (currentSize <= 1) {
            settledFingerCount = currentSize
        } else {
            delay(120)
            settledFingerCount = fingers.size
        }
    }

    // --- SELECTION LOGIC ---
    LaunchedEffect(settledFingerCount, resultReady) {
        if (resultReady || revealInProgress) return@LaunchedEffect
        
        if (settledFingerCount > 1 && fingers.size > 1) {
            countdown = AppConstants.COUNTDOWN_START
            while (countdown > 0) {
                val remainingDelay = when (countdown) {
                    3 -> { triggerSyncPulse(); 1000L }
                    2 -> { triggerSyncPulse(); delay(150); triggerSyncPulse(); 850L }
                    1 -> { repeat(3) { triggerSyncPulse(); delay(100) }; 700L }
                    else -> 1000L
                }
                delay(remainingDelay)
                countdown--
                if (fingers.size <= 1) {
                    countdown = 0
                    return@LaunchedEffect
                }
            }

            val ids = fingers.keys.toList()
            if (ids.size <= 1) {
                countdown = 0
                return@LaunchedEffect
            }
            
            revealInProgress = true
            canUndo = false // New game has officially started, invalidate previous undo
            val revealStepDelayMs = if (ids.size > 6) (600L * 6 / ids.size).coerceAtLeast(220L) else 600L
            
            when (mode) {
                Mode.PICK_WINNER -> {
                    val winnerId = SelectionLogic.pickWinner(ids)
                    val highlightSequence = mutableListOf<PointerId>()
                    val spinCount = (ids.size * 3).coerceAtLeast(AppConstants.MIN_SPIN_COUNT)
                    
                    repeat(spinCount - 1) {
                        val lastId = highlightSequence.lastOrNull()
                        var nextId = ids.random()
                        while (nextId == lastId && ids.size > 1) nextId = ids.random()
                        highlightSequence.add(nextId)
                    }
                    if (ids.size > 1 && highlightSequence.last() == winnerId) {
                        highlightSequence[highlightSequence.size - 1] = ids.filter { it != winnerId }.random()
                    }
                    highlightSequence.add(winnerId)
                    
                    highlightSequence.forEachIndexed { index, randomId ->
                        ids.forEach { id -> fingers[id] = fingers[id]!!.copy(isHighlighted = id == randomId) }
                        triggerSyncPulse(HapticFeedbackType.TextHandleMove)
                        if (animationsEnabled) {
                            val progress = index.toFloat() / (highlightSequence.size - 1)
                            delay(60L + (progress * progress * progress * 800L).toLong())
                        }
                    }
                    
                    val winnerColor = fingers[winnerId]!!.color
                    ids.forEach { id ->
                        fingers[id] = fingers[id]!!.copy(
                            color = if (id == winnerId) winnerColor else Color.DarkGray,
                            isWinner = id == winnerId,
                            isHighlighted = false,
                            isRevealed = id == winnerId
                        )
                    }
                    triggerExplosion(fingers[winnerId]!!.position, winnerColor, size = 10f)
                    scope.launch { repeat(3) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); delay(100) } }
                    if (animationsEnabled) delay(600)
                }
                Mode.GROUPS -> {
                    val groupAssignments = SelectionLogic.assignGroups(ids, groupCount)
                    groupAssignments.forEach { (id, group) ->
                        fingers[id] = fingers[id]!!.copy(
                            color = AppConstants.colorForIndex(group - 1),
                            label = group.toString(), group = group
                        )
                    }
                    for (g in 1..groupCount) {
                        val groupFingers = fingers.values.filter { it.group == g }
                        if (groupFingers.isNotEmpty()) {
                            groupFingers.forEach { f -> fingers[f.id] = fingers[f.id]!!.copy(isRevealed = true) }
                            val avgX = groupFingers.map { it.position.x }.average().toFloat()
                            val avgY = groupFingers.map { it.position.y }.average().toFloat()
                            triggerExplosion(Offset(avgX, avgY), AppConstants.colorForIndex(g - 1), size = 8f)
                            if (animationsEnabled) delay(revealStepDelayMs)
                        }
                    }
                    if (animationsEnabled) delay(400)
                }
                Mode.RANK -> {
                    val rankAssignments = SelectionLogic.assignRanks(ids)
                    rankAssignments.entries.sortedByDescending { it.value }.forEach { (id, rank) ->
                        fingers[id] = fingers[id]!!.copy(
                            label = rank.toString(), 
                            isRevealed = true
                        )
                        triggerExplosion(fingers[id]!!.position, fingers[id]!!.color, size = 4f)
                        if (animationsEnabled) delay(revealStepDelayMs)
                    }
                }
                Mode.PAIRS -> {
                    val (pairedIds, loneId) = SelectionLogic.assignPairs(ids)

                    pairedIds.forEachIndexed { index, (id1, id2) ->
                        val pairColor = AppConstants.colorForIndex(index)
                        fingers[id1] = fingers[id1]!!.copy(pairedWith = id2, color = pairColor)
                        fingers[id2] = fingers[id2]!!.copy(pairedWith = id1, color = pairColor)
                    }
                    if (loneId != null) fingers[loneId] = fingers[loneId]!!.copy(color = Color.Gray, label = "?")

                    pairedIds.forEach { (id1, id2) ->
                        fingers[id1] = fingers[id1]!!.copy(isRevealed = true)
                        fingers[id2] = fingers[id2]!!.copy(isRevealed = true)
                        val midPoint = Offset((fingers[id1]!!.position.x + fingers[id2]!!.position.x) / 2f, (fingers[id1]!!.position.y + fingers[id2]!!.position.y) / 2f)
                        triggerExplosion(midPoint, fingers[id1]!!.color, size = 7f)
                        if (animationsEnabled) delay(revealStepDelayMs)
                    }
                    if (loneId != null) {
                        fingers[loneId] = fingers[loneId]!!.copy(isRevealed = true)
                        triggerExplosion(fingers[loneId]!!.position, Color.Gray, size = 3f)
                    }
                }
            }
            resultReady = true
            revealInProgress = false
        } else {
            countdown = 0
        }
    }

    if (resultReady || revealInProgress) BackHandler { resetApp() }

    // --- UI LAYOUT ---
    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(shakeOffset.value.x.roundToInt(), shakeOffset.value.y.roundToInt()) }
    ) {
        val density = LocalDensity.current
        
        // Touch Input Surface
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val activePressedIds = event.changes.asSequence()
                                .filter { it.pressed }
                                .map { it.id }
                                .toSet()
                            val releasedSimultaneously = event.changes.count { it.previousPressed && !it.pressed }
                            if (activePressedIds.isEmpty() && releasedSimultaneously >= 3 && !resultReady && !revealInProgress && !waitForAllLifted) {
                                touchAlertMessage = "Touch limit or palm rejection hit — lift fingers & try again"
                            }

                            event.changes.forEach { change ->
                                if (change.pressed) {
                                    if (change.id !in physicalTouchIds) {
                                        physicalTouchIds.add(change.id)
                                        if (!resultReady && !revealInProgress && !waitForAllLifted) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            playSound("touch", volume = 0.4f)
                                        }
                                    }
                                } else {
                                    physicalTouchIds.remove(change.id)
                                }
                            }
                            physicalTouchIds.removeAll { it !in activePressedIds }

                            if (waitForAllLifted) {
                                if (activePressedIds.isEmpty()) {
                                    waitForAllLifted = false
                                }
                                continue
                            }

                            if (resultReady) {
                                if (event.changes.any { it.pressed && !it.previousPressed }) {
                                    resetApp()
                                }
                            } else if (!revealInProgress) {
                                // Remove any stale/dropped pointer IDs so ghost fingers can never stick
                                val staleIds = fingers.keys.filter { it !in activePressedIds }
                                staleIds.forEach { id ->
                                    fingers.remove(id)
                                    entranceScales.remove(id)
                                }

                                event.changes.forEach { change ->
                                    if (change.pressed) {
                                        if (touchAlertMessage != null) touchAlertMessage = null
                                        if (!fingers.containsKey(change.id)) {
                                            val usedColors = fingers.values.map { it.color }.toSet()
                                            var colorIdx = 0
                                            var color = AppConstants.colorForIndex(colorIdx)
                                            while (color in usedColors) {
                                                colorIdx++
                                                color = AppConstants.colorForIndex(colorIdx)
                                            }
                                            fingers[change.id] = FingerInfo(change.id, change.position, color)
                                            val anim = Animatable(if (animationsEnabled) 0f else 1f)
                                            entranceScales[change.id] = anim
                                            if (animationsEnabled) {
                                                scope.launch { anim.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy)) }
                                            }
                                        } else {
                                            fingers[change.id] = fingers[change.id]!!.copy(position = change.position)
                                        }
                                    } else {
                                        fingers.remove(change.id)
                                        entranceScales.remove(change.id)
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Background Grid
                val rows = 15
                val cols = 8
                for (r in 0..rows) {
                    for (c in 0..cols) {
                        val basePosX = (c * size.width / cols)
                        val basePosY = (r * size.height / rows + bgTime * 20f) % size.height
                        var drawPos = Offset(basePosX, basePosY)
                        
                        var closestFingerColor = Color.LightGray
                        val minDistanceForColor = 300.dp.toPx()
                        var closestDist = Float.MAX_VALUE

                        fingers.values.forEach { finger ->
                            val dx = drawPos.x - finger.position.x
                            val dy = drawPos.y - finger.position.y
                            val distSq = dx*dx + dy*dy
                            val minDist = 150.dp.toPx()
                            if (distSq < minDist * minDist) {
                                val dist = sqrt(distSq)
                                drawPos += Offset(dx / dist * (1f - dist / minDist) * 40.dp.toPx(), dy / dist * (1f - dist / minDist) * 40.dp.toPx())
                            }
                            
                            val dist = sqrt(distSq)
                            if (dist < minDistanceForColor && dist < closestDist) {
                                closestDist = dist
                                val mix = 1f - (dist / minDistanceForColor)
                                closestFingerColor = Color(
                                    lerp(Color.LightGray.red, finger.color.red, mix),
                                    lerp(Color.LightGray.green, finger.color.green, mix),
                                    lerp(Color.LightGray.blue, finger.color.blue, mix),
                                    lerp(0.45f, 0.8f, mix)
                                )
                            }
                        }
                        drawCircle(color = closestFingerColor, radius = 3.5f, center = drawPos, alpha = if (resultReady) resetPulse + 0.1f else closestFingerColor.alpha)
                    }
                }

                // Explosion Effect
                if (explosionAlpha.value > 0f) {
                    val radius = (120.dp.toPx() * explosionScale.value).coerceAtLeast(1f)
                    drawCircle(brush = Brush.radialGradient(colors = listOf(explosionColor.copy(alpha = 0.7f * explosionAlpha.value), Color.Transparent), center = explosionPos, radius = radius), center = explosionPos, radius = radius)
                    drawCircle(color = explosionColor.copy(alpha = 0.9f * explosionAlpha.value), radius = (90.dp.toPx() * explosionScale.value).coerceAtLeast(1f), center = explosionPos, style = Stroke(width = 8.dp.toPx() * explosionAlpha.value))
                }

                val baseR = animatedRadius.toPx()
                val extraGlowDp = (300f / (1f + (fingers.size - 4).coerceAtLeast(0) * 0.22f)).coerceAtLeast(90f).dp
                val glowR = baseR + extraGlowDp.toPx() // Scale down overlap as finger count grows
                val glowDensityAttenuation = (1f / sqrt((fingers.size / 4f).coerceAtLeast(1f))).coerceIn(0.42f, 1f)

                fingers.values.forEach { finger ->
                    val color = if (revealInProgress || resultReady) (if (finger.isRevealed || finger.isHighlighted) finger.color else Color.DarkGray) else finger.color
                    val scale = ((entranceScales[finger.id]?.value ?: 1f) * (if (finger.isHighlighted) 1.3f else 1.0f)).coerceAtLeast(0.01f)
                    val breathe = (sin(breatheTime + finger.breatheOffset) + 1f) / 2f
                    val pulse = 1f + (syncPulse.value * 0.4f)
                    val currentScale = scale * (if (finger.isHighlighted) pulse else 1f)
                    
                    // --- PHYSICALLY BASED ATMOSPHERIC GLOW ---
                    // Peak intensity is soft, tail is long
                    val glowAlpha = (if (resultReady) 0.45f else 0.3f) * (0.2f + breathe * 0.8f) * glowDensityAttenuation
                    val edgeStop = baseR / glowR
                    
                    drawCircle(
                        brush = Brush.radialGradient(
                            // Smooth ramp up from inside the core
                            (edgeStop * 0.4f) to color.copy(alpha = 0f), 
                            (edgeStop * 0.8f) to color.copy(alpha = glowAlpha * 0.5f), 
                            edgeStop to color.copy(alpha = glowAlpha),
                            
                            // Inverse-Quartic Falloff (Super Smooth)
                            (edgeStop + (1f - edgeStop) * 0.1f) to color.copy(alpha = glowAlpha * 0.65f),
                            (edgeStop + (1f - edgeStop) * 0.25f) to color.copy(alpha = glowAlpha * 0.35f),
                            (edgeStop + (1f - edgeStop) * 0.5f) to color.copy(alpha = glowAlpha * 0.1f),
                            (edgeStop + (1f - edgeStop) * 0.8f) to color.copy(alpha = glowAlpha * 0.02f),
                            1.0f to Color.Transparent,
                            center = finger.position,
                            radius = glowR * currentScale
                        ),
                        center = finger.position,
                        radius = glowR * currentScale,
                        blendMode = BlendMode.Plus
                    )

                    // --- ENERGY CORE (with integrated breathing) ---
                    val baseCoreAlpha = if (resultReady && !finger.isRevealed && mode == Mode.PICK_WINNER) 0.2f else 0.8f
                    val animatedCoreAlpha = baseCoreAlpha * (0.9f + breathe * 0.1f)
                    val inner = Color.White.copy(alpha = animatedCoreAlpha)
                    
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to inner, 
                            0.3f to inner.copy(alpha = animatedCoreAlpha * 0.7f), 
                            1.0f to color.copy(alpha = animatedCoreAlpha), 
                            center = finger.position, 
                            radius = baseR * currentScale
                        ),
                        center = finger.position, 
                        radius = baseR * currentScale
                    )
                    
                    // Winner Sweep
                    if (resultReady && finger.isWinner) {
                        drawCircle(brush = Brush.linearGradient(colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.3f), Color.Transparent), start = Offset(finger.position.x + (winnerSweep - 1f) * 100.dp.toPx(), finger.position.y - 100.dp.toPx()), end = Offset(finger.position.x + winnerSweep * 100.dp.toPx(), finger.position.y + 100.dp.toPx())), center = finger.position, radius = baseR * currentScale)
                        drawCircle(color = finger.color.copy(alpha = 0.4f * (1f - winnerPulse)), center = finger.position, radius = baseR + (40.dp.toPx() * winnerPulse), style = Stroke(width = 2.dp.toPx()))
                    }

                    // Links
                    if ((resultReady || revealInProgress) && finger.isRevealed) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(40f, 20f), lineFlowPhase)
                        if (mode == Mode.PAIRS && finger.pairedWith != null) {
                            fingers[finger.pairedWith]?.let { if (it.isRevealed) drawLine(color = finger.color.copy(alpha = 0.35f), start = finger.position, end = it.position, strokeWidth = 2.dp.toPx(), pathEffect = dash, cap = StrokeCap.Round) }
                        } else if (mode == Mode.GROUPS && finger.group != -1) {
                            fingers.values.forEach { if (it.id != finger.id && it.group == finger.group && it.isRevealed) drawLine(color = finger.color.copy(alpha = 0.2f), start = finger.position, end = it.position, strokeWidth = 1.5.dp.toPx(), pathEffect = dash, cap = StrokeCap.Round) }
                        }
                    }
                }
            }
            
            // Labels
            fingers.values.forEach { finger ->
                if ((resultReady || revealInProgress) && finger.isRevealed && finger.label.isNotEmpty()) {
                    val showFloating = physicalTouchIds.isNotEmpty()
                    val x = with(density) { finger.position.x.toDp() } - 40.dp
                    val y = with(density) { if (showFloating) (if (finger.position.y < 450) finger.position.y.toDp() + 64.dp else finger.position.y.toDp() - 100.dp) else finger.position.y.toDp() - 24.dp }
                    val scale by animateFloatAsState(targetValue = if (finger.isRevealed) 1f else 0f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "labelPop")
                    
                    Text(
                        text = finger.label, color = Color.White,
                        style = TextStyle(fontSize = (if (showFloating) 38.sp else 42.sp * scale), fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, shadow = Shadow(color = Color.Black.copy(alpha = 0.5f), offset = Offset(0f, 4f), blurRadius = 8f)),
                        modifier = Modifier.offset(x = x, y = y).width(80.dp)
                    )
                }
            }
        }

        // Overlays
        val activeAlert = when {
            fingers.size > AppConstants.TYPICAL_MAX_FINGERS && !resultReady ->
                "${fingers.size} fingers — >10 may glitch on most screens"
            fingers.size == AppConstants.TYPICAL_MAX_FINGERS && !resultReady && !revealInProgress ->
                "10 fingers (max for most touchscreens)"
            else -> touchAlertMessage
        }
        if (activeAlert != null) {
            val isWarning = fingers.size > AppConstants.TYPICAL_MAX_FINGERS || touchAlertMessage != null
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 116.dp, start = 24.dp, end = 24.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC1E1E1E))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isWarning) Icons.Default.Warning else Icons.Default.Info,
                    contentDescription = null,
                    tint = if (isWarning) Color(0xFFFFB300) else AppConstants.CyanAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = activeAlert,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (countdown > 0 && !resultReady && !revealInProgress) {
            val countScale by animateFloatAsState(targetValue = 1.2f, animationSpec = infiniteRepeatable(tween(500), repeatMode = RepeatMode.Reverse), label = "countPop")
            Text(text = countdown.toString(), color = Color.White, style = TextStyle(fontSize = 120.sp, fontWeight = FontWeight.Black, shadow = Shadow(color = AppConstants.CyanAccent, blurRadius = 20f)), modifier = Modifier.align(Alignment.Center).scale(countScale))
        }
        if (fingers.isEmpty() && !resultReady && !revealInProgress) {
            Text(text = "Place fingers to start", color = Color.Gray, fontSize = 20.sp, modifier = Modifier.align(Alignment.Center))
        }
        if (resultReady) {
            val alpha by infiniteTransition.animateFloat(initialValue = 0.2f, targetValue = 0.6f, animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse), label = "glimmer")
            Text(text = "TAP TO RESET", color = Color.White.copy(alpha = alpha), fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp))
        }

        // Menu Button
        Box(modifier = Modifier.padding(top = 48.dp, start = 24.dp).size(56.dp).alpha(0.3f).clip(CircleShape).background(Color.DarkGray).clickable(enabled = !revealInProgress && !resultReady) { showMenu = true }.align(Alignment.TopStart), contentAlignment = Alignment.Center) {
            Icon(imageVector = mode.icon, contentDescription = "Menu", tint = Color.White)
        }

        // Undo Button
        if (canUndo && fingers.isEmpty()) {
            Box(modifier = Modifier.padding(top = 48.dp, end = 24.dp).size(56.dp).alpha(0.5f).clip(CircleShape).background(Color.DarkGray).clickable { undoReset() }.align(Alignment.TopEnd), contentAlignment = Alignment.Center) {
                Icon(imageVector = Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = Color.White)
            }
        }

        if (showMenu) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showMenu = false },
                sheetState = sheetState,
                containerColor = Color(0xFF1A1A1A),
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 64.dp, start = 24.dp, end = 24.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Select Mode", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
                        Column(horizontalAlignment = Alignment.End) {
                            Switch(
                                checked = animationsEnabled,
                                onCheckedChange = { animationsEnabled = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = AppConstants.CyanAccent,
                                    uncheckedThumbColor = Color.LightGray,
                                    uncheckedTrackColor = Color.DarkGray
                                )
                            )
                            Text("Animated Reveals", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                        }
                    }
                    
                    Mode.entries.forEach { m ->
                        val selected = mode == m
                        Row(modifier = Modifier.fillMaxWidth().clickable { mode = m; if (m != Mode.GROUPS) showMenu = false }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(m.icon, null, tint = if (selected) AppConstants.CyanAccent else Color.Gray)
                            Spacer(Modifier.width(16.dp))
                            Text(m.label, color = if (selected) Color.White else Color.Gray, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                    if (mode == Mode.GROUPS) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp), color = Color.Gray.copy(alpha = 0.5f))
                        Text("Number of Groups: $groupCount", color = Color.White)
                        Slider(value = groupCount.toFloat(), onValueChange = { if (it.toInt() != groupCount) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); groupCount = it.toInt() }, valueRange = 2f..5f, steps = 2)
                    }
                }
            }
        }
    }
}

fun lerp(start: Float, stop: Float, fraction: Float): Float = start + fraction * (stop - start)
