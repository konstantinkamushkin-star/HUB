//
//  ProcessedMediaBranding.swift
//  DiveHub
//
//  On-device match of backend MediaBrandingService: logo + “colored by DiveHub”
//  at 50% opacity, bottom-trailing.
//

import CoreGraphics
import ImageIO
import UIKit
import UniformTypeIdentifiers

nonisolated enum ProcessedMediaBranding {
    static let caption = "colored by DiveHub"
    static let opacity: CGFloat = 0.5

    static func watermarkJPEG(_ jpeg: Data) -> Data {
        guard let image = UIImage(data: jpeg), let stamped = stamp(image) else { return jpeg }
        return encodeJPEG(stamped) ?? jpeg
    }

    /// Transparent full-frame overlay (logo + caption) for burning into video frames.
    static func overlayImage(width: Int, height: Int) -> UIImage? {
        guard width >= 32, height >= 32 else { return nil }
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = false
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format)
        return renderer.image { ctx in
            UIColor.clear.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
            drawWatermark(width: width, height: height)
        }
    }

    static func stamp(_ image: UIImage) -> UIImage? {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let w = max(2, Int((image.size.width * image.scale).rounded()))
        let h = max(2, Int((image.size.height * image.scale).rounded()))
        guard w >= 32, h >= 32 else { return image }

        let renderer = UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: format)
        return renderer.image { _ in
            image.draw(in: CGRect(x: 0, y: 0, width: w, height: h))
            drawWatermark(width: w, height: h)
        }
    }

    private static func drawWatermark(width w: Int, height h: Int) {
        let margin = max(8, Int((Double(w) * 0.03).rounded()))
        let gap = max(4, Int((Double(w) * 0.012).rounded()))
        let fontSize = min(42, max(18, Int((Double(w) * 0.028).rounded())))
        let textWidthApprox = Int((Double(caption.count) * Double(fontSize) * 0.55).rounded())
        let textHeight = Int((Double(fontSize) * 1.25).rounded())
        let logoTargetH = min(56, max(22, Int((Double(textHeight) * 1.35).rounded())))

        let logo = UIImage(named: "BrandLogoMask")
        var logoW = 0
        var logoH = 0
        var logoToDraw: UIImage?
        if let logo, logo.size.height > 0 {
            let scale = CGFloat(logoTargetH) / logo.size.height
            logoW = max(1, Int((logo.size.width * scale).rounded()))
            logoH = logoTargetH
            logoToDraw = logo
        }

        let blockW = logoW + (logoToDraw == nil ? 0 : gap) + textWidthApprox
        let blockH = max(logoH, textHeight)
        let left = max(0, w - blockW - margin)
        let top = max(0, h - blockH - margin)
        let textX = left + logoW + (logoToDraw == nil ? 0 : gap)
        let textY = top + Int(((Double(blockH) + Double(fontSize)) / 2.0).rounded())
        let shadowBlur = max(1, Int((Double(fontSize) * 0.15).rounded()))
        let shadowDy = max(1, Int((Double(fontSize) * 0.06).rounded()))

        let font = UIFont(name: "Helvetica", size: CGFloat(fontSize)) ?? .systemFont(ofSize: CGFloat(fontSize))
        let shadow = NSShadow()
        shadow.shadowColor = UIColor.black.withAlphaComponent(0.45)
        shadow.shadowBlurRadius = CGFloat(shadowBlur)
        shadow.shadowOffset = CGSize(width: 0, height: CGFloat(shadowDy))
        let attrs: [NSAttributedString.Key: Any] = [
            .font: font,
            .foregroundColor: UIColor.white.withAlphaComponent(opacity),
            .shadow: shadow,
        ]

        if let logoToDraw {
            let logoTop = top + (blockH - logoH) / 2
            logoToDraw.draw(
                in: CGRect(x: left, y: logoTop, width: logoW, height: logoH),
                blendMode: .normal,
                alpha: opacity
            )
        }
        (caption as NSString).draw(
            at: CGPoint(x: CGFloat(textX), y: CGFloat(textY) - font.ascender),
            withAttributes: attrs
        )
    }

    private static func encodeJPEG(_ image: UIImage) -> Data? {
        guard let cg = image.cgImage else { return image.jpegData(compressionQuality: 0.92) }
        let out = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(out, UTType.jpeg.identifier as CFString, 1, nil) else {
            return nil
        }
        CGImageDestinationAddImage(dest, cg, [kCGImageDestinationLossyCompressionQuality: 0.92] as CFDictionary)
        guard CGImageDestinationFinalize(dest) else { return nil }
        return out as Data
    }
}
