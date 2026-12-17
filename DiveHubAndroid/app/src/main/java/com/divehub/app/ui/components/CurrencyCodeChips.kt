package com.divehub.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

private val standardCurrencyCodes = listOf("USD", "EUR", "RUB")

@Composable
fun CurrencyCodeChips(value: String, onChange: (String) -> Unit) {
    val current = value.trim().uppercase(Locale.US)
    val options = if (current.isNotEmpty() && current !in standardCurrencyCodes) {
        standardCurrencyCodes + current
    } else {
        standardCurrencyCodes
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { code ->
            IosCapsuleChip(
                text = code,
                selected = current == code,
                onClick = { onChange(code) },
            )
        }
    }
}
