package com.yasuda.lunarnotes.core

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * A server of the person's own, read the way people write one down.
 *
 * The rules are the iPad's, and they matter more here than they look: an address typed with no scheme, with a trailing
 * slash, with the API path already on it, or with `v1` already on it, all have to reach the right endpoint. Getting any
 * of them wrong sends a request to a 404 and blames the person's server for it.
 */
object CustomServer {
    /** How a request is shaped. Two families cover nearly every server; `auto` works out which by asking. */
    enum class Wire {
        AUTO, OPEN_AI, ANTHROPIC;

        val isAnthropic: Boolean get() = this == ANTHROPIC

        /** The other shape, for the one request that finds out a server prefers it. */
        val other: Wire get() = if (this == ANTHROPIC) OPEN_AI else ANTHROPIC

        val label: String
            get() = when (this) {
                AUTO -> "Work It Out"
                OPEN_AI -> "OpenAI"
                ANTHROPIC -> "Anthropic"
            }
    }

    /**
     * `ollama`, `localhost:11434`, `http://localhost:11434/v1` and so on all become a base. A bare host, or one with a
     * port, is taken to be plain HTTP on the local network, which is where a server run by hand usually is; anything
     * else needs its scheme written out.
     */
    fun base(text: String): URI? {
        var written = text.trim()
        if (written.isEmpty() || written.contains(" ") || written.contains("\n")) return null
        // A pasted address with a query or fragment on it keeps its path; the last two aren't part of a base.
        val cut = written.indexOfFirst { it == '?' || it == '#' }
        if (cut >= 0) written = written.substring(0, cut)
        if (!written.contains("://")) {
            if (!looksLikeHost(written)) return null
            written = "http://" + written
        }
        while (written.endsWith("/")) written = written.dropLast(1)
        val uri = runCatching { URI(written) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrEmpty()) return null
        return uri
    }

    /**
     * Whether the words before any path are a host one could reach: a name, or an address, each with an optional port.
     *
     * Deliberately strict. `host:` is a half-written port rather than a host, a label can't lead or trail with a dash,
     * and an address written in brackets stays together — because all of those are things people type, and none of them
     * is a server.
     */
    fun looksLikeHost(written: String): Boolean {
        val host = written.substringBefore("/")
        if (host.isEmpty() || host.startsWith(":")) return false
        // An address written in brackets, as IPv6 is, keeps its brackets together: "[::1]:8080".
        if (host.startsWith("[")) {
            val close = host.indexOf(']')
            if (close < 0) return false
            val inside = host.substring(1, close)
            val after = host.substring(close + 1)
            if (!inside.contains(":")) return false
            if (inside.contains("[")) return false
            return after.isEmpty() || (after.startsWith(":") && after.drop(1).all { it.isDigit() })
        }
        val parts = host.split(":")
        if (parts.size > 2) return false
        // A port is digits, and "host:" is a half-written one, not a host.
        if (parts.size == 2 && parts[1].isEmpty()) return false
        if (parts.size == 2 && !parts[1].all { it.isDigit() }) return false
        val name = parts[0]
        if (name == "." || name == ".." || name.startsWith(".")) return false
        return name.split(".").let { labels ->
            labels.isNotEmpty() && labels.all { label ->
                label.isNotEmpty() && !label.startsWith("-") && !label.endsWith("-") &&
                    label.all { it.isLetterOrDigit() || it == '-' || it == '_' }
            }
        }
    }

    /**
     * `leaf` under the base, with `v1` put before it exactly once.
     *
     * A base that already ends in `v1` only takes the leaf, and one that already ends in the leaf is left alone, so
     * nothing is ever written twice. A doubled `/v1` is the commonest way a third-party server is reached wrongly.
     */
    fun path(base: URI, leaf: String): URI {
        val path = base.path.orEmpty().lowercase(Locale.ROOT)
        if (path.endsWith(leaf)) return base
        val versioned = path.endsWith("/v1") || path.endsWith("/v1/")
        return append(base, if (versioned) leaf else "v1/$leaf")
    }

    /** Where a question goes. */
    fun endpoint(base: URI, wire: Wire): URI =
        path(base, if (wire == Wire.ANTHROPIC) "messages" else "chat/completions")

    /** Where the list of models is: the base's `models`, which every server of either family puts under `v1`. */
    fun models(base: URI): URI = path(base, "models")

    /**
     * The shape an address suggests before anything has been tried: an address that names the Messages API is taken at
     * its word, and nearly every other server speaks OpenAI's.
     */
    fun suggested(base: URI): Wire =
        if (base.path.orEmpty().lowercase(Locale.ROOT).contains("messages")) Wire.ANTHROPIC else Wire.OPEN_AI

    /** `leaf` added to the base's path, keeping the base's own path rather than replacing it. */
    private fun append(base: URI, leaf: String): URI {
        val path = base.path.orEmpty().trimEnd('/') + "/" + leaf
        return try {
            URI(base.scheme, base.userInfo, base.host, base.port, path, null, null)
        } catch (failure: URISyntaxException) {
            base
        }
    }
}
