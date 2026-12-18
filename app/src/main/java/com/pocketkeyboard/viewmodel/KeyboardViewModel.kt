package com.pocketkeyboard.viewmodel

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocketkeyboard.hid.BluetoothGamepadBridgeServer
import com.pocketkeyboard.hid.BluetoothHidManager
import com.pocketkeyboard.hid.BluetoothHidSnapshot
import com.pocketkeyboard.hid.BluetoothHidState
import com.pocketkeyboard.hid.GadgetEnvironment
import com.pocketkeyboard.hid.HidCharMapper
import com.pocketkeyboard.hid.HidDescriptors
import com.pocketkeyboard.hid.HidGamepadMap
import com.pocketkeyboard.hid.HidKeyMap
import com.pocketkeyboard.hid.HidReportSender
import com.pocketkeyboard.hid.UsbBridgeServer
import com.pocketkeyboard.hid.UsbBridgeStatus
import com.pocketkeyboard.hid.UsbGadgetManager
import com.pocketkeyboard.root.RootShell
import com.pocketkeyboard.ui.components.KeyDef
import com.pocketkeyboard.video.DisplayPresets
import com.pocketkeyboard.video.DisplayQuality
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class ConnectionStatus {
    DISCONNECTED, CONNECTING, CONNECTED, ERROR
}

enum class TransportMode {
    BLUETOOTH,
    USB_BRIDGE,
    USB_ROOT
}

enum class ControllerStyle {
    XBOX,
    PS5
}

enum class TabletInputMode(val label: String, val description: String) {
    DRAW("Draw", "Touch & drag holds Left Click (like pen on paper)"),
    HOVER("Hover (osu!)", "Touch moves cursor without clicking — use keyboard/buttons to click"),
    TAP_CLICK("Tap-Click", "Drag moves cursor; quick tap sends a Left Click")
}

enum class TabletAspectMode(val label: String, val ratio: Float?) {
    FULL("Full Pad", null),
    RATIO_1_1("1:1", 1f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_16_10("16:10", 16f / 10f),
    RATIO_16_9("16:9", 16f / 9f),
    CUSTOM("Custom", null)
}

enum class TabletButtonPosition(val label: String, val description: String) {
    BOTTOM("Bottom", "Places Left and Right click buttons horizontally below the tablet area"),
    LEFT("Left", "Places Left and Right click buttons vertically along the left side for left-thumb clicking")
}

enum class TabletShortcutSide(val label: String, val description: String) {
    LEFT("Left Side", "Shows 1–6 custom shortcuts along the left edge in landscape mode"),
    RIGHT("Right Side", "Shows 1–6 custom shortcuts along the right edge in landscape mode")
}

data class TabletShortcut(
    val id: String,
    val label: String,
    val modifiers: Int = HidKeyMap.MOD_NONE,
    val hidKeyCode: Int = HidKeyMap.KEY_NONE,
    val mouseButtonMask: Int = 0
)

object TabletShortcutCatalog {
    private val TOOL_SHORTCUTS = listOf(
        TabletShortcut("CTRL_Z", "Undo", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_Z),
        TabletShortcut("CTRL_Y", "Redo", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_Y),
        TabletShortcut("CTRL_SHIFT_Z", "Redo+", HidKeyMap.MOD_LCTRL or HidKeyMap.MOD_LSHIFT, HidKeyMap.KEY_Z),
        TabletShortcut("CTRL_S", "Save", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_S),
        TabletShortcut("CTRL_C", "Copy", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_C),
        TabletShortcut("CTRL_V", "Paste", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_V),
        TabletShortcut("CTRL_X", "Cut", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_X),
        TabletShortcut("CTRL_A", "Sel All", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_A),
        TabletShortcut("CTRL_D", "Desel", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_D),
        TabletShortcut("CTRL_PLUS", "Zoom+", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_EQUAL),
        TabletShortcut("CTRL_MINUS", "Zoom-", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_MINUS),
        TabletShortcut("CTRL_0", "Fit", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_0),
        TabletShortcut("KEY_SPACE", "Pan", HidKeyMap.MOD_NONE, HidKeyMap.KEY_SPACE),
        TabletShortcut("KEY_B", "Brush", HidKeyMap.MOD_NONE, HidKeyMap.KEY_B),
        TabletShortcut("KEY_E", "Eraser", HidKeyMap.MOD_NONE, HidKeyMap.KEY_E),
        TabletShortcut("KEY_I", "Picker", HidKeyMap.MOD_NONE, HidKeyMap.KEY_I),
        TabletShortcut("KEY_L", "Lasso", HidKeyMap.MOD_NONE, HidKeyMap.KEY_L),
        TabletShortcut("KEY_G", "Fill", HidKeyMap.MOD_NONE, HidKeyMap.KEY_G),
        TabletShortcut("KEY_V", "Move", HidKeyMap.MOD_NONE, HidKeyMap.KEY_V),
        TabletShortcut("KEY_M", "Marquee", HidKeyMap.MOD_NONE, HidKeyMap.KEY_M),
        TabletShortcut("KEY_LEFTBRACE", "Size -", HidKeyMap.MOD_NONE, HidKeyMap.KEY_LEFTBRACE),
        TabletShortcut("KEY_RIGHTBRACE", "Size +", HidKeyMap.MOD_NONE, HidKeyMap.KEY_RIGHTBRACE),
        TabletShortcut("KEY_Z", "Z", HidKeyMap.MOD_NONE, HidKeyMap.KEY_Z),
        TabletShortcut("KEY_X", "X", HidKeyMap.MOD_NONE, HidKeyMap.KEY_X),
        TabletShortcut("KEY_ESC", "Esc", HidKeyMap.MOD_NONE, HidKeyMap.KEY_ESC),
        TabletShortcut("KEY_TAB", "Tab", HidKeyMap.MOD_NONE, HidKeyMap.KEY_TAB),
        TabletShortcut("KEY_ENTER", "Enter", HidKeyMap.MOD_NONE, HidKeyMap.KEY_ENTER),
        TabletShortcut("KEY_BACKSPACE", "Bksp", HidKeyMap.MOD_NONE, HidKeyMap.KEY_BACKSPACE),
        TabletShortcut("KEY_DELETE", "Del", HidKeyMap.MOD_NONE, HidKeyMap.KEY_DELETE),
        TabletShortcut("MOD_LSHIFT", "Shift", HidKeyMap.MOD_LSHIFT, HidKeyMap.KEY_NONE),
        TabletShortcut("MOD_LCTRL", "Ctrl", HidKeyMap.MOD_LCTRL, HidKeyMap.KEY_NONE),
        TabletShortcut("MOD_LALT", "Alt", HidKeyMap.MOD_LALT, HidKeyMap.KEY_NONE),
        TabletShortcut("MOUSE_LEFT", "L-Click", mouseButtonMask = HidReportSender.MOUSE_LEFT),
        TabletShortcut("MOUSE_RIGHT", "R-Click", mouseButtonMask = HidReportSender.MOUSE_RIGHT),
        TabletShortcut("MOUSE_MIDDLE", "M-Click", mouseButtonMask = HidReportSender.MOUSE_MIDDLE)
    )

    val ALL_SHORTCUTS: List<TabletShortcut> = buildList {
        addAll(TOOL_SHORTCUTS)
        val existingIds = TOOL_SHORTCUTS.mapTo(HashSet()) { it.id }
        for (c in 'A'..'Z') {
            val id = "KEY_$c"
            if (id !in existingIds) {
                add(TabletShortcut(id, c.toString(), HidKeyMap.MOD_NONE, HidKeyMap.KEY_A + (c - 'A')))
            }
        }
        for (c in '1'..'9') {
            add(TabletShortcut("KEY_$c", c.toString(), HidKeyMap.MOD_NONE, HidKeyMap.KEY_1 + (c - '1')))
        }
        add(TabletShortcut("KEY_0", "0", HidKeyMap.MOD_NONE, HidKeyMap.KEY_0))
        for (f in 1..12) {
            add(TabletShortcut("KEY_F$f", "F$f", HidKeyMap.MOD_NONE, HidKeyMap.KEY_F1 + (f - 1)))
        }
    }

    private val BY_ID: Map<String, TabletShortcut> = ALL_SHORTCUTS.associateBy { it.id }

    fun findById(id: String?): TabletShortcut? = id?.let { BY_ID[it] }

    val DEFAULT_SHORTCUTS: List<TabletShortcut> = listOf(
        findById("CTRL_Z")!!,
        findById("CTRL_Y")!!,
        findById("KEY_SPACE")!!,
        findById("KEY_B")!!,
        findById("KEY_E")!!,
        findById("MOD_LSHIFT")!!
    )

