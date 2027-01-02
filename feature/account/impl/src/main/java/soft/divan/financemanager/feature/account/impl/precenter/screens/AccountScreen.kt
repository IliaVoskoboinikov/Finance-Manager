package soft.divan.financemanager.feature.account.impl.precenter.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.skydoves.navgraph.annotations.NavDestination
import com.github.skydoves.navgraph.annotations.NavPreview
import soft.divan.financemanager.core.domain.model.CurrencySymbol
import soft.divan.financemanager.feature.account.api.AccountKey
import soft.divan.financemanager.feature.account.impl.R
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountActions
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountEvent
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountMode
import soft.divan.financemanager.feature.account.impl.precenter.model.AccountUiState
import soft.divan.financemanager.feature.account.impl.precenter.model.mockAccountUiStateSuccess
import soft.divan.financemanager.feature.account.impl.precenter.viewModel.AccountViewModel
import soft.divan.financemanager.uikit.components.ContentTextListItem
import soft.divan.financemanager.uikit.components.MoneyCurrencyNotice
import soft.divan.financemanager.uikit.components.DeleteButton
import soft.divan.financemanager.uikit.components.ErrorContent
import soft.divan.financemanager.uikit.components.FMDriver
import soft.divan.financemanager.uikit.components.ListItem
import soft.divan.financemanager.uikit.components.LoadingProgressBar
import soft.divan.financemanager.uikit.components.SaveButton
import soft.divan.financemanager.uikit.components.TopBar
import soft.divan.financemanager.uikit.icons.Arrow
import soft.divan.financemanager.uikit.icons.ArrowConfirm
import soft.divan.financemanager.uikit.icons.Cross
import soft.divan.financemanager.uikit.icons.MdiDollar
import soft.divan.financemanager.uikit.icons.MdiEuro
import soft.divan.financemanager.uikit.icons.MdiRuble
import soft.divan.financemanager.uikit.icons.RoundCross
import soft.divan.financemanager.uikit.model.TopBarModel
import soft.divan.financemanager.uikit.theme.FinanceManagerTheme

@NavPreview(route = AccountKey::class, primary = true)
@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF)
@Composable
private fun AccountScreenPreview() {
    FinanceManagerTheme {
        AccountContent(
            uiState = mockAccountUiStateSuccess,
            accountId = null,
            actions = AccountActions(
                onNavigateBack = { },
                onUpdateName = { },
                onUpdateBalance = { },
                onUpdateCurrency = { },
                onSave = { },
                onConfirmCurrency = { },
                onDelete = { },
                onRetry = { }
            ),
            snackbarHostState = remember { SnackbarHostState() }
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewCurrencySheet() {
    FinanceManagerTheme {
        CurrencySheetContent({}, {})
    }
}

@NavDestination(route = AccountKey::class)
@Composable
fun AccountScreenScreen(
    accountId: String?,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel =
        hiltViewModel<AccountViewModel, AccountViewModel.Factory> { factory ->
            factory.create(accountId = accountId)
        },
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)

    LaunchedEffect(viewModel) {
        viewModel.loadAccount()
        viewModel.eventFlow.collect { event ->
            when (event) {
                is AccountEvent.Saved -> currentOnNavigateBack()

                is AccountEvent.ShowError -> snackbarHostState.showSnackbar(
                    message = resources.getString(event.messageRes),
                    withDismissAction = true
                )

                AccountEvent.Deleted -> currentOnNavigateBack()
            }
        }
    }

    AccountContent(
        modifier = modifier,
        uiState = uiState,
        accountId = accountId,
        actions = AccountActions(
            onNavigateBack = onNavigateBack,
            onUpdateName = viewModel::updateName,
            onUpdateBalance = viewModel::onBalanceInputChanged,
            onUpdateCurrency = viewModel::updateCurrency,
            onSave = viewModel::createAccount,
            onConfirmCurrency = viewModel::confirmCurrencyChange,
            onDelete = viewModel::delete,
            onRetry = viewModel::loadAccount
        ),
        snackbarHostState = snackbarHostState
    )
}

@Composable
fun AccountContent(
    uiState: AccountUiState,
    accountId: String?,
    actions: AccountActions,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopBar(
                topBar = TopBarModel(
                    title = if (accountId == null) R.string.create_account else R.string.edit_account,
                    navigationIcon = Icons.Filled.Cross,
                    navigationIconClick = actions.onNavigateBack,
                    actionIcon = Icons.Filled.ArrowConfirm,
                    actionIconClick = actions.onSave,
                    isActionEnabled = uiState is AccountUiState.Success &&
                        uiState.currencyChangeFrom == null
                )
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues)) {
            when (uiState) {
                is AccountUiState.Error -> ErrorContent(
                    messageResId = uiState.message,
                    onClick = actions.onRetry
                )

                is AccountUiState.Loading -> LoadingProgressBar()

                is AccountUiState.Success -> CreateAccountForm(
                    uiState = uiState,
                    actions = actions
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateAccountForm(
    uiState: AccountUiState.Success,
    actions: AccountActions,
    modifier: Modifier = Modifier
) {
    val currencySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isCurrencySheetOpen by remember { mutableStateOf(false) }

    var isShowDeleteDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Name(uiState.account.name, actions.onUpdateName)
        FMDriver()
        Balance(uiState.account.balance, actions.onUpdateBalance)
        uiState.currencyChangeFrom?.let { from ->
            val target = uiState.account.currencyId
            if (target.isNotEmpty()) {
                MoneyCurrencyNotice(
                    from = CurrencySymbol.getById(from)?.code ?: from,
                    to = CurrencySymbol.getById(target)?.code ?: target,
                    value = uiState.account.balance,
                    onConfirm = { actions.onConfirmCurrency(target) }
                )
            }
        }
        FMDriver()
        Currency(
            state = uiState,
            isSheetOpen = isCurrencySheetOpen,
            onSheetOpenChange = { isCurrencySheetOpen = it },
            sheetState = currencySheetState,
            updateCurrency = actions.onUpdateCurrency
        )
        FMDriver()
        Spacer(modifier = Modifier.height(24.dp))
        if (uiState.mode is AccountMode.Create) {
            SaveButton(actions.onSave, enabled = uiState.currencyChangeFrom == null)
        } else {
            DeleteButton(onClick = { isShowDeleteDialog = true })
        }
    }

    if (isShowDeleteDialog) {
        DeleteAccountDialog(
            hasTransactions = uiState.hasTransactions,
            onConfirm = {
                isShowDeleteDialog = false
                actions.onDelete()
            },
            onDismiss = { isShowDeleteDialog = false }
        )
    }
}

@Composable
private fun Balance(
    balance: String,
    onBalanceChange: (String) -> Unit
) {
    ListItem(
        modifier = Modifier
            .height(70.dp)
            .fillMaxWidth(),
        lead = { ContentTextListItem(stringResource(R.string.balance)) },
        content = {
            BalanceTextField(
                value = balance,
                onValueChange = onBalanceChange
            )
        }
    )
}

@Composable
private fun BalanceTextField(
    value: String,
    onValueChange: (String) -> Unit
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = MaterialTheme.colorScheme.onSurface
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number
        ),
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        decorationBox = { innerTextField ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primaryContainer
                    )
            ) {
                innerTextField()
            }
        }
    )
}

