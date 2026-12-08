package com.pocketkeyboard.hid

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.DataOutputStream
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.LockSupport

interface HidOutputBackend {
    val mouseAvailable: Boolean
    val gamepadAvailable: Boolean
    val tabletAvailable: Boolean
    /** Multi-touch injection on the PC; only the USB Bridge transport (PocketPadXboxBridge.exe) offers it. */
    val touchAvailable: Boolean
        get() = false
    val mousePollIntervalMs: Long
    val gamepadPollIntervalMs: Long
        get() = mousePollIntervalMs
    val tabletPollIntervalMs: Long
        get() = mousePollIntervalMs
    fun sendKeyboardReport(report: ByteArray): Result<Unit>
    fun sendMouseReport(report: ByteArray)
    fun sendGamepadReport(report: ByteArray)
    fun sendTabletReport(report: ByteArray)
    fun sendTouchReport(report: ByteArray) { }
    fun close()
}

private class UsbHidNodeWriter(private val path: String) {
    @Volatile
    private var directStream: FileOutputStream? = try {
        FileOutputStream(path)
    } catch (_: Exception) {
        null
    }

    private var suProcess: Process? = null
    private var suStream: DataOutputStream? = null

    // Back-pressure for the `su` pipe. The kernel HID gadget only accepts the next report once the
    // host has polled the previous one (~100-125 Hz in practice). Without feedback, the app keeps
    // pushing reports into the pipe faster than that, the pipe fills with stale positions and the
    // cursor lags by seconds. `tee` echoes every byte it consumed back on stdout, so we know how
    // many reports are still waiting and can hold the worker (which coalesces to the newest
    // position while it waits) instead of queueing.
    private val sentBytes = AtomicLong(0L)
    private val echoedBytes = AtomicLong(0L)
    @Volatile private var gatingEnabled = true
    @Volatile private var everAcked = false

    init {
        if (directStream == null) {
            startSuPipe()
        }
    }

    private fun startSuPipe() {
        val proc = Runtime.getRuntime().exec("su")
        val os = DataOutputStream(proc.outputStream)
        os.writeBytes("exec tee \"$path\" 2>/dev/null\n")
        os.flush()
        sentBytes.set(0L)
        echoedBytes.set(0L)
        everAcked = false
        gatingEnabled = true
        suProcess = proc
        suStream = os

        val stdout = proc.inputStream
        val reader = Thread({
            val buf = ByteArray(256)
            try {
                while (true) {
                    val n = stdout.read(buf)
                    if (n < 0) break
                    if (n > 0) {
                        everAcked = true
                        echoedBytes.addAndGet(n.toLong())
                    }
                }
            } catch (_: Exception) { }
        }, "PocketKeyboard-HidAck")
        reader.isDaemon = true
        reader.start()
    }

    /** Blocks (briefly) until the previous report has been consumed, so the pipe never builds a backlog. */
    private fun awaitPipeDrained(reportSize: Int) {
        if (!gatingEnabled) return
        val deadline = System.nanoTime() + (if (everAcked) 40_000_000L else 400_000_000L)
        while (true) {
            val sent = sentBytes.get()
            val echoed = echoedBytes.get()
            if (echoed > sent) {
                echoedBytes.set(sent)
                return
            }
            if (sent - echoed < reportSize) return
            if (System.nanoTime() >= deadline) {
                if (everAcked) {
                    // Host stalled (or an ack was lost): resynchronise and carry on.
                    echoedBytes.set(sent)
                } else {
                    // This `tee` never echoes anything, so run ungated rather than stalling.
                    gatingEnabled = false
                }
                return
            }
            LockSupport.parkNanos(100_000L)
        }
    }

    val isDirect: Boolean
        get() = directStream != null

    fun write(report: ByteArray) {
        val direct = directStream
        if (direct != null) {
            try {
                direct.write(report)
                direct.flush()
                return
            } catch (_: Exception) {
                try { direct.close() } catch (_: Exception) { }
                directStream = null
                try {
                    startSuPipe()
                } catch (_: Exception) { }
            }
        }

        val suOs = suStream ?: return
        try {
            awaitPipeDrained(report.size)
            suOs.write(report)
            suOs.flush()
            sentBytes.addAndGet(report.size.toLong())
        } catch (_: Exception) { }
    }

    fun close() {
        try {
            directStream?.close()
        } catch (_: Exception) { }
        directStream = null

        try {
            suStream?.close() // EOF makes tee exit and release the node
            suProcess?.waitFor()
        } catch (_: Exception) { }
        suStream = null
        suProcess = null
    }
}

