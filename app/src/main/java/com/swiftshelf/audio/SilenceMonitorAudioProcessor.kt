package com.swiftshelf.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pass-through audio processor that watches the decoded PCM for long runs of near-digital silence.
 *
 * It changes no samples. It only counts how much decoded audio in a row has been (almost) silent,
 * so [GlobalAudioManager] can tell "the decoder is producing silence" apart from "the decoder is
 * producing sound but nothing comes out of the speakers" when audio drops at a chapter change.
 *
 * Runs on the playback thread; the counters are read from the main thread.
 */
@OptIn(UnstableApi::class)
class SilenceMonitorAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var sampleRate: Int = 0

    @Volatile
    private var silentFrames: Long = 0L

    @Volatile
    var totalFramesSeen: Long = 0L
        private set

    /** Peak absolute sample value of the most recent buffer (0..32767). */
    @Volatile
    var lastPeak: Int = 0
        private set

    /** Decoded audio duration, in ms, that has been continuously below [SILENCE_PEAK_THRESHOLD]. */
    val silentDurationMs: Long
        get() {
            val rate = sampleRate
            return if (rate > 0) silentFrames * 1000L / rate else 0L
        }

    /** Called by the manager after a seek or recovery so old silence isn't counted again. */
    fun resetSilence() {
        silentFrames = 0L
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            // Not 16-bit PCM (for example passthrough): stay inactive, the sink skips us.
            sampleRate = 0
            silentFrames = 0L
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        silentFrames = 0L
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val bytesPerFrame = inputAudioFormat.bytesPerFrame.coerceAtLeast(2)
        val start = inputBuffer.position()
        val limit = inputBuffer.limit()
        val shorts = inputBuffer.duplicate().order(ByteOrder.nativeOrder())

        var peak = 0
        var i = start
        while (i + 1 < limit) {
            val v = shorts.getShort(i).toInt()
            val a = if (v < 0) -v else v
            if (a > peak) peak = a
            i += 2
        }
        lastPeak = peak.coerceAtMost(32767)

        val frames = (remaining / bytesPerFrame).toLong()
        totalFramesSeen += frames
        silentFrames = if (peak <= SILENCE_PEAK_THRESHOLD) silentFrames + frames else 0L

        val output = replaceOutputBuffer(remaining)
        output.put(inputBuffer)
        output.flip()
    }

    override fun onFlush() {
        silentFrames = 0L
    }

    override fun onReset() {
        sampleRate = 0
        silentFrames = 0L
        totalFramesSeen = 0L
        lastPeak = 0
    }

    companion object {
        /** About -66 dBFS. Spoken word, even quiet narration, is far above this. */
        const val SILENCE_PEAK_THRESHOLD = 16
    }
}
