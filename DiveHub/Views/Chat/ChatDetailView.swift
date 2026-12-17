//
//  ChatDetailView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import Combine
import UIKit
import AVFoundation

struct ChatDetailView: View {
    let conversation: ChatConversation
    @StateObject private var viewModel = ChatDetailViewModel()
    @StateObject private var voiceRecorder = ChatVoiceRecorder()
    @State private var messageText = ""
    @State private var showImagePicker = false
    @FocusState private var isInputFocused: Bool
    
    var body: some View {
        VStack(spacing: 0) {
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(spacing: 12) {
                        if viewModel.hasMoreMessages {
                            HStack {
                                Spacer()
                                Button("ui_load_older_messages".localized) {
                                    Task {
                                        await viewModel.loadOlderMessages(conversationId: conversation.id)
                                    }
                                }
                                .font(.caption)
                                Spacer()
                            }
                            .padding(.vertical, 4)
                        }
                        if viewModel.isLoadingOlder {
                            ProgressView()
                                .padding(.vertical, 8)
                        }
                        ForEach(viewModel.messages) { message in
                            MessageBubble(
                                message: message,
                                isCurrentUser: isSameChatUser(message.senderId, AuthenticationService.shared.currentUser?.id)
                            )
                                .id(message.id)
                        }
                    }
                    .padding()
                }
                .onValueChange(of: viewModel.messages.last?.id) { _, newId in
                    if let newId {
                        withAnimation {
                            proxy.scrollTo(newId, anchor: .bottom)
                        }
                    }
                }
            }
            
            if conversation.allowsSending {
                HStack(spacing: 12) {
                    Button(action: {
                        showImagePicker = true
                    }) {
                        Image(systemName: "camera.fill")
                            .foregroundColor(.divePrimary)
                    }

                    TextField("ui_chat_type_a_message".localized, text: $messageText, axis: .vertical)
                        .textFieldStyle(RoundedBorderTextFieldStyle())
                        .focused($isInputFocused)
                        .lineLimit(1...5)
                        .onSubmit {
                            sendMessage()
                        }

                    if !messageText.isEmpty {
                        Button(action: sendMessage) {
                            Image(systemName: "paperplane.fill")
                                .foregroundColor(.white)
                                .padding(10)
                                .background(Color.divePrimary)
                                .clipShape(Circle())
                        }
                    } else {
                        Button(action: toggleVoiceRecording) {
                            Image(systemName: voiceRecorder.isRecording ? "stop.circle.fill" : "mic.fill")
                                .foregroundColor(voiceRecorder.isRecording ? .red : .divePrimary)
                                .font(voiceRecorder.isRecording ? .title2 : .body)
                        }
                        .disabled(viewModel.isSendingMedia)
                    }
                }
                .padding()
                .background(Color(.systemBackground))
            } else {
                Text("chatBuddyClosedReadonly".localized)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding()
                    .background(Color(.systemBackground))
            }
        }
        .navigationTitle(conversation.displayTitle)
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $showImagePicker) {
            ImagePicker(selectedImage: Binding(
                get: { nil },
                set: { image in
                    if let image {
                        let caption = messageText
                        messageText = ""
                        Task {
                            await viewModel.sendImage(
                                image: image,
                                conversationId: conversation.id,
                                caption: caption
                            )
                        }
                    }
                }
            ))
        }
        .alert("ui_chat_chat".localized, isPresented: Binding(
            get: { viewModel.error != nil },
            set: { if !$0 { viewModel.error = nil } }
        ), actions: {
            Button("ok".localized, role: .cancel) { viewModel.error = nil }
        }, message: {
            Text(viewModel.error.map { NetworkError.userFacingMessage($0) } ?? "")
        })
        .task(id: conversation.id) {
            await viewModel.loadMessages(conversationId: conversation.id)
            if Task.isCancelled { return }
            viewModel.startRealtime(conversationId: conversation.id)
        }
        .onDisappear {
            voiceRecorder.cancel()
            viewModel.stopRealtime()
        }
    }
    
    private func sendMessage() {
        guard conversation.allowsSending, !messageText.isEmpty else { return }
        let text = messageText
        Task {
            let sent = await viewModel.sendMessage(text: text, conversationId: conversation.id)
            if sent {
                messageText = ""
            }
        }
    }

    private func toggleVoiceRecording() {
        Task {
            if voiceRecorder.isRecording {
                guard let fileURL = voiceRecorder.stopAndReset() else { return }
                await viewModel.sendVoice(fileURL: fileURL, conversationId: conversation.id)
                try? FileManager.default.removeItem(at: fileURL)
            } else {
                do {
                    try await voiceRecorder.ensurePermission()
                    try voiceRecorder.start()
                } catch {
                    viewModel.error = error
                }
            }
        }
    }
}

