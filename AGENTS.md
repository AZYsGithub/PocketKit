# AGENTS.md — PocketKeyboard Developer & Agent Guide

This document provides technical context, build rules, architecture details, and invariants for AI agents and contributors working on **PocketKeyboard** (`com.pocketkeyboard`).

---

## 1. Project Identity & Build Constraints

- **Package / Application ID:** `com.pocketkeyboard`
- **Gradle Root Name:** `PocketKeyboard` (`settings.gradle.kts`)
- **Language / UI:** Kotlin `1.9.22`, Jetpack Compose (`compose-bom:2024.02.00`), Material 3 (`1.5.8` Compose compiler)
- **Android SDK:** `compileSdk = 34`, `minSdk = 26`, `targetSdk = 34`
- **Required JDK:** **JDK 17** (`sourceCompatibility` / `targetCompatibility = 17`).
  - **CRITICAL:** Android Gradle Plugin `8.3.0` and Kotlin `1.9.22` **fail** when executed with JDK 21+ or JDK 25. Always run Gradle with `JAVA_HOME` pointing to JDK 17.
- **Kotlin Compiler Strategy:** `kotlin.compiler.execution.strategy=in-process` is set in `gradle.properties` to prevent silent Kotlin daemon IPC failures on Windows.
- **Repository Hygiene:** Keep `build/`, `app/build/`, `.gradle/`, and `local.properties` out of git commits (already listed in `.gitignore`). Do not hardcode machine-specific paths in `gradle.properties` or `gradlew.bat`.

### Build Commands (Windows PowerShell)
```powershell
$env:JAVA_HOME = "<path-to-jdk-17>"
# Ensure local.properties has: sdk.dir=<path-to-android-sdk>
.\gradlew.bat assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`.

---

## 2. Architecture & Module Responsibilities

### HID Descriptors & Transport Layer (`com.pocketkeyboard.hid`)
- **`HidDescriptors.kt`**:
  - `USB_KEYBOARD_REPORT_DESCRIPTOR` (63 bytes), `USB_MOUSE_REPORT_DESCRIPTOR` (52 bytes), `USB_GAMEPAD_REPORT_DESCRIPTOR` (82 bytes), and `USB_TABLET_REPORT_DESCRIPTOR` (56 bytes, 5-byte absolute pointer report `0..32767` X/Y + 3 buttons) for separate USB ConfigFS interfaces.
  - `BLUETOOTH_COMBO_REPORT_DESCRIPTOR` (261 bytes) combining Keyboard (`REPORT_ID_KEYBOARD = 1`), Mouse (`REPORT_ID_MOUSE = 2`), Gamepad (`REPORT_ID_GAMEPAD = 3`), and Tablet (`REPORT_ID_TABLET = 4`) into a single Bluetooth HID SDP descriptor.
  - `HidGamepadMap`: DualSense-ordered 16-button bitmasks and 8-way Hat Switch constants.
  - **Descriptor Invariant:** Unsigned 8-bit axis maxima (`255`) MUST use 2-byte `0x26, 0xFF, 0x00` (never `0x25, 0xFF`, which is signed `-1`), and HID `Unit` / `Physical Maximum` MUST be reset after the Hat Switch.
- **`BluetoothHidManager.kt`** (`@RequiresApi(Build.VERSION_CODES.P)`):
  - Uses `(context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter` (never deprecated `BluetoothAdapter.getDefaultAdapter()`).
  - Registers with low-latency `BluetoothHidDeviceAppQosSettings` (`SERVICE_BEST_EFFORT`, `tokenRate = 2400`, `tokenBucketSize = 64`, `latency = 11250`us) so 10+ byte Bluetooth HID Gamepad packets fit cleanly, and automatically falls back to `null` QoS if an OEM stack rejects it synchronously or asynchronously.
  - Caches permission status in `@Volatile private var hasPermissionsCached` so hot `sendKeyboardReport` / `sendMouseReport` / `sendGamepadReport` / `sendTabletReport` calls perform zero Binder IPC.
  - Registers a `BroadcastReceiver` for `ACTION_STATE_CHANGED` and `ACTION_BOND_STATE_CHANGED` using `ContextCompat.registerReceiver(..., ContextCompat.RECEIVER_EXPORTED)` — **required** for Android 14 (`targetSdk = 34`) safety.
  - Implements `BluetoothHidDevice.Callback`: handles `onAppStatusChanged`, `onConnectionStateChanged`, `onVirtualCableUnplug`, `onGetReport` (returning last keyboard, empty mouse, last gamepad, or last tablet report), `onSetReport` / `onInterruptData` (acknowledges and syncs Caps Lock LED bit `0x02`).
  - **Report ID Invariant:** `BluetoothHidDevice.sendReport(host, id, data)` prepends the Report ID automatically in Android's Bluetooth stack. Always pass raw **8-byte** keyboard (`REPORT_ID_KEYBOARD = 1`), **4-byte** mouse (`REPORT_ID_MOUSE = 2`), **9-byte** gamepad (`REPORT_ID_GAMEPAD = 3`), and **5-byte** tablet (`REPORT_ID_TABLET = 4`) arrays; never prepend the Report ID byte manually.
  - `BluetoothPermissions` handles API 31+ runtime permissions (`BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`); legacy `BLUETOOTH` / `BLUETOOTH_ADMIN` are capped with `maxSdkVersion="30"` in `AndroidManifest.xml`.
