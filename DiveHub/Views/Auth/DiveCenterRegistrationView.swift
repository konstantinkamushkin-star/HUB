//
//  DiveCenterRegistrationView.swift
//  DiveHub
//
//  Partner registration: separate kinds — dive center vs shop.
//

import SwiftUI
import MapKit

private enum PartnerRegKind: String, CaseIterable, Identifiable {
    case diveCenter = "dive_center"
    case shop = "shop"
    var id: String { rawValue }
}

struct DiveCenterRegistrationView: View {
    var claimPrefill: CatalogClaimPrefill? = nil

    @StateObject private var localizationService = LocalizationService.shared
    @Environment(\.dismiss) private var dismiss

    @State private var kind: PartnerRegKind = .diveCenter
    @State private var shopType: ShopType = .offline
    @State private var name = ""
    @State private var descriptionText = ""
    @State private var contactEmail = ""
    @State private var contactPhone = ""
    @State private var country = ""
    @State private var city = ""
    @State private var address = ""
    @State private var website = ""

    /// Точка для API: выбор на карте или после поиска по адресу.
    @State private var pickedCoordinate: CLLocationCoordinate2D?
    @State private var mapRegion = MKCoordinateRegion(
        center: CLLocationCoordinate2D(latitude: 25.0, longitude: -40.0),
        span: MKCoordinateSpan(latitudeDelta: 45, longitudeDelta: 45)
    )

    @State private var isSubmitting = false
    @State private var isGeocoding = false
    @State private var personalDataConsentAccepted = false
    @State private var errorMessage: String?
    @State private var showSuccess = false
    @State private var successDetail: String?
    @State private var didApplyClaimPrefill = false
    @State private var showOtpPrompt = false
    @State private var otpCodeInput = ""
    @State private var otpContinuation: CheckedContinuation<String, Error>?

    private var needsCoordinates: Bool {
        kind == .diveCenter || (kind == .shop && shopType == .offline)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    if claimPrefill != nil {
                        Text(localizationService.localizedString("claimListingIntro", table: "auth"))
                            .font(.footnote)
                            .foregroundColor(.secondary)
                            .listRowBackground(Color.clear)
                    } else {
                        Text(localizationService.localizedString("partnerRegistrationIntro", table: "auth"))
                            .font(.footnote)
                            .foregroundColor(.secondary)
                            .listRowBackground(Color.clear)
                    }
                }

                Section(header: Text(localizationService.localizedString("partnerKindSection", table: "auth"))) {
                    Picker(localizationService.localizedString("partnerKindSection", table: "auth"), selection: $kind) {
                        Text(localizationService.localizedString("partnerKindDiveCenter", table: "auth"))
                            .tag(PartnerRegKind.diveCenter)
                        Text(localizationService.localizedString("partnerKindShop", table: "auth"))
                            .tag(PartnerRegKind.shop)
                    }
                    .pickerStyle(.segmented)

                    if kind == .shop {
                        Picker(localizationService.localizedString("partnerShopType", table: "auth"), selection: $shopType) {
                            Text(localizationService.localizedString("partnerShopTypeOffline", table: "auth"))
                                .tag(ShopType.offline)
                            Text(localizationService.localizedString("partnerShopTypeOnline", table: "auth"))
                                .tag(ShopType.online)
                        }
                    }
                }

                Section {
                    TextField(localizationService.localizedString("diveCenterLegalName", table: "auth"), text: $name)
                }

                Section {
                    TextField(
                        localizationService.localizedString("diveCenterDescriptionField", table: "auth"),
                        text: $descriptionText,
                        axis: .vertical
                    )
                    .lineLimit(3...6)
                }

                Section(header: Text(localizationService.localizedString("partnerContactSection", table: "auth"))) {
                    TextField(localizationService.localizedString("partnerContactEmail", table: "auth"), text: $contactEmail)
                        .keyboardType(.emailAddress)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    TextField(localizationService.localizedString("partnerContactPhone", table: "auth"), text: $contactPhone)
                        .keyboardType(.phonePad)
                }

