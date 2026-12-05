package com.pocketkeyboard.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pocketkeyboard.hid.HidDescriptors
import com.pocketkeyboard.hid.HidReportSender
import com.pocketkeyboard.viewmodel.TabletAspectMode
import com.pocketkeyboard.viewmodel.TabletButtonPosition
import com.pocketkeyboard.viewmodel.TabletInputMode
import com.pocketkeyboard.viewmodel.TransportMode
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Computes the active tablet rectangle inside the touch surface based on aspect ratio and scale.
 */
private fun computeActiveTabletRect(
    widthPx: Float,
    heightPx: Float,
    aspectRatio: Float?,
    areaScale: Float
): Rect {
    if (widthPx <= 0f || heightPx <= 0f) return Rect.Zero
    val baseW: Float
    val baseH: Float
    if (aspectRatio == null) {
        baseW = widthPx
        baseH = heightPx
    } else {
        val surfaceRatio = widthPx / heightPx
        if (surfaceRatio > aspectRatio) {
            baseH = heightPx
            baseW = heightPx * aspectRatio
        } else {
            baseW = widthPx
            baseH = widthPx / aspectRatio
        }
    }
    val w = (baseW * areaScale).coerceAtLeast(1f)
    val h = (baseH * areaScale).coerceAtLeast(1f)
    val left = (widthPx - w) * 0.5f
    val top = (heightPx - h) * 0.5f
    return Rect(left = left, top = top, right = left + w, bottom = top + h)
}

/**
 * Graphics Tablet page using absolute positioning (0..32767) for drawing and osu!.
 */
