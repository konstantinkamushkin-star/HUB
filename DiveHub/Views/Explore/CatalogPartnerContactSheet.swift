//
//  CatalogPartnerContactSheet.swift
//  DiveHub
//
//  Lightweight partner contact form for catalog listings (claim ownership).
//

import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

struct CatalogPartnerContactSheet: View {
    let prefill: CatalogClaimPrefill

    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared

    @State private var contactPhone = ""
    @State private var contactEmail = ""
    @State private var personalDataConsentAccepted = false
    @State private var proofPickerItem: PhotosPickerItem?
    @State private var proofImageData: Data?
    @State private var proofFileName: String?
    @State private var showDocumentImporter = false
    @State private var isSubmitting = false
    @State private var errorMessage: String?
    @State private var showSuccess = false
    @State private var successDetail: String?
    @State private var showOtpPrompt = false
    @State private var otpCodeInput = ""
    @State private var otpContinuation: CheckedContinuation<String, Error>?

    private func auth(_ key: String) -> String {
        localizationService.localizedString(key, table: "auth")
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text(auth("claimIntro"))
                    .font(.footnote)
                    .foregroundColor(.secondary)
                    .listRowBackground(Color.clear)
                }

                Section {
                    LabeledContent(
                        auth("claimName"),
                        value: prefill.name
                    )
                }

                Section(header: Text(localizationService.localizedString("partnerContactSection", table: "auth"))) {
                    TextField(
                        localizationService.localizedString("partnerContactPhone", table: "auth"),
                        text: $contactPhone
                    )
                    .keyboardType(.phonePad)
                    TextField(
                        localizationService.localizedString("partnerContactEmail", table: "auth"),
                        text: $contactEmail
                    )
                    .keyboardType(.emailAddress)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                }

