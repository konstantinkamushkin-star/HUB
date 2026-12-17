//
//  ProfileAvatarChooser.swift
//  DiveHub
//
//  Optional avatar circle for sign-up flows: diving presets, library or camera.
//

import SwiftUI
import UIKit

struct ProfileAvatarChooser: View {
    /// `preset:<id>` or an existing remote avatar URL.
    @Binding var avatarURL: String?
    @Binding var image: UIImage?
    var size: CGFloat = 88
    var disabled = false

    @State private var showPickerSheet = false
    @State private var showImagePicker = false
    @State private var imagePickerSource: ImagePicker.Source = .photoLibrary
    private let localizationService = LocalizationService.shared

    var body: some View {
        Button {
            showPickerSheet = true
        } label: {
            VStack(spacing: 8) {
                ZStack(alignment: .bottomTrailing) {
                    if let image {
                        Image(uiImage: image)
                            .resizable()
                            .scaledToFill()
                            .frame(width: size, height: size)
                            .clipShape(Circle())
                    } else {
                        DiveHubUserAvatarView(avatarURL: avatarURL, size: size)
                    }
                    Image(systemName: "camera.fill")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(7)
                        .background(Circle().fill(Color.divePrimary))
                        .overlay(Circle().stroke(Color(.systemBackground), lineWidth: 2))
                }
                Text(localizationService.localizedString("registrationAvatarOptional", table: "common"))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .buttonStyle(.plain)
        .frame(maxWidth: .infinity)
        .disabled(disabled)
        .sheet(isPresented: $showPickerSheet) {
            ProfileAvatarPickerSheet(
                selectedPresetURL: image == nil ? avatarURL : nil,
                onSelectPreset: { item in
                    image = nil
                    avatarURL = item.avatarURLValue
                    showPickerSheet = false
                },
                onPickPhoto: { openImagePicker(.photoLibrary) },
                onTakePhoto: { openImagePicker(.camera) },
                onCancel: { showPickerSheet = false }
            )
            .presentationDetents([
                .height(UIImagePickerController.isSourceTypeAvailable(.camera) ? 360 : 310)
            ])
            .presentationDragIndicator(.visible)
            .presentationBackground(.clear)
        }
        .avatarPhotoPicker(isPresented: $showImagePicker, source: imagePickerSource) { cropped in
            image = cropped
            avatarURL = nil
        }
    }

    private func openImagePicker(_ source: ImagePicker.Source) {
        showPickerSheet = false
        imagePickerSource = source
        // Allow the sheet to dismiss before presenting the picker.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
            showImagePicker = true
        }
    }

    /// Value for `avatarUrl`: uploads a picked photo, otherwise returns the chosen preset.
    static func resolveAvatarURL(presetURL: String?, image: UIImage?) async throws -> String? {
        if let data = image?.jpegData(compressionQuality: 0.8) {
            return try await NetworkService.shared.uploadProfileImage(imageData: data)
        }
        return presetURL
    }

    /// Best-effort avatar save right after an account was created (the session is already active).
    static func saveAfterSignup(presetURL: String?, image: UIImage?) async {
        do {
            guard let avatarURL = try await resolveAvatarURL(presetURL: presetURL, image: image) else { return }
            let authService = AuthenticationService.shared
            var updated = try await authService.patchAuthenticatedProfile(AuthMePatchBody(avatarUrl: avatarURL))
            if let url = updated.avatarURL, url.hasPrefix("/") && !url.hasPrefix("http") {
                updated.avatarURL = NetworkService.shared.baseURL + url
            }
            authService.updateUser(updated)
        } catch {
            print("Sign-up avatar save failed: \(error)")
        }
    }
}

extension View {
    /// Library/camera picker followed by the square avatar crop; [onCropped] gets the cropped image.
    func avatarPhotoPicker(
        isPresented: Binding<Bool>,
        source: ImagePicker.Source,
        onCropped: @escaping (UIImage) -> Void
    ) -> some View {
        modifier(AvatarPhotoPickerModifier(isPresented: isPresented, source: source, onCropped: onCropped))
    }
}

private struct AvatarPhotoPickerModifier: ViewModifier {
    @Binding var isPresented: Bool
    let source: ImagePicker.Source
    let onCropped: (UIImage) -> Void
    @State private var picked: UIImage?
    @State private var cropSource: UIImage?

    func body(content: Content) -> some View {
        content
            .sheet(isPresented: $isPresented, onDismiss: {
                // The crop cover can only be presented once the picker sheet is gone.
                if let picked {
                    cropSource = picked
                    self.picked = nil
                }
            }) {
                ImagePicker(source: source, selectedImage: $picked)
            }
            .fullScreenCover(
                isPresented: Binding(
                    get: { cropSource != nil },
                    set: { if !$0 { cropSource = nil } }
                )
            ) {
                if let image = cropSource {
                    ProfileAvatarCropPage(
                        sourceImage: image,
                        onCancel: { cropSource = nil },
                        onApply: { output in
                            onCropped(output)
                            cropSource = nil
                        }
                    )
                    .background(Color(.systemBackground).ignoresSafeArea())
                }
            }
    }
}

/// New Apple/Google account the server has not created yet.
struct PendingOAuthSignup: Identifiable, Equatable {
    let provider: AuthSignInMethod
    let signupToken: String
    let email: String?
    let suggestedUsername: String?
    let firstName: String?
    let lastName: String?

