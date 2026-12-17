//
//  FullscreenImageViewer.swift
//  DiveHub
//

import SwiftUI
import UIKit

/// Payload for fullscreen photo presentation — remote URLs and/or a local UIImage.
struct FullscreenImagePresentation: Identifiable, Equatable {
    let id: UUID
    let urls: [String]
    let startIndex: Int
    let localImage: UIImage?

    init(urls: [String], startIndex: Int = 0, localImage: UIImage? = nil) {
        self.id = UUID()
        self.urls = urls
        self.startIndex = max(0, min(startIndex, max(urls.count - 1, 0)))
        self.localImage = localImage
    }

    static func remote(_ urls: [String], startAt index: Int = 0) -> FullscreenImagePresentation {
        FullscreenImagePresentation(urls: urls, startIndex: index)
    }

    static func local(_ image: UIImage) -> FullscreenImagePresentation {
        FullscreenImagePresentation(urls: [], localImage: image)
    }

    static func == (lhs: FullscreenImagePresentation, rhs: FullscreenImagePresentation) -> Bool {
        lhs.id == rhs.id
    }
}

extension View {
    /// Prefer over `Button` inside `TabView` — paging scroll views eat button hits.
    func onTapOpenFullscreen(perform action: @escaping () -> Void) -> some View {
        contentShape(Rectangle())
            .simultaneousGesture(
                TapGesture().onEnded { action() }
            )
    }

    /// In-place overlay — works inside SwiftUI sheets (unlike nested fullScreenCover / UIKit present).
    func fullscreenImageCover(_ presentation: Binding<FullscreenImagePresentation?>) -> some View {
        ZStack {
            self
            if let item = presentation.wrappedValue {
                FullscreenImageViewer(presentation: item) {
                    presentation.wrappedValue = nil
                }
                .ignoresSafeArea()
                .transition(.opacity)
                .zIndex(10_000)
            }
        }
    }
}

struct FullscreenImageViewer: View {
    let urls: [String]
    var startIndex: Int = 0
    var localImage: UIImage? = nil
    var onClose: (() -> Void)? = nil

    @Environment(\.dismiss) private var dismiss
    @State private var pageIndex: Int = 0

    init(
        presentation: FullscreenImagePresentation,
        onClose: (() -> Void)? = nil
    ) {
        self.urls = presentation.urls
        self.startIndex = presentation.startIndex
        self.localImage = presentation.localImage
        self.onClose = onClose
        _pageIndex = State(initialValue: presentation.startIndex)
    }

    init(
        urls: [String],
        startIndex: Int = 0,
        localImage: UIImage? = nil,
        onClose: (() -> Void)? = nil
    ) {
        self.urls = urls
        self.startIndex = startIndex
        self.localImage = localImage
        self.onClose = onClose
        _pageIndex = State(initialValue: startIndex)
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            if let localImage, urls.isEmpty {
                ZoomableScrollImage(image: localImage)
                    .ignoresSafeArea()
            } else if urls.count <= 1, let only = urls.first {
                FullscreenRemotePage(urlString: only)
                    .ignoresSafeArea()
            } else {
                TabView(selection: $pageIndex) {
                    ForEach(Array(urls.enumerated()), id: \.offset) { index, url in
                        FullscreenRemotePage(urlString: url)
                            .tag(index)
                            .ignoresSafeArea()
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: urls.count > 1 ? .automatic : .never))
                .ignoresSafeArea()
            }

            VStack {
                HStack {
                    Spacer()
                    Button(action: close) {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 28))
                            .symbolRenderingMode(.hierarchical)
                            .foregroundStyle(.white.opacity(0.9))
                            .padding(16)
                    }
                    .accessibilityLabel("close".localized)
                }
                Spacer()
            }
        }
        .statusBarHidden(true)
    }

    private func close() {
        if let onClose {
            onClose()
        } else {
            dismiss()
        }
    }
}

// MARK: - Remote page

private struct FullscreenRemotePage: View {
    let urlString: String
    @State private var image: UIImage?
    @State private var failed = false

