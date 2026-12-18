package com.pocketkeyboard.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketkeyboard.viewmodel.ControllerStyle
import com.pocketkeyboard.video.DisplayPresets
import com.pocketkeyboard.video.DisplayQuality
import com.pocketkeyboard.viewmodel.FocusUnlockKey
import com.pocketkeyboard.viewmodel.FourKeyBinding
import com.pocketkeyboard.viewmodel.FourKeyCatalog
import com.pocketkeyboard.viewmodel.TabletAspectMode
import com.pocketkeyboard.viewmodel.TabletButtonPosition
import com.pocketkeyboard.viewmodel.TabletInputMode
import com.pocketkeyboard.viewmodel.TabletShortcut
import com.pocketkeyboard.viewmodel.TabletShortcutCatalog
import com.pocketkeyboard.viewmodel.TabletShortcutSide
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Dedicated Settings page for Keyboard, Trackpad, Graphics Tablet, 4K Mode, Focus Lock, and Gamepad.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    holdModifiersMode: Boolean,
    verticalKeyboardTrackpad: Boolean,
    slideToKeys: Boolean,
    slideToKeys4k: Boolean,
    showLockHint: Boolean,
    showTouchDebug: Boolean,
    showTouchIndicators: Boolean,
    displayMonitor: Int,
    showGamepadOverlay: Boolean,
    gamepadOverlayAlpha: Float,
    showQualityOnTouch: Boolean,
    displayQuality: DisplayQuality,
    trackpadSensitivity: Float,
    controllerStyle: ControllerStyle,
    tabletInputMode: TabletInputMode,
    tabletAreaScale: Float,
    tabletAspectMode: TabletAspectMode,
    tabletCustomWidth: Float,
    tabletCustomHeight: Float,
    showTabletButtons: Boolean,
    tabletButtonPosition: TabletButtonPosition,
    showTabletShortcuts: Boolean,
    tabletShortcutCount: Int,
    tabletShortcutSide: TabletShortcutSide,
    tabletShortcuts: List<TabletShortcut>,
    fourKeyBindings: List<FourKeyBinding>,
    fourKeyHaptics: Boolean,
    fourKeyShowKeyNames: Boolean,
    focusUnlockKey: FocusUnlockKey,
    onToggleHoldModifiers: (Boolean) -> Unit,
    onToggleVerticalKeyboardTrackpad: (Boolean) -> Unit,
    onToggleSlideToKeys: (Boolean) -> Unit,
    onToggleSlideToKeys4k: (Boolean) -> Unit,
    onToggleShowLockHint: (Boolean) -> Unit,
    onToggleShowTouchDebug: (Boolean) -> Unit,
    onToggleShowTouchIndicators: (Boolean) -> Unit,
    onSelectDisplayMonitor: (Int) -> Unit,
    onToggleShowGamepadOverlay: (Boolean) -> Unit,
    onSetGamepadOverlayAlpha: (Float) -> Unit,
    onToggleShowQualityOnTouch: (Boolean) -> Unit,
    onSelectDisplayPreset: (String) -> Unit,
    onSetDisplayCustom: (height: Int, fps: Int, mbps: Int) -> Unit,
    onTrackpadSensitivityChange: (Float) -> Unit,
    onSelectControllerStyle: (ControllerStyle) -> Unit,
    onSelectTabletInputMode: (TabletInputMode) -> Unit,
    onTabletAreaScaleChange: (Float) -> Unit,
    onSelectTabletAspectMode: (TabletAspectMode) -> Unit,
    onTabletCustomWidthChange: (Float) -> Unit,
    onTabletCustomHeightChange: (Float) -> Unit,
    onResetTabletArea: () -> Unit,
    onToggleShowTabletButtons: (Boolean) -> Unit,
    onSelectTabletButtonPosition: (TabletButtonPosition) -> Unit,
    onToggleShowTabletShortcuts: (Boolean) -> Unit,
    onSelectTabletShortcutCount: (Int) -> Unit,
    onSelectTabletShortcutSide: (TabletShortcutSide) -> Unit,
    onSetTabletShortcut: (slotIndex: Int, TabletShortcut) -> Unit,
    onApplyTabletShortcutPreset: (List<TabletShortcut>) -> Unit,
    onSetFourKeyBinding: (laneIndex: Int, FourKeyBinding) -> Unit,
    onApplyFourKeyPreset: (List<FourKeyBinding>) -> Unit,
    onToggleFourKeyHaptics: (Boolean) -> Unit,
    onToggleFourKeyShowKeyNames: (Boolean) -> Unit,
    onSelectFocusUnlockKey: (FocusUnlockKey) -> Unit,
    modifier: Modifier = Modifier
) {
    var editingLaneIndex by remember { mutableStateOf<Int?>(null) }
    var editingShortcutSlot by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ── Keyboard & Trackpad Settings ──
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Keyboard & Trackpad",
                    style = MaterialTheme.typography.titleMedium
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Modifier Key Mode",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = if (holdModifiersMode) {
                                "Hold (Momentary): Shift, Ctrl, Alt, Win stay pressed only while held"
                            } else {
                                "Toggle (Sticky): Tap Shift, Ctrl, Alt, Win once to lock, again to release"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Switch(
                            checked = holdModifiersMode,
                            onCheckedChange = onToggleHoldModifiers
                        )
                        Text(
                            text = if (holdModifiersMode) "HOLD" else "TOGGLE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Trackpad on vertical keyboard",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Shows a trackpad below Full Keyboard in portrait mode",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = verticalKeyboardTrackpad,
                        onCheckedChange = onToggleVerticalKeyboardTrackpad
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Slide to other keys",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Full Keyboard: sliding a finger from one key onto another presses the new key and releases the previous one (e.g. D \u2192 F \u2192 J). Modifier keys are not affected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = slideToKeys,
                        onCheckedChange = onToggleSlideToKeys
                    )
                }

                HorizontalDivider()

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Trackpad Sensitivity",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fx", trackpadSensitivity),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = trackpadSensitivity,
                        onValueChange = onTrackpadSensitivityChange,
                        valueRange = 0.5f..2.5f,
                        steps = 7
                    )
                }
            }
        }

        // ── Graphics Tablet Settings ──
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Graphics Tablet (Absolute)",
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = "Pen / Touch Behavior",
                    style = MaterialTheme.typography.bodyLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TabletInputMode.entries.forEach { mode ->
                        FilterChip(
                            selected = tabletInputMode == mode,
                            onClick = { onSelectTabletInputMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Text(
                    text = tabletInputMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider()

                Text(
                    text = "Work Area Ratio",
                    style = MaterialTheme.typography.bodyLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TabletAspectMode.entries.forEach { aspect ->
                        FilterChip(
                            selected = tabletAspectMode == aspect,
                            onClick = { onSelectTabletAspectMode(aspect) },
                            label = { Text(aspect.label) }
                        )
                    }
                }

                if (tabletAspectMode != TabletAspectMode.CUSTOM) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Work Area Size",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "${(tabletAreaScale * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = tabletAreaScale,
                            onValueChange = onTabletAreaScaleChange,
                            valueRange = 0.25f..1.0f,
                            steps = 14
                        )
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Custom Area Width (overrides ratio)",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "${(tabletCustomWidth * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = tabletCustomWidth,
                        onValueChange = onTabletCustomWidthChange,
                        valueRange = 0.20f..1.0f
                    )
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Custom Area Height (overrides ratio)",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "${(tabletCustomHeight * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = tabletCustomHeight,
                        onValueChange = onTabletCustomHeightChange,
                        valueRange = 0.20f..1.0f
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tip: Tap Area in Tablet mode to freely drag & resize corners on screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(onClick = onResetTabletArea) {
                        Text("Reset Area")
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Show Left / Right buttons on Tablet",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Adds physical click buttons below or on the left side of the tablet area",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = showTabletButtons,
                        onCheckedChange = onToggleShowTabletButtons
                    )
                }

                Text(
                    text = "Mouse Button Position",
                    style = MaterialTheme.typography.bodyLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TabletButtonPosition.entries.forEach { position ->
                        FilterChip(
                            selected = tabletButtonPosition == position,
                            onClick = { onSelectTabletButtonPosition(position) },
                            enabled = showTabletButtons,
                            label = { Text(position.label) }
                        )
                    }
                }
                Text(
                    text = tabletButtonPosition.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Landscape Custom Shortcuts",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Shows 1–6 custom shortcut buttons on the side in landscape mode only",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = showTabletShortcuts,
                        onCheckedChange = onToggleShowTabletShortcuts
                    )
                }

                Text(
                    text = "Shortcut Side",
                    style = MaterialTheme.typography.bodyLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TabletShortcutSide.entries.forEach { side ->
                        FilterChip(
                            selected = tabletShortcutSide == side,
                            onClick = { onSelectTabletShortcutSide(side) },
                            enabled = showTabletShortcuts,
                            label = { Text(side.label) }
                        )
                    }
                }
                Text(
                    text = tabletShortcutSide.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "Number of Shortcuts",
                    style = MaterialTheme.typography.bodyLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (count in 1..6) {
                        FilterChip(
                            selected = tabletShortcutCount == count,
                            onClick = { onSelectTabletShortcutCount(count) },
                            enabled = showTabletShortcuts,
                            label = { Text(count.toString()) }
                        )
                    }
                }

                Text(
                    text = "Assigned Shortcuts (tap slot to customize)",
                    style = MaterialTheme.typography.bodyLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (idx in 0 until tabletShortcutCount.coerceIn(1, 6)) {
                        val binding = tabletShortcuts.getOrNull(idx)
                            ?: TabletShortcutCatalog.DEFAULT_SHORTCUTS[idx]
                        OutlinedButton(
                            onClick = { editingShortcutSlot = idx },
                            enabled = showTabletShortcuts
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "S${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = binding.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Shortcut Presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TabletShortcutCatalog.PRESETS.forEach { (presetName, presetList) ->
                        val isSelected = tabletShortcuts.map { it.id } == presetList.map { it.id }
                        FilterChip(
                            selected = isSelected,
                            onClick = { onApplyTabletShortcutPreset(presetList) },
                            enabled = showTabletShortcuts,
                            label = { Text(presetName) }
                        )
                    }
                }
            }
        }

        // ── 4K Rhythm Mode Settings ──
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "4K Rhythm Mode",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Tap any lane below to customize its key binding (supports full 4-finger simultaneous rollover).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (i in 0..3) {
                        val binding = fourKeyBindings.getOrNull(i) ?: FourKeyCatalog.DEFAULT_BINDINGS[i]
                        OutlinedButton(
                            onClick = { editingLaneIndex = i },
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "K${i + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = binding.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Quick Presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FourKeyCatalog.PRESETS.forEach { (presetName, presetBindings) ->
                        val isSelected = fourKeyBindings.map { it.id } == presetBindings.map { it.id }
                        FilterChip(
                            selected = isSelected,
                            onClick = { onApplyFourKeyPreset(presetBindings) },
                            label = { Text(presetName) }
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Show Key Labels on 4K Lanes",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = fourKeyShowKeyNames,
                        onCheckedChange = onToggleFourKeyShowKeyNames
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Haptic Feedback in 4K Mode",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Off by default for crisp rhythm timing",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = fourKeyHaptics,
                        onCheckedChange = onToggleFourKeyHaptics
                    )
                }

                SettingSwitchRow(
                    title = "Slide between lanes",
                    subtitle = "Sliding a finger onto another lane presses that lane and releases the previous one.",
                    checked = slideToKeys4k,
                    onCheckedChange = onToggleSlideToKeys4k
                )
            }
        }

        // ── Focus / Lock Mode Settings ──
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Focus / Lock Mode",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Lock mode hides navigation tabs, disables Back gestures, and keeps the screen awake to prevent accidental touches.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "Physical Key to Exit Lock",
                    style = MaterialTheme.typography.bodyLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FocusUnlockKey.entries.forEach { keyOption ->
                        FilterChip(
                            selected = focusUnlockKey == keyOption,
                            onClick = { onSelectFocusUnlockKey(keyOption) },
                            label = { Text(keyOption.label) }
                        )
                    }
                }
                Text(
                    text = focusUnlockKey.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SettingSwitchRow(
                    title = "Show unlock hint while locked",
                    subtitle = "The small \"Locked \u2022 Press Vol+ to exit\" badge at the top. Off hides it completely.",
                    checked = showLockHint,
                    onCheckedChange = onToggleShowLockHint
                )
            }
        }

        // ── PC Display & Touch Settings ──
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "PC Display & Touch",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Used by the Touch page over USB tethering. The picture needs ffmpeg.exe next to PocketPadXboxBridge.exe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "PC Monitor",
                    style = MaterialTheme.typography.bodyLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    (0..3).forEach { index ->
                        FilterChip(
                            selected = displayMonitor == index,
                            onClick = { onSelectDisplayMonitor(index) },
                            label = { Text(if (index == 0) "Primary" else "Monitor ${index + 1}") }
                        )
                    }
                }
                Text(
                    text = "Which PC monitor the Touch page shows and controls. Monitors after the primary are ordered left to right. For a real extra screen, install a virtual display driver on the PC and set it to Extend (see the README); the bridge console lists the monitors it finds.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "Display Quality",
                    style = MaterialTheme.typography.bodyLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DisplayPresets.all.forEach { preset ->
                        FilterChip(
                            selected = !displayQuality.isCustom && displayQuality.presetId == preset.id,
                            onClick = { onSelectDisplayPreset(preset.id) },
                            label = { Text(preset.label) }
                        )
                    }
                    FilterChip(
                        selected = displayQuality.isCustom,
                        onClick = {
                            onSetDisplayCustom(displayQuality.height, displayQuality.fps, displayQuality.mbps)
                        },
                        label = { Text("Custom") }
                    )
                }
                Text(
                    text = "Current: ${displayQuality.summary}" +
                        if (displayQuality.experimental) {
                            "\nExperimental: needs a fast PC encoder (NVENC / Quick Sync / AMF), a strong USB link and a phone decoder that handles it. Drop to 60 fps if it stutters."
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (displayQuality.isCustom) {
                    Text(
                        text = "Resolution (height)",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DisplayPresets.customHeights.forEach { h ->
                            FilterChip(
                                selected = displayQuality.height == h,
                                onClick = { onSetDisplayCustom(h, displayQuality.fps, displayQuality.mbps) },
                                label = { Text("${h}p") }
                            )
                        }
                    }
                    Text(
                        text = "Frame rate",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DisplayPresets.customFps.forEach { f ->
                            FilterChip(
                                selected = displayQuality.fps == f,
                                onClick = { onSetDisplayCustom(displayQuality.height, f, displayQuality.mbps) },
                                label = { Text("$f fps") }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Bitrate",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "${displayQuality.mbps} Mbps",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = displayQuality.mbps.toFloat(),
                        onValueChange = {
                            onSetDisplayCustom(displayQuality.height, displayQuality.fps, it.roundToInt())
                        },
                        valueRange = 2f..80f,
                        steps = 77
                    )
                }

                HorizontalDivider()

                SettingSwitchRow(
                    title = "Show quality picker on the Touch page",
                    subtitle = "Off: quality can only be changed here in Settings.",
                    checked = showQualityOnTouch,
                    onCheckedChange = onToggleShowQualityOnTouch
                )
                SettingSwitchRow(
                    title = "Gamepad overlay on the Touch page",
                    subtitle = "Draws the virtual gamepad over the PC screen. Only the buttons and sticks take touches; every other touch still goes to the PC. Needs the virtual Xbox controller (ViGEmBus) running in the bridge.",
                    checked = showGamepadOverlay,
                    onCheckedChange = onToggleShowGamepadOverlay
                )
                if (showGamepadOverlay) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Overlay opacity",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "${(gamepadOverlayAlpha * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = gamepadOverlayAlpha,
                        onValueChange = onSetGamepadOverlayAlpha,
                        valueRange = 0.15f..1f
                    )
                }
                SettingSwitchRow(
                    title = "Show touch indicators",
                    subtitle = "A dot under every finger on the Touch page. Off: nothing is drawn over the PC screen.",
                    checked = showTouchIndicators,
                    onCheckedChange = onToggleShowTouchIndicators
                )
                SettingSwitchRow(
                    title = "Show touch debug info",
                    subtitle = "Contact / event counters and worst touch gap, send time and queue on the Touch page.",
                    checked = showTouchDebug,
                    onCheckedChange = onToggleShowTouchDebug
                )
            }
        }

        // ── Controller Layout Settings ──
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Controller Layout",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Choose button labels on the Gamepad tab. Run PocketPadXboxBridge.exe on Windows for Xbox 360 (XInput) support.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (controllerStyle == ControllerStyle.XBOX) {
                        Button(
                            onClick = { onSelectControllerStyle(ControllerStyle.XBOX) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Xbox (A B X Y)")
                        }
                        OutlinedButton(
                            onClick = { onSelectControllerStyle(ControllerStyle.PS5) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("PS5 (✕ ○ □ △)")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onSelectControllerStyle(ControllerStyle.XBOX) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Xbox (A B X Y)")
                        }
                        Button(
                            onClick = { onSelectControllerStyle(ControllerStyle.PS5) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("PS5 (✕ ○ □ △)")
                        }
                    }
                }
            }
        }
    }

    val laneToEdit = editingLaneIndex
    if (laneToEdit != null) {
        val currentBinding = fourKeyBindings.getOrNull(laneToEdit)
        AlertDialog(
            onDismissRequest = { editingLaneIndex = null },
            title = { Text("Assign Key for Lane ${laneToEdit + 1}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FourKeyCatalog.ALL_KEYS.forEach { option ->
                            FilterChip(
                                selected = currentBinding?.id == option.id,
                                onClick = {
                                    onSetFourKeyBinding(laneToEdit, option)
                                    editingLaneIndex = null
                                },
                                label = { Text(option.label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingLaneIndex = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    val shortcutSlot = editingShortcutSlot
    if (shortcutSlot != null) {
        val currentShortcut = tabletShortcuts.getOrNull(shortcutSlot)
        AlertDialog(
            onDismissRequest = { editingShortcutSlot = null },
            title = { Text("Assign Shortcut S${shortcutSlot + 1}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TabletShortcutCatalog.ALL_SHORTCUTS.forEach { option ->
                            FilterChip(
                                selected = currentShortcut?.id == option.id,
                                onClick = {
                                    onSetTabletShortcut(shortcutSlot, option)
                                    editingShortcutSlot = null
                                },
                                label = { Text(option.label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingShortcutSlot = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
