package com.swiftshelf

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.swiftshelf.audio.SilenceMonitorAudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SilenceMonitorAudioProcessorTest {

    private val rate = 44_100

    private fun newProcessor(): SilenceMonitorAudioProcessor {
        val p = SilenceMonitorAudioProcessor()
        p.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        p.flush()
        return p
    }

    private fun pcm(frames: Int, channels: Int = 2, value: Short = 0): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(frames * channels * 2).order(ByteOrder.nativeOrder())
        repeat(frames * channels) { buf.putShort(value) }
        buf.flip()
        return buf
    }

    private fun feed(p: SilenceMonitorAudioProcessor, input: ByteBuffer): ByteBuffer {
        p.queueInput(input)
        return p.output
    }

    @Test
    fun `counts continuous silence in milliseconds`() {
        val p = newProcessor()
        assertTrue(p.isActive)
        feed(p, pcm(rate))
        feed(p, pcm(rate / 2))
        assertEquals(1500L, p.silentDurationMs)
    }

    @Test
    fun `sound resets the silence counter`() {
        val p = newProcessor()
        feed(p, pcm(rate * 3))
        feed(p, pcm(1024, value = 2000))
        assertEquals(0L, p.silentDurationMs)
        assertEquals(2000, p.lastPeak)
    }

    @Test
    fun `passes audio through unchanged`() {
        val p = newProcessor()
        val input = pcm(256, value = -1234)
        val copy = ByteBuffer.allocate(input.remaining()).order(ByteOrder.nativeOrder())
        copy.put(input.duplicate()).flip()
        val out = feed(p, input)
        assertEquals(copy.remaining(), out.remaining())
        assertEquals(copy, out.order(ByteOrder.nativeOrder()))
        assertFalse(input.hasRemaining())
    }

    @Test
    fun `stays inactive for non 16-bit audio`() {
        val p = SilenceMonitorAudioProcessor()
        p.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_FLOAT))
        p.flush()
        assertFalse(p.isActive)
    }

    @Test
    fun `resetSilence clears the counter`() {
        val p = newProcessor()
        feed(p, pcm(rate))
        p.resetSilence()
        assertEquals(0L, p.silentDurationMs)
    }
}