    var body: some View {
        Group {
            if let image {
                ZoomableScrollImage(image: image)
            } else if failed {
                Image(systemName: "photo")
                    .font(.largeTitle)
                    .foregroundStyle(.white.opacity(0.5))
            } else {
                ProgressView()
                    .tint(.white)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .task(id: urlString) {
            await load()
        }
    }

    @MainActor
    private func load() async {
        image = nil
        failed = false
        if let cached = RemoteImageView.cachedImage(for: urlString) {
            image = cached
            return
        }
        guard let resolved = NetworkService.shared.fullImageURL(from: urlString),
              let url = URL(string: resolved) else {
            failed = true
            return
        }
        do {
            let (data, response) = try await PrivateMediaResign.loadData(from: url)
            if let http = response as? HTTPURLResponse,
               !(200...299).contains(http.statusCode) {
                failed = true
                return
            }
            guard let loaded = UIImage(data: data) else {
                failed = true
                return
            }
            RemoteImageView.storeCachedImage(loaded, for: urlString)
            image = loaded
        } catch {
            failed = true
        }
    }
}

// MARK: - Pinch-zoom UIKit scroll view

struct ZoomableScrollImage: UIViewRepresentable {
    let image: UIImage

    func makeUIView(context: Context) -> UIScrollView {
        let scrollView = UIScrollView()
        scrollView.delegate = context.coordinator
        scrollView.minimumZoomScale = 1
        scrollView.maximumZoomScale = 4
        scrollView.backgroundColor = .clear
        scrollView.showsHorizontalScrollIndicator = false
        scrollView.showsVerticalScrollIndicator = false
        scrollView.bouncesZoom = true

        let imageView = UIImageView(image: image)
        imageView.contentMode = .scaleAspectFit
        imageView.isUserInteractionEnabled = true
        imageView.translatesAutoresizingMaskIntoConstraints = false
        scrollView.addSubview(imageView)
        NSLayoutConstraint.activate([
            imageView.leadingAnchor.constraint(equalTo: scrollView.contentLayoutGuide.leadingAnchor),
            imageView.trailingAnchor.constraint(equalTo: scrollView.contentLayoutGuide.trailingAnchor),
            imageView.topAnchor.constraint(equalTo: scrollView.contentLayoutGuide.topAnchor),
            imageView.bottomAnchor.constraint(equalTo: scrollView.contentLayoutGuide.bottomAnchor),
            imageView.widthAnchor.constraint(equalTo: scrollView.frameLayoutGuide.widthAnchor),
            imageView.heightAnchor.constraint(equalTo: scrollView.frameLayoutGuide.heightAnchor),
        ])
        context.coordinator.imageView = imageView

        let doubleTap = UITapGestureRecognizer(
            target: context.coordinator,
            action: #selector(Coordinator.handleDoubleTap(_:))
        )
        doubleTap.numberOfTapsRequired = 2
        scrollView.addGestureRecognizer(doubleTap)

        return scrollView
    }

    func updateUIView(_ scrollView: UIScrollView, context: Context) {
        context.coordinator.imageView?.image = image
        context.coordinator.scrollView = scrollView
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    final class Coordinator: NSObject, UIScrollViewDelegate {
        var imageView: UIImageView?
        weak var scrollView: UIScrollView?

        func viewForZooming(in scrollView: UIScrollView) -> UIView? {
            imageView
        }

        @objc func handleDoubleTap(_ gesture: UITapGestureRecognizer) {
            guard let scrollView else { return }
            if scrollView.zoomScale > scrollView.minimumZoomScale + 0.01 {
                scrollView.setZoomScale(scrollView.minimumZoomScale, animated: true)
            } else {
                let target = min(scrollView.maximumZoomScale, 2.5)
                let point = gesture.location(in: imageView)
                let size = scrollView.bounds.size
                let width = size.width / target
                let height = size.height / target
                let rect = CGRect(
                    x: point.x - width / 2,
                    y: point.y - height / 2,
                    width: width,
                    height: height
                )
                scrollView.zoom(to: rect, animated: true)
            }
        }
    }
}