private func isSameChatUser(_ a: String?, _ b: String?) -> Bool {
    guard let a, let b, !a.isEmpty, !b.isEmpty else { return false }
    return a.caseInsensitiveCompare(b) == .orderedSame
}

struct MessageBubble: View {
    let message: ChatMessage
    let isCurrentUser: Bool
    @State private var fullscreenPhotos: FullscreenImagePresentation?

    var body: some View {
        HStack {
            if isCurrentUser {
                Spacer()
            }
            
            VStack(alignment: isCurrentUser ? .trailing : .leading, spacing: 4) {
                if !isCurrentUser {
                    Text(message.senderName)
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                
                if message.messageType == .photo,
                   let attachments = message.attachments {
                    let photoURLs = attachments.map(\.url)
                    VStack(alignment: isCurrentUser ? .trailing : .leading, spacing: 6) {
                        ForEach(Array(attachments.enumerated()), id: \.offset) { index, att in
                            RemoteImageView(urlString: att.url, displayMode: .fit)
                                .frame(maxWidth: 220, maxHeight: 220)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .onTapOpenFullscreen {
                                    fullscreenPhotos = .remote(photoURLs, startAt: index)
                                }
                        }
                        let caption = message.content?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                        if !caption.isEmpty {
                            Text(caption)
                                .font(.body)
                                .foregroundColor(isCurrentUser ? .white : .primary)
                                .frame(maxWidth: 220, alignment: isCurrentUser ? .trailing : .leading)
                        }
                    }
                    .padding(8)
                    .background(isCurrentUser ? Color.divePrimary : Color(.systemGray5))
                    .cornerRadius(16)
                }

                if message.messageType == .voice {
                    VoiceMessageBubble(
                        urlString: message.attachments?.first?.url,
                        durationSeconds: message.attachments?.first?.duration,
                        isCurrentUser: isCurrentUser
                    )
                }
                
                if message.messageType == .text {
                    let trimmed = message.content?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                    let display = trimmed.isEmpty ? " " : trimmed
                    Text(display)
                        .font(.body)
                        .foregroundColor(isCurrentUser ? .white : .primary)
                        .padding(12)
                        .background(isCurrentUser ? Color.divePrimary : Color(.systemGray5))
                        .cornerRadius(16)
                }
                
                Text(message.createdAt.formatted(date: .none, time: .short))
                    .font(.caption2)
                    .foregroundColor(.secondary)
            }
            .frame(maxWidth: 300, alignment: isCurrentUser ? .trailing : .leading)
            
            if !isCurrentUser {
                Spacer()
            }
        }
        .fullscreenImageCover($fullscreenPhotos)
    }
}

private struct VoiceMessageBubble: View {
    let urlString: String?
    let durationSeconds: Int?
    let isCurrentUser: Bool

    @State private var player: AVPlayer?
    @State private var isPlaying = false
    @State private var endObserver: NSObjectProtocol?

    var body: some View {
        Button(action: togglePlayback) {
            HStack(spacing: 10) {
                Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                    .font(.body.weight(.semibold))
                VStack(alignment: .leading, spacing: 2) {
                    Text("🎤 \("ui_chat_voice_tap_to_play".localized)")
                        .font(.body)
                    if let durationSeconds, durationSeconds > 0 {
                        Text(formatDuration(durationSeconds))
                            .font(.caption2)
                            .opacity(0.85)
                    }
                }
            }
            .foregroundColor(isCurrentUser ? .white : .primary)
            .padding(12)
            .background(isCurrentUser ? Color.divePrimary : Color(.systemGray5))
            .cornerRadius(16)
        }
        .buttonStyle(.plain)
        .disabled(resolvedURL == nil)
        .onDisappear {
            stopPlayback()
        }
    }

    private var resolvedURL: URL? {
        guard let urlString, !urlString.isEmpty else { return nil }
        if urlString.hasPrefix("file://"), let u = URL(string: urlString) { return u }
        if urlString.hasPrefix("/"), FileManager.default.fileExists(atPath: urlString) {
            return URL(fileURLWithPath: urlString)
        }
        guard let full = NetworkService.shared.fullImageURL(from: urlString) else { return nil }
        return URL(string: full)
    }

