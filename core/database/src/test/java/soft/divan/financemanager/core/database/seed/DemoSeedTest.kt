package soft.divan.financemanager.core.database.seed

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import soft.divan.financemanager.core.database.db.FinanceManagerDatabase
import soft.divan.financemanager.core.database.db.withAppDefaults
import soft.divan.financemanager.core.database.db.withDemoIfEligible
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DemoSeedTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = Clock.fixed(Instant.parse("2026-12-26T14:00:00Z"), ZoneOffset.UTC)

    private fun open(packageName: String) =
        Room.inMemoryDatabaseBuilder(context, FinanceManagerDatabase::class.java)
            .withAppDefaults()
            .withDemoIfEligible(packageName, clock)
            .allowMainThreadQueries()
            .build()

    @Test
    fun `only the isolated demo package receives samples and nothing is queued`() {
        val base = "soft.divan.financemanager"
        val packages = listOf(base, "$base.debug", "$base.demo.debug", "$base.demo", "$base.demo.public")
        packages.forEach { name ->
            val room = open(name)
            try {
                val db = room.openHelper.writableDatabase
                fun count(table: String) = db.query("SELECT COUNT(*) FROM $table").use {
                    it.moveToFirst()
                    it.getInt(0)
                }
                val demo = name == "$base.demo" || name == "$base.demo.public"
                assertThat(count("account")).isEqualTo(if (demo) 1 else 0)
                assertThat(count("currency")).isEqualTo(if (demo) 1 else 0)
                assertThat(count("transactions")).isEqualTo(if (demo) 90 else 0)
                assertThat(count("currency WHERE name != 'USD'")).isZero()
                assertThat(count("account WHERE balance + 0 != 5700")).isZero()
                assertThat(count("categories")).isEqualTo(24)
                assertThat(count("outbox")).isZero()
                assertThat(
                    count(
                        "account a WHERE balance + 0 != (SELECT SUM(CASE WHEN type = 'INCOME' " +
                            "THEN amount ELSE -amount END) FROM transactions " +
                            "WHERE accountLocalId = a.localId)"
                    )
                ).isZero()
            } finally {
                room.close()
            }
        }
    }
}
