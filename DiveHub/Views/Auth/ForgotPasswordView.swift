//
//  ForgotPasswordView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import Foundation

enum PasswordResetStep {
    case email
    case verificationCode
    case newPassword
}

struct ForgotPasswordView: View {
    @StateObject private var authService = AuthenticationService.shared
    @StateObject private var localizationService = LocalizationService.shared
    @Environment(\.dismiss) var dismiss
    
    @State private var currentStep: PasswordResetStep = .email
    @State private var email = ""
    @State private var verificationCode = ""
    @State private var newPassword = ""
    @State private var confirmPassword = ""
    @State private var errorMessage: String?
    @State private var successMessage: String?
    @State private var countdown: Int = 0
    @State private var timer: Timer?
    @State private var showResetSuccessAlert = false
    
    var body: some View {
        NavigationView {
            ScrollView {
                VStack(spacing: 24) {
                    // Progress indicator
                    HStack(spacing: 8) {
                        ProgressCircle(isActive: currentStep == .email, isCompleted: currentStep != .email)
                        ProgressLine(isActive: currentStep != .email)
                        ProgressCircle(isActive: currentStep == .verificationCode, isCompleted: currentStep == .newPassword)
                        ProgressLine(isActive: currentStep == .newPassword)
                        ProgressCircle(isActive: currentStep == .newPassword, isCompleted: false)
                    }
                    .padding(.horizontal)
                    .padding(.top, 20)
                    
                    // Step content
                    VStack(spacing: 20) {
                        switch currentStep {
                        case .email:
                            emailStepView
                        case .verificationCode:
                            verificationCodeStepView
                        case .newPassword:
                            newPasswordStepView
                        }
                    }
                    .padding(.horizontal)
                    .padding(.bottom, 24)
                }
            }
            .scrollDismissesKeyboard(.interactively)
            .navigationTitle(localizationService.localizedString("forgotPassword", table: "auth"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        dismiss()
                    }
                }
            }
            .alert(
                localizationService.localizedString("passwordResetSuccess", table: "auth"),
                isPresented: $showResetSuccessAlert
            ) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    dismiss()
                }
            }
        }
        .onDisappear {
            timer?.invalidate()
        }
    }
    
    // MARK: - Email Step
    
    private var emailStepView: some View {
        VStack(spacing: 16) {
            Image(systemName: "envelope")
                .font(.system(size: 50))
                .foregroundColor(.divePrimary)
            
            Text(localizationService.localizedString("enterYourEmail", table: "auth"))
                .font(.title2)
                .fontWeight(.semibold)
                .multilineTextAlignment(.center)
            
            Text(localizationService.localizedString("weWillSendCode", table: "auth"))
                .font(.subheadline)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
            
            TextField(localizationService.localizedString("email", table: "common"), text: $email)
                .textFieldStyle(RoundedBorderTextFieldStyle())
                .keyboardType(.emailAddress)
                .textContentType(.emailAddress)
                .autocapitalization(.none)
                .disabled(authService.isLoading)
            
            if let error = errorMessage {
                Text(error)
                    .font(.caption)
                    .foregroundColor(.red)
                    .multilineTextAlignment(.center)
            }
            
            Button(action: sendVerificationCode) {
                if authService.isLoading {
                    ProgressView()
                        .progressViewStyle(CircularProgressViewStyle(tint: .white))
                } else {
                    Text(localizationService.localizedString("sendCode", table: "auth"))
                        .font(.headline)
                }
            }
            .frame(maxWidth: .infinity)
            .padding()
            .background(Color.divePrimary)
            .foregroundColor(.white)
            .cornerRadius(12)
            .disabled(authService.isLoading)
        }
    }
    
    // MARK: - Verification Code Step
    
    private var verificationCodeStepView: some View {
        VStack(spacing: 16) {
            Image(systemName: "key")
                .font(.system(size: 50))
                .foregroundColor(.divePrimary)
            
            Text(localizationService.localizedString("enterVerificationCode", table: "auth"))
                .font(.title2)
                .fontWeight(.semibold)
                .multilineTextAlignment(.center)
            
            Text("\(localizationService.localizedString("weSentCodeTo", table: "auth")) \(email)")
                .font(.subheadline)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)

            if AuthValidation.isPrivateRelayEmail(email) {
                Text(localizationService.localizedString("privateRelayInboxHint", table: "auth"))
                    .font(.caption)
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.center)
            }

            if let success = successMessage {
                Text(success)
                    .font(.caption)
                    .foregroundColor(.green)
                    .multilineTextAlignment(.center)
            }
            
            TextField(localizationService.localizedString("verificationCode", table: "auth"), text: $verificationCode)
                .textFieldStyle(RoundedBorderTextFieldStyle())
                .keyboardType(.numberPad)
                .textContentType(.oneTimeCode)
                .disabled(authService.isLoading)
            
            if countdown > 0 {
                Text("\(localizationService.localizedString("resendCodeIn", table: "auth")) \(countdown) \(localizationService.localizedString("seconds", table: "auth"))")
                    .font(.caption)
                    .foregroundColor(.secondary)
            } else {
                Button(localizationService.localizedString("resendCode", table: "auth")) {
                    sendVerificationCode()
                }
                .font(.caption)
                .foregroundColor(.divePrimary)
            }
            
            if let error = errorMessage {
                Text(error)
                    .font(.caption)
                    .foregroundColor(.red)
                    .multilineTextAlignment(.center)
            }
            
            Button(action: verifyCode) {
                if authService.isLoading {
                    ProgressView()
                        .progressViewStyle(CircularProgressViewStyle(tint: .white))
                } else {
                    Text(localizationService.localizedString("verifyCode", table: "auth"))
                        .font(.headline)
                }
            }
            .frame(maxWidth: .infinity)
            .padding()
            .background(Color.divePrimary)
            .foregroundColor(.white)
            .cornerRadius(12)
            .disabled(authService.isLoading)
            
            Button(localizationService.localizedString("back", table: "common")) {
                goToEmailStep()
            }
            .foregroundColor(.divePrimary)
        }
    }
    
    // MARK: - New Password Step
    
    private var newPasswordStepView: some View {
        VStack(spacing: 16) {
            Image(systemName: "lock.rotation")
                .font(.system(size: 50))
                .foregroundColor(.divePrimary)
            
            Text(localizationService.localizedString("createNewPassword", table: "auth"))
                .font(.title2)
                .fontWeight(.semibold)
                .multilineTextAlignment(.center)

            Text(localizationService.localizedString("passwordPolicyLetterAndDigit", table: "auth"))
                .font(.caption)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
            
            SecureField(localizationService.localizedString("newPassword", table: "auth"), text: $newPassword)
                .textFieldStyle(RoundedBorderTextFieldStyle())
                .textContentType(.newPassword)
                .disabled(authService.isLoading)
            
            SecureField(localizationService.localizedString("confirmPassword", table: "auth"), text: $confirmPassword)
                .textFieldStyle(RoundedBorderTextFieldStyle())
                .textContentType(.newPassword)
                .disabled(authService.isLoading)
            
            if let error = errorMessage {
                Text(error)
                    .font(.caption)
                    .foregroundColor(.red)
                    .multilineTextAlignment(.center)
            }
            
            Button(action: resetPassword) {
                if authService.isLoading {
                    ProgressView()
                        .progressViewStyle(CircularProgressViewStyle(tint: .white))
                } else {
                    Text(localizationService.localizedString("resetPassword", table: "auth"))
                        .font(.headline)
                }
            }
            .frame(maxWidth: .infinity)
            .padding()
            .background(Color.divePrimary)
            .foregroundColor(.white)
            .cornerRadius(12)
            .disabled(authService.isLoading)
            
            Button(localizationService.localizedString("back", table: "common")) {
                goToVerificationStep()
            }
            .foregroundColor(.divePrimary)
        }
    }
    
    // MARK: - Actions

    private func goToEmailStep() {
        currentStep = .email
        errorMessage = nil
        successMessage = nil
        verificationCode = ""
    }

    private func goToVerificationStep() {
        currentStep = .verificationCode
        errorMessage = nil
        successMessage = nil
        newPassword = ""
        confirmPassword = ""
    }

    private func goToNewPasswordStep() {
        currentStep = .newPassword
        errorMessage = nil
        // Do not carry "code sent" from the previous step onto the password form.
        successMessage = nil
        newPassword = ""
        confirmPassword = ""
    }
    
    private func sendVerificationCode() {
        guard !email.isEmpty else {
            errorMessage = localizationService.localizedString("pleaseEnterEmail", table: "auth")
            return
        }
        
        guard AuthValidation.isValidEmail(email) else {
            errorMessage = localizationService.localizedString("pleaseEnterValidEmail", table: "auth")
            return
        }
        
        errorMessage = nil
        successMessage = nil
        
        Task {
            do {
                try await authService.requestPasswordReset(email: email)
                await MainActor.run {
                    successMessage = localizationService.localizedString("verificationCodeSent", table: "auth")
                    currentStep = .verificationCode
                    startCountdown()
                }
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
    
    private func verifyCode() {
        let normalizedCode = AuthValidation.normalizedVerificationCode(verificationCode)
        guard !normalizedCode.isEmpty else {
            errorMessage = localizationService.localizedString("pleaseEnterVerificationCode", table: "auth")
            return
        }
        
        guard AuthValidation.isValidVerificationCode(normalizedCode) else {
            errorMessage = localizationService.localizedString("invalidVerificationCode", table: "errors")
            return
        }
        
        errorMessage = nil
        verificationCode = normalizedCode
        
        Task {
            do {
                try await authService.verifyResetCode(email: email, code: normalizedCode)
                await MainActor.run {
                    goToNewPasswordStep()
                }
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
    
    private func resetPassword() {
        guard !newPassword.isEmpty, !confirmPassword.isEmpty else {
            errorMessage = localizationService.localizedString("pleaseFillAllFields", table: "auth")
            return
        }
        
        guard newPassword.count >= 8 else {
            errorMessage = localizationService.localizedString("passwordMinLength", table: "auth")
            return
        }
        
        guard AuthValidation.passwordMeetsPolicy(newPassword) else {
            errorMessage = localizationService.localizedString("weakPassword", table: "errors")
            return
        }
        
        guard newPassword == confirmPassword else {
            errorMessage = localizationService.localizedString("passwordsDoNotMatch", table: "auth")
            return
        }
        
        errorMessage = nil
        successMessage = nil
        
        Task {
            do {
                try await authService.resetPassword(email: email, code: verificationCode, newPassword: newPassword)
                await MainActor.run {
                    showResetSuccessAlert = true
                }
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
    
    private func startCountdown() {
        countdown = 60
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 1.0, repeats: true) { _ in
            if countdown > 0 {
                countdown -= 1
            } else {
                timer?.invalidate()
            }
        }
    }
}

// MARK: - Progress Components

struct ProgressCircle: View {
    let isActive: Bool
    let isCompleted: Bool
    
    var body: some View {
        Circle()
            .fill(isActive || isCompleted ? Color.divePrimary : Color.gray.opacity(0.3))
            .frame(width: 12, height: 12)
            .overlay(
                Circle()
                    .stroke(Color.divePrimary, lineWidth: 2)
                    .opacity(isActive ? 1 : 0)
            )
    }
}

struct ProgressLine: View {
    let isActive: Bool
    
    var body: some View {
        Rectangle()
            .fill(isActive ? Color.divePrimary : Color.gray.opacity(0.3))
            .frame(height: 2)
    }
}

#Preview {
    ForgotPasswordView()
}
