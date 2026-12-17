//
//  OAuthLinkConfirmSheet.swift
//  DiveHub
//
//  Password or email-OTP step-up when OAuth returns oauth_link_required (parity with Android).
//

import SwiftUI

struct PendingOAuthLink: Equatable {
    let provider: String
    let idToken: String
}

struct OAuthLinkConfirmSheet: View {
    let pending: PendingOAuthLink
    let onLinked: () -> Void
    let onCancel: () -> Void

    @StateObject private var authService = AuthenticationService.shared
    @StateObject private var localizationService = LocalizationService.shared
    @State private var password = ""
    @State private var emailCode = ""
    @State private var errorMessage: String?
    @State private var hintMessage: String?
    @State private var isWorking = false

    private var canConfirm: Bool {
        !password.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            || !emailCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text(localizationService.localizedString("oauthLinkMessage", table: "auth"))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }

                Section {
                    SecureField(
                        localizationService.localizedString("password", table: "auth"),
                        text: $password
                    )
                    .textContentType(.password)

                    TextField(
                        localizationService.localizedString("oauthLinkCodeLabel", table: "auth"),
                        text: $emailCode
                    )
                    .keyboardType(.numberPad)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()

                    Button {
                        Task { await sendCode() }
                    } label: {
                        Text(localizationService.localizedString("oauthLinkSendCode", table: "auth"))
                    }
                    .disabled(isWorking || authService.isLoading)
                }

                if let hint = hintMessage {
                    Section {
                        Text(hint)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }

                if let error = errorMessage {
                    Section {
                        Text(error)
                            .font(.caption)
                            .foregroundStyle(.red)
                    }
                }

                Section {
                    Button {
                        Task { await confirm() }
                    } label: {
                        if isWorking || authService.isLoading {
                            ProgressView()
                        } else {
                            Text(localizationService.localizedString("oauthLinkConfirm", table: "auth"))
                        }
                    }
                    .disabled(isWorking || authService.isLoading || !canConfirm)
                }
            }
            .navigationTitle(localizationService.localizedString("oauthLinkTitle", table: "auth"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        guard !isWorking else { return }
                        onCancel()
                    }
                    .disabled(isWorking)
                }
            }
        }
        .interactiveDismissDisabled(isWorking)
    }

    @MainActor
    private func sendCode() async {
        errorMessage = nil
        hintMessage = nil
        isWorking = true
        defer { isWorking = false }
        do {
            try await authService.sendOAuthLinkCode(
                provider: pending.provider,
                idToken: pending.idToken,
                personalDataConsent: true,
                personalDataConsentText: ConsentTexts.registrationConsentText()
            )
            hintMessage = localizationService.localizedString("oauthLinkCodeSent", table: "auth")
        } catch {
            errorMessage = (error as? AuthError)?.errorDescription
                ?? NetworkError.userFacingMessage(error)
        }
    }

    @MainActor
    private func confirm() async {
        errorMessage = nil
        hintMessage = nil
        isWorking = true
        defer { isWorking = false }
        do {
            try await authService.confirmOAuthLink(
                provider: pending.provider,
                idToken: pending.idToken,
                password: password,
                emailCode: emailCode,
                personalDataConsent: true,
                personalDataConsentText: ConsentTexts.registrationConsentText()
            )
            onLinked()
        } catch {
            errorMessage = (error as? AuthError)?.errorDescription
                ?? NetworkError.userFacingMessage(error)
        }
    }
}
