package soft.divan.financemanager.core.database.db

import soft.divan.financemanager.core.database.holder.DatabaseFiles
import androidx.room.Room
import java.time.Clock
import soft.divan.financemanager.core.database.seed.DemoSeed
import android.content.Context
import androidx.room.RoomDatabase
import soft.divan.financemanager.core.database.seed.SeedDatabaseCallback

/** Сборщик базы приложения. */
typealias DatabaseBuilder = RoomDatabase.Builder<FinanceManagerDatabase>

/**
 * Общая настройка сборщика базы — для рабочей базы (SQLCipher) и тестовых баз, которые её
 * имитируют. Чистым in-memory базам для тестов DAO она не нужна: им нужны пустые таблицы.
 *
 * При отсутствии пути миграции файл сохраняется. Открытие завершится ошибкой.
 */
fun DatabaseBuilder.withAppDefaults(): DatabaseBuilder = apply {
    addCallback(SeedDatabaseCallback())
    addMigrations(FormDraftMigration, DraftMoneyCurrencyMigration)
}

/**
 * Сборщик файла базы приложения: имя файла и [withAppDefaults]. Рабочая фабрика добавляет к нему
 * только шифрование, тестовые берут его как есть — так рецепт рабочей базы один, и тесты на
 * обычном SQLite проверяют его целиком.
 */
fun appDatabaseBuilder(context: Context): DatabaseBuilder =
    Room.databaseBuilder(context, FinanceManagerDatabase::class.java, DatabaseFiles.NAME)
        .withAppDefaults()
        .withDemoIfEligible(context.packageName, Clock.systemUTC())

internal fun DatabaseBuilder.withDemoIfEligible(
    packageName: String,
    clock: Clock
): DatabaseBuilder = apply {
    if (packageName == "soft.divan.financemanager.demo" ||
        packageName == "soft.divan.financemanager.demo.public"
    ) {
        addCallback(DemoSeed(clock))
    }
}
