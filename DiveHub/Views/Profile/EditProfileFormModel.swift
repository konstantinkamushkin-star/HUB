//
//  EditProfileFormModel.swift
//  DiveHub
//

import Combine
import SwiftUI
import UIKit

@MainActor
final class EditProfileFormModel: ObservableObject {
    private struct DeleteAccountRequest: Codable {
        let confirmation: String
        let currentPassword: String?
        let emailCode: String?
    }

    @Published var firstName: String = ""
    @Published var lastName: String = ""
    @Published var email: String = ""
    @Published var phoneNumber: String = ""
    @Published var bio: String = ""
    @Published var emergencyContactName: String = ""
    @Published var emergencyContactPhone: String = ""
    @Published var medicalNotes: String = ""
    @Published var insuranceStatus: String = ""
    @Published var insuranceExpiryDate: String = ""
    @Published var showAvatarPickerSheet = false
    @Published var showImagePicker = false
    @Published var imagePickerSource: ImagePicker.Source = .photoLibrary
    @Published var selectedImage: UIImage?
    /// Effective avatar to save (`preset:<id>`, remote URL, or nil). Cleared local pick when set to a preset.
    @Published var pendingAvatarURL: String?
    @Published var showDeleteReauthSheet = false
    @Published var deleteConfirmationInput = ""
    @Published var deleteCurrentPassword = ""
    @Published var isSaving = false
    @Published var isDeleting = false
    @Published var errorMessage: String?
    @Published var pendingEmailVerification: String?
    @Published var emailVerificationCode: String = ""
    @Published var deleteEmailCode: String = ""

    private let authService = AuthenticationService.shared
    private let localizationService = LocalizationService.shared

    func loadProfile() {
        guard let user = authService.currentUser else { return }
        firstName = user.firstName ?? ""
        lastName = user.lastName ?? ""
        email = user.email
        phoneNumber = user.phoneNumber ?? ""
        bio = user.bio ?? ""
        pendingAvatarURL = user.avatarURL
        selectedImage = nil
        let emergency = user.diverProfile?.emergency
        emergencyContactName = emergency?.emergencyContactName ?? ""
        emergencyContactPhone = emergency?.emergencyContactPhone ?? ""
        medicalNotes = emergency?.medicalNotes ?? ""
        insuranceStatus = emergency?.insuranceStatus ?? ""
        insuranceExpiryDate = emergency?.insuranceExpiryDate ?? ""
        // Resume mid-change OTP UI when server still has a pending address.
        if let pending = user.pendingEmail?.trimmingCharacters(in: .whitespacesAndNewlines),
           !pending.isEmpty,
           pending.lowercased() != user.email.lowercased() {
            pendingEmailVerification = pending
        } else {
            pendingEmailVerification = nil
            emailVerificationCode = ""
        }
    }

    func selectAvatarPreset(_ item: ProfileAvatarPresets.Item) {
        selectedImage = nil
        pendingAvatarURL = item.avatarURLValue
        showAvatarPickerSheet = false
    }

