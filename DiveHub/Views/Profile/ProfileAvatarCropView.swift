//
//  ProfileAvatarCropView.swift
//  DiveHub
//

import SwiftUI
import UIKit

// MARK: - Math shared by preview and export

enum ProfileAvatarCropMath {
    static func baseFillScale(iw: CGFloat, ih: CGFloat, side: CGFloat) -> CGFloat {
        let w = max(iw, 1)
        let h = max(ih, 1)
        return max(side / w, side / h)
    }

    static func imageLayoutSize(iw: CGFloat, ih: CGFloat, side: CGFloat, userScale: CGFloat) -> CGSize {
        let k0 = baseFillScale(iw: iw, ih: ih, side: side)
        return CGSize(width: iw * k0 * userScale, height: ih * k0 * userScale)
    }

    static func clampedOffset(
        _ offset: CGSize,
        image: UIImage,
        side: CGFloat,
        userScale: CGFloat
    ) -> CGSize {
        let iw = image.size.width
        let ih = image.size.height
        let k0 = baseFillScale(iw: iw, ih: ih, side: side)
        let w = iw * k0 * userScale
        let h = ih * k0 * userScale
        let maxX = max(0, (w - side) / 2)
        let maxY = max(0, (h - side) / 2)
        return CGSize(
            width: min(max(offset.width, -maxX), maxX),
            height: min(max(offset.height, -maxY), maxY)
        )
    }

    /// Pixels inside a square; circle mask applied on display only (same as typical avatars).
    static func renderSquareImage(
        image: UIImage,
        previewSide: CGFloat,
        userScale: CGFloat,
        offset: CGSize,
        outputSide: CGFloat = 1024
    ) -> UIImage? {
        let L = max(outputSide, 1)
        let iw = image.size.width
        let ih = image.size.height
        let k0 = baseFillScale(iw: iw, ih: ih, side: L)
        let s = userScale
        let w = iw * k0 * s
        let h = ih * k0 * s
        let m = L / max(previewSide, 1)
        let ox = offset.width * m
        let oy = offset.height * m
        let r = UIGraphicsImageRenderer(size: CGSize(width: L, height: L))
        return r.image { _ in
            let rect = CGRect(
                x: L / 2 + ox - w / 2,
                y: L / 2 + oy - h / 2,
                width: w,
                height: h
            )
            image.draw(in: rect)
        }
    }
}

// MARK: - Interactive

struct ProfileAvatarCropInteractive: View {
    let image: UIImage
    @Binding var userScale: CGFloat
    @Binding var offset: CGSize
    var side: CGFloat
    @State private var magAnchor: CGFloat?
    @State private var dragStart: CGSize?

    var body: some View {
        let layout = ProfileAvatarCropMath.imageLayoutSize(
            iw: image.size.width,
            ih: image.size.height,
            side: side,
            userScale: userScale
        )
        ZStack {
            Image(uiImage: image)
                .resizable()
                .scaledToFill()
                .frame(width: layout.width, height: layout.height)
                .offset(offset)
        }
        .frame(width: side, height: side)
        .clipped()
        .clipShape(Circle())
        .overlay(
            Circle()
                .stroke(Color.divePrimary, lineWidth: 2)
        )
        .contentShape(Circle())
        .highPriorityGesture(
            SimultaneousGesture(
                MagnificationGesture()
                    .onChanged { v in
                        if magAnchor == nil { magAnchor = userScale }
                        let next = (magAnchor! * v).clamped(to: 1...4)
                        userScale = next
                        offset = ProfileAvatarCropMath.clampedOffset(offset, image: image, side: side, userScale: userScale)
                    }
                    .onEnded { _ in
                        magAnchor = nil
                    },
                DragGesture()
                    .onChanged { g in
                        if dragStart == nil { dragStart = offset }
                        let raw = CGSize(
                            width: dragStart!.width + g.translation.width,
                            height: dragStart!.height + g.translation.height
                        )
                        offset = ProfileAvatarCropMath.clampedOffset(
                            raw,
                            image: image,
                            side: side,
                            userScale: userScale
                        )
                    }
                    .onEnded { _ in
                        dragStart = nil
                    }
            )
        )
    }
}

// MARK: - Full-screen (edit profile & onboarding)

/// Square crop in a **dedicated** screen. Output is 1020–1024 px; upload uses JPEG as-is.
struct ProfileAvatarCropPage: View {
    let sourceImage: UIImage
    var onCancel: () -> Void
    var onApply: (UIImage) -> Void

    @State private var userScale: CGFloat = 1.0
    @State private var offset: CGSize = .zero
    private let previewSide: CGFloat = 300

    private var loc: LocalizationService { LocalizationService.shared }

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                Spacer(minLength: 12)
                ProfileAvatarCropInteractive(
                    image: sourceImage,
                    userScale: $userScale,
                    offset: $offset,
                    side: previewSide
                )
                Text(loc.localizedString("editProfileAvatarPinchDragHint", table: "common"))
                    .font(.caption)
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 20)
                Spacer(minLength: 12)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .navigationTitle(loc.localizedString("profileAvatarCropTitle", table: "common"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(loc.localizedString("cancel", table: "common")) { onCancel() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(loc.localizedString("done", table: "common")) {
                        let out = ProfileAvatarCropMath.renderSquareImage(
                            image: sourceImage,
                            previewSide: previewSide,
                            userScale: userScale,
                            offset: offset,
                            outputSide: 1024
                        ) ?? sourceImage
                        onApply(out)
                    }
                }
            }
        }
    }
}

private extension CGFloat {
    func clamped(to range: ClosedRange<CGFloat>) -> CGFloat {
        Swift.min(Swift.max(self, range.lowerBound), range.upperBound)
    }
}
