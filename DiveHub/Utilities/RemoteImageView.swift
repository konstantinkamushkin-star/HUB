//
//  RemoteImageView.swift
//  DiveHub
//

import ImageIO
import SwiftUI
import UIKit

/// URLSession-based image view — more reliable than `AsyncImage` for `/api/media/files/*` on device.
struct RemoteImageView: View {
    enum DisplayMode {
        case fill
        case fit
    }

    let urlString: String?
    var displayMode: DisplayMode = .fill
    var failureSystemImage: String = "photo"
    var showsProgress: Bool = true
    var onFailed: (() -> Void)?

    @State private var image: UIImage?
    @State private var failed = false

    private var resolvedURLString: String? {
        NetworkService.shared.fullImageURL(from: urlString)
    }

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: displayMode == .fill ? .fill : .fit)
            } else if failed {
                // When caller handles failure (e.g. initials placeholder), keep the slot empty.
                if onFailed == nil {
                    Image(systemName: failureSystemImage)
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            } else if showsProgress {
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .task(id: resolvedURLString) {
            await loadImage()
        }
    }

    @MainActor
    private func loadImage() async {
        image = nil
        failed = false
        guard let resolvedURLString,
              let url = URL(string: resolvedURLString) else {
            markFailed()
            return
        }
        // Never paint Google/DuckDuckGo generated letter tiles as brand logos.
        if CatalogLogoResolver.isGeneratedLetterFaviconURL(resolvedURLString) {
            markFailed()
            return
        }
        if let cached = Self.cache.object(forKey: resolvedURLString as NSString) {
            image = cached
            return
        }
        do {
            // Resign-on-401/403 for /media/private/ (Android Coil parity).
            let (data, response) = try await PrivateMediaResign.loadData(from: url)
            guard !data.isEmpty else {
                markFailed()
                return
            }
            if let http = response as? HTTPURLResponse,
               !(200...299).contains(http.statusCode) {
                let type = http.value(forHTTPHeaderField: "Content-Type")?.lowercased() ?? ""
                // Favicon CDNs (Google/DuckDuckGo) often return PNG with HTTP 404.
                let looksLikeImageResponse = type.contains("image")
                    || resolvedURLString.contains("favicons")
                    || resolvedURLString.contains("duckduckgo.com/ip3/")
                guard looksLikeImageResponse else {
                    markFailed()
                    return
                }
            }
            guard let loaded = Self.decodeImage(data: data) else {
                markFailed()
                return
            }
            Self.cache.setObject(loaded, forKey: resolvedURLString as NSString)
            image = loaded
        } catch {
            markFailed()
        }
    }

    @MainActor
    private func markFailed() {
        failed = true
        onFailed?()
    }

    /// `UIImage(data:)` often fails for `.ico`; ImageIO handles many ICO files.
    private static func decodeImage(data: Data) -> UIImage? {
        if let image = UIImage(data: data) {
            return image
        }
        guard let source = CGImageSourceCreateWithData(data as CFData, nil) else {
            return nil
        }
        let count = CGImageSourceGetCount(source)
        guard count > 0 else { return nil }
        // Prefer the largest frame in multi-size ICO.
        var bestIndex = 0
        var bestPixels = 0
        for index in 0..<count {
            guard let props = CGImageSourceCopyPropertiesAtIndex(source, index, nil) as? [CFString: Any] else {
                continue
            }
            let w = props[kCGImagePropertyPixelWidth] as? Int ?? 0
            let h = props[kCGImagePropertyPixelHeight] as? Int ?? 0
            let pixels = w * h
            if pixels > bestPixels {
                bestPixels = pixels
                bestIndex = index
            }
        }
        guard let cgImage = CGImageSourceCreateImageAtIndex(source, bestIndex, nil) else {
            return nil
        }
        return UIImage(cgImage: cgImage)
    }

    private static let cache = NSCache<NSString, UIImage>()

    /// Shared with fullscreen viewer so tap-to-zoom reuses already loaded feed/chat images.
    static func cachedImage(for urlString: String?) -> UIImage? {
        guard let key = NetworkService.shared.fullImageURL(from: urlString) ?? urlString else { return nil }
        return cache.object(forKey: key as NSString)
    }

    static func storeCachedImage(_ image: UIImage, for urlString: String?) {
        guard let key = NetworkService.shared.fullImageURL(from: urlString) ?? urlString else { return }
        cache.setObject(image, forKey: key as NSString)
    }
}