    func openPhotoLibrary() {
        showAvatarPickerSheet = false
        imagePickerSource = .photoLibrary
        // Allow the sheet to dismiss before presenting the picker.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
            self.showImagePicker = true
        }
    }

    func openCamera() {
        showAvatarPickerSheet = false
        imagePickerSource = .camera
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
            self.showImagePicker = true
        }
    }

    func saveProfile(onSuccess: (() -> Void)? = nil) async {
        guard var user = authService.currentUser else {
            errorMessage = localizationService.localizedString("pleaseSignIn", table: "errors")
            return
        }

        isSaving = true
        errorMessage = nil

        let trimmedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedEmail.isEmpty, trimmedEmail.contains("@") else {
            errorMessage = localizationService.localizedString("invalidEmail", table: "errors")
            isSaving = false
            return
        }

        if let image = selectedImage {
            guard let imageData = image.jpegData(compressionQuality: 0.8) else {
                errorMessage = localizationService.localizedString("error", table: "common")
                isSaving = false
                return
            }
            do {
                let avatarUrl = try await NetworkService.shared.uploadProfileImage(imageData: imageData)
                user.avatarURL = avatarUrl
                pendingAvatarURL = avatarUrl
            } catch {
                // Do not continue with a "saved" profile when the user explicitly picked a new photo.
                errorMessage = NetworkError.userFacingMessage(error)
                isSaving = false
                return
            }
        } else if let pending = pendingAvatarURL?.trimmingCharacters(in: .whitespacesAndNewlines), !pending.isEmpty {
            user.avatarURL = pending
        }

        let fn = firstName.trimmingCharacters(in: .whitespacesAndNewlines)
        let ln = lastName.trimmingCharacters(in: .whitespacesAndNewlines)
        let phone = phoneNumber.trimmingCharacters(in: .whitespacesAndNewlines)
        let bioTrimmed = bio.trimmingCharacters(in: .whitespacesAndNewlines)

        func blankToNil(_ s: String) -> String? {
            let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
            return t.isEmpty ? nil : t
        }
        let emergencyPayload = DiverEmergencyPayload(
            emergencyContactName: blankToNil(emergencyContactName),
            emergencyContactPhone: blankToNil(emergencyContactPhone),
            medicalNotes: blankToNil(medicalNotes),
            insuranceStatus: blankToNil(insuranceStatus),
            insuranceExpiryDate: blankToNil(insuranceExpiryDate)
        )
        var diverPatch = DiverProfilePayload()
        diverPatch.emergency = emergencyPayload
        // Optimistic concurrency — server bumps emergencyRev; 409 → reload.
        diverPatch.expectedEmergencyRev = user.diverProfile?.emergencyRev ?? 0
        diverPatch.emergencyRev = nil
        diverPatch.emergencyUpdatedAt = nil

        let patch = AuthMePatchBody(
            firstName: fn.isEmpty ? nil : fn,
            lastName: ln.isEmpty ? nil : ln,
            phone: phone.isEmpty ? nil : phone,
            bio: bioTrimmed.isEmpty ? nil : bioTrimmed,
            language: nil,
            avatarUrl: user.avatarURL,
            countryCode: nil,
            diverProfile: diverPatch,
            email: trimmedEmail
        )

        do {
            var updated = try await authService.patchAuthenticatedProfile(patch)
            if let avatarURL = updated.avatarURL, avatarURL.hasPrefix("/") && !avatarURL.hasPrefix("http") {
                updated.avatarURL = NetworkService.shared.baseURL + avatarURL
            }
            authService.updateUser(updated)
            if let pending = updated.pendingEmail?.trimmingCharacters(in: .whitespacesAndNewlines),
               !pending.isEmpty,
               pending.lowercased() != updated.email.lowercased() {
                pendingEmailVerification = pending
                emailVerificationCode = ""
                errorMessage = localizationService.localizedString("emailChangeVerificationSent", table: "errors")
            } else {
                pendingEmailVerification = nil
                Task { await AchievementRefreshService.shared.reevaluate(showPopups: true) }
                onSuccess?()
            }
        } catch let ae as AuthError {
            switch ae {
            case .unknown(let wrapped):
                errorMessage = localizedProfileError(wrapped, isDelete: false)
            default:
                errorMessage = ae.errorDescription
            }
            await reloadAfterEmergencyStaleIfNeeded(errorMessage)
        } catch {
            errorMessage = localizedProfileError(error, isDelete: false)
            await reloadAfterEmergencyStaleIfNeeded(errorMessage)
        }

        isSaving = false
    }

    func confirmPendingEmailChange(onSuccess: (() -> Void)? = nil) async {
        let code = emailVerificationCode.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !code.isEmpty else {
            errorMessage = localizationService.localizedString("invalidVerificationCode", table: "errors")
            return
        }
        isSaving = true
        errorMessage = nil
        defer { isSaving = false }
        do {
            var updated = try await authService.confirmEmailChange(code: code)
            if let avatarURL = updated.avatarURL, avatarURL.hasPrefix("/") && !avatarURL.hasPrefix("http") {
                updated.avatarURL = NetworkService.shared.baseURL + avatarURL
            }
            email = updated.email
            pendingEmailVerification = nil
            emailVerificationCode = ""
            authService.updateUser(updated)
            Task { await AchievementRefreshService.shared.reevaluate(showPopups: true) }
            onSuccess?()
        } catch {
            errorMessage = localizedProfileError(error, isDelete: false)
        }
    }

    func sendAccountDeleteCode() async {
        errorMessage = nil
        do {
            struct EmptyBody: Codable {}
            struct Msg: Codable { let message: String? }
            _ = try await NetworkService.shared.request(
                endpoint: "/api/users/me/delete/send-code",
                method: .post,
                body: EmptyBody()
            ) as Msg
        } catch {
            errorMessage = localizedProfileError(error, isDelete: true)
        }
    }

    func deleteAccount(currentPassword: String?, onSuccess: (() -> Void)? = nil) async {
        isDeleting = true
        defer { isDeleting = false }
        do {
            let trimmedPassword = currentPassword?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            let trimmedCode = deleteEmailCode.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmedPassword.isEmpty || !trimmedCode.isEmpty else {
                errorMessage = localizationService.localizedString("editProfileDeleteReauthRequired", table: "errors")
                return
            }
            _ = try await NetworkService.shared.request(
                endpoint: "/api/users/me",
                method: .delete,
                body: DeleteAccountRequest(
                    confirmation: "DELETE",
                    currentPassword: trimmedPassword.isEmpty ? nil : trimmedPassword,
                    emailCode: trimmedCode.isEmpty ? nil : trimmedCode
                ),
                headers: [
                    "X-Account-Delete-Confirm": "true"
                ]
            ) as EmptyResponse

            authService.signOut()
            showDeleteReauthSheet = false
            onSuccess?()
        } catch {
            errorMessage = localizedProfileError(error, isDelete: true)
        }
    }

    private func reloadAfterEmergencyStaleIfNeeded(_ message: String?) async {
        let lower = (message ?? "").lowercased()
        guard lower.contains("emergency") || lower.contains("stale") else {
            return
        }
        // Rebase local form from /auth/me so expectedEmergencyRev matches.
        if (await authService.refreshSessionUserFromServer()) == nil {
            loadProfile()
        }
    }

    private func localizedProfileError(_ error: Error, isDelete: Bool) -> String {
        let L = localizationService
        if let ne = error as? NetworkError {
            switch ne {
            case .serverError(let code):
                switch code {
                case 401:
                    return L.localizedString("pleaseSignIn", table: "errors")
                case 403:
                    return L.localizedString("editProfileNoPermission", table: "errors")
                case 409:
                    return L.localizedString("emailAlreadyExists", table: "errors")
                case 429:
                    return L.localizedString("tooManyRequests", table: "errors")
                case 500...599:
                    return L.localizedString("serverError", table: "errors")
                default:
                    return isDelete
                        ? L.localizedString("editProfileDeleteFailed", table: "errors")
                        : L.localizedString("editProfileSaveFailed", table: "errors")
                }
            case .serverErrorWithDetail(let code, let detail):
                let d = detail.lowercased()
                if d.contains("email") && (d.contains("already") || d.contains("exist") || d.contains("taken")) {
                    return L.localizedString("emailAlreadyExists", table: "errors")
                }
                if d.contains("emergency") || d.contains("emergency_stale") {
                    return L.localizedString("editProfileEmergencyStale", table: "errors")
                }
                if d.contains("unauthorized") || code == 401 {
                    return L.localizedString("pleaseSignIn", table: "errors")
                }
                if code == 403 {
                    return L.localizedString("editProfileNoPermission", table: "errors")
                }
                if code == 409 {
                    return L.localizedString("emailAlreadyExists", table: "errors")
                }
                return ne.localizedDescription
            case .networkUnavailable, .invalidURL, .noData, .decodingError:
                return ne.localizedDescription
            case .unknown(let underlying):
                if NetworkError.isTransportLikelyNoInternet(underlying) {
                    return L.localizedString("noInternetConnection", table: "errors")
                }
                return isDelete
                    ? L.localizedString("editProfileDeleteFailed", table: "errors")
                    : L.localizedString("editProfileSaveFailed", table: "errors")
            case .visionModuleHTTPError:
                return L.localizedString("serverError", table: "errors")
            }
        }
        if NetworkError.isTransportLikelyNoInternet(error) {
            return localizationService.localizedString("noInternetConnection", table: "errors")
        }
        return isDelete
            ? localizationService.localizedString("editProfileDeleteFailed", table: "errors")
            : localizationService.localizedString("editProfileSaveFailed", table: "errors")
    }
}

