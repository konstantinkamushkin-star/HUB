//
//  LabColorTransfer.swift
//  DiveHub
//
//  Matches backend video_global_tone.py: Reinhard LAB transfer in OpenCV 8-bit Lab.
//

import CoreGraphics
import CoreImage
import UIKit

struct LabStats: Sendable {
    var mean: (Double, Double, Double)
    var std: (Double, Double, Double)
}

/// Packed RGB LUT: index `((r * n + g) * n + b) * 3`.
struct LabRgbLut: Sendable {
    let size: Int
    let rgb: [UInt8]
}

nonisolated enum LabColorTransfer {
    static let cubeDimension = 33

    static func pooledStats(bgraPacked frames: [(pixels: [UInt8], width: Int, height: Int)]) -> LabStats? {
        var sum = (0.0, 0.0, 0.0)
        var sum2 = (0.0, 0.0, 0.0)
        var n = 0.0
        for frame in frames {
            let count = frame.width * frame.height
            guard frame.pixels.count >= count * 4, count > 0 else { continue }
            n += Double(count)
            frame.pixels.withUnsafeBufferPointer { buf in
                guard let base = buf.baseAddress else { return }
                for i in 0..<count {
                    let o = i * 4
                    let lab = rgbToLab(Double(base[o + 2]), Double(base[o + 1]), Double(base[o]))
                    sum.0 += lab.0
                    sum.1 += lab.1
                    sum.2 += lab.2
                    sum2.0 += lab.0 * lab.0
                    sum2.1 += lab.1 * lab.1
                    sum2.2 += lab.2 * lab.2
                }
            }
        }
        guard n > 0 else { return nil }
        let mean = (sum.0 / n, sum.1 / n, sum.2 / n)
        let var0 = max(0, sum2.0 / n - mean.0 * mean.0)
        let var1 = max(0, sum2.1 / n - mean.1 * mean.1)
        let var2 = max(0, sum2.2 / n - mean.2 * mean.2)
        let std = (max(sqrt(var0), 1e-3), max(sqrt(var1), 1e-3), max(sqrt(var2), 1e-3))
        return LabStats(mean: mean, std: std)
    }

    static func pooledStats(of images: [UIImage]) -> LabStats? {
        var sum = (0.0, 0.0, 0.0)
        var sum2 = (0.0, 0.0, 0.0)
        var n = 0.0
        for image in images {
            guard let buf = rgbBytes(image) else { continue }
            let count = buf.pixels.count / 4
            n += Double(count)
            for i in 0..<count {
                let o = i * 4
                let lab = rgbToLab(
                    Double(buf.pixels[o]),
                    Double(buf.pixels[o + 1]),
                    Double(buf.pixels[o + 2])
                )
                sum.0 += lab.0
                sum.1 += lab.1
                sum.2 += lab.2
                sum2.0 += lab.0 * lab.0
                sum2.1 += lab.1 * lab.1
                sum2.2 += lab.2 * lab.2
            }
        }
        guard n > 0 else { return nil }
        let mean = (sum.0 / n, sum.1 / n, sum.2 / n)
        let var0 = max(0, sum2.0 / n - mean.0 * mean.0)
        let var1 = max(0, sum2.1 / n - mean.1 * mean.1)
        let var2 = max(0, sum2.2 / n - mean.2 * mean.2)
        let std = (max(sqrt(var0), 1e-3), max(sqrt(var1), 1e-3), max(sqrt(var2), 1e-3))
        return LabStats(mean: mean, std: std)
    }

    static func buildLut(src: LabStats, dst: LabStats, size: Int = cubeDimension) -> LabRgbLut {
        let n = max(2, size)
        let denom = Double(n - 1)
        var rgb = [UInt8](repeating: 0, count: n * n * n * 3)
        var i = 0
        for ri in 0..<n {
            let r = Double(ri) / denom * 255.0
            for gi in 0..<n {
                let g = Double(gi) / denom * 255.0
                for bi in 0..<n {
                    let b = Double(bi) / denom * 255.0
                    let lab = rgbToLab(r, g, b)
                    let t = apply(L: lab.0, a: lab.1, b: lab.2, src: src, dst: dst)
                    let out = labToRgb(
                        min(255, max(0, t.0)),
                        min(255, max(0, t.1)),
                        min(255, max(0, t.2))
                    )
                    rgb[i] = UInt8(min(255, max(0, out.0.rounded())))
                    rgb[i &+ 1] = UInt8(min(255, max(0, out.1.rounded())))
                    rgb[i &+ 2] = UInt8(min(255, max(0, out.2.rounded())))
                    i += 3
                }
            }
        }
        return LabRgbLut(size: n, rgb: rgb)
    }

    /// Trilinear RGB LUT — same look as Reinhard LAB, without per-pixel pow/cbrt.
    static func applyLut(
        bgra: UnsafeMutableRawPointer,
        width: Int,
        height: Int,
        bytesPerRow: Int,
        lut: LabRgbLut
    ) {
        guard width > 0, height > 0, lut.size >= 2, lut.rgb.count >= lut.size * lut.size * lut.size * 3 else { return }
        let n = lut.size
        let nm1 = n - 1
        lut.rgb.withUnsafeBufferPointer { table in
            DispatchQueue.concurrentPerform(iterations: height) { y in
                let row = bgra.advanced(by: y * bytesPerRow).assumingMemoryBound(to: UInt8.self)
                func sample(_ ri: Int, _ gi: Int, _ bi: Int) -> (Int, Int, Int) {
                    let o = ((ri * n + gi) * n + bi) * 3
                    return (Int(table[o]), Int(table[o &+ 1]), Int(table[o &+ 2]))
                }
                func lerp3(_ a: (Int, Int, Int), _ b: (Int, Int, Int), _ t: Int, _ it: Int) -> (Int, Int, Int) {
                    (
                        (a.0 * it + b.0 * t) >> 8,
                        (a.1 * it + b.1 * t) >> 8,
                        (a.2 * it + b.2 * t) >> 8
                    )
                }
                for x in 0..<width {
                    let p = x &* 4
                    let r = Int(row[p &+ 2])
                    let g = Int(row[p &+ 1])
                    let b = Int(row[p])
                    let rx = (r * nm1 * 256) / 255
                    let gx = (g * nm1 * 256) / 255
                    let bx = (b * nm1 * 256) / 255
                    let r0 = rx >> 8
                    let g0 = gx >> 8
                    let b0 = bx >> 8
                    let r1 = min(r0 + 1, nm1)
                    let g1 = min(g0 + 1, nm1)
                    let b1 = min(b0 + 1, nm1)
                    let fr = rx & 255
                    let fg = gx & 255
                    let fb = bx & 255
                    let ifr = 256 - fr
                    let ifg = 256 - fg
                    let ifb = 256 - fb
                    let c00 = lerp3(sample(r0, g0, b0), sample(r0, g0, b1), fb, ifb)
                    let c01 = lerp3(sample(r0, g1, b0), sample(r0, g1, b1), fb, ifb)
                    let c10 = lerp3(sample(r1, g0, b0), sample(r1, g0, b1), fb, ifb)
                    let c11 = lerp3(sample(r1, g1, b0), sample(r1, g1, b1), fb, ifb)
                    let c0 = lerp3(c00, c01, fg, ifg)
                    let c1 = lerp3(c10, c11, fg, ifg)
                    let out = lerp3(c0, c1, fr, ifr)
                    row[p] = UInt8(min(255, max(0, out.2)))
                    row[p &+ 1] = UInt8(min(255, max(0, out.1)))
                    row[p &+ 2] = UInt8(min(255, max(0, out.0)))
                }
            }
        }
    }

    static func applyTransfer(
        bgra: UnsafeMutableRawPointer,
        width: Int,
        height: Int,
        bytesPerRow: Int,
        src: LabStats,
        dst: LabStats
    ) {
        applyLut(
            bgra: bgra,
            width: width,
            height: height,
            bytesPerRow: bytesPerRow,
            lut: buildLut(src: src, dst: dst)
        )
    }

    static func apply(L: Double, a: Double, b: Double, src: LabStats, dst: LabStats) -> (Double, Double, Double) {
        (
            (L - src.mean.0) / src.std.0 * dst.std.0 + dst.mean.0,
            (a - src.mean.1) / src.std.1 * dst.std.1 + dst.mean.1,
            (b - src.mean.2) / src.std.2 * dst.std.2 + dst.mean.2
        )
    }

    /// CIColorCube data: red fastest, then green, then blue. RGBA float32 0…1.
    static func colorCubeData(src: LabStats, dst: LabStats) -> Data {
        let n = cubeDimension
        var floats = [Float](repeating: 0, count: n * n * n * 4)
        var i = 0
        let denom = Double(n - 1)
        for bi in 0..<n {
            for gi in 0..<n {
                for ri in 0..<n {
                    let r = Double(ri) / denom * 255.0
                    let g = Double(gi) / denom * 255.0
                    let b = Double(bi) / denom * 255.0
                    let lab = rgbToLab(r, g, b)
                    let t = apply(L: lab.0, a: lab.1, b: lab.2, src: src, dst: dst)
                    let rgb = labToRgb(
                        min(255, max(0, t.0)),
                        min(255, max(0, t.1)),
                        min(255, max(0, t.2))
                    )
                    floats[i] = Float(rgb.0 / 255.0)
                    floats[i + 1] = Float(rgb.1 / 255.0)
                    floats[i + 2] = Float(rgb.2 / 255.0)
                    floats[i + 3] = 1
                    i += 4
                }
            }
        }
        return floats.withUnsafeBufferPointer { Data(buffer: $0) }
    }

    static func colorCubeFilter(src: LabStats, dst: LabStats) -> CIFilter? {
        guard let filter = CIFilter(name: "CIColorCube") else { return nil }
        filter.setValue(cubeDimension, forKey: "inputCubeDimension")
        filter.setValue(colorCubeData(src: src, dst: dst), forKey: "inputCubeData")
        return filter
    }

    // MARK: - OpenCV-compatible sRGB Lab (8-bit L,a,b)

    static func rgbToLab(_ r: Double, _ g: Double, _ b: Double) -> (Double, Double, Double) {
        func invGamma(_ u: Double) -> Double {
            let x = u / 255.0
            return x <= 0.04045 ? x / 12.92 : pow((x + 0.055) / 1.055, 2.4)
        }
        let R = invGamma(r), G = invGamma(g), B = invGamma(b)
        var X = R * 0.412453 + G * 0.357580 + B * 0.180423
        var Y = R * 0.212671 + G * 0.715160 + B * 0.072169
        var Z = R * 0.019334 + G * 0.119193 + B * 0.950227
        X /= 0.950456
        Z /= 1.088754
        func f(_ t: Double) -> Double {
            t > 0.008856 ? cbrt(t) : (7.787 * t + 16.0 / 116.0)
        }
        let fx = f(X), fy = f(Y), fz = f(Z)
        return (
            (116 * fy - 16) * (255.0 / 100.0),
            500 * (fx - fy) + 128,
            200 * (fy - fz) + 128
        )
    }

    static func labToRgb(_ L: Double, _ a: Double, _ bLab: Double) -> (Double, Double, Double) {
        let fy = (L * (100.0 / 255.0) + 16) / 116.0
        let fx = (a - 128.0) / 500.0 + fy
        let fz = fy - (bLab - 128.0) / 200.0
        func finv(_ t: Double) -> Double {
            let t3 = t * t * t
            return t3 > 0.008856 ? t3 : (t - 16.0 / 116.0) / 7.787
        }
        let X = finv(fx) * 0.950456
        let Y = finv(fy)
        let Z = finv(fz) * 1.088754
        func gamma(_ u: Double) -> Double {
            let x = max(0, u)
            let srgb = x <= 0.0031308 ? 12.92 * x : 1.055 * pow(x, 1.0 / 2.4) - 0.055
            return min(255, max(0, srgb * 255.0))
        }
        let R = 3.240479 * X - 1.537150 * Y - 0.498535 * Z
        let G = -0.969256 * X + 1.875992 * Y + 0.041556 * Z
        let B = 0.055648 * X - 0.204043 * Y + 1.057311 * Z
        return (gamma(R), gamma(G), gamma(B))
    }

    private struct RGBBytes {
        let pixels: [UInt8]
    }

    private static func rgbBytes(_ image: UIImage) -> RGBBytes? {
        let w = max(1, Int((image.size.width * image.scale).rounded()))
        let h = max(1, Int((image.size.height * image.scale).rounded()))
        var pixels = [UInt8](repeating: 0, count: w * h * 4)
        let info = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        let ok = pixels.withUnsafeMutableBytes { raw -> Bool in
            guard let ctx = CGContext(
                data: raw.baseAddress,
                width: w,
                height: h,
                bitsPerComponent: 8,
                bytesPerRow: w * 4,
                space: CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: info
            ) else { return false }
            if let cg = image.cgImage, image.imageOrientation == .up {
                ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
            } else {
                ctx.translateBy(x: 0, y: CGFloat(h))
                ctx.scaleBy(x: 1, y: -1)
                image.draw(in: CGRect(x: 0, y: 0, width: w, height: h))
            }
            return true
        }
        guard ok else { return nil }
        return RGBBytes(pixels: pixels)
    }
}
