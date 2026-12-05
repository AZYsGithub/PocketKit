package com.pocketkeyboard.ui.screens

import android.content.res.Configuration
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CropFree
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketkeyboard.hid.HidDescriptors
import com.pocketkeyboard.hid.HidReportSender
import com.pocketkeyboard.viewmodel.TabletAspectMode
import com.pocketkeyboard.viewmodel.TabletButtonPosition
import com.pocketkeyboard.viewmodel.TabletInputMode
import com.pocketkeyboard.viewmodel.TabletShortcut
import com.pocketkeyboard.viewmodel.TabletShortcutSide
import com.pocketkeyboard.viewmodel.TransportMode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Computes the active tablet rectangle inside the touch surface based on aspect ratio,
 * custom user size (which overrides preset ratio when CUSTOM), and normalized offset.
 */
private fun computeActiveTabletRect(
    widthPx: Float,
    heightPx: Float,
    aspectMode: TabletAspectMode,
    areaScale: Float,
    customWidth: Float,
    customHeight: Float,
    offsetX: Float,
    offsetY: Float
): Rect {
    if (widthPx <= 0f || heightPx <= 0f) return Rect.Zero
    val w: Float
    val h: Float
    if (aspectMode == TabletAspectMode.CUSTOM) {
        w = (widthPx * customWidth.coerceIn(0.20f, 1.0f)).coerceAtLeast(1f)
        h = (heightPx * customHeight.coerceIn(0.20f, 1.0f)).coerceAtLeast(1f)
    } else {
        val ratio = aspectMode.ratio
        val baseW: Float
        val baseH: Float
        if (ratio == null) {
            baseW = widthPx
            baseH = heightPx
        } else {
            val surfaceRatio = widthPx / heightPx
            if (surfaceRatio > ratio) {
                baseH = heightPx
                baseW = heightPx * ratio
            } else {
                baseW = widthPx
                baseH = widthPx / ratio
            }
        }
        val scale = areaScale.coerceIn(0.25f, 1.0f)
        w = (baseW * scale).coerceAtLeast(1f)
        h = (baseH * scale).coerceAtLeast(1f)
    }
    val availX = (widthPx - w).coerceAtLeast(0f)
    val availY = (heightPx - h).coerceAtLeast(0f)
    val left = availX * offsetX.coerceIn(0f, 1f)
    val top = availY * offsetY.coerceIn(0f, 1f)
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
    customWidth: Float,
    customHeight: Float,
    areaOffsetX: Float,
    areaOffsetY: Float,
    showButtons: Boolean,
    buttonPosition: TabletButtonPosition = TabletButtonPosition.BOTTOM,
    showShortcuts: Boolean = true,
    shortcutCount: Int = 4,
    shortcutSide: TabletShortcutSide = TabletShortcutSide.LEFT,
    shortcuts: List<TabletShortcut> = emptyList(),
    isFocusLocked: Boolean,
    onCycleInputMode: () -> Unit,
    onEnterFocusLock: () -> Unit,
    onCustomAreaChange: (width: Float, height: Float, offsetX: Float, offsetY: Float) -> Unit,
    onAreaOffsetChange: (offsetX: Float, offsetY: Float) -> Unit,
    onResetArea: () -> Unit,
    onTabletMove: (x: Int, y: Int, penTipDown: Boolean) -> Unit,
    onTabletPenUp: (x: Int, y: Int) -> Unit,
    onTabletButtonDown: (Int) -> Unit,
    onTabletButtonUp: (Int) -> Unit,
    onTabletClick: (buttonMask: Int, x: Int, y: Int) -> Unit,
    onShortcutPressed: (slotIndex: Int, pressed: Boolean) -> Unit,
    onReleaseAllShortcuts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val enabled = hidArmed && tabletAvailable
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var isEditingArea by remember { mutableStateOf(false) }
    val effectiveEditingArea = isEditingArea && !isFocusLocked

    val effectiveShortcutCount = shortcutCount.coerceIn(1, 6)
    val showLandscapeShortcuts = isLandscape && showShortcuts && shortcuts.isNotEmpty()

    val currentOnReleaseAllShortcuts by rememberUpdatedState(onReleaseAllShortcuts)
    DisposableEffect(showLandscapeShortcuts) {
        onDispose {
            currentOnReleaseAllShortcuts()
        }
    }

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
                    modifier = Modifier.weight(1f),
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
                        label = {
                            Text(
                                text = inputMode.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                    val areaSummary = if (aspectMode == TabletAspectMode.CUSTOM) {
                        "Custom • ${(customWidth * 100).roundToInt()}×${(customHeight * 100).roundToInt()}%"
                    } else {
                        "${aspectMode.label} • ${(areaScale * 100).roundToInt()}%"
                    }
                    Text(
                        text = areaSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isEditingArea) {
                        AssistChip(
                            onClick = onResetArea,
                            label = { Text("Reset") }
                        )
                    }
                    AssistChip(
                        onClick = { isEditingArea = !isEditingArea },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isEditingArea) Icons.Filled.Check else Icons.Filled.CropFree,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(if (isEditingArea) "Done" else "Area") }
                    )
                    AssistChip(
                        onClick = {
                            isEditingArea = false
                            onEnterFocusLock()
                        },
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
        }

        val showLeftMouseColumn = showButtons && buttonPosition == TabletButtonPosition.LEFT
        val useSideRow = showLandscapeShortcuts || showLeftMouseColumn

        if (useSideRow) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (showLandscapeShortcuts && shortcutSide == TabletShortcutSide.LEFT) {
                    TabletShortcutColumn(
                        count = effectiveShortcutCount,
                        shortcuts = shortcuts,
                        enabled = hidArmed && !effectiveEditingArea,
                        onShortcutPressed = onShortcutPressed,
                        modifier = Modifier
                            .width(72.dp)
                            .fillMaxHeight()
                    )
                }

                if (showLeftMouseColumn) {
                    Column(
                        modifier = Modifier
                            .width(72.dp)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TabletMouseButton(
                            label = "Left\nClick",
                            enabled = enabled && !effectiveEditingArea,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            onPressDown = { onTabletButtonDown(HidReportSender.MOUSE_LEFT) },
                            onReleaseUp = { onTabletButtonUp(HidReportSender.MOUSE_LEFT) }
                        )
                        TabletMouseButton(
                            label = "Right\nClick",
                            enabled = enabled && !effectiveEditingArea,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            onPressDown = { onTabletButtonDown(HidReportSender.MOUSE_RIGHT) },
                            onReleaseUp = { onTabletButtonUp(HidReportSender.MOUSE_RIGHT) }
                        )
                    }
                }

                TabletTouchSurface(
                    enabled = enabled,
                    isEditingArea = effectiveEditingArea,
                    inputMode = inputMode,
                    areaScale = areaScale,
                    aspectMode = aspectMode,
                    customWidth = customWidth,
                    customHeight = customHeight,
                    areaOffsetX = areaOffsetX,
                    areaOffsetY = areaOffsetY,
                    onCustomAreaChange = onCustomAreaChange,
                    onAreaOffsetChange = onAreaOffsetChange,
                    onTabletMove = onTabletMove,
                    onTabletPenUp = onTabletPenUp,
                    onTabletClick = onTabletClick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )

                if (showLandscapeShortcuts && shortcutSide == TabletShortcutSide.RIGHT) {
                    TabletShortcutColumn(
                        count = effectiveShortcutCount,
                        shortcuts = shortcuts,
                        enabled = hidArmed && !effectiveEditingArea,
                        onShortcutPressed = onShortcutPressed,
                        modifier = Modifier
                            .width(72.dp)
                            .fillMaxHeight()
                    )
                }
            }
        } else {
            TabletTouchSurface(
                enabled = enabled,
                isEditingArea = effectiveEditingArea,
                inputMode = inputMode,
                areaScale = areaScale,
                aspectMode = aspectMode,
                customWidth = customWidth,
                customHeight = customHeight,
                areaOffsetX = areaOffsetX,
                areaOffsetY = areaOffsetY,
                onCustomAreaChange = onCustomAreaChange,
                onAreaOffsetChange = onAreaOffsetChange,
                onTabletMove = onTabletMove,
                onTabletPenUp = onTabletPenUp,
                onTabletClick = onTabletClick,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }

        if (showButtons && buttonPosition == TabletButtonPosition.BOTTOM) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TabletMouseButton(
                    label = "Left Click",
                    enabled = enabled && !effectiveEditingArea,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onPressDown = { onTabletButtonDown(HidReportSender.MOUSE_LEFT) },
                    onReleaseUp = { onTabletButtonUp(HidReportSender.MOUSE_LEFT) }
                )
                TabletMouseButton(
                    label = "Right Click",
                    enabled = enabled && !effectiveEditingArea,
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

@Composable
private fun TabletTouchSurface(
    enabled: Boolean,
    isEditingArea: Boolean,
    inputMode: TabletInputMode,
    areaScale: Float,
    aspectMode: TabletAspectMode,
    customWidth: Float,
    customHeight: Float,
    areaOffsetX: Float,
    areaOffsetY: Float,
    onCustomAreaChange: (width: Float, height: Float, offsetX: Float, offsetY: Float) -> Unit,
    onAreaOffsetChange: (offsetX: Float, offsetY: Float) -> Unit,
    onTabletMove: (x: Int, y: Int, penTipDown: Boolean) -> Unit,
    onTabletPenUp: (x: Int, y: Int) -> Unit,
    onTabletClick: (buttonMask: Int, x: Int, y: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val currentInputMode by rememberUpdatedState(inputMode)
    val currentAreaScale by rememberUpdatedState(areaScale)
    val currentAspectMode by rememberUpdatedState(aspectMode)
    val currentCustomWidth by rememberUpdatedState(customWidth)
    val currentCustomHeight by rememberUpdatedState(customHeight)
    val currentOffsetX by rememberUpdatedState(areaOffsetX)
    val currentOffsetY by rememberUpdatedState(areaOffsetY)
    val currentOnCustomAreaChange by rememberUpdatedState(onCustomAreaChange)
    val currentOnAreaOffsetChange by rememberUpdatedState(onAreaOffsetChange)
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
    val editColor = MaterialTheme.colorScheme.tertiary
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val dimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.28f)
    val surfaceBg = MaterialTheme.colorScheme.surface

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = if (isEditingArea) 2.dp else 1.dp,
                color = when {
                    isEditingArea -> editColor
                    isTouching -> primaryColor
                    else -> outlineColor
                },
                shape = RoundedCornerShape(14.dp)
            )
            .pointerInput(enabled, isEditingArea) {
                if (!isEditingArea && !enabled) return@pointerInput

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

                    // Area edit state: -2 = none, -1 = move, 0..3 = TL/TR/BL/BR corners
                    var editHandle = -2
                    var dragStartPos = Offset.Zero
                    var dragStartLeft = 0f
                    var dragStartTop = 0f
                    var dragStartRight = 0f
                    var dragStartBottom = 0f
                    val hitRadiusPx = 42.dp.toPx()

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val heightPx = size.height.toFloat().coerceAtLeast(1f)

                        if (isEditingArea) {
                            if (activePointerId == null) {
                                val firstDown = event.changes.firstOrNull { it.pressed }
                                if (firstDown != null) {
                                    val rect = computeActiveTabletRect(
                                        widthPx = widthPx,
                                        heightPx = heightPx,
                                        aspectMode = currentAspectMode,
                                        areaScale = currentAreaScale,
                                        customWidth = currentCustomWidth,
                                        customHeight = currentCustomHeight,
                                        offsetX = currentOffsetX,
                                        offsetY = currentOffsetY
                                    )
                                    val pos = firstDown.position
                                    val distances = floatArrayOf(
                                        hypot(pos.x - rect.left, pos.y - rect.top),
                                        hypot(pos.x - rect.right, pos.y - rect.top),
                                        hypot(pos.x - rect.left, pos.y - rect.bottom),
                                        hypot(pos.x - rect.right, pos.y - rect.bottom)
                                    )
                                    var bestCorner = -1
                                    var bestDist = hitRadiusPx
                                    for (idx in 0..3) {
                                        if (distances[idx] <= bestDist) {
                                            bestDist = distances[idx]
                                            bestCorner = idx
                                        }
                                    }
                                    editHandle = if (bestCorner >= 0) {
                                        bestCorner
                                    } else if (
                                        pos.x >= rect.left && pos.x <= rect.right &&
                                        pos.y >= rect.top && pos.y <= rect.bottom
                                    ) {
                                        -1
                                    } else {
                                        -2
                                    }
                                    if (editHandle != -2) {
                                        activePointerId = firstDown.id
                                        dragStartPos = pos
                                        dragStartLeft = rect.left
                                        dragStartTop = rect.top
                                        dragStartRight = rect.right
                                        dragStartBottom = rect.bottom
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    firstDown.consume()
                                }
                            } else {
                                val tracked = event.changes.firstOrNull { it.id == activePointerId }
                                if (tracked == null || !tracked.pressed) {
                                    activePointerId = null
                                    editHandle = -2
                                    tracked?.consume()
                                } else {
                                    val pos = tracked.position
                                    val dx = pos.x - dragStartPos.x
                                    val dy = pos.y - dragStartPos.y
                                    val minW = widthPx * 0.20f
                                    val minH = heightPx * 0.20f

                                    if (editHandle == -1) {
                                        val rectW = dragStartRight - dragStartLeft
                                        val rectH = dragStartBottom - dragStartTop
                                        val availX = (widthPx - rectW).coerceAtLeast(0f)
                                        val availY = (heightPx - rectH).coerceAtLeast(0f)
                                        val newLeft = (dragStartLeft + dx).coerceIn(0f, availX)
                                        val newTop = (dragStartTop + dy).coerceIn(0f, availY)
                                        val offX = if (availX > 1f) (newLeft / availX).coerceIn(0f, 1f) else 0.5f
                                        val offY = if (availY > 1f) (newTop / availY).coerceIn(0f, 1f) else 0.5f
                                        currentOnAreaOffsetChange(offX, offY)
                                    } else if (editHandle in 0..3) {
                                        var newLeft = dragStartLeft
                                        var newTop = dragStartTop
                                        var newRight = dragStartRight
                                        var newBottom = dragStartBottom
                                        when (editHandle) {
                                            0 -> {
                                                newLeft = (dragStartLeft + dx).coerceIn(0f, dragStartRight - minW)
                                                newTop = (dragStartTop + dy).coerceIn(0f, dragStartBottom - minH)
                                            }
                                            1 -> {
                                                newRight = (dragStartRight + dx).coerceIn(dragStartLeft + minW, widthPx)
                                                newTop = (dragStartTop + dy).coerceIn(0f, dragStartBottom - minH)
                                            }
                                            2 -> {
                                                newLeft = (dragStartLeft + dx).coerceIn(0f, dragStartRight - minW)
                                                newBottom = (dragStartBottom + dy).coerceIn(dragStartTop + minH, heightPx)
                                            }
                                            3 -> {
                                                newRight = (dragStartRight + dx).coerceIn(dragStartLeft + minW, widthPx)
                                                newBottom = (dragStartBottom + dy).coerceIn(dragStartTop + minH, heightPx)
                                            }
                                        }
                                        val rectW = (newRight - newLeft).coerceAtLeast(minW)
                                        val rectH = (newBottom - newTop).coerceAtLeast(minH)
                                        val normW = (rectW / widthPx).coerceIn(0.20f, 1.0f)
                                        val normH = (rectH / heightPx).coerceIn(0.20f, 1.0f)
                                        val availX = (widthPx - rectW).coerceAtLeast(0f)
                                        val availY = (heightPx - rectH).coerceAtLeast(0f)
                                        val offX = if (availX > 1f) (newLeft / availX).coerceIn(0f, 1f) else 0.5f
                                        val offY = if (availY > 1f) (newTop / availY).coerceIn(0f, 1f) else 0.5f
                                        currentOnCustomAreaChange(normW, normH, offX, offY)
                                    }
                                    tracked.consume()
                                }
                            }
                            continue
                        }

                        // Low-latency absolute tablet HID path (zero per-move object allocations)
                        val mode = currentInputMode
                        val modeSnapshot = currentAspectMode
                        val rectW: Float
                        val rectH: Float
                        if (modeSnapshot == TabletAspectMode.CUSTOM) {
                            rectW = (widthPx * currentCustomWidth.coerceIn(0.20f, 1.0f)).coerceAtLeast(1f)
                            rectH = (heightPx * currentCustomHeight.coerceIn(0.20f, 1.0f)).coerceAtLeast(1f)
                        } else {
                            val ratio = modeSnapshot.ratio
                            val baseW: Float
                            val baseH: Float
                            if (ratio == null) {
                                baseW = widthPx
                                baseH = heightPx
                            } else {
                                val surfaceRatio = widthPx / heightPx
                                if (surfaceRatio > ratio) {
                                    baseH = heightPx
                                    baseW = heightPx * ratio
                                } else {
                                    baseW = widthPx
                                    baseH = widthPx / ratio
                                }
                            }
                            val scale = currentAreaScale.coerceIn(0.25f, 1.0f)
                            rectW = (baseW * scale).coerceAtLeast(1f)
                            rectH = (baseH * scale).coerceAtLeast(1f)
                        }
                        val rectLeft = (widthPx - rectW).coerceAtLeast(0f) * currentOffsetX.coerceIn(0f, 1f)
                        val rectTop = (heightPx - rectH).coerceAtLeast(0f) * currentOffsetY.coerceIn(0f, 1f)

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
                aspectMode = aspectMode,
                areaScale = areaScale,
                customWidth = customWidth,
                customHeight = customHeight,
                offsetX = areaOffsetX,
                offsetY = areaOffsetY
            )

            // Dim outside margin when area is scaled, cropped, or offset
            if (rect.left > 1f) {
                drawRect(dimColor, Offset.Zero, Size(rect.left, size.height))
            }
            if (rect.right < size.width - 1f) {
                drawRect(dimColor, Offset(rect.right, 0f), Size(size.width - rect.right, size.height))
            }
            if (rect.top > 1f) {
                drawRect(dimColor, Offset(rect.left, 0f), Size(rect.width, rect.top))
            }
            if (rect.bottom < size.height - 1f) {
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
            val borderCol: Color = if (isEditingArea) {
                editColor
            } else {
                primaryColor.copy(alpha = if (isTouching) 0.85f else 0.45f)
            }
            drawRect(
                color = borderCol,
                topLeft = Offset(rect.left, rect.top),
                size = Size(rect.width, rect.height),
                style = Stroke(width = if (isEditingArea) 3.dp.toPx() else 2.dp.toPx())
            )

            if (isEditingArea) {
                val handleRadius = 11.dp.toPx()
                val innerRadius = 4.dp.toPx()
                val corners = arrayOf(
                    Offset(rect.left, rect.top),
                    Offset(rect.right, rect.top),
                    Offset(rect.left, rect.bottom),
                    Offset(rect.right, rect.bottom)
                )
                for (c in corners) {
                    drawCircle(color = editColor, radius = handleRadius, center = c)
                    drawCircle(color = surfaceBg, radius = innerRadius, center = c)
                }
            } else {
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
        }

        if (isEditingArea) {
            val pctW = if (aspectMode == TabletAspectMode.CUSTOM) {
                (customWidth * 100).roundToInt()
            } else {
                (areaScale * 100).roundToInt()
            }
            val pctH = if (aspectMode == TabletAspectMode.CUSTOM) {
                (customHeight * 100).roundToInt()
            } else {
                (areaScale * 100).roundToInt()
            }
            Text(
                text = "Drag corners to resize freely • Drag inside to move\nWork Area: ${pctW}% × ${pctH}%",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        } else if (!isTouching) {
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
private fun TabletShortcutColumn(
    count: Int,
    shortcuts: List<TabletShortcut>,
    enabled: Boolean,
    onShortcutPressed: (slotIndex: Int, pressed: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val slots = count.coerceIn(1, 6)
        for (idx in 0 until slots) {
            val binding = shortcuts.getOrNull(idx)
            if (binding != null) {
                TabletShortcutButton(
                    label = binding.label,
                    enabled = enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    onPressDown = { onShortcutPressed(idx, true) },
                    onReleaseUp = { onShortcutPressed(idx, false) }
                )
            }
        }
    }
}

@Composable
private fun TabletShortcutButton(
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
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val textColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        isPressed -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onTertiaryContainer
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
            fontSize = 11.sp,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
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
