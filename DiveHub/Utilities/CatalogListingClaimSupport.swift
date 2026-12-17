//
//  CatalogListingClaimSupport.swift
//  DiveHub
//

import Foundation
import CoreLocation
import SwiftUI

struct CatalogClaimPrefill: Identifiable {
    let id: String
    let kind: String // dive_center | shop
    let claimShopId: String?
    let claimDiveCenterId: String?
    let name: String
    let phone: String?
    let email: String?
    let website: String?
    let address: String?
    let city: String?
    let country: String?
    let latitude: Double?
    let longitude: Double?

    static func from(shop: Shop) -> CatalogClaimPrefill {
        CatalogClaimPrefill(
            id: shop.id,
            kind: "shop",
            claimShopId: shop.id,
            claimDiveCenterId: nil,
            name: shop.displayName,
            phone: CatalogContactFormatting.phones(from: shop.contactInfo?.phone).first,
            email: shop.contactInfo?.email,
            website: shop.contactInfo?.website,
            address: shop.location.address,
            city: shop.location.city,
            country: shop.location.country,
            latitude: shop.location.latitude != 0 ? shop.location.latitude : nil,
            longitude: shop.location.longitude != 0 ? shop.location.longitude : nil
        )
    }

    static func from(center: DiveCenter) -> CatalogClaimPrefill {
        CatalogClaimPrefill(
            id: center.id,
            kind: "dive_center",
            claimShopId: nil,
            claimDiveCenterId: center.id,
            name: center.name,
            phone: CatalogContactFormatting.phones(from: center.contactInfo.phone).first,
            email: center.contactInfo.email.isEmpty ? nil : center.contactInfo.email,
            website: center.contactInfo.website,
            address: center.location.address.isEmpty ? nil : center.location.address,
            city: center.location.city.isEmpty ? nil : center.location.city,
            country: center.location.country.isEmpty ? nil : center.location.country,
            latitude: center.location.latitude != 0 ? center.location.latitude : nil,
            longitude: center.location.longitude != 0 ? center.location.longitude : nil
        )
    }
}

enum CatalogListingClaimSupport {
    static func shouldShowOwnerClaim(listingOnly: Bool?, isPartner: Bool?, dataSource: String?) -> Bool {
        if dataSource == "open_sources" { return true }
        if listingOnly == true { return true }
        if isPartner == true { return false }
        // Missing flags (older API) → treat as catalog so claim CTA stays visible.
        return isPartner != true
    }

    /// Convenience for models that always have non-optional flags.
    static func shouldShowOwnerClaim(listingOnly: Bool, isPartner: Bool, dataSource: String?) -> Bool {
        shouldShowOwnerClaim(
            listingOnly: Optional(listingOnly),
            isPartner: Optional(isPartner),
            dataSource: dataSource
        )
    }

    static func openSourcesDisclaimer(language: AppLanguage) -> String {
        switch language {
        case .russian:
            return "Данные взяты из открытых источников."
        default:
            return "Data from open sources."
        }
    }

    static func partnerInviteLead(language: AppLanguage) -> String {
        switch language {
        case .russian:
            return "Если это ваш бизнес и вы хотите стать нашими партнёрами, "
        default:
            return "If this is your business and you want to become our partners, "
        }
    }

    static func partnerInviteAction(language: AppLanguage) -> String {
        switch language {
        case .russian:
            return "свяжитесь с нами"
        default:
            return "contact us"
        }
    }

    static func partnerInvitePeriod(language: AppLanguage) -> String {
        switch language {
        case .russian:
            return "."
        default:
            return "."
        }
    }
}

struct CatalogListingClaimFooter: View {
    let language: AppLanguage
    let onContact: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Divider()
            Text(CatalogListingClaimSupport.openSourcesDisclaimer(language: language))
                .font(.footnote)
                .foregroundColor(.secondary)

            (
                Text(CatalogListingClaimSupport.partnerInviteLead(language: language))
                    .foregroundColor(.secondary)
                + Text(CatalogListingClaimSupport.partnerInviteAction(language: language))
                    .foregroundColor(.divePrimary)
                    .underline()
                + Text(CatalogListingClaimSupport.partnerInvitePeriod(language: language))
                    .foregroundColor(.secondary)
            )
            .font(.footnote)
            .fixedSize(horizontal: false, vertical: true)
            .contentShape(Rectangle())
            .onTapGesture(perform: onContact)
            .accessibilityAddTraits(.isButton)
            .accessibilityLabel(
                CatalogListingClaimSupport.partnerInviteLead(language: language)
                    + CatalogListingClaimSupport.partnerInviteAction(language: language)
                    + CatalogListingClaimSupport.partnerInvitePeriod(language: language)
            )
        }
        .padding(.top, 8)
    }
}
