package com.example.remote

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class DecodedAudioFrame(
    val sampleRateHz: Int,
    val channelCount: Int,
    val pcmEncoding: Int,
    val flags: Int,
    val sequence: Int,
    val pcmBytes: ByteArray
)

/**
 * Binary packet codec for streaming low-latency TV PCM audio over the authenticated LAN WebSocket.
 * Format (16-byte header + PCM-16LE samples):
 * - 0..3   : Magic 'B','Y','A','1'
 * - 4..7   : sampleRateHz (big-endian Int)
 * - 8      : channelCount (1 or 2)
 * - 9      : pcmEncoding (2 = ENCODING_PCM_16BIT)
 * - 10..11 : flags (bit 0 = TV speakers muted)
 * - 12..15 : sequence (big-endian Int)
 * - 16..N  : PCM 16-bit little-endian payload
 */
object TvAudioFrameCodec {
    private const val MAGIC_0: Byte = 0x42 // 'B'
    private const val MAGIC_1: Byte = 0x59 // 'Y'
    private const val MAGIC_2: Byte = 0x41 // 'A'
    private const val MAGIC_3: Byte = 0x31 // '1'
    const val HEADER_SIZE = 16
    const val MAX_PCM_CHUNK_BYTES = 8192
    const val FLAG_TV_MUTED = 0x01

    fun encodePcm16Chunk(
        pcmBytes: ByteArray,
        offset: Int,
        length: Int,
        sampleRateHz: Int,
        channelCount: Int,
        sequence: Int,
        flags: Int = 0
    ): ByteArray {
        val out = ByteArray(HEADER_SIZE + length)
        out[0] = MAGIC_0
        out[1] = MAGIC_1
        out[2] = MAGIC_2
        out[3] = MAGIC_3

        out[4] = ((sampleRateHz ushr 24) and 0xFF).toByte()
        out[5] = ((sampleRateHz ushr 16) and 0xFF).toByte()
        out[6] = ((sampleRateHz ushr 8) and 0xFF).toByte()
        out[7] = (sampleRateHz and 0xFF).toByte()

        out[8] = channelCount.coerceIn(1, 2).toByte()
        out[9] = AudioFormat.ENCODING_PCM_16BIT.toByte()

        out[10] = ((flags ushr 8) and 0xFF).toByte()
        out[11] = (flags and 0xFF).toByte()

        out[12] = ((sequence ushr 24) and 0xFF).toByte()
        out[13] = ((sequence ushr 16) and 0xFF).toByte()
        out[14] = ((sequence ushr 8) and 0xFF).toByte()
        out[15] = (sequence and 0xFF).toByte()

        System.arraycopy(pcmBytes, offset, out, HEADER_SIZE, length)
        return out
    }

    fun decode(frameBytes: ByteArray): DecodedAudioFrame? {
        if (frameBytes.size <= HEADER_SIZE) return null
        if (frameBytes[0] != MAGIC_0 ||
            frameBytes[1] != MAGIC_1 ||
            frameBytes[2] != MAGIC_2 ||
            frameBytes[3] != MAGIC_3
        ) {
            return null
        }

        val sampleRateHz = ((frameBytes[4].toInt() and 0xFF) shl 24) or
            ((frameBytes[5].toInt() and 0xFF) shl 16) or
            ((frameBytes[6].toInt() and 0xFF) shl 8) or
            (frameBytes[7].toInt() and 0xFF)
        val channelCount = (frameBytes[8].toInt() and 0xFF).coerceIn(1, 2)
        val pcmEncoding = frameBytes[9].toInt() and 0xFF
        val flags = ((frameBytes[10].toInt() and 0xFF) shl 8) or (frameBytes[11].toInt() and 0xFF)
        val sequence = ((frameBytes[12].toInt() and 0xFF) shl 24) or
            ((frameBytes[13].toInt() and 0xFF) shl 16) or
            ((frameBytes[14].toInt() and 0xFF) shl 8) or
            (frameBytes[15].toInt() and 0xFF)

        if (sampleRateHz !in 8000..192000) return null
        val pcmLen = frameBytes.size - HEADER_SIZE
        val pcm = ByteArray(pcmLen)
        System.arraycopy(frameBytes, HEADER_SIZE, pcm, 0, pcmLen)
        return DecodedAudioFrame(
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
            pcmEncoding = pcmEncoding,
            flags = flags,
            sequence = sequence,
            pcmBytes = pcm
        )
    }
}

