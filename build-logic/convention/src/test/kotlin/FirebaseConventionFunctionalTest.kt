import org.gradle.testkit.runner.GradleRunner
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FirebaseConventionFunctionalTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `regular app applies both plugins by default`() = verifyPlugins(null, true)

    @Test
    fun `explicit false keeps both plugins`() = verifyPlugins("false", true)

    @Test
    fun `only lowercase true skips both plugins`() = verifyPlugins("true", false)

    @Test
    fun `uppercase TRUE keeps both plugins`() = verifyPlugins("TRUE", true)

    private fun verifyPlugins(flag: String?, expected: Boolean) {
        val root = temp.root
        root.resolve("settings.gradle").writeText("rootProject.name = 'fixture'")
        root.resolve("gradle.properties").writeText("android.builtInKotlin=false\nandroid.newDsl=false")
        val catalog = requireNotNull(javaClass.getResource("/libs.versions.toml"))
        root.resolve("gradle").mkdir()
        root.resolve("gradle/libs.versions.toml").writeText(catalog.readText())
        root.resolve("build.gradle").writeText(
            """
            plugins {
                id 'com.android.application'
                id 'soft.divan.firebase'
            }
            android {
                namespace 'test.fixture'
                compileSdk = ${Const.COMPILE_SKD}
            }
            assert pluginManager.hasPlugin('com.google.gms.google-services') == $expected
            assert pluginManager.hasPlugin('com.google.firebase.crashlytics') == $expected
            """.trimIndent()
        )
        val args = listOfNotNull("help", "--offline", flag?.let { "-PofflineDemo=$it" })
        GradleRunner.create()
            .withProjectDir(root)
            .withPluginClasspath()
            .withArguments(args)
            .build()
    }
}
