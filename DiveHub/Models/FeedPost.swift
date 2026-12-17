//
//  FeedPost.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation

struct FeedPost: Identifiable, Codable {
    let id: String
    var userId: String
    var user: User? // User info for display
    var type: PostType
    var content: String? // Text content for text posts
    var diveLogId: String? // For dive log posts
    var diveLog: DiveLog? // Dive log data for dive posts
    var photos: [String] // Photo URLs
    var videos: [String] // Video URLs
    var likes: Int
    var comments: Int
    var isLiked: Bool? // Whether current user liked this post
    var createdAt: Date
    var updatedAt: Date
    
    enum PostType: String, Codable {
        case dive = "dive"
        case text = "text"
        case photo = "photo"
        case video = "video"
    }
    
    enum CodingKeys: String, CodingKey {
        case id, userId, user, type, content, diveLogId, diveLog, photos, videos, likes, comments, isLiked, createdAt, updatedAt
    }
    
    init(
        id: String,
        userId: String,
        user: User? = nil,
        type: PostType,
        content: String? = nil,
        diveLogId: String? = nil,
        diveLog: DiveLog? = nil,
        photos: [String] = [],
        videos: [String] = [],
        likes: Int = 0,
        comments: Int = 0,
        isLiked: Bool? = nil,
        createdAt: Date,
        updatedAt: Date
    ) {
        self.id = id
        self.userId = userId
        self.user = user
        self.type = type
        self.content = content
        self.diveLogId = diveLogId
        self.diveLog = diveLog
        self.photos = photos
        self.videos = videos
        self.likes = likes
        self.comments = comments
        self.isLiked = isLiked
        self.createdAt = createdAt
        self.updatedAt = updatedAt
    }
    
    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        userId = try container.decode(String.self, forKey: .userId)
        user = try container.decodeIfPresent(User.self, forKey: .user)
        type = try container.decode(PostType.self, forKey: .type)
        content = try container.decodeIfPresent(String.self, forKey: .content)
        diveLogId = try container.decodeIfPresent(String.self, forKey: .diveLogId)
        diveLog = try container.decodeIfPresent(DiveLog.self, forKey: .diveLog)
        photos = try container.decodeIfPresent([String].self, forKey: .photos) ?? []
        videos = try container.decodeIfPresent([String].self, forKey: .videos) ?? []
        likes = try container.decodeIfPresent(Int.self, forKey: .likes) ?? 0
        comments = try container.decodeIfPresent(Int.self, forKey: .comments) ?? 0
        isLiked = try container.decodeIfPresent(Bool.self, forKey: .isLiked)
        createdAt = try container.decode(Date.self, forKey: .createdAt)
        updatedAt = try container.decode(Date.self, forKey: .updatedAt)
    }
}

struct FeedComment: Identifiable, Codable {
    let id: String
    var userId: String
    var user: User?
    var postId: String
    var content: String
    var createdAt: Date
    var updatedAt: Date
}
