//
//  ProfileAvatarPresets.swift
//  DiveHub
//
//  Bundled diving-themed avatar presets + logo fallback.
//  Stored on the user as avatarUrl = "preset:<id>".
//

import SwiftUI
import UIKit

enum ProfileAvatarPresets {
    static let urlPrefix = "preset:"

    struct Item: Identifiable, Hashable {
        let id: String
        let assetName: String
        var avatarURLValue: String { "\(ProfileAvatarPresets.urlPrefix)\(id)" }
    }

    static let all: [Item] = [
        Item(id: "scuba", assetName: "avatar_preset_scuba"),
        Item(id: "reef", assetName: "avatar_preset_reef"),
        Item(id: "mask", assetName: "avatar_preset_mask"),
        Item(id: "turtle", assetName: "avatar_preset_turtle"),
        Item(id: "boat", assetName: "avatar_preset_boat"),
        Item(id: "whale", assetName: "avatar_preset_whale"),
    ]

    static func item(forAvatarURL url: String?) -> Item? {
        guard let raw = url?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        guard raw.hasPrefix(urlPrefix) else { return nil }
        let id = String(raw.dropFirst(urlPrefix.count))
        return all.first { $0.id == id }
    }

    static func isPresetURL(_ url: String?) -> Bool {
        item(forAvatarURL: url) != nil
    }

    static func uiImage(forAvatarURL url: String?) -> UIImage? {
        guard let item = item(forAvatarURL: url) else { return nil }
        return UIImage(named: item.assetName)
    }
}

/// Circular avatar: diving preset, remote photo, or DiveHub logo when missing/failed.
struct DiveHubUserAvatarView: View {
    let avatarURL: String?
    var size: CGFloat = 50

    @State private var remoteImage: UIImage?
    @State private var remoteFailed = false

    var body: some View {
        Group {
            if let preset = ProfileAvatarPresets.item(forAvatarURL: avatarURL) {
                Image(preset.assetName)
                    .resizable()
                    .scaledToFill()
            } else if let remoteImage {
                Image(uiImage: remoteImage)
                    .resizable()
                    .scaledToFill()
            } else if hasRemoteURL, !remoteFailed {
                ProgressView()
            } else {
                logoFallback
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
        .task(id: avatarURL) {
            await loadRemoteIfNeeded()
        }
    }

    private var hasRemoteURL: Bool {
        let raw = avatarURL?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return !raw.isEmpty && !ProfileAvatarPresets.isPresetURL(raw)
    }

    private var logoFallback: some View {
        Circle()
            .fill(Color(.secondarySystemFill))
            .overlay {
                DiveHubLogoMark()
                    .padding(size * 0.18)
            }
    }

    @MainActor
    private func loadRemoteIfNeeded() async {
        remoteImage = nil
        remoteFailed = false
        guard hasRemoteURL else { return }
        guard let resolved = NetworkService.shared.fullImageURL(from: avatarURL),
              let url = URL(string: resolved) else {
            remoteFailed = true
            return
        }
        if let cached = Self.cache.object(forKey: resolved as NSString) {
            remoteImage = cached
            return
        }
        do {
            let (data, response) = try await URLSession.shared.data(from: url)
            if let http = response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
                remoteFailed = true
                return
            }
            guard let image = UIImage(data: data) else {
                remoteFailed = true
                return
            }
            Self.cache.setObject(image, forKey: resolved as NSString)
            remoteImage = image
        } catch {
            remoteFailed = true
        }
    }

    private static let cache = NSCache<NSString, UIImage>()
}
