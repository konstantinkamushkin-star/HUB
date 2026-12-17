package com.divehub.app.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.divehub.app.R
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status

data class GoogleSignInAccountPayload(
    val idToken: String,
    val email: String?,
    val givenName: String?,
    val familyName: String?,
)

/** User-facing message for Google Sign-In failures. True user cancel returns null. */
fun googleSignInFailureMessage(context: Context, error: Throwable): String? {
    if (error is ApiException && error.statusCode == GoogleSignInStatusCodes.SIGN_IN_CANCELLED) {
        return null
    }
    return when {
        error.message == "web_client_id_missing" ->
            context.getString(R.string.auth_google_not_configured)
        error.message == "id_token_missing" ->
            context.getString(R.string.auth_google_token_invalid)
        error.message == "activity_missing" ->
            context.getString(R.string.auth_google_unavailable)
        error.message == "play_services_missing" ->
            context.getString(R.string.auth_google_unavailable)
        error is ApiException -> when (error.statusCode) {
            CommonStatusCodes.DEVELOPER_ERROR ->
                context.getString(R.string.auth_google_no_credentials)
            GoogleSignInStatusCodes.SIGN_IN_FAILED,
            GoogleSignInStatusCodes.SIGN_IN_REQUIRED,
            -> context.getString(R.string.auth_google_no_account)
            CommonStatusCodes.NETWORK_ERROR ->
                context.getString(R.string.auth_google_unavailable)
            else -> context.getString(R.string.auth_google_failed, error.statusCode)
        }
        else -> error.message ?: context.getString(R.string.common_error)
    }
}

/**
 * Sign in with Google via the Play Services account picker (same family as iOS GIDSignIn).
 * Credential Manager is not used here: on a fresh emulator it can leave a blank
 * SignInActivity over the launcher and never return.
 *
 * Note: Play Services often returns RESULT_CANCELED for DEVELOPER_ERROR (bad package/SHA).
 * Always parse the intent when present so misconfiguration shows a snackbar instead of a
 * silent bounce back to the login screen.
 */
@Composable
fun rememberGoogleSignInStarter(
    webClientId: String,
    onResult: (Result<GoogleSignInAccountPayload>) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { activityResult ->
        val data = activityResult.data
        if (data != null) {
            try {
                val account = GoogleSignIn.getSignedInAccountFromIntent(data)
                    .getResult(ApiException::class.java)
                val token = account.idToken
                if (token.isNullOrBlank()) {
                    onResult(Result.failure(IllegalStateException("id_token_missing")))
                } else {
                    onResult(
                        Result.success(
                            GoogleSignInAccountPayload(
                                idToken = token,
                                email = account.email,
                                givenName = account.givenName,
                                familyName = account.familyName,
                            ),
                        ),
                    )
                }
            } catch (e: ApiException) {
                onResult(Result.failure(e))
            }
            return@rememberLauncherForActivityResult
        }
        onResult(
            Result.failure(
                ApiException(Status(GoogleSignInStatusCodes.SIGN_IN_CANCELLED)),
            ),
        )
    }

    return remember(webClientId, launcher, context) {
        {
            val wid = webClientId.trim()
            when {
                wid.isEmpty() ->
                    onResult(Result.failure(IllegalStateException("web_client_id_missing")))
                GoogleApiAvailability.getInstance()
                    .isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS ->
                    onResult(Result.failure(IllegalStateException("play_services_missing")))
                else -> {
                    val activity = context.findActivity()
                    if (activity == null) {
                        onResult(Result.failure(IllegalStateException("activity_missing")))
                    } else {
                        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                            .requestIdToken(wid)
                            .requestEmail()
                            .requestProfile()
                            .build()
                        val client = GoogleSignIn.getClient(activity, gso)
                        launcher.launch(client.signInIntent)
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
