package soft.divan.financemanager.core.domain.model

/** Режим определяется точным идентификатором установленного пакета. */
enum class DemoMode {
    Standard,
    Local,
    Public;

    val isOffline: Boolean get() = this != Standard

    companion object {
        /** Разрешает демо только для двух известных пакетов. Остальные получают Standard. */
        fun fromPackage(packageName: String): DemoMode = when (packageName) {
            "soft.divan.financemanager.demo" -> Local
            "soft.divan.financemanager.demo.public" -> Public
            else -> Standard
        }
    }
}

/** Конфигурация текущей установки. */
class DemoConfig(val mode: DemoMode) {
    /** Ограничивает записи долларами только в публичном демо. */
    fun allowsCurrency(currencyId: String): Boolean =
        mode != DemoMode.Public || currencyId == CurrencySymbol.USD.id
}
