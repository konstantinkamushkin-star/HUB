//
//  AdminWebPanelView.swift
//  DiveHub
//
//  Встраивает веб-админку (admin-web): те же экраны и API, что в браузере.
//

import SwiftUI
import WebKit

struct AdminWebPanelView: View {
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var authService = AuthenticationService.shared
    @State private var reloadTick = 0
    @State private var lastLoadError: String?

    var body: some View {
        Group {
            if !authService.isAuthenticated || KeychainService.shared.getAccessToken() == nil {
                DiveHubContentUnavailableWithActions(
                    title: localizationService.localizedString("webPanelNoSession", table: "admin"),
                    systemImage: "lock.shield",
                    description: Text(localizationService.localizedString("webPanelNoSessionHint", table: "admin"))
                ) {
                    Button(localizationService.localizedString("signIn", table: "auth")) {
                        authService.signOut()
                    }
                    .buttonStyle(.borderedProminent)
                }
            } else {
                NavigationStack {
                    VStack(spacing: 0) {
                        ZStack(alignment: .bottom) {
                            AdminWebPanelRepresentable(reloadTick: reloadTick, lastLoadError: $lastLoadError)
                                .id(reloadTick)

                            if let lastLoadError {
                                Text(lastLoadError)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                    .multilineTextAlignment(.center)
                                    .padding(.horizontal)
                                    .padding(.vertical, 8)
                                    .frame(maxWidth: .infinity)
                                    .background(.ultraThinMaterial)
                            }
                        }
                    }
                    .navigationTitle(localizationService.localizedString("webPanel", table: "admin"))
                    .diveHubNavigationChrome()
                    .toolbar {
                        ToolbarItem(placement: .navigationBarTrailing) {
                            Button {
                                lastLoadError = nil
                                reloadTick += 1
                            } label: {
                                Image(systemName: "arrow.clockwise")
                                    .font(.title3)
                            }
                            .accessibilityLabel(localizationService.localizedString("webPanelRefresh", table: "admin"))
                        }
                    }
                }
            }
        }
    }
}

struct AdminWebPanelRepresentable: UIViewRepresentable {
    /// Увеличивается при ⟳ — пробивает кэш WKWebView для новой сборки admin-web.
    var reloadTick: Int
    @Binding var lastLoadError: String?