    val PRESETS: List<Pair<String, List<TabletShortcut>>> = listOf(
        "Drawing" to DEFAULT_SHORTCUTS,
        "Brush Size" to listOf("CTRL_Z", "CTRL_Y", "KEY_LEFTBRACE", "KEY_RIGHTBRACE", "KEY_I", "KEY_SPACE").map { findById(it)!! },
        "osu!" to listOf("KEY_Z", "KEY_X", "KEY_ESC", "KEY_TAB", "MOUSE_LEFT", "MOUSE_RIGHT").map { findById(it)!! }
    )
}

enum class FocusUnlockKey(val label: String, val shortHint: String, val description: String) {
    ANY_VOLUME("Volume Up or Down", "Vol+ / Vol-", "Press either Volume key once (or Power off) to exit Lock mode"),
    VOLUME_UP("Volume Up", "Vol+", "Press Volume Up once (or Power off) to exit Lock mode"),
    VOLUME_DOWN("Volume Down", "Vol-", "Press Volume Down once (or Power off) to exit Lock mode"),
    DOUBLE_VOLUME("Double-Press Volume", "2× Vol", "Double-press any Volume key (or Power off) to exit Lock mode")
}

data class FourKeyBinding(
    val id: String,
    val label: String,
    val hidKeyCode: Int = HidKeyMap.KEY_NONE,
    val modifier: Int = HidKeyMap.MOD_NONE
)

object FourKeyCatalog {
    val ALL_KEYS: List<FourKeyBinding> = buildList {
        for (c in 'A'..'Z') {
            val code = HidKeyMap.KEY_A + (c - 'A')
            add(FourKeyBinding(id = "KEY_$c", label = c.toString(), hidKeyCode = code))
        }
        for (c in '1'..'9') {
            val code = HidKeyMap.KEY_1 + (c - '1')
            add(FourKeyBinding(id = "KEY_$c", label = c.toString(), hidKeyCode = code))
        }
        add(FourKeyBinding("KEY_0", "0", HidKeyMap.KEY_0))
        add(FourKeyBinding("KEY_SPACE", "Space", HidKeyMap.KEY_SPACE))
        add(FourKeyBinding("KEY_ENTER", "Enter", HidKeyMap.KEY_ENTER))
        add(FourKeyBinding("KEY_TAB", "Tab", HidKeyMap.KEY_TAB))
        add(FourKeyBinding("KEY_ESC", "Esc", HidKeyMap.KEY_ESC))
        add(FourKeyBinding("KEY_BACKSPACE", "Bksp", HidKeyMap.KEY_BACKSPACE))
        add(FourKeyBinding("KEY_LEFT", "←", HidKeyMap.KEY_LEFT))
        add(FourKeyBinding("KEY_DOWN", "↓", HidKeyMap.KEY_DOWN))
        add(FourKeyBinding("KEY_UP", "↑", HidKeyMap.KEY_UP))
        add(FourKeyBinding("KEY_RIGHT", "→", HidKeyMap.KEY_RIGHT))
        add(FourKeyBinding("KEY_SEMICOLON", ";", HidKeyMap.KEY_SEMICOLON))
        add(FourKeyBinding("KEY_APOSTROPHE", "'", HidKeyMap.KEY_APOSTROPHE))
        add(FourKeyBinding("KEY_COMMA", ",", HidKeyMap.KEY_COMMA))
        add(FourKeyBinding("KEY_DOT", ".", HidKeyMap.KEY_DOT))
        add(FourKeyBinding("KEY_SLASH", "/", HidKeyMap.KEY_SLASH))
        add(FourKeyBinding("KEY_LEFTBRACE", "[", HidKeyMap.KEY_LEFTBRACE))
        add(FourKeyBinding("KEY_RIGHTBRACE", "]", HidKeyMap.KEY_RIGHTBRACE))
        add(FourKeyBinding("KEY_MINUS", "-", HidKeyMap.KEY_MINUS))
        add(FourKeyBinding("KEY_EQUAL", "=", HidKeyMap.KEY_EQUAL))
        add(FourKeyBinding("KEY_GRAVE", "`", HidKeyMap.KEY_GRAVE))
        add(FourKeyBinding("KEY_BACKSLASH", "\\", HidKeyMap.KEY_BACKSLASH))
        add(FourKeyBinding("MOD_LSHIFT", "LShift", modifier = HidKeyMap.MOD_LSHIFT))
        add(FourKeyBinding("MOD_RSHIFT", "RShift", modifier = HidKeyMap.MOD_RSHIFT))
        add(FourKeyBinding("MOD_LCTRL", "LCtrl", modifier = HidKeyMap.MOD_LCTRL))
        add(FourKeyBinding("MOD_RCTRL", "RCtrl", modifier = HidKeyMap.MOD_RCTRL))
        add(FourKeyBinding("MOD_LALT", "LAlt", modifier = HidKeyMap.MOD_LALT))
        add(FourKeyBinding("MOD_RALT", "RAlt", modifier = HidKeyMap.MOD_RALT))
    }

    private val BY_ID: Map<String, FourKeyBinding> = ALL_KEYS.associateBy { it.id }

    fun findById(id: String?): FourKeyBinding? = id?.let { BY_ID[it] }

    val DEFAULT_BINDINGS: List<FourKeyBinding> = listOf(
        findById("KEY_D")!!,
        findById("KEY_F")!!,
        findById("KEY_J")!!,
        findById("KEY_K")!!
    )

    val PRESETS: List<Pair<String, List<FourKeyBinding>>> = listOf(
        "D F J K" to DEFAULT_BINDINGS,
        "A S K L" to listOf(findById("KEY_A")!!, findById("KEY_S")!!, findById("KEY_K")!!, findById("KEY_L")!!),
        "Z X . /" to listOf(findById("KEY_Z")!!, findById("KEY_X")!!, findById("KEY_DOT")!!, findById("KEY_SLASH")!!),
        "← ↓ ↑ →" to listOf(findById("KEY_LEFT")!!, findById("KEY_DOWN")!!, findById("KEY_UP")!!, findById("KEY_RIGHT")!!)
    )
}

class KeyboardViewModel(application: Application) : AndroidViewModel(application) {

    // ── Transport & Bluetooth state flows ──

    private val _transportMode = MutableStateFlow(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            TransportMode.BLUETOOTH
        } else {
            TransportMode.USB_ROOT
        }
    )
    val transportMode: StateFlow<TransportMode> = _transportMode.asStateFlow()

