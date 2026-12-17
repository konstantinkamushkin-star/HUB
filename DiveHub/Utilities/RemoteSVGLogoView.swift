//
//  RemoteSVGLogoView.swift
//  DiveHub
//

import SwiftUI
import WebKit

/// Renders a remote SVG logo inside a transparent WKWebView (UIImage cannot decode SVG).
struct RemoteSVGLogoView: UIViewRepresentable {
    let urlString: String
    var onFailed: (() -> Void)?

    func makeCoordinator() -> Coordinator {
        Coordinator(onFailed: onFailed)
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.suppressesIncrementalRendering = true
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.isOpaque = false
        webView.backgroundColor = .clear
        webView.scrollView.isScrollEnabled = false
        webView.scrollView.backgroundColor = .clear
        webView.navigationDelegate = context.coordinator
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        context.coordinator.onFailed = onFailed
        guard context.coordinator.loadedURL != urlString else { return }
        context.coordinator.loadedURL = urlString

        guard let url = URL(string: NetworkService.shared.fullImageURL(from: urlString) ?? urlString) else {
            onFailed?()
            return
        }

        let controller = webView.configuration.userContentController
        controller.removeScriptMessageHandler(forName: "logoFail")
        controller.add(context.coordinator.scriptHandler, name: "logoFail")

        let escaped = url.absoluteString
            .replacingOccurrences(of: "&", with: "&amp;")
            .replacingOccurrences(of: "\"", with: "&quot;")
        let html = """
        <!doctype html>
        <html>
        <head>
        <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
        <style>
          html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: transparent; }
          body { display: flex; align-items: center; justify-content: center; overflow: hidden; }
          img { max-width: 100%; max-height: 100%; object-fit: contain; }
        </style>
        </head>
        <body><img src="\(escaped)" alt="" onerror="window.webkit.messageHandlers.logoFail.postMessage(1)" /></body>
        </html>
        """
        webView.loadHTMLString(html, baseURL: url.deletingLastPathComponent())
    }

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.configuration.userContentController.removeScriptMessageHandler(forName: "logoFail")
    }

    final class Coordinator: NSObject, WKNavigationDelegate {
        var onFailed: (() -> Void)?
        var loadedURL: String?
        let scriptHandler: ScriptHandler

        init(onFailed: (() -> Void)?) {
            self.onFailed = onFailed
            self.scriptHandler = ScriptHandler()
            super.init()
            scriptHandler.owner = self
        }

        func notifyFailed() {
            DispatchQueue.main.async { [weak self] in
                self?.onFailed?()
            }
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            notifyFailed()
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            notifyFailed()
        }
    }

    final class ScriptHandler: NSObject, WKScriptMessageHandler {
        weak var owner: Coordinator?

        func userContentController(
            _ userContentController: WKUserContentController,
            didReceive message: WKScriptMessage
        ) {
            if message.name == "logoFail" {
                owner?.notifyFailed()
            }
        }
    }
}
