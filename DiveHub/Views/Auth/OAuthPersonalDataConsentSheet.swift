//
//  OAuthPersonalDataConsentSheet.swift
//  DiveHub
//

import AuthenticationServices
import SwiftUI

enum OAuthConsentProvider {
    case apple
    case google
}

enum OAuthSignInOutcome {
    case success
    case cancelled
    case failed(String)
    case linkRequired(PendingOAuthLink)
    /// New account: the user still has to confirm nickname, name and avatar before it is created.
    case signupRequired(PendingOAuthSignup)
}

enum OAuthSignInAfterConsent {
    @MainActor
    static func perform(
        provider: OAuthConsentProvider,
        authService: AuthenticationService
    ) async -> OAuthSignInOutcome {
        let consentText = ConsentTexts.registrationConsentText()
        do {
            let pendingSignup: PendingOAuthSignup?
            switch provider {
            case .apple:
                let authorization = try await OAuthService.shared.signInWithApple()
                pendingSignup = try await authService.signInWithApple(
                    authorization: authorization,
                    personalDataConsent: true,
                    personalDataConsentText: consentText
                )
            case .google:
                let sdk = try await GoogleSignInCoordinator.signInWithGoogleSDK()
                pendingSignup = try await authService.signInWithGoogle(
                    idToken: sdk.idToken,
                    accessToken: sdk.accessToken,
                    email: sdk.email,
                    fullName: sdk.fullName,
                    personalDataConsent: true,
                    personalDataConsentText: consentText
                )
            }
            if let pendingSignup {
                return .signupRequired(pendingSignup)
            }
            return .success
        } catch {
            if let appleErr = error as? ASAuthorizationError, appleErr.code == .canceled {
                return .cancelled
            }
            if GoogleSignInCoordinator.wasUserCanceled(error) {
                return .cancelled
            }
            if case let AuthError.oauthLinkRequired(providerName, idToken) = error {
                return .linkRequired(PendingOAuthLink(provider: providerName, idToken: idToken))
            }
            if let authErr = error as? AuthError {
                return .failed(authErr.errorDescription ?? authErr.localizedDescription)
            }
            let message = GoogleSignInCoordinator.userFacingMessage(for: error)
            return .failed(message.isEmpty ? error.localizedDescription : message)
        }
    }
}

struct OAuthPersonalDataConsentSheet: View {
    @ObservedObject private var localizationService = LocalizationService.shared
    @State private var consentAccepted = false
    let onAccept: () -> Void
    let onCancel: () -> Void

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 20) {
                Text(localizationService.localizedString("authConsentSectionTitle", table: "auth"))
                    .font(.headline)

                PersonalDataConsentRow(isAccepted: $consentAccepted)

                Spacer(minLength: 0)

                Button(action: onAccept) {
                    Text(localizationService.localizedString("continue", table: "onboarding"))
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 50)
                        .foregroundStyle(.white)
                        .background(consentAccepted ? Color.divePrimary : Color.gray.opacity(0.45))
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                }
                .disabled(!consentAccepted)
            }
            .padding()
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common"), action: onCancel)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
