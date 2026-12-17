package com.divehub.app.ui.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.divehub.app.R
import com.divehub.app.ui.components.IosFormSheetScaffold
import java.util.Locale

/**
 * Required country on sign-up. The code decides whether the account's personal data
 * is stored on the Russian server.
 */
@Composable
fun RegistrationCountryField(
    countryCode: String,
    onCountryCodeChange: (String) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var showSheet by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val countries = remember { isoCountryOptions() }
    val label = countries.find { it.first.equals(countryCode, ignoreCase = true) }?.second.orEmpty()
    val filtered = remember(query, countries) {
        val q = query.trim()
        if (q.isEmpty()) {
            countries
        } else {
            countries.filter { (code, name) ->
                name.contains(q, ignoreCase = true) || code.startsWith(q, ignoreCase = true)
            }
        }
    }

    Box(modifier) {
        OutlinedTextField(
            value = label,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(stringResource(R.string.onboarding_country)) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (enabled) {
            Box(
                Modifier
                    .matchParentSize()
                    .clickable { showSheet = true },
            )
        }
    }

    if (showSheet) {
        IosFormSheetScaffold(
            title = stringResource(R.string.onboarding_country),
            onDismiss = {
                showSheet = false
                query = ""
            },
            cancelLabel = stringResource(R.string.common_cancel),
            searchQuery = query,
            onSearchQueryChange = { query = it },
            searchPlaceholder = stringResource(R.string.onboarding_country_search),
        ) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(filtered, key = { it.first }) { (code, name) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                onCountryCodeChange(code)
                                showSheet = false
                                query = ""
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(code, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun isoCountryOptions(): List<Pair<String, String>> {
    val locale = Locale.getDefault()
    return Locale.getISOCountries()
        .map { code -> code to (Locale("", code).getDisplayCountry(locale).ifBlank { code }) }
        .sortedBy { it.second.lowercase(locale) }
}
