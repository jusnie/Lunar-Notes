package com.yasuda.lunarnotes.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test
import java.net.ServerSocket
import java.net.SocketTimeoutException

class AssistantTest {
    @Test fun `reply shapes and errors are read`() {
        assertEquals("hello", AssistantPrompts.reply("""{"choices":[{"message":{"content":"hello"}}]}""", CustomServer.Wire.OPEN_AI))
        assertEquals("one\ntwo", AssistantPrompts.reply("""{"content":[{"text":"one"},{"text":"two"}]}""", CustomServer.Wire.ANTHROPIC))
        assertEquals("", AssistantPrompts.reply("not json", CustomServer.Wire.OPEN_AI))
        assertEquals("bad key", AssistantPrompts.message("""{"error":{"message":"bad key"}}"""))
    }

    @Test fun `auto retries only actual 404 and changes request shape`() {
        val requests = mutableListOf<String>()
        ServerSocket(0).use { server ->
            server.soTimeout = 3000
            val thread = Thread {
                repeat(2) { index ->
                    server.accept().use { socket ->
                        val input = socket.getInputStream().bufferedReader()
                        val headers = mutableListOf<String>()
                        while (true) { val line = input.readLine() ?: break; if (line.isEmpty()) break; headers.add(line) }
                        val length = headers.first { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
                        val body = CharArray(length); var read = 0
                        while (read < length) { val count = input.read(body, read, length - read); if (count < 0) break; read += count }
                        requests.add(headers.joinToString("\n") + "\n" + String(body, 0, read))
                        val response = if (index == 0) "{}" else """{"content":[{"text":"ready"}]}"""
                        val code = if (index == 0) "404 Not Found" else "200 OK"
                        socket.getOutputStream().write("HTTP/1.1 $code\r\nContent-Length: ${response.toByteArray().size}\r\nConnection: close\r\n\r\n$response".toByteArray())
                    }
                }
            }
            thread.start()
            val client = CloudAssistant(Provider.CUSTOM, "secret", "model", CustomServer.base("http://127.0.0.1:${server.localPort}"))
            assertEquals("ready", client.test())
            thread.join(4000)
            assertEquals(2, requests.size)
            assertTrue(requests[0].contains("/v1/chat/completions"))
            assertTrue(requests[0].contains("Bearer secret"))
            assertTrue(requests[1].contains("/v1/messages"))
            assertTrue(requests[1].contains("x-api-key: secret", ignoreCase = true))
            assertTrue(requests[1].contains("max_tokens"))
        }
    }

    @Test fun `server error mentioning 404 does not retry`() {
        ServerSocket(0).use { server ->
            server.soTimeout = 1000
            var second = false
            val thread = Thread {
                server.accept().use { socket ->
                    val input = socket.getInputStream().bufferedReader()
                    val headers = mutableListOf<String>()
                    while (true) { val line = input.readLine() ?: break; if (line.isEmpty()) break; headers.add(line) }
                    val length = headers.first { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
                    repeat(length) { input.read() }
                    val response = """{"error":"error 404 in upstream"}"""
                    socket.getOutputStream().write("HTTP/1.1 400 Bad Request\r\nContent-Length: ${response.length}\r\nConnection: close\r\n\r\n$response".toByteArray())
                }
                try { server.accept().close(); second = true } catch (_: SocketTimeoutException) { }
            }
            thread.start()
            val client = CloudAssistant(Provider.CUSTOM, "", "model", CustomServer.base("http://127.0.0.1:${server.localPort}"))
            try { client.test(); fail("Expected refusal") } catch (e: AssistantException) { assertEquals(400, e.status) }
            thread.join(3000)
            assertFalse(second)
        }
    }
}