                Section(header: Text(localizationService.localizedString("partnerLocationSection", table: "auth"))) {
                    TextField(localizationService.localizedString("country", table: "explore"), text: $country)
                    TextField(localizationService.localizedString("partnerCity", table: "auth"), text: $city)
                    TextField(localizationService.localizedString("partnerAddressFull", table: "auth"), text: $address, axis: .vertical)
                        .lineLimit(2...4)
                }

                Section {
                    TextField(localizationService.localizedString("partnerWebsite", table: "auth"), text: $website)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }

                if needsCoordinates {
                    Section(
                        header: Text(localizationService.localizedString("partnerMapPickSection", table: "auth")),
                        footer: Text(localizationService.localizedString("partnerMapPickHint", table: "auth"))
                    ) {
                        CoordinatePickerMapView(
                            region: $mapRegion,
                            pickedCoordinate: $pickedCoordinate,
                            height: 220,
                            onPick: { _ in errorMessage = nil }
                        )
                        .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))

                        Button {
                            Task { await geocodeFromAddressFields() }
                        } label: {
                            HStack {
                                if isGeocoding {
                                    ProgressView()
                                }
                                Text(localizationService.localizedString("partnerFindByAddress", table: "auth"))
                            }
                            .frame(maxWidth: .infinity)
                        }
                        .disabled(isGeocoding)

