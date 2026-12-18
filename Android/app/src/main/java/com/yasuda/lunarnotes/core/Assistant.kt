package com.yasuda.lunarnotes.core

import org.json.JSONArray
import org.json.JSONObject

/** Which cloud model answers, each with the endpoint and the shape of request it needs. */
enum class Provider(val label: String, val defaultModel: String, val keyHint: String) {
    OPEN_AI("OpenAI", "gpt-4o-mini", "sk-…"),
    ANTHROPIC("Anthropic", "claude-3-5-haiku-latest", "sk-ant-…"),

    /** A server of the person's own. Its key is optional: one run on the machine or the local network may want none. */
    CUSTOM("Custom Server", "", "Optional, often none");

    val isCustom: Boolean get() = this == CUSTOM

    val wire: CustomServer.Wire
        get() = if (this == ANTHROPIC) CustomServer.Wire.ANTHROPIC else CustomServer.Wire.OPEN_AI
}

/** What the person asked for. */
enum class Task { SUMMARY, EXPLAIN, STUDY, DIAGRAM }

/** A question, with the notes it's about. Nothing else about the notebook is sent. */
data class AssistantRequest(
    val task: Task,
    val notes: String,
    val pageTitle: String = "",
    val question: String = "",
)

/** An answer, in the words the page can show. */
data class AssistantAnswer(val lines: List<String>, val source: Provider)

/** Something went wrong in a way a person can act on, in their own words rather than a status code. */
class AssistantException(message: String, val status: Int? = null) : Exception(message)

/**
 * The assistant at a cloud model, used only when someone chooses one and saves their own key.
 *
 * Nothing is sent until a question is asked, and only the notes on show and the question itself are sent. The rules are
 * the iPad's, deliberately: the same request shapes, the same retry only when a server didn't recognise the request,
 * the same key header per family — because a second app talking to the same server should behave the same way, and
 * because each of those rules was a bug the iPad's assistant already had.
 */