struct EditProfileFormSections: View {
    @ObservedObject var model: EditProfileFormModel
    /// Called after successful account deletion (e.g. dismiss the editor).
    var onAccountDeleted: (() -> Void)? = nil
    private let localizationService = LocalizationService.shared

    var body: some View {
        Group {
            Section {
                HStack {
                    Spacer()
                    Button(action: { model.showAvatarPickerSheet = true }) {
                        ZStack(alignment: .bottomTrailing) {
                            Group {
                                if let image = model.selectedImage {
                                    Image(uiImage: image)
                                        .resizable()
                                        .aspectRatio(contentMode: .fill)
                                } else {
                                    DiveHubUserAvatarView(avatarURL: model.pendingAvatarURL, size: 108)
                                }
                            }
                            .frame(width: 108, height: 108)
                            .clipShape(Circle())
                            .overlay(
                                Circle()
                                    .stroke(Color.divePrimary.opacity(0.9), lineWidth: 2.5)
                            )

                            Image(systemName: "camera.circle.fill")
                                .symbolRenderingMode(.palette)
                                .foregroundStyle(.white, Color.divePrimary)
                                .font(.system(size: 32))
                                .background(Circle().fill(Color(.systemBackground)).padding(2))
                                .offset(x: 4, y: 4)
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(localizationService.localizedString("editProfileChangePhotoHint", table: "common"))
                    Spacer()
                }
                .padding(.vertical, 8)
            } footer: {
                Text(localizationService.localizedString("editProfileChangePhotoHint", table: "common"))
                    .font(.caption)
            }

            Section {
                TextField(localizationService.localizedString("editProfileFirstName", table: "common"), text: $model.firstName)
                TextField(localizationService.localizedString("editProfileLastName", table: "common"), text: $model.lastName)
                TextField(localizationService.localizedString("email", table: "common"), text: $model.email)
                    .keyboardType(.emailAddress)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                TextField(localizationService.localizedString("editProfilePhoneNumber", table: "common"), text: $model.phoneNumber)
                    .keyboardType(.phonePad)
            } header: {
                Text(localizationService.localizedString("editProfileSectionPersonal", table: "common"))
            }

            if model.pendingEmailVerification != nil {
                Section {
                    TextField(
                        localizationService.localizedString("emailChangeCodeLabel", table: "common"),
                        text: $model.emailVerificationCode
                    )
                    .keyboardType(.numberPad)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    Button {
                        Task { await model.confirmPendingEmailChange() }
                    } label: {
                        if model.isSaving {
                            ProgressView()
                        } else {
                            Text(localizationService.localizedString("emailChangeConfirm", table: "common"))
                        }
                    }
                    .disabled(model.isSaving || model.emailVerificationCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                } header: {
                    Text(localizationService.localizedString("emailChangeVerifyHeader", table: "common"))
                } footer: {
                    if let pending = model.pendingEmailVerification {
                        Text(
                            String(
                                format: localizationService.localizedString("emailChangeVerifyFooter", table: "common"),
                                pending
                            )
                        )
                    }
                }
            }

            Section {
                TextEditor(text: $model.bio)
                    .frame(height: 100)
            } header: {
                Text(localizationService.localizedString("editProfileSectionAbout", table: "common"))
            }

            Section {
                TextField(
                    localizationService.localizedString("editProfileEmergencyName", table: "common"),
                    text: $model.emergencyContactName
                )
                TextField(
                    localizationService.localizedString("editProfileEmergencyPhone", table: "common"),
                    text: $model.emergencyContactPhone
                )
                .keyboardType(.phonePad)
                TextField(
                    localizationService.localizedString("editProfileEmergencyMedicalNotes", table: "common"),
                    text: $model.medicalNotes,
                    axis: .vertical
                )
                .lineLimit(2...4)
                TextField(
                    localizationService.localizedString("editProfileEmergencyInsuranceStatus", table: "common"),
                    text: $model.insuranceStatus
                )
                InsuranceExpiryRow(
                    dateString: $model.insuranceExpiryDate,
                    label: localizationService.localizedString("editProfileEmergencyInsuranceExpiry", table: "common"),
                    clearLabel: localizationService.localizedString("clear", table: "inventory")
                )
            } header: {
                Text(localizationService.localizedString("editProfileSectionEmergency", table: "common"))
            }

            if let error = model.errorMessage {
                Section {
                    Text(error)
                        .foregroundColor(.red)
                        .font(.caption)
                }
            }

            Section {
                Button(role: .destructive, action: {
                    model.deleteConfirmationInput = ""
                    model.deleteCurrentPassword = ""
                    model.deleteEmailCode = ""
                    model.showDeleteReauthSheet = true
                }) {
                    Text(localizationService.localizedString("editProfileDeleteAccount", table: "common"))
                }
            }
        }
        .sheet(isPresented: $model.showAvatarPickerSheet) {
            ProfileAvatarPickerSheet(
                selectedPresetURL: model.selectedImage == nil ? model.pendingAvatarURL : nil,
                onSelectPreset: { model.selectAvatarPreset($0) },
                onPickPhoto: { model.openPhotoLibrary() },
                onTakePhoto: { model.openCamera() },
                onCancel: { model.showAvatarPickerSheet = false }
            )
            .presentationDetents([
                .height(UIImagePickerController.isSourceTypeAvailable(.camera) ? 360 : 310)
            ])
            .presentationDragIndicator(.visible)
            .presentationBackground(.clear)
        }
        .avatarPhotoPicker(isPresented: $model.showImagePicker, source: model.imagePickerSource) { cropped in
            model.selectedImage = cropped
            model.pendingAvatarURL = nil
        }
        .sheet(isPresented: $model.showDeleteReauthSheet) {
            NavigationStack {
                Form {
                    Section {
                        Text(localizationService.localizedString("editProfileDeleteConfirmMessage", table: "common"))
                            .font(.footnote)
                            .foregroundColor(.secondary)
                    }

                    Section {
                        TextField("ui_profile_type_delete".localized, text: $model.deleteConfirmationInput)
                            .textInputAutocapitalization(.characters)
                            .autocorrectionDisabled()
                    } header: {
                        Text("ui_booking_confirmation".localized)
                    }

                    Section {
                        SecureField("ui_profile_current_password_optional_if_recently_signed_in".localized, text: $model.deleteCurrentPassword)
                        TextField(
                            localizationService.localizedString("emailChangeCodeLabel", table: "common"),
                            text: $model.deleteEmailCode
                        )
                        .keyboardType(.numberPad)
                        Button {
                            Task { await model.sendAccountDeleteCode() }
                        } label: {
                            Text(localizationService.localizedString("profileDeleteSendEmailCode", table: "common"))
                        }
                    } header: {
                        Text("ui_profile_re_authentication".localized)
                    } footer: {
                        Text(localizationService.localizedString("profileDeleteReauthFooter", table: "common"))
                    }

                    Section {
                        Button(role: .destructive) {
                            Task {
                                await model.deleteAccount(currentPassword: model.deleteCurrentPassword, onSuccess: onAccountDeleted)
                            }
                        } label: {
                            if model.isDeleting {
                                ProgressView()
                                    .frame(maxWidth: .infinity, alignment: .center)
                            } else {
                                Text(localizationService.localizedString("delete", table: "common"))
                                    .frame(maxWidth: .infinity, alignment: .center)
                            }
                        }
                        .disabled(
                            model.isDeleting
                                || model.deleteConfirmationInput.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() != "DELETE"
                                || (
                                    model.deleteCurrentPassword.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                                        && model.deleteEmailCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                                )
                        )
                    }
                }
                .navigationTitle(localizationService.localizedString("editProfileDeleteConfirmTitle", table: "common"))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .topBarLeading) {
                        Button(localizationService.localizedString("cancel", table: "common")) {
                            model.showDeleteReauthSheet = false
                        }
                    }
                }
            }
        }
    }
}

private struct InsuranceExpiryRow: View {
    @Binding var dateString: String
    let label: String
    let clearLabel: String

    var body: some View {
        if let date = Self.parse(dateString) {
            DatePicker(
                label,
                selection: Binding(
                    get: { date },
                    set: { dateString = Self.format($0) }
                ),
                displayedComponents: .date
            )
            Button(clearLabel, role: .destructive) {
                dateString = ""
            }
        } else {
            Button(label) {
                dateString = Self.format(Date())
            }
        }
    }

    private static func parse(_ raw: String) -> Date? {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = .current
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.date(from: raw.trimmingCharacters(in: .whitespacesAndNewlines))
    }

    private static func format(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = .current
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }
}