    var id: String { signupToken }
}

/// Nickname, name and avatar for a new Apple/Google account. Nothing is created until the user confirms;
/// cancelling leaves no account behind.
struct OAuthSignupView: View {
    let pending: PendingOAuthSignup
    let onCancel: () -> Void
    let onCreated: () -> Void

    @EnvironmentObject private var authService: AuthenticationService
    @StateObject private var localizationService = LocalizationService.shared
    @State private var username = ""
    @State private var countryCode = ""
    @State private var firstName = ""
    @State private var lastName = ""
    @State private var avatarURL: String?
    @State private var avatarImage: UIImage?
    @State private var usernameFieldError: String?
    @State private var errorMessage: String?
    @State private var isSaving = false
    @State private var didLoad = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    accountRow

                    Text(localizationService.localizedString("oauthProfileSetupSubtitle", table: "onboarding"))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity)
                        .multilineTextAlignment(.center)

                    ProfileAvatarChooser(avatarURL: $avatarURL, image: $avatarImage, disabled: isSaving)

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

                    RegistrationCountryField(countryCode: $countryCode, disabled: isSaving)

                    nameField(
                        localizationService.localizedString("editProfileFirstName", table: "common"),
                        text: $firstName,
                        contentType: .givenName
                    )
                    nameField(
                        localizationService.localizedString("editProfileLastName", table: "common"),
                        text: $lastName,
                        contentType: .familyName
                    )

                    if let errorMessage {
                        Text(errorMessage)
                            .font(.caption)
                            .foregroundStyle(.red)
                    }

                    Button(action: create) {
                        Group {
                            if isSaving {
                                ProgressView().tint(.white)
                            } else {
                                Text(localizationService.localizedString("createAccount", table: "auth"))
                                    .font(.headline)
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 52)
                        .background(isCreateDisabled ? Color.gray.opacity(0.45) : Color.divePrimary)
                        .foregroundStyle(.white)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                    }
                    .disabled(isCreateDisabled)
                }
                .padding()
            }
            .scrollDismissesKeyboard(.interactively)
            .background(Color(.systemBackground).ignoresSafeArea())
            .navigationTitle(localizationService.localizedString("signUp", table: "auth"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common"), action: onCancel)
                        .disabled(isSaving)
                }
            }
        }
        .background(Color(.systemBackground).ignoresSafeArea())
        .interactiveDismissDisabled(isSaving)
        .onAppear(perform: loadIfNeeded)
    }

    /// Which provider account is being registered, so a wrong Apple/Google tap is obvious.
    private var accountRow: some View {
        HStack(spacing: 10) {
            if pending.provider == .apple {
                Image(systemName: "applelogo")
                    .font(.title3)
            } else {
                Text("G")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(Color.divePrimary)
            }
            Text(pending.email ?? (pending.provider == .apple ? "Apple ID" : "Google"))
                .font(.subheadline)
                .lineLimit(1)
                .truncationMode(.middle)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .background(RoundedRectangle(cornerRadius: 10).fill(Color(.secondarySystemBackground)))
    }

    private func nameField(_ title: String, text: Binding<String>, contentType: UITextContentType) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.caption)
                .foregroundStyle(.secondary)
            TextField(title, text: text)
                .textContentType(contentType)
                .textInputAutocapitalization(.words)
                .padding(12)
                .background(RoundedRectangle(cornerRadius: 10).stroke(Color.gray.opacity(0.35)))
        }
    }

    private var isCreateDisabled: Bool {
        isSaving || SocialUsername.normalized(from: username) == nil || countryCode.count != 2
    }

    private func loadIfNeeded() {
        guard !didLoad else { return }
        didLoad = true
        username = pending.suggestedUsername ?? ""
        firstName = pending.firstName ?? ""
        lastName = pending.lastName ?? ""
    }

    private func create() {
        usernameFieldError = nil
        errorMessage = nil
        guard let handle = SocialUsername.normalized(from: username) else {
            usernameFieldError = localizationService.localizedString("usernameInvalidFormat", table: "onboarding")
            return
        }
        let first = firstName.trimmingCharacters(in: .whitespacesAndNewlines)
        let last = lastName.trimmingCharacters(in: .whitespacesAndNewlines)
        let photo = avatarImage
        let presetURL = photo == nil ? avatarURL : nil
        isSaving = true
        Task { @MainActor in
            defer { isSaving = false }
            do {
                try await authService.completeOAuthSignup(
                    pending,
                    username: handle,
                    countryCode: countryCode,
                    firstName: first.isEmpty ? nil : first,
                    lastName: last.isEmpty ? nil : last,
                    avatarPresetURL: presetURL
                )
                if let photo {
                    Task { await ProfileAvatarChooser.saveAfterSignup(presetURL: nil, image: photo) }
                }
                onCreated()
            } catch AuthError.usernameTaken {
                usernameFieldError = localizationService.localizedString("usernameTaken", table: "errors")
            } catch AuthError.invalidUsername {
                usernameFieldError = localizationService.localizedString("usernameInvalidFormat", table: "onboarding")
            } catch let authError as AuthError {
                errorMessage = authError.errorDescription
            } catch {
                errorMessage = NetworkError.userFacingMessage(error)
            }
        }
    }
}
