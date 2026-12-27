package soft.divan.financemanager.feature.auth.impl.presenter.viewModel

import android.content.Context
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.Assert.assertThrows
import soft.divan.financemanager.feature.auth.impl.presenter.screen.resetDemo
import org.junit.Test

class DemoResetTest {
    @Test
    fun `ordinary application cannot request demo reset`() {
        val context = mockk<Context>()
        every { context.packageName } returns "soft.divan.financemanager"
        assertThrows(IllegalStateException::class.java) { context.resetDemo() }
    }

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
