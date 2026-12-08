package com.prismglass.launcher.assist

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WakeDetectorTest {
    @Test fun packagedModelsRunWithNativeAudioFrontend() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for ((id, phrase) in listOf("hey_jarvis" to "Hey Jarvis", "okay_nabu" to "Okay Nabu")) {
            WakeDetector(context, id).use { detector ->
                assertEquals(phrase, detector.phrase)
                val silence = ByteArray(320)
                repeat(100) { assertFalse(detector.detects(silence)) }
            }
        }
    }
}
