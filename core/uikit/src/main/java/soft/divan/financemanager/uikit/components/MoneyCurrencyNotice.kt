package soft.divan.financemanager.uikit.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import soft.divan.financemanager.core.uikit.R
import soft.divan.financemanager.uikit.theme.FinanceManagerTheme

/** Показывает валюту введённого числа и запрашивает согласие на его применение в новой валюте. */
@Composable
fun MoneyCurrencyNotice(
    from: String,
    to: String,
    value: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            text = if (from.isEmpty()) {
                stringResource(R.string.money_currency_unknown, to)
            } else {
                stringResource(R.string.money_currency_changed, from, to)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        TextButton(onClick = onConfirm) {
            Text(stringResource(R.string.confirm_money_currency, value, to))
        }
    }
}

@Preview(showBackground = true, fontScale = 1.5f)
@Composable
private fun MoneyCurrencyNoticePreview() {
    FinanceManagerTheme {
        MoneyCurrencyNotice(from = "USD", to = "EUR", value = "25.50", onConfirm = {})
    }
}
