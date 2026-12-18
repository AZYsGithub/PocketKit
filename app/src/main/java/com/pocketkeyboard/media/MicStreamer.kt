package com.pocketkeyboard.media

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.math.abs

/**
 * Streams the phone microphone to the PC bridge as raw 16-bit mono PCM.
 *
 * The phone is the TCP server (port [PORT]); the bridge connects, reads a 10-byte header
 * (`"PKAU"`, sample rate as little-endian Int, channel count, one reserved byte) and then plays
 * the audio into a virtual audio cable on the PC, which Windows apps see as a microphone.
 */
class MicStreamer(private val onStatus: (String) -> Unit) {
    companion object {
        const val PORT = 27191
        const val SAMPLE_RATE = 48_000
        private const val CHUNK_BYTES = SAMPLE_RATE / 100 * 2 // 10 ms of 16-bit mono
    }

    /** Peak level (0..1) of the most recent audio, for a level meter. */
    @Volatile var level = 0f
        private set

    @Volatile private var running = false
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var clientSocket: Socket? = null
    private var worker: Thread? = null

    /**
     * @param voiceProcessing true uses the "voice communication" source, which turns on the
     * phone's noise suppression / gain control; false records the plain microphone signal.
     */
    fun start(voiceProcessing: Boolean) {
        stop()
        running = true
        worker = Thread({ runServer(voiceProcessing) }, "PocketKeyboard-Mic").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        level = 0f
        try { clientSocket?.close() } catch (_: Exception) { }
        try { serverSocket?.close() } catch (_: Exception) { }
        worker?.let {
            try { it.join(400) } catch (_: InterruptedException) { }
        }
        worker = null
    }

    private fun runServer(voiceProcessing: Boolean) {
        var server: ServerSocket? = null
        try {
            server = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(PORT))
                soTimeout = 500
            }
            serverSocket = server
            onStatus("Waiting for the PC to connect...")
            while (running) {
                val client = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                }
                clientSocket = client
                onStatus("Streaming the microphone")
                try {
                    stream(client, voiceProcessing)
                } catch (e: Exception) {
                    if (running) onStatus("Microphone stopped: ${e.message ?: e.javaClass.simpleName}")
                } finally {
                    try { client.close() } catch (_: Exception) { }
                    clientSocket = null
                    level = 0f
                }
                if (running) onStatus("Waiting for the PC to connect...")
            }
        } catch (e: IOException) {
            if (running) onStatus("Microphone port error: ${e.message}")
        } finally {
            try { server?.close() } catch (_: Exception) { }
            serverSocket = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun stream(client: Socket, voiceProcessing: Boolean) {
        client.tcpNoDelay = true
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val source = if (voiceProcessing) {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        } else {
            MediaRecorder.AudioSource.MIC
        }
        val record = AudioRecord(
            source,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, CHUNK_BYTES * 4)
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IOException("microphone unavailable (permission?)")
        }

        try {
            val out = client.getOutputStream()
            val header = ByteArray(10)
            header[0] = 'P'.code.toByte()
            header[1] = 'K'.code.toByte()
            header[2] = 'A'.code.toByte()
            header[3] = 'U'.code.toByte()
            header[4] = (SAMPLE_RATE and 0xFF).toByte()
            header[5] = ((SAMPLE_RATE shr 8) and 0xFF).toByte()
            header[6] = ((SAMPLE_RATE shr 16) and 0xFF).toByte()
            header[7] = ((SAMPLE_RATE shr 24) and 0xFF).toByte()
            header[8] = 1 // mono
            out.write(header)
            out.flush()

            record.startRecording()
            val buffer = ByteArray(CHUNK_BYTES)
            while (running) {
                val n = record.read(buffer, 0, buffer.size)
                if (n <= 0) break
                var peak = 0
                var i = 0
                while (i + 1 < n) {
                    val sample = (buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 0xFF)
                    val a = abs(sample.toShort().toInt())
                    if (a > peak) peak = a
                    i += 2
                }
                val measured = peak / 32768f
                level = if (measured > level) measured else level * 0.85f + measured * 0.15f
                out.write(buffer, 0, n)
            }
        } finally {
            try { record.stop() } catch (_: Exception) { }
            record.release()
        }
    }
}
