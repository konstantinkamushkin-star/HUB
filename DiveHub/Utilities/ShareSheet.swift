//
//  ShareSheet.swift
//  DiveHub
//

import SwiftUI
import UIKit

enum SharePresenter {
    static func present(items: [Any]) {
        guard !items.isEmpty, let presenter = topViewController() else { return }

        let controller = UIActivityViewController(activityItems: items, applicationActivities: nil)
        controller.completionWithItemsHandler = { _, _, _, _ in
            ProcessedMediaShare.cleanupTemporaryFiles()
        }
        if let popover = controller.popoverPresentationController {
            popover.sourceView = presenter.view
            popover.sourceRect = CGRect(
                x: presenter.view.bounds.midX,
                y: presenter.view.bounds.midY,
                width: 0,
                height: 0
            )
            popover.permittedArrowDirections = []
        }
        presenter.present(controller, animated: true)
    }

    private static func topViewController(base: UIViewController? = nil) -> UIViewController? {
        let root = base ?? UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)?
            .rootViewController

        if let navigation = root as? UINavigationController {
            return topViewController(base: navigation.visibleViewController)
        }
        if let tab = root as? UITabBarController {
            return topViewController(base: tab.selectedViewController)
        }
        if let presented = root?.presentedViewController, !presented.isBeingDismissed {
            return topViewController(base: presented)
        }
        return root
    }
}

enum ProcessedMediaShare {
    private static var temporaryFileURLs: [URL] = []

    static func items(for media: Any, localizationService: LocalizationService) -> [Any] {
        let isVideo: Bool = {
            guard let url = media as? URL else { return false }
            let ext = url.pathExtension.lowercased()
            return ["mp4", "mov", "m4v", "3gp", "avi"].contains(ext)
        }()

        let promoKey = isVideo ? "shareProcessedVideoPromo" : "shareProcessedPromo"
        let promo = String(
            format: localizationService.localizedString(promoKey, table: "imageEditing"),
            AppMarketing.appStoreURL.absoluteString
        )
        let payload = shareablePayload(for: media)
        return [payload, promo]
    }

    static func cleanupTemporaryFiles() {
        for url in temporaryFileURLs {
            try? FileManager.default.removeItem(at: url)
        }
        temporaryFileURLs.removeAll()
    }

    private static func shareablePayload(for media: Any) -> Any {
        if let image = media as? UIImage, let fileURL = writeTemporaryJPEG(image) {
            temporaryFileURLs.append(fileURL)
            return fileURL
        }
        return media
    }

    private static func writeTemporaryJPEG(_ image: UIImage) -> URL? {
        guard let data = image.jpegData(compressionQuality: 0.92) else { return nil }
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("divehub-share-\(UUID().uuidString).jpg")
        do {
            try data.write(to: url, options: .atomic)
            return url
        } catch {
            return nil
        }
    }
}
