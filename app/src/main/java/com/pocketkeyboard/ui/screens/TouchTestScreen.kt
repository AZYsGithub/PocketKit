package com.pocketkeyboard.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.pocketkeyboard.hid.HidReportSender
import com.pocketkeyboard.viewmodel.TransportMode
import kotlinx.coroutines.delay

private const val TOUCH_MAX_COORD = 32767
private const val TOUCH_MAX_CONTACTS = 10

/**
 * Multi-touch injection test (USB Bridge only).
 *
 * Every finger on the pad becomes a real touch contact on the PC's primary display, mapped
 * edge to edge (left/top of the pad = left/top of the screen). Requires the updated
 * PocketPadXboxBridge.exe, which injects the contacts with InjectTouchInput.
 */
@Composable
fun TouchTestScreen(
    hidArmed: Boolean,
    transportMode: TransportMode,
    onTouch: (id: Int, state: Int, x: Int, y: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ready = hidArmed && transportMode == TransportMode.USB_BRIDGE
    val currentOnTouch by rememberUpdatedState(onTouch)
    val currentReady by rememberUpdatedState(ready)

    val contacts = remember { mutableStateMapOf<Int, Offset>() }
    val eventCounter = remember { IntArray(1) }
    var eventCount by remember { mutableIntStateOf(0) }
    var lastStats by remember { mutableStateOf<HidReportSender.TouchStats?>(null) }
    var peakGapMs by remember { mutableStateOf(0f) }
    var peakSendMs by remember { mutableStateOf(0f) }
    var peakQueue by remember { mutableIntStateOf(0) }

    // Publish counters and diagnostics twice a second instead of on every touch event.
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            eventCount = eventCounter[0]
            val st = HidReportSender.consumeTouchStats()
            lastStats = st
            if (st.maxInputGapMs > peakGapMs) peakGapMs = st.maxInputGapMs
            if (st.maxSendMs > peakSendMs) peakSendMs = st.maxSendMs
            if (st.maxQueue > peakQueue) peakQueue = st.maxQueue
        }
    }
    val dotColor = MaterialTheme.colorScheme.primary
    val ringColor = MaterialTheme.colorScheme.onPrimary

    Column(modifier = modifier.fillMaxSize().padding(8.dp)) {
        Text(
            text = when {
                ready -> "Touch test: connected over USB Bridge. Touch the pad below; the PC should react as if you touched its screen."
                transportMode != TransportMode.USB_BRIDGE -> "Touch test needs the USB Bridge transport (USB tethering or ADB) with the updated PocketPadXboxBridge.exe running."
                else -> "Waiting for the PC bridge to connect..."
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
        )
        Text(
            text = "Contacts: ${contacts.size}   Events sent: $eventCount",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)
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
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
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
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                for ((_, pos) in contacts) {
                    drawCircle(color = dotColor, radius = 36.dp.toPx(), center = pos)
                    drawCircle(color = ringColor, radius = 8.dp.toPx(), center = pos)
                }
            }
        }
    }
}