- **`BluetoothGamepadBridgeServer.kt`**:
  - No-root Classic Bluetooth RFCOMM server (`SERVICE_UUID = 706b6264-5842-4f58-5041-440000000001`) that streams 12-byte checksummed frames (`[0xA5, 0x5A, 9-byte gamepad report, XOR(bytes 2..10)]`) directly to `PocketPadXboxBridge.exe` on Windows, bypassing Windows' cached Bluetooth HID SDP descriptor while coexisting with `BluetoothHidDevice`.
- **`UsbBridgeServer.kt`**:
  - No-root wired USB Bridge server (`PocketBridge v2`, TCP & UDP on port `27189`). Handles `adb forward` (`127.0.0.1:27189`, `TCP_NODELAY`) and USB Tethering (`RNDIS`/`NCM` UDP, `2500ms` PING keepalive) simultaneously with zero per-frame allocations (`[0xA5, 0x5B, type, len, payload..., XOR(type..payload)]`), including `TYPE_GAMEPAD` (`0x01`), `TYPE_MOUSE` (`0x02`), `TYPE_KEYBOARD` (`0x03`), `TYPE_PING` (`0x04`), `TYPE_PONG` (`0x05`), `TYPE_TABLET` (`0x06`, 5 bytes), and `TYPE_TOUCH` (`0x07`, 7 bytes: `[id 0..9, state 0=up/1=down/2=move/3=cancel, xLo, xHi, yLo, yHi, seq]`, x/y normalized `0`–`32767`, `seq` = wrapping frame counter so the bridge can print `[TOUCH] N touch frame(s) lost`; the bridge also prints `[TOUCH] N ms without a touch frame` for silences over 100 ms while a finger is down, and the Touch page shows the phone-side worst touch gap / send time / queue depth via `HidReportSender.consumeTouchStats()`), prioritizing UDP over TCP when active. Touch frames go through `HidReportSender.sendTouchAsync` (FIFO `PocketKeyboard-TouchWorker`, never coalesced, USB Bridge only via `HidOutputBackend.touchAvailable`); the `Touch` page (`TouchTestScreen`) is the multi-touch + PC display page. `TYPE_DISPLAY` (`0x08`, 5 bytes: `[enable, heightLo, heightHi, fps, mbps]`, phone -> PC, resent every 1 s while the page shows the display) asks the bridge to stream the PC screen; `video/VideoReceiver` listens on TCP `27190`, cuts the raw Annex-B H.264 stream into access units (a picture ends when the next picture's first NAL arrives, so +1 frame of latency) and renders it with a low-latency `MediaCodec` on a `SurfaceView`; the pad is letterboxed to the video's aspect ratio so touch normalization matches what is shown. Quality is a `DisplayQuality` (`video/DisplayQuality.kt`): a preset id (`480p30`, `720p30`, `720p60`, `1080p30`, `1080p60` default, `1440p60`, experimental `720p120` / `1080p120`) or `custom` (height / fps / bitrate), persisted as `display_preset` + `display_custom_*`, changed in Settings (**PC Display & Touch**) and optionally on the Touch page (`show_quality_on_touch`, default on). The `native60` preset (height `0`) streams the PC's own resolution: `VideoStreamer` then tries GPU zero-copy ddagrab -> NVENC / AMF first (no `hwdownload`, no scaler), then the system-memory paths; scaled presets always use `hwdownload` + `scale` (zero-copy entries are skipped). In Lock mode `TouchTestScreen` hides every header element and shows only the letterboxed pad / video. `VideoReceiver` renders only the newest decoded picture when several are waiting, sets the Qualcomm / MediaTek low-latency decoder keys, and exposes `streamToDecoderMs` (includes the +1 frame wait) / `decodeToScreenMs` for the debug overlay. The touch debug overlay is behind `show_touch_debug` (default off) and `show_lock_hint` (default on) controls the Lock-mode badge. Requires `<uses-permission android:name="android.permission.INTERNET" />` in `AndroidManifest.xml`.
- **`UsbGadgetManager.kt`**:
  - `detectEnvironment()` probes in a single `su` shell call: `/config/usb_gadget`, `/sys/kernel/config/usb_gadget` (mounting `configfs` if needed), pre-existing `/dev/hidg*` nodes (`EXISTING_HIDG`), legacy `/sys/class/android_usb/android0` (`ANDROID_USB`), and `/dev/gadget` (`hasGadgetFs`).
  - `enable()` saves `getprop sys.usb.config`, sets `sys.usb.config none`, configures `hid.usb0` (keyboard) and best-effort `hid.usb1` (mouse) + `hid.usb2` (gamepad) + `hid.usb3` (tablet, automatically unlinking `hid.usb3` and retrying UDC bind if the kernel UDC has fewer than 4 endpoints), and falls back from standalone `pocketkeyboard` gadget to `g1` (`configs/b.1` or `c.1`) if `mkdir`/`ln -s` returns `EPERM`.
  - **ConfigFS Symlink Invariant:** Use `ln -s <src> <dst>/hid.usb0` (no `-f`, no trailing slash).
  - `disable()` unbinds UDC, removes `hid.usb0`–`hid.usb3` symlinks/functions (without deleting `g1`), and restores `sys.usb.config`.
- **`HidReportSender.kt`**:
  - Abstracts transport output via `HidOutputBackend`:
    - `UsbHidOutputBackend` (`open()`): every node (`/dev/hidg0` keyboard, `/dev/hidg1` mouse, `/dev/hidg2` gamepad, `/dev/hidg3` tablet) goes through the shared `UsbHidNodeWriter` (direct `FileOutputStream` with automatic `su` pipe fallback). Pacing: `1ms` direct / `4ms` `su` for mouse + tablet.
      - **Echo-gated `su` pipe invariant:** the `su` fallback runs ONE long-lived `exec tee "<node>" 2>/dev/null` per node and writes raw report bytes to its stdin (never one `printf` per report, never a bare `cat`). `tee` echoes every consumed byte back on stdout; a daemon reader thread (`PocketKeyboard-HidAck`) counts the echoes and `awaitPipeDrained()` holds the writer until the previous report was consumed (`400ms` first-ack grace then ungated if `tee` never echoes, `40ms` stall resync afterwards). Without this, the kernel HID gadget (which only accepts the next report after the host polled the previous one) lets the pipe fill with stale positions and the cursor lags by seconds. The worker keeps coalescing to the newest position while it waits, and keyboard reports are never dropped (FIFO).
    - `UsbBridgeOutputBackend` (`openUsbBridge()`): delegates Keyboard/Mouse/Gamepad/Tablet to `UsbBridgeServer` at `4ms` (`250 Hz`).
    - `BluetoothHidOutputBackend` (`openBluetooth()`): delegates to `BluetoothHidManager.sendKeyboardReport` / `sendMouseReport` / `sendGamepadReport` / `sendTabletReport` (`11ms` monotonic deadline interval).
  - **Keyboard Invariant:** `sendKeyUp(modifiers)` MUST preserve active `modifiers` in byte `0` so releasing a normal key does not wipe held/toggled modifier keys on the host; `sendKeyboardStateAsync(modifiers, keyCodes)` dispatches 6-KRO reports in strict FIFO order via `PocketKeyboard-KbdWorker` (`Thread.MAX_PRIORITY` single-thread executor).
  - **Zero-Allocation Deadline-Paced Workers (`PocketKeyboard-MouseWorker`, `PocketKeyboard-TabletWorker` & `PocketKeyboard-GamepadWorker`):** All run at `Thread.MAX_PRIORITY`, reuse pre-allocated byte buffers, pace inside `synchronized` locks via `wait(ms, ns)`, and wake with `0ms` latency on button/D-pad/click/pen edges (`gamepadImmediateWake` / `mouseImmediateWake` / `tabletImmediateWake`).
  - **Click Queue (`pendingClickQueue` / `pendingTabletClickQueue`):** Instant clicks MUST use `sendMouseClickAsync()` / `sendTabletClickAsync()`, NOT back-to-back down + up calls.
- **`HidKeyMap.kt` & `HidCharMapper.kt`**:
  - `HidKeyMap`: USB HID Usage Tables 1.12 scan codes and modifier bitmasks.
  - `HidCharMapper`: Maps printable ASCII + `\n` + `\t` to `(modifier, keyCode)` for US QWERTY.

### Root Execution (`com.pocketkeyboard.root`)
- **`RootShell.kt`**: Executes `su` commands (`isRootAvailable()`, `execute()`, `executeBatch()`) for USB HID mode only. Never assume non-root apps can open `/dev/hidg*` directly—SELinux `untrusted_app` policies block direct `open()` on most Android ROMs even after `chmod 666`.

### State Management (`com.pocketkeyboard.viewmodel`)
- **`KeyboardViewModel.kt`**:
  - Extends `AndroidViewModel` so `BluetoothHidManager`, `BluetoothGamepadBridgeServer`, and `SharedPreferences` (`pocket_keyboard_prefs`) receive the `Application` context.
  - Manages `TransportMode` (`BLUETOOTH` default on Android 9+ / API 28+, `USB_BRIDGE` no-root UDP/ADB wired mode, `USB_ROOT` default on API 26–27 or when selected), `ControllerStyle` (`XBOX` default / `PS5`), `TabletInputMode` (`DRAW` / `HOVER` / `TAP_CLICK`), `TabletAspectMode` (`FULL` / `RATIO_16_9` / `RATIO_16_10` / `RATIO_4_3`), `FourKeyBinding` (4 customizable rhythm lanes via `FourKeyCatalog`, default `D F J K`), `FocusUnlockKey` (`ANY_VOLUME` / `VOLUME_UP` / `VOLUME_DOWN` / `DOUBLE_VOLUME`), `bluetoothSnapshot`, `bluetoothBridgeHost`, `usbBridgeStatus`, `rootAvailable`, `gadgetEnvironment`, `hidArmed`, `mouseAvailable`, `tabletAvailable`, `gamepadAvailable` (can be enabled independently of `_hidArmed` when Direct Bluetooth Bridge is connected), `connectionStatus`, `holdModifiersMode`, `verticalKeyboardTrackpad`, `trackpadSensitivity`, `tabletAreaScale`, `showTabletButtons`, `fourKeyHaptics`, `fourKeyShowKeyNames`, `isFocusLocked`, `shiftActive`, `capsLockActive`, `activeModifiers`, `quickTypeText`, 6-KRO `heldNormalKeys`/`fourKeyHeld` (`kbdStateLock`), and gamepad state (`gamepadLock`).
  - Synchronizes Bluetooth HID + RFCOMM Bridge via `syncBluetoothSession()` (`btSessionMutex`) and USB Bridge via `syncUsbBridgeSession()` (`usbBridgeMutex`). Socket start/stop/refresh calls run on `Dispatchers.IO`, never on the main thread.
  - Switching `TransportMode` cleanly disarms/closes the active transport before initializing the target transport; do NOT run `su` probes at startup while in `BLUETOOTH` mode.
  - `onCleared()` synchronously releases `BluetoothGamepadBridgeServer` and `BluetoothHidManager`, and dispatches `HidReportSender.close()` / `UsbGadgetManager.disable()` on `CoroutineScope(Dispatchers.IO)` (never `viewModelScope`, which is already cancelled).

### UI Layer (`com.pocketkeyboard.ui`)
- **`MainActivity.kt`**: Edge-to-edge Compose host that intercepts physical `KEYCODE_VOLUME_UP` / `KEYCODE_VOLUME_DOWN` in `dispatchKeyEvent` to exit `isFocusLocked` cleanly (consuming both `ACTION_DOWN` and `ACTION_UP`), and releases `isFocusLocked` in `onStop()` when the screen turns off via Power or app switches away.
- **`MainScreen.kt`**: 8-tab Material 3 `ScrollableTabRow` (`Connect`, `Keyboard`, `Quick`, `Trackpad`, `Tablet`, `4K`, `Gamepad`, `Settings`) plus a trailing **Focus Lock** button on input pages, `BackHandler(enabled = isFocusLocked)`, immersive system bars + `FLAG_KEEP_SCREEN_ON` while locked, and `gamepadFullscreen` toggle on `Gamepad`.
  - Hosts `ActivityResultContracts` launchers for Bluetooth runtime permissions, `ACTION_REQUEST_ENABLE`, and `ACTION_REQUEST_DISCOVERABLE`, plus an `ON_RESUME` lifecycle observer to refresh paired devices after returning from system Bluetooth settings.
  - Automatically hides the system IME (`LocalSoftwareKeyboardController`) when leaving `Quick`.
  - In `Keyboard`, checks `LocalConfiguration.current.orientation`:
    - **Landscape:** `KeyboardLayout(..., compactRows = false)` uses `Modifier.weight(1f)` per row so all 6 rows fill the screen without clipping the bottom row.
    - **Portrait:** `KeyboardLayout(..., compactRows = true)` uses fixed `42.dp` row height, and renders `TrackpadPanel` below when `verticalKeyboardTrackpad` is `true`.
    - **Slide to other keys (`slideToKeys`, persisted `slide_to_keys`, default off):** `KeyboardLayout(..., slideToKeys = true)` replaces the per-key `detectTapGestures` with a single multi-touch `awaitPointerEventScope` (`PointerEventPass.Initial`) on the whole layout. Each `KeyButton` reports its root bounds (`onGloballyPositioned`) and the layout hit-tests pointers against them. One pointer holds one key: entering a new key presses it first, then releases the previous one (`D` → `F` → `J`). Modifier / toggle keys never slide (a finger that starts on one stays locked to it; sliding onto one is ignored). Per-slot hold counts keep a key down while a second finger still holds it, and all held keys are released when the pointer scope is cancelled. **4K mode** has the same behavior for lanes (`slideToKeys4k`, persisted `slide_to_keys_4k`, default off): `FourKeyScreen(slideBetweenLanes = ...)` presses the lane a finger moves onto first, then releases the lane it left.
- **`StatusCard.kt`**: Dedicated **Connect** panel with `TransportModeSelector`, connection/pairing cards, and USB gadget diagnostics (no settings clutter; uses stable Material 3 components without experimental `@OptIn`).
- **`SettingsScreen.kt`**: Dedicated persisted **Settings** page organizing Modifier Key Mode, Portrait Keyboard Trackpad, Slide to other keys, Trackpad Sensitivity, Graphics Tablet options, 4K key bindings & presets, Focus Lock unlock key, and Controller Layout.
- **`TrackpadScreen.kt`**: Raw `awaitPointerEventScope` with `200ms` tap vs double-tap-drag state machine, 2-finger-to-1-finger transition jump guard (`hadMultiTouch`), adaptive acceleration + `roundToInt()`, 2-finger scroll/right-click, and Left/Middle/Right hold buttons.
- **`TabletScreen.kt`**: Absolute-positioning Graphics Tablet surface (`0..32767` X/Y) with primary `PointerId` lock, configurable aspect ratio & active area visualization, `Draw` / `Hover (osu!)` / `Tap-Click` modes, and optional Left/Right click buttons.
- **`FourKeyScreen.kt`**: 4-lane rhythm game touch surface driven by a single multi-touch `awaitPointerEventScope` mapping pointers to lanes with independent per-lane counts and true 4-finger simultaneous rollover.
- **`ControllerScreen.kt`**: Multi-touch Xbox / PS5 DualSense virtual controller with `PointerId`-locked floating-origin dynamic thumbsticks (`1.35` precision curve + radial deadzone), relative analog trigger modulation, Xbox outer-left stick placement, fullscreen toggle, and `DisposableEffect` neutral reset on dispose.

### Windows PC Xbox Bridge (`pc-xbox-bridge`)
- **`PocketPadXboxBridge.cpp`**: Standalone native Win32 C++17 bridge (`-lhid -lsetupapi -lws2_32 -lbthprops -liphlpapi -lwinmm`) that enables `timeBeginPeriod(1)`, uses non-blocking `ViGEmBus` IOCTLs + `GamepadCoalescer` (zero `Sleep(1)` backlog stalls), mirrors PocketKeyboard into `ViGEmBus` (`GUID_DEVINTERFACE_BUSENUM_VIGEM`) as an Xbox 360 (XInput) controller (`0x045E:0x028E`), and injects Relative Mouse, Absolute Tablet (`V2_TYPE_TABLET = 0x06`, `MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE`), and Keyboard via Win32 `SendInput` (`HostInputInjector`), plus multi-touch (`V2_TYPE_TOUCH = 0x07`) via `InitializeTouchInjection` / `InjectTouchInput` (looked up with `GetProcAddress`, up to 10 contacts, primary display, physical pixels after `SetProcessDPIAware()`; every call carries all active contacts and `releaseAll()` lifts them). At startup `disableProcessThrottling()` sets `HIGH_PRIORITY_CLASS` and opts out of Windows 11 EcoQoS / timer-resolution throttling (resolved at runtime via `SetProcessInformation`), so a background console window cannot stall input injection. `HostInputInjector::pumpTouch()` re-sends held contacts every `80ms` (Windows cancels an un-updated injected contact with error `1460` after ~1 s) and lifts any contact the phone has not mentioned for `300ms` (a lost `up` packet would otherwise leave Windows with a captured touch and a frozen physical mouse). The phone side (`HidReportSender`) therefore repeats every held contact about every `50ms` (`PocketKeyboard-TouchKeepalive`) and sends `up` / `cancel` twice; keepalive and duplicate frames are enqueued inside `touchLock` so a stray move can never follow an `up`. ffmpeg runs at `BELOW_NORMAL` priority so encoding never competes with input injection. `VideoStreamer` (UDP session only, needs the phone IP) launches `ffmpeg.exe` (next to the bridge or on `PATH`; `ddagrab` capture -> `scale` -> NVENC / Quick Sync / AMF / x264 fallback chain, `-bsf:v dump_extra`, TCP `tcp://<phone>:27190`) while `g_displayRequest` is fresh (< 4 s old), logs to `pocketpad-ffmpeg.log` next to the exe, and tries the next encoder when ffmpeg dies within 3 s. Supports priority order:
  1. **USB Tethering (UDP ~0.5–1.5 ms)** via `GetAdaptersAddresses(AF_INET, GAA_FLAG_INCLUDE_GATEWAYS, ...)` matching USB/RNDIS/NCM interfaces (plus `--udp <ip>` override).
  2. **USB ADB Tunnel (`TCP_NODELAY`)** automatically locating & invoking `adb.exe forward tcp:27189 tcp:27189` and requiring a genuine v2 `PING`/`PONG` handshake before plugging in `ViGEmBus`.
  3. **HID Gamepads** via `hid.dll` (`HidP_GetUsages` / `HidP_GetUsageValue`, boosting `00001124`/`bthenum`/`1D6B:0104`, filtering out ViGEm virtual devices `045E:028E` / `054C:05C4`), and
  4. **Bluetooth Direct Bridge** via Winsock `AF_BTH` / `BTHPROTO_RFCOMM` (`GUID_POCKETPAD_RFCOMM_BRIDGE` = `706b6264-5842-4f58-5041-440000000001`), bypassing stale Windows Bluetooth HID SDP caches (`detectStaleBluetoothHidCaches()` scans `HKLM\...\BTHPORT\Parameters\Devices\*\CachedServices`).
  Treats `ERROR_NO_MORE_ITEMS` (`259`) as non-fatal and supports `--test`, `--list`, and `--udp <ip>`.
- **`AndroidManifest.xml`**:
  - Declares `ACCESS_SUPERUSER`, `INTERNET`, legacy `BLUETOOTH` / `BLUETOOTH_ADMIN` (`maxSdkVersion="30"`), runtime `BLUETOOTH_CONNECT` / `BLUETOOTH_ADVERTISE`, and optional `android.hardware.bluetooth`.
  - `android:windowSoftInputMode="adjustResize|stateHidden"` and `android:configChanges="orientation|screenSize|screenLayout|keyboardHidden"`.

---

## 3. Guidelines for Future Changes

- **Never block the UI thread** with `RootShell`, `su` I/O, or Bluetooth binder calls on non-worker paths.
- **Avoid fixed heights on landscape keyboard rows**: Landscape phone viewports are ~360dp–411dp tall; any fixed height or unguarded banner above `KeyboardLayout` can push the bottom row off-screen.
- **Guard API 28+ / API 31+ Bluetooth calls** properly because `minSdk = 26` and `targetSdk = 34`.
- **Test both single-tap and double-tap-drag** if modifying `TrackpadPanel` pointer logic, and keep `sendMouseClickAsync` separate from delta coalescing.
