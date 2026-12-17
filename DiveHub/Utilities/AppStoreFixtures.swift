//
//  AppStoreFixtures.swift
//  DiveHub
//
//  Stable demo content for App Store screenshot automation (#if DEBUG).
//

import Foundation

#if DEBUG
enum AppStoreFixtures {
    static let demoUserId = AppStoreScreenshot.demoUserId

    static var demoUser: User {
        let now = Date()
        return User(
            id: demoUserId,
            email: "diver@divehub.app",
            phoneNumber: nil,
            firstName: "Алекс",
            lastName: "Морской",
            avatarURL: nil,
            role: .diverPro,
            subscriptionStatus: .active,
            certificationLevel: "ADVANCED_OPEN_WATER",
            diveCenterId: nil,
            language: "ru",
            countryCode: "EG",
            diverProfile: DiverProfilePayload(
                displayName: "Алекс Морской",
                username: "alex_diver",
                city: "Хургада",
                certificationLevel: "ADVANCED_OPEN_WATER",
                certifyingAgency: "PADI",
                certifyingAgencies: ["PADI"],
                totalDivesRange: "51_100",
                preferredDiveTypes: ["REEF", "WRECK"],
                diveInterests: ["WRECK", "PHOTOGRAPHY", "MACRO"],
                onboardingCompleted: true,
                adminDashboardLayout: nil
            ),
            totalDives: 87,
            mustChangePassword: false,
            createdAt: now.addingTimeInterval(-86400 * 400),
            updatedAt: now
        )
    }

    static var diveLogs: [DiveLog] {
        let uid = demoUserId
        let cal = Calendar.current
        func date(daysAgo: Int) -> Date {
            cal.date(byAdding: .day, value: -daysAgo, to: Date()) ?? Date()
        }
        return [
            DiveLog(
                id: "as-log-1",
                userId: uid,
                diveNumber: 87,
                date: date(daysAgo: 3),
                time: "09:30",
                location: DiveLog.Location(latitude: 27.22, longitude: 33.85, name: "Риф Абу Нуасар"),
                diveSiteId: "1",
                maxDepth: 28.5,
                averageDepth: 18,
                bottomTime: 52,
                waterTemperature: 27,
                visibility: 22,
                current: "Light",
                notes: "Манта и стая барракуд у внешнего рифа.",
                createdAt: date(daysAgo: 3),
                updatedAt: date(daysAgo: 3)
            ),
            DiveLog(
                id: "as-log-2",
                userId: uid,
                diveNumber: 86,
                date: date(daysAgo: 12),
                time: "14:00",
                location: DiveLog.Location(latitude: -8.41, longitude: 115.59, name: "Тулабен, Бали"),
                diveSiteId: "2",
                maxDepth: 32,
                averageDepth: 22,
                bottomTime: 48,
                waterTemperature: 28,
                visibility: 18,
                notes: "Коралловый сад и черепаха у стены.",
                createdAt: date(daysAgo: 12),
                updatedAt: date(daysAgo: 12)
            ),
            DiveLog(
                id: "as-log-3",
                userId: uid,
                diveNumber: 85,
                date: date(daysAgo: 28),
                time: "10:15",
                location: DiveLog.Location(latitude: 25.79, longitude: -80.13, name: "USS Spiegel Grove"),
                diveSiteId: "2",
                maxDepth: 36,
                averageDepth: 24,
                bottomTime: 55,
                waterTemperature: 26,
                visibility: 15,
                current: "Moderate",
                notes: "Заход на корму, отличная видимость у палубы.",
                createdAt: date(daysAgo: 28),
                updatedAt: date(daysAgo: 28)
            ),
            DiveLog(
                id: "as-log-4",
                userId: uid,
                diveNumber: 84,
                date: date(daysAgo: 45),
                time: "08:00",
                location: DiveLog.Location(latitude: 27.72, longitude: 34.25, name: "Братва, Brothers Islands"),
                maxDepth: 40,
                averageDepth: 26,
                bottomTime: 50,
                waterTemperature: 25,
                visibility: 30,
                notes: "Акулы-лонгиманы на южной точке.",
                createdAt: date(daysAgo: 45),
                updatedAt: date(daysAgo: 45)
            ),
        ]
    }

    static var feedPosts: [FeedPost] {
        let now = Date()
        let author = demoUser
        return [
            FeedPost(
                id: "as-post-1",
                userId: demoUserId,
                user: author,
                type: .text,
                content: "Утренний заход на Brothers — 30 м видимости и лонгиманы! Кто рядом на выходных?",
                diveLogId: nil,
                diveLog: nil,
                photos: [],
                likes: 42,
                comments: 8,
                isLiked: false,
                createdAt: now.addingTimeInterval(-3600 * 5),
                updatedAt: now.addingTimeInterval(-3600 * 5)
            ),
            FeedPost(
                id: "as-post-2",
                userId: "as-friend-1",
                user: friendUsers[0],
                type: .dive,
                content: nil,
                diveLogId: "as-log-2",
                diveLog: diveLogs[1],
                photos: [],
                likes: 28,
                comments: 3,
                isLiked: true,
                createdAt: now.addingTimeInterval(-86400),
                updatedAt: now.addingTimeInterval(-86400)
            ),
            FeedPost(
                id: "as-post-3",
                userId: "as-friend-2",
                user: friendUsers[1],
                type: .text,
                content: "Ищу напарника на ночной риф в Sharm — уровень AOW+, нитрокс есть.",
                diveLogId: nil,
                diveLog: nil,
                photos: [],
                likes: 15,
                comments: 6,
                isLiked: false,
                createdAt: now.addingTimeInterval(-86400 * 2),
                updatedAt: now.addingTimeInterval(-86400 * 2)
            ),
            FeedPost(
                id: "as-post-4",
                userId: demoUserId,
                user: author,
                type: .photo,
                content: "Макро на Тулабене — игла-рыба и креветка-уборщик в одном кадре.",
                diveLogId: nil,
                diveLog: nil,
                photos: [],
                likes: 61,
                comments: 12,
                isLiked: false,
                createdAt: now.addingTimeInterval(-86400 * 4),
                updatedAt: now.addingTimeInterval(-86400 * 4)
            ),
            FeedPost(
                id: "as-post-5",
                userId: "as-friend-3",
                user: friendUsers[2],
                type: .text,
                content: "Ocean Blue Dive Center — отличная организация на Спигеле. Рекомендую!",
                diveLogId: nil,
                diveLog: nil,
                photos: [],
                likes: 19,
                comments: 2,
                isLiked: false,
                createdAt: now.addingTimeInterval(-86400 * 6),
                updatedAt: now.addingTimeInterval(-86400 * 6)
            ),
        ]
    }

