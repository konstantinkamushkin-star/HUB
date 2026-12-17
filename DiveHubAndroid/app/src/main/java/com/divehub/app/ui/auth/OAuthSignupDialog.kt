package com.divehub.app.ui.auth

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.PendingOAuthSignup
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.ui.components.IosProminentButton
import com.divehub.app.ui.theme.iosChromePageBackground

private val usernamePattern = Regex("^[a-z0-9_]{3,30}$")

/**
 * Nickname, name and avatar for a new Apple/Google account. The account is created only on
 * "Create account"; cancelling leaves nothing on the server.
 */
@Composable
fun OAuthSignupDialog(
    graph: AppGraph,
    state: AuthUiState,
    vm: AuthViewModel,
    onCreated: (mustChangePassword: Boolean, user: UserDto?) -> Unit,
) {
    val pending = state.pendingOAuthSignup ?: return
    Dialog(
        onDismissRequest = { if (!state.loading) vm.cancelOAuthSignup() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
        ),
    ) {
        OAuthSignupContent(
            graph = graph,
            pending = pending,
            state = state,
            vm = vm,
            onCreated = onCreated,
        )
    }
}

@Composable
private fun OAuthSignupContent(
    graph: AppGraph,
    pending: PendingOAuthSignup,
    state: AuthUiState,
    vm: AuthViewModel,
    onCreated: (mustChangePassword: Boolean, user: UserDto?) -> Unit,
) {
    val ctx = LocalContext.current
    var username by remember(pending.signupToken) { mutableStateOf(pending.suggestedUsername.orEmpty()) }
    var countryCode by remember(pending.signupToken) { mutableStateOf("") }
    var firstName by remember(pending.signupToken) { mutableStateOf(pending.firstName.orEmpty()) }
    var lastName by remember(pending.signupToken) { mutableStateOf(pending.lastName.orEmpty()) }
    var avatarUrl by remember(pending.signupToken) { mutableStateOf<String?>(null) }
    var avatarPhotoUri by remember(pending.signupToken) { mutableStateOf<Uri?>(null) }
    var localUsernameError by remember { mutableStateOf<String?>(null) }
    var apiRoot by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { apiRoot = graph.tokenStore.getRootBaseUrl() }

    val handle = username.trim().removePrefix("@").lowercase()
    val usernameOk = handle.matches(usernamePattern)
    val countryOk = countryCode.length == 2
    val usernameError = localUsernameError ?: state.oauthSignupUsernameError
    val saving = state.loading

    fun create() {
        localUsernameError = null
        if (!usernameOk) {
            localUsernameError = ctx.getString(R.string.onboarding_username_invalid_format)
            return
        }
        vm.completeOAuthSignup(
            appContext = ctx.applicationContext,
            username = handle,
            countryCode = countryCode,
            firstName = firstName,
            lastName = lastName,
            avatarPresetUrl = avatarUrl,
            avatarPhoto = avatarPhotoUri,
            onSuccess = onCreated,
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = iosChromePageBackground()) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.cancelOAuthSignup() }, enabled = !saving) {
                    Text(stringResource(R.string.common_cancel))
                }
                Text(
                    stringResource(R.string.auth_registration_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                // Balances the cancel button so the title stays centred.
                Spacer(Modifier.size(width = 72.dp, height = 1.dp))
            }
            AccountRow(pending)
            Text(
                stringResource(R.string.oauth_profile_setup_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            RegistrationAvatarChooser(
                avatarUrl = avatarUrl,
                photoUri = avatarPhotoUri,
                onAvatarChange = { url, uri ->
                    avatarUrl = url
                    avatarPhotoUri = uri
                },
                apiRoot = apiRoot,
                enabled = !saving,
            )
            OutlinedTextField(
                value = username,
                onValueChange = {
                    username = it.lowercase()
                    localUsernameError = null
                },
                label = { Text(stringResource(R.string.onboarding_username)) },
                prefix = { Text("@") },
                singleLine = true,
                isError = usernameError != null,
                supportingText = {
                    Text(usernameError ?: stringResource(R.string.onboarding_username_invalid_format))
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp),
            )
            RegistrationCountryField(
                countryCode = countryCode,
                onCountryCodeChange = { countryCode = it },
                enabled = !saving,
            )
            OutlinedTextField(
                value = firstName,
                onValueChange = { firstName = it },
                label = { Text(stringResource(R.string.profile_edit_first_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = lastName,
                onValueChange = { lastName = it },
                label = { Text(stringResource(R.string.profile_edit_last_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (saving) {
                CircularProgressIndicator(
                    Modifier.size(32.dp).align(Alignment.CenterHorizontally),
                )
            } else {
                IosProminentButton(
                    text = stringResource(R.string.auth_create_account),
                    onClick = { create() },
                    enabled = usernameOk && countryOk,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp),
                )
            }
            Spacer(Modifier.size(8.dp))
        }
    }
}

/** Which provider account is being registered, so a wrong Apple/Google tap is obvious. */
@Composable
private fun AccountRow(pending: PendingOAuthSignup) {
    val providerName = if (pending.provider == "apple") "Apple" else "Google"
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(providerName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
        pending.email?.takeIf { it.isNotBlank() }?.let { email ->
            Text(
                " · $email",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
