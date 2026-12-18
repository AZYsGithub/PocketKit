package com.pocketkeyboard.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.pocketkeyboard.media.CameraStreamer
import com.pocketkeyboard.media.MediaForegroundService
import com.pocketkeyboard.media.MicStreamer
import kotlinx.coroutines.delay

private class CameraPreset(val label: String, val width: Int, val height: Int, val fps: Int, val mbps: Int)

private val CAMERA_PRESETS = listOf(
    CameraPreset("480p30", 640, 480, 30, 2),
    CameraPreset("720p30", 1280, 720, 30, 5),
    CameraPreset("1080p30", 1920, 1080, 30, 10),
    CameraPreset("720p60", 1280, 720, 60, 8)
)

private val ROTATION_LABELS = listOf("0°", "90°", "180°", "270°")

/**
 * Phone microphone and camera as PC devices (USB Bridge over USB tethering).
 *
 * Microphone: needs a virtual audio cable on the PC (e.g. VB-CABLE); the bridge plays the phone's
 * audio into "CABLE Input" and apps pick "CABLE Output" as their microphone.
 * Camera: the bridge opens ffplay with the picture; for Zoom / Discord add that window to OBS
 * (Window Capture) and start OBS's Virtual Camera.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaScreen(
    ready: Boolean,
    onAudioRequest: (enable: Boolean) -> Unit,
    onCameraRequest: (enable: Boolean, rotation: Int, mirror: Boolean, fps: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var micOn by rememberSaveable { mutableStateOf(false) }
    var voiceProcessing by rememberSaveable { mutableStateOf(true) }
    var camOn by rememberSaveable { mutableStateOf(false) }
    var useBack by rememberSaveable { mutableStateOf(false) }
    var presetIndex by rememberSaveable { mutableIntStateOf(1) }
    var rotation by rememberSaveable { mutableIntStateOf(0) }
    var mirror by rememberSaveable { mutableStateOf(false) }

    var micStatus by remember { mutableStateOf("") }
    var camStatus by remember { mutableStateOf("") }
    var level by remember { mutableFloatStateOf(0f) }

    val mic = remember { MicStreamer { micStatus = it } }
    val camera = remember { CameraStreamer(context.applicationContext) { camStatus = it } }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) micOn = true else micStatus = "Microphone permission was denied"
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) camOn = true else camStatus = "Camera permission was denied"
    }

    fun has(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val currentOnAudio by androidx.compose.runtime.rememberUpdatedState(onAudioRequest)
    val currentOnCamera by androidx.compose.runtime.rememberUpdatedState(onCameraRequest)

    // Microphone: listen, then keep asking the bridge (once a second) to connect and play it.
    LaunchedEffect(micOn && ready, voiceProcessing) {
        if (micOn && ready) {
            mic.start(voiceProcessing)
            try {
                var tick = 0
                while (true) {
                    if (tick % 10 == 0) currentOnAudio(true)
                    level = mic.level
                    tick++
                    delay(100)
                }
            } finally {
                mic.stop()
                level = 0f
                currentOnAudio(false)
            }
        }
    }

    // Camera: capture + encode + listen; the request loop below makes the bridge open the viewer.
    LaunchedEffect(camOn && ready, useBack, presetIndex) {
        if (camOn && ready) {
            val p = CAMERA_PRESETS[presetIndex]
            camera.start(useBack, p.width, p.height, p.fps, p.mbps)
            try {
                while (true) delay(1000)
            } finally {
                camera.stop()
            }
        }
    }
    LaunchedEffect(camOn && ready, rotation, mirror, presetIndex) {
        if (camOn && ready) {
            val fps = CAMERA_PRESETS[presetIndex].fps
            try {
                while (true) {
                    currentOnCamera(true, rotation, mirror, fps)
                    delay(1000)
                }
            } finally {
                currentOnCamera(false, rotation, mirror, fps)
            }
        }
    }

    // Android 9+ revokes camera/microphone access once the app leaves the foreground: after a short
    // grace period the camera dies with error 3 (ERROR_CAMERA_DISABLED) when the phone sleeps.
    // A foreground service with the matching type keeps both streamers alive with the screen off.
    LaunchedEffect(camOn && ready, micOn && ready) {
        val camActive = camOn && ready
        val micActive = micOn && ready
        if (camActive || micActive) MediaForegroundService.start(context.applicationContext, camActive, micActive)
        else MediaForegroundService.stop(context.applicationContext)
    }
    DisposableEffect(Unit) {
        // Leaving the page (or the app) stops the streamers anyway; drop the notification with them.
        onDispose { MediaForegroundService.stop(context.applicationContext) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = if (ready) {
                "Connected over USB Bridge."
            } else {
                "Needs the USB Bridge transport (USB tethering) with the updated PocketPadXboxBridge.exe running."
            },
            style = MaterialTheme.typography.bodyMedium
        )

        // ── Microphone ──
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Microphone", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use this phone as the PC microphone", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = if (micOn && micStatus.isNotEmpty()) micStatus
                            else "Needs a virtual audio cable on the PC (VB-CABLE); pick \"CABLE Output\" as the microphone in your apps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = micOn,
                        enabled = ready,
                        onCheckedChange = { on ->
                            if (!on) {
                                micOn = false
                            } else if (has(Manifest.permission.RECORD_AUDIO)) {
                                micOn = true
                            } else {
                                micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    )
                }
                if (micOn) {
                    LinearProgressIndicator(
                        progress = { level.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Voice processing", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = "Noise suppression and gain control from the phone. Turn it off for the plain microphone signal.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(checked = voiceProcessing, onCheckedChange = { voiceProcessing = it })
                }
            }
        }

        // ── Camera ──
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Camera", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Send the phone camera to the PC", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = if (camOn && camStatus.isNotEmpty()) camStatus
                            else "Opens a camera window on the PC (needs ffplay.exe next to the bridge). For Zoom / Discord add that window to OBS and start OBS's Virtual Camera.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = camOn,
                        enabled = ready,
                        onCheckedChange = { on ->
                            if (!on) {
                                camOn = false
                            } else if (has(Manifest.permission.CAMERA)) {
                                camOn = true
                            } else {
                                cameraPermission.launch(Manifest.permission.CAMERA)
                            }
                        }
                    )
                }

                Text("Camera", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !useBack, onClick = { useBack = false }, label = { Text("Front") })
                    FilterChip(selected = useBack, onClick = { useBack = true }, label = { Text("Back") })
                }
                Text("Quality", style = MaterialTheme.typography.bodyMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CAMERA_PRESETS.forEachIndexed { index, preset ->
                        FilterChip(
                            selected = presetIndex == index,
                            onClick = { presetIndex = index },
                            label = { Text(preset.label) }
                        )
                    }
                }
                Text("Rotate the picture", style = MaterialTheme.typography.bodyMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ROTATION_LABELS.forEachIndexed { index, label ->
                        FilterChip(
                            selected = rotation == index,
                            onClick = { rotation = index },
                            label = { Text(label) }
                        )
                    }
                    FilterChip(selected = mirror, onClick = { mirror = !mirror }, label = { Text("Mirror") })
                }
                Text(
                    text = "The camera sends its sensor orientation, so if the picture is sideways or upside down on the PC, change Rotate here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
