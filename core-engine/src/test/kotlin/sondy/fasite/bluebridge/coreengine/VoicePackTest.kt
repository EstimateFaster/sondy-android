package sondy.fasite.bluebridge.coreengine

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePackTest {

    @After
    fun tearDown() {
        VoicePool.setActivePack(null)
    }

    @Test
    fun builtinQwenAndOpenAiPacksRoundTripCleanly() {
        val qwen = VoicePackCodec.builtinQwenDefault()
        assertEquals(54, qwen.voices.size)
        assertEquals(SondyVoicePack.FORMAT_ID, qwen.format)
        assertEquals(1, qwen.schemaVersion)

        val encoded = VoicePackCodec.encode(qwen)
        assertFalse(encoded.contains("apiKey", ignoreCase = true))
        val decoded = VoicePackCodec.decodeAndValidate(encoded).getOrThrow()
        assertEquals(qwen.id, decoded.id)
        assertEquals(54, decoded.voices.size)

        val openAi = VoicePackCodec.builtinOpenAiDefault()
        assertEquals(6, openAi.voices.size)
        assertTrue(openAi.matchesAdapter("openai"))
        assertFalse(openAi.matchesAdapter("qwen"))
    }

    @Test
    fun decodeStripsUnsafeNonHttpsPreviewUrlsAndRejectsInvalidFormat() {
        val unsafePack = SondyVoicePack(
            id = "custom_test",
            name = "测试音色包",
            provider = "openai",
            voices = listOf(
                VoicePackEntry(
                    id = "v1",
                    providerVoiceId = "nova",
                    name = "测试女主",
                    category = "female_lead_gentle",
                    gender = "female",
                    previewUrl = "http://insecure.example.com/a.wav",
                    params = VoicePerformanceParams(speed = 1.15f),
                ),
            ),
        )
        val decoded = VoicePackCodec.decodeAndValidate(VoicePackCodec.encode(unsafePack)).getOrThrow()
        assertNull(decoded.voices.first().previewUrl)
        assertEquals(1.15f, decoded.voices.first().params.speed)

        val badFormat = VoicePackCodec.decodeAndValidate("""{"schemaVersion":1,"format":"wrong","id":"x","name":"x","voices":[]}""")
        assertTrue(badFormat.isFailure)
    }

    @Test
    fun activeCustomVoicePackDrivesVoicePoolResolutionAndLlmPrompt() {
        val openAi = VoicePackCodec.builtinOpenAiDefault()
        VoicePool.setActivePack(openAi)

        val prompt = VoicePool.poolForLlm()
        assertTrue(prompt.contains("male_lead_steady"))
        assertTrue(prompt.contains("female_lead_gentle"))
        assertFalse(prompt.contains("narrator_male"))

        assertEquals("nova", VoicePool.resolveQwenVoiceId("nova"))
        assertEquals("onyx", VoicePool.resolveQwenVoiceId("narrator_male"))
        assertEquals("custom_voice_xyz", VoicePool.resolveQwenVoiceId("custom_voice_xyz"))
    }
}
