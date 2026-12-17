package com.divehub.app.ui

object Routes {
    const val Splash = "splash"
    const val Onboarding = "onboarding"
    const val Login = "login"
    const val ForgotPassword = "forgot_password"
    const val Register = "register"
    const val ProfileOnboarding = "profile_onboarding"
    const val PartnerRegistration = "partner_registration"
    const val DiveCenterRegistration = "dive_center_registration"
    const val ChangePassword = "change_password"
    /** Profile → change password (back to profile on success; no force-logout chrome). */
    const val ChangePasswordVoluntary = "change_password_voluntary"
    const val Main = "main"
}
