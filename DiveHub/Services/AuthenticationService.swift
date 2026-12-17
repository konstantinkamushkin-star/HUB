//
//  AuthenticationService.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import Combine
import AuthenticationServices

enum AuthError: LocalizedError {
    case invalidCredentials
    case networkError
    /// Нет сети / не удаётся достучаться до сервера (URLError и т.п.).
    case noInternetConnection
    case userNotFound
    case emailAlreadyExists
    case usernameTaken
    case invalidUsername
    /// Apple/Google pre-signup token expired (30 min) — sign in with the provider again.
    case oauthSignupExpired
    /// Existing email account — password or email OTP required to link Google/Apple.
    case oauthLinkRequired(provider: String, idToken: String)
    /// Admin TOTP challenge — diver app has no in-app 2FA UI.
    case adminTwoFactorRequired
    case weakPassword
    case invalidEmail
    case emptyFields
    case serverError
    case backendUnavailable
    case invalidVerificationCode
    case verificationCodeExpired
    case verificationCodeNotFound
    case unknown(Error)

    /// Detect Nest `oauth_link_required` conflict from HTTP error detail / message.
    static func isOAuthLinkRequiredConflict(_ error: Error) -> Bool {
        let detail: String?
        if let networkError = error as? NetworkError {
            switch networkError {
            case .serverErrorWithDetail(let code, let message) where code == 409:
                detail = message
            default:
                detail = networkError.errorDescription
            }
        } else {
            detail = (error as NSError).localizedDescription
        }
        guard let raw = detail?.lowercased(), !raw.isEmpty else { return false }
        return raw.contains("oauth_link_required")
            || raw.contains("confirm with your password")
            || raw.contains("email code to link")
    }
    
    var errorDescription: String? {
        let localizationService = LocalizationService.shared
        switch self {
        case .invalidCredentials:
            return localizationService.localizedString("invalidCredentials", table: "errors")
        case .networkError:
            return localizationService.localizedString("networkError", table: "errors")
        case .noInternetConnection:
            return localizationService.localizedString("noInternetConnection", table: "errors")
        case .userNotFound:
            return localizationService.localizedString("userNotFound", table: "errors")
        case .emailAlreadyExists:
            return localizationService.localizedString("emailAlreadyExists", table: "errors")
        case .usernameTaken:
            return localizationService.localizedString("usernameTaken", table: "errors")
        case .invalidUsername:
            return localizationService.localizedString("usernameInvalidFormat", table: "errors")
        case .oauthSignupExpired:
            return localizationService.localizedString("oauthSignupExpired", table: "errors")
        case .oauthLinkRequired:
            return localizationService.localizedString("oauthLinkRequired", table: "errors")
        case .adminTwoFactorRequired:
            return localizationService.localizedString("adminTwoFactorRequired", table: "errors")
        case .weakPassword:
            return localizationService.localizedString("weakPassword", table: "errors")
        case .invalidEmail:
            return localizationService.localizedString("invalidEmail", table: "errors")
        case .emptyFields:
            return localizationService.localizedString("emptyFields", table: "errors")
        case .serverError:
            return localizationService.localizedString("serverError", table: "errors")
        case .backendUnavailable:
            return localizationService.localizedString("backendUnavailable", table: "errors")
        case .invalidVerificationCode:
            return localizationService.localizedString("invalidVerificationCode", table: "errors")
        case .verificationCodeExpired:
            return localizationService.localizedString("verificationCodeExpired", table: "errors")
        case .verificationCodeNotFound:
            return localizationService.localizedString("verificationCodeNotFound", table: "errors")
        case .unknown(let error):
            // Try to localize if it's a NetworkError
            if let networkError = error as? NetworkError {
                switch networkError {
                case .serverError(let code):
                    if code == 400 {
                        return localizationService.localizedString("serverError", table: "errors")
                    } else if code == 401 {
                        return localizationService.localizedString("pleaseSignIn", table: "errors")
                    } else if code == 403 {
                        return localizationService.localizedString("editProfileNoPermission", table: "errors")
                    } else if code == 404 {
                        return localizationService.localizedString("backendUnavailable", table: "errors")
                    } else if code == 409 {
                        return localizationService.localizedString("emailAlreadyExists", table: "errors")
                    } else if code == 429 {
                        return localizationService.localizedString("tooManyRequests", table: "errors")
                    }
                    return localizationService.localizedString("serverError", table: "errors")
                case .serverErrorWithDetail(let code, _):
                    if code == 401 {
                        return localizationService.localizedString("pleaseSignIn", table: "errors")
                    }
                    if code == 403 {
                        return localizationService.localizedString("editProfileNoPermission", table: "errors")
                    }
                    if code == 409 {
                        return networkError.errorDescription
                            ?? localizationService.localizedString("emailAlreadyExists", table: "errors")
                    }
                    return networkError.errorDescription ?? localizationService.localizedString("serverError", table: "errors")
                case .networkUnavailable:
                    return localizationService.localizedString("noInternetConnection", table: "errors")
                default:
                    return networkError.errorDescription ?? localizationService.localizedString("serverError", table: "errors")
                }
            }
            if NetworkError.isTransportLikelyNoInternet(error) {
                return localizationService.localizedString("noInternetConnection", table: "errors")
            }
            return error.localizedDescription
        }
    }
}

