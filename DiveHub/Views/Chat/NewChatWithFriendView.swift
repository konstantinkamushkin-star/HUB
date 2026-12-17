//
//  NewChatWithFriendView.swift
//  DiveHub
//

import SwiftUI

struct NewChatWithFriendView: View {
    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var friends: [User] = []
    @State private var isLoading = true
    @State private var errorMessage: String?
    @State private var path = NavigationPath()
    
    var body: some View {
        NavigationStack(path: $path) {
            Group {
                if isLoading {
                    ProgressView()
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if let err = errorMessage {
                    Text(err)
                        .foregroundColor(.red)
                        .padding()
                } else if friends.isEmpty {
                    DiveHubContentUnavailable(
                        title: localizationService.localizedString("noFriends", table: "social"),
                        systemImage: "person.2.slash",
                        description: Text("ui_chat_add_friends_in_the_social_tab_to_start_a_chat".localized)
                    )
                } else {
                    List(friends) { friend in
                        Button {
                            Task {
                                await openChat(with: friend)
                            }
                        } label: {
                            HStack {
                                DiveHubUserAvatarView(avatarURL: friend.avatarURL, size: 44)
                                VStack(alignment: .leading) {
                                    Text(friend.displayName)
                                        .font(.headline)
                                        .foregroundColor(.primary)
                                    Text(friend.role.displayName)
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }
                                Spacer()
                            }
                        }
                    }
                }
            }
            .navigationTitle("ui_chat_new_message".localized)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("ui_close".localized) { dismiss() }
                }
            }
            .navigationDestination(for: ChatConversation.self) { conversation in
                ChatDetailView(conversation: conversation)
            }
            .task {
                await loadFriends()
            }
        }
    }
    
    private func loadFriends() async {
        isLoading = true
        errorMessage = nil
        do {
            friends = try await NetworkService.shared.getFriends()
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
        isLoading = false
    }
    
    private func openChat(with friend: User) async {
        do {
            let conversation = try await NetworkService.shared.openChatConversation(
                peerType: "user",
                peerId: friend.id
            )
            path.append(conversation)
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
    }
}

#Preview {
    NewChatWithFriendView()
}
