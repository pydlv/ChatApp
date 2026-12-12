package org.giraffemail.chatapp

import org.giraffemail.chatapp.network.SseLineParser
import org.giraffemail.chatapp.network.StreamEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SseLineParserTest {

    @Test
    fun parsesContentDelta() {
        val line = """data: {"id":"cmpl-1","choices":[{"index":0,"delta":{"content":"Hello"}}]}"""
        assertEquals(StreamEvent.Delta(content = "Hello"), SseLineParser.parseLine(line))
    }

    @Test
    fun parsesReasoningAndContentDelta() {
        val line = """data: {"choices":[{"index":0,"delta":{"reasoning_content":"Let me think.","content":"42"}}]}"""
        assertEquals(
            StreamEvent.Delta(content = "42", reasoning = "Let me think."),
            SseLineParser.parseLine(line),
        )
    }

    @Test
    fun parsesDoneSentinel() {
        assertEquals(StreamEvent.Done, SseLineParser.parseLine("data: [DONE]"))
        assertEquals(StreamEvent.Done, SseLineParser.parseLine("data:[DONE]"))
    }

    @Test
    fun ignoresCommentsBlankLinesAndRoleOnlyChunks() {
        assertNull(SseLineParser.parseLine(""))
        assertNull(SseLineParser.parseLine(": keep-alive"))
        assertNull(SseLineParser.parseLine("event: ping"))
        assertNull(
            SseLineParser.parseLine(
                """data: {"choices":[{"index":0,"delta":{"role":"assistant"}}]}""",
            ),
        )
    }

    @Test
    fun ignoresMalformedJsonLinesSafely() {
        assertNull(SseLineParser.parseLine("data: {not-valid-json"))
    }
}
