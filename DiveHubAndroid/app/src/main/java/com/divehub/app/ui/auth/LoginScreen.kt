package com.divehub.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import com.divehub.app.ui.components.IosProminentButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.ui.Routes
import com.divehub.app.ui.components.AuthScaffold
import com.divehub.app.ui.components.GoogleSignInBrandButtonLabel
import kotlinx.coroutines.launch

@Composable
fun LoginRoute(nav: NavHostController, graph: AppGraph) {
    val vm: AuthViewModel = viewModel(factory = AuthViewModel.factory(graph))
    val state by vm.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.error) {
        state.error?.let {
            snackbar.showSnackbar(it)
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        var email by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var showGoogleConsent by remember { mutableStateOf(false) }
        val webClientId = stringResource(R.string.google_oauth_web_client_id)
        val startGoogleSignIn = rememberGoogleSignInStarter(webClientId = webClientId) { result ->
            result
                .onSuccess { p ->
                    vm.signInWithGoogle(
                        idToken = p.idToken,
                        email = p.email,
                        firstName = p.givenName,
                        lastName = p.familyName,
                    ) { mustChange, user ->
                        nav.navigateAfterAuth(
                            loginRoute = Routes.Login,
                            mustChangePassword = mustChange,
                            user = user,
                        )
                    }
                }
                .onFailure { e ->
                    val msg = googleSignInFailureMessage(graph.application, e) ?: return@onFailure
                    scope.launch { snackbar.showSnackbar(msg) }
                }
        }

        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            AuthScaffold(
                title = stringResource(R.string.auth_login_title),
                subtitle = stringResource(R.string.auth_login_subtitle),
            ) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(stringResource(R.string.auth_email_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .testTag("auth_email"),
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.auth_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .testTag("auth_password"),
                )
                TextButton(
                    onClick = { nav.navigate(Routes.ForgotPassword) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_forgot_password"),
                ) {
                    Text(stringResource(R.string.auth_forgot_password))
                }
                state.error?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 8.dp)
                            .testTag("auth_error"),
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))

                if (state.loading) {
                    CircularProgressIndicator()
                } else {
                    val emailInvalidMsg = stringResource(R.string.auth_err_valid_email)
                    val passwordRequiredMsg = stringResource(R.string.auth_err_password_required)
                    IosProminentButton(
                        text = stringResource(R.string.auth_sign_in),
                        onClick = {
                            vm.clearError()
                            val emailTrim = email.trim()
                            val passTrim = password
                            when {
                                emailTrim.isEmpty() ||
                                    !android.util.Patterns.EMAIL_ADDRESS.matcher(emailTrim).matches() -> {
                                    vm.showError(emailInvalidMsg)
                                }
                                passTrim.isEmpty() -> {
                                    vm.showError(passwordRequiredMsg)
                                }
                                else -> {
                                    vm.login(emailTrim, passTrim) { mustChange, user ->
                                        nav.navigateAfterAuth(
                                            loginRoute = Routes.Login,
                                            mustChangePassword = mustChange,
                                            user = user,
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 50.dp)
                            .testTag("auth_sign_in"),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HorizontalDivider(Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.auth_or),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    HorizontalDivider(Modifier.weight(1f))
                }
                GoogleSignInBrandButtonLabel(
                    title = stringResource(R.string.auth_continue_google),
                    enabled = !state.loading,
                    onClick = {
                        vm.clearError()
                        showGoogleConsent = true
                    },
                )
                Text(
                    text = stringResource(R.string.auth_apple_ios_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
                OAuthPersonalDataConsentSheet(
                    visible = showGoogleConsent,
                    onAccept = {
                        showGoogleConsent = false
                        startGoogleSignIn()
                    },
                    onDismiss = { showGoogleConsent = false },
                )
                TextButton(
                    onClick = { nav.navigate(Routes.Register) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_create_account"),
                ) {
                    Text(stringResource(R.string.auth_create_account))
                }
                TextButton(
                    onClick = { nav.navigate(Routes.PartnerRegistration) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.login_partner_application))
                }
                TextButton(
                    onClick = { nav.navigate(Routes.DiveCenterRegistration) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.login_dive_center_registration))
                }
            }

            if (state.loading) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            OAuthLinkConfirmDialog(
                state = state,
                vm = vm,
                onLinked = { mustChange, user ->
                    nav.navigateAfterAuth(
                        loginRoute = Routes.Login,
                        mustChangePassword = mustChange,
                        user = user,
                    )
                },
                onCodeSentMessage = { snackbar.showSnackbar(it) },
            )

            OAuthSignupDialog(
                graph = graph,
                state = state,
                vm = vm,
                onCreated = { mustChange, user ->
                    nav.navigateAfterAuth(
                        loginRoute = Routes.Login,
                        mustChangePassword = mustChange,
                        user = user,
                    )
                },
            )
        }
    }
}
