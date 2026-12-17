//
//  FeedHashtagNavigation.swift
//  DiveHub
//

import SwiftUI

struct FeedHashtagNavigationModifier: ViewModifier {
    @Binding var activeHashtag: String?

    func body(content: Content) -> some View {
        content
            .environment(\.openURL, OpenURLAction { url in
                guard url.scheme == "divehub", url.host == "hashtag" else {
                    return .systemAction(url)
                }
                let path = url.path.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
                let tag = path.isEmpty ? (url.query ?? "") : path
                guard !tag.isEmpty else { return .discarded }
                activeHashtag = FeedHashtagParser.normalize(tag)
                return .handled
            })
            .navigationDestination(isPresented: Binding(
                get: { activeHashtag != nil },
                set: { if !$0 { activeHashtag = nil } }
            )) {
                if let tag = activeHashtag {
                    HashtagFeedView(hashtag: tag)
                }
            }
    }
}

extension View {
    func feedHashtagNavigation(activeHashtag: Binding<String?>) -> some View {
        modifier(FeedHashtagNavigationModifier(activeHashtag: activeHashtag))
    }
}
