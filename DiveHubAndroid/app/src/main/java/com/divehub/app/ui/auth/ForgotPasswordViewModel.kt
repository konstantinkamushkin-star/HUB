package com.divehub.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.auth.AuthValidation
import com.divehub.app.data.AuthRepository
import com.divehub.app.localization.AppLocale
import com.divehub.app.ui.localization.stringForLanguageTag
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class PasswordResetStep {
    EMAIL,
    VERIFICATION_CODE,
    NEW_PASSWORD,
}

data class ForgotPasswordUiState(
    val step: PasswordResetStep = PasswordResetStep.EMAIL,
    val loading: Boolean = false,
    val error: String? = null,
    val success: String? = null,
    val countdown: Int = 0,
)

class ForgotPasswordViewModel(
    private val graph: AppGraph,
    private val repo: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ForgotPasswordUiState())
    val state: StateFlow<ForgotPasswordUiState> = _state.asStateFlow()

    private var countdownJob: Job? = null

    private fun str(id: Int): String {
        val lang = AppLocale.languageTag.trim().ifBlank { "ru" }
        return stringForLanguageTag(graph.application, lang, id)
    }

    fun clearMessages() {
        _state.value = _state.value.copy(error = null, success = null)
    }

    fun setStep(step: PasswordResetStep) {
        _state.value = _state.value.copy(step = step, error = null, success = null)
    }

    fun sendCode(email: String) {
        if (email.isBlank()) {
            _state.value = _state.value.copy(error = str(R.string.auth_err_email_required))
            return
        }
        if (!AuthValidation.isValidEmail(email)) {
            _state.value = _state.value.copy(error = str(R.string.auth_err_valid_email))
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null, success = null)
            runCatching { repo.requestPasswordReset(email) }
                .onSuccess {
                    _state.value = _state.value.copy(
                        loading = false,
                        step = PasswordResetStep.VERIFICATION_CODE,
                        success = str(R.string.auth_code_sent),
                    )
                    startCountdown()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(loading = false, error = repo.parseErrorMessage(e))
                }
        }
    }

    fun verifyCode(email: String, code: String) {
        val normalized = AuthValidation.normalizedVerificationCode(code)
        if (!AuthValidation.isValidVerificationCode(normalized)) {
            _state.value = _state.value.copy(error = str(R.string.auth_err_code_invalid))
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null, success = null)
            runCatching { repo.verifyResetCode(email, normalized) }
                .onSuccess {
                    _state.value = _state.value.copy(
                        loading = false,
                        step = PasswordResetStep.NEW_PASSWORD,
                        success = null,
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(loading = false, error = repo.parseErrorMessage(e))
                }
        }
    }

    fun resetPassword(email: String, code: String, newPassword: String, confirmPassword: String, onDone: () -> Unit) {
        val normalizedCode = AuthValidation.normalizedVerificationCode(code)
        if (newPassword.length < 8) {
            _state.value = _state.value.copy(error = str(R.string.auth_err_password_short))
            return
        }
        if (!AuthValidation.passwordMeetsPolicy(newPassword)) {
            _state.value = _state.value.copy(error = str(R.string.auth_err_password_letter_digit))
            return
        }
        if (newPassword != confirmPassword) {
            _state.value = _state.value.copy(error = str(R.string.auth_passwords_do_not_match))
            return
        }

        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null, success = null)
            runCatching { repo.resetPassword(email, normalizedCode, newPassword) }
                .onSuccess {
                    _state.value = _state.value.copy(
                        loading = false,
                        success = str(R.string.auth_password_changed),
                    )
                    onDone()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(loading = false, error = repo.parseErrorMessage(e))
                }
        }
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (sec in 60 downTo 0) {
                _state.value = _state.value.copy(countdown = sec)
                delay(1000)
            }
        }
    }

    companion object {
        fun factory(graph: AppGraph) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ForgotPasswordViewModel(graph, AuthRepository(graph)) as T
            }
        }
    }
}
