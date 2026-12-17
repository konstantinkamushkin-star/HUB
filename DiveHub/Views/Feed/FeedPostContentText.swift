//
//  FeedPostContentText.swift
//  DiveHub
//

import SwiftUI

struct FeedPostContentText: View {
    let content: String

    var body: some View {
        Text(FeedHashtagParser.attributedString(for: content))
            .font(.body)
            .foregroundStyle(.primary)
            .tint(.divePrimary)
    }
}
