package soft.divan.financemanager.feature.auth.impl.presenter.viewModel

import com.yandex.authsdk.YandexAuthException
import com.yandex.authsdk.YandexAuthResult
import com.yandex.authsdk.YandexAuthSdk
import com.yandex.authsdk.YandexAuthToken
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import soft.divan.financemanager.core.auth.domain.model.AuthStatus
import soft.divan.financemanager.core.auth.domain.usecase.GetAuthStatusUseCase
import soft.divan.financemanager.core.domain.error.DomainError
import soft.divan.financemanager.core.domain.repository.AuthRepository
import soft.divan.financemanager.core.domain.result.DomainResult
import soft.divan.financemanager.core.loggingerror.ErrorLogger
import soft.divan.financemanager.feature.auth.impl.R
import soft.divan.financemanager.feature.auth.impl.presenter.model.AuthAction
import soft.divan.financemanager.feature.auth.impl.presenter.model.AuthEvent
import soft.divan.financemanager.feature.auth.impl.presenter.model.AuthUiState
import soft.divan.financemanager.sync.worker.SyncCoordinator

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val authRepository = mockk<AuthRepository>()
    private val getAuthStatusUseCase = mockk<GetAuthStatusUseCase>()
    private val syncCoordinator = mockk<SyncCoordinator>()
    private val yandexAuthSdk = mockk<YandexAuthSdk>(relaxed = true)
    private val errorLogger = mockk<ErrorLogger>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { getAuthStatusUseCase() } returns flowOf(AuthStatus.UNAUTHORIZED)
        coEvery { syncCoordinator.syncAll() } returns true
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = AuthViewModel(
        authRepository = authRepository,
        getAuthStatusUseCase = getAuthStatusUseCase,
        syncCoordinator = syncCoordinator,
        yandexAuthSdk = yandexAuthSdk,
        errorLogger = errorLogger
    )

    private fun success(vm: AuthViewModel) = vm.uiState.value as AuthUiState.Success

    /* ---------- form actions ---------- */

    @Test
    fun `update name and password change form state`() {
        val vm = viewModel()

        vm.onAction(AuthAction.UpdateName("user"))
        vm.onAction(AuthAction.UpdatePassword("secret"))

        assertThat(success(vm).authUi.name).isEqualTo("user")
        assertThat(success(vm).authUi.pass).isEqualTo("secret")
    }

    @Test
    fun `toggle mode switches between login and register`() {
        val vm = viewModel()

        assertThat(success(vm).authUi.isLoginMode).isTrue()
        vm.onAction(AuthAction.ToggleMode)
        assertThat(success(vm).authUi.isLoginMode).isFalse()
    }

    @Test
    fun `dismiss dialogs hides merge and logout dialogs`() {
        val vm = viewModel()
        vm.onAction(AuthAction.OnLogoutClick)
        assertThat(success(vm).showLogoutDialog).isTrue()

        vm.onAction(AuthAction.DismissDialogs)

        assertThat(success(vm).showLogoutDialog).isFalse()
        assertThat(success(vm).showMergeDialog).isFalse()
    }

    /* ---------- auth ---------- */

    @Test
    fun `login success triggers sync and navigates to main`() = runTest {
        coEvery { authRepository.login("user", "secret", shouldMergeData = true) } returns
            DomainResult.Success(Unit)
        val vm = viewModel()
        val events = mutableListOf<AuthEvent>()
        val job = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.onAction(AuthAction.UpdateName("user"))
        vm.onAction(AuthAction.UpdatePassword("secret"))
        vm.onAction(AuthAction.OnAuthClick)

        coVerify(exactly = 1) { syncCoordinator.syncAll() }
        assertThat(events).contains(AuthEvent.NavigateToMain)

        job.cancel()
    }

    @Test
    fun `register is used when login mode is off`() = runTest {
        coEvery { authRepository.register("user", "secret", shouldMergeData = true) } returns
            DomainResult.Success(Unit)
        val vm = viewModel()

        vm.onAction(AuthAction.UpdateName("user"))
        vm.onAction(AuthAction.UpdatePassword("secret"))
        vm.onAction(AuthAction.ToggleMode)
        vm.onAction(AuthAction.OnAuthClick)

        coVerify(exactly = 1) { authRepository.register("user", "secret", shouldMergeData = true) }
    }

    @Test
    fun `guest login success asks about merging data`() = runTest {
        every { getAuthStatusUseCase() } returns flowOf(AuthStatus.GUEST)
        coEvery { authRepository.login(any(), any(), any()) } returns DomainResult.Success(Unit)
        val vm = viewModel()

        vm.onAction(AuthAction.OnAuthClick)

        assertThat(success(vm).showMergeDialog).isTrue()
        coVerify(exactly = 0) { syncCoordinator.syncAll() }
    }

    @Test
    fun `unauthorized error maps to invalid credentials message`() = runTest {
        coEvery { authRepository.login(any(), any(), any()) } returns
            DomainResult.Failure(DomainError.Unauthorized)
        val vm = viewModel()

        vm.onAction(AuthAction.OnAuthClick)

        assertThat(success(vm).errorMessage).isNotNull()
    }

    @Test
    fun `network error and generic error map to their own messages`() = runTest {
        coEvery { authRepository.login(any(), any(), any()) } returns
            DomainResult.Failure(DomainError.NetworkUnavailable)
        val networkVm = viewModel()
        networkVm.onAction(AuthAction.OnAuthClick)
        val networkMessage = success(networkVm).errorMessage

        coEvery { authRepository.login(any(), any(), any()) } returns
            DomainResult.Failure(DomainError.NoData)
        val genericVm = viewModel()
        genericVm.onAction(AuthAction.OnAuthClick)
        val genericMessage = success(genericVm).errorMessage

        assertThat(networkMessage).isNotNull()
        assertThat(genericMessage).isNotNull()
        // разные доменные ошибки дают разные строковые ресурсы
        assertThat(networkMessage).isNotEqualTo(genericMessage)
    }

    @Test
    fun `failed sync still navigates to main with toast`() = runTest {
        coEvery { authRepository.login(any(), any(), any()) } returns DomainResult.Success(Unit)
        coEvery { syncCoordinator.syncAll() } returns false
        val vm = viewModel()
        val events = mutableListOf<AuthEvent>()
        val job = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.onAction(AuthAction.OnAuthClick)

        assertThat(events.filterIsInstance<AuthEvent.ShowToast>())
            .containsExactly(AuthEvent.ShowToast(R.string.auth_sync_failed))
        assertThat(events).contains(AuthEvent.NavigateToMain)

        job.cancel()
    }

    /* ---------- yandex oauth ---------- */

    @Test
    fun `yandex success exchanges token then syncs and navigates`() = runTest {
        coEvery {
            authRepository.loginWithYandex("ya-token", shouldMergeData = true)
        } returns DomainResult.Success(Unit)
        val vm = viewModel()
        val events = mutableListOf<AuthEvent>()
        val job = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.onYandexResult(YandexAuthResult.Success(YandexAuthToken("ya-token", expiresIn = 100L)))

        coVerify(exactly = 1) { authRepository.loginWithYandex("ya-token", shouldMergeData = true) }
        coVerify(exactly = 1) { syncCoordinator.syncAll() }
        assertThat(events).contains(AuthEvent.NavigateToMain)

        job.cancel()
    }

    @Test
    fun `yandex success as guest asks about merging data`() = runTest {
        every { getAuthStatusUseCase() } returns flowOf(AuthStatus.GUEST)
        coEvery { authRepository.loginWithYandex(any(), any()) } returns DomainResult.Success(Unit)
        val vm = viewModel()

        vm.onYandexResult(YandexAuthResult.Success(YandexAuthToken("ya-token", expiresIn = 100L)))

        assertThat(success(vm).showMergeDialog).isTrue()
        coVerify(exactly = 0) { syncCoordinator.syncAll() }
    }

    @Test
    fun `yandex backend failure shows error message`() = runTest {
        coEvery { authRepository.loginWithYandex(any(), any()) } returns
            DomainResult.Failure(DomainError.NetworkUnavailable)
        val vm = viewModel()

        vm.onYandexResult(YandexAuthResult.Success(YandexAuthToken("ya-token", expiresIn = 100L)))

        assertThat(success(vm).errorMessage).isNotNull()
    }

    @Test
    fun `yandex failure result shows error and logs it without calling backend`() = runTest {
        val exception = mockk<YandexAuthException>()
        val vm = viewModel()

        vm.onYandexResult(YandexAuthResult.Failure(exception))

        assertThat(success(vm).errorMessage).isNotNull()
        coVerify(exactly = 0) { authRepository.loginWithYandex(any(), any()) }
        verify(exactly = 1) { errorLogger.recordError(exception, any()) }
    }

    @Test
    fun `yandex cancelled result is a no-op`() = runTest {
        val vm = viewModel()

        vm.onYandexResult(YandexAuthResult.Cancelled)

        assertThat(success(vm).errorMessage).isNull()
        coVerify(exactly = 0) { authRepository.loginWithYandex(any(), any()) }
    }

    /* ---------- merge confirm ---------- */

    /** ViewModel после входа из гостевого режима: открыт диалог слияния данных. */
    private fun viewModelWithMergeDialog(): AuthViewModel {
        every { getAuthStatusUseCase() } returns flowOf(AuthStatus.GUEST)
        coEvery { authRepository.login(any(), any(), any()) } returns DomainResult.Success(Unit)
        return viewModel().apply { onAction(AuthAction.OnAuthClick) }
    }

    @Test
    fun `merge confirm keeps guest data and syncs`() = runTest {
        val vm = viewModelWithMergeDialog()

        vm.onAction(AuthAction.OnMergeConfirm(shouldMerge = true))

        coVerify(exactly = 0) { authRepository.clearUserData() }
        coVerify(exactly = 1) { syncCoordinator.syncAll() }
    }

    @Test
    fun `merge decline clears guest data before sync`() = runTest {
        coEvery { authRepository.clearUserData() } returns DomainResult.Success(Unit)
        val vm = viewModelWithMergeDialog()

        vm.onAction(AuthAction.OnMergeConfirm(shouldMerge = false))

        coVerify(exactly = 1) { authRepository.clearUserData() }
        coVerify(exactly = 1) { syncCoordinator.syncAll() }
    }

    @Test
    fun `merge dialog stays closed while initial sync runs`() = runTest {
        val sync = CompletableDeferred<Boolean>()
        coEvery { syncCoordinator.syncAll() } coAnswers { sync.await() }
        val vm = viewModelWithMergeDialog()

        vm.onAction(AuthAction.OnMergeConfirm(shouldMerge = true))

        assertThat(success(vm).isSyncing).isTrue()
        assertThat(success(vm).showMergeDialog).isFalse()
        sync.complete(true)
    }

    @Test
    fun `repeated merge answer is ignored`() = runTest {
        coEvery { authRepository.clearUserData() } returns DomainResult.Success(Unit)
        val vm = viewModelWithMergeDialog()

        vm.onAction(AuthAction.OnMergeConfirm(shouldMerge = false))
        vm.onAction(AuthAction.OnMergeConfirm(shouldMerge = false))

        coVerify(exactly = 1) { authRepository.clearUserData() }
        coVerify(exactly = 1) { syncCoordinator.syncAll() }
    }

    @Test
    fun `merge answer without the dialog is ignored`() = runTest {
        val vm = viewModel()

        vm.onAction(AuthAction.OnMergeConfirm(shouldMerge = true))

        coVerify(exactly = 0) { syncCoordinator.syncAll() }
    }

    /* ---------- logout / guest ---------- */

    @Test
    fun `logout success resets state to empty form`() = runTest {
        coEvery { authRepository.logout(true) } returns DomainResult.Success(Unit)
        val vm = viewModel()
        vm.onAction(AuthAction.UpdateName("user"))

        vm.onAction(AuthAction.OnLogoutConfirm(shouldClear = true))

        coVerify(exactly = 1) { authRepository.logout(true) }
        assertThat(success(vm).authUi.name).isEmpty()
    }

    @Test
    fun `logout failure restores previous state`() = runTest {
        coEvery { authRepository.logout(false) } returns
            DomainResult.Failure(DomainError.Unknown(null))
        val vm = viewModel()
        vm.onAction(AuthAction.UpdateName("user"))

        vm.onAction(AuthAction.OnLogoutConfirm(shouldClear = false))

        assertThat(success(vm).authUi.name).isEqualTo("user")
    }

    @Test
    fun `guest click navigates to main on success`() = runTest {
        coEvery { authRepository.loginAsGuest() } returns DomainResult.Success(Unit)
        val vm = viewModel()
        val events = mutableListOf<AuthEvent>()
        val job = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.onAction(AuthAction.OnGuestClick)

        assertThat(events).containsExactly(AuthEvent.NavigateToMain)

        job.cancel()
    }

    @Test
    fun `guest click after success is allowed again in case navigation was lost`() = runTest {
        coEvery { authRepository.loginAsGuest() } returns DomainResult.Success(Unit)
        val vm = viewModel()

        vm.onAction(AuthAction.OnGuestClick)
        vm.onAction(AuthAction.OnGuestClick)

        coVerify(exactly = 2) { authRepository.loginAsGuest() }
    }

    @Test
    fun `sign in actions are ignored during initial sync`() = runTest {
        val sync = CompletableDeferred<Boolean>()
        coEvery { syncCoordinator.syncAll() } coAnswers { sync.await() }
        val vm = viewModelWithMergeDialog()
        vm.onAction(AuthAction.OnMergeConfirm(shouldMerge = true))

        vm.onAction(AuthAction.OnGuestClick)
        vm.onAction(AuthAction.OnAuthClick)
        vm.onYandexResult(YandexAuthResult.Success(YandexAuthToken("ya-token", expiresIn = 100L)))

        coVerify(exactly = 0) { authRepository.loginAsGuest() }
        coVerify(exactly = 1) { authRepository.login(any(), any(), any()) }
        coVerify(exactly = 0) { authRepository.loginWithYandex(any(), any()) }
        sync.complete(true)
    }

    @Test
    fun `merge decline marks sync as started before clearing data`() = runTest {
        val clearing = CompletableDeferred<DomainResult<Unit>>()
        coEvery { authRepository.clearUserData() } coAnswers { clearing.await() }
        val vm = viewModelWithMergeDialog()

        vm.onAction(AuthAction.OnMergeConfirm(shouldMerge = false))

        assertThat(success(vm).isSyncing).isTrue()
        clearing.complete(DomainResult.Success(Unit))
    }

    @Test
    fun `guest click while sign in is running is ignored`() = runTest {
        val login = CompletableDeferred<DomainResult<Unit>>()
        coEvery { authRepository.loginAsGuest() } coAnswers { login.await() }
        val vm = viewModel()

        vm.onAction(AuthAction.OnGuestClick)
        vm.onAction(AuthAction.OnGuestClick)
        login.complete(DomainResult.Success(Unit))

        coVerify(exactly = 1) { authRepository.loginAsGuest() }
    }

    @Test
    fun `sign in and yandex result are ignored while guest sign in is running`() = runTest {
        val login = CompletableDeferred<DomainResult<Unit>>()
        coEvery { authRepository.loginAsGuest() } coAnswers { login.await() }
        val vm = viewModel()

        vm.onAction(AuthAction.OnGuestClick)
        vm.onAction(AuthAction.OnAuthClick)
        vm.onYandexResult(YandexAuthResult.Success(YandexAuthToken("ya-token", expiresIn = 100L)))
        login.complete(DomainResult.Success(Unit))

        coVerify(exactly = 0) { authRepository.login(any(), any(), any()) }
        coVerify(exactly = 0) { authRepository.loginWithYandex(any(), any()) }
    }

    @Test
    fun `guest click is retried after a failure`() = runTest {
        coEvery { authRepository.loginAsGuest() } returns
            DomainResult.Failure(DomainError.Unknown(null))
        val vm = viewModel()

        vm.onAction(AuthAction.OnGuestClick)
        vm.onAction(AuthAction.OnGuestClick)

        coVerify(exactly = 2) { authRepository.loginAsGuest() }
    }

    @Test
    fun `guest click failure allows retry and clears error after success`() = runTest {
        coEvery { authRepository.loginAsGuest() } returns
            DomainResult.Failure(DomainError.NetworkUnavailable) andThen DomainResult.Success(Unit)
        val vm = viewModel()
        val events = mutableListOf<AuthEvent>()
        val job = launch(UnconfinedTestDispatcher()) { vm.eventFlow.collect { events += it } }

        vm.onAction(AuthAction.OnGuestClick)

        assertThat(events).isEmpty()
        assertThat(success(vm).errorMessage).isEqualTo(R.string.auth_error_failed)
        vm.onAction(AuthAction.OnGuestClick)
        assertThat(success(vm).errorMessage).isNull()
        assertThat(events).containsExactly(AuthEvent.NavigateToMain)

        job.cancel()
    }
}
