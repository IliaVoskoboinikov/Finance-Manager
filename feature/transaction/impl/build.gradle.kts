plugins {
    alias(libs.plugins.soft.divan.feature.impl)
}

// Время в JVM-тестах фиксировано в зоне с переходом на летнее время.
tasks.withType<Test>().configureEach {
    systemProperty("user.timezone", "Europe/Berlin")
}

dependencies {
    implementation(projects.feature.transaction.api)
    implementation(projects.core.domain)
    implementation(projects.core.data)
    implementation(projects.core.uikit)
    implementation(projects.feature.account.api)
    implementation(projects.feature.haptics.api)
    implementation(projects.feature.sounds.api)
}
