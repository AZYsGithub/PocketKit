package com.pocketkeyboard.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketkeyboard.viewmodel.FourKeyBinding
import com.pocketkeyboard.viewmodel.TransportMode

/**
 * Ultra-low-latency 4K Rhythm Game page with 4 independently multi-touched customizable keys.
 */
@Composable
fun FourKeyScreen(
    hidArmed: Boolean,
    transportMode: TransportMode,
    bindings: List<FourKeyBinding>,
    hapticsEnabled: Boolean,
    showKeyNames: Boolean,
    slideBetweenLanes: Boolean,
    isFocusLocked: Boolean,
    onEnterFocusLock: () -> Unit,
    onLanePressed: (laneIndex: Int, pressed: Boolean) -> Unit,
    onReleaseAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val currentHaptics by rememberUpdatedState(hapticsEnabled)
    val currentSlide by rememberUpdatedState(slideBetweenLanes)
    val pressedLanes = remember { mutableStateListOf(false, false, false, false) }

    DisposableEffect(Unit) {
        onDispose {
            for (i in 0..3) {
                pressedLanes[i] = false
            }
            onReleaseAll()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(if (isFocusLocked) 4.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (!isFocusLocked && !hidArmed) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Text(
                    text = when (transportMode) {
                        TransportMode.BLUETOOTH ->
                            "Bluetooth HID is not connected. Connect in the Connect tab to use 4K mode."
                        TransportMode.USB_BRIDGE ->
                            "USB Bridge is waiting for PC. Plug in USB cable and run PocketPadXboxBridge.exe."
                        TransportMode.USB_ROOT ->
                            "USB HID is DISARMED. Arm it in the Connect tab to use 4K mode."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        if (!isFocusLocked) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "4K Mode (${bindings.joinToString(" • ") { it.label }}) — Edit keys in Settings",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                AssistChip(
                    onClick = onEnterFocusLock,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Lock") }
                )
            }
        }

        // Single multi-touch container covering all 4 lanes for simultaneous 4-finger chord precision
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(hidArmed) {
                    if (!hidArmed) return@pointerInput

                    awaitPointerEventScope {
                        val pointerToLane = HashMap<PointerId, Int>()
                        val laneCounts = IntArray(4)

                        fun pressLane(lane: Int) {
                            laneCounts[lane]++
                            if (laneCounts[lane] == 1) {
                                pressedLanes[lane] = true
                                if (currentHaptics) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onLanePressed(lane, true)
                            }
                        }

                        fun releaseLane(lane: Int) {
                            laneCounts[lane] = (laneCounts[lane] - 1).coerceAtLeast(0)
                            if (laneCounts[lane] == 0) {
                                pressedLanes[lane] = false
                                onLanePressed(lane, false)
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val widthF = size.width.toFloat().coerceAtLeast(1f)

                            for (change in event.changes) {
                                if (change.pressed && !change.previousPressed) {
                                    val lane = ((change.position.x / widthF) * 4f)
                                        .toInt()
                                        .coerceIn(0, 3)
                                    pointerToLane[change.id] = lane
                                    pressLane(lane)
                                    change.consume()
                                } else if (!change.pressed && change.previousPressed) {
                                    val lane = pointerToLane.remove(change.id)
                                    if (lane != null) {
                                        releaseLane(lane)
                                    }
                                    change.consume()
                                } else if (change.pressed) {
                                    // Slide: a finger that moves onto another lane presses it, then lets go of the old one.
                                    if (currentSlide) {
                                        val current = pointerToLane[change.id]
                                        if (current != null) {
                                            val lane = ((change.position.x / widthF) * 4f)
                                                .toInt()
                                                .coerceIn(0, 3)
                                            if (lane != current) {
                                                pointerToLane[change.id] = lane
                                                pressLane(lane)
                                                releaseLane(current)
                                            }
                                        }
                                    }
                                    change.consume()
                                }
                            }

                            if (event.changes.none { it.pressed } && pointerToLane.isNotEmpty()) {
                                pointerToLane.clear()
                                for (i in 0..3) {
                                    if (laneCounts[i] > 0) {
                                        laneCounts[i] = 0
                                        pressedLanes[i] = false
                                        onLanePressed(i, false)
                                    }
                                }
                            }
                        }
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val outerAccent = MaterialTheme.colorScheme.primary
            val innerAccent = MaterialTheme.colorScheme.tertiary
            val surfaceIdle = MaterialTheme.colorScheme.surfaceContainerHigh
            val outline = MaterialTheme.colorScheme.outlineVariant

            for (i in 0..3) {
                val isPressed = pressedLanes[i]
                val accent = if (i == 0 || i == 3) outerAccent else innerAccent
                val laneBg = if (isPressed) accent else surfaceIdle
                val textColor = if (isPressed) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(14.dp))
                        .background(laneBg)
                        .border(
                            width = if (isPressed) 2.dp else 1.dp,
                            color = if (isPressed) accent else outline,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .padding(vertical = 16.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        // Visual judgement/hit bar near bottom of each lane
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.7f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    if (isPressed) Color.White.copy(alpha = 0.9f)
                                    else accent.copy(alpha = 0.55f)
                                )
                        )
                        if (showKeyNames) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = bindings.getOrNull(i)?.label ?: "",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}