private class UsbHidOutputBackend(
    private val kbdDevicePath: String,
    mouseDevicePath: String?,
    gamepadDevicePath: String?,
    tabletDevicePath: String?
) : HidOutputBackend {

    // Same echo-gated writer as mouse/tablet/gamepad: no `printf` fork per key event, and the
    // pipe can never build a backlog if the host is slow to poll. Reports are never dropped; the
    // single keyboard worker simply waits for the previous one to be consumed (FIFO order kept).
    private val kbdWriter = UsbHidNodeWriter(kbdDevicePath)
    private val kbdWriteLock = Any()

    private val mouseWriter: UsbHidNodeWriter? = try {
        mouseDevicePath?.let { UsbHidNodeWriter(it) }
    } catch (e: Exception) {
        close()
        throw e
    }

    private val gamepadWriter: UsbHidNodeWriter? = try {
        gamepadDevicePath?.let { UsbHidNodeWriter(it) }
    } catch (_: Exception) {
        null
    }

    private val tabletWriter: UsbHidNodeWriter? = try {
        tabletDevicePath?.let { UsbHidNodeWriter(it) }
    } catch (_: Exception) {
        null
    }

    override val mouseAvailable: Boolean
        get() = mouseWriter != null

    override val gamepadAvailable: Boolean
        get() = gamepadWriter != null

    override val tabletAvailable: Boolean
        get() = tabletWriter != null

    override val mousePollIntervalMs: Long
        get() = if (mouseWriter?.isDirect == true) 1L else 4L

    override val gamepadPollIntervalMs: Long
        get() = if (gamepadWriter?.isDirect == true) 2L else 4L

    override val tabletPollIntervalMs: Long
        get() = if (tabletWriter?.isDirect == true) 1L else 4L

    override fun sendKeyboardReport(report: ByteArray): Result<Unit> {
        return synchronized(kbdWriteLock) {
            try {
                kbdWriter.write(report)
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    override fun sendMouseReport(report: ByteArray) {
        mouseWriter?.write(report)
    }

    override fun sendGamepadReport(report: ByteArray) {
        gamepadWriter?.write(report)
    }

    override fun sendTabletReport(report: ByteArray) {
        tabletWriter?.write(report)
    }

    override fun close() {
        try {
            synchronized(kbdWriteLock) {
                kbdWriter.close()
            }
        } catch (_: Exception) { }

        mouseWriter?.close()
        gamepadWriter?.close()
        tabletWriter?.close()
    }
}

private class BluetoothHidOutputBackend(
    private val sendKbd: (ByteArray) -> Result<Unit>,
    private val sendMouse: (ByteArray) -> Unit,
    private val sendGamepad: (ByteArray) -> Unit,
    private val sendTablet: (ByteArray) -> Unit
) : HidOutputBackend {

    override val mouseAvailable: Boolean = true
    override val gamepadAvailable: Boolean = true
    override val tabletAvailable: Boolean = true
    override val mousePollIntervalMs: Long = 8L
    override val gamepadPollIntervalMs: Long = 10L
    override val tabletPollIntervalMs: Long = 8L

    override fun sendKeyboardReport(report: ByteArray): Result<Unit> = sendKbd(report)

    override fun sendMouseReport(report: ByteArray) = sendMouse(report)

    override fun sendGamepadReport(report: ByteArray) = sendGamepad(report)

    override fun sendTabletReport(report: ByteArray) = sendTablet(report)

    override fun close() {
        // Profile lifecycle is managed by BluetoothHidManager.
    }
}

private class UsbBridgeOutputBackend(
    private val sendKbd: (ByteArray) -> Result<Unit>,
    private val sendMouse: (ByteArray) -> Unit,
    private val sendGamepad: (ByteArray) -> Unit,
    private val sendTablet: (ByteArray) -> Unit,
    private val sendTouch: (ByteArray) -> Unit = { }
) : HidOutputBackend {

    override val mouseAvailable: Boolean = true
    override val gamepadAvailable: Boolean = true
    override val tabletAvailable: Boolean = true
    override val touchAvailable: Boolean = true
    override val mousePollIntervalMs: Long = 1L
    override val gamepadPollIntervalMs: Long = 2L
    override val tabletPollIntervalMs: Long = 1L

    override fun sendKeyboardReport(report: ByteArray): Result<Unit> = sendKbd(report)

    override fun sendMouseReport(report: ByteArray) = sendMouse(report)

    override fun sendGamepadReport(report: ByteArray) = sendGamepad(report)

    override fun sendTabletReport(report: ByteArray) = sendTablet(report)

    override fun sendTouchReport(report: ByteArray) = sendTouch(report)

    override fun close() {
        // Transport lifecycle is managed by UsbBridgeServer.
    }
}

/**
 * Sends HID Keyboard (8-byte), Mouse (4-byte), and Gamepad (9-byte) reports over the active
 * transport backend.
 *
 * Mouse/Trackpad and Gamepad reports use dedicated zero-allocation, monotonic-deadline worker
 * threads so 120Hz/240Hz touch events never queue up or burst out of phase with Bluetooth HID.
 */
object HidReportSender {

    const val MOUSE_LEFT = 0x01
    const val MOUSE_RIGHT = 0x02
    const val MOUSE_MIDDLE = 0x04

    @Volatile
    private var activeBackend: HidOutputBackend? = null

    private val kbdExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "PocketKeyboard-KbdWorker").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
        }
    }

    // Multi-touch contacts must arrive in order (down -> moves -> up), so they use a plain FIFO
    // single-thread executor instead of the coalescing workers.
    private val touchExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "PocketKeyboard-TouchWorker").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
        }
    }

    // Touch diagnostics (reset every time they are read): where does a hiccup come from?
    //  - maxInputGap: longest silence between two consecutive touch moves (Android / panel side)
    //  - maxSend:     longest time one frame spent inside the network send (USB network side)
    //  - maxQueue:    most frames waiting for the send thread at once
    /** Which PC monitor the touch pad maps to (0 = primary); sent with every touch frame. */
    @Volatile var touchMonitor: Int = 0

    private val touchSeq = AtomicInteger(0)
    private val touchPending = AtomicInteger(0)
    @Volatile private var touchLastEnqueueNs = 0L
    @Volatile private var touchMaxInputGapNs = 0L
    @Volatile private var touchMaxSendNs = 0L
    @Volatile private var touchMaxQueue = 0

    class TouchStats(val maxInputGapMs: Float, val maxSendMs: Float, val maxQueue: Int)

    fun consumeTouchStats(): TouchStats {
        val stats = TouchStats(
            maxInputGapMs = touchMaxInputGapNs / 1_000_000f,
            maxSendMs = touchMaxSendNs / 1_000_000f,
            maxQueue = touchMaxQueue
        )
        touchMaxInputGapNs = 0L
        touchMaxSendNs = 0L
        touchMaxQueue = 0
        return stats
    }

    // Coalescing state for lag-free trackpad updates
    private val mouseLock = Object()
    private var pendingDx = 0
    private var pendingDy = 0
    private var pendingWheel = 0
    private var pendingButtons = 0
    private var lastSentMouseButtons = 0
    private val pendingClickQueue = ArrayDeque<Int>()
    private var hasPendingMouse = false
    private var mouseImmediateWake = false
    private var mouseWorkerIdle = false
    @Volatile
    private var mouseWorkerRunning = false
    @Volatile
    private var mouseWorkerThread: Thread? = null

    // Coalescing state for lag-free absolute graphics tablet updates
    private val tabletLock = Object()
    private var pendingTabletButtons = 0
    private var pendingTabletX = HidDescriptors.TABLET_MAX_COORD / 2
    private var pendingTabletY = HidDescriptors.TABLET_MAX_COORD / 2
    private var lastSentTabletButtons = 0
    private val pendingTabletClickQueue = ArrayDeque<Triple<Int, Int, Int>>()
    private var hasPendingTablet = false
    private var tabletImmediateWake = false
    private var tabletWorkerIdle = false
    @Volatile
    private var tabletWorkerRunning = false
    @Volatile
    private var tabletWorkerThread: Thread? = null

    // Coalescing state for lag-free gamepad updates
    private val gamepadLock = Object()
    private var pendingGamepadButtons = 0
    private var pendingGamepadHat = HidGamepadMap.HAT_NEUTRAL
    private var pendingLx = HidGamepadMap.AXIS_CENTER
    private var pendingLy = HidGamepadMap.AXIS_CENTER
    private var pendingRx = HidGamepadMap.AXIS_CENTER
    private var pendingRy = HidGamepadMap.AXIS_CENTER
    private var pendingL2 = 0
    private var pendingR2 = 0
    private var lastSentGamepadButtons = 0
    private var lastSentGamepadHat = HidGamepadMap.HAT_NEUTRAL
    private var hasPendingGamepad = false
    private var gamepadImmediateWake = false
    private var gamepadWorkerIdle = false
    @Volatile
    private var gamepadWorkerRunning = false
    @Volatile
    private var gamepadWorkerThread: Thread? = null

    suspend fun open(
        keyboardPath: String = "/dev/hidg0",
        mousePath: String? = null,
        gamepadPath: String? = null,
        tabletPath: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            close()
            val backend = UsbHidOutputBackend(keyboardPath, mousePath, gamepadPath, tabletPath)
            activeBackend = backend
            if (backend.mouseAvailable) {
                startMouseWorker()
            }
            if (backend.gamepadAvailable) {
                startGamepadWorker()
            }
            if (backend.tabletAvailable) {
                startTabletWorker()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun openBluetooth(
        sendKbd: (ByteArray) -> Result<Unit>,
        sendMouse: (ByteArray) -> Unit,
        sendGamepad: (ByteArray) -> Unit,
        sendTablet: (ByteArray) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            close()
            val backend = BluetoothHidOutputBackend(sendKbd, sendMouse, sendGamepad, sendTablet)
            activeBackend = backend
            startMouseWorker()
            startGamepadWorker()
            startTabletWorker()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun openUsbBridge(
        sendKbd: (ByteArray) -> Result<Unit>,
        sendMouse: (ByteArray) -> Unit,
        sendGamepad: (ByteArray) -> Unit,
        sendTablet: (ByteArray) -> Unit,
        sendTouch: (ByteArray) -> Unit = { }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            close()
            val backend = UsbBridgeOutputBackend(sendKbd, sendMouse, sendGamepad, sendTablet, sendTouch)
            activeBackend = backend
            startMouseWorker()
            startGamepadWorker()
            startTabletWorker()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        stopMouseWorker()
        stopGamepadWorker()
        stopTabletWorker()
        try {
            activeBackend?.close()
        } catch (_: Exception) { }
        activeBackend = null
    }

    private fun computeNextTickNs(urgent: Boolean, prevTickNs: Long, intervalNs: Long): Long {
        val nowNs = System.nanoTime()
        return if (urgent || prevTickNs == 0L || (nowNs - prevTickNs) > intervalNs) {
            nowNs + intervalNs
        } else {
            prevTickNs + intervalNs
        }
    }

    private fun startMouseWorker() {
        mouseWorkerRunning = true
        synchronized(mouseLock) {
            pendingDx = 0
            pendingDy = 0
            pendingWheel = 0
            pendingButtons = 0
            lastSentMouseButtons = 0
            pendingClickQueue.clear()
            hasPendingMouse = false
            mouseImmediateWake = false
            mouseWorkerIdle = false
        }

        val t = Thread({
            val reportBuf = ByteArray(4)
            var nextTickNs = 0L

            while (mouseWorkerRunning) {
                var parkForever = false
                var parkNs = 0L
                var buttons = 0
                var dx = 0
                var dy = 0
                var wheel = 0
                var clickMask: Int? = null
                var urgent = false

                synchronized(mouseLock) {
                    if (!mouseWorkerRunning) return@Thread
                    val hasWork = hasPendingMouse || pendingClickQueue.isNotEmpty()
                    if (!hasWork) {
                        mouseWorkerIdle = true
                        parkForever = true
                    } else if (mouseImmediateWake || nextTickNs == 0L) {
                        mouseWorkerIdle = false
                    } else {
                        val remainNs = nextTickNs - System.nanoTime()
                        if (remainNs <= 0L) {
                            mouseWorkerIdle = false
                        } else {
                            mouseWorkerIdle = false
                            parkNs = remainNs
                        }
                    }

                    if (!parkForever && parkNs <= 0L) {
                        clickMask = if (pendingClickQueue.isNotEmpty()) pendingClickQueue.removeFirst() else null
                        buttons = pendingButtons
                        dx = pendingDx.coerceIn(-127, 127)
                        dy = pendingDy.coerceIn(-127, 127)
                        wheel = pendingWheel.coerceIn(-127, 127)
                        urgent = mouseImmediateWake

                        lastSentMouseButtons = buttons
                        mouseImmediateWake = false
                        pendingDx -= dx
                        pendingDy -= dy
                        pendingWheel -= wheel
                        hasPendingMouse = (pendingDx != 0 || pendingDy != 0 || pendingWheel != 0)
                    }
                }

                if (parkForever) {
                    LockSupport.park()
                    continue
                }
                if (parkNs > 0L) {
                    LockSupport.parkNanos(parkNs)
                    continue
                }

                val backend = activeBackend ?: continue
                if (!backend.mouseAvailable) continue

                val mask = clickMask
                if (mask != null) {
                    // Send full press + short hold + release so clicks are never coalesced away
                    reportBuf[0] = (buttons or mask).toByte()
                    reportBuf[1] = dx.toByte()
                    reportBuf[2] = dy.toByte()
                    reportBuf[3] = wheel.toByte()
                    backend.sendMouseReport(reportBuf)
                    try {
                        Thread.sleep(12L)
                    } catch (_: InterruptedException) { }
                    reportBuf[0] = (buttons and mask.inv()).toByte()
                    reportBuf[1] = 0
                    reportBuf[2] = 0
                    reportBuf[3] = 0
                    backend.sendMouseReport(reportBuf)
                    nextTickNs = System.nanoTime() + backend.mousePollIntervalMs * 1_000_000L
                } else {
                    reportBuf[0] = buttons.toByte()
                    reportBuf[1] = dx.toByte()
                    reportBuf[2] = dy.toByte()
                    reportBuf[3] = wheel.toByte()
                    backend.sendMouseReport(reportBuf)

                    val intervalNs = backend.mousePollIntervalMs * 1_000_000L
                    nextTickNs = computeNextTickNs(urgent, nextTickNs, intervalNs)
                }
            }
        }, "PocketKeyboard-MouseWorker")
        t.isDaemon = true
        t.priority = Thread.MAX_PRIORITY
        mouseWorkerThread = t
        t.start()
    }

    private fun stopMouseWorker() {
        mouseWorkerRunning = false
        val t: Thread?
        synchronized(mouseLock) {
            mouseWorkerIdle = false
            t = mouseWorkerThread
        }
        if (t != null) {
            LockSupport.unpark(t)
            try {
                t.join(300)
            } catch (_: Exception) { }
        }
        mouseWorkerThread = null
    }

    private fun startGamepadWorker() {
        gamepadWorkerRunning = true
        synchronized(gamepadLock) {
            pendingGamepadButtons = 0
            pendingGamepadHat = HidGamepadMap.HAT_NEUTRAL
            pendingLx = HidGamepadMap.AXIS_CENTER
            pendingLy = HidGamepadMap.AXIS_CENTER
            pendingRx = HidGamepadMap.AXIS_CENTER
            pendingRy = HidGamepadMap.AXIS_CENTER
            pendingL2 = 0
            pendingR2 = 0
            lastSentGamepadButtons = 0
            lastSentGamepadHat = HidGamepadMap.HAT_NEUTRAL
            hasPendingGamepad = false
            gamepadImmediateWake = false
            gamepadWorkerIdle = false
        }

        val t = Thread({
            val reportBuf = ByteArray(9)
            var nextTickNs = 0L

            while (gamepadWorkerRunning) {
                var parkForever = false
                var parkNs = 0L
                var buttons = 0
                var hat = HidGamepadMap.HAT_NEUTRAL
                var lx = HidGamepadMap.AXIS_CENTER
                var ly = HidGamepadMap.AXIS_CENTER
                var rx = HidGamepadMap.AXIS_CENTER
                var ry = HidGamepadMap.AXIS_CENTER
                var l2 = 0
                var r2 = 0
                var urgent = false

                synchronized(gamepadLock) {
                    if (!gamepadWorkerRunning) return@Thread
                    if (!hasPendingGamepad) {
                        gamepadWorkerIdle = true
                        parkForever = true
                    } else if (gamepadImmediateWake || nextTickNs == 0L) {
                        gamepadWorkerIdle = false
                    } else {
                        val remainNs = nextTickNs - System.nanoTime()
                        if (remainNs <= 0L) {
                            gamepadWorkerIdle = false
                        } else {
                            gamepadWorkerIdle = false
                            parkNs = remainNs
                        }
                    }

                    if (!parkForever && parkNs <= 0L) {
                        buttons = pendingGamepadButtons
                        hat = pendingGamepadHat
                        lx = pendingLx
                        ly = pendingLy
                        rx = pendingRx
                        ry = pendingRy
                        l2 = pendingL2
                        r2 = pendingR2
                        urgent = gamepadImmediateWake
                        lastSentGamepadButtons = buttons
                        lastSentGamepadHat = hat
                        hasPendingGamepad = false
                        gamepadImmediateWake = false
                    }
                }

                if (parkForever) {
                    LockSupport.park()
                    continue
                }
                if (parkNs > 0L) {
                    LockSupport.parkNanos(parkNs)
                    continue
                }

                val backend = activeBackend ?: continue
                if (!backend.gamepadAvailable) continue

                reportBuf[0] = (buttons and 0xFF).toByte()
                reportBuf[1] = ((buttons ushr 8) and 0xFF).toByte()
                reportBuf[2] = (hat and 0x0F).toByte()
                reportBuf[3] = lx.coerceIn(0, 255).toByte()
                reportBuf[4] = ly.coerceIn(0, 255).toByte()
                reportBuf[5] = rx.coerceIn(0, 255).toByte()
                reportBuf[6] = ry.coerceIn(0, 255).toByte()
                reportBuf[7] = l2.coerceIn(0, 255).toByte()
                reportBuf[8] = r2.coerceIn(0, 255).toByte()
                backend.sendGamepadReport(reportBuf)

                val intervalNs = backend.gamepadPollIntervalMs * 1_000_000L
                nextTickNs = computeNextTickNs(urgent, nextTickNs, intervalNs)
            }
        }, "PocketKeyboard-GamepadWorker")
        t.isDaemon = true
        t.priority = Thread.MAX_PRIORITY
        gamepadWorkerThread = t
        t.start()
    }

    private fun stopGamepadWorker() {
        gamepadWorkerRunning = false
        val t: Thread?
        synchronized(gamepadLock) {
            gamepadWorkerIdle = false
            t = gamepadWorkerThread
        }
        if (t != null) {
            LockSupport.unpark(t)
            try {
                t.join(300)
            } catch (_: Exception) { }
        }
        gamepadWorkerThread = null
    }

    private fun startTabletWorker() {
        tabletWorkerRunning = true
        synchronized(tabletLock) {
            pendingTabletButtons = 0
            pendingTabletX = HidDescriptors.TABLET_MAX_COORD / 2
            pendingTabletY = HidDescriptors.TABLET_MAX_COORD / 2
            lastSentTabletButtons = 0
            pendingTabletClickQueue.clear()
            hasPendingTablet = false
            tabletImmediateWake = false
            tabletWorkerIdle = false
        }

        val t = Thread({
            val reportBuf = ByteArray(5)
            var nextTickNs = 0L

            while (tabletWorkerRunning) {
                var parkForever = false
                var parkNs = 0L
                var buttons = 0
                var x = HidDescriptors.TABLET_MAX_COORD / 2
                var y = HidDescriptors.TABLET_MAX_COORD / 2
                var clickItem: Triple<Int, Int, Int>? = null
                var urgent = false

                synchronized(tabletLock) {
                    if (!tabletWorkerRunning) return@Thread
                    val hasWork = hasPendingTablet || pendingTabletClickQueue.isNotEmpty()
                    if (!hasWork) {
                        tabletWorkerIdle = true
                        parkForever = true
                    } else if (tabletImmediateWake || nextTickNs == 0L) {
                        tabletWorkerIdle = false
                    } else {
                        val remainNs = nextTickNs - System.nanoTime()
                        if (remainNs <= 0L) {
                            tabletWorkerIdle = false
                        } else {
                            tabletWorkerIdle = false
                            parkNs = remainNs
                        }
                    }

                    if (!parkForever && parkNs <= 0L) {
                        clickItem = if (pendingTabletClickQueue.isNotEmpty()) pendingTabletClickQueue.removeFirst() else null
                        buttons = pendingTabletButtons
                        x = pendingTabletX.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
                        y = pendingTabletY.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
                        urgent = tabletImmediateWake

                        lastSentTabletButtons = buttons
                        tabletImmediateWake = false
                        hasPendingTablet = false
                    }
                }

                if (parkForever) {
                    LockSupport.park()
                    continue
                }
                if (parkNs > 0L) {
                    LockSupport.parkNanos(parkNs)
                    continue
                }

                val backend = activeBackend ?: continue
                if (!backend.tabletAvailable) continue

                val item = clickItem
                if (item != null) {
                    val (clickMask, clickX, clickY) = item
                    val cx = clickX.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
                    val cy = clickY.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
                    reportBuf[0] = (buttons or clickMask).toByte()
                    reportBuf[1] = (cx and 0xFF).toByte()
                    reportBuf[2] = ((cx ushr 8) and 0xFF).toByte()
                    reportBuf[3] = (cy and 0xFF).toByte()
                    reportBuf[4] = ((cy ushr 8) and 0xFF).toByte()
                    backend.sendTabletReport(reportBuf)
                    try {
                        Thread.sleep(12L)
                    } catch (_: InterruptedException) { }
                    reportBuf[0] = (buttons and clickMask.inv()).toByte()
                    backend.sendTabletReport(reportBuf)
                    nextTickNs = System.nanoTime() + backend.tabletPollIntervalMs * 1_000_000L
                } else {
                    reportBuf[0] = buttons.toByte()
                    reportBuf[1] = (x and 0xFF).toByte()
                    reportBuf[2] = ((x ushr 8) and 0xFF).toByte()
                    reportBuf[3] = (y and 0xFF).toByte()
                    reportBuf[4] = ((y ushr 8) and 0xFF).toByte()
                    backend.sendTabletReport(reportBuf)

                    val intervalNs = backend.tabletPollIntervalMs * 1_000_000L
                    nextTickNs = computeNextTickNs(urgent, nextTickNs, intervalNs)
                }
            }
        }, "PocketKeyboard-TabletWorker")
        t.isDaemon = true
        t.priority = Thread.MAX_PRIORITY
        tabletWorkerThread = t
        t.start()
    }

    private fun stopTabletWorker() {
        tabletWorkerRunning = false
        val t: Thread?
        synchronized(tabletLock) {
            tabletWorkerIdle = false
            t = tabletWorkerThread
        }
        if (t != null) {
            LockSupport.unpark(t)
            try {
                t.join(300)
            } catch (_: Exception) { }
        }
        tabletWorkerThread = null
    }

    // ── Keyboard reports ──

    /**
     * Dispatches an 8-byte 6-KRO keyboard state strictly in FIFO order on a dedicated worker thread.
     */
    fun sendKeyboardStateAsync(modifiers: Int, keyCodes: IntArray) {
        val backend = activeBackend ?: return
        val report = ByteArray(8)
        report[0] = modifiers.toByte()
        val count = minOf(keyCodes.size, 6)
        for (i in 0 until count) {
            report[2 + i] = keyCodes[i].toByte()
        }
        kbdExecutor.execute {
            if (activeBackend === backend) {
                backend.sendKeyboardReport(report)
            }
        }
    }

    suspend fun sendKeyDown(modifiers: Int, keyCode: Int): Result<Unit> {
        val report = ByteArray(8)
        report[0] = modifiers.toByte()
        report[2] = keyCode.toByte()
        return sendReport(report)
    }

    suspend fun sendKeyUp(modifiers: Int = 0): Result<Unit> {
        val report = ByteArray(8)
        report[0] = modifiers.toByte()
        return sendReport(report)
    }

    suspend fun sendTap(modifiers: Int, keyCode: Int): Result<Unit> {
        val down = sendKeyDown(modifiers, keyCode)
        if (down.isFailure) return down
        delay(10)
        return sendKeyUp(0)
    }

    suspend fun sendModifierOnly(modifiers: Int): Result<Unit> {
        val report = ByteArray(8)
        report[0] = modifiers.toByte()
        return sendReport(report)
    }

    suspend fun sendReport(report: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        val backend = activeBackend ?: return@withContext Result.failure(
            Exception("HID session not open. Connect or arm HID first.")
        )
        backend.sendKeyboardReport(report)
    }

    // ── Mouse / Trackpad reports (coalesced, deadline-paced) ──

    fun sendMouseReportAsync(buttons: Int, dx: Int, dy: Int, wheel: Int = 0) {
        if (activeBackend?.mouseAvailable != true || !mouseWorkerRunning) return
        var threadToWake: Thread? = null
        synchronized(mouseLock) {
            if (buttons != lastSentMouseButtons) {
                mouseImmediateWake = true
            }
            pendingButtons = buttons
            pendingDx += dx
            pendingDy += dy
            pendingWheel += wheel
            hasPendingMouse = true
            if (mouseImmediateWake || mouseWorkerIdle) {
                mouseWorkerIdle = false
                threadToWake = mouseWorkerThread
            }
        }
        if (threadToWake != null) {
            LockSupport.unpark(threadToWake)
        }
    }

    fun sendMouseClickAsync(buttonMask: Int, baseButtons: Int = 0) {
        if (activeBackend?.mouseAvailable != true || !mouseWorkerRunning) return
        val threadToWake: Thread?
        synchronized(mouseLock) {
            pendingButtons = baseButtons
            pendingClickQueue.addLast(buttonMask)
            mouseImmediateWake = true
            mouseWorkerIdle = false
            threadToWake = mouseWorkerThread
        }
        if (threadToWake != null) {
            LockSupport.unpark(threadToWake)
        }
    }

    // ── Multi-touch injection (USB Bridge only) ──

    // Held-contact bookkeeping: while a finger stays down the phone repeats its last position every
    // ~50 ms (the PC lifts a contact that goes silent for 300 ms, which also recovers from a lost
    // "up" packet), and "up" / "cancel" are sent twice because UDP gives no delivery guarantee.
    private val touchLock = Any()
    private val touchActive = BooleanArray(10)
    private val touchX = IntArray(10)
    private val touchY = IntArray(10)
    private val touchSentNs = LongArray(10)
    private var touchKeepalive: java.util.concurrent.ScheduledExecutorService? = null

    private fun ensureTouchKeepalive() {
        if (touchKeepalive != null) return
        synchronized(touchLock) {
            if (touchKeepalive != null) return
            val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
                Thread(r, "PocketKeyboard-TouchKeepalive").apply { isDaemon = true }
            }
            scheduler.scheduleWithFixedDelay(
                { touchKeepaliveTick() },
                50L, 50L, java.util.concurrent.TimeUnit.MILLISECONDS
            )
            touchKeepalive = scheduler
        }
    }

    private fun touchKeepaliveTick() {
        val backend = activeBackend ?: return
        if (!backend.touchAvailable) return
        val now = System.nanoTime()
        synchronized(touchLock) {
            for (i in touchActive.indices) {
                if (touchActive[i] && now - touchSentNs[i] >= 40_000_000L) {
                    touchSentNs[i] = now
                    enqueueTouch(backend, i, 2, touchX[i], touchY[i], countGap = false)
                }
            }
        }
    }

    /** state: 0 = up, 1 = down, 2 = move, 3 = cancel. x/y: normalized 0..32767 over the PC's primary display. */
    fun sendTouchAsync(id: Int, state: Int, x: Int, y: Int) {
        val backend = activeBackend
        if (backend?.touchAvailable != true) return
        val cx = x.coerceIn(0, 32767)
        val cy = y.coerceIn(0, 32767)
        if (state == 1 || state == 2) ensureTouchKeepalive()
        synchronized(touchLock) {
            if (id in touchActive.indices) {
                if (state == 0 || state == 3) {
                    touchActive[id] = false
                } else {
                    touchActive[id] = true
                    touchX[id] = cx
                    touchY[id] = cy
                    touchSentNs[id] = System.nanoTime()
                }
            }
            enqueueTouch(backend, id, state, cx, cy, countGap = true)
            if (state == 0 || state == 3) {
                enqueueTouch(backend, id, state, cx, cy, countGap = false)
            }
        }
    }

    private fun enqueueTouch(backend: HidOutputBackend, id: Int, state: Int, cx: Int, cy: Int, countGap: Boolean) {
        val report = byteArrayOf(
            id.toByte(),
            state.toByte(),
            (cx and 0xFF).toByte(),
            ((cx shr 8) and 0xFF).toByte(),
            (cy and 0xFF).toByte(),
            ((cy shr 8) and 0xFF).toByte(),
            (touchSeq.getAndIncrement() and 0xFF).toByte(),
            touchMonitor.coerceIn(0, 7).toByte()
        )

        if (countGap) {
            val nowNs = System.nanoTime()
            val lastNs = touchLastEnqueueNs
            if (state == 2 && lastNs != 0L) {
                val gap = nowNs - lastNs
                if (gap > touchMaxInputGapNs) touchMaxInputGapNs = gap
            }
            touchLastEnqueueNs = if (state == 2 || state == 1) nowNs else 0L
        }
        val queued = touchPending.incrementAndGet()
        if (queued > touchMaxQueue) touchMaxQueue = queued

        touchExecutor.execute {
            val startNs = System.nanoTime()
            try {
                backend.sendTouchReport(report)
            } catch (_: Exception) { }
            val tookNs = System.nanoTime() - startNs
            if (tookNs > touchMaxSendNs) touchMaxSendNs = tookNs
            touchPending.decrementAndGet()
        }
    }

    // ── Graphics Tablet / Absolute Pointer reports (coalesced, deadline-paced) ──

    fun sendTabletReportAsync(buttons: Int, x: Int, y: Int) {
        if (activeBackend?.tabletAvailable != true || !tabletWorkerRunning) return
        var threadToWake: Thread? = null
        synchronized(tabletLock) {
            if (buttons != lastSentTabletButtons) {
                tabletImmediateWake = true
            }
            pendingTabletButtons = buttons
            pendingTabletX = x.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
            pendingTabletY = y.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
            hasPendingTablet = true
            if (tabletImmediateWake || tabletWorkerIdle) {
                tabletWorkerIdle = false
                threadToWake = tabletWorkerThread
            }
        }
        if (threadToWake != null) {
            LockSupport.unpark(threadToWake)
        }
    }

    fun sendTabletClickAsync(buttonMask: Int, x: Int, y: Int, baseButtons: Int = 0) {
        if (activeBackend?.tabletAvailable != true || !tabletWorkerRunning) return
        val threadToWake: Thread?
        synchronized(tabletLock) {
            pendingTabletButtons = baseButtons
            pendingTabletX = x.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
            pendingTabletY = y.coerceIn(0, HidDescriptors.TABLET_MAX_COORD)
            pendingTabletClickQueue.addLast(Triple(buttonMask, pendingTabletX, pendingTabletY))
            tabletImmediateWake = true
            tabletWorkerIdle = false
            threadToWake = tabletWorkerThread
        }
        if (threadToWake != null) {
            LockSupport.unpark(threadToWake)
        }
    }

    // ── Gamepad reports (coalesced, deadline-paced) ──

    fun sendGamepadStateAsync(
        buttonsMask: Int,
        hat: Int,
        lx: Int,
        ly: Int,
        rx: Int,
        ry: Int,
        l2: Int,
        r2: Int
    ) {
        if (activeBackend?.gamepadAvailable != true || !gamepadWorkerRunning) return
        var threadToWake: Thread? = null
        synchronized(gamepadLock) {
            if (buttonsMask != lastSentGamepadButtons || hat != lastSentGamepadHat) {
                gamepadImmediateWake = true
            }
            pendingGamepadButtons = buttonsMask
            pendingGamepadHat = hat
            pendingLx = lx.coerceIn(0, 255)
            pendingLy = ly.coerceIn(0, 255)
            pendingRx = rx.coerceIn(0, 255)
            pendingRy = ry.coerceIn(0, 255)
            pendingL2 = l2.coerceIn(0, 255)
            pendingR2 = r2.coerceIn(0, 255)
            hasPendingGamepad = true
            if (gamepadImmediateWake || gamepadWorkerIdle) {
                gamepadWorkerIdle = false
                threadToWake = gamepadWorkerThread
            }
        }
        if (threadToWake != null) {
            LockSupport.unpark(threadToWake)
        }
    }

    fun resetGamepadAsync() {
        sendGamepadStateAsync(
            buttonsMask = 0,
            hat = HidGamepadMap.HAT_NEUTRAL,
            lx = HidGamepadMap.AXIS_CENTER,
            ly = HidGamepadMap.AXIS_CENTER,
            rx = HidGamepadMap.AXIS_CENTER,
            ry = HidGamepadMap.AXIS_CENTER,
            l2 = 0,
            r2 = 0
        )
    }
}
