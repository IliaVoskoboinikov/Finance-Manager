package soft.divan.financemanager.feature.auth.impl.presenter.viewModel

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class DemoResetTest {
    @Test
    fun `retry after failure is allowed but accepted request cannot repeat`() {
        val reset = DemoReset()
        reset.request { false }
        assertThat(reset.state.value).isEqualTo(DemoResetState.Failed)
        reset.request { true }
        reset.request { error("Repeated clear") }
        assertThat(reset.state.value).isEqualTo(DemoResetState.Requested)
    }
}