    private val _bluetoothSnapshot = MutableStateFlow(
        BluetoothHidSnapshot(
            state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                BluetoothHidState.IDLE
            } else {
                BluetoothHidState.UNSUPPORTED
            },
            errorMessage = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                "Bluetooth HID Device mode requires Android 9 (API 28) or higher."
            } else {
                null
            }
        )
    )
    val bluetoothSnapshot: StateFlow<BluetoothHidSnapshot> = _bluetoothSnapshot.asStateFlow()

    // ── Root / USB Gadget state flows ──

    private val _rootAvailable = MutableStateFlow(false)
    val rootAvailable: StateFlow<Boolean> = _rootAvailable.asStateFlow()

    private val _gadgetEnvironment = MutableStateFlow<GadgetEnvironment?>(null)
    val gadgetEnvironment: StateFlow<GadgetEnvironment?> = _gadgetEnvironment.asStateFlow()

    // ── Shared active HID & UI state flows ──

    private val prefs = application.getSharedPreferences("pocket_keyboard_prefs", Context.MODE_PRIVATE)

    private val _hidArmed = MutableStateFlow(false)
    val hidArmed: StateFlow<Boolean> = _hidArmed.asStateFlow()

    private val _mouseAvailable = MutableStateFlow(false)
    val mouseAvailable: StateFlow<Boolean> = _mouseAvailable.asStateFlow()

    private val _gamepadAvailable = MutableStateFlow(false)
    val gamepadAvailable: StateFlow<Boolean> = _gamepadAvailable.asStateFlow()

    private val _tabletAvailable = MutableStateFlow(false)
    val tabletAvailable: StateFlow<Boolean> = _tabletAvailable.asStateFlow()

    private val _bluetoothBridgeHost = MutableStateFlow<String?>(null)
    val bluetoothBridgeHost: StateFlow<String?> = _bluetoothBridgeHost.asStateFlow()

    private val _usbBridgeStatus = MutableStateFlow(UsbBridgeStatus())
    val usbBridgeStatus: StateFlow<UsbBridgeStatus> = _usbBridgeStatus.asStateFlow()

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _shiftActive = MutableStateFlow(false)
    val shiftActive: StateFlow<Boolean> = _shiftActive.asStateFlow()

    private val _capsLockActive = MutableStateFlow(false)
    val capsLockActive: StateFlow<Boolean> = _capsLockActive.asStateFlow()

    private val _activeModifiers = MutableStateFlow<Set<Int>>(emptySet())
    val activeModifiers: StateFlow<Set<Int>> = _activeModifiers.asStateFlow()

    // false = Toggle (press to lock/unlock), true = Hold (press to hold, release to release)
    private val _holdModifiersMode = MutableStateFlow(
        prefs.getBoolean("hold_modifiers_mode", false)
    )
    val holdModifiersMode: StateFlow<Boolean> = _holdModifiersMode.asStateFlow()

    // Shows a trackpad below Full Keyboard when in portrait orientation
    private val _verticalKeyboardTrackpad = MutableStateFlow(
        prefs.getBoolean("vertical_keyboard_trackpad", true)
    )
    val verticalKeyboardTrackpad: StateFlow<Boolean> = _verticalKeyboardTrackpad.asStateFlow()

    // Full Keyboard: dragging a finger from one key onto another presses the new key and releases the old one
    private val _slideToKeys = MutableStateFlow(
        prefs.getBoolean("slide_to_keys", false)
    )
    val slideToKeys: StateFlow<Boolean> = _slideToKeys.asStateFlow()

    // 4K mode: sliding a finger from one lane onto another presses the new lane and releases the old one
    private val _slideToKeys4k = MutableStateFlow(
        prefs.getBoolean("slide_to_keys_4k", false)
    )
    val slideToKeys4k: StateFlow<Boolean> = _slideToKeys4k.asStateFlow()

    // "Locked - press Vol+ to exit" badge while Lock mode is active
    private val _showLockHint = MutableStateFlow(
        prefs.getBoolean("show_lock_hint", true)
    )
    val showLockHint: StateFlow<Boolean> = _showLockHint.asStateFlow()

    // Touch page: debug counters / quality picker visibility
    private val _showTouchDebug = MutableStateFlow(
        prefs.getBoolean("show_touch_debug", false)
    )
    val showTouchDebug: StateFlow<Boolean> = _showTouchDebug.asStateFlow()

    private val _showQualityOnTouch = MutableStateFlow(
        prefs.getBoolean("show_quality_on_touch", true)
    )
    val showQualityOnTouch: StateFlow<Boolean> = _showQualityOnTouch.asStateFlow()

    // Touch page: draw a dot under every finger
    private val _showTouchIndicators = MutableStateFlow(
        prefs.getBoolean("show_touch_indicators", true)
    )
    val showTouchIndicators: StateFlow<Boolean> = _showTouchIndicators.asStateFlow()

    // Which PC monitor the Touch page shows and controls (0 = primary, 1.. = extended / virtual monitors)
    private val _displayMonitor = MutableStateFlow(
        prefs.getInt("display_monitor", 0).coerceIn(0, 7).also { HidReportSender.touchMonitor = it }
    )
    val displayMonitor: StateFlow<Int> = _displayMonitor.asStateFlow()

    // Touch page: translucent virtual gamepad drawn over the PC screen
    private val _showGamepadOverlay = MutableStateFlow(
        prefs.getBoolean("show_gamepad_overlay", false)
    )
    val showGamepadOverlay: StateFlow<Boolean> = _showGamepadOverlay.asStateFlow()

    private val _gamepadOverlayAlpha = MutableStateFlow(
        prefs.getFloat("gamepad_overlay_alpha", 0.5f).coerceIn(0.15f, 1f)
    )
    val gamepadOverlayAlpha: StateFlow<Float> = _gamepadOverlayAlpha.asStateFlow()

    // PC display stream quality (preset id, or "custom" with its own values)
    private val _displayQuality = MutableStateFlow(
        DisplayQuality(
            presetId = prefs.getString("display_preset", DisplayPresets.DEFAULT_ID) ?: DisplayPresets.DEFAULT_ID,
            customHeight = prefs.getInt("display_custom_height", 1080).coerceIn(240, 2160),
            customFps = prefs.getInt("display_custom_fps", 60).coerceIn(15, 120),
            customMbps = prefs.getInt("display_custom_mbps", 20).coerceIn(2, 80)
        )
    )
    val displayQuality: StateFlow<DisplayQuality> = _displayQuality.asStateFlow()

    // Trackpad pointer sensitivity multiplier (0.5x - 2.5x)
    private val _trackpadSensitivity = MutableStateFlow(
        prefs.getFloat("trackpad_sensitivity", 1.25f).coerceIn(0.5f, 2.5f)
    )
    val trackpadSensitivity: StateFlow<Float> = _trackpadSensitivity.asStateFlow()

    // Virtual controller visual style (Xbox A/B/X/Y default for PC, or PS5 DualSense)
    private val _controllerStyle = MutableStateFlow(
        prefs.getString("controller_style", null)?.let { name ->
            ControllerStyle.entries.firstOrNull { it.name == name }
        } ?: ControllerStyle.XBOX
    )
    val controllerStyle: StateFlow<ControllerStyle> = _controllerStyle.asStateFlow()

    // Graphics Tablet settings
    private val _tabletInputMode = MutableStateFlow(
        prefs.getString("tablet_input_mode", null)?.let { name ->
            TabletInputMode.entries.firstOrNull { it.name == name }
        } ?: TabletInputMode.HOVER
    )
    val tabletInputMode: StateFlow<TabletInputMode> = _tabletInputMode.asStateFlow()

    private val _tabletAreaScale = MutableStateFlow(
        prefs.getFloat("tablet_area_scale", 1.0f).coerceIn(0.25f, 1.0f)
    )
    val tabletAreaScale: StateFlow<Float> = _tabletAreaScale.asStateFlow()

    private val _tabletAspectMode = MutableStateFlow(
        prefs.getString("tablet_aspect_mode", null)?.let { name ->
            TabletAspectMode.entries.firstOrNull { it.name == name }
        } ?: TabletAspectMode.FULL
    )
    val tabletAspectMode: StateFlow<TabletAspectMode> = _tabletAspectMode.asStateFlow()

    private val _tabletCustomWidth = MutableStateFlow(
        prefs.getFloat("tablet_custom_width", 0.85f).coerceIn(0.20f, 1.0f)
    )
    val tabletCustomWidth: StateFlow<Float> = _tabletCustomWidth.asStateFlow()

    private val _tabletCustomHeight = MutableStateFlow(
        prefs.getFloat("tablet_custom_height", 0.85f).coerceIn(0.20f, 1.0f)
    )
    val tabletCustomHeight: StateFlow<Float> = _tabletCustomHeight.asStateFlow()

    private val _tabletAreaOffsetX = MutableStateFlow(
        prefs.getFloat("tablet_area_offset_x", 0.5f).coerceIn(0f, 1f)
    )
    val tabletAreaOffsetX: StateFlow<Float> = _tabletAreaOffsetX.asStateFlow()

    private val _tabletAreaOffsetY = MutableStateFlow(
        prefs.getFloat("tablet_area_offset_y", 0.5f).coerceIn(0f, 1f)
    )
    val tabletAreaOffsetY: StateFlow<Float> = _tabletAreaOffsetY.asStateFlow()

    private val _showTabletButtons = MutableStateFlow(
        prefs.getBoolean("show_tablet_buttons", true)
    )
    val showTabletButtons: StateFlow<Boolean> = _showTabletButtons.asStateFlow()

    private val _tabletButtonPosition = MutableStateFlow(
        prefs.getString("tablet_button_position", null)?.let { name ->
            TabletButtonPosition.entries.firstOrNull { it.name == name }
        } ?: TabletButtonPosition.BOTTOM
    )
    val tabletButtonPosition: StateFlow<TabletButtonPosition> = _tabletButtonPosition.asStateFlow()

    // Landscape-only custom Tablet shortcuts (1-6 slots on left or right side)
    private val _showTabletShortcuts = MutableStateFlow(
        prefs.getBoolean("show_tablet_shortcuts", true)
    )
    val showTabletShortcuts: StateFlow<Boolean> = _showTabletShortcuts.asStateFlow()

    private val _tabletShortcutCount = MutableStateFlow(
        prefs.getInt("tablet_shortcut_count", 4).coerceIn(1, 6)
    )
    val tabletShortcutCount: StateFlow<Int> = _tabletShortcutCount.asStateFlow()

    private val _tabletShortcutSide = MutableStateFlow(
        prefs.getString("tablet_shortcut_side", null)?.let { name ->
            TabletShortcutSide.entries.firstOrNull { it.name == name }
        } ?: TabletShortcutSide.LEFT
    )
    val tabletShortcutSide: StateFlow<TabletShortcutSide> = _tabletShortcutSide.asStateFlow()

    private val _tabletShortcuts = MutableStateFlow(
        (0..5).map { idx ->
            TabletShortcutCatalog.findById(prefs.getString("tablet_shortcut_$idx", null))
                ?: TabletShortcutCatalog.DEFAULT_SHORTCUTS[idx]
        }
    )
    val tabletShortcuts: StateFlow<List<TabletShortcut>> = _tabletShortcuts.asStateFlow()

    @Volatile
    var isLowLatencyTouchActive: Boolean = false
        private set

    fun setLowLatencyTouchActive(active: Boolean) {
        isLowLatencyTouchActive = active
    }

    // 4K Rhythm Mode settings
    private val _fourKeyBindings = MutableStateFlow(
        listOf(
            FourKeyCatalog.findById(prefs.getString("four_key_0", null)) ?: FourKeyCatalog.DEFAULT_BINDINGS[0],
            FourKeyCatalog.findById(prefs.getString("four_key_1", null)) ?: FourKeyCatalog.DEFAULT_BINDINGS[1],
            FourKeyCatalog.findById(prefs.getString("four_key_2", null)) ?: FourKeyCatalog.DEFAULT_BINDINGS[2],
            FourKeyCatalog.findById(prefs.getString("four_key_3", null)) ?: FourKeyCatalog.DEFAULT_BINDINGS[3]
        )
    )
    val fourKeyBindings: StateFlow<List<FourKeyBinding>> = _fourKeyBindings.asStateFlow()

    private val _fourKeyHaptics = MutableStateFlow(
        prefs.getBoolean("four_key_haptics", false)
    )
    val fourKeyHaptics: StateFlow<Boolean> = _fourKeyHaptics.asStateFlow()

    private val _fourKeyShowKeyNames = MutableStateFlow(
        prefs.getBoolean("four_key_show_names", true)
    )
    val fourKeyShowKeyNames: StateFlow<Boolean> = _fourKeyShowKeyNames.asStateFlow()

    // Focus / Lock Mode state
    private val _isFocusLocked = MutableStateFlow(false)
    val isFocusLocked: StateFlow<Boolean> = _isFocusLocked.asStateFlow()

    private val _focusUnlockKey = MutableStateFlow(
        prefs.getString("focus_unlock_key", null)?.let { name ->
            FocusUnlockKey.entries.firstOrNull { it.name == name }
        } ?: FocusUnlockKey.ANY_VOLUME
    )
    val focusUnlockKey: StateFlow<FocusUnlockKey> = _focusUnlockKey.asStateFlow()

    private val _quickTypeText = MutableStateFlow("")
    val quickTypeText: StateFlow<String> = _quickTypeText.asStateFlow()

    // Current modifier bitmask and 6-KRO key state protected by kbdStateLock
    private val kbdStateLock = Any()
    private var currentModifiers: Int = 0
    private val heldNormalKeys = LinkedHashSet<Int>()
    private val fourKeyHeld = BooleanArray(4)
    private val tabletShortcutHeld = BooleanArray(6)

    // Current mouse & tablet button bitmasks (bit0=Left, bit1=Right, bit2=Middle)
    private var currentMouseButtons: Int = 0
    private var currentTabletButtons: Int = 0
    private var tabletPenTipDown: Boolean = false
    private var lastTabletX: Int = HidDescriptors.TABLET_MAX_COORD / 2
    private var lastTabletY: Int = HidDescriptors.TABLET_MAX_COORD / 2

    // Current gamepad state protected by gamepadLock
    private val gamepadLock = Any()
    private var gamepadButtons: Int = 0
    private var gamepadHat: Int = HidGamepadMap.HAT_NEUTRAL
    private var gamepadLx: Int = HidGamepadMap.AXIS_CENTER
    private var gamepadLy: Int = HidGamepadMap.AXIS_CENTER
    private var gamepadRx: Int = HidGamepadMap.AXIS_CENTER
    private var gamepadRy: Int = HidGamepadMap.AXIS_CENTER
    private var gamepadL2: Int = 0
    private var gamepadR2: Int = 0

    @Volatile
    private var btHostConnected: Boolean = false

    @Volatile
    private var btBridgeConnected: Boolean = false

    private var btSenderOpen: Boolean = false
    private val btSessionMutex = Mutex()

    private var usbBridgeSenderOpen: Boolean = false
    private val usbBridgeMutex = Mutex()

    private var bluetoothHidManager: BluetoothHidManager? = null
    private var bluetoothGamepadBridge: BluetoothGamepadBridgeServer? = null
    private val usbBridgeServer: UsbBridgeServer = UsbBridgeServer { connected, _ ->
        viewModelScope.launch {
            syncUsbBridgeSession(connected)
        }
    }

    init {
        viewModelScope.launch {
            usbBridgeServer.status.collect { st ->
                _usbBridgeStatus.value = st
                if (_transportMode.value == TransportMode.USB_BRIDGE &&
                    st.errorMessage != null &&
                    !st.isConnected
                ) {
                    _errorMessage.value = st.errorMessage
                }
            }
        }

        val bridge = BluetoothGamepadBridgeServer(
            context = application,
            onConnectionChanged = { connected, hostName ->
                btBridgeConnected = connected
                _bluetoothBridgeHost.value = if (connected) (hostName ?: "Windows PC") else null
                viewModelScope.launch {
                    syncBluetoothSession()
                }
            }
        )
        bluetoothGamepadBridge = bridge

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val manager = BluetoothHidManager(
                context = application,
                onHostConnected = { _ ->
                    btHostConnected = true
                    viewModelScope.launch {
                        syncBluetoothSession()
                    }
                },
                onHostDisconnected = {
                    btHostConnected = false
                    viewModelScope.launch {
                        syncBluetoothSession()
                    }
                },
                onHostCapsLockChanged = { capsOn ->
                    if (_transportMode.value == TransportMode.BLUETOOTH) {
                        _capsLockActive.value = capsOn
                    }
                }
            )
            bluetoothHidManager = manager
            viewModelScope.launch {
                manager.snapshot.collect { snap ->
                    _bluetoothSnapshot.value = snap
                    if (_transportMode.value == TransportMode.BLUETOOTH) {
                        if (snap.state !in setOf(
                                BluetoothHidState.NO_ADAPTER,
                                BluetoothHidState.PERMISSION_REQUIRED,
                                BluetoothHidState.BLUETOOTH_OFF,
                                BluetoothHidState.UNSUPPORTED
                            )
                        ) {
                            bluetoothGamepadBridge?.start()
                        } else if (
                            snap.state == BluetoothHidState.BLUETOOTH_OFF ||
                            snap.state == BluetoothHidState.PERMISSION_REQUIRED
                        ) {
                            bluetoothGamepadBridge?.stop()
                        }
                        _errorMessage.value = snap.errorMessage
                        _connectionStatus.value = when (snap.state) {
                            BluetoothHidState.CONNECTED -> ConnectionStatus.CONNECTED
                            BluetoothHidState.CONNECTING,
                            BluetoothHidState.REGISTERING -> ConnectionStatus.CONNECTING
                            BluetoothHidState.ERROR -> ConnectionStatus.ERROR
                            else -> ConnectionStatus.DISCONNECTED
                        }
                    }
                }
            }
        }

        if (_transportMode.value == TransportMode.BLUETOOTH) {
            refreshBluetoothState()
        } else {
            refreshUsbEnvironment()
        }
    }

    private suspend fun syncBluetoothSession() {
        btSessionMutex.withLock {
            if (_transportMode.value != TransportMode.BLUETOOTH) return@withLock

            val hidActive = btHostConnected
            val bridgeActive = btBridgeConnected

            if (hidActive || bridgeActive) {
                if (!btSenderOpen) {
                    val openResult = HidReportSender.openBluetooth(
                        sendKbd = { report ->
                            bluetoothHidManager?.sendKeyboardReport(report)
                                ?: Result.failure(IllegalStateException("Bluetooth HID service is not connected."))
                        },
                        sendMouse = { report ->
                            bluetoothHidManager?.sendMouseReport(report)
                        },
                        sendGamepad = { report ->
                            bluetoothHidManager?.sendGamepadReport(report)
                            bluetoothGamepadBridge?.sendGamepadReport(report)
                        },
                        sendTablet = { report ->
                            bluetoothHidManager?.sendTabletReport(report)
                        }
                    )
                    if (openResult.isSuccess) {
                        btSenderOpen = true
                    } else {
                        _hidArmed.value = false
                        _mouseAvailable.value = false
                        _gamepadAvailable.value = false
                        _tabletAvailable.value = false
                        _connectionStatus.value = ConnectionStatus.ERROR
                        _errorMessage.value = openResult.exceptionOrNull()?.message
                        return@withLock
                    }
                }

                _hidArmed.value = hidActive
                _mouseAvailable.value = hidActive
                _gamepadAvailable.value = true
                _tabletAvailable.value = hidActive
                if (hidActive) {
                    _connectionStatus.value = ConnectionStatus.CONNECTED
                    _errorMessage.value = null
                }
            } else {
                if (btSenderOpen) {
                    HidReportSender.close()
                    btSenderOpen = false
                }
                _hidArmed.value = false
                _mouseAvailable.value = false
                _gamepadAvailable.value = false
                _tabletAvailable.value = false
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                resetInputState()
            }
        }
    }

    private suspend fun syncUsbBridgeSession(connected: Boolean) {
        usbBridgeMutex.withLock {
            if (_transportMode.value != TransportMode.USB_BRIDGE) return@withLock

            if (connected) {
                if (!usbBridgeSenderOpen) {
                    val openResult = HidReportSender.openUsbBridge(
                        sendKbd = { usbBridgeServer.sendKeyboardReport(it) },
                        sendMouse = { usbBridgeServer.sendMouseReport(it) },
                        sendGamepad = { usbBridgeServer.sendGamepadReport(it) },
                        sendTablet = { usbBridgeServer.sendTabletReport(it) },
                        sendTouch = { usbBridgeServer.sendTouchReport(it) }
                    )
                    if (openResult.isSuccess) {
                        usbBridgeSenderOpen = true
                    } else {
                        _hidArmed.value = false
                        _mouseAvailable.value = false
                        _gamepadAvailable.value = false
                        _tabletAvailable.value = false
                        _connectionStatus.value = ConnectionStatus.ERROR
                        _errorMessage.value = openResult.exceptionOrNull()?.message
                        return@withLock
                    }
                }
                _hidArmed.value = true
                _mouseAvailable.value = true
                _gamepadAvailable.value = true
                _tabletAvailable.value = true
                _connectionStatus.value = ConnectionStatus.CONNECTED
                _errorMessage.value = null
            } else {
                if (usbBridgeSenderOpen) {
                    HidReportSender.close()
                    usbBridgeSenderOpen = false
                }
                _hidArmed.value = false
                _mouseAvailable.value = false
                _gamepadAvailable.value = false
                _tabletAvailable.value = false
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                resetInputState()
            }
        }
    }

    // ── Transport switching ──

    fun selectTransportMode(mode: TransportMode) {
        if (_transportMode.value == mode) return

        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null

            when (_transportMode.value) {
                TransportMode.USB_ROOT -> {
                    if (_hidArmed.value) {
                        disarmUsbHid()
                    }
                }

                TransportMode.USB_BRIDGE -> {
                    usbBridgeMutex.withLock {
                        withContext(Dispatchers.IO) {
                            usbBridgeServer.stop()
                        }
                        HidReportSender.close()
                        usbBridgeSenderOpen = false
                        _hidArmed.value = false
                        _mouseAvailable.value = false
                        _gamepadAvailable.value = false
                        _tabletAvailable.value = false
                        _connectionStatus.value = ConnectionStatus.DISCONNECTED
                        resetInputState()
                    }
                }

                TransportMode.BLUETOOTH -> {
                    btSessionMutex.withLock {
                        btHostConnected = false
                        btBridgeConnected = false
                        _bluetoothBridgeHost.value = null
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            bluetoothHidManager?.stop()
                        }
                        bluetoothGamepadBridge?.stop()
                        HidReportSender.close()
                        btSenderOpen = false
                        _hidArmed.value = false
                        _mouseAvailable.value = false
                        _gamepadAvailable.value = false
                        _tabletAvailable.value = false
                        _connectionStatus.value = ConnectionStatus.DISCONNECTED
                        resetInputState()
                    }
                }
            }

            _transportMode.value = mode

            when (mode) {
                TransportMode.BLUETOOTH -> {
                    refreshBluetoothState()
                    val snap = _bluetoothSnapshot.value
                    _errorMessage.value = snap.errorMessage
                    _connectionStatus.value = ConnectionStatus.DISCONNECTED
                }

                TransportMode.USB_BRIDGE -> {
                    withContext(Dispatchers.IO) {
                        usbBridgeServer.start()
                    }
                    _connectionStatus.value = if (usbBridgeServer.status.value.isConnected) {
                        ConnectionStatus.CONNECTED
                    } else {
                        ConnectionStatus.DISCONNECTED
                    }
                }

                TransportMode.USB_ROOT -> {
                    refreshUsbEnvironmentInternal()
                }
            }

            _isLoading.value = false
        }
    }

    // ── No-Root USB Bridge actions ──

    fun toggleUsbBridge(enable: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (enable) {
                usbBridgeServer.start()
            } else {
                usbBridgeMutex.withLock {
                    usbBridgeServer.stop()
                    HidReportSender.close()
                    usbBridgeSenderOpen = false
                    _hidArmed.value = false
                    _mouseAvailable.value = false
                    _gamepadAvailable.value = false
                    _tabletAvailable.value = false
                    _connectionStatus.value = ConnectionStatus.DISCONNECTED
                    resetInputState()
                }
            }
        }
    }

    fun refreshUsbBridge() {
        viewModelScope.launch(Dispatchers.IO) {
            usbBridgeServer.refreshLocalAddresses()
        }
    }

    // ── Bluetooth HID actions (No Root) ──

    fun toggleBluetoothHid(enable: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            _errorMessage.value = "Bluetooth HID Device mode requires Android 9 (API 28) or higher."
            return
        }
        if (enable) {
            bluetoothHidManager?.start()
            bluetoothGamepadBridge?.start()
        } else {
            btHostConnected = false
            bluetoothHidManager?.stop()
            viewModelScope.launch {
                syncBluetoothSession()
            }
        }
    }

    fun connectBluetoothHost(address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        bluetoothGamepadBridge?.start()
        bluetoothHidManager?.connectToAddress(address)
    }

    fun disconnectBluetoothHost() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        bluetoothHidManager?.disconnectHost()
    }

    fun refreshBluetoothState(error: String? = null) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        bluetoothHidManager?.refreshState(error = error)
        if (_transportMode.value == TransportMode.BLUETOOTH) {
            val state = bluetoothHidManager?.snapshot?.value?.state
            if (state !in setOf(
                    BluetoothHidState.NO_ADAPTER,
                    BluetoothHidState.PERMISSION_REQUIRED,
                    BluetoothHidState.BLUETOOTH_OFF,
                    BluetoothHidState.UNSUPPORTED
                )
            ) {
                bluetoothGamepadBridge?.start()
            }
        }
    }

    fun onBluetoothPermissionsResult(allGranted: Boolean, autoStart: Boolean = false) {
        if (allGranted) {
            refreshBluetoothState()
            _errorMessage.value = null
            if (_transportMode.value == TransportMode.BLUETOOTH) {
                bluetoothGamepadBridge?.start()
            }
            if (autoStart) {
                toggleBluetoothHid(true)
            }
        } else {
            bluetoothGamepadBridge?.stop()
            refreshBluetoothState(
                error = "Bluetooth permission is required to connect as a wireless keyboard & trackpad."
            )
        }
    }

    fun ensureBluetoothHidRegisteredForDiscovery() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val state = _bluetoothSnapshot.value.state
        if (state == BluetoothHidState.IDLE || state == BluetoothHidState.ERROR) {
            bluetoothHidManager?.start()
        }
    }

    // ── Root & USB Gadget probe / toggle ──

    fun refreshEnvironment() = refreshUsbEnvironment()

    fun refreshUsbEnvironment() {
        viewModelScope.launch {
            _isLoading.value = true
            refreshUsbEnvironmentInternal()
            _isLoading.value = false
        }
    }

    private suspend fun refreshUsbEnvironmentInternal() {
        _errorMessage.value = null
        val hasRoot = RootShell.isRootAvailable()
        _rootAvailable.value = hasRoot
        if (hasRoot) {
            _gadgetEnvironment.value = UsbGadgetManager.detectEnvironment()
        } else {
            _gadgetEnvironment.value = null
            _errorMessage.value = "Root access is required for USB HID mode. Switch to Bluetooth for no-root use, or grant su permission."
        }
    }

    fun toggleHid(enable: Boolean) = toggleUsbHid(enable)

    fun toggleUsbHid(enable: Boolean) {
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null

            if (enable) {
                armUsbHid()
            } else {
                disarmUsbHid()
            }

            _isLoading.value = false
        }
    }

    private suspend fun armUsbHid() {
        _connectionStatus.value = ConnectionStatus.CONNECTING

        val gadgetResult = UsbGadgetManager.enable()
        if (gadgetResult.isFailure) {
            _errorMessage.value =
                "Failed to enable USB HID: ${gadgetResult.exceptionOrNull()?.message}"
            _connectionStatus.value = ConnectionStatus.ERROR
            _gadgetEnvironment.value = UsbGadgetManager.detectEnvironment()
            return
        }

        val devices = gadgetResult.getOrThrow()
        val senderResult = HidReportSender.open(
            keyboardPath = devices.keyboardPath,
            mousePath = devices.mousePath,
            gamepadPath = devices.gamepadPath,
            tabletPath = devices.tabletPath
        )
        if (senderResult.isFailure) {
            _errorMessage.value =
                "Failed to open HID device (${devices.keyboardPath}): ${senderResult.exceptionOrNull()?.message}"
            UsbGadgetManager.disable()
            _connectionStatus.value = ConnectionStatus.ERROR
            return
        }

        _gadgetEnvironment.value = UsbGadgetManager.detectEnvironment()
        _mouseAvailable.value = devices.mousePath != null
        _gamepadAvailable.value = devices.gamepadPath != null
        _tabletAvailable.value = devices.tabletPath != null
        _hidArmed.value = true
        _connectionStatus.value = ConnectionStatus.CONNECTED
    }

    private suspend fun disarmUsbHid() {
        HidReportSender.close()
        UsbGadgetManager.disable()

        _hidArmed.value = false
        _mouseAvailable.value = false
        _gamepadAvailable.value = false
        _tabletAvailable.value = false
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
        _gadgetEnvironment.value = if (_rootAvailable.value) {
            UsbGadgetManager.detectEnvironment()
        } else null

        resetInputState()
    }

    private fun resetInputState() {
        synchronized(kbdStateLock) {
            currentModifiers = 0
            heldNormalKeys.clear()
            fourKeyHeld.fill(false)
            tabletShortcutHeld.fill(false)
        }
        currentMouseButtons = 0
        currentTabletButtons = 0
        tabletPenTipDown = false
        lastTabletX = HidDescriptors.TABLET_MAX_COORD / 2
        lastTabletY = HidDescriptors.TABLET_MAX_COORD / 2
        _shiftActive.value = false
        _capsLockActive.value = false
        _activeModifiers.value = emptySet()
        synchronized(gamepadLock) {
            gamepadButtons = 0
            gamepadHat = HidGamepadMap.HAT_NEUTRAL
            gamepadLx = HidGamepadMap.AXIS_CENTER
            gamepadLy = HidGamepadMap.AXIS_CENTER
            gamepadRx = HidGamepadMap.AXIS_CENTER
            gamepadRy = HidGamepadMap.AXIS_CENTER
            gamepadL2 = 0
            gamepadR2 = 0
        }
    }

    // ── Settings setters (persisted) ──

    /** Multi-touch test: forwards one contact to the PC bridge (USB Bridge transport only). */
    fun onTouchContact(id: Int, state: Int, x: Int, y: Int) {
        HidReportSender.sendTouchAsync(id, state, x, y)
    }

    /** Asks the PC bridge to stream (or stop streaming) its display to the phone (USB tethering only). */
    // Network I/O is not allowed on the main thread (the UI calls this from a LaunchedEffect), and
    // "start" / "stop" requests must keep their order, so they go through one background thread.
    private val displayRequestExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "PocketKeyboard-DisplayRequest").apply { isDaemon = true }
    }

    fun sendDisplayRequest(enable: Boolean, height: Int, fps: Int, mbps: Int) {
        val payload = byteArrayOf(
            if (enable) 1 else 0,
            (height and 0xFF).toByte(),
            ((height shr 8) and 0xFF).toByte(),
            fps.coerceIn(1, 255).toByte(),
            mbps.coerceIn(1, 255).toByte(),
            _displayMonitor.value.coerceIn(0, 7).toByte()
        )
        displayRequestExecutor.execute {
            try {
                usbBridgeServer.sendDisplayRequest(payload)
            } catch (_: Exception) { }
        }
    }

    /** Asks the PC bridge to play (or stop playing) the phone microphone into a virtual audio cable. */
    fun sendAudioRequest(enable: Boolean) {
        val payload = byteArrayOf(if (enable) 1 else 0)
        displayRequestExecutor.execute {
            try {
                usbBridgeServer.sendAudioRequest(payload)
            } catch (_: Exception) { }
        }
    }

    /** Asks the PC bridge to open (or close) the phone camera viewer window. */
    fun sendCameraRequest(enable: Boolean, rotation: Int, mirror: Boolean, fps: Int) {
        val payload = byteArrayOf(
            if (enable) 1 else 0,
            rotation.coerceIn(0, 3).toByte(),
            if (mirror) 1 else 0,
            fps.coerceIn(5, 120).toByte()
        )
        displayRequestExecutor.execute {
            try {
                usbBridgeServer.sendCameraRequest(payload)
            } catch (_: Exception) { }
        }
    }

    fun setSlideToKeys(enabled: Boolean) {
        _slideToKeys.value = enabled
        prefs.edit().putBoolean("slide_to_keys", enabled).apply()
    }

    fun setSlideToKeys4k(enabled: Boolean) {
        _slideToKeys4k.value = enabled
        prefs.edit().putBoolean("slide_to_keys_4k", enabled).apply()
    }

    fun setShowLockHint(enabled: Boolean) {
        _showLockHint.value = enabled
        prefs.edit().putBoolean("show_lock_hint", enabled).apply()
    }

    fun setShowTouchDebug(enabled: Boolean) {
        _showTouchDebug.value = enabled
        prefs.edit().putBoolean("show_touch_debug", enabled).apply()
    }

    fun setShowTouchIndicators(enabled: Boolean) {
        _showTouchIndicators.value = enabled
        prefs.edit().putBoolean("show_touch_indicators", enabled).apply()
    }

    fun setDisplayMonitor(index: Int) {
        val clamped = index.coerceIn(0, 7)
        _displayMonitor.value = clamped
        HidReportSender.touchMonitor = clamped
        prefs.edit().putInt("display_monitor", clamped).apply()
    }

    fun setShowGamepadOverlay(enabled: Boolean) {
        _showGamepadOverlay.value = enabled
        prefs.edit().putBoolean("show_gamepad_overlay", enabled).apply()
    }

    fun setGamepadOverlayAlpha(alpha: Float) {
        val clamped = alpha.coerceIn(0.15f, 1f)
        _gamepadOverlayAlpha.value = clamped
        prefs.edit().putFloat("gamepad_overlay_alpha", clamped).apply()
    }

    fun setShowQualityOnTouch(enabled: Boolean) {
        _showQualityOnTouch.value = enabled
        prefs.edit().putBoolean("show_quality_on_touch", enabled).apply()
    }

    fun setDisplayPreset(presetId: String) {
        if (DisplayPresets.byId(presetId) == null) return
        _displayQuality.value = _displayQuality.value.copy(presetId = presetId)
        prefs.edit().putString("display_preset", presetId).apply()
    }

    /** Switches to the custom quality and stores its values. */
    fun setDisplayCustom(height: Int, fps: Int, mbps: Int) {
        val q = DisplayQuality(
            presetId = DisplayPresets.CUSTOM_ID,
            customHeight = height.coerceIn(240, 2160),
            customFps = fps.coerceIn(15, 120),
            customMbps = mbps.coerceIn(2, 80)
        )
        _displayQuality.value = q
        prefs.edit()
            .putString("display_preset", DisplayPresets.CUSTOM_ID)
            .putInt("display_custom_height", q.customHeight)
            .putInt("display_custom_fps", q.customFps)
            .putInt("display_custom_mbps", q.customMbps)
            .apply()
    }

    fun setVerticalKeyboardTrackpad(enabled: Boolean) {
        _verticalKeyboardTrackpad.value = enabled
        prefs.edit().putBoolean("vertical_keyboard_trackpad", enabled).apply()
    }

    fun setTrackpadSensitivity(value: Float) {
        val clamped = value.coerceIn(0.5f, 2.5f)
        _trackpadSensitivity.value = clamped
        prefs.edit().putFloat("trackpad_sensitivity", clamped).apply()
    }

    fun setControllerStyle(style: ControllerStyle) {
        _controllerStyle.value = style
        prefs.edit().putString("controller_style", style.name).apply()
    }

    fun setTabletInputMode(mode: TabletInputMode) {
        _tabletInputMode.value = mode
        prefs.edit().putString("tablet_input_mode", mode.name).apply()
    }

    fun setTabletAreaScale(scale: Float) {
        val clamped = scale.coerceIn(0.25f, 1.0f)
        _tabletAreaScale.value = clamped
        prefs.edit().putFloat("tablet_area_scale", clamped).apply()
    }

    fun setTabletAspectMode(mode: TabletAspectMode) {
        _tabletAspectMode.value = mode
        prefs.edit().putString("tablet_aspect_mode", mode.name).apply()
    }

    fun setTabletCustomWidth(width: Float) {
        val clamped = width.coerceIn(0.20f, 1.0f)
        _tabletCustomWidth.value = clamped
        _tabletAspectMode.value = TabletAspectMode.CUSTOM
        prefs.edit()
            .putFloat("tablet_custom_width", clamped)
            .putString("tablet_aspect_mode", TabletAspectMode.CUSTOM.name)
            .apply()
    }

    fun setTabletCustomHeight(height: Float) {
        val clamped = height.coerceIn(0.20f, 1.0f)
        _tabletCustomHeight.value = clamped
        _tabletAspectMode.value = TabletAspectMode.CUSTOM
        prefs.edit()
            .putFloat("tablet_custom_height", clamped)
            .putString("tablet_aspect_mode", TabletAspectMode.CUSTOM.name)
            .apply()
    }

    fun setTabletCustomArea(width: Float, height: Float, offsetX: Float, offsetY: Float) {
        val w = width.coerceIn(0.20f, 1.0f)
        val h = height.coerceIn(0.20f, 1.0f)
        val ox = offsetX.coerceIn(0f, 1f)
        val oy = offsetY.coerceIn(0f, 1f)
        _tabletCustomWidth.value = w
        _tabletCustomHeight.value = h
        _tabletAreaOffsetX.value = ox
        _tabletAreaOffsetY.value = oy
        _tabletAspectMode.value = TabletAspectMode.CUSTOM
        prefs.edit()
            .putFloat("tablet_custom_width", w)
            .putFloat("tablet_custom_height", h)
            .putFloat("tablet_area_offset_x", ox)
            .putFloat("tablet_area_offset_y", oy)
            .putString("tablet_aspect_mode", TabletAspectMode.CUSTOM.name)
            .apply()
    }

    fun setTabletAreaOffset(offsetX: Float, offsetY: Float) {
        val ox = offsetX.coerceIn(0f, 1f)
        val oy = offsetY.coerceIn(0f, 1f)
        _tabletAreaOffsetX.value = ox
        _tabletAreaOffsetY.value = oy
        prefs.edit()
            .putFloat("tablet_area_offset_x", ox)
            .putFloat("tablet_area_offset_y", oy)
            .apply()
    }

    fun resetTabletArea() {
        _tabletAreaScale.value = 1.0f
        _tabletCustomWidth.value = 1.0f
        _tabletCustomHeight.value = 1.0f
        _tabletAreaOffsetX.value = 0.5f
        _tabletAreaOffsetY.value = 0.5f
        prefs.edit()
            .putFloat("tablet_area_scale", 1.0f)
            .putFloat("tablet_custom_width", 1.0f)
            .putFloat("tablet_custom_height", 1.0f)
            .putFloat("tablet_area_offset_x", 0.5f)
            .putFloat("tablet_area_offset_y", 0.5f)
            .apply()
    }

    fun setShowTabletButtons(show: Boolean) {
        _showTabletButtons.value = show
        prefs.edit().putBoolean("show_tablet_buttons", show).apply()
    }

    fun setTabletButtonPosition(position: TabletButtonPosition) {
        _tabletButtonPosition.value = position
        prefs.edit().putString("tablet_button_position", position.name).apply()
    }

    fun setShowTabletShortcuts(show: Boolean) {
        _showTabletShortcuts.value = show
        prefs.edit().putBoolean("show_tablet_shortcuts", show).apply()
        if (!show) {
            releaseAllTabletShortcuts()
        }
    }

    fun setTabletShortcutCount(count: Int) {
        val clamped = count.coerceIn(1, 6)
        _tabletShortcutCount.value = clamped
        prefs.edit().putInt("tablet_shortcut_count", clamped).apply()
        releaseAllTabletShortcuts()
    }

    fun setTabletShortcutSide(side: TabletShortcutSide) {
        _tabletShortcutSide.value = side
        prefs.edit().putString("tablet_shortcut_side", side.name).apply()
    }

    fun setTabletShortcut(slotIndex: Int, shortcut: TabletShortcut) {
        if (slotIndex !in 0..5) return
        val updated = _tabletShortcuts.value.toMutableList()
        updated[slotIndex] = shortcut
        _tabletShortcuts.value = updated
        prefs.edit().putString("tablet_shortcut_$slotIndex", shortcut.id).apply()
        releaseAllTabletShortcuts()
    }

    fun applyTabletShortcutPreset(shortcuts: List<TabletShortcut>) {
        if (shortcuts.size != 6) return
        _tabletShortcuts.value = shortcuts
        val editor = prefs.edit()
        for (i in 0..5) {
            editor.putString("tablet_shortcut_$i", shortcuts[i].id)
        }
        editor.apply()
        releaseAllTabletShortcuts()
    }

    fun setFourKeyBinding(laneIndex: Int, binding: FourKeyBinding) {
        if (laneIndex !in 0..3) return
        val updated = _fourKeyBindings.value.toMutableList()
        updated[laneIndex] = binding
        _fourKeyBindings.value = updated
        prefs.edit().putString("four_key_$laneIndex", binding.id).apply()
    }

    fun applyFourKeyPreset(bindings: List<FourKeyBinding>) {
        if (bindings.size != 4) return
        _fourKeyBindings.value = bindings
        val editor = prefs.edit()
        for (i in 0..3) {
            editor.putString("four_key_$i", bindings[i].id)
        }
        editor.apply()
    }

    fun setFourKeyHaptics(enabled: Boolean) {
        _fourKeyHaptics.value = enabled
        prefs.edit().putBoolean("four_key_haptics", enabled).apply()
    }

    fun setFourKeyShowKeyNames(enabled: Boolean) {
        _fourKeyShowKeyNames.value = enabled
        prefs.edit().putBoolean("four_key_show_names", enabled).apply()
    }

    fun setFocusLocked(locked: Boolean) {
        _isFocusLocked.value = locked
    }

    fun setFocusUnlockKey(key: FocusUnlockKey) {
        _focusUnlockKey.value = key
        prefs.edit().putString("focus_unlock_key", key.name).apply()
    }

    fun setHoldModifiersMode(hold: Boolean) {
        _holdModifiersMode.value = hold
        prefs.edit().putBoolean("hold_modifiers_mode", hold).apply()
        synchronized(kbdStateLock) {
            if (currentModifiers != 0) {
                currentModifiers = 0
                _shiftActive.value = false
                _activeModifiers.value = emptySet()
                if (_hidArmed.value) {
                    dispatchKeyboardStateLocked()
                }
            }
        }
    }

    private fun dispatchKeyboardStateLocked() {
        val bindings = _fourKeyBindings.value
        val shortcuts = _tabletShortcuts.value
        var mods = currentModifiers
        val keys = ArrayList<Int>(6)
        for (code in heldNormalKeys) {
            if (code != HidKeyMap.KEY_NONE && keys.size < 6) {
                keys.add(code)
            }
        }
        for (i in 0..3) {
            if (fourKeyHeld[i]) {
                val b = bindings[i]
                mods = mods or b.modifier
                if (b.hidKeyCode != HidKeyMap.KEY_NONE &&
                    !keys.contains(b.hidKeyCode) &&
                    keys.size < 6
                ) {
                    keys.add(b.hidKeyCode)
                }
            }
        }
        for (i in 0..5) {
            if (tabletShortcutHeld[i]) {
                val s = shortcuts[i]
                if (s.mouseButtonMask == 0) {
                    mods = mods or s.modifiers
                    if (s.hidKeyCode != HidKeyMap.KEY_NONE &&
                        !keys.contains(s.hidKeyCode) &&
                        keys.size < 6
                    ) {
                        keys.add(s.hidKeyCode)
                    }
                }
            }
        }
        HidReportSender.sendKeyboardStateAsync(mods, keys.toIntArray())
    }

    fun setTabletShortcutPressed(slotIndex: Int, pressed: Boolean) {
        if (slotIndex !in 0..5) return
        val shortcut = _tabletShortcuts.value.getOrNull(slotIndex) ?: return
        if (shortcut.mouseButtonMask != 0) {
            if (pressed) {
                onTabletButtonDown(shortcut.mouseButtonMask)
            } else {
                onTabletButtonUp(shortcut.mouseButtonMask)
            }
            return
        }
        synchronized(kbdStateLock) {
            if (tabletShortcutHeld[slotIndex] == pressed) return
            tabletShortcutHeld[slotIndex] = pressed
            if (_hidArmed.value) {
                dispatchKeyboardStateLocked()
            }
        }
    }

    fun releaseAllTabletShortcuts() {
        var releasedAnyKbd = false
        synchronized(kbdStateLock) {
            for (i in 0..5) {
                if (tabletShortcutHeld[i]) {
                    tabletShortcutHeld[i] = false
                    releasedAnyKbd = true
                }
            }
            if (releasedAnyKbd && _hidArmed.value) {
                dispatchKeyboardStateLocked()
            }
        }
    }

    fun onKeyDown(key: KeyDef) {
        if (!_hidArmed.value) return

        synchronized(kbdStateLock) {
            when {
                key.isToggle -> {
                    if (key.hidKeyCode == HidKeyMap.KEY_CAPSLOCK) {
                        _capsLockActive.value = !_capsLockActive.value
                        heldNormalKeys.add(HidKeyMap.KEY_CAPSLOCK)
                        dispatchKeyboardStateLocked()
                    }
                }

                key.isModifier -> {
                    val mods = _activeModifiers.value.toMutableSet()
                    if (_holdModifiersMode.value) {
                        mods.add(key.modifier)
                        currentModifiers = currentModifiers or key.modifier
                    } else {
                        if (key.modifier in mods) {
                            mods.remove(key.modifier)
                            currentModifiers = currentModifiers and key.modifier.inv()
                        } else {
                            mods.add(key.modifier)
                            currentModifiers = currentModifiers or key.modifier
                        }
                    }
                    _activeModifiers.value = mods
                    _shiftActive.value = (currentModifiers and
                        (HidKeyMap.MOD_LSHIFT or HidKeyMap.MOD_RSHIFT)) != 0
                    dispatchKeyboardStateLocked()
                }

                else -> {
                    if (key.hidKeyCode != HidKeyMap.KEY_NONE) {
                        heldNormalKeys.add(key.hidKeyCode)
                        dispatchKeyboardStateLocked()
                    }
                }
            }
        }
    }

    fun onKeyUp(key: KeyDef) {
        if (!_hidArmed.value) return

        synchronized(kbdStateLock) {
            when {
                key.isToggle -> {
                    heldNormalKeys.remove(key.hidKeyCode)
                    dispatchKeyboardStateLocked()
                }
                key.isModifier -> {
                    if (_holdModifiersMode.value) {
                        val mods = _activeModifiers.value.toMutableSet()
                        mods.remove(key.modifier)
                        currentModifiers = currentModifiers and key.modifier.inv()
                        _activeModifiers.value = mods
                        _shiftActive.value = (currentModifiers and
                            (HidKeyMap.MOD_LSHIFT or HidKeyMap.MOD_RSHIFT)) != 0
                        dispatchKeyboardLockedOrSync()
                    }
                }
                else -> {
                    heldNormalKeys.remove(key.hidKeyCode)
                    dispatchKeyboardStateLocked()
                }
            }
        }
    }

    private fun dispatchKeyboardLockedOrSync() = dispatchKeyboardStateLocked()

    // ── 4K Rhythm Mode handling (true 4-key simultaneous rollover) ──

    fun setFourKeyLanePressed(laneIndex: Int, pressed: Boolean) {
        if (laneIndex !in 0..3) return
        synchronized(kbdStateLock) {
            if (fourKeyHeld[laneIndex] == pressed) return
            fourKeyHeld[laneIndex] = pressed
            if (_hidArmed.value) {
                dispatchKeyboardStateLocked()
            }
        }
    }

    fun releaseAllFourKeys() {
        synchronized(kbdStateLock) {
            val anyHeld = fourKeyHeld.any { it }
            if (!anyHeld) return
            fourKeyHeld.fill(false)
            if (_hidArmed.value) {
                dispatchKeyboardStateLocked()
            }
        }
    }

    // ── Quick Type (System Virtual Keyboard) handling ──

    /**
     * Diffs old text vs new text from the IME (e.g. Gboard) and streams
     * Backspace + character keystrokes over HID in real time.
     */
    fun onQuickTypeTextChanged(newText: String) {
        val oldText = _quickTypeText.value
        _quickTypeText.value = newText

        if (!_hidArmed.value) return

        val minLen = minOf(oldText.length, newText.length)
        var commonPrefix = 0
        while (commonPrefix < minLen && oldText[commonPrefix] == newText[commonPrefix]) {
            commonPrefix++
        }

        val backspaces = oldText.length - commonPrefix
        val addedText = newText.substring(commonPrefix)

        if (backspaces == 0 && addedText.isEmpty()) return

        viewModelScope.launch {
            repeat(backspaces) {
                HidReportSender.sendTap(HidKeyMap.MOD_NONE, HidKeyMap.KEY_BACKSPACE)
            }
            for (ch in addedText) {
                val mapped = HidCharMapper.mapChar(ch) ?: continue
                HidReportSender.sendTap(mapped.first, mapped.second)
            }
        }
    }

    fun sendQuickKey(modifiers: Int, keyCode: Int) {
        if (!_hidArmed.value) return
        viewModelScope.launch {
            HidReportSender.sendTap(modifiers, keyCode)
        }
    }

    fun clearQuickTypeBox() {
        _quickTypeText.value = ""
    }

    // ── Trackpad / Mouse handling ──

    fun onMouseMove(dx: Int, dy: Int) {
        if (!_hidArmed.value || !_mouseAvailable.value) return
        HidReportSender.sendMouseReportAsync(currentMouseButtons, dx, dy, 0)
    }

    fun onMouseScroll(wheel: Int) {
        if (!_hidArmed.value || !_mouseAvailable.value) return
        HidReportSender.sendMouseReportAsync(currentMouseButtons, 0, 0, wheel)
    }

    fun onMouseButtonDown(buttonMask: Int) {
        if (!_hidArmed.value || !_mouseAvailable.value) return
        currentMouseButtons = currentMouseButtons or buttonMask
        HidReportSender.sendMouseReportAsync(currentMouseButtons, 0, 0, 0)
    }

    fun onMouseButtonUp(buttonMask: Int) {
        if (!_hidArmed.value || !_mouseAvailable.value) return
        currentMouseButtons = currentMouseButtons and buttonMask.inv()
        HidReportSender.sendMouseReportAsync(currentMouseButtons, 0, 0, 0)
    }

    fun onMouseClick(buttonMask: Int) {
        if (!_hidArmed.value || !_mouseAvailable.value) return
        HidReportSender.sendMouseClickAsync(buttonMask, currentMouseButtons)
    }

    // ── Graphics Tablet / Absolute Pointer handling ──

    private fun effectiveTabletButtons(): Int {
        return if (tabletPenTipDown) {
            currentTabletButtons or HidReportSender.MOUSE_LEFT
        } else {
            currentTabletButtons
        }
    }

    fun onTabletMove(x: Int, y: Int, penTipDown: Boolean = false) {
        val cx = x.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
        val cy = y.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
        lastTabletX = cx
        lastTabletY = cy
        tabletPenTipDown = penTipDown
        if (!_hidArmed.value || !_tabletAvailable.value) return
        HidReportSender.sendTabletReportAsync(effectiveTabletButtons(), cx, cy)
    }

    fun onTabletPenUp(x: Int = lastTabletX, y: Int = lastTabletY) {
        val cx = x.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
        val cy = y.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
        lastTabletX = cx
        lastTabletY = cy
        tabletPenTipDown = false
        if (!_hidArmed.value || !_tabletAvailable.value) return
        HidReportSender.sendTabletReportAsync(effectiveTabletButtons(), cx, cy)
    }

    fun onTabletButtonDown(buttonMask: Int) {
        currentTabletButtons = currentTabletButtons or buttonMask
        if (!_hidArmed.value || !_tabletAvailable.value) return
        HidReportSender.sendTabletReportAsync(effectiveTabletButtons(), lastTabletX, lastTabletY)
    }

    fun onTabletButtonUp(buttonMask: Int) {
        currentTabletButtons = currentTabletButtons and buttonMask.inv()
        if (!_hidArmed.value || !_tabletAvailable.value) return
        HidReportSender.sendTabletReportAsync(effectiveTabletButtons(), lastTabletX, lastTabletY)
    }

    fun onTabletClick(buttonMask: Int, x: Int = lastTabletX, y: Int = lastTabletY) {
        val cx = x.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
        val cy = y.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
        lastTabletX = cx
        lastTabletY = cy
        if (!_hidArmed.value || !_tabletAvailable.value) return
        HidReportSender.sendTabletClickAsync(buttonMask, cx, cy, effectiveTabletButtons())
    }

    // ── Xbox / PS5 Gamepad handling ──

    fun setGamepadButton(buttonMask: Int, pressed: Boolean) {
        if (!_gamepadAvailable.value) return
        synchronized(gamepadLock) {
            gamepadButtons = if (pressed) {
                gamepadButtons or buttonMask
            } else {
                gamepadButtons and buttonMask.inv()
            }
            dispatchGamepadStateLocked()
        }
    }

    fun setGamepadDpad(hatValue: Int) {
        if (!_gamepadAvailable.value) return
        synchronized(gamepadLock) {
            gamepadHat = hatValue
            dispatchGamepadStateLocked()
        }
    }

    fun setGamepadLeftStick(x: Int, y: Int) {
        if (!_gamepadAvailable.value) return
        synchronized(gamepadLock) {
            gamepadLx = x.coerceIn(0, 255)
            gamepadLy = y.coerceIn(0, 255)
            dispatchGamepadStateLocked()
        }
    }

    fun setGamepadRightStick(x: Int, y: Int) {
        if (!_gamepadAvailable.value) return
        synchronized(gamepadLock) {
            gamepadRx = x.coerceIn(0, 255)
            gamepadRy = y.coerceIn(0, 255)
            dispatchGamepadStateLocked()
        }
    }

    fun setGamepadTrigger(isRight: Boolean, value: Int) {
        if (!_gamepadAvailable.value) return
        val clamped = value.coerceIn(0, 255)
        synchronized(gamepadLock) {
            val digitalBit = if (isRight) HidGamepadMap.BTN_R2 else HidGamepadMap.BTN_L2
            if (isRight) {
                gamepadR2 = clamped
            } else {
                gamepadL2 = clamped
            }
            gamepadButtons = if (clamped >= 30) {
                gamepadButtons or digitalBit
            } else {
                gamepadButtons and digitalBit.inv()
            }
            dispatchGamepadStateLocked()
        }
    }

    fun resetGamepadState() {
        synchronized(gamepadLock) {
            gamepadButtons = 0
            gamepadHat = HidGamepadMap.HAT_NEUTRAL
            gamepadLx = HidGamepadMap.AXIS_CENTER
            gamepadLy = HidGamepadMap.AXIS_CENTER
            gamepadRx = HidGamepadMap.AXIS_CENTER
            gamepadRy = HidGamepadMap.AXIS_CENTER
            gamepadL2 = 0
            gamepadR2 = 0
        }
        if (_gamepadAvailable.value) {
            HidReportSender.resetGamepadAsync()
        }
    }

    private fun dispatchGamepadStateLocked() {
        HidReportSender.sendGamepadStateAsync(
            buttonsMask = gamepadButtons,
            hat = gamepadHat,
            lx = gamepadLx,
            ly = gamepadLy,
            rx = gamepadRx,
            ry = gamepadRy,
            l2 = gamepadL2,
            r2 = gamepadR2
        )
    }

    // ── Cleanup ──

    override fun onCleared() {
        super.onCleared()
        bluetoothGamepadBridge?.release()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            bluetoothHidManager?.release()
        }
        val shouldDisableUsb = _transportMode.value == TransportMode.USB_ROOT && _hidArmed.value
        CoroutineScope(Dispatchers.IO).launch {
            usbBridgeServer.release()
            HidReportSender.close()
            if (shouldDisableUsb) {
                UsbGadgetManager.disable()
            }
        }
    }
}
