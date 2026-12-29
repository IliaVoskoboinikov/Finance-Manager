package soft.divan.financemanager.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import dagger.Module
import soft.divan.financemanager.core.domain.model.DemoConfig
import soft.divan.financemanager.core.domain.model.DemoMode
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import soft.divan.financemanager.core.data.api.AccountApiService
import soft.divan.financemanager.core.data.api.CategoryApiService
import soft.divan.financemanager.core.data.api.TransactionApiService
import soft.divan.financemanager.core.data.source.CurrencyLocalDataSource
import soft.divan.financemanager.core.data.source.impl.CurrencyLocalDataSourceImpl
import soft.divan.financemanager.core.database.holder.DatabaseHolder
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataProviderModule {

    /** Передаёт единый режим установки репозиториям и экрану счёта. */
    @Provides
    @Singleton
    fun provideDemoConfig(@ApplicationContext context: Context): DemoConfig =
        DemoConfig(DemoMode.fromPackage(context.packageName))

    private val Context.dataStore by preferencesDataStore("currency_dataStore")

    @Provides
    @Singleton
    @CurrencyDataStore
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.dataStore

    @Provides
    @Singleton
    fun provideCurrencyLocalDataSource(
        @CurrencyDataStore dataStore: DataStore<Preferences>,
        holder: DatabaseHolder
    ): CurrencyLocalDataSource =
        CurrencyLocalDataSourceImpl(dataStore, holder)

    @Provides
    @Singleton
    fun provideAccountApi(retrofit: Retrofit): AccountApiService =
        retrofit.create(AccountApiService::class.java)

    @Provides
    @Singleton
    fun provideTransactionApi(retrofit: Retrofit): TransactionApiService =
        retrofit.create(TransactionApiService::class.java)

    @Provides
    @Singleton
    fun provideCategoryApi(retrofit: Retrofit): CategoryApiService =
        retrofit.create(CategoryApiService::class.java)
}
