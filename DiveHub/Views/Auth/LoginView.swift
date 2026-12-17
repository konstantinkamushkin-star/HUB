//
//  LoginView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import AuthenticationServices
import Foundation

struct LoginView: View {
    @StateObject private var authService = AuthenticationService.shared
    @StateObject private var localizationService = LocalizationService.shared
    @State private var email = ""
    @State private var password = ""
    @State private var showSignUp = false
    @State private var showForgotPassword = false
    @State private var showDiveCenterRegistration = false
    @State private var pendingOAuthProvider: OAuthConsentProvider?
    @State private var showOAuthConsentSheet = false
    @State private var pendingOAuthLink: PendingOAuthLink?
    @State private var showOAuthLinkSheet = false
    /// Held until the consent sheet is gone, then shown as the sign-up form.
    @State private var queuedOAuthSignup: PendingOAuthSignup?
    @State private var pendingOAuthSignup: PendingOAuthSignup?
    @State private var errorMessage: String?
    
    var body: some View {
        VStack(spacing: 24) {
            // Logo/Header
            VStack(spacing: 8) {
                DiveHubLogoMark(color: .divePrimary)
                    .aspectRatio(1, contentMode: .fit)
                    .frame(width: 92, height: 92)
                Text(AppBrand.name)
                    .font(.largeTitle)
                    .fontWeight(.bold)
                #if DEBUG
                Text(email.isEmpty || password.isEmpty ? "prefill:off" : "prefill:on")
                    .font(.caption2)
                    .foregroundColor(.secondary)
                    .accessibilityIdentifier("auth_prefill_status")
                #endif
            }
            .padding(.top, 60)
            .onAppear {
                applyUITestPrefillIfNeeded()
                #if DEBUG
                if ProcessInfo.processInfo.arguments.contains(where: {
                    $0 == "-DH_UI_TEST_AUTOSUBMIT"
                        || $0 == "DH_UI_TEST_AUTOSUBMIT"
                        || $0.hasPrefix("DH_UI_TEST_AUTOSUBMIT=")
                }) {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) {
                        signIn()
                    }
                }
                #endif
            }
            
            // Form
            VStack(spacing: 16) {
                TextField(localizationService.localizedString("email", table: "common"), text: $email)
                    .textFieldStyle(RoundedBorderTextFieldStyle())
                    .keyboardType(.emailAddress)
                    .autocapitalization(.none)
                    .accessibilityIdentifier("auth_email")
                
                SecureField(localizationService.localizedString("password", table: "auth"), text: $password)
                    .textFieldStyle(RoundedBorderTextFieldStyle())
                    .accessibilityIdentifier("auth_password")
                
                // Forgot Password Link
                HStack {
                    Spacer()
                    Button(localizationService.localizedString("forgotPasswordQuestion", table: "auth")) {
                        showForgotPassword = true
                    }
                    .font(.caption)
                    .foregroundColor(.divePrimary)
                    .accessibilityIdentifier("auth_forgot_password")
                }
                
                if let error = errorMessage {
                    Text(error)
                        .font(.caption)
                        .foregroundColor(.red)
                        .accessibilityIdentifier("auth_error")
                }
                
                Button(action: signIn) {
                    if authService.isLoading {
                        ProgressView()
                            .progressViewStyle(CircularProgressViewStyle(tint: .white))
                    } else {
                        Text(localizationService.localizedString("signIn", table: "auth"))
                            .font(.headline)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding()
                .background(Color.divePrimary)
                .foregroundColor(.white)
                .cornerRadius(12)
                .disabled(authService.isLoading || email.isEmpty || password.isEmpty)
                .accessibilityIdentifier("auth_sign_in")
                
                // Divider
                HStack {
                    Rectangle()
                        .fill(Color.gray.opacity(0.3))
                        .frame(height: 1)
                    Text(localizationService.localizedString("or", table: "auth"))
                        .font(.caption)
                        .foregroundColor(.secondary)
                        .padding(.horizontal, 8)
                    Rectangle()
                        .fill(Color.gray.opacity(0.3))
                        .frame(height: 1)
                }
                .padding(.vertical, 8)

                VStack(spacing: 12) {
                    Button(action: { beginOAuthSignIn(.apple) }) {
                        HStack(spacing: 10) {
                            Image(systemName: "applelogo")
                                .font(.title3)
                            Text(localizationService.localizedString("signInWithApple", table: "auth"))
                                .fontWeight(.semibold)
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: 50)
                        .foregroundColor(.white)
                        .background(Color.black)
                        .cornerRadius(12)
                    }
                    .buttonStyle(.plain)
                    .disabled(authService.isLoading)

                    Button(action: { beginOAuthSignIn(.google) }) {
                        GoogleSignInBrandButtonLabel(
                            title: localizationService.localizedString("signInWithGoogle", table: "auth")
                        )
                    }
                    .buttonStyle(.plain)
                    .disabled(authService.isLoading)
                }
            }
            .padding(.horizontal)

            Button {
                showDiveCenterRegistration = true
            } label: {
                Text(localizationService.localizedString("diveCenterPartnerRegistration", table: "auth"))
                    .font(.subheadline)
                    .fontWeight(.medium)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .background(Color.divePrimary.opacity(0.12))
                    .foregroundColor(.divePrimary)
                    .cornerRadius(12)
            }
            .padding(.horizontal)
            
            // Sign Up Link
            HStack {
                Text(localizationService.localizedString("dontHaveAccount", table: "auth"))
                Button(localizationService.localizedString("signUp", table: "auth")) {
                    showSignUp = true
                }
                .foregroundColor(.divePrimary)
            }
            
            Spacer()
        }
        .sheet(isPresented: $showSignUp) {
            SignUpView()
        }
        .sheet(isPresented: $showForgotPassword) {
            ForgotPasswordView()
        }
        .sheet(isPresented: $showDiveCenterRegistration) {
            DiveCenterRegistrationView()
        }
        .sheet(isPresented: $showOAuthConsentSheet, onDismiss: {
            pendingOAuthProvider = nil
            if let queued = queuedOAuthSignup {
                queuedOAuthSignup = nil
                pendingOAuthSignup = queued
            }
        }) {
            OAuthPersonalDataConsentSheet(
                onAccept: {
                    Task {
                        await completeOAuthSignInAfterConsent()
                        showOAuthConsentSheet = false
                    }
                },
                onCancel: {
                    pendingOAuthProvider = nil
                    showOAuthConsentSheet = false
                }
            )
        }
        .sheet(isPresented: $showOAuthLinkSheet, onDismiss: {
            pendingOAuthLink = nil
        }) {
            if let pending = pendingOAuthLink {
                OAuthLinkConfirmSheet(
                    pending: pending,
                    onLinked: {
                        pendingOAuthLink = nil
                        showOAuthLinkSheet = false
                    },
                    onCancel: {
                        pendingOAuthLink = nil
                        showOAuthLinkSheet = false
                    }
                )
            }
        }
        .sheet(item: $pendingOAuthSignup) { pending in
            OAuthSignupView(
                pending: pending,
                onCancel: { pendingOAuthSignup = nil },
                onCreated: { pendingOAuthSignup = nil }
            )
            .environmentObject(authService)
        }
    }
    
    private func signIn() {
        // Validate input
        guard !email.isEmpty, !password.isEmpty else {
            errorMessage = localizationService.localizedString("pleaseEnterEmailAndPassword", table: "auth")
            return
        }
        
        // Enhanced email validation
        let emailRegex = "[A-Z0-9a-z._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,64}"
        let emailPredicate = NSPredicate(format:"SELF MATCHES %@", emailRegex)
        guard email.contains("@") && emailPredicate.evaluate(with: email) else {
            errorMessage = localizationService.localizedString("pleaseEnterValidEmail", table: "auth")
            return
        }
        
        errorMessage = nil
        Task {
            do {
                try await authService.signIn(email: email, password: password)
            } catch {
                await MainActor.run {
                    if let authError = error as? AuthError {
                        errorMessage = authError.errorDescription
                    } else {
                        errorMessage = NetworkError.userFacingMessage(error)
                    }
                }
            }
        }
    }
    
    private func beginOAuthSignIn(_ provider: OAuthConsentProvider) {
        errorMessage = nil
        pendingOAuthProvider = provider
        showOAuthConsentSheet = true
    }

    /// Maestro / XCUITest prefill (DEBUG only).
    /// Maestro: `launchApp.arguments.DH_UI_TEST_EMAIL` / `DH_UI_TEST_PASSWORD`
    private func applyUITestPrefillIfNeeded() {
        #if DEBUG
        let env = ProcessInfo.processInfo.environment
        if let e = env["DH_UI_TEST_EMAIL"], !e.isEmpty {
            email = e
        }
        if let p = env["DH_UI_TEST_PASSWORD"], !p.isEmpty {
            password = p
        }
        // Maestro iOS launch arguments: often `-KEY` `value` pairs or `KEY=value`
        let args = ProcessInfo.processInfo.arguments
        for i in 0..<args.count {
            let a = args[i]
            if a == "-DH_UI_TEST_EMAIL" || a == "DH_UI_TEST_EMAIL", i + 1 < args.count {
                email = args[i + 1]
            } else if a.hasPrefix("-DH_UI_TEST_EMAIL=") {
                email = String(a.dropFirst("-DH_UI_TEST_EMAIL=".count))
            } else if a.hasPrefix("DH_UI_TEST_EMAIL=") {
                email = String(a.dropFirst("DH_UI_TEST_EMAIL=".count))
            }
            if a == "-DH_UI_TEST_PASSWORD" || a == "DH_UI_TEST_PASSWORD", i + 1 < args.count {
                password = args[i + 1]
            } else if a.hasPrefix("-DH_UI_TEST_PASSWORD=") {
                password = String(a.dropFirst("-DH_UI_TEST_PASSWORD=".count))
            } else if a.hasPrefix("DH_UI_TEST_PASSWORD=") {
                password = String(a.dropFirst("DH_UI_TEST_PASSWORD=".count))
            }
        }
        #endif
    }

    @MainActor
    private func completeOAuthSignInAfterConsent() async {
        guard let provider = pendingOAuthProvider else { return }
        pendingOAuthProvider = nil
        switch await OAuthSignInAfterConsent.perform(provider: provider, authService: authService) {
        case .success, .cancelled:
            errorMessage = nil
        case .failed(let message):
            errorMessage = message
        case .linkRequired(let pending):
            errorMessage = localizationService.localizedString("oauthLinkRequired", table: "errors")
            pendingOAuthLink = pending
            showOAuthLinkSheet = true
        case .signupRequired(let pending):
            errorMessage = nil
            queuedOAuthSignup = pending
        }
    }
}

struct SignUpView: View {
    @StateObject private var authService = AuthenticationService.shared
    @StateObject private var localizationService = LocalizationService.shared
    @Environment(\.dismiss) var dismiss
    @State private var username = ""
    @State private var email = ""
    @State private var password = ""
    @State private var showPassword = false
    @State private var personalDataConsentAccepted = false
    @State private var usernameFieldError: String?
    @State private var pendingOAuthProvider: OAuthConsentProvider?
    @State private var showOAuthConsentSheet = false
    @State private var pendingOAuthLink: PendingOAuthLink?
    @State private var showOAuthLinkSheet = false
    /// Held until the consent sheet is gone, then shown as the sign-up form.
    @State private var queuedOAuthSignup: PendingOAuthSignup?
    @State private var pendingOAuthSignup: PendingOAuthSignup?
    @State private var errorMessage: String?
    @State private var emailFieldError: String?
    @State private var passwordFieldError: String?
    @State private var avatarPresetURL: String?
    @State private var avatarImage: UIImage?
    @State private var countryCode = ""

