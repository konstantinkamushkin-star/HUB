package com.divehub.app.ui.auth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.divehub.app.R
import com.divehub.app.data.remote.dto.UserDto

@Composable
fun OAuthLinkConfirmDialog(
    state: AuthUiState,
    vm: AuthViewModel,
    onLinked: (mustChangePassword: Boolean, user: UserDto?) -> Unit,
    onCodeSentMessage: suspend (String) -> Unit,
) {
    if (state.pendingOAuthLink == null) return

    var linkPassword by remember { mutableStateOf("") }
    var linkEmailCode by remember { mutableStateOf("") }
    val codeSent = stringResource(R.string.auth_oauth_link_code_sent)

    LaunchedEffect(state.oauthLinkHint) {
        if (state.oauthLinkHint == "code_sent") {
            onCodeSentMessage(codeSent)
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!state.loading) {
                linkPassword = ""
                linkEmailCode = ""
                vm.clearPendingOAuthLink()
            }
        },
        title = { Text(stringResource(R.string.auth_oauth_link_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.auth_oauth_link_message),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = linkPassword,
                    onValueChange = { linkPassword = it },
                    label = { Text(stringResource(R.string.auth_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = linkEmailCode,
                    onValueChange = { linkEmailCode = it },
                    label = { Text(stringResource(R.string.auth_oauth_link_code_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = { vm.sendOAuthLinkCode() },
                    enabled = !state.loading,
                ) {
                    Text(stringResource(R.string.auth_oauth_link_send_code))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !state.loading &&
                    (linkPassword.isNotBlank() || linkEmailCode.isNotBlank()),
                onClick = {
                    vm.confirmOAuthLink(
                        password = linkPassword,
                        emailCode = linkEmailCode,
                    ) { mustChange, user ->
                        linkPassword = ""
                        linkEmailCode = ""
                        onLinked(mustChange, user)
                    }
                },
            ) {
                Text(stringResource(R.string.auth_oauth_link_confirm))
            }
        },
        dismissButton = {
            TextButton(
                enabled = !state.loading,
                onClick = {
                    linkPassword = ""
                    linkEmailCode = ""
                    vm.clearPendingOAuthLink()
                },
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
