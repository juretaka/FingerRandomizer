package com.example.fingerfinger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.*

enum class Mode(val label: String, val icon: ImageVector) {
    PICK_WINNER("Winner", Icons.Default.EmojiEvents),
    GROUPS("Groups", Icons.Default.Groups),
    RANK("Rank", Icons.Default.FormatListNumbered),
    PAIRS("Pairs", Icons.Default.People)
}

val CyanAccent = Color(0xFF00F2FF)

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
                    primary = CyanAccent
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black
                ) {
                    FingerFingerApp()
                }
            }
        }
    }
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
    val breatheOffset: Float = kotlin.random.Random.nextFloat() * 2f * PI.toFloat()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FingerFingerApp() {
    var mode by remember { mutableStateOf(Mode.PICK_WINNER) }
    var groupCount by remember { mutableIntStateOf(2) }
    var showMenu by remember { mutableStateOf(false) }
    
    val fingers = remember { mutableStateMapOf<PointerId, FingerInfo>() }
    val physicalTouchIds = remember { mutableStateListOf<PointerId>() }
    val entranceScales = remember { mutableStateMapOf<PointerId, Animatable<Float, AnimationVector1D>>() }
    
    var resultReady by remember { mutableStateOf(false) }
    var revealInProgress by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val targetRadius = when {
        fingers.size <= 3 -> 72.dp
        fingers.size <= 6 -> 60.dp
        else -> 48.dp
    }
    val animatedRadius by animateDpAsState(
        targetValue = targetRadius,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
        label = "radius"
    )

    val shakeOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val explosionAlpha = remember { Animatable(0f) }
    val explosionScale = remember { Animatable(0f) }
    var explosionPos by remember { mutableStateOf(Offset.Zero) }
    var explosionColor by remember { mutableStateOf(Color.White) }
    
    val infiniteTransition = rememberInfiniteTransition(label = "bg")
    val bgTime by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(tween(50000, easing = LinearEasing)),
        label = "time"
    )
    
    val resetPulse by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.5f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "resetPulse"
    )
    
    val breatheTime by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(tween(10000, easing = LinearEasing)),
        label = "breatheTime"
    )
    
    val winnerPulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearOutSlowInEasing)),
        label = "winnerPulse"
    )
    
    val lineFlowPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 100f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing)),
        label = "lineFlow"
    )

    val winnerSweep by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing)),
        label = "winnerSweep"
    )
    
    // Sync pulse for haptics
    val syncPulse = remember { Animatable(0f) }
    fun triggerSyncPulse(type: HapticFeedbackType = HapticFeedbackType.LongPress) {
        haptic.performHapticFeedback(type)
        // Launch animation in scope so it doesn't block the sequence timing
        scope.launch {
            syncPulse.snapTo(1f)
            syncPulse.animateTo(0f, animationSpec = tween(400))
        }
    }

    val vibrantColors = listOf(
        Color(0xFFFF3D00), Color(0xFF00E676), Color(0xFF2979FF),
        Color(0xFFFFEA00), Color(0xFFD500F9), Color(0xFF00E5FF), Color(0xFFFF1744),
        Color(0xFFBA68C8), Color(0xFFFF8A65), Color(0xFF90A4AE)
    )

    fun resetApp() {
        fingers.clear()
        physicalTouchIds.clear()
        entranceScales.clear()
        resultReady = false
        revealInProgress = false
        countdown = 0
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    if (resultReady || revealInProgress) {
        BackHandler { resetApp() }
    }

    fun triggerExplosion(pos: Offset, color: Color, size: Float = 6f, coroutineScope: CoroutineScope) {
        explosionPos = pos
        explosionColor = color
        coroutineScope.launch {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            
            launch {
                repeat(4) {
                    val intensity = 15f
                    shakeOffset.snapTo(Offset(
                        (kotlin.random.Random.nextFloat() - 0.5f) * intensity,
                        (kotlin.random.Random.nextFloat() - 0.5f) * intensity
                    ))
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

    LaunchedEffect(fingers.size, resultReady) {
        if (resultReady || revealInProgress) return@LaunchedEffect
        
        if (fingers.size > 1) {
            countdown = 3
            while (countdown > 0) {
                // Haptic Heartbeat + Visual Sync
                val remainingDelay = when (countdown) {
                    3 -> {
                        triggerSyncPulse()
                        1000L
                    }
                    2 -> {
                        triggerSyncPulse()
                        delay(150)
                        triggerSyncPulse()
                        850L
                    }
                    1 -> {
                        repeat(3) {
                            triggerSyncPulse()
                            delay(100)
                        }
                        700L
                    }
                    else -> 1000L
                }
                
                delay(remainingDelay)
                countdown--
                if (fingers.size <= 1) {
                    countdown = 0
                    return@LaunchedEffect
                }
            }
            
            revealInProgress = true
            val ids = fingers.keys.toList()
            
            when (mode) {
                Mode.PICK_WINNER -> {
                    val winnerId = ids.random()
                    val highlightSequence = mutableListOf<PointerId>()
                    // Scale spin count with finger count for consistent tension
                    val spinCount = (ids.size * 3).coerceAtLeast(18)
                    
                    repeat(spinCount - 1) {
                        val lastId = highlightSequence.lastOrNull()
                        var nextId = ids.random()
                        while (nextId == lastId && ids.size > 1) {
                            nextId = ids.random()
                        }
                        highlightSequence.add(nextId)
                    }
                    
                    // Ensure we don't accidentally "pre-land" on the winner too early 
                    // and then add the winner as the absolute final step.
                    if (ids.size > 1 && highlightSequence.last() == winnerId) {
                        highlightSequence[highlightSequence.size - 1] = ids.filter { it != winnerId }.random()
                    }
                    highlightSequence.add(winnerId)
                    
                    val totalSteps = highlightSequence.size
                    highlightSequence.forEachIndexed { index, randomId ->
                        ids.forEach { id ->
                            fingers[id] = fingers[id]!!.copy(isHighlighted = id == randomId)
                        }
                        triggerSyncPulse(HapticFeedbackType.TextHandleMove)
                        
                        // Cubic curve (index^3) keeps it fast longer, then slows down dramatically
                        val progress = index.toFloat() / (totalSteps - 1)
                        val delayTime = 60L + (progress * progress * progress * 800L).toLong()
                        delay(delayTime)
                    }
                    
                    // Set final winner state
                    ids.forEach { id ->
                        fingers[id] = fingers[id]!!.copy(
                            color = if (id == winnerId) Color.Green else Color.DarkGray,
                            isWinner = id == winnerId,
                            isHighlighted = false,
                            isRevealed = id == winnerId
                        )
                    }
                    val winner = fingers[winnerId]!!
                    triggerExplosion(winner.position, Color.Green, size = 10f, coroutineScope = scope)
                    // Triple "Jackpot" vibration
                    scope.launch {
                        repeat(3) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            delay(100)
                        }
                    }
                    delay(800)
                }
                Mode.GROUPS -> {
                    val shuffled = ids.shuffled()
                    shuffled.forEachIndexed { index, id ->
                        val group = (index % groupCount) + 1
                        fingers[id] = fingers[id]!!.copy(
                            color = vibrantColors[(group - 1) % vibrantColors.size],
                            label = group.toString(),
                            group = group
                        )
                    }
                    
                    for (g in 1..groupCount) {
                        val groupFingers = fingers.values.filter { it.group == g }
                        if (groupFingers.isNotEmpty()) {
                            groupFingers.forEach { f ->
                                fingers[f.id] = fingers[f.id]!!.copy(isRevealed = true)
                            }
                            val avgX = groupFingers.map { it.position.x }.average().toFloat()
                            val avgY = groupFingers.map { it.position.y }.average().toFloat()
                            triggerExplosion(Offset(avgX, avgY), vibrantColors[(g - 1) % vibrantColors.size], size = 8f, coroutineScope = scope)
                            delay(600)
                        }
                    }
                    delay(400)
                }
                Mode.RANK -> {
                    val shuffled = ids.shuffled()
                    val rankedFingers = shuffled.mapIndexed { index, id -> id to (index + 1) }
                    
                    rankedFingers.sortedByDescending { it.second }.forEach { (id, rank) ->
                        val finger = fingers[id]!!
                        fingers[id] = finger.copy(
                            label = rank.toString(),
                            isRevealed = true,
                            color = Color.hsl(rank * 360f / ids.size, 0.7f, 0.5f)
                        )
                        triggerExplosion(finger.position, fingers[id]!!.color, size = 4f, coroutineScope = scope)
                        delay(600)
                    }
                }
                Mode.PAIRS -> {
                    val shuffled = ids.shuffled()
                    val pairedIds = mutableListOf<Pair<PointerId, PointerId>>()
                    for (i in 0 until shuffled.size - 1 step 2) {
                        pairedIds.add(shuffled[i] to shuffled[i + 1])
                    }
                    val loneId = if (shuffled.size % 2 != 0) shuffled.last() else null

                    pairedIds.forEachIndexed { index, (id1, id2) ->
                        val pairColor = vibrantColors[index % vibrantColors.size]
                        fingers[id1] = fingers[id1]!!.copy(pairedWith = id2, color = pairColor)
                        fingers[id2] = fingers[id2]!!.copy(pairedWith = id1, color = pairColor)
                    }
                    if (loneId != null) {
                        fingers[loneId] = fingers[loneId]!!.copy(color = Color.Gray, label = "?")
                    }

                    pairedIds.forEach { (id1, id2) ->
                        val f1 = fingers[id1]!!
                        val f2 = fingers[id2]!!
                        fingers[id1] = f1.copy(isRevealed = true)
                        fingers[id2] = f2.copy(isRevealed = true)
                        
                        val midPoint = Offset(
                            (f1.position.x + f2.position.x) / 2f,
                            (f1.position.y + f2.position.y) / 2f
                        )
                        triggerExplosion(midPoint, f1.color, size = 7f, coroutineScope = scope)
                        delay(600)
                    }
                    if (loneId != null) {
                        fingers[loneId] = fingers[loneId]!!.copy(isRevealed = true)
                        triggerExplosion(fingers[loneId]!!.position, Color.Gray, size = 3f, coroutineScope = scope)
                    }
                }
            }
            resultReady = true
            revealInProgress = false
        } else {
            countdown = 0
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(if (resultReady) Modifier.clickable { resetApp() } else Modifier)
            .offset { IntOffset(shakeOffset.value.x.roundToInt(), shakeOffset.value.y.roundToInt()) }
    ) {
        val density = LocalDensity.current
        
        // Touch Area
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            
                            // Track physical IDs
                            event.changes.forEach { change ->
                                if (change.pressed) {
                                    if (change.id !in physicalTouchIds) {
                                        physicalTouchIds.add(change.id)
                                        if (!resultReady && !revealInProgress) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    }
                                } else {
                                    physicalTouchIds.remove(change.id)
                                }
                            }

                            if (resultReady) {
                                if (event.changes.any { it.pressed && !it.previousPressed }) {
                                    resetApp()
                                }
                            } else {
                                event.changes.forEach { change ->
                                    if (change.pressed) {
                                        if (!revealInProgress) {
                                            if (!fingers.containsKey(change.id)) {
                                                val usedColors = fingers.values.map { it.color }
                                                val color = vibrantColors.firstOrNull { it !in usedColors } ?: vibrantColors.random()
                                                fingers[change.id] = FingerInfo(change.id, change.position, color)
                                                
                                                val anim = Animatable(0f)
                                                entranceScales[change.id] = anim
                                                scope.launch {
                                                    anim.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy))
                                                }
                                            } else {
                                                fingers[change.id] = fingers[change.id]!!.copy(position = change.position)
                                            }
                                        }
                                    } else {
                                        if (!resultReady && !revealInProgress) {
                                            fingers.remove(change.id)
                                            entranceScales.remove(change.id)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // --- DYNAMIC BACKGROUND (GRID OF DOTS) ---
                val rows = 15
                val cols = 8
                for (r in 0..rows) {
                    for (c in 0..cols) {
                        val basePosX = (c * size.width / cols)
                        val basePosY = (r * size.height / rows + bgTime * 20f) % size.height
                        var drawPos = Offset(basePosX, basePosY)
                        
                        var closestFingerColor = Color.LightGray
                        var minDistanceForColor = 300.dp.toPx()
                        var closestDist = Float.MAX_VALUE

                        fingers.values.forEach { finger ->
                            val dx = drawPos.x - finger.position.x
                            val dy = drawPos.y - finger.position.y
                            val distSq = dx*dx + dy*dy
                            val minDist = 150.dp.toPx()
                            if (distSq < minDist * minDist) {
                                val dist = sqrt(distSq)
                                val force = (1f - dist / minDist) * 40.dp.toPx()
                                drawPos += Offset(dx / dist * force, dy / dist * force)
                            }
                            
                            val dist = sqrt(distSq)
                            if (dist < minDistanceForColor && dist < closestDist) {
                                closestDist = dist
                                val colorMixFactor = 1f - (dist / minDistanceForColor)
                                closestFingerColor = Color(
                                    lerp(Color.LightGray.red, finger.color.red, colorMixFactor),
                                    lerp(Color.LightGray.green, finger.color.green, colorMixFactor),
                                    lerp(Color.LightGray.blue, finger.color.blue, colorMixFactor),
                                    lerp(0.45f, 0.8f, colorMixFactor)
                                )
                            }
                        }
                        
                        drawCircle(
                            color = closestFingerColor,
                            radius = 3.5f,
                            center = drawPos,
                            alpha = if (resultReady) resetPulse + 0.1f else closestFingerColor.alpha
                        )
                    }
                }

                val baseRadius = animatedRadius
                val glowRadius = baseRadius + 100.dp

                // --- REVEAL EFFECTS (Subtle Glow Explosion) ---
                if (explosionAlpha.value > 0f) {
                    val p = 1f - explosionAlpha.value
                    val currentExplosionRadius = (120.dp.toPx() * explosionScale.value).coerceAtLeast(1f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(explosionColor.copy(alpha = 0.7f * explosionAlpha.value), Color.Transparent),
                            center = explosionPos,
                            radius = currentExplosionRadius
                        ),
                        center = explosionPos,
                        radius = currentExplosionRadius
                    )
                    drawCircle(
                        color = explosionColor.copy(alpha = 0.9f * explosionAlpha.value),
                        radius = (90.dp.toPx() * explosionScale.value).coerceAtLeast(1f),
                        center = explosionPos,
                        style = Stroke(width = 8.dp.toPx() * (1f - p)),
                    )
                }

                fingers.values.forEach { finger ->
                    val displayColor = if (revealInProgress || resultReady) {
                        if (finger.isRevealed || finger.isHighlighted) finger.color else Color.DarkGray
                    } else finger.color

                    val entranceScale = entranceScales[finger.id]?.value ?: 1f
                    val highlightScale = if (finger.isHighlighted) 1.3f else 1.0f
                    val scale = (entranceScale * highlightScale).coerceAtLeast(0.01f)
                    
                    val individualBreathe = (sin(breatheTime * 0.02f + finger.breatheOffset) + 1f) / 2f
                    val glowAlpha = (if (resultReady) 0.6f else 0.45f) * (0.3f + individualBreathe * 0.7f)
                    val currentGlowRadius = (glowRadius.toPx() * scale).coerceAtLeast(1f)
                    val circleEdgeStop = (baseRadius.toPx() * scale) / currentGlowRadius
                    
                    // Added Sync Pulse to Glow
                    val pulseScale = 1f + (syncPulse.value * 0.4f)
                    
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to displayColor.copy(alpha = 0.0f),
                            (circleEdgeStop * 0.8f) to displayColor.copy(alpha = 0.0f),
                            circleEdgeStop to displayColor.copy(alpha = glowAlpha),
                            1.0f to Color.Transparent,
                            center = finger.position,
                            radius = currentGlowRadius * (if (finger.isHighlighted) pulseScale else 1f)
                        ),
                        center = finger.position,
                        radius = currentGlowRadius * (if (finger.isHighlighted) pulseScale else 1f)
                    )

                    val orbAlpha = if (resultReady && !finger.isRevealed && mode == Mode.PICK_WINNER) 0.2f else 0.8f
                    val innerColor = Color.White.copy(alpha = orbAlpha)
                    val currentCoreRadius = (baseRadius.toPx() * scale).coerceAtLeast(1f)
                    
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to innerColor,
                            0.2f to innerColor.copy(alpha = orbAlpha * 0.8f),
                            1.0f to displayColor.copy(alpha = orbAlpha),
                            center = finger.position,
                            radius = currentCoreRadius * (if (finger.isHighlighted) pulseScale else 1f)
                        ),
                        center = finger.position,
                        radius = currentCoreRadius * (if (finger.isHighlighted) pulseScale else 1f)
                    )
                    
                    if (resultReady && finger.isWinner) {
                        drawCircle(
                            brush = Brush.linearGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.3f), Color.Transparent),
                                start = Offset(finger.position.x + (winnerSweep - 1f) * 100.dp.toPx(), finger.position.y - 100.dp.toPx()),
                                end = Offset(finger.position.x + winnerSweep * 100.dp.toPx(), finger.position.y + 100.dp.toPx())
                            ),
                            center = finger.position,
                            radius = currentCoreRadius
                        )
                        drawCircle(
                            color = finger.color.copy(alpha = 0.4f * (1f - winnerPulse)),
                            center = finger.position,
                            radius = (baseRadius + (40.dp * winnerPulse)).toPx(),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }

                    if ((resultReady || revealInProgress) && finger.isRevealed) {
                        val pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(40f, 20f), lineFlowPhase)
                        if (mode == Mode.PAIRS && finger.pairedWith != null) {
                            fingers[finger.pairedWith]?.let { partner ->
                                if (partner.isRevealed) {
                                    drawLine(
                                        color = finger.color.copy(alpha = 0.35f),
                                        start = finger.position,
                                        end = partner.position,
                                        strokeWidth = 2.dp.toPx(),
                                        pathEffect = pathEffect,
                                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                                    )
                                }
                            }
                        } else if (mode == Mode.GROUPS && finger.group != -1) {
                            fingers.values.forEach { other ->
                                if (other.id != finger.id && other.group == finger.group && other.isRevealed) {
                                    drawLine(
                                        color = finger.color.copy(alpha = 0.2f),
                                        start = finger.position,
                                        end = other.position,
                                        strokeWidth = 1.5.dp.toPx(),
                                        pathEffect = pathEffect,
                                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                                    )
                                }
                            }
                        }
                    }
                }
            }
            
            fingers.values.forEach { finger ->
                if ((resultReady || revealInProgress) && finger.isRevealed && finger.label.isNotEmpty()) {
                    val areFingersStillDown = physicalTouchIds.isNotEmpty()
                    val fingerPosDpX = with(density) { finger.position.x.toDp() }
                    val fingerPosDpY = with(density) { finger.position.y.toDp() }

                    if (areFingersStillDown) {
                        val isTooHigh = fingerPosDpY < 150.dp
                        val offsetY = if (isTooHigh) fingerPosDpY + 64.dp else fingerPosDpY - 100.dp
                        val offsetX = fingerPosDpX - 40.dp
                        
                        Text(
                            text = finger.label,
                            color = Color.White,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .offset(x = offsetX, y = offsetY)
                                .width(80.dp)
                        )
                    } else {
                        val offsetX = fingerPosDpX - 40.dp
                        val offsetY = fingerPosDpY - 24.dp
                        
                        val labelScale by animateFloatAsState(
                            targetValue = if (finger.isRevealed) 1f else 0f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "labelPop"
                        )
                        
                        Text(
                            text = finger.label,
                            color = Color.White,
                            fontSize = (42 * labelScale).sp,
                            fontWeight = FontWeight.Black,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                    .offset(x = offsetX, y = offsetY)
                                    .width(80.dp)
                        )
                    }
                }
            }
        }

        if (countdown > 0 && !resultReady && !revealInProgress) {
            val countdownScale by animateFloatAsState(
                targetValue = 1.2f,
                animationSpec = infiniteRepeatable(tween(500), repeatMode = RepeatMode.Reverse),
                label = "countdownPop"
            )
            Text(
                text = countdown.toString(),
                color = Color.White,
                style = TextStyle(
                    fontSize = 120.sp,
                    fontWeight = FontWeight.Black,
                    shadow = Shadow(color = CyanAccent, blurRadius = 20f)
                ),
                modifier = Modifier.align(Alignment.Center).scale(countdownScale)
            )
        }

        if (fingers.isEmpty() && !resultReady && !revealInProgress) {
            Text(
                text = "Place fingers to start",
                color = Color.Gray,
                fontSize = 20.sp,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (resultReady) {
            val glimmerAlpha by infiniteTransition.animateFloat(
                initialValue = 0.2f,
                targetValue = 0.6f,
                animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
                label = "glimmerText"
            )
            Text(
                text = "TAP TO RESET",
                color = Color.White.copy(alpha = glimmerAlpha),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp)
            )
        }

        Box(
            modifier = Modifier
                .padding(top = 48.dp, start = 24.dp)
                .size(56.dp)
                .alpha(0.3f)
                .clip(CircleShape)
                .background(Color.DarkGray)
                .clickable(enabled = !revealInProgress && !resultReady) { showMenu = true }
                .align(Alignment.TopStart),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = mode.icon, contentDescription = "Menu", tint = Color.White)
        }

        if (showMenu) {
            ModalBottomSheet(
                onDismissRequest = { showMenu = false },
                containerColor = Color(0xFF1A1A1A),
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 64.dp, start = 24.dp, end = 24.dp)
                ) {
                    Text(
                        "Select Mode",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    
                    Mode.entries.forEach { m ->
                        val selected = mode == m
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { 
                                    mode = m
                                    if (m != Mode.GROUPS) showMenu = false 
                                }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(m.icon, contentDescription = null, tint = if (selected) CyanAccent else Color.Gray)
                            Spacer(Modifier.width(16.dp))
                            Text(
                                m.label,
                                color = if (selected) Color.White else Color.Gray,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                    
                    if (mode == Mode.GROUPS) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp), color = Color.Gray.copy(alpha = 0.5f))
                        Text("Number of Groups: $groupCount", color = Color.White)
                        Slider(
                            value = groupCount.toFloat(),
                            onValueChange = { 
                                if (it.toInt() != groupCount) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                groupCount = it.toInt() 
                            },
                            valueRange = 2f..5f,
                            steps = 2
                        )
                    }
                }
            }
        }
    }
}

fun lerp(start: Float, stop: Float, fraction: Float): Float {
    return start + fraction * (stop - start)
}