class CloudAssistant(
    private val provider: Provider,
    private val key: String,
    private val model: String,
    private val customBase: java.net.URI? = null,
    private val wire: CustomServer.Wire = CustomServer.Wire.AUTO,
) {
    /** Where a question goes, or null when a custom server has no address yet. */
    private fun endpoint(target: CustomServer.Wire): java.net.URI? = when {
        !provider.isCustom -> java.net.URI(
            if (provider == Provider.ANTHROPIC) "https://api.anthropic.com/v1/messages"
            else "https://api.openai.com/v1/chat/completions",
        )
        customBase == null -> null
        else -> CustomServer.endpoint(customBase, target)
    }

    /** The shape this request will be sent in, or null while a custom server's is still to be worked out. */
    private val firstWire: CustomServer.Wire?
        get() = if (!provider.isCustom) provider.wire else wire.takeIf { it != CustomServer.Wire.AUTO }

    @Throws(AssistantException::class)
    fun answer(request: AssistantRequest): AssistantAnswer {
        val instructions = AssistantPrompts.instructions(request.task)
        val prompt = AssistantPrompts.prompt(request)
        val url = endpoint(firstWire ?: CustomServer.Wire.OPEN_AI)
            ?: throw AssistantException("Add the server's address in Settings.")

        // A custom server left on "work it out" is asked once in the shape its address suggests. Only a request the
        // server didn't recognise is worth asking again in the other shape: a model it refused is refused either way,
        // and asking twice would just take twice as long to say so.
        if (provider.isCustom && wire == CustomServer.Wire.AUTO) {
            val suggested = CustomServer.suggested(customBase ?: throw AssistantException("Add the server's address in Settings."))
            try {
                val text = once(send(instructions, prompt, suggested), suggested, urlFor(suggested))
                return AssistantAnswer(AssistantPrompts.parse(text, request.task), provider)
            } catch (first: AssistantException) {
                if (first.status != 404) throw first
                val other = suggested.other
                val text = once(send(instructions, prompt, other), other, urlFor(other))
                return AssistantAnswer(AssistantPrompts.parse(text, request.task), provider)
            }
        }

        val shape = firstWire ?: CustomServer.Wire.OPEN_AI
        val text = once(send(instructions, prompt, shape), shape, url)
        return AssistantAnswer(AssistantPrompts.parse(text, request.task), provider)
    }

    private fun urlFor(shape: CustomServer.Wire): java.net.URI =
        endpoint(shape) ?: throw AssistantException("Add the server's address in Settings.")

    /** One small question, for the Test button: no notes, no notebook, nothing posted anywhere. */
    @Throws(AssistantException::class)
    fun test(): String {
        val instructions = "You are answering a one-line connection test. Reply in one short line."
        val prompt = "Reply with the single word: ready."
        if (provider.isCustom && wire == CustomServer.Wire.AUTO) {
            val suggested = CustomServer.suggested(customBase ?: throw AssistantException("Add the server's address in Settings."))
            return try {
                once(send(instructions, prompt, suggested), suggested, urlFor(suggested))
            } catch (first: AssistantException) {
                if (first.status != 404) throw first
                once(send(instructions, prompt, suggested.other), suggested.other, urlFor(suggested.other))
            }
        }
        val shape = firstWire ?: CustomServer.Wire.OPEN_AI
        return once(send(instructions, prompt, shape), shape, urlFor(shape))
    }

    /** The body, in the shape of the family being spoken to. OpenAI and Anthropic take the same three things. */
    private fun send(instructions: String, prompt: String, shape: CustomServer.Wire): String {
        val body = JSONObject().put("model", model)
        if (shape == CustomServer.Wire.ANTHROPIC) {
            body.put("max_tokens", 1400)
            body.put("system", instructions)
            body.put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        } else {
            body.put("temperature", 0.4)
            body.put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", instructions))
                    .put(JSONObject().put("role", "user").put("content", prompt)),
            )
        }
        return body.toString()
    }

    /** One request, and the words that come back. */
    private fun once(body: String, shape: CustomServer.Wire, url: java.net.URI): String {
        val connection = try {
            url.toURL().openConnection() as java.net.HttpURLConnection
        } catch (failure: Exception) {
            throw AssistantException("That address isn't one this device can reach.")
        }
        try {
            connection.instanceFollowRedirects = false
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            // A key is optional for a server of the person's own: one on the local network usually wants none.
            if (key.isNotEmpty()) {
                if (shape == CustomServer.Wire.ANTHROPIC) {
                    connection.setRequestProperty("x-api-key", key)
                    connection.setRequestProperty("anthropic-version", "2023-06-01")
                } else {
                    connection.setRequestProperty("Authorization", "Bearer $key")
                }
            }
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw refusal(text, status)
            val reply = AssistantPrompts.reply(text, shape)
            if (reply.isEmpty()) throw AssistantException("The model sent nothing back.")
            return reply
        } catch (failure: AssistantException) {
            throw failure
        } catch (failure: javax.net.ssl.SSLException) {
            // The commonest setup mistake: a server reachable only over plain HTTP typed as HTTPS, or the reverse.
            throw AssistantException("That address didn't answer over HTTPS: check the scheme, and that the server is running.")
        } catch (failure: java.net.SocketTimeoutException) {
            throw AssistantException("The server took too long to answer.")
        } catch (failure: java.io.IOException) {
            throw AssistantException("Couldn't reach the server: check the address and the connection.")
        } finally {
            connection.disconnect()
        }
    }

    /** A failed answer, in the server's own words where it sends them rather than a bare code. */
    private fun refusal(data: String, status: Int): AssistantException {
        val reason = AssistantPrompts.message(data) ?: "The model answered $status."
        // A 404 is as often the wrong path as a wrong model, and a 400 that names the model is a wrong model. Saying so
        // is the difference between an afternoon lost to a bad URL and a minute spent picking another model.
        if (status == 404 || (status == 400 && reason.lowercase().contains("model"))) {
            return AssistantException("$reason Pick another model in Settings.", status)
        }
        return AssistantException(reason, status)
    }
}