    private var emailTrimmed: String { email.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var passwordTrimmed: String { password.trimmingCharacters(in: .whitespacesAndNewlines) }

    private var passwordStrengthLabel: String {
        let p = passwordTrimmed
        if p.count < 8 { return localizationService.localizedString("passwordStrengthWeak", table: "onboarding") }
        let hasLetter = p.rangeOfCharacter(from: .letters) != nil
        let hasNumber = p.rangeOfCharacter(from: .decimalDigits) != nil
        if !hasLetter || !hasNumber { return localizationService.localizedString("passwordStrengthWeak", table: "onboarding") }
        if p.count >= 12 { return localizationService.localizedString("passwordStrengthStrong", table: "onboarding") }
        return localizationService.localizedString("passwordStrengthOk", table: "onboarding")
    }

    private var passwordStrengthColor: Color {
        let p = passwordTrimmed
        if p.count < 8 { return .red.opacity(0.8) }
        let hasLetter = p.rangeOfCharacter(from: .letters) != nil
        let hasNumber = p.rangeOfCharacter(from: .decimalDigits) != nil
        if !hasLetter || !hasNumber { return .orange }
        if p.count >= 12 { return .green }
        return .yellow.opacity(0.9)
    }

    private var isCreateButtonDisabled: Bool {
        if authService.isLoading || !personalDataConsentAccepted { return true }
        if countryCode.count != 2 { return true }
        if SocialUsername.normalized(from: username) == nil { return true }
        if emailTrimmed.isEmpty || passwordTrimmed.isEmpty { return true }
        let emailRegex = "[A-Z0-9a-z._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,64}"
        let emailPredicate = NSPredicate(format: "SELF MATCHES %@", emailRegex)
        guard emailPredicate.evaluate(with: emailTrimmed) else { return true }
        guard passwordTrimmed.count >= 8 else { return true }
        let hasLetter = passwordTrimmed.rangeOfCharacter(from: .letters) != nil
        let hasNumber = passwordTrimmed.rangeOfCharacter(from: .decimalDigits) != nil
        return !(hasLetter && hasNumber)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text(localizationService.localizedString("registrationTitle", table: "onboarding"))
                        .font(.largeTitle.bold())
                    Text(localizationService.localizedString("registrationSubtitle", table: "onboarding"))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)

                    VStack(spacing: 12) {
                        Button(action: { beginOAuthSignUp(.apple) }) {
                            HStack(spacing: 10) {
                                Image(systemName: "applelogo")
                                    .font(.title3)
                                Text(localizationService.localizedString("continueWithApple", table: "auth"))
                                    .fontWeight(.semibold)
                            }
                            .frame(maxWidth: .infinity)
                            .frame(minHeight: 52)
                            .foregroundStyle(.white)
                            .background(Color.black)
                            .clipShape(RoundedRectangle(cornerRadius: 12))
                        }
                        .buttonStyle(.plain)
                        .disabled(authService.isLoading)

                        Button(action: { beginOAuthSignUp(.google) }) {
                            GoogleSignInBrandButtonLabel(
                                title: localizationService.localizedString("continueWithGoogle", table: "auth")
                            )
                        }
                        .buttonStyle(.plain)
                        .disabled(authService.isLoading)
                    }

                    HStack {
                        Rectangle().fill(Color.gray.opacity(0.3)).frame(height: 1)
                        Text(localizationService.localizedString("or", table: "auth"))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        Rectangle().fill(Color.gray.opacity(0.3)).frame(height: 1)
                    }
                    .padding(.vertical, 4)

                    ProfileAvatarChooser(
                        avatarURL: $avatarPresetURL,
                        image: $avatarImage,
                        disabled: authService.isLoading
                    )

                    VStack(alignment: .leading, spacing: 6) {
                        Text(localizationService.localizedString("profileOnboardingUsername", table: "onboarding"))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        TextField("ui_auth_username".localized, text: $username)
                            .textContentType(.username)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .onChange(of: username) { newValue in
                                let lowered = newValue.lowercased()
                                if lowered != newValue { username = lowered }
                                usernameFieldError = nil
                            }
                            .padding(12)
                            .background(RoundedRectangle(cornerRadius: 10).stroke(Color.gray.opacity(0.35)))
                        Text(usernameFieldError ?? localizationService.localizedString("usernameInvalidFormat", table: "onboarding"))
                            .font(.caption)
                            .foregroundStyle(usernameFieldError == nil ? Color.secondary : Color.red)
                    }

                    RegistrationCountryField(countryCode: $countryCode, disabled: authService.isLoading)

                    VStack(alignment: .leading, spacing: 6) {
                        Text(localizationService.localizedString("emailLabel", table: "onboarding"))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        TextField("ui_auth_name_example_com".localized, text: $email)
                            .textContentType(.emailAddress)
                            .keyboardType(.emailAddress)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .padding(12)
                            .background(RoundedRectangle(cornerRadius: 10).stroke(Color.gray.opacity(0.35)))
                        if let e = emailFieldError {
                            Text(e).font(.caption).foregroundStyle(.red)
                        }
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text(localizationService.localizedString("password", table: "auth"))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        HStack {
                            Group {
                                if showPassword {
                                    TextField("", text: $password)
                                        .textContentType(.newPassword)
                                } else {
                                    SecureField("", text: $password)
                                        .textContentType(.newPassword)
                                }
                            }
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            Button {
                                showPassword.toggle()
                            } label: {
                                Image(systemName: showPassword ? "eye.slash" : "eye")
                                    .foregroundStyle(.secondary)
                            }
                            .accessibilityLabel(showPassword ? localizationService.localizedString("passwordHide", table: "onboarding") : localizationService.localizedString("passwordShow", table: "onboarding"))
                        }
                        .padding(12)
                        .background(RoundedRectangle(cornerRadius: 10).stroke(Color.gray.opacity(0.35)))
                        HStack {
                            Text(localizationService.localizedString("passwordStrength", table: "onboarding"))
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                            Text(passwordStrengthLabel)
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(passwordStrengthColor)
                        }
                        if let e = passwordFieldError {
                            Text(e).font(.caption).foregroundStyle(.red)
                        }
                    }

                    PersonalDataConsentRow(isAccepted: $personalDataConsentAccepted)

                    if let error = errorMessage {
                        Text(error)
                            .font(.caption)
                            .foregroundStyle(.red)
                    }

                    Button(action: signUp) {
                        Group {
                            if authService.isLoading {
                                ProgressView().tint(.white)
                            } else {
                                Text(localizationService.localizedString("createAccount", table: "auth"))
                                    .font(.headline)
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 52)
                        .background(isCreateButtonDisabled ? Color.gray.opacity(0.45) : Color.divePrimary)
                        .foregroundStyle(.white)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                    }
                    .disabled(isCreateButtonDisabled)

                    HStack(spacing: 4) {
                        Text(localizationService.localizedString("alreadyHaveAccount", table: "onboarding"))
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                        Button(localizationService.localizedString("signIn", table: "auth")) { dismiss() }
                            .font(.footnote.weight(.semibold))
                    }
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.top, 8)
                }
                .padding()
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    Text(localizationService.localizedString("signUp", table: "auth"))
                        .font(.headline)
                }
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common")) { dismiss() }
                }
            }
            .sheet(isPresented: $showOAuthConsentSheet, onDismiss: {
                pendingOAuthProvider = nil
                if let queued = queuedOAuthSignup {
                    queuedOAuthSignup = nil
                    pendingOAuthSignup = queued
                }
            }) {
                OAuthPersonalDataConsentSheet(
                    onAccept: {
                        Task {
                            await completeOAuthSignUpAfterConsent()
                            showOAuthConsentSheet = false
                        }
                    },
                    onCancel: {
                        pendingOAuthProvider = nil
                        showOAuthConsentSheet = false
                    }
                )
            }
            .sheet(isPresented: $showOAuthLinkSheet, onDismiss: {
                pendingOAuthLink = nil
            }) {
                if let pending = pendingOAuthLink {
                    OAuthLinkConfirmSheet(
                        pending: pending,
                        onLinked: {
                            pendingOAuthLink = nil
                            showOAuthLinkSheet = false
                            dismiss()
                        },
                        onCancel: {
                            pendingOAuthLink = nil
                            showOAuthLinkSheet = false
                        }
                    )
                }
            }
            .sheet(item: $pendingOAuthSignup) { pending in
                OAuthSignupView(
                    pending: pending,
                    onCancel: { pendingOAuthSignup = nil },
                    onCreated: {
                        pendingOAuthSignup = nil
                        dismiss()
                    }
                )
                .environmentObject(authService)
            }
        }
    }

    private func beginOAuthSignUp(_ provider: OAuthConsentProvider) {
        errorMessage = nil
        emailFieldError = nil
        passwordFieldError = nil
        pendingOAuthProvider = provider
        showOAuthConsentSheet = true
    }

    @MainActor
    private func completeOAuthSignUpAfterConsent() async {
        guard let provider = pendingOAuthProvider else { return }
        pendingOAuthProvider = nil
        switch await OAuthSignInAfterConsent.perform(provider: provider, authService: authService) {
        case .success:
            dismiss()
        case .cancelled:
            break
        case .failed(let message):
            errorMessage = message
        case .linkRequired(let pending):
            errorMessage = localizationService.localizedString("oauthLinkRequired", table: "errors")
            pendingOAuthLink = pending
            showOAuthLinkSheet = true
        case .signupRequired(let pending):
            queuedOAuthSignup = pending
        }
    }

    private func signUp() {
        usernameFieldError = nil
        emailFieldError = nil
        passwordFieldError = nil
        guard let handle = SocialUsername.normalized(from: username) else {
            usernameFieldError = localizationService.localizedString("usernameInvalidFormat", table: "onboarding")
            errorMessage = nil
            return
        }
        let emailRegex = "[A-Z0-9a-z._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,64}"
        let emailPredicate = NSPredicate(format: "SELF MATCHES %@", emailRegex)
        guard emailPredicate.evaluate(with: emailTrimmed) else {
            emailFieldError = localizationService.localizedString("pleaseEnterValidEmail", table: "auth")
            errorMessage = nil
            return
        }
        guard passwordTrimmed.count >= 8 else {
            passwordFieldError = localizationService.localizedString("passwordMinLength", table: "auth")
            return
        }
        let hasLetter = passwordTrimmed.rangeOfCharacter(from: .letters) != nil
        let hasNumber = passwordTrimmed.rangeOfCharacter(from: .decimalDigits) != nil
        guard hasLetter && hasNumber else {
            passwordFieldError = localizationService.localizedString("passwordLetterNumberRequired", table: "onboarding")
            return
        }
        guard personalDataConsentAccepted else {
            errorMessage = localizationService.localizedString("authConsentRequired", table: "auth")
            return
        }
        errorMessage = nil
        Task {
            do {
                try await authService.signUp(
                    email: emailTrimmed,
                    password: passwordTrimmed,
                    username: handle,
                    countryCode: countryCode,
                    personalDataConsent: true,
                    personalDataConsentText: ConsentTexts.registrationConsentText()
                )
                let presetURL = avatarPresetURL
                let image = avatarImage
                if presetURL != nil || image != nil {
                    Task { await ProfileAvatarChooser.saveAfterSignup(presetURL: presetURL, image: image) }
                }
                dismiss()
            } catch {
                if let authError = error as? AuthError {
                    switch authError {
                    case .emailAlreadyExists:
                        emailFieldError = localizationService.localizedString("emailAlreadyExists", table: "errors")
                    case .usernameTaken, .invalidUsername:
                        usernameFieldError = authError.errorDescription
                    default:
                        break
                    }
                    errorMessage = usernameFieldError == nil ? authError.errorDescription : nil
                } else if let networkError = error as? NetworkError {
                    if case .serverErrorWithDetail(let code, let detail) = networkError,
                       code == 400,
                       detail.lowercased().contains("already exists") {
                        emailFieldError = localizationService.localizedString("emailAlreadyExists", table: "errors")
                        errorMessage = nil
                    } else {
                        errorMessage = networkError.errorDescription
                    }
                } else {
                    errorMessage = NetworkError.userFacingMessage(error)
                }
            }
        }
    }
}

#Preview {
    LoginView()
}
