package com.lilyxm7.vitara

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreEngineTest {

    @Test
    fun geminiParserExtractsCmdAndLegacyMischiefTags() {
        val raw = "Ahí te va un baile synth dark [CMD:ANIM_DANCE:synthdark01,synthdark02|AUTO] [CMD:ASCII_CHARSET:CYBER] [MISCHIEF:SHAKE]"
        val parsed = GeminiResponseParser.parse(raw)
        assertEquals("Ahí te va un baile synth dark", parsed.cleanReply)
        assertEquals(
            listOf("ANIM_DANCE:synthdark01,synthdark02|AUTO", "ASCII_CHARSET:CYBER", "MISCHIEF:SHAKE"),
            parsed.tags
        )
    }

    @Test
    fun carplayOnlyMischiefsAreFilteredCorrectly() {
        val carplayExplode = BotMischiefEngine.allActions.first { it.effect == MischiefEffect.CARPLAY_UI_EXPLODE }
        val pausePrank = BotMischiefEngine.allActions.first { it.effect == MischiefEffect.PAUSE_PRANK }
        val phoneShake = BotMischiefEngine.allActions.first { it.effect == MischiefEffect.GLITCH_SHAKE }

        assertTrue(BotMischiefEngine.isCarplayOnly(carplayExplode))
        assertTrue(BotMischiefEngine.isCarplayOnly(pausePrank))
        assertFalse(BotMischiefEngine.isCarplayOnly(phoneShake))
    }
}