@Composable
private fun Name(
    name: String,
    onUpdateName: (String) -> Unit
) {
    ListItem(
        modifier = Modifier
            .height(70.dp)
            .fillMaxWidth()
            .clickable { },
        lead = { ContentTextListItem(stringResource(R.string.name)) },
        content = {
            BasicTextField(
                value = name,
                onValueChange = { onUpdateName(it) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = colorScheme.onSurface
                ),
                keyboardOptions = KeyboardOptions.Default,
                singleLine = false,
                maxLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                decorationBox = { innerTextField ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .border(1.dp, colorScheme.primaryContainer)
                    ) {
                        innerTextField()
                    }
                }
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Currency(
    state: AccountUiState.Success,
    isSheetOpen: Boolean,
    onSheetOpenChange: (Boolean) -> Unit,
    sheetState: SheetState,
    updateCurrency: (String) -> Unit
) {
    val editable = state.currencyEditable
    val currency = CurrencySymbol.fromId(state.account.currencyId)
    if (editable) ChoiceCurrency(isSheetOpen, { onSheetOpenChange(false) }, sheetState, updateCurrency)

    ListItem(
        modifier = Modifier
            .height(56.dp)
            .then(if (editable) Modifier.clickable { onSheetOpenChange(true) } else Modifier),
        content = { ContentTextListItem(stringResource(R.string.currency)) },
        trail = {
            ContentTextListItem(currency)
            if (editable) {
                Spacer(modifier = Modifier.width(16.dp))
                Icon(
                    imageVector = Icons.Filled.Arrow,
                    contentDescription = "AccountCurrency",
                    tint = colorScheme.onSurfaceVariant
                )
            }
        },
        containerColor = colorScheme.secondaryContainer
    )
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun ChoiceCurrency(
    isSheetOpen: Boolean,
    onDismiss: () -> Unit,
    sheetState: SheetState,
    updateCurrency: (String) -> Unit
) {
    if (isSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            CurrencySheetContent(
                onCancel = onDismiss,
                updateCurrency = updateCurrency
            )
        }
    }
}

@Composable
fun CurrencyItem(
    icon: ImageVector,
    title: Int,
    symbol: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ListItem(
        modifier = modifier.clickable { onClick() },
        lead = {
            Icon(
                imageVector = icon,
                contentDescription = "Currency",
                tint = Color.Unspecified
            )
        },
        content = { ContentTextListItem(text = stringResource(title) + " $symbol") }
    )
}

@Composable
fun CurrencySheetContent(
    onCancel: () -> Unit,
    updateCurrency: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val currencies = listOf(
        Triple(Icons.Filled.MdiRuble, R.string.rub, CurrencySymbol.RUB),
        Triple(Icons.Filled.MdiDollar, R.string.usd, CurrencySymbol.USD),
        Triple(Icons.Filled.MdiEuro, R.string.eur, CurrencySymbol.EUR)
    )

    Column(modifier = modifier.fillMaxWidth()) {
        currencies.forEach { (icon, name, symbol) ->
            CurrencyItem(icon = icon, title = name, symbol.symbol, onClick = {
                updateCurrency(symbol.id)
                onCancel()
            })
            FMDriver()
        }

        ListItem(

            modifier = Modifier.clickable { onCancel() },
            lead = {
                Icon(
                    imageVector = Icons.Filled.RoundCross,
                    contentDescription = stringResource(R.string.cancellation),
                    tint = Color.White
                )
            },
            content = {
                ContentTextListItem(
                    text = stringResource(R.string.cancellation),
                    color = Color.White
                )
            },
            containerColor = colorScheme.error
        )
    }
}
