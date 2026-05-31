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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import kotlin.math.roundToInt

enum class Mode(val label: String, val icon: ImageVector) {
    PICK_WINNER("Winner", Icons.Default.EmojiEvents),
    GROUPS("Groups", Icons.Default.Groups),
    RANK("Rank", Icons.Default.FormatListNumbered)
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
    val group: Int = -1
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FingerFingerApp() {
    var mode by remember { mutableStateOf(Mode.PICK_WINNER) }
    var groupCount by remember { mutableIntStateOf(2) }
    var showMenu by remember { mutableStateOf(false) }
    
    val fingers = remember { mutableStateMapOf<PointerId, FingerInfo>() }
    val physicalTouchIds = remember { mutableStateListOf<PointerId>() }
    var resultReady by remember { mutableStateOf(false) }
    var revealInProgress by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    
    val vibrantColors = listOf(
        Color(0xFFFF3D00), Color(0xFF00E676), Color(0xFF2979FF),
        Color(0xFFFFEA00), Color(0xFFD500F9), Color(0xFF00E5FF), Color(0xFFFF1744),
        Color(0xFFBA68C8), Color(0xFFFF8A65), Color(0xFF90A4AE)
    )

    fun resetApp() {
        fingers.clear()
        physicalTouchIds.clear()
        resultReady = false
        revealInProgress = false
        countdown = 0
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    if (resultReady || revealInProgress) {
        BackHandler { resetApp() }
    }

    // Explosion animation state
    val explosionAlpha = remember { Animatable(0f) }
    val explosionScale = remember { Animatable(0f) }
    var explosionPos by remember { mutableStateOf(Offset.Zero) }
    var explosionColor by remember { mutableStateOf(Color.White) }

    fun triggerExplosion(pos: Offset, color: Color, size: Float = 5f, coroutineScope: CoroutineScope) {
        explosionPos = pos
        explosionColor = color
        coroutineScope.launch {
            explosionAlpha.snapTo(1f)
            explosionScale.snapTo(0.5f)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            
            launch {
                explosionAlpha.animateTo(0f, animationSpec = tween(800, easing = LinearOutSlowInEasing))
            }
            launch {
                explosionScale.animateTo(size, animationSpec = tween(800, easing = LinearOutSlowInEasing))
            }
        }
    }

    LaunchedEffect(fingers.size, resultReady) {
        if (resultReady || revealInProgress) return@LaunchedEffect
        
        if (fingers.size > 1) {
            countdown = 3
            while (countdown > 0) {
                delay(1000)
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
                    val highlightSequence = mutableListOf<PointerId>()
                    highlightSequence.addAll(ids.shuffled())
                    repeat(10) { highlightSequence.add(ids.random()) }
                    
                    val totalSteps = highlightSequence.size
                    highlightSequence.forEachIndexed { index, randomId ->
                        ids.forEach { id ->
                            fingers[id] = fingers[id]!!.copy(isHighlighted = id == randomId)
                        }
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val delayTime = 50L + (index * index * 400L / (totalSteps * totalSteps))
                        delay(delayTime)
                    }
                    
                    val winnerId = ids.random()
                    ids.forEach { id ->
                        fingers[id] = fingers[id]!!.copy(
                            color = if (id == winnerId) Color.Green else Color.DarkGray,
                            isWinner = id == winnerId,
                            isHighlighted = false,
                            isRevealed = id == winnerId
                        )
                    }
                    val winner = fingers[winnerId]!!
                    triggerExplosion(winner.position, Color.Green, size = 12f, coroutineScope = scope)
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
                            
                            // Correctly track which physical IDs are on screen
                            event.changes.forEach { change ->
                                if (change.pressed) {
                                    if (change.id !in physicalTouchIds) {
                                        physicalTouchIds.add(change.id)
                                        if (!resultReady && !revealInProgress) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                } else {
                                    physicalTouchIds.remove(change.id)
                                }
                            }

                            if (resultReady) {
                                // If any new touch occurs after the result is ready, reset everything.
                                if (event.changes.any { it.pressed && !it.previousPressed }) {
                                    resetApp()
                                }
                                // Skip further logic while frozen
                            } else {
                                event.changes.forEach { change ->
                                    val isPressed = change.pressed
                                    
                                    if (isPressed) {
                                        if (!revealInProgress) {
                                            if (!fingers.containsKey(change.id)) {
                                                val usedColors = fingers.values.map { it.color }
                                                val color = vibrantColors.firstOrNull { it !in usedColors } ?: vibrantColors.random()
                                                fingers[change.id] = FingerInfo(change.id, change.position, color)
                                            } else {
                                                val existing = fingers[change.id]!!
                                                fingers[change.id] = existing.copy(position = change.position)
                                            }
                                        }
                                    } else {
                                        if (!resultReady && !revealInProgress) {
                                            fingers.remove(change.id)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                fingers.values.forEach { finger ->
                    val displayColor = if (revealInProgress || resultReady) {
                        if (finger.isRevealed || finger.isHighlighted) finger.color else Color.DarkGray
                    } else finger.color

                    val scale = if (finger.isHighlighted) 1.25f else 1.0f

                    drawCircle(
                        color = displayColor,
                        center = finger.position,
                        radius = 60.dp.toPx() * scale,
                        alpha = if (resultReady && !finger.isRevealed && mode == Mode.PICK_WINNER) 0.2f else 0.8f
                    )
                    drawCircle(
                        color = Color.White,
                        center = finger.position,
                        radius = 70.dp.toPx() * scale,
                        style = Stroke(width = 4.dp.toPx()),
                        alpha = if (resultReady && !finger.isRevealed && mode == Mode.PICK_WINNER) 0.1f else 1.0f
                    )
                }
            }
            
            // Numbers reveal logic
            fingers.values.forEach { finger ->
                if ((resultReady || revealInProgress) && finger.isRevealed && finger.label.isNotEmpty()) {
                    val areFingersStillDown = physicalTouchIds.isNotEmpty()
                    val fingerPosDpX = with(density) { finger.position.x.toDp() }
                    val fingerPosDpY = with(density) { finger.position.y.toDp() }

                    if (areFingersStillDown) {
                        // Position OUTSIDE the circle while fingers are down
                        val isTooHigh = fingerPosDpY < 150.dp
                        val offsetY = if (isTooHigh) fingerPosDpY + 80.dp else fingerPosDpY - 120.dp
                        val offsetX = fingerPosDpX - 40.dp
                        
                        Text(
                            text = finger.label,
                            color = Color.White,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .offset(x = offsetX, y = offsetY)
                                .width(80.dp)
                        )
                    } else {
                        // Position INSIDE the circle once all fingers are off
                        val offsetX = fingerPosDpX - 40.dp
                        val offsetY = fingerPosDpY - 32.dp
                        
                        Text(
                            text = finger.label,
                            color = Color.White,
                            fontSize = 48.sp,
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

        // Explosion Effect
        if (explosionAlpha.value > 0f) {
            Box(modifier = Modifier.fillMaxSize().alpha(explosionAlpha.value)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(explosionColor, Color.Transparent),
                            center = explosionPos,
                            radius = 100.dp.toPx() * explosionScale.value
                        ),
                        center = explosionPos,
                        radius = 100.dp.toPx() * explosionScale.value
                    )
                    drawCircle(
                        color = explosionColor,
                        center = explosionPos,
                        radius = 80.dp.toPx() * explosionScale.value,
                        style = Stroke(width = 4.dp.toPx() * (1f - explosionAlpha.value))
                    )
                }
            }
        }

        // Countdown UI
        if (countdown > 0 && !resultReady && !revealInProgress) {
            Text(
                text = countdown.toString(),
                color = Color.White,
                fontSize = 120.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Hint
        if (fingers.isEmpty() && !resultReady && !revealInProgress) {
            Text(
                text = "Place fingers to start",
                color = Color.Gray,
                fontSize = 20.sp,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Reset Prompt
        if (resultReady) {
            Text(
                text = "TAP TO RESET",
                color = Color.White.copy(alpha = 0.4f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp)
            )
        }

        // Hamburger Menu
        Box(
            modifier = Modifier
                .padding(top = 48.dp, start = 24.dp)
                .size(48.dp)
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
                            Icon(m.icon, contentDescription = null, tint = if (mode == m) CyanAccent else Color.Gray)
                            Spacer(Modifier.width(16.dp))
                            Text(
                                m.label,
                                color = if (mode == m) Color.White else Color.Gray,
                                fontWeight = if (mode == m) FontWeight.Bold else FontWeight.Normal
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
