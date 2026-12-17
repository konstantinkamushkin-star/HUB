//
//  PostRegistrationProWelcomeView.swift
//  DiveHub
//

import SwiftUI

struct PostRegistrationProWelcomeView: View {
    @EnvironmentObject private var authService: AuthenticationService
    @StateObject private var loc = LocalizationService.shared

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    ZStack(alignment: .bottomLeading) {
                        LinearGradient(
                            colors: [Color.divePrimary, Color.divePrimary.opacity(0.75)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                        .frame(height: 160)
                        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))

                        VStack(alignment: .leading, spacing: 8) {
                            Image(systemName: "gift.fill")
                                .font(.system(size: 40))
                                .foregroundStyle(.white.opacity(0.95))
                            Text("ui_registration_pro_banner_title".localized)
                                .font(.title.bold())
                                .foregroundStyle(.white)
                            Text("ui_registration_pro_banner_subtitle".localized)
                                .font(.title3.weight(.semibold))
                                .foregroundStyle(.white.opacity(0.95))
                        }
                        .padding(20)
                    }
                    .padding(.horizontal, 4)

                    Text(loc.localizedString("proWelcomeTrial", table: "settings"))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)

                    Text(loc.localizedString("proSubscriptionDetails", table: "settings"))
                        .font(.subheadline)
                        .fixedSize(horizontal: false, vertical: true)

                    Button(action: { authService.dismissPostRegistrationProWelcome() }) {
                        Text("ui_registration_pro_banner_cta".localized)
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 16)
                            .background(Color.divePrimary)
                            .foregroundStyle(.white)
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    .padding(.top, 8)
                }
                .padding(20)
            }
            .background(Color(.systemGroupedBackground))
            .navigationBarTitleDisplayMode(.inline)
        }
    }
}
