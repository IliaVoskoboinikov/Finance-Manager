package soft.divan.financemanager.core.loggingerror

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class FatalErrorHandlerTest {

    @Test
    fun `delegates once with original thread and sanitized chain`() {
        val events = mutableListOf<Pair<Thread, Throwable>>()
        val handler = FatalErrorHandler { thread, error -> events.add(thread to error) }
        val original = IllegalStateException("user@example.org", NumberFormatException("123.45"))
        original.addSuppressed(IllegalArgumentException("token"))

        handler.uncaughtException(Thread.currentThread(), original)

        val (thread, error) = events.single()
        assertThat(thread).isSameAs(Thread.currentThread())
        assertThat(error.message).isEqualTo(original.javaClass.name)
        assertThat(error.stackTrace).isEqualTo(original.stackTrace)
        assertThat(error.cause?.message).isEqualTo(NumberFormatException::class.java.name)
        assertThat(error.suppressed).isEmpty()
    }

    @Test
    fun `delegates safe fallback when reading the cause fails`() {
        val events = mutableListOf<Throwable>()
        val handler = FatalErrorHandler { _, error -> events.add(error) }
        val original = object : RuntimeException("secret") {
            override val cause: Throwable get() = error("private")
        }

        handler.uncaughtException(Thread.currentThread(), original)

        val error = events.single()
        assertThat(error.message).isEqualTo("Fatal error")
        assertThat(error.cause).isNull()
    }
}
