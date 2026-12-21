package soft.divan.financemanager.core.loggingerror

import soft.divan.financemanager.core.logging_error.BuildConfig

/**
 * Вызывается в начале Application.onCreate после инициализации Firebase через ContentProvider.
 * В release передаёт предыдущему обработчику необработанные исключения без исходного текста.
 */
fun installFatalErrorRedaction() {
    if (BuildConfig.DEBUG) return
    val previous = Thread.getDefaultUncaughtExceptionHandler() ?: return
    if (previous !is FatalErrorHandler) {
        Thread.setDefaultUncaughtExceptionHandler(FatalErrorHandler(previous))
    }
}

internal class FatalErrorHandler(
    private val previous: Thread.UncaughtExceptionHandler
) : Thread.UncaughtExceptionHandler {
    // Готовим заранее на случай нехватки памяти при копировании стека.
    private val fallback = RedactedException("Fatal error", cause = null)

    override fun uncaughtException(thread: Thread, error: Throwable) {
        val safe = runCatching { error.redacted() }.getOrDefault(fallback)
        // Завершение процесса и запись fatal остаются у прежней цепочки обработчиков.
        previous.uncaughtException(thread, safe)
    }
}
