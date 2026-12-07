package com.pocketkeyboard.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.view.Surface
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * Receives the PC screen as a raw H.264 (Annex-B) stream and renders it on [surface] with the
 * hardware decoder.
 *
 * The phone is the TCP server (the bridge starts ffmpeg, which connects to this port). The stream
 * is cut into access units (one picture each) by looking for the next picture's first NAL unit,
 * so a frame is handed to the decoder when the following frame starts arriving.
 */
class VideoReceiver(
    private val onVideoSize: (width: Int, height: Int) -> Unit,
    private val onStatus: (String) -> Unit
) {
    companion object {
        const val PORT = 27190
        private const val READ_BUFFER = 256 * 1024
        private const val MAX_AU = 4 * 1024 * 1024
    }

    @Volatile private var running = false
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var clientSocket: Socket? = null
    private var worker: Thread? = null

    fun start(surface: Surface) {
        stop()
        running = true
        worker = Thread({ runServer(surface) }, "PocketKeyboard-Video").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        try { clientSocket?.close() } catch (_: Exception) { }
        try { serverSocket?.close() } catch (_: Exception) { }
        worker?.let {
            try { it.join(400) } catch (_: InterruptedException) { }
        }
        worker = null
    }

    private fun runServer(surface: Surface) {
        var server: ServerSocket? = null
        try {
            server = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(PORT))
                soTimeout = 500
            }
            serverSocket = server
            onStatus("Waiting for the PC to start streaming...")
            while (running) {
                val client = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                }
                clientSocket = client
                onStatus("Streaming")
                try {
                    stream(client, surface)
                } catch (e: Exception) {
                    if (running) onStatus("Video stopped: ${e.message ?: e.javaClass.simpleName}")
                } finally {
                    try { client.close() } catch (_: Exception) { }
                    clientSocket = null
                }
                if (running) onStatus("Waiting for the PC to start streaming...")
            }
        } catch (e: IOException) {
            if (running) onStatus("Video port error: ${e.message}")
        } finally {
            try { server?.close() } catch (_: Exception) { }
            serverSocket = null
        }
    }

    // ── Decoding ──

    @Volatile private var decoding = false

    private fun stream(client: Socket, surface: Surface) {
        client.tcpNoDelay = true
        try { client.receiveBufferSize = 1 shl 20 } catch (_: Exception) { }
        val input = client.getInputStream()

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 1920, 1080)
        if (Build.VERSION.SDK_INT >= 30) {
            format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        }
        if (Build.VERSION.SDK_INT >= 23) {
            format.setInteger(MediaFormat.KEY_PRIORITY, 0)
            format.setInteger(MediaFormat.KEY_OPERATING_RATE, 120)
        }
        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, surface, null, 0)
        codec.start()
        decoding = true

        val drain = Thread({ drainOutput(codec) }, "PocketKeyboard-VideoOut").apply {
            isDaemon = true
            start()
        }

        try {
            val readBuf = ByteArray(READ_BUFFER)
            var data = ByteArray(1 shl 20)
            var len = 0
            val au = AccessUnit()
            var ptsUs = 0L

            while (running) {
                val n = input.read(readBuf)
                if (n < 0) break
                if (len + n > data.size) {
                    if (len + n > MAX_AU * 2) {
                        len = 0 // runaway garbage: resynchronise on the next start code
                    } else {
                        data = data.copyOf(maxOf(data.size * 2, len + n))
                    }
                }
                System.arraycopy(readBuf, 0, data, len, n)
                len += n

                var pos = 0
                while (true) {
                    val s = findStartCode(data, pos, len)
                    if (s < 0) break
                    val next = findStartCode(data, s + 3, len)
                    if (next < 0) break // this NAL unit is not complete yet
                    val nalType = data[s + 3].toInt() and 0x1F
                    val firstSlice = (nalType == 1 || nalType == 5) &&
                        s + 4 < len && (data[s + 4].toInt() and 0x80) != 0
                    val isSlice = nalType == 1 || nalType == 5
                    if (au.hasSlice && (!isSlice || firstSlice)) {
                        queueAccessUnit(codec, au, ptsUs)
                        ptsUs += 16_666L
                        au.reset()
                    }
                    au.append(data, s, next - s)
                    if (isSlice) au.hasSlice = true
                    if (nalType == 5) au.isKey = true
                    pos = next
                }
                if (pos > 0) {
                    System.arraycopy(data, pos, data, 0, len - pos)
                    len -= pos
                }
            }
        } finally {
            decoding = false
            try { drain.join(300) } catch (_: InterruptedException) { }
            try { codec.stop() } catch (_: Exception) { }
            try { codec.release() } catch (_: Exception) { }
        }
    }

    private fun queueAccessUnit(codec: MediaCodec, au: AccessUnit, ptsUs: Long) {
        if (au.size <= 0 || au.size > MAX_AU) return
        val index = codec.dequeueInputBuffer(50_000)
        if (index < 0) return // decoder is behind: drop this picture rather than add latency
        val buffer = codec.getInputBuffer(index) ?: return
        if (au.size > buffer.capacity()) {
            codec.queueInputBuffer(index, 0, 0, ptsUs, 0)
            return
        }
        buffer.clear()
        buffer.put(au.bytes, 0, au.size)
        val flags = if (au.isKey) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
        codec.queueInputBuffer(index, 0, au.size, ptsUs, flags)
    }

    private fun drainOutput(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        try {
            while (decoding) {
                val index = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    index >= 0 -> codec.releaseOutputBuffer(index, true)
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        var w = f.getInteger(MediaFormat.KEY_WIDTH)
                        var h = f.getInteger(MediaFormat.KEY_HEIGHT)
                        if (f.containsKey("crop-right") && f.containsKey("crop-left")) {
                            w = f.getInteger("crop-right") - f.getInteger("crop-left") + 1
                        }
                        if (f.containsKey("crop-bottom") && f.containsKey("crop-top")) {
                            h = f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1
                        }
                        onVideoSize(w, h)
                    }
                }
            }
        } catch (_: IllegalStateException) {
            // codec was stopped underneath us
        }
    }

    /** Index of the next `00 00 01` at or after [from], or -1. */
    private fun findStartCode(d: ByteArray, from: Int, end: Int): Int {
        var i = from
        while (i + 2 < end) {
            if (d[i + 2].toInt() > 1) {
                i += 3
            } else if (d[i].toInt() == 0 && d[i + 1].toInt() == 0 && d[i + 2].toInt() == 1) {
                return i
            } else {
                i++
            }
        }
        return -1
    }

    private class AccessUnit {
        var bytes = ByteArray(256 * 1024)
        var size = 0
        var hasSlice = false
        var isKey = false

        fun append(src: ByteArray, offset: Int, length: Int) {
            if (size + length > bytes.size) {
                bytes = bytes.copyOf(maxOf(bytes.size * 2, size + length))
            }
            System.arraycopy(src, offset, bytes, size, length)
            size += length
        }

        fun reset() {
            size = 0
            hasSlice = false
            isKey = false
        }
    }
}
