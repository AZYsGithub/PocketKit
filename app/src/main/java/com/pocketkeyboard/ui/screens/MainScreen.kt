package com.pocketkeyboard.ui.screens

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.res.Configuration
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pocketkeyboard.hid.BluetoothPermissions
import com.pocketkeyboard.ui.components.KeyboardLayout
import com.pocketkeyboard.ui.components.StatusCard
import com.pocketkeyboard.ui.theme.ArmedGreen
import com.pocketkeyboard.viewmodel.KeyboardViewModel
import com.pocketkeyboard.viewmodel.TabletInputMode
import com.pocketkeyboard.viewmodel.TransportMode
import kotlinx.coroutines.delay

enum class AppPage(val title: String) {
    CONNECT("Connect"),
    FULL_KEYBOARD("Keyboard"),
    QUICK_TYPE("Quick"),
    TRACKPAD("Trackpad"),
    TABLET("Tablet"),
    FOUR_KEY("4K"),
    CONTROLLER("Gamepad"),
    TOUCH("Touch"),
    MEDIA("Cam & Mic"),
    SETTINGS("Settings")
}

private enum class PendingBtAction {
    NONE,
    START,
    ENABLE_BT,
    DISCOVERABLE
}

/**
 * Main screen with separate pages for Connect (Bluetooth / USB HID), Full Keyboard, Quick Type, and Trackpad.
 */