/// Body for `PATCH /api/auth/me` (only non-`nil` fields are encoded).
struct AuthMePatchBody: Encodable {
    var firstName: String?
    var lastName: String?
    var phone: String?
    var bio: String?
    var language: String?
    var avatarUrl: String?
    var countryCode: String?
    var diverProfile: DiverProfilePayload?
    /// Смена email (если поддерживается бэкендом); `nil` — не отправлять поле.
    var email: String?
}

class AuthenticationService: ObservableObject {
    static let shared = AuthenticationService()

    private static let pendingPostRegistrationProWelcomeKey = "pending_post_registration_pro_welcome"
    private static let dismissedPostRegistrationProWelcomeIdsKey = "dismissed_post_registration_pro_welcome_user_ids"
    
    @Published var currentUser: User?
    @Published var isAuthenticated: Bool = false
    @Published var isLoading: Bool = false
    @Published var error: AuthError?
    /// После входа с временным паролем партнёра — показать экран смены пароля.
    @Published var requiresPasswordReset: Bool = false
    /// Полноэкранный баннер «спасибо за регистрацию + 4 месяца PRO».
    @Published var showPostRegistrationProWelcome: Bool = false
    /// Последний способ входа — для онбординга после Sign in with Apple / Google (Guideline 4).
    @Published private(set) var lastSignInMethod: AuthSignInMethod?
    
    /// Вызывать после успешной **регистрации** (email или Apple/Google из формы регистрации).
    func requestPostRegistrationProWelcomeForNewAccount() {
        UserDefaults.standard.set(true, forKey: Self.pendingPostRegistrationProWelcomeKey)
    }
    
    /// Показать баннер, если регистрация только что прошла и пользователь ещё не закрывал его.
    func presentPostRegistrationProWelcomeIfPending() {
        guard !showPostRegistrationProWelcome else { return }
        guard UserDefaults.standard.bool(forKey: Self.pendingPostRegistrationProWelcomeKey) else { return }
        guard let u = currentUser else { return }
        let dismissed = Set(UserDefaults.standard.stringArray(forKey: Self.dismissedPostRegistrationProWelcomeIdsKey) ?? [])
        guard !dismissed.contains(u.id) else {
            UserDefaults.standard.removeObject(forKey: Self.pendingPostRegistrationProWelcomeKey)
            return
        }
        guard u.role == .diverPro else { return }
        if let exp = u.subscriptionExpiresAt {
            guard exp > Date() else { return }
        } else if u.subscriptionStatus != .active {
            return
        }
        UserDefaults.standard.removeObject(forKey: Self.pendingPostRegistrationProWelcomeKey)
        showPostRegistrationProWelcome = true
    }

    /// Apple/Google login is also used for first-time registration.
    private func requestPostRegistrationProWelcomeIfNewOAuthAccount(
        isNewUser: Bool?,
        createdAt: Date
    ) {
        if isNewUser == true {
            requestPostRegistrationProWelcomeForNewAccount()
            return
        }
        if isNewUser == false { return }
        // Older backends omit `isNewUser`: treat a just-created account as a new registration.
        if Date().timeIntervalSince(createdAt) < 5 * 60 {
            requestPostRegistrationProWelcomeForNewAccount()
        }
    }
    
    func dismissPostRegistrationProWelcome() {
        if let id = currentUser?.id {
            var ids = UserDefaults.standard.stringArray(forKey: Self.dismissedPostRegistrationProWelcomeIdsKey) ?? []
            if !ids.contains(id) {
                ids.append(id)
                UserDefaults.standard.set(ids, forKey: Self.dismissedPostRegistrationProWelcomeIdsKey)
            }
        }
        UserDefaults.standard.removeObject(forKey: Self.pendingPostRegistrationProWelcomeKey)
        showPostRegistrationProWelcome = false
    }
    
    // Helper method to validate authentication state
    func validateAuthentication() {
        if isAuthenticated {
            let hasAccessToken = KeychainService.shared.getAccessToken() != nil
            let hasRefreshToken = KeychainService.shared.getRefreshToken() != nil
            if !hasAccessToken && !hasRefreshToken {
                // Tokens are missing, clear authentication
                let priorUserId = currentUser?.id
                isAuthenticated = false
                currentUser = nil
                clearSession(priorUserId: priorUserId)
            }
        }
    }
    
    private var cancellables = Set<AnyCancellable>()

