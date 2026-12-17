import XCTest
@testable import DiveHub

final class AuthValidationTests: XCTestCase {
    func testNormalizedEmail() {
        XCTAssertEqual(AuthValidation.normalizedEmail("  User@Example.COM "), "user@example.com")
    }

    func testValidEmail() {
        XCTAssertTrue(AuthValidation.isValidEmail("user@gmail.com"))
        XCTAssertTrue(AuthValidation.isValidEmail("  USER@Dive-Hub.RU "))
        XCTAssertFalse(AuthValidation.isValidEmail("not-an-email"))
        XCTAssertFalse(AuthValidation.isValidEmail("@nodomain"))
    }

    func testVerificationCodeNormalizationAndValidation() {
        XCTAssertEqual(AuthValidation.normalizedVerificationCode("1 8 4 1 2 3"), "184123")
        XCTAssertTrue(AuthValidation.isValidVerificationCode("184123"))
        XCTAssertTrue(AuthValidation.isValidVerificationCode("1 8 4 1 2 3"))
        XCTAssertFalse(AuthValidation.isValidVerificationCode("12345"))
        XCTAssertFalse(AuthValidation.isValidVerificationCode("12345a"))
    }

    func testPasswordPolicyParity() {
        XCTAssertTrue(AuthValidation.passwordMeetsPolicy("Az272854!"))
        XCTAssertTrue(AuthValidation.passwordMeetsPolicy("password1"))
        XCTAssertFalse(AuthValidation.passwordMeetsPolicy("short1"))
        XCTAssertFalse(AuthValidation.passwordMeetsPolicy("password"))
        XCTAssertFalse(AuthValidation.passwordMeetsPolicy("12345678"))
        XCTAssertFalse(AuthValidation.passwordMeetsPolicy("Пароль123"))
    }

    func testPrivateRelayDetection() {
        XCTAssertTrue(AuthValidation.isPrivateRelayEmail("x@privaterelay.appleid.com"))
        XCTAssertFalse(AuthValidation.isPrivateRelayEmail("user@icloud.com"))
    }

    func testOtpErrorKeyMapping() {
        XCTAssertEqual(
            AuthValidation.otpErrorKey(fromAPIMessage: "Invalid verification code", statusCode: 400),
            "invalidVerificationCode"
        )
        XCTAssertEqual(
            AuthValidation.otpErrorKey(fromAPIMessage: "Verification code has expired", statusCode: 410),
            "verificationCodeExpired"
        )
        XCTAssertEqual(
            AuthValidation.otpErrorKey(fromAPIMessage: "Verification code has expired", statusCode: 400),
            "verificationCodeExpired"
        )
        XCTAssertEqual(
            AuthValidation.otpErrorKey(fromAPIMessage: "User not found", statusCode: 404),
            "verificationCodeNotFound"
        )
    }
}
