//
//  CloudImageJPEGEncoder.swift
//  DiveHub
//
//  Подготовка JPEG для облачного Bech: downscale при декоде (ImageIO), один encode.
//

import ImageIO
import UIKit
import UniformTypeIdentifiers

nonisolated enum CloudImageJPEGEncoder {
    static let defaultMaxSide: CGFloat = 2048
    /// 0.88 — визуально lossless для входа в Bech; меньше upload, чем 0.92, без потери на выходе.
    static let defaultQuality: CGFloat = 0.88

    /// Быстрый путь из сырых байт (HEIC/JPEG/PNG из Photos): EXIF-поворот + downscale при декоде.
    static func jpegData(
        from imageData: Data,
        maxSide: CGFloat = defaultMaxSide,
        quality: CGFloat = defaultQuality
    ) -> Data? {
        guard let source = CGImageSourceCreateWithData(imageData as CFData, nil) else {
            return nil
        }
        let maxPixel = Int(max(1, maxSide.rounded()))
        let thumbOptions: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixel,
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, thumbOptions as CFDictionary) else {
            return nil
        }
        return encodeJPEG(cgImage: cgImage, quality: quality)
    }

    /// UIImage уже в памяти (камера, превью): один draw с учётом orientation + scale.
    static func jpegData(
        from image: UIImage,
        maxSide: CGFloat = defaultMaxSide,
        quality: CGFloat = defaultQuality
    ) -> Data? {
        let pixelW = image.size.width * image.scale
        let pixelH = image.size.height * image.scale
        guard pixelW > 0, pixelH > 0 else { return nil }

        let longest = max(pixelW, pixelH)
        let factor = longest > maxSide ? maxSide / longest : 1
        let outW = pixelW * factor
        let outH = pixelH * factor

        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: outW, height: outH), format: format)
        let rendered = renderer.image { _ in
            image.draw(in: CGRect(x: 0, y: 0, width: outW, height: outH))
        }
        guard let cgImage = rendered.cgImage else { return nil }
        return encodeJPEG(cgImage: cgImage, quality: quality)
    }

    /// Превью для UI без полного декода 12 МП.
    static func previewImage(from imageData: Data, maxSide: CGFloat = defaultMaxSide) -> UIImage? {
        guard let jpeg = jpegData(from: imageData, maxSide: maxSide) else { return nil }
        return UIImage(data: jpeg)
    }

    private static func encodeJPEG(cgImage: CGImage, quality: CGFloat) -> Data? {
        let out = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(out, UTType.jpeg.identifier as CFString, 1, nil) else {
            return nil
        }
        let q = max(0.1, min(1.0, quality))
        CGImageDestinationAddImage(dest, cgImage, [kCGImageDestinationLossyCompressionQuality: q] as CFDictionary)
        guard CGImageDestinationFinalize(dest) else { return nil }
        return out as Data
    }
}