    private init() {
        // Check for existing session
        loadSavedSession()
        NotificationCenter.default.publisher(for: .diveHubSessionExpired)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in
                guard let self, self.isAuthenticated else { return }
                self.signOut()
            }
            .store(in: &cancellables)
    }
    
    // MARK: - Authentication Methods
    
    func signIn(email: String, password: String) async throws {
        isLoading = true
        error = nil
        
        struct LoginRequest: Codable {
            let email: String
            let password: String
        }
        
        /// Tokens are optional when admin TOTP step-up is required (`requiresTwoFactor` / `preAuthToken`).
        struct LoginResponse: Codable {
            let accessToken: String?
            let refreshToken: String?
            let user: User
            let mustChangePassword: Bool?
            let requiresTwoFactor: Bool?
            let preAuthToken: String?
        }
        
        do {
            let loginRequest = LoginRequest(email: email, password: password)
            
            let response: LoginResponse = try await NetworkService.shared.request(
                endpoint: "/api/auth/login",
                method: .post,
                body: loginRequest
            )

            if response.requiresTwoFactor == true
                || !(response.preAuthToken ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                isLoading = false
                throw AuthError.adminTwoFactorRequired
            }

            guard let access = response.accessToken, let refresh = response.refreshToken,
                  !access.isEmpty, !refresh.isEmpty else {
                isLoading = false
                throw AuthError.serverError
            }
            
            // Сохраняем токены
            NetworkService.shared.saveAuthTokens(
                accessToken: access,
                refreshToken: refresh
            )
            
            // Обновляем пользователя
            currentUser = response.user
            lastSignInMethod = .email
            isAuthenticated = true
            requiresPasswordReset =
                response.mustChangePassword == true
                || response.user.mustChangePassword == true
            saveSession()
            isLoading = false
        } catch let auth as AuthError {
            isLoading = false
            throw auth
        } catch {
            isLoading = false
            if let networkError = error as? NetworkError {
                switch networkError {
                case .serverError(401), .serverErrorWithDetail(401, _):
                    throw AuthError.invalidCredentials
                case .serverError(404), .serverErrorWithDetail(404, _):
                    throw AuthError.backendUnavailable
                case .networkUnavailable:
                    throw AuthError.noInternetConnection
                default:
                    throw AuthError.unknown(error)
                }
            } else {
                throw AuthError.unknown(error)
            }
        }
    }
    
    func signUp(
        email: String,
        password: String,
        username: String,
        countryCode: String,
        personalDataConsent: Bool,
        personalDataConsentText: String
    ) async throws {
        isLoading = true
        error = nil
        
        // Валидация
        guard !email.isEmpty, !password.isEmpty else {
            isLoading = false
            throw AuthError.emptyFields
        }
        
        guard email.contains("@") else {
            isLoading = false
            throw AuthError.invalidEmail
        }
        
        guard password.count >= 8 else {
            isLoading = false
            throw AuthError.weakPassword
        }
        
        let normalizedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard let handle = SocialUsername.normalized(from: username) else {
            isLoading = false
            throw AuthError.invalidUsername
        }
        // Only for the legacy payload: older servers still require first/last name.
        let firstName = handle
        let lastName = handle
        
        struct RegisterRequest: Codable {
            let email: String
            let password: String
            let username: String
            let countryCode: String
            let phone: String?
            let personalDataConsent: Bool
            let personalDataConsentText: String
        }

        // Backward-compatible payload for servers where consent/username fields are not yet in DTO.
        struct LegacyRegisterRequest: Codable {
            let email: String
            let password: String
            let firstName: String
            let lastName: String
            let phone: String?
        }
        
        struct RegisterResponse: Codable {
            let accessToken: String
            let refreshToken: String
            let user: User
        }
        
        do {
            let registerRequest = RegisterRequest(
                email: normalizedEmail,
                password: password,
                username: handle,
                countryCode: countryCode.trimmingCharacters(in: .whitespacesAndNewlines).uppercased(),
                phone: nil,
                personalDataConsent: personalDataConsent,
                personalDataConsentText: personalDataConsentText
            )

            let response: RegisterResponse
            do {
                response = try await NetworkService.shared.request(
                    endpoint: "/api/auth/register",
                    method: .post,
                    body: registerRequest
                )
            } catch let networkError as NetworkError {
                // Legacy fallback: older backend may reject new consent fields as unknown.
                if case .serverErrorWithDetail(let code, let message) = networkError, code == 400 {
                    let lower = message.lowercased()
                    let shouldRetryWithLegacy =
                        !lower.contains("countrycode")
                        && (
                            lower.contains("personaldataconsent")
                            || lower.contains("personaldataconsenttext")
                            || lower.contains("should not exist")
                            || lower.contains("property")
                        )
                    if shouldRetryWithLegacy {
                        let legacyRequest = LegacyRegisterRequest(
                            email: normalizedEmail,
                            password: password,
                            firstName: firstName,
                            lastName: lastName,
                            phone: nil
                        )
                        response = try await NetworkService.shared.request(
                            endpoint: "/api/auth/register",
                            method: .post,
                            body: legacyRequest
                        )
                    } else {
                        throw networkError
                    }
                } else {
                    throw networkError
                }
            }
            
            // Сохраняем токены
            NetworkService.shared.saveAuthTokens(
                accessToken: response.accessToken,
                refreshToken: response.refreshToken
            )
            
            currentUser = response.user
            lastSignInMethod = .email
            isAuthenticated = true
            requiresPasswordReset = false
            saveSession()
            requestPostRegistrationProWelcomeForNewAccount()
            isLoading = false
        } catch {
            isLoading = false
            if let networkError = error as? NetworkError {
                switch networkError {
                case .serverError(400):
                    throw AuthError.unknown(networkError)
                case .serverError(409):
                    throw AuthError.emailAlreadyExists
                case .serverErrorWithDetail(let code, let message):
                    let lower = message.lowercased()
                    if code == 409 && lower.contains("username already taken") {
                        throw AuthError.usernameTaken
                    } else if code == 400 && lower.contains("invalid username") {
                        throw AuthError.invalidUsername
                    } else if code == 409
                        || (code == 400 && (lower.contains("already exists") || lower.contains("user with this email")))
                    {
                        throw AuthError.emailAlreadyExists
                    } else if code == 404 {
                        throw AuthError.backendUnavailable
                    } else {
                        // Preserve backend validation/diagnostic text in UI.
                        throw AuthError.unknown(networkError)
                    }
                case .serverError(404):
                    throw AuthError.backendUnavailable
                case .networkUnavailable:
                    throw AuthError.noInternetConnection
                default:
                    throw AuthError.unknown(networkError)
                }
            } else {
                throw AuthError.unknown(error)
            }
        }
    }
    
    func signOut() {
        let priorUserId = currentUser?.id
        // Capture tokens before wipe; revoke on server (best-effort) so stolen
        // refresh/access JWTs cannot outlive local sign-out.
        let refresh = KeychainService.shared.getRefreshToken()
        let access = KeychainService.shared.getAccessToken()
        // Capture before clearSession wipes lastRegistered APNs token (Android parity).
        let pushToken = PushTokenStore.lastRegisteredToken
            ?? PushTokenStore.pendingToken
        currentUser = nil
        isAuthenticated = false
        lastSignInMethod = nil
        NetworkService.shared.clearAuthTokens()
        AppIconBadgeSync.clear()
        clearSession(priorUserId: priorUserId)
        if (refresh != nil && !(refresh?.isEmpty ?? true)) ||
            (access != nil && !(access?.isEmpty ?? true)) {
            Task {
                struct LogoutBody: Codable {
                    let refreshToken: String?
                    let accessToken: String?
                    let allSessions: Bool?
                    /// This device only — server must not wipe other devices' push bindings.
                    let pushToken: String?
                }
                struct LogoutOk: Codable {
                    let ok: Bool?
                }
                let trimmedPush = pushToken?.trimmingCharacters(in: .whitespacesAndNewlines)
                _ = try? await NetworkService.shared.request(
                    endpoint: "/api/auth/logout",
                    method: .post,
                    body: LogoutBody(
                        // Always send both — server denylists access jti; tip-stored
                        // access_jti covers refresh-only legacy clients.
                        refreshToken: refresh,
                        accessToken: access,
                        // Single-device: revoke this refresh + denylist this access jti.
                        allSessions: false,
                        pushToken: (trimmedPush?.isEmpty == false) ? trimmedPush : nil
                    ),
                    allowsAuthRetry: false
                ) as LogoutOk
            }
        }
    }
    
    func updateUser(_ user: User) {
        let apply = {
            self.currentUser = user
            self.saveSession()
        }
        if Thread.isMainThread {
            apply()
        } else {
            DispatchQueue.main.async(execute: apply)
        }
    }

    /// PATCH `/api/auth/me` — partial update; optional fields omitted when `nil`.
    func patchAuthenticatedProfile(_ patch: AuthMePatchBody) async throws -> User {
        isLoading = true
        error = nil
        defer { isLoading = false }
        do {
            let user: User = try await NetworkService.shared.request(
                endpoint: "/api/auth/me",
                method: .patch,
                body: patch
            )
            await MainActor.run {
                self.currentUser = user
                self.saveSession()
            }
            return user
        } catch {
            if let networkError = error as? NetworkError {
                switch networkError {
                case .networkUnavailable:
                    throw AuthError.noInternetConnection
                default:
                    throw AuthError.unknown(error)
                }
            }
            throw AuthError.unknown(error)
        }
    }

    /// Confirm pending email change (OTP to new address). Rotates session tokens.
    func confirmEmailChange(code: String) async throws -> User {
        struct Body: Codable { let code: String }
        struct Response: Codable {
            let accessToken: String?
            let refreshToken: String?
            let user: User
        }
        isLoading = true
        error = nil
        defer { isLoading = false }
        do {
            let response: Response = try await NetworkService.shared.request(
                endpoint: "/api/auth/email/confirm",
                method: .post,
                body: Body(code: code.trimmingCharacters(in: .whitespacesAndNewlines))
            )
            if let access = response.accessToken, let refresh = response.refreshToken,
               !access.isEmpty, !refresh.isEmpty {
                NetworkService.shared.saveAuthTokens(accessToken: access, refreshToken: refresh)
            }
            await MainActor.run {
                self.currentUser = response.user
                self.saveSession()
            }
            return response.user
        } catch {
            if let networkError = error as? NetworkError {
                switch networkError {
                case .networkUnavailable:
                    throw AuthError.noInternetConnection
                default:
                    throw AuthError.unknown(error)
                }
            }
            throw AuthError.unknown(error)
        }
    }

    /// Detach Apple/Google after password step-up. Rotates session tokens.
    func unlinkOAuthProvider(provider: String, password: String) async throws {
        struct Body: Codable {
            let provider: String
            let password: String
        }
        struct Response: Codable {
            let accessToken: String
            let refreshToken: String
            let user: User
            let mustChangePassword: Bool?
            let unlinked: String?
        }
        isLoading = true
        error = nil
        defer { isLoading = false }
        let response: Response = try await NetworkService.shared.request(
            endpoint: "/api/auth/oauth/unlink",
            method: .post,
            body: Body(
                provider: provider.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
                password: password
            )
        )
        NetworkService.shared.saveAuthTokens(
            accessToken: response.accessToken,
            refreshToken: response.refreshToken
        )
        currentUser = response.user
        requiresPasswordReset =
            response.mustChangePassword == true
            || response.user.mustChangePassword == true
        saveSession()
    }

    /// Link Google/Apple to an existing account after password or email OTP step-up.
    func confirmOAuthLink(
        provider: String,
        idToken: String,
        password: String?,
        emailCode: String?,
        personalDataConsent: Bool,
        personalDataConsentText: String
    ) async throws {
        struct Body: Codable {
            let idToken: String
            let provider: String
            let password: String?
            let emailCode: String?
            let personalDataConsent: Bool
            let personalDataConsentText: String
        }
        struct Response: Codable {
            let accessToken: String
            let refreshToken: String
            let user: User
            let mustChangePassword: Bool?
        }
        isLoading = true
        error = nil
        defer { isLoading = false }
        let response: Response = try await NetworkService.shared.request(
            endpoint: "/api/auth/oauth/link",
            method: .post,
            body: Body(
                idToken: idToken,
                provider: provider,
                password: {
                    let t = password?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                    return t.isEmpty ? nil : t
                }(),
                emailCode: {
                    let t = emailCode?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                    return t.isEmpty ? nil : t
                }(),
                personalDataConsent: personalDataConsent,
                personalDataConsentText: personalDataConsentText
            )
        )
        NetworkService.shared.saveAuthTokens(
            accessToken: response.accessToken,
            refreshToken: response.refreshToken
        )
        currentUser = response.user
        switch provider.lowercased() {
        case "apple": lastSignInMethod = .apple
        case "google": lastSignInMethod = .google
        default: break
        }
        isAuthenticated = true
        requiresPasswordReset =
            response.mustChangePassword == true
            || response.user.mustChangePassword == true
        saveSession()
    }

    func sendOAuthLinkCode(
        provider: String,
        idToken: String,
        personalDataConsent: Bool,
        personalDataConsentText: String
    ) async throws {
        struct Body: Codable {
            let idToken: String
            let provider: String
            let personalDataConsent: Bool
            let personalDataConsentText: String
        }
        struct Response: Codable {
            let message: String?
        }
        _ = try await NetworkService.shared.request(
            endpoint: "/api/auth/oauth/link/send-code",
            method: .post,
            body: Body(
                idToken: idToken,
                provider: provider,
                personalDataConsent: personalDataConsent,
                personalDataConsentText: personalDataConsentText
            )
        ) as Response
    }

    /// Подтягивает профиль с сервера (в т.ч. `diveCenterId` после правок бэкенда / привязки owner).
    /// - Returns: `nil` on success; the underlying error when offline/unauthenticated or `/auth/me` failed
    ///   (keeps the local user snapshot — callers must not treat failure as an empty remote profile).
    @discardableResult
    func refreshSessionUserFromServer() async -> Error? {
        guard isAuthenticated else {
            return NetworkError.networkUnavailable
        }
        do {
            let user: User = try await NetworkService.shared.request(
                endpoint: "/api/auth/me",
                method: .get
            )
            await MainActor.run {
                self.updateUser(user)
            }
            return nil
        } catch {
            // Keep local user snapshot; surface failure to callers (e.g. gear sync).
            return error
        }
    }
    
    // MARK: - Session Management
    
    private func saveSession() {
        if let user = currentUser,
           let encoded = try? JSONEncoder().encode(user) {
            UserDefaults.standard.set(encoded, forKey: "current_user")
            UserDefaults.standard.set(true, forKey: "is_authenticated")
        }
    }
    
    private func loadSavedSession() {
        if let data = UserDefaults.standard.data(forKey: "current_user"),
           let user = try? JSONDecoder().decode(User.self, from: data) {
            currentUser = user
            // Check if tokens exist in Keychain - if not, user is not authenticated
            let hasAccessToken = KeychainService.shared.getAccessToken() != nil
            let hasRefreshToken = KeychainService.shared.getRefreshToken() != nil
            let savedAuthState = UserDefaults.standard.bool(forKey: "is_authenticated")
            isAuthenticated = savedAuthState && (hasAccessToken || hasRefreshToken)

            // If tokens are missing but session says authenticated, clear the session
            if !isAuthenticated && savedAuthState {
                clearSession()
                currentUser = nil
            } else if isAuthenticated {
                requiresPasswordReset = currentUser?.mustChangePassword == true
            }
        }
    }
    
    private func clearSession(priorUserId: String? = nil) {
        let gearUserId = priorUserId ?? currentUser?.id
        UserDefaults.standard.removeObject(forKey: "current_user")
        UserDefaults.standard.removeObject(forKey: "is_authenticated")
        PushTokenStore.clearSessionTokens()
        requiresPasswordReset = false
        // Stop GPS so a prior shareLocation session cannot keep publishing after logout.
        LocationSharingService.shared.stopUpdates()
        // Prevent User A's pending offline creates from flushing under User B.
        StorageService.shared.clearOfflineDiveLogQueues()
        // Processing gallery was device-global — wipe so B never sees/re-uploads A's media.
        DiveEditorRecentStore.shared.clearSession()
        // Gear kits were device-global — clear scoped + legacy keys so B never sees A's sizes.
        GearProfilesView.clearStoredProfiles(forUserId: gearUserId)
        // Achievements were keyed `"me"` — clear scoped + legacy so B never syncs A's unlocks.
        AchievementPersistence.clearForUser(userId: gearUserId)
        Task { @MainActor in
            AchievementUnlockPresenter.shared.clearQueue()
        }
    }

    func changePasswordAndCompleteSetup(currentPassword: String, newPassword: String) async throws {
        isLoading = true
        error = nil
        defer { isLoading = false }

        struct Body: Codable {
            let currentPassword: String
            let newPassword: String
        }
        struct Res: Codable {
            let ok: Bool
            let user: User
        }

        let body = Body(currentPassword: currentPassword, newPassword: newPassword)
        let res: Res = try await NetworkService.shared.request(
            endpoint: "/api/auth/password",
            method: .patch,
            body: body
        )
        var u = res.user
        u.mustChangePassword = false
        currentUser = u
        requiresPasswordReset = false
        saveSession()
    }
    
    // MARK: - Password Recovery
    
    /// Same rules as API + Android: trim and lowercase (email DB matching).
    private func normalizedPasswordResetEmail(_ raw: String) -> String {
        raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }

    /// Strip spaces/thin spaces from pasted email codes (e.g. "1 8 4 1 2 3").
    private func normalizedPasswordResetCode(_ raw: String) -> String {
        raw.filter { !$0.isWhitespace }
    }

    /// Nest returns `.serverErrorWithDetail` with English messages; map to localized AuthError.
    private func mapPasswordResetNetworkError(_ networkError: NetworkError) -> AuthError {
        switch networkError {
        case .serverError(410), .serverErrorWithDetail(410, _):
            return .verificationCodeExpired
        case .serverError(404), .serverErrorWithDetail(404, _):
            return .verificationCodeNotFound
        case .serverError(400):
            return .invalidVerificationCode
        case .serverErrorWithDetail(400, let message):
            let lower = message.lowercased()
            if lower.contains("expired") {
                return .verificationCodeExpired
            }
            if lower.contains("not found") {
                return .verificationCodeNotFound
            }
            return .invalidVerificationCode
        case .networkUnavailable:
            return .noInternetConnection
        default:
            return .unknown(networkError)
        }
    }
    
    func requestPasswordReset(email: String) async throws {
        isLoading = true
        error = nil
        
        guard !email.isEmpty else {
            isLoading = false
            throw AuthError.emptyFields
        }
        
        guard email.contains("@") else {
            isLoading = false
            throw AuthError.invalidEmail
        }
        
        struct PasswordResetRequest: Codable {
            let email: String
        }
        
        struct PasswordResetResponse: Codable {
            let message: String
            let resetCode: String?
            let note: String?
        }

        do {
            let request = PasswordResetRequest(email: normalizedPasswordResetEmail(email))
            let response: PasswordResetResponse = try await NetworkService.shared.request(
                endpoint: "/api/auth/forgot-password",
                method: .post,
                body: request
            )
            #if DEBUG
            if let resetCode = response.resetCode {
                print("Password reset code (debug API response): \(resetCode)")
            }
            #endif
            isLoading = false
        } catch {
            isLoading = false
            if let networkError = error as? NetworkError {
                switch networkError {
                case .networkUnavailable:
                    throw AuthError.noInternetConnection
                default:
                    throw AuthError.unknown(error)
                }
            } else {
                throw AuthError.unknown(error)
            }
        }
    }
    
    func verifyResetCode(email: String, code: String) async throws {
        isLoading = true
        error = nil
        
        guard !email.isEmpty, !code.isEmpty else {
            isLoading = false
            throw AuthError.emptyFields
        }
        
        struct VerifyCodeRequest: Codable {
            let email: String
            let code: String
        }
        
        struct VerifyCodeResponse: Codable {
            let message: String
            let token: String? // Reset token for password reset
        }
        
        do {
            let request = VerifyCodeRequest(
                email: normalizedPasswordResetEmail(email),
                code: normalizedPasswordResetCode(code)
            )
            let _: VerifyCodeResponse = try await NetworkService.shared.request(
                endpoint: "/api/auth/verify-reset-code",
                method: .post,
                body: request
            )
            isLoading = false
        } catch {
            isLoading = false
            if let networkError = error as? NetworkError {
                throw mapPasswordResetNetworkError(networkError)
            } else if error is AuthError {
                throw error
            } else {
                throw AuthError.unknown(error)
            }
        }
    }
    
    func resetPassword(email: String, code: String, newPassword: String) async throws {
        isLoading = true
        error = nil
        
        guard !email.isEmpty, !code.isEmpty, !newPassword.isEmpty else {
            isLoading = false
            throw AuthError.emptyFields
        }
        
        guard newPassword.count >= 8 else {
            isLoading = false
            throw AuthError.weakPassword
        }
        
        struct ResetPasswordRequest: Codable {
            let email: String
            let code: String
            let newPassword: String
        }
        
        struct ResetPasswordResponse: Codable {
            let message: String
        }
        
        do {
            let request = ResetPasswordRequest(
                email: normalizedPasswordResetEmail(email),
                code: normalizedPasswordResetCode(code),
                newPassword: newPassword
            )
            let _: ResetPasswordResponse = try await NetworkService.shared.request(
                endpoint: "/api/auth/reset-password",
                method: .post,
                body: request
            )
            isLoading = false
        } catch {
            isLoading = false
            if let networkError = error as? NetworkError {
                throw mapPasswordResetNetworkError(networkError)
            } else if error is AuthError {
                throw error
            } else {
                throw AuthError.unknown(error)
            }
        }
    }
    
    // MARK: - OAuth Authentication

    /// Session for an existing account, or a pending signup when the server deferred creating a new one.
    private struct OAuthSignInResponse: Decodable {
        let accessToken: String?
        let refreshToken: String?
        let user: User?
        let mustChangePassword: Bool?
        let isNewUser: Bool?
        let requiresSignupCompletion: Bool?
        let signupToken: String?
        let provider: String?
        let email: String?
        let suggestedUsername: String?
        let firstName: String?
        let lastName: String?
    }

    private func applyOAuthResponse(
        _ response: OAuthSignInResponse,
        method: AuthSignInMethod
    ) throws -> PendingOAuthSignup? {
        if response.requiresSignupCompletion == true, let token = response.signupToken, !token.isEmpty {
            return PendingOAuthSignup(
                provider: method,
                signupToken: token,
                email: response.email,
                suggestedUsername: response.suggestedUsername,
                firstName: response.firstName,
                lastName: response.lastName
            )
        }
        guard let accessToken = response.accessToken,
              let refreshToken = response.refreshToken,
              let user = response.user else {
            throw AuthError.serverError
        }
        NetworkService.shared.saveAuthTokens(accessToken: accessToken, refreshToken: refreshToken)
        currentUser = user
        lastSignInMethod = method
        isAuthenticated = true
        requiresPasswordReset = response.mustChangePassword == true || user.mustChangePassword == true
        saveSession()
        requestPostRegistrationProWelcomeIfNewOAuthAccount(
            isNewUser: response.isNewUser,
            createdAt: user.createdAt
        )
        return nil
    }

    /// Creates the Apple/Google account only after the user confirmed nickname, name and avatar.
    func completeOAuthSignup(
        _ pending: PendingOAuthSignup,
        username: String,
        countryCode: String,
        firstName: String?,
        lastName: String?,
        avatarPresetURL: String?
    ) async throws {
        struct CompleteSignupRequest: Encodable {
            let signupToken: String
            let username: String
            let countryCode: String
            let firstName: String?
            let lastName: String?
            let avatarUrl: String?
        }
        isLoading = true
        error = nil
        defer { isLoading = false }
        do {
            let response: OAuthSignInResponse = try await NetworkService.shared.request(
                endpoint: "/api/auth/oauth/complete-signup",
                method: .post,
                body: CompleteSignupRequest(
                    signupToken: pending.signupToken,
                    username: username,
                    countryCode: countryCode.trimmingCharacters(in: .whitespacesAndNewlines).uppercased(),
                    firstName: firstName,
                    lastName: lastName,
                    avatarUrl: avatarPresetURL
                )
            )
            _ = try applyOAuthResponse(response, method: pending.provider)
        } catch let authError as AuthError {
            throw authError
        } catch {
            if let networkError = error as? NetworkError {
                switch networkError {
                case .serverError(409), .serverErrorWithDetail(409, _):
                    throw AuthError.usernameTaken
                case .serverError(400), .serverErrorWithDetail(400, _):
                    throw AuthError.invalidUsername
                case .serverError(401), .serverErrorWithDetail(401, _):
                    throw AuthError.oauthSignupExpired
                case .serverError(503), .serverErrorWithDetail(503, _):
                    throw AuthError.backendUnavailable
                case .networkUnavailable:
                    throw AuthError.noInternetConnection
                default:
                    throw AuthError.unknown(error)
                }
            }
            throw AuthError.unknown(error)
        }
    }

    @discardableResult
    func signInWithApple(
        authorization: ASAuthorization,
        personalDataConsent: Bool,
        personalDataConsentText: String
    ) async throws -> PendingOAuthSignup? {
        isLoading = true
        error = nil
        
        guard let appleIDCredential = authorization.credential as? ASAuthorizationAppleIDCredential else {
            isLoading = false
            throw AuthError.invalidCredentials
        }
        
        guard let identityToken = appleIDCredential.identityToken else {
            isLoading = false
            throw AuthError.invalidCredentials
        }
        
        guard let idTokenString = String(data: identityToken, encoding: .utf8) else {
            isLoading = false
            throw AuthError.invalidCredentials
        }
        
        // Extract user info
        let email = appleIDCredential.email
        let fullName = appleIDCredential.fullName
        let firstName = fullName?.givenName ?? ""
        let lastName = fullName?.familyName ?? ""
        if !firstName.isEmpty || !lastName.isEmpty || email != nil {
            AppleSignInProfileCache.save(
                firstName: firstName.isEmpty ? nil : firstName,
                lastName: lastName.isEmpty ? nil : lastName,
                email: email
            )
        }
        
        // Send to backend
        struct AppleSignInRequest: Codable {
            let idToken: String
            let email: String?
            let firstName: String?
            let lastName: String?
            let personalDataConsent: Bool
            let personalDataConsentText: String
            let deferNewAccount: Bool
        }
        
        do {
            let request = AppleSignInRequest(
                idToken: idTokenString,
                email: email,
                firstName: firstName.isEmpty ? nil : firstName,
                lastName: lastName.isEmpty ? nil : lastName,
                personalDataConsent: personalDataConsent,
                personalDataConsentText: personalDataConsentText,
                deferNewAccount: true
            )
            
            let response: OAuthSignInResponse = try await NetworkService.shared.request(
                endpoint: "/api/auth/apple",
                method: .post,
                body: request
            )
            let pending = try applyOAuthResponse(response, method: .apple)
            isLoading = false
            return pending
        } catch {
            isLoading = false
            if AuthError.isOAuthLinkRequiredConflict(error) {
                throw AuthError.oauthLinkRequired(provider: "apple", idToken: idTokenString)
            }
            if let networkError = error as? NetworkError {
                switch networkError {
                case .serverError(401), .serverErrorWithDetail(401, _):
                    throw AuthError.invalidCredentials
                case .serverError(404), .serverErrorWithDetail(404, _):
                    throw AuthError.backendUnavailable
                case .serverError(503), .serverErrorWithDetail(503, _):
                    throw AuthError.backendUnavailable
                case .networkUnavailable:
                    throw AuthError.noInternetConnection
                default:
                    throw AuthError.unknown(error)
                }
            } else {
                throw AuthError.unknown(error)
            }
        }
    }
    
    @discardableResult
    func signInWithGoogle(
        idToken: String,
        accessToken: String?,
        email: String?,
        fullName: String?,
        personalDataConsent: Bool,
        personalDataConsentText: String
    ) async throws -> PendingOAuthSignup? {
        isLoading = true
        error = nil
        
        guard !idToken.isEmpty else {
            isLoading = false
            throw AuthError.invalidCredentials
        }
        
        // Extract name components
        let nameComponents = (fullName ?? "").components(separatedBy: " ")
        let firstName = nameComponents.first ?? ""
        let lastName = nameComponents.count > 1 ? nameComponents.dropFirst().joined(separator: " ") : ""
        
        struct GoogleSignInRequest: Codable {
            let idToken: String
            let accessToken: String?
            let email: String?
            let firstName: String?
            let lastName: String?
            let personalDataConsent: Bool
            let personalDataConsentText: String
            let deferNewAccount: Bool
        }
        
        do {
            let request = GoogleSignInRequest(
                idToken: idToken,
                accessToken: accessToken,
                email: email,
                firstName: firstName.isEmpty ? nil : firstName,
                lastName: lastName.isEmpty ? nil : lastName,
                personalDataConsent: personalDataConsent,
                personalDataConsentText: personalDataConsentText,
                deferNewAccount: true
            )
            
            let response: OAuthSignInResponse = try await NetworkService.shared.request(
                endpoint: "/api/auth/google",
                method: .post,
                body: request
            )
            let pending = try applyOAuthResponse(response, method: .google)
            isLoading = false
            return pending
        } catch {
            isLoading = false
            if AuthError.isOAuthLinkRequiredConflict(error) {
                throw AuthError.oauthLinkRequired(provider: "google", idToken: idToken)
            }
            if let networkError = error as? NetworkError {
                switch networkError {
                case .serverError(401), .serverErrorWithDetail(401, _):
                    throw AuthError.invalidCredentials
                case .serverError(404), .serverErrorWithDetail(404, _):
                    throw AuthError.backendUnavailable
                case .serverError(503), .serverErrorWithDetail(503, _):
                    throw AuthError.backendUnavailable
                case .networkUnavailable:
                    throw AuthError.noInternetConnection
                default:
                    throw AuthError.unknown(error)
                }
            } else {
                throw AuthError.unknown(error)
            }
        }
    }
    
}
