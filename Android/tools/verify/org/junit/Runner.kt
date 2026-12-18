package org.junit

/** Runs the `@Test` methods of the classes named on the command line, as JUnit would, and reports. */
object Runner {
    @JvmStatic
    fun main(args: Array<String>) {
        var passed = 0
        var failed = 0
        for (name in args) {
            val type = Class.forName(name)
            for (method in type.declaredMethods.sortedBy { it.name }) {
                val annotation = method.getAnnotation(Test::class.java) ?: continue
                val instance = type.getDeclaredConstructor().newInstance()
                val expected = annotation.expected.java
                val wanted = if (expected == None::class.java) null else expected
                val outcome = runCatching { method.invoke(instance) }
                val error = outcome.exceptionOrNull()?.let { cause ->
                    generateSequence(cause) { it.cause }.last()
                }
                when {
                    wanted == null && error == null -> { passed++; println("ok   ${type.simpleName}.${method.name}") }
                    wanted != null && wanted.isInstance(error) -> { passed++; println("ok   ${type.simpleName}.${method.name} (threw ${wanted.simpleName})") }
                    wanted != null -> {
                        failed++
                        println("FAIL ${type.simpleName}.${method.name}: expected ${wanted.simpleName}, got $error")
                    }
                    else -> {
                        failed++
                        println("FAIL ${type.simpleName}.${method.name}: $error")
                    }
                }
            }
        }
        println()
        println(if (failed == 0) "$passed passed" else "$passed passed, $failed failed")
        if (failed != 0) kotlin.system.exitProcess(1)
    }
}
