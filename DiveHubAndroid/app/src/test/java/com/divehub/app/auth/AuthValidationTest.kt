package com.divehub.app.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthValidationTest {
    @Test
    fun normalizedEmail_trimsAndLowercases() {
        assertEquals("user@example.com", AuthValidation.normalizedEmail("  User@Example.COM "))
    }

    @Test
    fun isValidEmail() {
        assertTrue(AuthValidation.isValidEmail("user@gmail.com"))
        assertTrue(AuthValidation.isValidEmail("  USER@Dive-Hub.RU "))
        assertFalse(AuthValidation.isValidEmail("not-an-email"))
        assertFalse(AuthValidation.isValidEmail("@nodomain"))
    }

    @Test
    fun verificationCode_stripsSpacesAndValidates() {
        assertEquals("184123", AuthValidation.normalizedVerificationCode("1 8 4 1 2 3"))
        assertTrue(AuthValidation.isValidVerificationCode("184123"))
        assertTrue(AuthValidation.isValidVerificationCode("1 8 4 1 2 3"))
        assertFalse(AuthValidation.isValidVerificationCode("12345"))
        assertFalse(AuthValidation.isValidVerificationCode("12345a"))
    }

    @Test
    fun passwordPolicy_parityWithIosAndBackend() {
        assertTrue(AuthValidation.passwordMeetsPolicy("Az272854!"))
        assertTrue(AuthValidation.passwordMeetsPolicy("password1"))
        assertFalse(AuthValidation.passwordMeetsPolicy("short1"))
        assertFalse(AuthValidation.passwordMeetsPolicy("password"))
        assertFalse(AuthValidation.passwordMeetsPolicy("12345678"))
        assertFalse(AuthValidation.passwordMeetsPolicy("Пароль123"))
    }

    @Test
    fun privateRelayDetection() {
        assertTrue(AuthValidation.isPrivateRelayEmail("x@privaterelay.appleid.com"))
        assertFalse(AuthValidation.isPrivateRelayEmail("user@icloud.com"))
    }

    @Test
    fun otpErrorKeyMapping() {
        assertEquals(
            "invalidVerificationCode",
            AuthValidation.otpErrorKey("Invalid verification code", 400),
        )
        assertEquals(
            "verificationCodeExpired",
            AuthValidation.otpErrorKey("Verification code has expired", 410),
        )
        assertEquals(
            "verificationCodeExpired",
            AuthValidation.otpErrorKey("Verification code has expired", 400),
        )
        assertEquals(
            "verificationCodeNotFound",
            AuthValidation.otpErrorKey("User not found", 404),
        )
    }
}