    func makeCoordinator() -> Coordinator {
        Coordinator()
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        let prefs = WKWebpagePreferences()
        prefs.allowsContentJavaScript = true
        config.defaultWebpagePreferences = prefs
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.allowsBackForwardNavigationGestures = true
        webView.isOpaque = true
        // Совпадает с admin-web `bg-zinc-950` — иначе при загрузке чанков виден белый фон WKWebView.
        webView.backgroundColor = UIColor(red: 9 / 255, green: 9 / 255, blue: 11 / 255, alpha: 1)
        #if DEBUG
        if #available(iOS 16.4, *) {
            webView.isInspectable = true
        }
        #endif
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        context.coordinator.errorBinding = $lastLoadError
        if context.coordinator.appliedReloadTick != reloadTick {
            context.coordinator.appliedReloadTick = reloadTick
            context.coordinator.beginLoadCycle(webView: webView, cacheBust: reloadTick)
        }
    }

    final class Coordinator: NSObject, WKNavigationDelegate {
        var appliedReloadTick = -1
        var errorBinding: Binding<String?>?

        /// Сначала локальная страница с `baseURL` = origin админки: в этом origin пишем `localStorage`, затем `location.replace` на дашборд.
        /// Так обходим ограничение WKWebView: `localStorage` с `about:blank` и инъекции «после» первого ответа Next часто не совпадают с веб-логином.
        func beginLoadCycle(webView: WKWebView, cacheBust: Int) {
            errorBinding?.wrappedValue = nil

            let baseString = NetworkService.shared.adminWebBaseURL
            guard let baseOrigin = URL(string: baseString),
                  let dashboardURL = NetworkService.shared.adminPanelDashboardURL(cacheBust: cacheBust),
                  let payloadB64 = Self.sessionBridgePayloadBase64(dashboardURL: dashboardURL) else {
                errorBinding?.wrappedValue = LocalizationService.shared.localizedString("webPanelLoadError", table: "admin")
                print("⚠️ [AdminWebPanel] missing admin URL or session payload (base=\(baseString))")
                return
            }

            let html = """
            <!DOCTYPE html><html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/></head><body style="margin:0;font-family:-apple-system,sans-serif;background:#09090b;color:#a1a1aa;padding:20px;">Загрузка админ-панели…</body>
            <script>
            (function(){
              try {
                var p = JSON.parse(atob('\(payloadB64)'));
                localStorage.removeItem('divehub_admin_token');
                localStorage.removeItem('divehub_admin_refresh');
                localStorage.setItem('divehub_admin_user', JSON.stringify(p.user));
                fetch('/api/auth/session', {
                  method: 'POST',
                  credentials: 'same-origin',
                  headers: {
                    'Content-Type': 'application/json',
                    'x-divehub-session': '1'
                  },
                  body: JSON.stringify({
                    accessToken: p.accessToken,
                    refreshToken: p.refreshToken || null
                  })
                }).then(function(r) {
                  if (!r.ok) throw new Error('session HTTP ' + r.status);
                  window.location.replace(p.redirect);
                }).catch(function(e) {
                  document.body.innerHTML = '<pre style="color:#f87171;white-space:pre-wrap">' + String(e) + '</pre>';
                });
              } catch (e) {
                document.body.innerHTML = '<pre style="color:#f87171;white-space:pre-wrap">' + String(e) + '</pre>';
              }
            })();
            </script></html>
            """

            webView.loadHTMLString(html, baseURL: baseOrigin)
        }

        func webView(
            _ webView: WKWebView,
            decidePolicyFor navigationAction: WKNavigationAction,
            decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
        ) {
            guard let url = navigationAction.request.url else {
                decisionHandler(.cancel)
                return
            }
            let allowedHost = URL(string: NetworkService.shared.adminWebBaseURL)?.host?.lowercased()
            let host = url.host?.lowercased()
            // Allow only about:blank bootstrap; block data:/blob: and other about: URLs.
            if url.absoluteString == "about:blank" || url.absoluteString.hasPrefix("about:blank#") {
                decisionHandler(.allow)
                return
            }
            if url.scheme == "about" || url.scheme == "blob" || url.scheme == "data" {
                decisionHandler(.cancel)
                return
            }
            if let allowedHost, let host, host == allowedHost {
                decisionHandler(.allow)
                return
            }
            decisionHandler(.cancel)
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            DispatchQueue.main.async { self.errorBinding?.wrappedValue = nil }
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            let message = (error as NSError).localizedDescription
            print("⚠️ [AdminWebPanel] navigation failed: \(message)")
            DispatchQueue.main.async { self.errorBinding?.wrappedValue = message }
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            let message = (error as NSError).localizedDescription
            print("⚠️ [AdminWebPanel] provisional navigation failed: \(message)")
            DispatchQueue.main.async { self.errorBinding?.wrappedValue = message }
        }

        /// JSON → base64 для встраивания в `<script>` (те же ключи, что `admin-web/src/lib/auth.ts`).
        static func sessionBridgePayloadBase64(dashboardURL: URL) -> String? {
            guard let access = KeychainService.shared.getAccessToken() else { return nil }
            guard let user = AuthenticationService.shared.currentUser else { return nil }
            let refresh = KeychainService.shared.getRefreshToken()

            var userObject: [String: Any] = [
                "id": user.id,
                "email": user.email,
                "role": user.role.rawValue,
            ]
            if let first = user.firstName { userObject["firstName"] = first }
            if let last = user.lastName { userObject["lastName"] = last }

            var root: [String: Any] = [
                "accessToken": access,
                "user": userObject,
                "redirect": dashboardURL.absoluteString,
            ]
            if let refresh, !refresh.isEmpty {
                root["refreshToken"] = refresh
            }

            guard JSONSerialization.isValidJSONObject(root),
                  let data = try? JSONSerialization.data(withJSONObject: root, options: []) else {
                return nil
            }
            return data.base64EncodedString()
        }
    }
}
