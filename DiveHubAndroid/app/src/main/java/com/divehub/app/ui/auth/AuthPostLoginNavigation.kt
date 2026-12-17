package com.divehub.app.ui.auth

import androidx.navigation.NavHostController
import com.divehub.app.data.remote.dto.UserDto
import com.divehub.app.ui.Routes

/** Same routing as [com.divehub.app.ui.splash.SplashRoute] after a successful sign-in. */
fun NavHostController.navigateAfterAuth(
    loginRoute: String,
    mustChangePassword: Boolean,
    user: UserDto?,
) {
    when {
        mustChangePassword ->
            navigate(Routes.ChangePassword) { launchSingleTop = true }
        else ->
            navigate(Routes.Main) {
                popUpTo(loginRoute) { inclusive = true }
            }
    }
}
