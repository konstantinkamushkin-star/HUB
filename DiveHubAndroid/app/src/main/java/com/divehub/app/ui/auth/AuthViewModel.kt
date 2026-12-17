package com.divehub.app.ui.auth

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.AuthRepository
import com.divehub.app.data.OAuthLinkRequiredException
import com.divehub.app.data.OAuthSignupRequiredException
import com.divehub.app.data.PendingOAuthSignup
import retrofit2.HttpException
import com.divehub.app.data.remote.dto.UserDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PendingOAuthLink(
    val provider: String,
    val idToken: String,
)

data class AuthUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val pendingOAuthLink: PendingOAuthLink? = null,
    val oauthLinkHint: String? = null,
    /** New Apple/Google account awaiting nickname/name/avatar; nothing exists server-side yet. */
    val pendingOAuthSignup: PendingOAuthSignup? = null,
    val oauthSignupUsernameError: String? = null,
)

class AuthViewModel(
    private val repo: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun clearPendingOAuthLink() {
        _state.value = _state.value.copy(pendingOAuthLink = null, oauthLinkHint = null)
    }

    /** Drops the pending Apple/Google sign-up; no account was created. */
    fun cancelOAuthSignup() {
        _state.value = AuthUiState()
    }

    fun completeOAuthSignup(
        appContext: Context,
        username: String,
        countryCode: String,
        firstName: String?,
        lastName: String?,
        avatarPresetUrl: String?,
        avatarPhoto: Uri?,
        onSuccess: (mustChangePassword: Boolean, user: UserDto?) -> Unit,
    ) {
        val pending = _state.value.pendingOAuthSignup ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null, oauthSignupUsernameError = null)
            runCatching {
                repo.completeOAuthSignup(
                    pending = pending,
                    username = username,
                    countryCode = countryCode,
                    firstName = firstName,
                    lastName = lastName,
                    avatarPresetUrl = if (avatarPhoto == null) avatarPresetUrl else null,
                )
            }
                .onSuccess {
                    val user = repo.applyRegistrationAvatar(appContext, null, avatarPhoto)
                        ?: repo.cachedUser()
                    _state.value = AuthUiState(loading = false)
                    onSuccess(user?.mustChangePassword == true, user)
                }
                .onFailure { e ->
                    val code = (e as? HttpException)?.code()
                    _state.value = when (code) {
                        409 -> _state.value.copy(
                            loading = false,
                            oauthSignupUsernameError = repo.parseErrorMessage(e),
                        )
                        400 -> _state.value.copy(
                            loading = false,
                            oauthSignupUsernameError = appContext.getString(R.string.onboarding_username_invalid_format),
                        )
                        401 -> _state.value.copy(
                            loading = false,
                            error = appContext.getString(R.string.auth_oauth_signup_expired),
                        )
                        else -> _state.value.copy(loading = false, error = repo.parseErrorMessage(e))
                    }
                }
        }
    }

    fun showError(message: String) {
        _state.value = AuthUiState(loading = false, error = message)
    }

    fun login(
        email: String,
        password: String,
        onSuccess: (mustChangePassword: Boolean, user: UserDto?) -> Unit,
    ) {
        viewModelScope.launch {
            _state.value = AuthUiState(loading = true)
            runCatching { repo.login(email, password) }
                .onSuccess {
                    val user = repo.cachedUser()
                    val must = user?.mustChangePassword == true
                    _state.value = AuthUiState(loading = false)
                    onSuccess(must, user)
                }
                .onFailure { e ->
                    _state.value = AuthUiState(loading = false, error = repo.parseErrorMessage(e))
                }
        }
    }

    fun signInWithGoogle(
        idToken: String,
        email: String?,
        firstName: String?,
        lastName: String?,
        onSuccess: (mustChangePassword: Boolean, user: UserDto?) -> Unit,
    ) {
        viewModelScope.launch {
            _state.value = AuthUiState(loading = true, error = null)
            runCatching { repo.loginWithGoogle(idToken, email, firstName, lastName) }
                .onSuccess {
                    val user = repo.cachedUser()
                    val must = user?.mustChangePassword == true
                    _state.value = AuthUiState(loading = false)
                    onSuccess(must, user)
                }
                .onFailure { e -> handleOAuthFailure(e, onSuccess) }
        }
    }

    /** Used when the client obtains an Apple identity token (e.g. future WebView / SDK integration). */
    fun signInWithApple(
        idToken: String,
        email: String?,
        firstName: String?,
        lastName: String?,
        onSuccess: (mustChangePassword: Boolean, user: UserDto?) -> Unit,
    ) {
        viewModelScope.launch {
            _state.value = AuthUiState(loading = true, error = null)
            runCatching { repo.loginWithApple(idToken, email, firstName, lastName) }
                .onSuccess {
                    val user = repo.cachedUser()
                    val must = user?.mustChangePassword == true
                    _state.value = AuthUiState(loading = false)
                    onSuccess(must, user)
                }
                .onFailure { e -> handleOAuthFailure(e, onSuccess) }
        }
    }

    fun sendOAuthLinkCode() {
        val pending = _state.value.pendingOAuthLink ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null, oauthLinkHint = null)
            runCatching { repo.sendOAuthLinkCode(pending.provider, pending.idToken) }
                .onSuccess {
                    _state.value = _state.value.copy(
                        loading = false,
                        oauthLinkHint = "code_sent",
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        loading = false,
                        error = repo.parseErrorMessage(e),
                    )
                }
        }
    }

    fun confirmOAuthLink(
        password: String?,
        emailCode: String?,
        onSuccess: (mustChangePassword: Boolean, user: UserDto?) -> Unit,
    ) {
        val pending = _state.value.pendingOAuthLink ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            runCatching {
                repo.confirmOAuthLink(
                    provider = pending.provider,
                    idToken = pending.idToken,
                    password = password,
                    emailCode = emailCode,
                )
            }
                .onSuccess {
                    val user = repo.cachedUser()
                    val must = user?.mustChangePassword == true
                    _state.value = AuthUiState(loading = false)
                    onSuccess(must, user)
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        loading = false,
                        error = repo.parseErrorMessage(e),
                    )
                }
        }
    }

    fun register(
        email: String,
        password: String,
        username: String,
        countryCode: String,
        personalDataConsent: Boolean,
        appContext: Context,
        avatarPresetUrl: String?,
        avatarPhoto: Uri?,
        onSuccess: (user: UserDto?) -> Unit,
    ) {
        viewModelScope.launch {
            _state.value = AuthUiState(loading = true)
            runCatching { repo.register(email, password, username, countryCode, personalDataConsent) }
                .onSuccess { registered ->
                    val user = repo.applyRegistrationAvatar(appContext, avatarPresetUrl, avatarPhoto)
                        ?: registered
                    _state.value = AuthUiState(loading = false)
                    onSuccess(user)
                }
                .onFailure { e ->
                    _state.value = AuthUiState(loading = false, error = repo.parseErrorMessage(e))
                }
        }
    }

    private fun handleOAuthFailure(
        e: Throwable,
        onSuccess: (mustChangePassword: Boolean, user: UserDto?) -> Unit,
    ) {
        if (e is OAuthSignupRequiredException) {
            _state.value = AuthUiState(loading = false, pendingOAuthSignup = e.pending)
            return
        }
        if (e is OAuthLinkRequiredException) {
            _state.value = AuthUiState(
                loading = false,
                error = repo.parseErrorMessage(e),
                pendingOAuthLink = PendingOAuthLink(
                    provider = e.provider,
                    idToken = e.idToken,
                ),
            )
            return
        }
        _state.value = AuthUiState(loading = false, error = repo.parseErrorMessage(e))
        // onSuccess unused on failure path
        @Suppress("UNUSED_EXPRESSION")
        onSuccess
    }

    companion object {
        fun factory(graph: AppGraph) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AuthViewModel(AuthRepository(graph)) as T
            }
        }
    }
}