    private func togglePlayback() {
        if isPlaying {
            stopPlayback()
            return
        }
        guard let url = resolvedURL else { return }
        do {
            try AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
            try AVAudioSession.sharedInstance().setActive(true)
        } catch {
            return
        }
        let item = AVPlayerItem(url: url)
        let p = AVPlayer(playerItem: item)
        player = p
        isPlaying = true
        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
        }
        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { _ in
            stopPlayback()
        }
        p.play()
    }

    private func stopPlayback() {
        player?.pause()
        player = nil
        isPlaying = false
        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
            self.endObserver = nil
        }
    }

    private func formatDuration(_ seconds: Int) -> String {
        let m = seconds / 60
        let s = seconds % 60
        return String(format: "%d:%02d", m, s)
    }
}

@MainActor
class ChatDetailViewModel: ObservableObject {
    @Published var messages: [ChatMessage] = []
    @Published var isLoading = false
    @Published var isLoadingOlder = false
    @Published var hasMoreMessages = false
    @Published var isSendingMedia = false
    @Published var error: Error?
    
    private var nextBefore: String?
    private var socketListenTask: Task<Void, Never>?
    
    func loadMessages(conversationId: String) async {
        isLoading = true
        error = nil
        
        do {
            let page = try await NetworkService.shared.getChatMessages(conversationId: conversationId)
            try Task.checkCancellation()
            messages = page.messages
            hasMoreMessages = page.hasMore
            nextBefore = page.nextBefore
            // Opening the thread marks messages read on the server — sync icon badge.
            AppIconBadgeSync.refreshAfterRead()
        } catch is CancellationError {
            // Avoid wiping the list if a newer .task cancelled this load (e.g. during send).
        } catch {
            self.error = error
        }
        
        isLoading = false
    }
    
    func loadOlderMessages(conversationId: String) async {
        guard hasMoreMessages, let before = nextBefore, !isLoadingOlder else { return }
        isLoadingOlder = true
        defer { isLoadingOlder = false }
        do {
            let page = try await NetworkService.shared.getChatMessages(
                conversationId: conversationId,
                before: before
            )
            try Task.checkCancellation()
            messages.insert(contentsOf: page.messages, at: 0)
            hasMoreMessages = page.hasMore
            nextBefore = page.nextBefore
        } catch is CancellationError {
        } catch {
            self.error = error
        }
    }
    
    func startRealtime(conversationId: String) {
        stopRealtime()
        guard let token = KeychainService.shared.getAccessToken(),
              let request = NetworkService.shared.chatWebSocketRequest(accessToken: token) else {
            return
        }
        let cid = conversationId
        socketListenTask = Task {
            let session = URLSession(configuration: .default)
            let ws = session.webSocketTask(with: request)
            ws.resume()
            while !Task.isCancelled {
                do {
                    let msg = try await ws.receive()
                    guard case .string(let text) = msg,
                          let data = text.data(using: .utf8),
                          let evt = try? NetworkService.apiJSONDecoder().decode(ChatRealtimeEvent.self, from: data),
                          evt.type == "chat.message" else {
                        continue
                    }
                    await MainActor.run {
                        handleRealtime(evt.message, conversationId: cid)
                    }
                } catch {
                    break
                }
            }
        }
    }
    
    func stopRealtime() {
        socketListenTask?.cancel()
        socketListenTask = nil
    }
    
    private func handleRealtime(_ m: ChatMessage, conversationId: String) {
        guard m.conversationId == conversationId else { return }
        if messages.contains(where: { $0.id == m.id }) { return }
        messages.append(m)
    }
    
    @discardableResult
    func sendMessage(text: String, conversationId: String) async -> Bool {
        guard let userId = AuthenticationService.shared.currentUser?.id,
              let userName = AuthenticationService.shared.currentUser?.displayName else { return false }
        
        let newMessage = ChatMessage(
            id: UUID().uuidString,
            conversationId: conversationId,
            senderId: userId,
            senderName: userName,
            content: text,
            messageType: .text,
            attachments: nil,
            location: nil,
            isRead: false,
            createdAt: Date()
        )
        
        messages.append(newMessage)
        
        do {
            let sentMessage = try await NetworkService.shared.sendChatMessage(
                conversationId: conversationId,
                content: text,
                messageType: "text"
            )
            var merged = sentMessage
            if merged.messageType == .text,
               (merged.content?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true) {
                merged.content = text
            }
            messages.removeAll { $0.id == newMessage.id }
            if let idx = messages.firstIndex(where: { $0.id == merged.id }) {
                messages[idx] = merged
            } else {
                messages.append(merged)
            }
            messages.sort { $0.createdAt < $1.createdAt }
            return true
        } catch {
            self.error = error
            messages.removeAll { $0.id == newMessage.id }
            return false
        }
    }
    