@Composable
fun MainScreen(
    viewModel: KeyboardViewModel,
    modifier: Modifier = Modifier
) {
    val transportMode by viewModel.transportMode.collectAsState()
    val bluetoothSnapshot by viewModel.bluetoothSnapshot.collectAsState()
    val bluetoothBridgeHost by viewModel.bluetoothBridgeHost.collectAsState()
    val usbBridgeStatus by viewModel.usbBridgeStatus.collectAsState()
    val rootAvailable by viewModel.rootAvailable.collectAsState()
    val gadgetEnvironment by viewModel.gadgetEnvironment.collectAsState()
    val hidArmed by viewModel.hidArmed.collectAsState()
    val mouseAvailable by viewModel.mouseAvailable.collectAsState()
    val gamepadAvailable by viewModel.gamepadAvailable.collectAsState()
    val tabletAvailable by viewModel.tabletAvailable.collectAsState()
    val connectionStatus by viewModel.connectionStatus.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val shiftActive by viewModel.shiftActive.collectAsState()
    val capsLockActive by viewModel.capsLockActive.collectAsState()
    val activeModifiers by viewModel.activeModifiers.collectAsState()
    val holdModifiersMode by viewModel.holdModifiersMode.collectAsState()
    val verticalKeyboardTrackpad by viewModel.verticalKeyboardTrackpad.collectAsState()
    val slideToKeys by viewModel.slideToKeys.collectAsState()
    val slideToKeys4k by viewModel.slideToKeys4k.collectAsState()
    val showLockHint by viewModel.showLockHint.collectAsState()
    val showTouchDebug by viewModel.showTouchDebug.collectAsState()
    val showQualityOnTouch by viewModel.showQualityOnTouch.collectAsState()
    val displayQuality by viewModel.displayQuality.collectAsState()
    val showTouchIndicators by viewModel.showTouchIndicators.collectAsState()
    val displayMonitor by viewModel.displayMonitor.collectAsState()
    val showGamepadOverlay by viewModel.showGamepadOverlay.collectAsState()
    val gamepadOverlayAlpha by viewModel.gamepadOverlayAlpha.collectAsState()
    val trackpadSensitivity by viewModel.trackpadSensitivity.collectAsState()
    val controllerStyle by viewModel.controllerStyle.collectAsState()
    val tabletInputMode by viewModel.tabletInputMode.collectAsState()
    val tabletAreaScale by viewModel.tabletAreaScale.collectAsState()
    val tabletAspectMode by viewModel.tabletAspectMode.collectAsState()
    val tabletCustomWidth by viewModel.tabletCustomWidth.collectAsState()
    val tabletCustomHeight by viewModel.tabletCustomHeight.collectAsState()
    val tabletAreaOffsetX by viewModel.tabletAreaOffsetX.collectAsState()
    val tabletAreaOffsetY by viewModel.tabletAreaOffsetY.collectAsState()
    val showTabletButtons by viewModel.showTabletButtons.collectAsState()
    val tabletButtonPosition by viewModel.tabletButtonPosition.collectAsState()
    val showTabletShortcuts by viewModel.showTabletShortcuts.collectAsState()
    val tabletShortcutCount by viewModel.tabletShortcutCount.collectAsState()
    val tabletShortcutSide by viewModel.tabletShortcutSide.collectAsState()
    val tabletShortcuts by viewModel.tabletShortcuts.collectAsState()
    val fourKeyBindings by viewModel.fourKeyBindings.collectAsState()
    val fourKeyHaptics by viewModel.fourKeyHaptics.collectAsState()
    val fourKeyShowKeyNames by viewModel.fourKeyShowKeyNames.collectAsState()
    val isFocusLocked by viewModel.isFocusLocked.collectAsState()
    val focusUnlockKey by viewModel.focusUnlockKey.collectAsState()
    val quickTypeText by viewModel.quickTypeText.collectAsState()

    val isPortrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var currentPage by rememberSaveable { mutableStateOf(AppPage.CONNECT) }
    var gamepadFullscreen by rememberSaveable { mutableStateOf(false) }
    var pendingBtAction by remember { mutableStateOf(PendingBtAction.NONE) }
    var lockBannerDimmed by remember { mutableStateOf(false) }
    val softwareKeyboardController = LocalSoftwareKeyboardController.current

    val btEnableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshBluetoothState()
    }

    val btDiscoverableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshBluetoothState()
    }

    fun launchEnableBluetooth() {
        try {
            btEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }

    fun launchMakeDiscoverable() {
        viewModel.ensureBluetoothHidRegisteredForDiscovery()
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
        }
        try {
            btDiscoverableLauncher.launch(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        val action = pendingBtAction
        pendingBtAction = PendingBtAction.NONE

        viewModel.onBluetoothPermissionsResult(
            allGranted = allGranted,
            autoStart = (action == PendingBtAction.START || action == PendingBtAction.DISCOVERABLE)
        )

        if (allGranted) {
            when (action) {
                PendingBtAction.ENABLE_BT -> launchEnableBluetooth()
                PendingBtAction.DISCOVERABLE -> launchMakeDiscoverable()
                else -> Unit
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshBluetoothState()
                if (viewModel.transportMode.value == TransportMode.USB_BRIDGE) {
                    viewModel.refreshUsbBridge()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(currentPage, isPortrait, verticalKeyboardTrackpad) {
        viewModel.setLowLatencyTouchActive(
            currentPage == AppPage.TRACKPAD ||
                currentPage == AppPage.TABLET ||
                currentPage == AppPage.FOUR_KEY ||
                currentPage == AppPage.CONTROLLER ||
                currentPage == AppPage.TOUCH ||
                (currentPage == AppPage.FULL_KEYBOARD && isPortrait && verticalKeyboardTrackpad)
        )
    }

    // Hide system IME when leaving Quick Type so it never covers Full Keyboard
    LaunchedEffect(currentPage) {
        if (currentPage != AppPage.QUICK_TYPE) {
            softwareKeyboardController?.hide()
        }
        if (currentPage != AppPage.CONTROLLER) {
            gamepadFullscreen = false
        }
    }

    // Intercept Back gestures / button while Focus Lock is active
    BackHandler(enabled = isFocusLocked) {
        // Intentionally consumed: user exits Lock via configured physical Volume key or Power.
    }

    // Toggle immersive system bars & keep screen awake during Focus Lock
    LaunchedEffect(isFocusLocked) {
        val window = (context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (isFocusLocked) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        if (isFocusLocked) {
            lockBannerDimmed = false
            delay(2500L)
            lockBannerDimmed = true
        } else {
            lockBannerDimmed = false
        }
    }

    val lockBadgeAlpha by animateFloatAsState(
        targetValue = if (lockBannerDimmed) 0.25f else 0.92f,
        label = "lockBadgeAlpha"
    )

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val hideTabBar = isFocusLocked || (currentPage == AppPage.CONTROLLER && gamepadFullscreen)
                if (!hideTabBar) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ScrollableTabRow(
                            selectedTabIndex = currentPage.ordinal,
                            edgePadding = 4.dp,
                            modifier = Modifier.weight(1f)
                        ) {
                            AppPage.entries.forEach { page ->
                                val btAnyConnected = transportMode == TransportMode.BLUETOOTH &&
                                    (hidArmed || bluetoothBridgeHost != null)
                                val connectActive = hidArmed || btAnyConnected
                                val icon = when (page) {
                                    AppPage.CONNECT -> when {
                                        btAnyConnected -> Icons.Filled.BluetoothConnected
                                        transportMode == TransportMode.BLUETOOTH ->
                                            Icons.Filled.Bluetooth
                                        else -> Icons.Filled.Usb
                                    }
                                    AppPage.FULL_KEYBOARD -> Icons.Filled.Keyboard
                                    AppPage.QUICK_TYPE -> Icons.Filled.Edit
                                    AppPage.TRACKPAD -> Icons.Filled.TouchApp
                                    AppPage.TABLET -> Icons.Filled.Brush
                                    AppPage.FOUR_KEY -> Icons.Filled.ViewColumn
                                    AppPage.CONTROLLER -> Icons.Filled.SportsEsports
                                    AppPage.TOUCH -> Icons.Filled.PanTool
                                    AppPage.MEDIA -> Icons.Filled.Videocam
                                    AppPage.SETTINGS -> Icons.Filled.Settings
                                }
                                Tab(
                                    selected = currentPage == page,
                                    onClick = { currentPage = page },
                                    text = {
                                        Text(
                                            text = page.title,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = if (page == AppPage.CONNECT && connectActive) {
                                                ArmedGreen
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                    }
                                )
                            }
                        }

                        if (currentPage != AppPage.CONNECT && currentPage != AppPage.SETTINGS) {
                            IconButton(
                                onClick = { viewModel.setFocusLocked(true) }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "Enter Focus Lock Mode",
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                when (currentPage) {
                    AppPage.CONNECT -> {
                        StatusCard(
                            transportMode = transportMode,
                            bluetoothSnapshot = bluetoothSnapshot,
                            bluetoothBridgeHost = bluetoothBridgeHost,
                            usbBridgeStatus = usbBridgeStatus,
                            rootAvailable = rootAvailable,
                            gadgetEnvironment = gadgetEnvironment,
                            hidArmed = hidArmed,
                            connectionStatus = connectionStatus,
                            isLoading = isLoading,
                            errorMessage = errorMessage,
                            onSelectTransportMode = viewModel::selectTransportMode,
                            onToggleBluetoothHid = viewModel::toggleBluetoothHid,
                            onConnectBluetoothHost = viewModel::connectBluetoothHost,
                            onDisconnectBluetoothHost = viewModel::disconnectBluetoothHost,
                            onRefreshBluetooth = { viewModel.refreshBluetoothState() },
                            onRequestBluetoothPermissions = {
                                val perms = BluetoothPermissions.requiredPermissions()
                                if (perms.isEmpty()) {
                                    viewModel.onBluetoothPermissionsResult(
                                        allGranted = true,
                                        autoStart = true
                                    )
                                } else {
                                    pendingBtAction = PendingBtAction.START
                                    btPermissionLauncher.launch(perms)
                                }
                            },
                            onRequestEnableBluetooth = {
                                if (!BluetoothPermissions.hasRequiredPermissions(context)) {
                                    pendingBtAction = PendingBtAction.ENABLE_BT
                                    btPermissionLauncher.launch(BluetoothPermissions.requiredPermissions())
                                } else {
                                    launchEnableBluetooth()
                                }
                            },
                            onMakeDiscoverable = {
                                if (!BluetoothPermissions.hasRequiredPermissions(context)) {
                                    pendingBtAction = PendingBtAction.DISCOVERABLE
                                    btPermissionLauncher.launch(BluetoothPermissions.requiredPermissions())
                                } else {
                                    launchMakeDiscoverable()
                                }
                            },
                            onOpenBluetoothSettings = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                } catch (_: Exception) {
                                }
                            },
                            onToggleUsbBridge = viewModel::toggleUsbBridge,
                            onRefreshUsbBridge = viewModel::refreshUsbBridge,
                            onOpenTetherSettings = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                                } catch (_: Exception) {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            onToggleHid = viewModel::toggleHid,
                            onRefreshEnvironment = viewModel::refreshEnvironment,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppPage.FULL_KEYBOARD -> {
                        if (isPortrait) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalArrangement = if (verticalKeyboardTrackpad) {
                                    Arrangement.Top
                                } else {
                                    Arrangement.Center
                                }
                            ) {
                                KeyboardLayout(
                                    isShiftActive = shiftActive,
                                    isCapsLockActive = capsLockActive,
                                    activeModifiers = activeModifiers,
                                    onKeyDown = viewModel::onKeyDown,
                                    onKeyUp = viewModel::onKeyUp,
                                    compactRows = true,
                                    slideToKeys = slideToKeys,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                if (verticalKeyboardTrackpad) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    TrackpadPanel(
                                        enabled = hidArmed && mouseAvailable,
                                        buttonHeight = 48.dp,
                                        sensitivity = trackpadSensitivity,
                                        onMouseMove = viewModel::onMouseMove,
                                        onMouseScroll = viewModel::onMouseScroll,
                                        onMouseButtonDown = viewModel::onMouseButtonDown,
                                        onMouseButtonUp = viewModel::onMouseButtonUp,
                                        onMouseClick = viewModel::onMouseClick,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 4.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        } else {
                            KeyboardLayout(
                                isShiftActive = shiftActive,
                                isCapsLockActive = capsLockActive,
                                activeModifiers = activeModifiers,
                                onKeyDown = viewModel::onKeyDown,
                                onKeyUp = viewModel::onKeyUp,
                                compactRows = false,
                                slideToKeys = slideToKeys,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    AppPage.QUICK_TYPE -> {
                        QuickTypeScreen(
                            text = quickTypeText,
                            hidArmed = hidArmed,
                            transportMode = transportMode,
                            onTextChanged = viewModel::onQuickTypeTextChanged,
                            onSendQuickKey = viewModel::sendQuickKey,
                            onClearBox = viewModel::clearQuickTypeBox,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppPage.TRACKPAD -> {
                        TrackpadScreen(
                            hidArmed = hidArmed,
                            mouseAvailable = mouseAvailable,
                            transportMode = transportMode,
                            sensitivity = trackpadSensitivity,
                            onMouseMove = viewModel::onMouseMove,
                            onMouseScroll = viewModel::onMouseScroll,
                            onMouseButtonDown = viewModel::onMouseButtonDown,
                            onMouseButtonUp = viewModel::onMouseButtonUp,
                            onMouseClick = viewModel::onMouseClick,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppPage.TABLET -> {
                        TabletScreen(
                            hidArmed = hidArmed,
                            tabletAvailable = tabletAvailable,
                            transportMode = transportMode,
                            inputMode = tabletInputMode,
                            areaScale = tabletAreaScale,
                            aspectMode = tabletAspectMode,
                            customWidth = tabletCustomWidth,
                            customHeight = tabletCustomHeight,
                            areaOffsetX = tabletAreaOffsetX,
                            areaOffsetY = tabletAreaOffsetY,
                            showButtons = showTabletButtons,
                            buttonPosition = tabletButtonPosition,
                            showShortcuts = showTabletShortcuts,
                            shortcutCount = tabletShortcutCount,
                            shortcutSide = tabletShortcutSide,
                            shortcuts = tabletShortcuts,
                            isFocusLocked = isFocusLocked,
                            onCycleInputMode = {
                                val modes = TabletInputMode.entries
                                val next = modes[(tabletInputMode.ordinal + 1) % modes.size]
                                viewModel.setTabletInputMode(next)
                            },
                            onEnterFocusLock = { viewModel.setFocusLocked(true) },
                            onCustomAreaChange = viewModel::setTabletCustomArea,
                            onAreaOffsetChange = viewModel::setTabletAreaOffset,
                            onResetArea = viewModel::resetTabletArea,
                            onTabletMove = viewModel::onTabletMove,
                            onTabletPenUp = viewModel::onTabletPenUp,
                            onTabletButtonDown = viewModel::onTabletButtonDown,
                            onTabletButtonUp = viewModel::onTabletButtonUp,
                            onTabletClick = viewModel::onTabletClick,
                            onShortcutPressed = viewModel::setTabletShortcutPressed,
                            onReleaseAllShortcuts = viewModel::releaseAllTabletShortcuts,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppPage.FOUR_KEY -> {
                        FourKeyScreen(
                            hidArmed = hidArmed,
                            transportMode = transportMode,
                            bindings = fourKeyBindings,
                            hapticsEnabled = fourKeyHaptics,
                            showKeyNames = fourKeyShowKeyNames,
                            slideBetweenLanes = slideToKeys4k,
                            isFocusLocked = isFocusLocked,
                            onEnterFocusLock = { viewModel.setFocusLocked(true) },
                            onLanePressed = viewModel::setFourKeyLanePressed,
                            onReleaseAll = viewModel::releaseAllFourKeys,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppPage.CONTROLLER -> {
                        ControllerScreen(
                            hidArmed = hidArmed,
                            gamepadAvailable = gamepadAvailable,
                            transportMode = transportMode,
                            bluetoothBridgeHost = bluetoothBridgeHost,
                            controllerStyle = controllerStyle,
                            isFullscreen = gamepadFullscreen,
                            onToggleFullscreen = { gamepadFullscreen = !gamepadFullscreen },
                            onToggleControllerStyle = viewModel::setControllerStyle,
                            onButtonChange = viewModel::setGamepadButton,
                            onDpadChange = viewModel::setGamepadDpad,
                            onLeftStickChange = viewModel::setGamepadLeftStick,
                            onRightStickChange = viewModel::setGamepadRightStick,
                            onTriggerChange = viewModel::setGamepadTrigger,
                            onResetGamepad = viewModel::resetGamepadState,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppPage.TOUCH -> {
                        TouchTestScreen(
                            hidArmed = hidArmed,
                            transportMode = transportMode,
                            quality = displayQuality,
                            showQualityControls = showQualityOnTouch,
                            showDebug = showTouchDebug,
                            showTouchIndicators = showTouchIndicators,
                            isFocusLocked = isFocusLocked,
                            onEnterFocusLock = { viewModel.setFocusLocked(true) },
                            showGamepadOverlay = showGamepadOverlay,
                            overlayAlpha = gamepadOverlayAlpha,
                            gamepadAvailable = gamepadAvailable,
                            controllerStyle = controllerStyle,
                            onToggleControllerStyle = viewModel::setControllerStyle,
                            onGamepadButton = viewModel::setGamepadButton,
                            onGamepadDpad = viewModel::setGamepadDpad,
                            onGamepadLeftStick = viewModel::setGamepadLeftStick,
                            onGamepadRightStick = viewModel::setGamepadRightStick,
                            onGamepadTrigger = viewModel::setGamepadTrigger,
                            onResetGamepad = viewModel::resetGamepadState,
                            onSelectPreset = viewModel::setDisplayPreset,
                            onTouch = viewModel::onTouchContact,
                            onDisplayRequest = viewModel::sendDisplayRequest,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppPage.MEDIA -> {
                        MediaScreen(
                            ready = hidArmed && transportMode == TransportMode.USB_BRIDGE,
                            onAudioRequest = viewModel::sendAudioRequest,
                            onCameraRequest = viewModel::sendCameraRequest,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppPage.SETTINGS -> {
                        SettingsScreen(
                            holdModifiersMode = holdModifiersMode,
                            verticalKeyboardTrackpad = verticalKeyboardTrackpad,
                            slideToKeys = slideToKeys,
                            slideToKeys4k = slideToKeys4k,
                            showLockHint = showLockHint,
                            showTouchDebug = showTouchDebug,
                            showTouchIndicators = showTouchIndicators,
                            displayMonitor = displayMonitor,
                            showGamepadOverlay = showGamepadOverlay,
                            gamepadOverlayAlpha = gamepadOverlayAlpha,
                            showQualityOnTouch = showQualityOnTouch,
                            displayQuality = displayQuality,
                            trackpadSensitivity = trackpadSensitivity,
                            controllerStyle = controllerStyle,
                            tabletInputMode = tabletInputMode,
                            tabletAreaScale = tabletAreaScale,
                            tabletAspectMode = tabletAspectMode,
                            tabletCustomWidth = tabletCustomWidth,
                            tabletCustomHeight = tabletCustomHeight,
                            showTabletButtons = showTabletButtons,
                            tabletButtonPosition = tabletButtonPosition,
                            showTabletShortcuts = showTabletShortcuts,
                            tabletShortcutCount = tabletShortcutCount,
                            tabletShortcutSide = tabletShortcutSide,
                            tabletShortcuts = tabletShortcuts,
                            fourKeyBindings = fourKeyBindings,
                            fourKeyHaptics = fourKeyHaptics,
                            fourKeyShowKeyNames = fourKeyShowKeyNames,
                            focusUnlockKey = focusUnlockKey,
                            onToggleHoldModifiers = viewModel::setHoldModifiersMode,
                            onToggleVerticalKeyboardTrackpad = viewModel::setVerticalKeyboardTrackpad,
                            onToggleSlideToKeys = viewModel::setSlideToKeys,
                            onToggleSlideToKeys4k = viewModel::setSlideToKeys4k,
                            onToggleShowLockHint = viewModel::setShowLockHint,
                            onToggleShowTouchDebug = viewModel::setShowTouchDebug,
                            onToggleShowTouchIndicators = viewModel::setShowTouchIndicators,
                            onSelectDisplayMonitor = viewModel::setDisplayMonitor,
                            onToggleShowGamepadOverlay = viewModel::setShowGamepadOverlay,
                            onSetGamepadOverlayAlpha = viewModel::setGamepadOverlayAlpha,
                            onToggleShowQualityOnTouch = viewModel::setShowQualityOnTouch,
                            onSelectDisplayPreset = viewModel::setDisplayPreset,
                            onSetDisplayCustom = viewModel::setDisplayCustom,
                            onTrackpadSensitivityChange = viewModel::setTrackpadSensitivity,
                            onSelectControllerStyle = viewModel::setControllerStyle,
                            onSelectTabletInputMode = viewModel::setTabletInputMode,
                            onTabletAreaScaleChange = viewModel::setTabletAreaScale,
                            onSelectTabletAspectMode = viewModel::setTabletAspectMode,
                            onTabletCustomWidthChange = viewModel::setTabletCustomWidth,
                            onTabletCustomHeightChange = viewModel::setTabletCustomHeight,
                            onResetTabletArea = viewModel::resetTabletArea,
                            onToggleShowTabletButtons = viewModel::setShowTabletButtons,
                            onSelectTabletButtonPosition = viewModel::setTabletButtonPosition,
                            onToggleShowTabletShortcuts = viewModel::setShowTabletShortcuts,
                            onSelectTabletShortcutCount = viewModel::setTabletShortcutCount,
                            onSelectTabletShortcutSide = viewModel::setTabletShortcutSide,
                            onSetTabletShortcut = viewModel::setTabletShortcut,
                            onApplyTabletShortcutPreset = viewModel::applyTabletShortcutPreset,
                            onSetFourKeyBinding = viewModel::setFourKeyBinding,
                            onApplyFourKeyPreset = viewModel::applyFourKeyPreset,
                            onToggleFourKeyHaptics = viewModel::setFourKeyHaptics,
                            onToggleFourKeyShowKeyNames = viewModel::setFourKeyShowKeyNames,
                            onSelectFocusUnlockKey = viewModel::setFocusUnlockKey,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (isFocusLocked && showLockHint) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 6.dp)
                        .alpha(lockBadgeAlpha),
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f),
                    tonalElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.inverseOnSurface
                        )
                        Text(
                            text = "Locked • Press ${focusUnlockKey.shortHint} or Power to exit",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.inverseOnSurface
                        )
                    }
                }
            }
        }
    }
}