/**
 * Captures PCM audio directly inside ExoPlayer's Media3 rendering pipeline without
 * requiring MediaProjection popups or microphone capture, and queues compact frames to
 * the background LAN WebSocket sender thread with drop-oldest backpressure so video never stalls.
 */
@OptIn(UnstableApi::class)
class TvAudioStreamCaptureSink(
    private val isStreamingEnabled: () -> Boolean,
    private val isTvMutedProvider: () -> Boolean,
    private val onEncodedFrame: (ByteArray) -> Unit
) : TeeAudioProcessor.AudioBufferSink {

    @Volatile
    private var sampleRateHz: Int = 48_000

    @Volatile
    private var sourceChannelCount: Int = 2

    @Volatile
    private var sourceEncoding: Int = C.ENCODING_PCM_16BIT

    private val sequence = AtomicInteger(0)
    private val queue = ArrayBlockingQueue<ByteArray>(MAX_QUEUED_FRAMES)
    private val senderStarted = AtomicBoolean(false)

    @Volatile
    private var senderThread: Thread? = null

    fun ensureSenderRunning() {
        if (senderStarted.compareAndSet(false, true)) {
            senderThread = Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                while (senderStarted.get()) {
                    val frame = try {
                        queue.take()
                    } catch (_: InterruptedException) {
                        break
                    }
                    if (!isStreamingEnabled()) {
                        queue.clear()
                        continue
                    }
                    runCatching { onEncodedFrame(frame) }
                }
            }, "BeyondTvAudioSender").apply {
                isDaemon = true
                start()
            }
        }
    }

    fun clearPendingFrames() {
        queue.clear()
    }

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        if (sampleRateHz > 0) this.sampleRateHz = sampleRateHz
        if (channelCount > 0) this.sourceChannelCount = channelCount
        if (encoding != C.ENCODING_INVALID) this.sourceEncoding = encoding
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!isStreamingEnabled()) return
        val remaining = buffer.remaining()
        if (remaining <= 0) return

        ensureSenderRunning()

        val dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val srcRate = sampleRateHz.takeIf { it > 0 } ?: 48_000
        val srcChannels = sourceChannelCount.coerceAtLeast(1)
        val outChannels = if (srcChannels == 1) 1 else 2

        val pcm16 = convertToPcm16StereoOrMono(dup, remaining, srcChannels, sourceEncoding)
        if (pcm16.isEmpty()) return

        val flags = if (isTvMutedProvider()) TvAudioFrameCodec.FLAG_TV_MUTED else 0
        var offset = 0
        val frameAlign = (outChannels * 2).coerceAtLeast(2)
        val chunkMax = (TvAudioFrameCodec.MAX_PCM_CHUNK_BYTES / frameAlign) * frameAlign

        while (offset < pcm16.size) {
            val len = minOf(chunkMax, pcm16.size - offset)
            val packet = TvAudioFrameCodec.encodePcm16Chunk(
                pcmBytes = pcm16,
                offset = offset,
                length = len,
                sampleRateHz = srcRate,
                channelCount = outChannels,
                sequence = sequence.incrementAndGet(),
                flags = flags
            )
            while (!queue.offer(packet)) {
                queue.poll()
            }
            offset += len
        }
    }

    private fun convertToPcm16StereoOrMono(
        src: ByteBuffer,
        remaining: Int,
        srcChannels: Int,
        encoding: Int
    ): ByteArray {
        return when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                if (srcChannels <= 2) {
                    ByteArray(remaining).also { src.get(it) }
                } else {
                    // Downmix multi-channel (e.g. 5.1) by keeping front L/R channels
                    val frameBytes = srcChannels * 2
                    val frames = remaining / frameBytes
                    val out = ByteArray(frames * 4)
                    val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
                    val skipBytes = (srcChannels - 2) * 2
                    for (i in 0 until frames) {
                        outBuf.putShort(src.short)
                        outBuf.putShort(src.short)
                        src.position(src.position() + skipBytes)
                    }
                    out
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val frameBytes = srcChannels * 4
                val frames = remaining / frameBytes
                val outChannels = if (srcChannels == 1) 1 else 2
                val out = ByteArray(frames * outChannels * 2)
                val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
                val skipBytes = if (srcChannels > 2) (srcChannels - 2) * 4 else 0
                for (i in 0 until frames) {
                    for (c in 0 until outChannels) {
                        val s = (src.float * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                        outBuf.putShort(s)
                    }
                    if (skipBytes > 0) src.position(src.position() + skipBytes)
                }
                out
            }
            else -> ByteArray(0)
        }
    }

    companion object {
        private const val MAX_QUEUED_FRAMES = 14
    }
}

