package com.pieceofsheit.watchremote.phone

import com.pieceofsheit.watchremote.shared.StepType
import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptParserTest {
    @Test
    fun parsesTheNewCommands() {
        val steps = ScriptParser.parse(
            """
            volume mute
            dnd on
            media ff
            brightness 30
            openapp com.spotify.music
            openurl https://example.com
            """.trimIndent(),
        )

        assertEquals(StepType.VOLUME_MUTE, steps[0].type)
        assertEquals(StepType.DND_ON, steps[1].type)
        assertEquals(StepType.MEDIA_FAST_FORWARD, steps[2].type)
        assertEquals(30, steps[3].value)
        assertEquals("com.spotify.music", steps[4].text)
        assertEquals("https://example.com", steps[5].text)
    }
}
