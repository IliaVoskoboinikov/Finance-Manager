package soft.divan.financemanager.feature.auth.impl.presenter.viewModel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

internal enum class DemoResetState { Ready, Requested, Failed }

/** После принятого запроса Android завершит процесс. Отказ позволяет повторить попытку. */
internal class DemoReset {
    private val current = MutableStateFlow(DemoResetState.Ready)
    val state = current.asStateFlow()

    fun request(clear: () -> Boolean) {
        if (current.getAndUpdate { DemoResetState.Requested } == DemoResetState.Requested) return
        if (!clear()) current.value = DemoResetState.Failed
    }
}
