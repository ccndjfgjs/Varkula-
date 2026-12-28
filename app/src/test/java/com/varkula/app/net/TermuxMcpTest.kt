package com.varkula.app.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TermuxMcpTest {

    @Test
    fun firstRpcMessage_readsPlainJson() {
        assertEquals(
            """{"jsonrpc":"2.0","id":1,"result":{}}""",
            TermuxMcp.firstRpcMessage("""{"jsonrpc":"2.0","id":1,"result":{}}"""),
        )
    }

    @Test
    fun firstRpcMessage_readsSseFrame() {
        val sse = """
            event: message
            data: {"jsonrpc":"2.0","id":2,"result":{"tools":[]}}

        """.trimIndent()
        assertEquals(
            """{"jsonrpc":"2.0","id":2,"result":{"tools":[]}}""",
            TermuxMcp.firstRpcMessage(sse),
        )
    }

    @Test
    fun firstRpcMessage_ignoresCommentsAndReturnsNullOnNoise() {
        assertNull(TermuxMcp.firstRpcMessage(": keepalive\n\nevent: ping\n"))
    }

    @Test
    fun normalizeUrl_appendsMcpAndKeepsLoopback() {
        val cfg = TermuxMcpConfig(enabled = true, url = "http://127.0.0.1:8081")
        assertEquals("http://127.0.0.1:8081/mcp", TermuxMcp.normalizeUrl(cfg, "bad"))
        assertEquals(
            "http://localhost:8081/mcp",
            TermuxMcp.normalizeUrl(cfg.copy(url = "http://localhost:8081/mcp/"), "bad"),
        )
    }

    @Test(expected = TermuxMcpException::class)
    fun normalizeUrl_rejectsNonLoopback() {
        TermuxMcp.normalizeUrl(TermuxMcpConfig(enabled = true, url = "http://192.168.1.10:8081"), "bad")
    }

    @Test
    fun shortError_masksTokenAndTakesMessage() {
        val body = Json.parseToJsonElement(
            """{"error":{"code":-32000,"message":"Invalid token sk-secret-value-123"}}""",
        ).jsonObject
        val msg = TermuxMcp.shortError(body, "sk-secret-value-123", "fallback")
        assertTrue(msg.contains("***"))
        assertTrue(!msg.contains("sk-secret-value-123"))
        assertTrue(msg.contains("Invalid token"))
    }

    @Test
    fun defaultConfig_isDisabledLoopback() {
        val cfg = TermuxMcpConfig()
        assertEquals(false, cfg.enabled)
        assertEquals("http://127.0.0.1:8081/mcp", cfg.url)
        assertEquals("", cfg.token)
    }
}
