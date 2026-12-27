package soft.divan.financemanager.feature.auth.impl.presenter.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.github.skydoves.navgraph.annotations.NavDestination
import com.github.skydoves.navgraph.annotations.NavEdge
import com.github.skydoves.navgraph.annotations.NavPreview
import soft.divan.financemanager.core.auth.domain.model.AuthStatus
import soft.divan.financemanager.feature.auth.api.ProfileAuthKey
import soft.divan.financemanager.feature.auth.api.ProfileKey
import soft.divan.financemanager.feature.auth.impl.presenter.model.AuthAction
import soft.divan.financemanager.feature.auth.impl.presenter.model.AuthUiState
import soft.divan.financemanager.feature.auth.impl.presenter.viewModel.AuthViewModel

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import soft.divan.financemanager.feature.auth.impl.R
import soft.divan.financemanager.feature.auth.impl.presenter.model.ProfileActions
import soft.divan.financemanager.feature.auth.impl.presenter.screen.components.LogoutDialog
import soft.divan.financemanager.uikit.components.ErrorContent
import soft.divan.financemanager.uikit.components.LoadingProgressBar
import soft.divan.financemanager.uikit.components.TopBar
import soft.divan.financemanager.uikit.model.TopBarModel
import soft.divan.financemanager.uikit.theme.FinanceManagerTheme

/**
 * Превью экрана профиля для карты навигации ([ProfileKey]).
 *
 * Рендерит DI-free [ProfileContent] в состоянии авторизованного пользователя — сам
 * [ProfileScreen] тянет [AuthViewModel] через Hilt и в headless-рендере не поднимается.
 */
@NavPreview(route = ProfileKey::class, primary = true)
@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
private fun ProfileScreenPreview() {
    FinanceManagerTheme {
        ProfileContent(
            uiState = AuthUiState.Success(),
            authStatus = AuthStatus.AUTHORIZED,
            actions = ProfileActions()
        )
    }
}

@NavDestination(route = ProfileKey::class)
@NavEdge(to = ProfileAuthKey::class, label = "сменить аккаунт")
@Composable
fun ProfileScreen(
    onNavigateToAuth: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    if (context.isOfflineDemo) {
        val resetModel = viewModel.demoReset
        val resetState by resetModel.state.collectAsStateWithLifecycle()
        DemoContent(
            onClick = { resetModel.request { context.resetDemo() } },
            reset = true,
            resetState = resetState
        )
        return
    }
    val authStatus by viewModel.authStatus.collectAsStateWithLifecycle(
        initialValue = AuthStatus.UNAUTHORIZED
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    ProfileContent(
        uiState = uiState,
        authStatus = authStatus,
        actions = ProfileActions(
            onNavigateToAuth = onNavigateToAuth,
            onLogoutClick = { viewModel.onAction(AuthAction.OnLogoutClick) },
            onLogoutConfirm = { viewModel.onAction(AuthAction.OnLogoutConfirm(it)) },
            onDismissDialogs = { viewModel.onAction(AuthAction.DismissDialogs) }
        )
    )
}

@Composable
fun ProfileContent(
    uiState: AuthUiState,
    authStatus: AuthStatus,
    actions: ProfileActions,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopBar(
                topBar = TopBarModel(
                    title = R.string.profile_title,
                    navigationIcon = null,
                    navigationIconClick = {}
                )
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (uiState) {
                is AuthUiState.Loading -> LoadingProgressBar()

                is AuthUiState.Error -> ErrorContent(onClick = { /* retry? */ })

                is AuthUiState.Success -> ProfileSuccessContent(
                    content = uiState,
                    authStatus = authStatus,
                    actions = actions
                )
            }
        }
    }
}

@Composable
private fun ProfileSuccessContent(
    content: AuthUiState.Success,
    authStatus: AuthStatus,
    actions: ProfileActions
) {
    if (content.showLogoutDialog) {
        LogoutDialog(onConfirm = actions.onLogoutConfirm, onDismiss = actions.onDismissDialogs)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        ProfileInfo(authStatus = authStatus, actions = actions)
    }
}

@Composable
private fun ColumnScope.ProfileInfo(authStatus: AuthStatus, actions: ProfileActions) {
    when (authStatus) {
        AuthStatus.GUEST -> {
            Text(text = stringResource(R.string.profile_guest_message))
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = actions.onNavigateToAuth,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_sign_in_register))
            }
        }

        AuthStatus.AUTHORIZED -> {
            Text(text = stringResource(R.string.profile_authorized_message))
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = actions.onLogoutClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text(stringResource(R.string.profile_logout))
            }
        }

        else -> {
            Button(
                onClick = actions.onNavigateToAuth,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.profile_sign_in_register))
            }
        }
    }
}
