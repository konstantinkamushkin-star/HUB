//
//  ChangePasswordView.swift
//  DiveHub
//
//  Voluntary change-password (Profile → Change password). Forced first-login
//  flow remains ForcePasswordChangeView; both call the same API.
//

import SwiftUI

struct ChangePasswordView: View {
    @Environment(\.dismiss) private var dismiss
    @StateObject private var authService = AuthenticationService.shared
    @StateObject private var localizationService = LocalizationService.shared

    @State private var currentPassword = ""
    @State private var newPassword = ""
    @State private var confirmPassword = ""
    @State private var errorMessage: String?
    @State private var didSucceed = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                Image(systemName: "lock.rotation")
                    .font(.system(size: 48))
                    .foregroundColor(.divePrimary)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 24)

                Text(localizationService.localizedString("changePasswordTitle", table: "auth"))
                    .font(.title2.bold())
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)

                Text(localizationService.localizedString("passwordPolicyLetterAndDigit", table: "auth"))
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)

                VStack(alignment: .leading, spacing: 12) {
                    SecureField(
                        localizationService.localizedString("currentPassword", table: "auth"),
                        text: $currentPassword
                    )
                    .textFieldStyle(RoundedBorderTextFieldStyle())
                    .textContentType(.password)

                    SecureField(
                        localizationService.localizedString("newPassword", table: "auth"),
                        text: $newPassword
                    )
                    .textFieldStyle(RoundedBorderTextFieldStyle())
                    .textContentType(.newPassword)

                    SecureField(
                        localizationService.localizedString("confirmPassword", table: "auth"),
                        text: $confirmPassword
                    )
                    .textFieldStyle(RoundedBorderTextFieldStyle())
                    .textContentType(.newPassword)
                }
                .padding(.top, 8)

                if let errorMessage {
                    Text(errorMessage)
                        .font(.caption)
                        .foregroundColor(.red)
                }

                if didSucceed {
                    Text(localizationService.localizedString("passwordChanged", table: "auth"))
                        .font(.caption)
                        .foregroundColor(.green)
                }

                Button(action: submit) {
                    if authService.isLoading {
                        ProgressView()
                            .progressViewStyle(CircularProgressViewStyle(tint: .white))
                    } else {
                        Text(localizationService.localizedString("savePassword", table: "auth"))
                            .font(.headline)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding()
                .background(Color.divePrimary)
                .foregroundColor(.white)
                .cornerRadius(12)
                .disabled(authService.isLoading || !canSubmit || didSucceed)

                Button(localizationService.localizedString("cancel", table: "common")) {
                    dismiss()
                }
                .frame(maxWidth: .infinity)
                .foregroundColor(.secondary)
                .padding(.bottom, 24)
            }
            .padding(.horizontal, 24)
        }
        .navigationTitle(localizationService.localizedString("changePasswordTitle", table: "auth"))
        .diveHubNavigationChrome()
    }

    private var canSubmit: Bool {
        !currentPassword.isEmpty && !newPassword.isEmpty && !confirmPassword.isEmpty
    }

    private func submit() {
        errorMessage = nil
        guard newPassword.count >= 8 else {
            errorMessage = localizationService.localizedString("passwordMinLength", table: "auth")
            return
        }
        guard AuthValidation.passwordMeetsPolicy(newPassword) else {
            errorMessage = localizationService.localizedString("passwordPolicyLetterAndDigit", table: "auth")
            return
        }
        guard newPassword == confirmPassword else {
            errorMessage = localizationService.localizedString("passwordsDoNotMatch", table: "auth")
            return
        }

        Task {
            do {
                try await authService.changePasswordAndCompleteSetup(
                    currentPassword: currentPassword,
                    newPassword: newPassword
                )
                await MainActor.run {
                    didSucceed = true
                    dismiss()
                }
            } catch let e as NetworkError {
                await MainActor.run {
                    errorMessage = e.errorDescription
                }
            } catch {
                await MainActor.run {
                    errorMessage = error.localizedDescription
                }
            }
        }
    }
}

#Preview {
    NavigationStack {
        ChangePasswordView()
    }
}