    static var friendUsers: [User] {
        let now = Date()
        return [
            User(
                id: "as-friend-1",
                email: "maria@example.com",
                firstName: "Мария",
                lastName: "Рифова",
                role: .diverPro,
                certificationLevel: "RESCUE",
                countryCode: "ID",
                diverProfile: DiverProfilePayload(
                    displayName: "Мария Рифова",
                    username: "maria_reef",
                    city: "Бали",
                    certificationLevel: "RESCUE",
                    onboardingCompleted: true
                ),
                totalDives: 120,
                createdAt: now,
                updatedAt: now
            ),
            User(
                id: "as-friend-2",
                email: "ivan@example.com",
                firstName: "Иван",
                lastName: "Глубина",
                role: .diverBasic,
                certificationLevel: "ADVANCED_OPEN_WATER",
                countryCode: "EG",
                diverProfile: DiverProfilePayload(
                    displayName: "Иван Глубина",
                    username: "ivan_depth",
                    city: "Шарм-эль-Шейх",
                    onboardingCompleted: true
                ),
                totalDives: 64,
                createdAt: now,
                updatedAt: now
            ),
            User(
                id: "as-friend-3",
                email: "sophie@example.com",
                firstName: "Sophie",
                lastName: "Blue",
                role: .diverPro,
                certificationLevel: "DIVEMASTER",
                countryCode: "US",
                diverProfile: DiverProfilePayload(
                    displayName: "Sophie Blue",
                    username: "sophie_blue",
                    city: "Miami",
                    onboardingCompleted: true
                ),
                totalDives: 210,
                createdAt: now,
                updatedAt: now
            ),
            User(
                id: "as-friend-4",
                email: "oleg@example.com",
                firstName: "Олег",
                lastName: "Волна",
                role: .diverBasic,
                certificationLevel: "OPEN_WATER",
                countryCode: "TH",
                diverProfile: DiverProfilePayload(
                    displayName: "Олег Волна",
                    username: "oleg_wave",
                    city: "Пхукет",
                    onboardingCompleted: true
                ),
                totalDives: 34,
                createdAt: now,
                updatedAt: now
            ),
        ]
    }

    static var chatConversations: [ChatConversation] {
        let now = Date()
        return [
            ChatConversation(
                id: "as-chat-1",
                participants: ["as-center-1"],
                diveCenterId: "1",
                shopId: nil,
                bookingId: nil,
                lastMessage: ChatMessage(
                    id: "as-msg-1",
                    conversationId: "as-chat-1",
                    senderId: "as-center-1",
                    senderName: "Ocean Blue",
                    content: "Подтверждаем букинг на субботу 09:00 — встречаемся у пирса B.",
                    messageType: .text,
                    attachments: nil,
                    location: nil,
                    isRead: false,
                    createdAt: now.addingTimeInterval(-1800)
                ),
                unreadCount: 1,
                createdAt: now.addingTimeInterval(-86400 * 3),
                updatedAt: now.addingTimeInterval(-1800),
                peerDisplayName: "Ocean Blue Dive Center",
                topicId: nil,
                kind: "FRIEND"
            ),
            ChatConversation(
                id: "as-chat-2",
                participants: ["as-friend-2"],
                diveCenterId: nil,
                shopId: nil,
                bookingId: nil,
                lastMessage: ChatMessage(
                    id: "as-msg-2",
                    conversationId: "as-chat-2",
                    senderId: "as-friend-2",
                    senderName: "Иван",
                    content: "Завтра на Brothers — берём 15 л или 12?",
                    messageType: .text,
                    attachments: nil,
                    location: nil,
                    isRead: true,
                    createdAt: now.addingTimeInterval(-7200)
                ),
                unreadCount: 0,
                createdAt: now.addingTimeInterval(-86400 * 10),
                updatedAt: now.addingTimeInterval(-7200),
                peerDisplayName: "Иван Глубина",
                topicId: nil,
                kind: "FRIEND"
            ),
            ChatConversation(
                id: "as-chat-3",
                participants: ["as-friend-1"],
                diveCenterId: nil,
                shopId: nil,
                bookingId: nil,
                lastMessage: ChatMessage(
                    id: "as-msg-3",
                    conversationId: "as-chat-3",
                    senderId: demoUserId,
                    senderName: "Алекс",
                    content: "Отправил тебе лог с Тулабена — посмотри глубину!",
                    messageType: .text,
                    attachments: nil,
                    location: nil,
                    isRead: true,
                    createdAt: now.addingTimeInterval(-86400)
                ),
                unreadCount: 0,
                createdAt: now.addingTimeInterval(-86400 * 20),
                updatedAt: now.addingTimeInterval(-86400),
                peerDisplayName: "Мария Рифова",
                topicId: nil,
                kind: "FRIEND"
            ),
        ]
    }
}
#endif
