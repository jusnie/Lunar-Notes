package org.json

/**
 * A stand-in for the parts of Android's `org.json` the notebook format uses, written in Kotlin so it can be compiled on
 * a machine with no Android SDK. Used only to verify the core; the app uses Android's own implementation.
 */
class JSONObject {
    private val map = LinkedHashMap<String, Any?>()

    constructor()

    constructor(source: String) {
        val parsed = Reader(source).parse()
        require(parsed is JSONObject) { "not an object" }
        map.putAll(parsed.map)
    }

    fun put(key: String, value: Any?): JSONObject {
        map[key] = value
        return this
    }

    fun get(key: String): Any = map[key] ?: throw RuntimeException("no key $key")

    fun opt(key: String): Any? = map[key]

    fun has(key: String): Boolean = map.containsKey(key)

    fun keys(): Set<String> = LinkedHashSet(map.keys)

    fun length(): Int = map.size

    fun optJSONObject(key: String): JSONObject? = map[key] as? JSONObject

    fun optJSONArray(key: String): JSONArray? = map[key] as? JSONArray

    fun optString(key: String): String = optString(key, "")

    fun optString(key: String, fallback: String): String {
        val value = map[key] ?: return fallback
        return if (value === NULL) fallback else value.toString()
    }

    fun optDouble(key: String): Double = (map[key] as? Number)?.toDouble() ?: Double.NaN

    fun optInt(key: String): Int = (map[key] as? Number)?.toInt() ?: 0

    fun optInt(key: String, fallback: Int): Int = (map[key] as? Number)?.toInt() ?: fallback

    fun optLong(key: String, fallback: Long): Long = (map[key] as? Number)?.toLong() ?: fallback

    fun getJSONArray(key: String): JSONArray = map[key] as JSONArray

    fun getJSONObject(key: String): JSONObject = map[key] as JSONObject

    fun isNull(key: String): Boolean = map[key] == null || map[key] === NULL

    fun optBoolean(key: String): Boolean = (map[key] as? Boolean) ?: false

    override fun toString(): String {
        val out = StringBuilder("{")
        var first = true
        for ((key, value) in map) {
            if (!first) out.append(",")
            first = false
            out.append(quote(key)).append(":").append(stringify(value))
        }
        return out.append("}").toString()
    }

    companion object {
        val NULL: Any = Any()

        fun stringify(value: Any?): String = when {
            value == null || value === NULL -> "null"
            value is String -> quote(value)
            value is JSONObject || value is JSONArray -> value.toString()
            value is Double || value is Float -> {
                val number = (value as Number).toDouble()
                if (number == Math.rint(number) && !number.isInfinite()) number.toLong().toString() else number.toString()
            }
            else -> value.toString()
        }

        fun quote(text: String): String {
            val out = StringBuilder("\"")
            for (character in text) {
                when (character) {
                    '"' -> out.append("\\\"")
                    '\\' -> out.append("\\\\")
                    '\n' -> out.append("\\n")
                    '\r' -> out.append("\\r")
                    '\t' -> out.append("\\t")
                    else -> out.append(character)
                }
            }
            return out.append("\"").toString()
        }
    }

    /** Just enough of a JSON reader for the tests. */
    private class Reader(private val source: String) {
        private var index = 0

        fun parse(): Any? {
            val value = value()
            skipSpace()
            require(index == source.length) { "trailing input at $index" }
            return value
        }

        private fun skipSpace() {
            while (index < source.length && source[index].isWhitespace()) index++
        }

        private fun value(): Any? {
            skipSpace()
            return when (source[index]) {
                '{' -> obj()
                '[' -> array()
                '"' -> string()
                else -> when {
                    source.startsWith("true", index) -> { index += 4; true }
                    source.startsWith("false", index) -> { index += 5; false }
                    source.startsWith("null", index) -> { index += 4; NULL }
                    else -> number()
                }
            }
        }

        private fun number(): Any {
            val start = index
            while (index < source.length && "-+.eE0123456789".indexOf(source[index]) >= 0) index++
            require(start != index) { "bad value at $index" }
            val text = source.substring(start, index)
            return if (text.any { it == '.' || it == 'e' || it == 'E' }) text.toDouble() else {
                val whole = text.toLong()
                if (whole in Int.MIN_VALUE..Int.MAX_VALUE) whole.toInt() else whole
            }
        }

        private fun obj(): JSONObject {
            val result = JSONObject()
            index++
            skipSpace()
            if (source[index] == '}') { index++; return result }
            while (true) {
                skipSpace()
                val key = string()
                skipSpace()
                require(source[index] == ':') { "expected : at $index" }
                index++
                result.map[key] = value()
                skipSpace()
                when (source[index]) {
                    ',' -> index++
                    '}' -> { index++; return result }
                    else -> throw RuntimeException("expected , or } at $index")
                }
            }
        }

        private fun array(): JSONArray {
            val result = JSONArray()
            index++
            skipSpace()
            if (source[index] == ']') { index++; return result }
            while (true) {
                result.put(value())
                skipSpace()
                when (source[index]) {
                    ',' -> index++
                    ']' -> { index++; return result }
                    else -> throw RuntimeException("expected , or ] at $index")
                }
            }
        }

        private fun string(): String {
            require(source[index] == '"') { "expected string at $index" }
            index++
            val out = StringBuilder()
            while (true) {
                val character = source[index++]
                if (character == '"') return out.toString()
                if (character == '\\') {
                    when (val escape = source[index++]) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        '/' -> out.append('/')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            out.append(source.substring(index, index + 4).toInt(16).toChar())
                            index += 4
                        }
                        else -> throw RuntimeException("bad escape $escape")
                    }
                } else {
                    out.append(character)
                }
            }
        }
    }
}

/** A stand-in for Android's `org.json` array. Used only to verify the core. */
class JSONArray {
    private val list = ArrayList<Any?>()

    constructor(collection: Collection<*>) {
        list.addAll(collection)
    }

    constructor()

    fun put(value: Any?): JSONArray {
        list.add(value)
        return this
    }

    fun get(index: Int): Any = list[index] ?: throw RuntimeException("null at $index")

    fun getJSONObject(index: Int): JSONObject = list[index] as JSONObject

    fun getJSONArray(index: Int): JSONArray = list[index] as JSONArray

    fun optJSONObject(index: Int): JSONObject? = list[index] as? JSONObject

    fun opt(index: Int): Any? = if (index in list.indices) list[index] else null

    fun isNull(index: Int): Boolean = index !in list.indices || list[index] == null || list[index] === JSONObject.NULL

    fun optString(index: Int): String {
        if (index !in list.indices) return ""
        val value = list[index] ?: return ""
        return if (value === JSONObject.NULL) "" else value.toString()
    }

    fun length(): Int = list.size

    override fun toString(): String {
        val out = StringBuilder("[")
        for (index in list.indices) {
            if (index > 0) out.append(",")
            out.append(JSONObject.stringify(list[index]))
        }
        return out.append("]").toString()
    }
}