/**
 * Low-latency phone-side AudioTrack player that receives TV PCM frames over local Wi-Fi
 * and outputs them through Android's standard media stream (automatically routing to connected
 * AirPods, TWS clone buds, or wired headphones).
 */
class PhoneAudioStreamPlayer {
    private val queue = ArrayBlockingQueue<DecodedAudioFrame>(MAX_PLAY_QUEUE)
    private val running = AtomicBoolean(false)

    @Volatile
    private var playbackThread: Thread? = null

    @Volatile
    private var audioTrack: AudioTrack? = null

    private var activeSampleRate = 0
    private var activeChannels = 0

    fun setActive(enabled: Boolean) {
        if (enabled) {
            startIfNeeded()
        } else {
            stopAndRelease()
        }
    }

    fun submitEncodedFrame(rawBytes: ByteArray) {
        if (!running.get()) return
        val decoded = TvAudioFrameCodec.decode(rawBytes) ?: return
        while (!queue.offer(decoded)) {
            queue.poll()
        }
    }

    @Synchronized
    private fun startIfNeeded() {
        if (running.get()) return
        running.set(true)
        queue.clear()
        playbackThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            try {
                while (running.get()) {
                    val frame = try {
                        queue.take()
                    } catch (_: InterruptedException) {
                        break
                    }
                    if (!running.get()) break
                    val track = ensureAudioTrack(frame.sampleRateHz, frame.channelCount) ?: continue
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        runCatching { track.play() }
                    }
                    runCatching {
                        track.write(frame.pcmBytes, 0, frame.pcmBytes.size)
                    }
                }
            } finally {
                releaseTrackInternal()
            }
        }, "BeyondPhoneAudioPlayer").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stopAndRelease() {
        if (!running.getAndSet(false)) {
            queue.clear()
            return
        }
        queue.clear()
        playbackThread?.interrupt()
        playbackThread = null
        releaseTrackInternal()
    }

    private fun ensureAudioTrack(sampleRateHz: Int, channelCount: Int): AudioTrack? {
        val existing = audioTrack
        if (existing != null &&
            existing.state == AudioTrack.STATE_INITIALIZED &&
            activeSampleRate == sampleRateHz &&
            activeChannels == channelCount
        ) {
            return existing
        }
        releaseTrackInternal()

        val channelMask = if (channelCount == 1) {
            AudioFormat.CHANNEL_OUT_MONO
        } else {
            AudioFormat.CHANNEL_OUT_STEREO
        }
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRateHz,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRateHz)
            .setChannelMask(channelMask)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()

        val builder = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes((minBuf * 2).coerceAtLeast(8192))
            .setTransferMode(AudioTrack.MODE_STREAM)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }
        val created = runCatching { builder.build() }.getOrNull() ?: return null
        if (created.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { created.release() }
            return null
        }
        runCatching { created.play() }
        audioTrack = created
        activeSampleRate = sampleRateHz
        activeChannels = channelCount
        return created
    }

    @Synchronized
    private fun releaseTrackInternal() {
        val track = audioTrack ?: return
        audioTrack = null
        activeSampleRate = 0
        activeChannels = 0
        runCatching {
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                track.pause()
                track.flush()
            }
            track.release()
        }
    }

    companion object {
        private const val MAX_PLAY_QUEUE = 16
    }
}
