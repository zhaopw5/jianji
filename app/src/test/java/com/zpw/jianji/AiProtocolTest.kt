package com.zpw.jianji

import com.zpw.jianji.core.ai.*
import org.junit.Assert.*
import org.junit.Test

class AiProtocolTest {
    @Test fun resolvesPaths() {
        assertEquals("https://example.com/v1/responses", endpointUrl(AiConnection("https://example.com", "model", AiProtocol.RESPONSES)))
        assertEquals("https://example.com/custom/chat/completions", endpointUrl(AiConnection("https://example.com/custom/", "model", AiProtocol.CHAT_COMPLETIONS)))
    }
    @Test(expected = IllegalArgumentException::class) fun rejectsHttp() { endpointUrl(AiConnection("http://example.com", "m", AiProtocol.RESPONSES)) }
    @Test(expected = IllegalArgumentException::class) fun rejectsMismatch() { endpointUrl(AiConnection("https://example.com/v1/responses", "m", AiProtocol.CHAT_COMPLETIONS)) }
    @Test(expected = IllegalArgumentException::class) fun rejectsQuery() { endpointUrl(AiConnection("https://example.com?key=secret", "m", AiProtocol.RESPONSES)) }
}
