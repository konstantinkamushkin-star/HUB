//
//  PersonalDataConsentRow.swift
//  DiveHub
//

import SwiftUI

struct PersonalDataConsentRow: View {
    @Binding var isAccepted: Bool
    @ObservedObject private var localizationService = LocalizationService.shared

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Button {
                isAccepted.toggle()
            } label: {
                Image(systemName: isAccepted ? "checkmark.square.fill" : "square")
                    .font(.title3)
                    .foregroundStyle(isAccepted ? Color.divePrimary : .secondary)
            }
            .buttonStyle(.plain)
            VStack(alignment: .leading, spacing: 4) {
                if localizationService.currentLanguage == .english {
                    Text(englishConsentAttributed)
                        .font(.footnote)
                } else {
                    Text(localizationService.localizedString("consentCheckboxShort", table: "onboarding"))
                        .font(.footnote)
                    HStack(spacing: 10) {
                        Link(
                            localizationService.localizedString("privacyPolicyLinkTitle", table: "auth"),
                            destination: ConsentTexts.privacyPolicyURL
                        )
                        Link(
                            localizationService.localizedString("userAgreementLinkTitle", table: "auth"),
                            destination: ConsentTexts.userAgreementURL
                        )
                    }
                    .font(.caption)
                }
            }
        }
    }

    private var englishConsentAttributed: AttributedString {
        var a = AttributedString("I agree to the ")
        var p = AttributedString("Privacy Policy")
        p.link = ConsentTexts.privacyPolicyURL
        let mid = AttributedString(" and ")
        var t = AttributedString("Terms of Use")
        t.link = ConsentTexts.userAgreementURL
        a.append(p)
        a.append(mid)
        a.append(t)
        return a
    }
}