                Section(
                    header: Text(auth("claimProof")),
                    footer: Text(auth("claimProofFooter"))
                ) {
                    PhotosPicker(
                        selection: $proofPickerItem,
                        matching: .images,
                        photoLibrary: .shared()
                    ) {
                        Label(
                            auth("claimPickPhoto"),
                            systemImage: "photo"
                        )
                    }
                    Button {
                        showDocumentImporter = true
                    } label: {
                        Label(
                            auth("claimPickFile"),
                            systemImage: "doc"
                        )
                    }
                    if let proofFileName {
                        HStack {
                            Image(systemName: "paperclip")
                                .foregroundColor(.divePrimary)
                            Text(proofFileName)
                                .lineLimit(1)
                            Spacer()
                            Button(role: .destructive) {
                                proofImageData = nil
                                self.proofFileName = nil
                                proofPickerItem = nil
                            } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundColor(.secondary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                Section {
                    Toggle(isOn: $personalDataConsentAccepted) {
                        Text(
                            auth("claimConsent")
                        )
                        .font(.subheadline)
                    }
                }

                if let errorMessage {
                    Section {
                        Text(errorMessage)
                            .foregroundColor(.red)
                            .font(.footnote)
                    }
                }
            }
            .navigationTitle(auth("claimTitle"))
            .diveHubNavigationChrome()
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        dismiss()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(auth("claimSend")) {
                        submit()
                    }
                    .disabled(isSubmitting)
                }
            }
            .presentationDetents([.large])
            .presentationDragIndicator(.visible)
            .presentationContentInteraction(.scrolls)
            .overlay {
                if isSubmitting {
                    ProgressView()
                        .padding(20)
                        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12))
                }
            }
            .onChange(of: proofPickerItem) { newItem in
                Task { await loadProofPhoto(newItem) }
            }
            .fileImporter(
                isPresented: $showDocumentImporter,
                allowedContentTypes: [.pdf, .jpeg, .png],
                allowsMultipleSelection: false
            ) { result in
                handleDocumentImport(result)
            }
            .alert(
                localizationService.localizedString("partnerRegistrationSuccessTitle", table: "auth"),
                isPresented: $showSuccess
            ) {
                Button(localizationService.localizedString("done", table: "common")) {
                    dismiss()
                }
            } message: {
                Text(
                    successDetail
                        ?? auth("claimSuccess")
                )
            }
            .alert(
                auth("verifyEmailTitle"),
                isPresented: $showOtpPrompt
            ) {
                TextField(auth("otpCode"), text: $otpCodeInput)
                    .keyboardType(.numberPad)
                Button(localizationService.localizedString("cancel", table: "common"), role: .cancel) {
                    otpContinuation?.resume(throwing: CancellationError())
                    otpContinuation = nil
                }
                Button(localizationService.localizedString("ok", table: "common")) {
                    let code = otpCodeInput.trimmingCharacters(in: .whitespacesAndNewlines)
                    otpContinuation?.resume(returning: code)
                    otpContinuation = nil
                }
            } message: {
                Text(
                    auth("otpEmailBody")
                )
            }
        }
    }

    private func promptForOtp() async throws -> String {
        try await withCheckedThrowingContinuation { cont in
            Task { @MainActor in
                otpCodeInput = ""
                otpContinuation = cont
                showOtpPrompt = true
            }
        }
    }

    private func loadProofPhoto(_ item: PhotosPickerItem?) async {
        guard let item else { return }
        do {
            if let data = try await item.loadTransferable(type: Data.self) {
                await MainActor.run {
                    proofImageData = data
                    proofFileName = "proof.jpg"
                }
            }
        } catch {
            await MainActor.run {
                errorMessage = auth("claimPhotoFailed")
            }
        }
    }

    private func handleDocumentImport(_ result: Result<[URL], Error>) {
        switch result {
        case .success(let urls):
            guard let url = urls.first else { return }
            let accessed = url.startAccessingSecurityScopedResource()
            defer {
                if accessed { url.stopAccessingSecurityScopedResource() }
            }
            do {
                let data = try Data(contentsOf: url)
                proofImageData = data
                proofFileName = url.lastPathComponent
            } catch {
                errorMessage = auth("claimFileReadFailed")
            }
        case .failure:
            errorMessage = auth("claimFilePickFailed")
        }
    }

    private func submit() {
        errorMessage = nil
        let phone = contactPhone.trimmingCharacters(in: .whitespacesAndNewlines)
        let email = contactEmail.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !phone.isEmpty else {
            errorMessage = auth("claimErrPhone")
            return
        }
        guard email.contains("@") else {
            errorMessage = auth("claimErrEmail")
            return
        }
        guard let proofData = proofImageData, let fileName = proofFileName else {
            errorMessage = auth("claimErrProof")
            return
        }
        guard personalDataConsentAccepted else {
            errorMessage = auth("claimConsentRequired")
            return
        }

        let country = (prefill.country?.trimmingCharacters(in: .whitespacesAndNewlines)).flatMap {
            $0.isEmpty ? nil : $0
        } ?? "—"
        let city = (prefill.city?.trimmingCharacters(in: .whitespacesAndNewlines)).flatMap {
            $0.isEmpty ? nil : $0
        } ?? "—"
        // API requires min length 2
        let countrySafe = country.count >= 2 ? country : "N/A"
        let citySafe = city.count >= 2 ? city : "N/A"

        let mime: String
        let lower = fileName.lowercased()
        if lower.hasSuffix(".png") {
            mime = "image/png"
        } else if lower.hasSuffix(".pdf") {
            mime = "application/pdf"
        } else {
            mime = "image/jpeg"
        }

        isSubmitting = true
        Task {
            do {
                let session = try await NetworkService.shared.createPartnerRegistrationSession(
                    email: email
                )
                if session.otpRequired == true {
                    let code: String
                    if let dev = session.otpCode?.trimmingCharacters(in: .whitespacesAndNewlines),
                       !dev.isEmpty {
                        code = dev
                    } else {
                        code = try await promptForOtp()
                    }
                    _ = try await NetworkService.shared.verifyPartnerRegistrationSessionOtp(
                        sessionToken: session.sessionToken,
                        code: code
                    )
                }
                let proofURL = try await NetworkService.shared.uploadPartnerProof(
                    fileData: proofData,
                    filename: fileName,
                    mimeType: mime,
                    sessionToken: session.sessionToken
                )
                let body = PartnerRegistrationRequestBody(
                    kind: prefill.kind,
                    name: prefill.name,
                    description: nil,
                    contactEmail: email,
                    contactPhone: phone,
                    country: countrySafe,
                    city: citySafe,
                    address: prefill.address,
                    website: prefill.website,
                    shopType: nil,
                    latitude: prefill.latitude,
                    longitude: prefill.longitude,
                    personalDataConsent: true,
                    personalDataConsentText: ConsentTexts.registrationConsentText(),
                    claimShopId: prefill.claimShopId,
                    claimDiveCenterId: prefill.claimDiveCenterId,
                    proofDocumentUrl: proofURL,
                    registrationSessionToken: session.sessionToken
                )
                let res = try await NetworkService.shared.submitPartnerRegistration(body: body)
                await MainActor.run {
                    isSubmitting = false
                    successDetail = res.message
                    showSuccess = true
                }
            } catch {
                await MainActor.run {
                    isSubmitting = false
                    if let ne = error as? NetworkError {
                        errorMessage = ne.errorDescription
                    } else {
                        errorMessage = NetworkError.userFacingMessage(error)
                    }
                }
            }
        }
    }
}
