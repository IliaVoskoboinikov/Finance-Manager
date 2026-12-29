package soft.divan.financemanager.feature.auth.impl.presenter.screen

import soft.divan.financemanager.core.domain.model.DemoMode
import soft.divan.financemanager.feature.auth.impl.presenter.viewModel.DemoResetState
import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import soft.divan.financemanager.feature.auth.impl.R
import soft.divan.financemanager.uikit.theme.FinanceManagerTheme

internal val Context.isOfflineDemo: Boolean
    get() = DemoMode.fromPackage(packageName).isOffline

internal fun Context.resetDemo(): Boolean {
    check(isOfflineDemo)
    return try {
        getSystemService(ActivityManager::class.java)?.clearApplicationUserData() == true
    } catch (_: SecurityException) {
        false
    }
}

@Composable
internal fun DemoContent(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    reset: Boolean = false,
    resetState: DemoResetState = DemoResetState.Ready,
    loading: Boolean = false,
    loginFailed: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxSize(),
        color = colors.background,
        contentColor = colors.onBackground
    ) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.demo_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(if (reset) R.string.demo_reset_hint else R.string.demo_hint))
            if (loginFailed) {
                Text(stringResource(R.string.auth_error_failed), color = MaterialTheme.colorScheme.error)
            }
            if (resetState == DemoResetState.Failed) {
                Text(stringResource(R.string.demo_reset_error), color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = onClick,
                enabled = !loading && resetState != DemoResetState.Requested,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.inverseSurface,
                    contentColor = colors.inverseOnSurface
                )
            ) {
                Text(stringResource(if (reset) R.string.demo_reset else R.string.demo_start))
            }
        }
    }
}

@Preview
@Composable
private fun DemoPreview() {
    FinanceManagerTheme { DemoContent(onClick = {}) }
}

@Preview(fontScale = 1.5f)
@Composable
private fun ResetDemoPreview() {
    FinanceManagerTheme(darkTheme = true) { DemoContent(onClick = {}, reset = true) }
}
