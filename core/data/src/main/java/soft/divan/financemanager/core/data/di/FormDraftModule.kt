package soft.divan.financemanager.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import soft.divan.financemanager.core.data.repository.FormDraftRepositoryImpl
import soft.divan.financemanager.core.domain.repository.FormDraftRepository

/** Привязывает хранилище черновика к жизненному циклу одной формы. */
@Module
@InstallIn(ViewModelComponent::class)
interface FormDraftModule {
    /** Предоставляет изолированное хранилище черновика для ViewModel. */
    @Binds
    fun bindFormDraftRepository(impl: FormDraftRepositoryImpl): FormDraftRepository
}
