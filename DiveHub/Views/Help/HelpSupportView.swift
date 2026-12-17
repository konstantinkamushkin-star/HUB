//
//  HelpSupportView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import WebKit

struct HelpSupportView: View {
    @State private var searchText = ""
    @StateObject private var localizationService = LocalizationService.shared
    
    private var faq: [(question: String, answer: String)] {
        [
            ("howToBookDive", "howToBookDiveAnswer"),
            ("howToLogDive", "howToLogDiveAnswer"),
            ("whatIncludedInPro", "whatIncludedInProAnswer"),
            ("howToAddFriends", "howToAddFriendsAnswer"),
        ].map { questionKey, answerKey in
            (
                localizationService.localizedString(questionKey, table: "help"),
                localizationService.localizedString(answerKey, table: "help")
            )
        }
    }

    private var filteredFaq: [(question: String, answer: String)] {
        let query = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else { return faq }
        return faq.filter {
            $0.question.localizedCaseInsensitiveContains(query)
                || $0.answer.localizedCaseInsensitiveContains(query)
        }
    }

    var body: some View {
        List {
                Section(localizationService.localizedString("frequentlyAskedQuestions", table: "help")) {
                    if filteredFaq.isEmpty {
                        Text(localizationService.localizedString("noResults"))
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(Array(filteredFaq.enumerated()), id: \.offset) { _, item in
                            FAQRow(question: item.question, answer: item.answer)
                        }
                    }
                }
                
                Section(localizationService.localizedString("contactSupport", table: "help")) {
                    if let mailURL = URL(string: "mailto:support@dive-hub.ru") {
                        Link(destination: mailURL) {
                            HStack {
                                Image(systemName: "envelope.fill")
                                Text(localizationService.localizedString("emailSupport", table: "help"))
                            }
                        }
                    }
                    
                    NavigationLink(destination: NewSupportTopicView()) {
                        HStack {
                            Image(systemName: "message.fill")
                            Text(localizationService.localizedString("liveChat", table: "help"))
                        }
                    }
                    
                    NavigationLink(destination: SupportTicketFormView(kind: .feedback)) {
                        HStack {
                            Image(systemName: "text.bubble.fill")
                            Text(localizationService.localizedString("supportFormFeedbackTitle", table: "help"))
                        }
                    }
                    
                    NavigationLink(destination: SupportTicketFormView(kind: .bug)) {
                        HStack {
                            Image(systemName: "exclamationmark.triangle.fill")
                            Text(localizationService.localizedString("supportFormBugTitle", table: "help"))
                        }
                    }
                }
                
                Section(localizationService.localizedString("resources", table: "help")) {
                    if let termsURL = URL(string: "https://dive-hub.ru/agreement") {
                        Link(destination: termsURL) {
                            Text(localizationService.localizedString("termsOfService", table: "help"))
                        }
                    }
                    
                    if let privacyURL = URL(string: "https://dive-hub.ru/privacy") {
                        Link(destination: privacyURL) {
                            Text(localizationService.localizedString("privacyPolicy", table: "help"))
                        }
                    }
                    
                    if let faqURL = URL(string: "https://dive-hub.ru/faq") {
                        Link(destination: faqURL) {
                            Text(localizationService.localizedString("websiteFAQ", table: "help"))
                        }
                    }
                }
        }
        .navigationTitle(localizationService.localizedString("helpSupport", table: "common"))
        .searchable(text: $searchText, prompt: localizationService.localizedString("searchHelpTopics", table: "help"))
    }
}

struct FAQRow: View {
    let question: String
    let answer: String
    @State private var isExpanded = false
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Button(action: {
                withAnimation {
                    isExpanded.toggle()
                }
            }) {
                HStack {
                    Text(question)
                        .font(.headline)
                        .foregroundColor(.primary)
                    Spacer()
                    Image(systemName: isExpanded ? "chevron.up" : "chevron.down")
                        .foregroundColor(.secondary)
                }
            }
            
            if isExpanded {
                Text(answer)
                    .font(.body)
                    .foregroundColor(.secondary)
                    .padding(.top, 4)
            }
        }
        .padding(.vertical, 4)
    }
}

struct TermsOfServiceView: View {
    @StateObject private var localizationService = LocalizationService.shared

    var body: some View {
        LegalRemoteDocumentView(
            title: localizationService.localizedString("termsOfService", table: "help"),
            url: URL(string: "https://dive-hub.ru/agreement")
        )
    }
}

struct PrivacyPolicyView: View {
    @StateObject private var localizationService = LocalizationService.shared

    var body: some View {
        LegalRemoteDocumentView(
            title: localizationService.localizedString("privacyPolicy", table: "help"),
            url: URL(string: "https://dive-hub.ru/privacy")
        )
    }
}

/// Loads canonical legal HTML from dive-hub.ru (same source as admin-web /privacy|/agreement).
private struct LegalRemoteDocumentView: View {
    let title: String
    let url: URL?

    var body: some View {
        Group {
            if let url {
                LegalWebView(url: url)
            } else {
                Text("unavailable".localized)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct LegalWebView: UIViewRepresentable {
    let url: URL

    func makeCoordinator() -> Coordinator {
        Coordinator(allowedHost: url.host?.lowercased() ?? "dive-hub.ru")
    }

    func makeUIView(context: Context) -> WKWebView {
        let webView = WKWebView(frame: .zero)
        webView.navigationDelegate = context.coordinator
        webView.load(URLRequest(url: url))
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate {
        let allowedHost: String

        init(allowedHost: String) {
            self.allowedHost = allowedHost
        }

        func webView(
            _ webView: WKWebView,
            decidePolicyFor navigationAction: WKNavigationAction,
            decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
        ) {
            guard let navURL = navigationAction.request.url else {
                decisionHandler(.cancel)
                return
            }
            if navURL.scheme == "about" {
                decisionHandler(.allow)
                return
            }
            let host = navURL.host?.lowercased() ?? ""
            if host == allowedHost || host.hasSuffix(".\(allowedHost)") {
                decisionHandler(.allow)
            } else {
                decisionHandler(.cancel)
            }
        }
    }
}

#Preview {
    NavigationStack {
        HelpSupportView()
    }
}
