package org.junit

/**
 * The corner of JUnit the app's tests use, so they can be compiled and run here without the jar. Not shipped: CI runs
 * them under real JUnit 4.
 *
 * The runner is [Runner] at the bottom: it reflects over the classes it's given, runs every `@Test`, and reports.
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class Test(val expected: kotlin.reflect.KClass<out Throwable> = None::class)

class None : Throwable()

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class Before

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class After

object Assert {
    @JvmStatic
    fun fail(message: String?): Nothing = throw AssertionError(message)

    @JvmStatic
    fun assertTrue(condition: Boolean) { if (!condition) throw AssertionError("expected true") }

    @JvmStatic
    fun assertTrue(message: String, condition: Boolean) { if (!condition) throw AssertionError(message) }

    @JvmStatic
    fun assertFalse(condition: Boolean) { if (condition) throw AssertionError("expected false") }

    @JvmStatic
    fun assertFalse(message: String, condition: Boolean) { if (condition) throw AssertionError(message) }

    @JvmStatic
    fun assertEquals(expected: Any?, actual: Any?) {
        if (expected != actual) throw AssertionError("expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertEquals(message: String, expected: Any?, actual: Any?) {
        if (expected != actual) throw AssertionError("$message: expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertEquals(expected: Long, actual: Long) {
        if (expected != actual) throw AssertionError("expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertEquals(expected: Int, actual: Int, message: String) {
        if (expected != actual) throw AssertionError("$message: expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertEquals(message: String, expected: Long, actual: Long) {
        if (expected != actual) throw AssertionError("$message: expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertEquals(expected: Int, actual: Int) {
        if (expected != actual) throw AssertionError("expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertEquals(message: String, expected: Int, actual: Int) {
        if (expected != actual) throw AssertionError("$message: expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertEquals(expected: Double, actual: Double, tolerance: Double) {
        if (Math.abs(expected - actual) > tolerance) throw AssertionError("expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertEquals(message: String, expected: Double, actual: Double, tolerance: Double) {
        if (Math.abs(expected - actual) > tolerance) throw AssertionError("$message: expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertEquals(expected: Float, actual: Float, tolerance: Float) {
        if (Math.abs(expected - actual) > tolerance) throw AssertionError("expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertEquals(message: String, expected: Float, actual: Float, tolerance: Float) {
        if (Math.abs(expected - actual) > tolerance) throw AssertionError("$message: expected <$expected> but was <$actual>")
    }

    @JvmStatic
    fun assertNull(message: String, actual: Any?) { if (actual != null) throw AssertionError(message) }

    @JvmStatic
    fun assertNull(actual: Any?) { if (actual != null) throw AssertionError("expected null but was <$actual>") }

    @JvmStatic
    fun assertNotNull(actual: Any?) { if (actual == null) throw AssertionError("expected not null") }

    @JvmStatic
    fun assertNotNull(message: String, actual: Any?) { if (actual == null) throw AssertionError(message) }
}
