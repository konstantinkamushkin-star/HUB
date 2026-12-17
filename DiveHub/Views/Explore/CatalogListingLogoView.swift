//
//  CatalogListingLogoView.swift
//  DiveHub
//

import SwiftUI

/// Full-bleed hero logo — matches live Alpha public screen (edge-to-edge, stretched to fill).
struct CatalogListingLogoView: View {
    let name: String
    let photos: [String]
    let website: String?

    @Environment(\.colorScheme) private var colorScheme
    @State private var logoURL: String?
    @State private var didResolve = false
    @State private var loadFailed = false
    @State private var fullscreenPhoto: FullscreenImagePresentation?

    private let heroHeight: CGFloat = 168

    var body: some View {
        ZStack {
            Rectangle()
                .fill(logoPlateColor)

            if showPlaceholder {
                initialsPlaceholder
            } else if let logoURL {
                logoContent(for: logoURL)
            } else {
                ProgressView()
            }
        }
        .frame(maxWidth: .infinity)
        .frame(height: heroHeight)
        .contentShape(Rectangle())
        .onTapGesture {
            guard let logoURL, !CatalogContactFormatting.isLikelySVG(logoURL) else { return }
            fullscreenPhoto = .remote([logoURL])
        }
        .fullscreenImageCover($fullscreenPhoto)
        .onAppear {
            // First paint from stored photos — no website scrape.
            if logoURL == nil, let sync = CatalogLogoResolver.resolveSync(photos: photos) {
                logoURL = sync
                didResolve = true
            }
        }
        .task(id: taskKey) {
            loadFailed = false
            if logoURL == nil, let sync = CatalogLogoResolver.resolveSync(photos: photos) {
                logoURL = sync
            }
            let resolved = await CatalogLogoResolver.resolve(photos: photos, website: website)
            if let resolved {
                logoURL = resolved
            }
            didResolve = true
        }
    }

    private var showPlaceholder: Bool {
        (didResolve && logoURL == nil) || loadFailed
    }

    @ViewBuilder
    private func logoContent(for url: String) -> some View {
        if CatalogContactFormatting.isLikelySVG(url) {
            RemoteSVGLogoView(urlString: url) {
                loadFailed = true
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            // Stretch to banner bounds (same look as live Alpha — not letterboxed Fit).
            RemoteImageView(
                urlString: url,
                displayMode: .fill,
                failureSystemImage: "building.2",
                showsProgress: true,
                onFailed: { loadFailed = true }
            )
            .scaledToFill()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .clipped()
        }
    }

    private var logoPlateColor: Color {
        colorScheme == .dark
            ? Color(.secondarySystemBackground)
            : Color(red: 0.14, green: 0.16, blue: 0.20)
    }

    private var initialsPlaceholder: some View {
        Text(initials)
            .font(.system(size: 40, weight: .semibold, design: .rounded))
            .foregroundStyle(colorScheme == .dark ? Color.secondary : Color.white.opacity(0.85))
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .accessibilityLabel(name)
    }

    private var initials: String {
        let parts = name
            .split(whereSeparator: { $0.isWhitespace || $0 == "-" })
            .prefix(2)
        let chars = parts.compactMap { $0.first.map { String($0).uppercased() } }
        if !chars.isEmpty {
            return chars.joined()
        }
        return String(name.prefix(1)).uppercased()
    }

    private var taskKey: String {
        "\(photos.joined(separator: "|"))|\(website ?? "")|\(name)"
    }
}
