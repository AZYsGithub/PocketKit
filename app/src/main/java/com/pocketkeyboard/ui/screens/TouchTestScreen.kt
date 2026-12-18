package com.pocketkeyboard.ui.screens

import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pocketkeyboard.hid.HidReportSender
import com.pocketkeyboard.video.DisplayPresets
import com.pocketkeyboard.video.DisplayQuality
import com.pocketkeyboard.video.VideoReceiver
import com.pocketkeyboard.viewmodel.ControllerStyle
import com.pocketkeyboard.viewmodel.TransportMode
import kotlinx.coroutines.delay

private const val TOUCH_MAX_COORD = 32767
private const val TOUCH_MAX_CONTACTS = 10

/**
 * PC display + multi-touch (USB Bridge over USB tethering).
 *
 * Every finger on the pad becomes a real touch contact on the PC's primary display, mapped edge
 * to edge. With "Show PC screen" on, the pad also shows the PC screen (H.264 from the bridge),
 * letterboxed to the PC's aspect ratio so touches land exactly where you see them.
 * Needs the updated PocketPadXboxBridge.exe, and ffmpeg.exe next to it for the picture.
 */
@Composable
fun TouchTestScreen(
    hidArmed: Boolean,
    transportMode: TransportMode,
    quality: DisplayQuality,
    showQualityControls: Boolean,
    showDebug: Boolean,
    showTouchIndicators: Boolean,
    isFocusLocked: Boolean,
    onEnterFocusLock: () -> Unit,
    showGamepadOverlay: Boolean,
    overlayAlpha: Float,
    gamepadAvailable: Boolean,
    controllerStyle: ControllerStyle,
    onToggleControllerStyle: (ControllerStyle) -> Unit,
    onGamepadButton: (Int, Boolean) -> Unit,
    onGamepadDpad: (Int) -> Unit,
    onGamepadLeftStick: (Int, Int) -> Unit,
    onGamepadRightStick: (Int, Int) -> Unit,
    onGamepadTrigger: (Boolean, Int) -> Unit,
    onResetGamepad: () -> Unit,
    onSelectPreset: (String) -> Unit,
    onTouch: (id: Int, state: Int, x: Int, y: Int) -> Unit,
    onDisplayRequest: (enable: Boolean, height: Int, fps: Int, mbps: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ready = hidArmed && transportMode == TransportMode.USB_BRIDGE
    val currentOnTouch by rememberUpdatedState(onTouch)
    val currentReady by rememberUpdatedState(ready)
    val currentOnDisplayRequest by rememberUpdatedState(onDisplayRequest)

    val contacts = remember { mutableStateMapOf<Int, Offset>() }
    val eventCounter = remember { IntArray(1) }
    var eventCount by remember { mutableIntStateOf(0) }
    var lastStats by remember { mutableStateOf<HidReportSender.TouchStats?>(null) }
    var peakGapMs by remember { mutableStateOf(0f) }
    var peakSendMs by remember { mutableStateOf(0f) }
    var peakQueue by remember { mutableIntStateOf(0) }

    var showDisplay by remember { mutableStateOf(false) }
    var surface by remember { mutableStateOf<Surface?>(null) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var videoStatus by remember { mutableStateOf("") }
    var latencyText by remember { mutableStateOf("") }
    val receiver = remember {
        VideoReceiver(
            onVideoSize = { w, h ->
                videoWidth = w
                videoHeight = h
            },
            onStatus = { videoStatus = it }
        )
    }

    // Debug counters, only collected while the debug overlay is switched on in Settings.
    LaunchedEffect(showDebug) {
        if (showDebug) {
            while (true) {
                delay(500)
                eventCount = eventCounter[0]
                val st = HidReportSender.consumeTouchStats()
                lastStats = st
                if (st.maxInputGapMs > peakGapMs) peakGapMs = st.maxInputGapMs
                if (st.maxSendMs > peakSendMs) peakSendMs = st.maxSendMs
                if (st.maxQueue > peakQueue) peakQueue = st.maxQueue
                latencyText = if (receiver.streamToDecoderMs >= 0f && receiver.decodeToScreenMs >= 0f) {
                    "Display: stream to decoder %.0f ms (includes waiting for the next frame), decode to screen %.0f ms".format(
                        receiver.streamToDecoderMs, receiver.decodeToScreenMs
                    )
                } else {
                    ""
                }
            }
        }
    }

    // Display stream: listen for the video, then ask the bridge to start (and keep asking once a
    // second; the bridge stops streaming when the requests stop). Changing the quality restarts it.
    LaunchedEffect(showDisplay && ready, surface, quality.height, quality.fps, quality.mbps) {
        val s = surface
        if (showDisplay && ready && s != null) {
            val height = quality.height
            val fps = quality.fps
            val mbps = quality.mbps
            receiver.start(s)
            try {
                while (true) {
                    currentOnDisplayRequest(true, height, fps, mbps)
                    delay(1000)
                }
            } finally {
                receiver.stop()
                currentOnDisplayRequest(false, height, fps, mbps)
            }
        }
    }
    LaunchedEffect(showDisplay) {
        if (!showDisplay) {
            videoWidth = 0
            videoHeight = 0
            videoStatus = ""
        }
    }

    val dotColor = MaterialTheme.colorScheme.primary
    val ringColor = MaterialTheme.colorScheme.onPrimary
    val hasVideoSize = showDisplay && videoWidth > 0 && videoHeight > 0

    Column(modifier = modifier.fillMaxSize().padding(if (isFocusLocked) 0.dp else 8.dp)) {
        // Lock mode: nothing but the (letterboxed) PC screen / touch pad.
        if (!isFocusLocked) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when {
                    ready -> "Connected over USB Bridge. Touch the pad; the PC reacts as if you touched its screen."
                    transportMode != TransportMode.USB_BRIDGE -> "Needs the USB Bridge transport (USB tethering) with the updated PocketPadXboxBridge.exe running."
                    else -> "Waiting for the PC bridge to connect..."
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Show PC screen",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = if (showDisplay && videoStatus.isNotEmpty()) videoStatus
                    else "Streams the PC display here (${quality.summary})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = showDisplay,
                onCheckedChange = { showDisplay = it },
                enabled = ready
            )
        }

        if (showQualityControls) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DisplayPresets.all.forEach { preset ->
                    FilterChip(
                        selected = !quality.isCustom && quality.presetId == preset.id,
                        onClick = { onSelectPreset(preset.id) },
                        label = { Text(preset.shortLabel) }
                    )
                }
                if (quality.isCustom) {
                    FilterChip(
                        selected = true,
                        onClick = { },
                        label = { Text("custom") }
                    )
                }
            }
        }

        if (showDebug) {
            Text(
                text = "Contacts: ${contacts.size}   Events sent: $eventCount",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp)
            )
            Text(
                text = lastStats?.let {
                    "Last 0.5 s: worst touch gap %.0f ms, worst send %.0f ms, queue %d".format(
                        it.maxInputGapMs, it.maxSendMs, it.maxQueue
                    )
                } ?: "Last 0.5 s: -",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Peak since opening: touch gap %.0f ms, send %.0f ms, queue %d".format(
                    peakGapMs, peakSendMs, peakQueue
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
            )
            if (latencyText.isNotEmpty()) {
                Text(
                    text = latencyText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.padding(bottom = 4.dp))
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = (
                    if (hasVideoSize) {
                        Modifier.aspectRatio(videoWidth.toFloat() / videoHeight.toFloat())
                    } else {
                        Modifier.fillMaxSize()
                    }
                    )
                    .then(
                        if (showDisplay) {
                            Modifier
                        } else {
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        }
                    )
            ) {
                if (showDisplay) {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(h: SurfaceHolder) {
                                        surface = h.surface
                                    }

                                    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) { }

                                    override fun surfaceDestroyed(h: SurfaceHolder) {
                                        surface = null
                                    }
                                })
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                // Touch layer: sits under the gamepad overlay, so a finger that lands on an overlay
                // control belongs to the gamepad and any other finger becomes a PC touch.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                val slots = HashMap<PointerId, Int>()
                                val lastX = IntArray(TOUCH_MAX_CONTACTS)
                                val lastY = IntArray(TOUCH_MAX_CONTACTS)

                                fun send(slot: Int, state: Int, pos: Offset?) {
                                    if (pos != null) {
                                        val w = size.width.coerceAtLeast(1).toFloat()
                                        val h = size.height.coerceAtLeast(1).toFloat()
                                        lastX[slot] = ((pos.x / w).coerceIn(0f, 1f) * TOUCH_MAX_COORD).toInt()
                                        lastY[slot] = ((pos.y / h).coerceIn(0f, 1f) * TOUCH_MAX_COORD).toInt()
                                    }
                                    if (currentReady) {
                                        currentOnTouch(slot, state, lastX[slot], lastY[slot])
                                        eventCounter[0]++
                                    }
                                }

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        for (change in event.changes) {
                                            val id = change.id
                                            val slot = slots[id]
                                            if (change.pressed) {
                                                if (slot == null) {
                                                    if (change.previousPressed) continue
                                                    val free = (0 until TOUCH_MAX_CONTACTS)
                                                        .firstOrNull { it !in slots.values } ?: continue
                                                    slots[id] = free
                                                    contacts[free] = change.position
                                                    send(free, 1, change.position)
                                                } else if (change.position != change.previousPosition) {
                                                    contacts[slot] = change.position
                                                    send(slot, 2, change.position)
                                                }
                                                change.consume()
                                            } else if (slot != null) {
                                                slots.remove(id)
                                                contacts.remove(slot)
                                                send(slot, 0, change.position)
                                                change.consume()
                                            }
                                        }
                                    }
                                } finally {
                                    // Never leave a finger stuck down on the PC if the page is left mid-touch.
                                    for (slot in slots.values) {
                                        send(slot, 3, null)
                                    }
                                    slots.clear()
                                    contacts.clear()
                                }
                            }
                        }
                )
                if (showGamepadOverlay) {
                    GamepadOverlay(
                        alpha = overlayAlpha,
                        enabled = gamepadAvailable,
                        controllerStyle = controllerStyle,
                        onToggleControllerStyle = onToggleControllerStyle,
                        onButtonChange = onGamepadButton,
                        onDpadChange = onGamepadDpad,
                        onLeftStickChange = onGamepadLeftStick,
                        onRightStickChange = onGamepadRightStick,
                        onTriggerChange = onGamepadTrigger,
                        onResetGamepad = onResetGamepad
                    )
                }
                if (showTouchIndicators) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        for ((_, pos) in contacts) {
                            drawCircle(color = dotColor, radius = 36.dp.toPx(), center = pos)
                            drawCircle(color = ringColor, radius = 8.dp.toPx(), center = pos)
                        }
                    }
                }
            }
        }
    }
}
