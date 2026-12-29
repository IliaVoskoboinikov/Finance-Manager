package soft.divan.financemanager.core.domain.model

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class DemoModeTest {
    @Test
    fun `only the two exact demo packages enable offline mode`() {
        val base = "soft.divan.financemanager"
        assertThat(DemoMode.fromPackage("$base.demo")).isEqualTo(DemoMode.Local)
        assertThat(DemoMode.fromPackage("$base.demo.public")).isEqualTo(DemoMode.Public)
        for (name in listOf(base, "$base.debug", "$base.demo.debug", "$base.demo.public.debug")) {
            assertThat(DemoMode.fromPackage(name)).isEqualTo(DemoMode.Standard)
        }
    }

    @Test
    fun `only public demo restricts writes to USD`() {
        val demo = DemoConfig(DemoMode.Public)
        assertThat(demo.allowsCurrency(CurrencySymbol.USD.id)).isTrue()
        assertThat(demo.allowsCurrency(CurrencySymbol.RUB.id)).isFalse()
        assertThat(demo.allowsCurrency(CurrencySymbol.EUR.id)).isFalse()
        assertThat(demo.allowsCurrency("unknown")).isFalse()
        assertThat(DemoConfig(DemoMode.Local).allowsCurrency(CurrencySymbol.RUB.id)).isTrue()
        assertThat(DemoConfig(DemoMode.Standard).allowsCurrency(CurrencySymbol.EUR.id)).isTrue()
    }
}