                        if pickedCoordinate != nil {
                            Text(localizationService.localizedString("partnerLocationSelected", table: "auth"))
                                .font(.caption)
                                .foregroundColor(.secondary)
                        }
                    }
                }

                if let errorMessage {
                    Section {
                        Text(errorMessage)
                            .foregroundColor(.red)
                            .font(.footnote)
                    }
                }

                Section("ui_343n".localized) {
                    Toggle(isOn: $personalDataConsentAccepted) {
                        Text("ui_auth_consent_full_text".localized)
                    }
                    HStack(spacing: 16) {
                        Link("Политика конфиденциальности", destination: ConsentTexts.privacyPolicyURL)
                        Link("Пользовательское соглашение", destination: ConsentTexts.userAgreementURL)
                    }
                    .font(.caption)
                    Text("ui_auth_documents_open_in_browser".localized)
                        .font(.caption2)
                        .foregroundColor(.secondary)
                }

                Section {
                    Button(action: submit) {
                        HStack {
                            if isSubmitting {
                                ProgressView()
                            }
                            Text(localizationService.localizedString("submitPartnerApplication", table: "auth"))
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .disabled(isSubmitting || !isFormValid)
                }
            }
            .navigationTitle(localizationService.localizedString("partnerRegistrationTitle", table: "auth"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        dismiss()
                    }
                }
            }
            .alert(
                localizationService.localizedString("partnerRegistrationSuccessTitle", table: "auth"),
                isPresented: $showSuccess
            ) {
                Button(localizationService.localizedString("ok", table: "common")) {
                    dismiss()
                }
            } message: {
                Text(successDetail ?? localizationService.localizedString("partnerRegistrationSuccessBody", table: "auth"))
            }
            .alert(
                localizationService.localizedString("verifyEmailTitle", table: "auth"),
                isPresented: $showOtpPrompt
            ) {
                TextField(
                    localizationService.localizedString("otpCode", table: "auth"),
                    text: $otpCodeInput
                )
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
                    localizationService.localizedString("otpEmailBody", table: "auth")
                )
            }
            .onChange(of: kind) { _ in errorMessage = nil }
            .onChange(of: shopType) { _ in errorMessage = nil }
            .onAppear { applyClaimPrefillIfNeeded() }
        }
    }

    private var isFormValid: Bool {
        let base = !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && !contactEmail.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && !contactPhone.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && !country.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && !city.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && personalDataConsentAccepted
        if needsCoordinates {
            return base && pickedCoordinate != nil
        }
        return base
    }

    private func geocodeFromAddressFields() async {
        errorMessage = nil
        let c = country.trimmingCharacters(in: .whitespacesAndNewlines)
        let ct = city.trimmingCharacters(in: .whitespacesAndNewlines)
        let ad = address.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !c.isEmpty, !ct.isEmpty, !ad.isEmpty else {
            errorMessage = localizationService.localizedString("partnerGeocodeMissingFields", table: "auth")
            return
        }

        let query = [ad, ct, c].joined(separator: ", ")
        isGeocoding = true
        defer { isGeocoding = false }

        let request = MKLocalSearch.Request()
        request.naturalLanguageQuery = query

        do {
            let response = try await MKLocalSearch(request: request).start()
            guard let item = response.mapItems.first else {
                errorMessage = localizationService.localizedString("partnerGeocodeNoResults", table: "auth")
                return
            }
            let coord = mapItemCoordinate(item)
            guard coord.latitude.isFinite, coord.longitude.isFinite else {
                errorMessage = localizationService.localizedString("partnerGeocodeNoResults", table: "auth")
                return
            }
            pickedCoordinate = coord
            mapRegion = MKCoordinateRegion(
                center: coord,
                span: MKCoordinateSpan(latitudeDelta: 0.06, longitudeDelta: 0.06)
            )
        } catch {
            errorMessage = localizationService.localizedString("partnerGeocodeFailed", table: "auth")
        }
    }

    private func submit() {
        errorMessage = nil
        let nameTrimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let descTrimmed = descriptionText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard personalDataConsentAccepted else {
            errorMessage = "Для отправки заявки нужно согласие на обработку персональных данных."
            return
        }

        var lat: Double? = nil
        var lon: Double? = nil
        if needsCoordinates {
            guard let coord = pickedCoordinate else {
                errorMessage = localizationService.localizedString("partnerRegistrationPickLocation", table: "auth")
                return
            }
            lat = coord.latitude
            lon = coord.longitude
            guard let lat, let lon, (-90...90).contains(lat), (-180...180).contains(lon) else {
                errorMessage = localizationService.localizedString("partnerRegistrationPickLocation", table: "auth")
                return
            }
        }

        let email = contactEmail.trimmingCharacters(in: .whitespacesAndNewlines)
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
                let body = PartnerRegistrationRequestBody(
                    kind: kind.rawValue,
                    name: nameTrimmed,
                    description: descTrimmed.isEmpty ? nil : descTrimmed,
                    contactEmail: email,
                    contactPhone: contactPhone.trimmingCharacters(in: .whitespacesAndNewlines),
                    country: country.trimmingCharacters(in: .whitespacesAndNewlines),
                    city: city.trimmingCharacters(in: .whitespacesAndNewlines),
                    address: address.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                        ? nil
                        : address.trimmingCharacters(in: .whitespacesAndNewlines),
                    website: website.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                        ? nil
                        : website.trimmingCharacters(in: .whitespacesAndNewlines),
                    shopType: kind == .shop ? shopType.rawValue : nil,
                    latitude: lat,
                    longitude: lon,
                    personalDataConsent: true,
                    personalDataConsentText: ConsentTexts.registrationConsentText(),
                    claimShopId: claimPrefill?.claimShopId,
                    claimDiveCenterId: claimPrefill?.claimDiveCenterId,
                    proofDocumentUrl: nil,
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
                    if error is CancellationError {
                        errorMessage = localizationService.localizedString("claimOtpCancelled", table: "auth")
                    } else if let ne = error as? NetworkError {
                        errorMessage = ne.errorDescription
                    } else {
                        errorMessage = NetworkError.userFacingMessage(error)
                    }
                }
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

    private func applyClaimPrefillIfNeeded() {
        guard !didApplyClaimPrefill, let prefill = claimPrefill else { return }
        didApplyClaimPrefill = true
        kind = prefill.kind == "shop" ? .shop : .diveCenter
        name = prefill.name
        contactPhone = prefill.phone ?? ""
        contactEmail = prefill.email ?? ""
        website = prefill.website ?? ""
        address = prefill.address ?? ""
        city = prefill.city ?? ""
        country = prefill.country ?? ""
        if let lat = prefill.latitude, let lon = prefill.longitude {
            let coord = CLLocationCoordinate2D(latitude: lat, longitude: lon)
            pickedCoordinate = coord
            mapRegion = MKCoordinateRegion(
                center: coord,
                span: MKCoordinateSpan(latitudeDelta: 0.06, longitudeDelta: 0.06)
            )
        }
    }

    private func mapItemCoordinate(_ item: MKMapItem) -> CLLocationCoordinate2D {
        if #available(iOS 26.0, *) {
            return item.location.coordinate
        }
        return item.placemark.coordinate
    }
}

#Preview {
    DiveCenterRegistrationView()
}