    func sendImage(image: UIImage, conversationId: String, caption: String = "") async {
        guard let userId = AuthenticationService.shared.currentUser?.id,
              let userName = AuthenticationService.shared.currentUser?.displayName,
              let data = image.jpegData(compressionQuality: 0.85) else { return }
        
        let captionText = caption.trimmingCharacters(in: .whitespacesAndNewlines)
        let contentPayload = captionText.isEmpty ? " " : captionText
        let tempId = UUID().uuidString
        isSendingMedia = true
        defer { isSendingMedia = false }
        do {
            let url = try await NetworkService.shared.uploadMediaImage(
                data,
                visibility: "private",
                purpose: "chat",
                conversationId: conversationId
            )
            let att = ChatMessage.Attachment(type: .photo, url: url, thumbnailURL: nil, duration: nil)
            let optimistic = ChatMessage(
                id: tempId,
                conversationId: conversationId,
                senderId: userId,
                senderName: userName,
                content: contentPayload,
                messageType: .photo,
                attachments: [att],
                location: nil,
                isRead: false,
                createdAt: Date()
            )
            messages.append(optimistic)
            let sent = try await NetworkService.shared.sendChatMessage(
                conversationId: conversationId,
                content: contentPayload,
                messageType: "photo",
                attachments: [att]
            )
            messages.removeAll { $0.id == tempId }
            if let idx = messages.firstIndex(where: { $0.id == sent.id }) {
                messages[idx] = sent
            } else {
                messages.append(sent)
            }
            messages.sort { $0.createdAt < $1.createdAt }
        } catch {
            self.error = error
            await loadMessages(conversationId: conversationId)
        }
    }

    func sendVoice(fileURL: URL, conversationId: String) async {
        guard let userId = AuthenticationService.shared.currentUser?.id,
              let userName = AuthenticationService.shared.currentUser?.displayName else { return }
        guard !isSendingMedia else { return }

        let tempId = UUID().uuidString
        isSendingMedia = true
        defer { isSendingMedia = false }
        do {
            let data = try Data(contentsOf: fileURL)
            let uploaded = try await NetworkService.shared.uploadMediaAudio(
                data,
                visibility: "private",
                purpose: "chat",
                conversationId: conversationId
            )
            let duration = Self.audioDurationSeconds(fileURL: fileURL)
            let att = ChatMessage.Attachment(type: .voice, url: uploaded, thumbnailURL: nil, duration: duration)
            let optimistic = ChatMessage(
                id: tempId,
                conversationId: conversationId,
                senderId: userId,
                senderName: userName,
                content: " ",
                messageType: .voice,
                attachments: [att],
                location: nil,
                isRead: false,
                createdAt: Date()
            )
            messages.append(optimistic)
            let sent = try await NetworkService.shared.sendChatMessage(
                conversationId: conversationId,
                content: " ",
                messageType: "voice",
                attachments: [att]
            )
            messages.removeAll { $0.id == tempId }
            if let idx = messages.firstIndex(where: { $0.id == sent.id }) {
                messages[idx] = sent
            } else {
                messages.append(sent)
            }
            messages.sort { $0.createdAt < $1.createdAt }
        } catch {
            self.error = error
            await loadMessages(conversationId: conversationId)
        }
    }

    private static func audioDurationSeconds(fileURL: URL) -> Int? {
        let asset = AVURLAsset(url: fileURL)
        let seconds = CMTimeGetSeconds(asset.duration)
        guard seconds.isFinite, seconds > 0 else { return nil }
        return Int(seconds.rounded())
    }
}

#Preview {
    NavigationView {
        ChatDetailView(conversation: ChatConversation(
            id: "1",
            participants: [],
            diveCenterId: nil,
            shopId: nil,
            bookingId: nil,
            lastMessage: nil,
            unreadCount: 0,
            createdAt: Date(),
            updatedAt: Date(),
            peerDisplayName: "Preview"
        ))
    }
}
