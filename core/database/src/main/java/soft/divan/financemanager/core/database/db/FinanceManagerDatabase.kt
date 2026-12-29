package soft.divan.financemanager.core.database.db

import androidx.room.AutoMigration
import androidx.room.DeleteColumn
import androidx.room.migration.AutoMigrationSpec
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import soft.divan.financemanager.core.database.dao.AccountDao
import soft.divan.financemanager.core.database.dao.CategoryDao
import soft.divan.financemanager.core.database.dao.CurrencyDao
import soft.divan.financemanager.core.database.dao.FormDraftDao
import soft.divan.financemanager.core.database.dao.OutboxDao
import soft.divan.financemanager.core.database.dao.TransactionDao
import soft.divan.financemanager.core.database.entity.AccountEntity
import soft.divan.financemanager.core.database.entity.CategoryEntity
import soft.divan.financemanager.core.database.entity.CurrencyEntity
import soft.divan.financemanager.core.database.entity.FormDraftEntity
import soft.divan.financemanager.core.database.entity.OutboxEntryEntity
import soft.divan.financemanager.core.database.entity.TransactionEntity
import soft.divan.financemanager.core.database.util.Converters

@Database(
    entities = [
        TransactionEntity::class,
        CategoryEntity::class,
        AccountEntity::class,
        CurrencyEntity::class,
        OutboxEntryEntity::class,
        FormDraftEntity::class
    ],
    // Версия 5: добавлена таблица outbox (очередь исходящих операций).
    // Версия 6: в outbox добавлен targetServerId — адрес ресурса для PUT/DELETE.
    // Версия 7: в outbox добавлен dependencyKey — ссылка на обязательного предшественника.
    // Версия 8: барьер порядка ищет предшественников по entityLocalId — сменились индексы outbox.
    // Версия 9: в outbox добавлен formerDependencyKey — старый счёт переносимой транзакции.
    // Версия 10: из transactions удалён accountServerId — id счёта для запроса берётся из строки счёта.
    autoMigrations = [
        AutoMigration(from = 9, to = 10, spec = RemoveCopiedAccountId::class)
    ],
    // Версия 11: добавлена таблица form_drafts для черновиков форм.
    // Версия 12: валюта денежного ввода хранится отдельно от валюты счёта.
    version = 12,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class FinanceManagerDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun accountDao(): AccountDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun outboxDao(): OutboxDao

    /** Доступ к локальным черновикам форм. */
    abstract fun formDraftDao(): FormDraftDao
}

/** Связь со счётом сохраняется через accountLocalId, серверный id читается из account. */
@DeleteColumn(tableName = "transactions", columnName = "accountServerId")
internal class RemoveCopiedAccountId : AutoMigrationSpec
