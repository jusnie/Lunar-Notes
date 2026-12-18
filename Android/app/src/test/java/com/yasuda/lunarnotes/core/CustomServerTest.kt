package com.yasuda.lunarnotes.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An address, read the way people write one down, and the path each shape of request goes to.
 *
 * These rules are the difference between "my server is broken" and a wrong URL: a doubled `/v1` is the commonest way a
 * third-party server is reached wrongly, and an address with no scheme is the commonest way it's typed.
 */
class CustomServerTest {
    private fun base(text: String) = CustomServer.base(text)

    @Test
    fun `a bare host is taken to be plain HTTP on the local network`() {
        assertEquals("http://ollama", base("ollama").toString())
        assertEquals("http://localhost:11434", base("localhost:11434").toString())
        assertEquals("http://192.168.1.20:8080", base("192.168.1.20:8080").toString())
        assertEquals("http://[::1]:8080", base("[::1]:8080").toString())
    }

    @Test
    fun `a written scheme is kept, and a trailing slash dropped`() {
        assertEquals("https://openrouter.ai/api/v1", base("https://openrouter.ai/api/v1").toString())
        assertEquals("https://openrouter.ai/api/v1", base("https://openrouter.ai/api/v1/").toString())
        assertEquals("http://localhost:8000", base("  http://localhost:8000///  ").toString())
        // A pasted address with a query on it keeps its path, and loses the query.
        assertEquals("https://example.com/api", base("https://example.com/api?key=1#top").toString())
    }

    @Test
    fun `what isn't an address isn't taken for one`() {
        assertNull("empty", base(""))
        assertNull("a phrase", base("my server please"))
        assertNull("a half-written port", base("host:"))
        assertNull("nothing at all", base("https://"))
        assertNull("a scheme that isn't reachable", base("ftp://example.com"))
        assertNull("a port that isn't digits", base("example.com:abc"))
        assertNull("a label trailing with a dash", base("bad-.com"))
        assertNull("a bare dot", base("."))
        assertNull("a leading dot", base(".example.com"))
        assertNull("an unclosed bracket", base("[::1"))
    }

    @Test
    fun `a host with a path but no scheme is a host`() {
        assertEquals("http://example.com/v1", base("example.com/v1").toString())
        assertTrue(CustomServer.looksLikeHost("example.com/v1"))
        assertTrue(CustomServer.looksLikeHost("my_host.local:8080/x"))
        assertTrue(!CustomServer.looksLikeHost("host::"))
    }

    @Test
    fun `v1 is put before the leaf exactly once`() {
        val plain = base("https://openrouter.ai/api")!!
        assertEquals("https://openrouter.ai/api/v1/chat/completions", CustomServer.endpoint(plain, CustomServer.Wire.OPEN_AI).toString())

        // Already versioned: only the leaf is added, or /v1 would be written twice.
        val versioned = base("https://openrouter.ai/api/v1")!!
        assertEquals("https://openrouter.ai/api/v1/chat/completions", CustomServer.endpoint(versioned, CustomServer.Wire.OPEN_AI).toString())
        assertEquals("https://openrouter.ai/api/v1/messages", CustomServer.endpoint(versioned, CustomServer.Wire.ANTHROPIC).toString())

        // A base that is already the endpoint is left alone entirely.
        val whole = base("https://example.com/v1/chat/completions")!!
        assertEquals("https://example.com/v1/chat/completions", CustomServer.endpoint(whole, CustomServer.Wire.OPEN_AI).toString())

        // A bare host still gets its /v1.
        assertEquals("http://localhost:11434/v1/chat/completions",
            CustomServer.endpoint(base("localhost:11434")!!, CustomServer.Wire.OPEN_AI).toString())
    }

    @Test
    fun `the models list sits beside the endpoint under the same v1`() {
        assertEquals("https://openrouter.ai/api/v1/models", CustomServer.models(base("https://openrouter.ai/api")!!).toString())
        assertEquals("https://openrouter.ai/api/v1/models", CustomServer.models(base("https://openrouter.ai/api/v1")!!).toString())
        assertEquals("http://localhost:11434/v1/models", CustomServer.models(base("localhost:11434")!!).toString())
    }

    @Test
    fun `an address that names the Messages API is taken at its word`() {
        assertEquals(CustomServer.Wire.ANTHROPIC, CustomServer.suggested(base("https://gateway.example.com/api/anthropic/messages")!!))
        assertEquals(CustomServer.Wire.OPEN_AI, CustomServer.suggested(base("https://openrouter.ai/api")!!))
        assertEquals(CustomServer.Wire.OPEN_AI, CustomServer.suggested(base("localhost:11434")!!))
    }

    @Test
    fun `a gateway's base path is kept, not replaced`() {
        // The bug this guards: joining on the path absolutely drops /api/anthropic and the request 404s.
        val gateway = base("https://gateway.example.com/api/anthropic")!!
        assertEquals("https://gateway.example.com/api/anthropic/v1/messages",
            CustomServer.endpoint(gateway, CustomServer.Wire.ANTHROPIC).toString())
    }
}