/** The words sent to a model, and the rules for reading back what it says. */
object AssistantPrompts {
    fun instructions(task: Task): String = when (task) {
        Task.SUMMARY -> "You summarise a student's own notes. Write plainly, in their language, in short lines. " +
            "Keep to what the notes say; if they leave something out, say so rather than inventing it. " +
            "Answer with lines only, no heading, no greeting, no markdown."
        Task.EXPLAIN -> "You help a student understand their own notes. Explain the thing asked about simply, with one " +
            "concrete example, in their language. Do not invent facts the notes contradict. Answer with lines only, no " +
            "heading, no markdown."
        Task.STUDY -> "You make flashcards from a student's own notes. Each card is a question then its answer, one card " +
            "per line, in the form Q: … / A: …. Ask about one fact at a time, and use only what the notes say. " +
            "Answer with cards only, no heading, no markdown."
        Task.DIAGRAM -> "You describe a simple labelled diagram of what a student's notes describe, as shapes. " +
            "Answer with lines only, no markdown."
    }

    /** The question, with the notes laid under it. */
    fun prompt(request: AssistantRequest): String {
        val text = StringBuilder()
        if (request.pageTitle.isNotEmpty()) text.append("Notes titled ${request.pageTitle}.\n\n")
        text.append("The notes:\n${request.notes}\n\n")
        when (request.task) {
            Task.SUMMARY -> text.append("Summarise these notes.")
            Task.EXPLAIN -> text.append(
                if (request.question.isEmpty()) "Explain these notes simply." else "Question: ${request.question}",
            )
            Task.STUDY -> text.append("Make flashcards from these notes.")
            Task.DIAGRAM -> text.append("Draw a labelled diagram of what these notes describe.")
        }
        return text.toString()
    }

    /** Reads a model's plain text back into the lines a page can show. */
    fun parse(text: String, task: Task): List<String> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        // Every task ends up as text: a diagram of shapes needs a page to be drawn on, which this build doesn't do yet,
        // so the words are what it shows rather than silently drawing nothing.
        return lines.map { clean(it) }.filter { it.isNotEmpty() }
    }

    /**
     * Strips the markdown a model reaches for anyway: list markers, bold, and the braces some of them wrap everything
     * in. A summary that arrives as `- **cell wall**` should read as `cell wall`.
     */
    private fun clean(line: String): String {
        var words = line
        for (marker in listOf("- ", "* ", "• ")) if (words.startsWith(marker)) words = words.drop(2)
        words = words.replace("**", "")
        if (words.startsWith("{") && words.endsWith("}")) words = words.drop(1).dropLast(1)
        return words.trim()
    }

    /** The words of the reply, whichever shape the server puts them in. */
    fun reply(data: String, wire: CustomServer.Wire): String {
        val root = runCatching { JSONObject(data) }.getOrNull() ?: return ""
        return if (wire == CustomServer.Wire.ANTHROPIC) {
            val blocks = root.optJSONArray("content") ?: return ""
            (0 until blocks.length()).mapNotNull { blocks.optJSONObject(it)?.stringOrNull("text") }
                .joinToString("\n")
        } else {
            root.optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.stringOrNull("content").orEmpty()
        }
    }

    /** The server's own complaint, when it sends one. Some say it plainly, some name the error, some use `detail`. */
    fun message(data: String): String? {
        val root = runCatching { JSONObject(data) }.getOrNull() ?: return null
        root.optJSONObject("error")?.stringOrNull("message")?.let { return it }
        root.opt("error")?.let { if (it is String) return it }
        root.stringOrNull("message")?.let { return it }
        root.stringOrNull("detail")?.let { return it }
        return null
    }
}
