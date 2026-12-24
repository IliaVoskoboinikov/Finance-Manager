package soft.divan.financemanager.core.database.db

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import soft.divan.financemanager.core.database.holder.DatabaseFiles
import soft.divan.financemanager.core.database.seed.SeedDatabaseCallback

/** Сборщик базы приложения. */
typealias DatabaseBuilder = RoomDatabase.Builder<FinanceManagerDatabase>

/**
 * Общая настройка сборщика базы — для рабочей базы (SQLCipher) и тестовых баз, которые её
 * имитируют. Чистым in-memory базам для тестов DAO она не нужна: им нужны пустые таблицы.
 *
 * - засев справочника категорий: при создании файла и после деструктивного отката
 *   ([SeedDatabaseCallback]);
 * - миграции черновиков с версии 10 на 12;
 * - до релиза — деструктивный откат для версий без пути миграции (FM-107).
 */
fun DatabaseBuilder.withAppDefaults(): DatabaseBuilder = apply {
    addCallback(SeedDatabaseCallback())
    addMigrations(FormDraftMigration, DraftMoneyCurrencyMigration)
    fallbackToDestructiveMigration(dropAllTables = true)
}

/**
 * Сборщик файла базы приложения: имя файла и [withAppDefaults]. Рабочая фабрика добавляет к нему
 * только шифрование, тестовые берут его как есть — так рецепт рабочей базы один, и тесты на
 * обычном SQLite проверяют его целиком.
 */
fun appDatabaseBuilder(context: Context): DatabaseBuilder =
    Room.databaseBuilder(context, FinanceManagerDatabase::class.java, DatabaseFiles.NAME)
        .withAppDefaults()
