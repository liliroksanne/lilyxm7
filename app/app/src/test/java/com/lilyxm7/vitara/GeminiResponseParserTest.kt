package com.lilyxm7.vitara

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiResponseParserTest {

    @Test
    fun parsesMultipleCommandsAndLeavesCleanSpeech() {
        val raw = "Ahi te va un glitch en el estereo, Lily [CMD:MISCHIEF:CARPLAY_GLITCH] [CMD:VOL:35]"
        val parsed = GeminiResponseParser.parse(raw)
        assertEquals("Ahi te va un glitch en el estereo, Lily", parsed.cleanReply)
        assertEquals(listOf("MISCHIEF:CARPLAY_GLITCH", "VOL:35"), parsed.tags)
    }

    @Test
    fun parsesLegacyMischiefWithoutLeakingTag() {
        val raw = "Aguas con el tablero! [MISCHIEF:SHAKE]"
        val parsed = GeminiResponseParser.parse(raw)
        assertEquals("Aguas con el tablero!", parsed.cleanReply)
        assertEquals(listOf("MISCHIEF:SHAKE"), parsed.tags)
    }

    @Test
    fun plainReplyReturnsEmptyTags() {
        val raw = "Que onda Lily, todo al cien en la Vitara."
        val parsed = GeminiResponseParser.parse(raw)
        assertEquals(raw, parsed.cleanReply)
        assertTrue(parsed.tags.isEmpty())
    }
}