@Composable
fun TabletScreen(
    hidArmed: Boolean,
    tabletAvailable: Boolean,
    transportMode: TransportMode,
    inputMode: TabletInputMode,
    areaScale: Float,
    aspectMode: TabletAspectMode,
    showButtons: Boolean,
    buttonPosition: TabletButtonPosition = TabletButtonPosition.BOTTOM,
    isFocusLocked: Boolean,
    onCycleInputMode: () -> Unit,
    onEnterFocusLock: () -> Unit,
    onTabletMove: (x: Int, y: Int, penTipDown: Boolean) -> Unit,
    onTabletPenUp: (x: Int, y: Int) -> Unit,
    onTabletButtonDown: (Int) -> Unit,
    onTabletButtonUp: (Int) -> Unit,
    onTabletClick: (buttonMask: Int, x: Int, y: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val enabled = hidArmed && tabletAvailable

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(if (isFocusLocked) 4.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (!isFocusLocked && !enabled) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Text(
                    text = when {
                        !hidArmed && transportMode == TransportMode.BLUETOOTH ->
                            "Bluetooth HID is not connected. Connect in the Connect tab to use Graphics Tablet."
                        !hidArmed && transportMode == TransportMode.USB_BRIDGE ->
                            "USB Bridge is waiting for PC. Plug in USB cable and run PocketPadXboxBridge.exe."
                        !hidArmed ->
                            "USB HID is DISARMED. Arm it in the Connect tab to use Graphics Tablet."
                        else ->
                            "Graphics Tablet HID interface (/dev/hidg3) was not exposed by this kernel."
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = onCycleInputMode,
                        leadingIcon = {
                            Icon(
                                imageVector = if (inputMode == TabletInputMode.DRAW) {
                                    Icons.Filled.Brush
                                } else {
                                    Icons.Filled.TouchApp
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Mode: ${inputMode.label}") }
                    )
                    Text(
                        text = "${aspectMode.label} • ${(areaScale * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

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

        if (showButtons && buttonPosition == TabletButtonPosition.LEFT) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .width(76.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TabletMouseButton(
                        label = "Left\nClick",
                        enabled = enabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        onPressDown = { onTabletButtonDown(HidReportSender.MOUSE_LEFT) },
                        onReleaseUp = { onTabletButtonUp(HidReportSender.MOUSE_LEFT) }
                    )
                    TabletMouseButton(
                        label = "Right\nClick",
                        enabled = enabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        onPressDown = { onTabletButtonDown(HidReportSender.MOUSE_RIGHT) },
                        onReleaseUp = { onTabletButtonUp(HidReportSender.MOUSE_RIGHT) }
                    )
                }

                TabletTouchSurface(
                    enabled = enabled,
                    inputMode = inputMode,
                    areaScale = areaScale,
                    aspectMode = aspectMode,
                    onTabletMove = onTabletMove,
                    onTabletPenUp = onTabletPenUp,
                    onTabletClick = onTabletClick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        } else {
            TabletTouchSurface(
                enabled = enabled,
                inputMode = inputMode,
                areaScale = areaScale,
                aspectMode = aspectMode,
                onTabletMove = onTabletMove,
                onTabletPenUp = onTabletPenUp,
                onTabletClick = onTabletClick,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )

            if (showButtons) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TabletMouseButton(
                        label = "Left Click",
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onPressDown = { onTabletButtonDown(HidReportSender.MOUSE_LEFT) },
                        onReleaseUp = { onTabletButtonUp(HidReportSender.MOUSE_LEFT) }
                    )
                    TabletMouseButton(
                        label = "Right Click",
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onPressDown = { onTabletButtonDown(HidReportSender.MOUSE_RIGHT) },
                        onReleaseUp = { onTabletButtonUp(HidReportSender.MOUSE_RIGHT) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TabletTouchSurface(
    enabled: Boolean,
    inputMode: TabletInputMode,
    areaScale: Float,
    aspectMode: TabletAspectMode,
    onTabletMove: (x: Int, y: Int, penTipDown: Boolean) -> Unit,
    onTabletPenUp: (x: Int, y: Int) -> Unit,
    onTabletClick: (buttonMask: Int, x: Int, y: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val currentInputMode by rememberUpdatedState(inputMode)
    val currentAreaScale by rememberUpdatedState(areaScale)
    val currentAspectMode by rememberUpdatedState(aspectMode)
    val currentOnTabletMove by rememberUpdatedState(onTabletMove)
    val currentOnTabletPenUp by rememberUpdatedState(onTabletPenUp)
    val currentOnTabletClick by rememberUpdatedState(onTabletClick)

    var cursorNormX by remember { mutableFloatStateOf(0.5f) }
    var cursorNormY by remember { mutableFloatStateOf(0.5f) }
    var isTouching by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            val lx = (cursorNormX * HidDescriptors.TABLET_MAX_COORD).roundToInt()
                .coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
            val ly = (cursorNormY * HidDescriptors.TABLET_MAX_COORD).roundToInt()
                .coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
            currentOnTabletPenUp(lx, ly)
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val dimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.25f)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = 1.dp,
                color = if (isTouching) primaryColor else outlineColor,
                shape = RoundedCornerShape(14.dp)
            )
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput

                awaitPointerEventScope {
                    var activePointerId: PointerId? = null
                    var downTime = 0L
                    var totalTravel = 0f
                    var lastPos = Offset.Zero
                    var lastHidX = HidDescriptors.TABLET_MAX_COORD / 2
                    var lastHidY = HidDescriptors.TABLET_MAX_COORD / 2
                    var lastDispatchedX = -1
                    var lastDispatchedY = -1
                    var lastDispatchedPenDown: Boolean? = null

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val mode = currentInputMode
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val heightPx = size.height.toFloat().coerceAtLeast(1f)
                        val aspectRatio = currentAspectMode.ratio
                        val scale = currentAreaScale

                        val baseW: Float
                        val baseH: Float
                        if (aspectRatio == null) {
                            baseW = widthPx
                            baseH = heightPx
                        } else {
                            val surfaceRatio = widthPx / heightPx
                            if (surfaceRatio > aspectRatio) {
                                baseH = heightPx
                                baseW = heightPx * aspectRatio
                            } else {
                                baseW = widthPx
                                baseH = widthPx / aspectRatio
                            }
                        }
                        val rectW = (baseW * scale).coerceAtLeast(1f)
                        val rectH = (baseH * scale).coerceAtLeast(1f)
                        val rectLeft = (widthPx - rectW) * 0.5f
                        val rectTop = (heightPx - rectH) * 0.5f

                        if (activePointerId == null) {
                            val firstDown = event.changes.firstOrNull { it.pressed }
                            if (firstDown != null) {
                                val pos = firstDown.position
                                val nx = ((pos.x - rectLeft) / rectW).coerceIn(0f, 1f)
                                val ny = ((pos.y - rectTop) / rectH).coerceIn(0f, 1f)
                                val hx = (nx * HidDescriptors.TABLET_MAX_COORD).roundToInt()
                                    .coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
                                val hy = (ny * HidDescriptors.TABLET_MAX_COORD).roundToInt()
                                    .coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
                                val penDown = (mode == TabletInputMode.DRAW)

                                // Dispatch HID update immediately before updating Compose UI state
                                currentOnTabletMove(hx, hy, penDown)
                                lastDispatchedX = hx
                                lastDispatchedY = hy
                                lastDispatchedPenDown = penDown

                                activePointerId = firstDown.id
                                downTime = System.currentTimeMillis()
                                totalTravel = 0f
                                lastPos = pos
                                lastHidX = hx
                                lastHidY = hy
                                cursorNormX = nx
                                cursorNormY = ny
                                isTouching = true
                                if (penDown) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                firstDown.consume()
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == activePointerId }
                            if (tracked == null || !tracked.pressed) {
                                if (tracked != null) {
                                    val pos = tracked.position
                                    val nx = ((pos.x - rectLeft) / rectW).coerceIn(0f, 1f)
                                    val ny = ((pos.y - rectTop) / rectH).coerceIn(0f, 1f)
                                    lastHidX = (nx * HidDescriptors.TABLET_MAX_COORD).roundToInt()
                                        .coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
                                    lastHidY = (ny * HidDescriptors.TABLET_MAX_COORD).roundToInt()
                                        .coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
                                    cursorNormX = nx
                                    cursorNormY = ny
                                    tracked.consume()
                                }
                                when (mode) {
                                    TabletInputMode.DRAW -> {
                                        currentOnTabletPenUp(lastHidX, lastHidY)
                                    }
                                    TabletInputMode.TAP_CLICK -> {
                                        val elapsed = System.currentTimeMillis() - downTime
                                        if (elapsed < 220L && totalTravel < 24f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            currentOnTabletClick(HidReportSender.MOUSE_LEFT, lastHidX, lastHidY)
                                        }
                                    }
                                    TabletInputMode.HOVER -> Unit
                                }
                                activePointerId = null
                                lastDispatchedPenDown = null
                                isTouching = false
                            } else {
                                val pos = tracked.position
                                totalTravel += abs(pos.x - lastPos.x) + abs(pos.y - lastPos.y)
                                lastPos = pos
                                val nx = ((pos.x - rectLeft) / rectW).coerceIn(0f, 1f)
                                val ny = ((pos.y - rectTop) / rectH).coerceIn(0f, 1f)
                                val hx = (nx * HidDescriptors.TABLET_MAX_COORD).roundToInt()
                                    .coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
                                val hy = (ny * HidDescriptors.TABLET_MAX_COORD).roundToInt()
                                    .coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
                                val penDown = (mode == TabletInputMode.DRAW)

                                if (hx != lastDispatchedX || hy != lastDispatchedY || penDown != lastDispatchedPenDown) {
                                    currentOnTabletMove(hx, hy, penDown)
                                    lastDispatchedX = hx
                                    lastDispatchedY = hy
                                    lastDispatchedPenDown = penDown
                                }

                                lastHidX = hx
                                lastHidY = hy
                                cursorNormX = nx
                                cursorNormY = ny
                                tracked.consume()
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val rect = computeActiveTabletRect(
                widthPx = size.width,
                heightPx = size.height,
                aspectRatio = aspectMode.ratio,
                areaScale = areaScale
            )

            // Dim outside margin when area is scaled or aspect-fitted
            if (rect.left > 1f) {
                drawRect(dimColor, Offset.Zero, Size(rect.left, size.height))
                drawRect(dimColor, Offset(rect.right, 0f), Size(size.width - rect.right, size.height))
            }
            if (rect.top > 1f) {
                drawRect(dimColor, Offset(rect.left, 0f), Size(rect.width, rect.top))
                drawRect(dimColor, Offset(rect.left, rect.bottom), Size(rect.width, size.height - rect.bottom))
            }

            // Subtle 4x4 grid inside active area
            val gridColor = outlineColor.copy(alpha = 0.35f)
            for (i in 1..3) {
                val x = rect.left + rect.width * (i / 4f)
                drawLine(gridColor, Offset(x, rect.top), Offset(x, rect.bottom), strokeWidth = 1f)
                val y = rect.top + rect.height * (i / 4f)
                drawLine(gridColor, Offset(rect.left, y), Offset(rect.right, y), strokeWidth = 1f)
            }

            // Active area border
            drawRect(
                color = primaryColor.copy(alpha = if (isTouching) 0.85f else 0.45f),
                topLeft = Offset(rect.left, rect.top),
                size = Size(rect.width, rect.height),
                style = Stroke(width = 2.dp.toPx())
            )

            // Live absolute cursor marker
            val dotX = rect.left + rect.width * cursorNormX
            val dotY = rect.top + rect.height * cursorNormY
            drawCircle(
                color = primaryColor.copy(alpha = if (isTouching) 0.28f else 0.14f),
                radius = if (isTouching) 22.dp.toPx() else 14.dp.toPx(),
                center = Offset(dotX, dotY)
            )
            drawCircle(
                color = primaryColor,
                radius = if (isTouching) 6.dp.toPx() else 4.dp.toPx(),
                center = Offset(dotX, dotY)
            )
        }

        if (!isTouching) {
            Text(
                text = "Graphics Tablet (Absolute)\n${inputMode.description}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}

@Composable
private fun TabletMouseButton(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onPressDown: () -> Unit,
    onReleaseUp: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var isPressed by remember { mutableStateOf(false) }
    val currentOnPressDown by rememberUpdatedState(onPressDown)
    val currentOnReleaseUp by rememberUpdatedState(onReleaseUp)

    DisposableEffect(Unit) {
        onDispose {
            if (isPressed) {
                isPressed = false
                currentOnReleaseUp()
            }
        }
    }

    val bgColor = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        isPressed -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val textColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        isPressed -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .pointerInput(enabled) {
                if (!enabled) {
                    if (isPressed) {
                        isPressed = false
                        currentOnReleaseUp()
                    }
                    return@pointerInput
                }
                awaitPointerEventScope {
                    var activeId: PointerId? = null
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val currentId = activeId
                        if (currentId == null) {
                            val down = event.changes.firstOrNull { it.pressed }
                            if (down != null) {
                                activeId = down.id
                                isPressed = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnPressDown()
                                down.consume()
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == currentId }
                            if (tracked == null || !tracked.pressed) {
                                activeId = null
                                isPressed = false
                                currentOnReleaseUp()
                                tracked?.consume()
                            } else {
                                tracked.consume()
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            textAlign = TextAlign.Center
        )
    }
}
