//
//  Chat.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation

struct ChatConversation: Identifiable, Codable, Hashable {
    let id: String
    var participants: [String] // Peer user / center / shop IDs (other side)
    var diveCenterId: String?
    var shopId: String?
    var bookingId: String?
    var lastMessage: ChatMessage?
    var unreadCount: Int
    var createdAt: Date
    var updatedAt: Date
    /// Server-provided title for list and navigation (friends use display name).
    var peerDisplayName: String?
    /// Avatar / logo URL for the other party in a 1:1 or business chat.
    var peerAvatarUrl: String? = nil
    /// Present for `APP_SUPPORT_TOPIC` threads (`POST /api/chat/support/topics`).
    var topicId: String?
    /// Server: `FRIEND`, `APP_SUPPORT_TOPIC`, `CONTRIBUTION_SUPPORT`, `TRIP_GROUP`, …
    var kind: String?
    var tripId: String?
    var title: String?
    var participantCount: Int?
    /// False for closed buddy USER_USER threads (friends still true). Defaults true for older payloads.
    var canSendMessages: Bool? = true

    enum CodingKeys: String, CodingKey {
        case id, participants, diveCenterId, shopId, bookingId, lastMessage, unreadCount, createdAt, updatedAt, peerDisplayName, peerAvatarUrl, topicId, kind, tripId, title, participantCount, canSendMessages
    }
    
    static func == (lhs: ChatConversation, rhs: ChatConversation) -> Bool {
        lhs.id == rhs.id
    }
    
    func hash(into hasher: inout Hasher) {
        hasher.combine(id)
    }
    
    var displayTitle: String {
        if let t = title, !t.isEmpty { return t }
        if let peerDisplayName, !peerDisplayName.isEmpty { return peerDisplayName }
        if kind == "TRIP_GROUP", let count = participantCount, count > 0 {
            return String(
                format: LocalizationService.shared.localizedString("chatGroupFormat", table: "common"),
                count
            )
        }
        return participants.first ?? LocalizationService.shared.localizedString("chatFallback", table: "common")
    }

    var isGroupTripChat: Bool {
        kind == "TRIP_GROUP"
    }

    /// Minimal stub for `divehub://chat?conversationId=` deep links (detail loads messages by id).
    static func deepLinkStub(id: String, kind: String? = "DIRECT") -> ChatConversation {
        ChatConversation(
            id: id,
            participants: [],
            diveCenterId: nil,
            shopId: nil,
            bookingId: nil,
            lastMessage: nil,
            unreadCount: 0,
            createdAt: Date(),
            updatedAt: Date(),
            peerDisplayName: nil,
            topicId: nil,
            kind: kind,
            tripId: nil,
            title: nil,
            participantCount: nil,
            canSendMessages: true
        )
    }

    var allowsSending: Bool { canSendMessages ?? true }
}

struct ChatMessage: Identifiable, Codable {
    let id: String
    var conversationId: String
    var senderId: String
    var senderName: String
    var senderAvatarUrl: String?
    var content: String?
    var messageType: MessageType
    var attachments: [Attachment]?
    var location: LocationAttachment?
    var isRead: Bool
    var createdAt: Date
    
    enum CodingKeys: String, CodingKey {
        case id, conversationId, senderId, senderName, senderAvatarUrl, content, messageType, attachments, location, isRead, createdAt
    }
    
    enum MessageType: String, Codable {
        case text = "text"
        case photo = "photo"
        case voice = "voice"
        case location = "location"
        case system = "system"
    }
    
    struct Attachment: Codable {
        var type: AttachmentType
        var url: String
        var thumbnailURL: String?
        var duration: Int? // For voice messages, in seconds
        
        enum AttachmentType: String, Codable {
            case photo = "photo"
            case video = "video"
            case voice = "voice"
        }
    }
    
    struct LocationAttachment: Codable {
        var latitude: Double
        var longitude: Double
        var name: String?
    }
    
    init(
        id: String,
        conversationId: String,
        senderId: String,
        senderName: String,
        senderAvatarUrl: String? = nil,
        content: String?,
        messageType: MessageType,
        attachments: [Attachment]?,
        location: LocationAttachment?,
        isRead: Bool,
        createdAt: Date
    ) {
        self.id = id
        self.conversationId = conversationId
        self.senderId = senderId
        self.senderName = senderName
        self.senderAvatarUrl = senderAvatarUrl
        self.content = content
        self.messageType = messageType
        self.attachments = attachments
        self.location = location
        self.isRead = isRead
        self.createdAt = createdAt
    }
    
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        conversationId = try c.decode(String.self, forKey: .conversationId)
        senderId = try c.decode(String.self, forKey: .senderId)
        senderName = try c.decodeIfPresent(String.self, forKey: .senderName) ?? ""
        senderAvatarUrl = try c.decodeIfPresent(String.self, forKey: .senderAvatarUrl)
        content = try c.decodeIfPresent(String.self, forKey: .content)
        let typeRaw = try c.decodeIfPresent(String.self, forKey: .messageType) ?? "text"
        messageType = MessageType(rawValue: typeRaw.lowercased()) ?? .text
        attachments = try c.decodeIfPresent([Attachment].self, forKey: .attachments)
        location = try c.decodeIfPresent(LocationAttachment.self, forKey: .location)
        isRead = try c.decodeIfPresent(Bool.self, forKey: .isRead) ?? false
        createdAt = try c.decode(Date.self, forKey: .createdAt)
    }
    
    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id)
        try c.encode(conversationId, forKey: .conversationId)
        try c.encode(senderId, forKey: .senderId)
        try c.encode(senderName, forKey: .senderName)
        try c.encodeIfPresent(senderAvatarUrl, forKey: .senderAvatarUrl)
        try c.encodeIfPresent(content, forKey: .content)
        try c.encode(messageType.rawValue, forKey: .messageType)
        try c.encodeIfPresent(attachments, forKey: .attachments)
        try c.encodeIfPresent(location, forKey: .location)
        try c.encode(isRead, forKey: .isRead)
        try c.encode(createdAt, forKey: .createdAt)
    }
}

struct GroupTrip: Identifiable, Codable {
    let id: String
    var name: String
    var description: String?
    var organizerId: String
    var participants: [String] // Accepted member user IDs
    var pendingInvites: [String]
    var myStatus: String
    var itinerary: [ItineraryItem]
    var chatId: String
    var startDate: Date
    var endDate: Date
    var destination: String
    var createdAt: Date
    var updatedAt: Date

    var isPendingInvite: Bool {
        myStatus.lowercased() == "pending"
    }
    
    struct ItineraryItem: Identifiable, Codable {
        let id: String
        var date: Date
        var time: String
        var activity: String
        var diveSiteId: String?
        var diveCenterId: String?
        var bookingId: String?
    }
}

struct FriendTracking: Codable {
    var userId: String
    var isTrackingEnabled: Bool
    var geofence: Geofence?
    var lastLocation: Location?
    var expiresAt: Date?
    
    struct Geofence: Codable {
        var centerLatitude: Double
        var centerLongitude: Double
        var radius: Double // in meters
    }
    
    struct Location: Codable {
        var latitude: Double
        var longitude: Double
        var timestamp: Date
    }
}
