package com.manglish.app.system

import com.manglish.app.system.voice.TinyAsrModelManager
import com.manglish.app.system.voice.VoiceLanguage
import com.manglish.app.system.voice.VoiceTranscriptAccumulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceDictationHelpersTest {

    @Test
    fun `transcript accumulator combines committed and partial text cleanly`() {
        assertEquals("", VoiceTranscriptAccumulator.combine("", ""))
        assertEquals("hello", VoiceTranscriptAccumulator.combine("hello", ""))
        assertEquals("world", VoiceTranscriptAccumulator.combine("", "world"))
        assertEquals("hello world", VoiceTranscriptAccumulator.combine("hello ", " world"))
        assertEquals("a b c", VoiceTranscriptAccumulator.combine("a  b", "c"))
    }

    @Test
    fun `pcm16 conversion normalizes and clamps safely`() {
        val shorts = shortArrayOf(0, 16384, Short.MAX_VALUE, Short.MIN_VALUE)
        val floats = VoiceTranscriptAccumulator.pcm16ToFloatNormalized(shorts, shorts.size)
        assertEquals(0f, floats[0], 0.0001f)
        assertEquals(0.5f, floats[1], 0.001f)
        assertTrue(floats[2] in 0.99f..1.0f)
        assertEquals(-1.0f, floats[3], 0.0001f)
    }

    @Test
    fun `rms level stays in 0 to 1 range`() {
        assertEquals(0f, VoiceTranscriptAccumulator.computeRmsLevel(floatArrayOf()), 0.0001f)
        assertEquals(0f, VoiceTranscriptAccumulator.computeRmsLevel(floatArrayOf(0f, 0f, 0f)), 0.0001f)
        assertEquals(1f, VoiceTranscriptAccumulator.computeRmsLevel(floatArrayOf(1f, -1f, 1f)), 0.0001f)
        val mid = VoiceTranscriptAccumulator.computeRmsLevel(floatArrayOf(0.05f, -0.05f, 0.05f))
        assertTrue(mid in 0.05f..0.95f)
    }

    @Test
    fun `resolveDownloadUrl points to pinned hugging face commit`() {
        val vadUrl = TinyAsrModelManager.resolveDownloadUrl(TinyAsrModelManager.VAD_REMOTE_NAME)
        val mlUrl = TinyAsrModelManager.resolveDownloadUrl(VoiceLanguage.MALAYALAM.remoteFileName)
        val enUrl = TinyAsrModelManager.resolveDownloadUrl(VoiceLanguage.ENGLISH.remoteFileName)

        assertTrue(vadUrl.contains("TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models/silero_vad.onnx.gz"))
        assertTrue(mlUrl.endsWith("ta-te-kn-ml.tzf.gz"))
        assertTrue(enUrl.endsWith("en-fa.tzf.gz"))
    }
}
