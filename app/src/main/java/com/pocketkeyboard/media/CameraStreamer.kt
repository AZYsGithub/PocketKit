package com.pocketkeyboard.media

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Surface
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * Streams a phone camera to the PC bridge as raw H.264 (Annex-B). The phone is the TCP server
 * (port [PORT]); the bridge opens ffplay, which connects and shows the picture.
 *
 * Camera2 renders straight into the hardware encoder's input surface, so frames never touch the
 * CPU. The encoder repeats the SPS/PPS headers on every key frame (once per second) so a viewer
 * that connects late can start decoding within a second.
 */
class CameraStreamer(
    context: Context,
    private val onStatus: (String) -> Unit
) {
    companion object {
        const val PORT = 27192
    }

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    @Volatile private var running = false
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var clientSocket: Socket? = null
    @Volatile private var configBytes: ByteArray? = null
    private val clientLock = Any()

    private var serverThread: Thread? = null
    private var encoderThread: Thread? = null
    private var cameraThread: HandlerThread? = null
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var encoder: MediaCodec? = null
    private var inputSurface: Surface? = null

    /** Starts listening and capturing. Needs the CAMERA permission to be granted already. */
    @SuppressLint("MissingPermission")
    fun start(useBackCamera: Boolean, width: Int, height: Int, fps: Int, mbps: Int) {
        stop()
        running = true
        startServer()

        val thread = HandlerThread("PocketKeyboard-Camera").also { it.start() }
        cameraThread = thread
        val handler = Handler(thread.looper)

        try {
            val id = pickCameraId(useBackCamera)
            if (id == null) {
                onStatus("No ${if (useBackCamera) "back" else "front"} camera found")
                return
            }
            val size = pickSize(id, width, height)

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, size.width, size.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, mbps * 1_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                setInteger("prepend-header-to-sync-frames", 1)
                if (Build.VERSION.SDK_INT >= 23) setInteger(MediaFormat.KEY_PRIORITY, 0)
                if (Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = enc.createInputSurface()
            enc.start()
            encoder = enc
            inputSurface = surface
            startEncoderOutput(enc)

            cameraManager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    camera = device
                    if (!running) {
                        device.close()
                        return
                    }
                    createSession(device, surface, fps, handler)
                }

                override fun onDisconnected(device: CameraDevice) {
                    device.close()
                    if (running) onStatus("Camera disconnected")
                }

                override fun onError(device: CameraDevice, error: Int) {
                    device.close()
                    if (running) onStatus("Camera error $error")
                }
            }, handler)
            onStatus("Waiting for the PC to connect...")
        } catch (e: Exception) {
            onStatus("Camera failed: ${e.message ?: e.javaClass.simpleName}")
            stopInternal()
        }
    }

    fun stop() {
        running = false
        stopInternal()
    }

    private fun stopInternal() {
        try { clientSocket?.close() } catch (_: Exception) { }
        try { serverSocket?.close() } catch (_: Exception) { }
        try { session?.close() } catch (_: Exception) { }
        session = null
        try { camera?.close() } catch (_: Exception) { }
        camera = null
        encoderThread?.let { try { it.join(400) } catch (_: InterruptedException) { } }
        encoderThread = null
        try { encoder?.stop() } catch (_: Exception) { }
        try { encoder?.release() } catch (_: Exception) { }
        encoder = null
        try { inputSurface?.release() } catch (_: Exception) { }
        inputSurface = null
        cameraThread?.quitSafely()
        cameraThread = null
        serverThread?.let { try { it.join(400) } catch (_: InterruptedException) { } }
        serverThread = null
        configBytes = null
        clientSocket = null
        serverSocket = null
    }

    private fun pickCameraId(useBack: Boolean): String? {
        val wanted = if (useBack) CameraCharacteristics.LENS_FACING_BACK else CameraCharacteristics.LENS_FACING_FRONT
        return try {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == wanted
            }
        } catch (_: CameraAccessException) {
            null
        }
    }

    private fun pickSize(id: String, width: Int, height: Int): Size {
        val map = cameraManager.getCameraCharacteristics(id)
            .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(MediaCodec::class.java)
        if (sizes == null || sizes.isEmpty()) return Size(width, height)
        return sizes.minByOrNull { Math.abs(it.width - width) + Math.abs(it.height - height) } ?: Size(width, height)
    }

    private fun pickFpsRange(id: String, fps: Int): Range<Int>? {
        val ranges = cameraManager.getCameraCharacteristics(id)
            .get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: return null
        return ranges.filter { it.upper == fps }.maxByOrNull { it.lower }
            ?: ranges.filter { it.upper >= fps }.minByOrNull { it.upper - fps }
    }

    private fun createSession(device: CameraDevice, surface: Surface, fps: Int, handler: Handler) {
        try {
            @Suppress("DEPRECATION")
            device.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(s: CameraCaptureSession) {
                        if (!running) {
                            s.close()
                            return
                        }
                        session = s
                        try {
                            val request = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                            request.addTarget(surface)
                            pickFpsRange(device.id, fps)?.let {
                                request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it)
                            }
                            s.setRepeatingRequest(request.build(), null, handler)
                        } catch (e: Exception) {
                            onStatus("Camera failed: ${e.message ?: e.javaClass.simpleName}")
                        }
                    }

                    override fun onConfigureFailed(s: CameraCaptureSession) {
                        if (running) onStatus("Camera session could not be configured")
                    }
                },
                handler
            )
        } catch (e: Exception) {
            onStatus("Camera failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    // ── Network ──

    private fun startServer() {
        serverThread = Thread({
            var server: ServerSocket? = null
            try {
                server = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(PORT))
                    soTimeout = 500
                }
                serverSocket = server
                while (running) {
                    val client = try {
                        server.accept()
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    client.tcpNoDelay = true
                    synchronized(clientLock) {
                        try { clientSocket?.close() } catch (_: Exception) { }
                        // A late viewer needs the stream headers before the next key frame.
                        configBytes?.let {
                            try {
                                client.getOutputStream().write(it)
                            } catch (_: IOException) { }
                        }
                        clientSocket = client
                    }
                    onStatus("Streaming the camera")
                }
            } catch (e: IOException) {
                if (running) onStatus("Camera port error: ${e.message}")
            } finally {
                try { server?.close() } catch (_: Exception) { }
            }
        }, "PocketKeyboard-CameraServer").apply {
            isDaemon = true
            start()
        }
    }

    private fun startEncoderOutput(enc: MediaCodec) {
        encoderThread = Thread({
            val info = MediaCodec.BufferInfo()
            try {
                while (running) {
                    val index = enc.dequeueOutputBuffer(info, 10_000)
                    if (index < 0) continue
                    val buffer = enc.getOutputBuffer(index)
                    if (buffer != null && info.size > 0) {
                        val bytes = ByteArray(info.size)
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        buffer.get(bytes)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                            configBytes = bytes
                        }
                        synchronized(clientLock) {
                            val client = clientSocket
                            if (client != null) {
                                try {
                                    client.getOutputStream().write(bytes)
                                } catch (_: IOException) {
                                    try { client.close() } catch (_: Exception) { }
                                    clientSocket = null
                                }
                            }
                        }
                    }
                    enc.releaseOutputBuffer(index, false)
                }
            } catch (_: IllegalStateException) {
                // encoder was stopped underneath us
            }
        }, "PocketKeyboard-CameraEncoder").apply {
            isDaemon = true
            start()
        }
    }
}
