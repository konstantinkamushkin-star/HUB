//
//  AchievementEngine.swift
//  DiveHub
//
//  Вычисление даты разблокировки по логам/профилю/друзьям.
//

import Foundation

struct AchievementContext {
    var logs: [DiveLog]
    var user: User?
    var friendsCount: Int
    /// When false, friends API failed and no last-known count exists — do not undercount as 0.
    var friendsCountReliable: Bool = true
}

enum AchievementEngine {

    /// Построить `Achievement` для UI; `unlockedAt` = nil если не выполнено.
    static func buildAchievements(
        definitions: [AchievementDefinition] = AchievementCatalog.all,
        context: AchievementContext,
        language: AppLanguage
    ) -> [Achievement] {
        definitions.map { def in
            let date = unlockDate(for: def.rule, context: context)
            let (pFrac, pText) = progressInfo(for: def.rule, context: context, language: language)
            let u = date != nil
            return Achievement(
                id: def.id,
                title: def.displayTitle(language),
                description: def.displayDescription(language),
                iconName: def.iconName,
                unlockedAt: date,
                progressFraction: u ? 1.0 : pFrac,
                progressText: pText
            )
        }
    }

    // MARK: - Core

    static func unlockDate(for rule: AchievementRule, context: AchievementContext) -> Date? {
        let logs = context.logs.sorted { $0.date < $1.date }
        let u = context.user

        switch rule {
        case .minTotalDives(let n):
            guard logs.count >= n, n > 0 else { return nil }
            return logs[n - 1].date

        case .minMaxDepthEver(let d):
            let hits = logs.filter { $0.maxDepth >= d }
            guard let first = hits.min(by: { $0.date < $1.date }) else { return nil }
            return first.date

        case .minSingleBottomMinutes(let m):
            let hits = logs.filter { $0.bottomTime >= m }
            guard let first = hits.min(by: { $0.date < $1.date }) else { return nil }
            return first.date

        case .minTotalBottomMinutes(let target):
            return cumulativeBottomTimeDate(logs: logs, target: target)

        case .minTotalBottomMinutesHuge(let target):
            return cumulativeBottomTimeDate(logs: logs, target: target)

        case .minUniqueDiveSites(let n):
            let ids = logs.compactMap(\.diveSiteId).filter { !$0.isEmpty }
            guard Set(ids).count >= n else { return nil }
            return dateWhenUniqueSitesReached(logs: logs, target: n)

        case .minUniqueDiveCenters(let n):
            let ids = logs.compactMap(\.diveCenterId).filter { !$0.isEmpty }
            guard Set(ids).count >= n else { return nil }
            return dateWhenUniqueCentersReached(logs: logs, target: n)

        case .minDivesWithAtLeastOnePhoto(let n):
            let withPh = logs.filter { !$0.photos.isEmpty }
            guard withPh.count >= n else { return nil }
            return withPh.sorted { $0.date < $1.date }[n - 1].date

        case .minPublishedDives(let n):
            let pub = logs.filter { $0.isPublished == true }
            guard pub.count >= n else { return nil }
            return pub.sorted { $0.date < $1.date }[n - 1].date

        case .minDivesWithVideo(let n):
            let v = logs.filter { !$0.videos.isEmpty }
            guard v.count >= n else { return nil }
            return v.sorted { $0.date < $1.date }[n - 1].date

        case .minDistinctFishSpecies(let n):
            var set = Set<String>()
            for log in logs {
                for s in log.fishSpecies {
                    let t = s.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                    if !t.isEmpty { set.insert(t) }
                }
            }
            guard set.count >= n else { return nil }
            return dateWhenFishCountReached(logs: logs, targetDistinct: n)

        case .minFishSpeciesInSingleDive(let n):
            guard let log = logs.filter({ $0.fishSpecies.count >= n }).min(by: { $0.date < $1.date }) else { return nil }
            return log.date

        case .anyVisibilityAtLeast(let v):
            guard let log = logs.filter({ ($0.visibility ?? 0) >= v }).min(by: { $0.date < $1.date }) else { return nil }
            return log.date

        case .anyWaterTempAtMost(let t):
            guard let log = logs.filter({ ($0.waterTemperature ?? .greatestFiniteMagnitude) <= t }).min(by: { $0.date < $1.date }) else { return nil }
            return log.date

        case .anyWaterTempAtLeast(let t):
            guard let log = logs.filter({ ($0.waterTemperature ?? -999) >= t }).min(by: { $0.date < $1.date }) else { return nil }
            return log.date

        case .profileUsernameSet:
            let has = !(u?.username?.trimmingCharacters(in: CharacterSet.whitespacesAndNewlines).isEmpty ?? true)
            return has ? (u?.updatedAt ?? Date()) : nil

        case .profileOnboardingComplete:
            let ok = u?.diverProfile?.onboardingCompleted == true
            return ok ? (u?.updatedAt ?? Date()) : nil

        case .profileBioMinCharacters(let c):
            let bio = u?.bio?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            guard bio.count >= c else { return nil }
            return u?.updatedAt ?? Date()

        case .maxDivesInSingleCalendarMonth(let need):
            return maxDivesInOneMonthDate(logs: logs, atLeast: need)

        case .deepDiveCount(let minDepth, let count):
            let deep = logs.filter { $0.maxDepth >= minDepth }
            guard deep.count >= count else { return nil }
            return deep.sorted { $0.date < $1.date }[count - 1].date

        case .averageMaxDepthWithMinDives(let minAvg, let minCount):
            guard logs.count >= minCount else { return nil }
            let sum = logs.map(\.maxDepth).reduce(0, +)
            let avg = sum / Double(logs.count)
            guard avg >= minAvg else { return nil }
            return logs.sorted { $0.date < $1.date }[minCount - 1].date

        case .nightDiveHeuristicCount(let need):
            let nights = logs.filter { isNightDive($0) }
            guard nights.count >= need else { return nil }
            return nights.sorted { $0.date < $1.date }[need - 1].date

        case .notesContainsWreck:
            guard let log = logs.filter({ containsWreckKeyword($0) }).min(by: { $0.date < $1.date }) else { return nil }
            return log.date

        case .minDivesWithNonEmptyCurrentField(let n):
            let cur = logs.filter { !($0.current?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true) }
            guard cur.count >= n else { return nil }
            return cur.sorted { $0.date < $1.date }[n - 1].date

        case .minDivesWithNonEmptyBuddy(let n):
            let b = logs.filter { !($0.buddy?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true) }
            guard b.count >= n else { return nil }
            return b.sorted { $0.date < $1.date }[n - 1].date

        case .minSameDiveSiteVisits(let need):
            return sameSiteMaxDate(logs: logs, atLeast: need)

        case .shortDiveMaxMinutes(let maxMin):
            guard let log = logs.filter({ $0.bottomTime > 0 && $0.bottomTime <= maxMin }).min(by: { $0.date < $1.date }) else { return nil }
            return log.date

        case .winterHemisphereDive:
            let cal = Calendar.current
            guard let log = logs.first(where: { d in
                let m = cal.component(.month, from: d.date)
                return m == 12 || m == 1 || m == 2
            }) else { return nil }
            return log.date

        case .minPhotosInSingleDive(let n):
            guard let log = logs.filter({ $0.photos.count >= n }).min(by: { $0.date < $1.date }) else { return nil }
            return log.date

        case .notesMaxLengthInOneDive(let n):
            guard let log = logs.filter({ $0.notes.count >= n }).min(by: { $0.date < $1.date }) else { return nil }
            return log.date

        case .yearWithMinDiveCount(let need):
            return yearWithMinDiveCountDate(logs: logs, atLeast: need)

        case .minFriends(let n):
            guard context.friendsCountReliable else { return nil }
            guard context.friendsCount >= n else { return nil }
            return Date()

        case .hasAnyDiveWithNonEmptyNotes:
            guard let log = logs.first(where: { !$0.notes.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }) else { return nil }
            return log.date

        case .allDivesShallowMaxDepth(let maxDepth):
            guard logs.count >= 10, logs.allSatisfy({ $0.maxDepth <= maxDepth }) else { return nil }
            return logs.sorted { $0.date < $1.date }[9].date

        case .minUniqueCountries(let n):
            let countries = logs.compactMap { $0.country?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }.filter { !$0.isEmpty }
            guard Set(countries).count >= n else { return nil }
            return dateWhenUniqueCountriesReached(logs: logs, target: n)
        }
    }

    // MARK: - Helpers

    private static func isNightDive(_ log: DiveLog) -> Bool {
        let n = log.notes.lowercased()
        if n.contains("night") || n.contains("ноч") { return true }
        let t = log.time.trimmingCharacters(in: .whitespacesAndNewlines)
        let parts = t.split(separator: ":")
        if let h = Int(parts.first ?? Substring("")) {
            return h >= 21 || h <= 5
        }
        return false
    }

    private static func containsWreckKeyword(_ log: DiveLog) -> Bool {
        let blob = (log.notes + (log.conditions ?? "") + log.location.name).lowercased()
        return blob.contains("wreck") || blob.contains("врейк") || blob.contains("пароход")
    }

    private static func cumulativeBottomTimeDate(logs: [DiveLog], target: Int) -> Date? {
        var sum = 0
        for log in logs.sorted(by: { $0.date < $1.date }) {
            sum += log.bottomTime
            if sum >= target { return log.date }
        }
        return nil
    }

    private static func dateWhenUniqueSitesReached(logs: [DiveLog], target: Int) -> Date? {
        var seen = Set<String>()
        for log in logs.sorted(by: { $0.date < $1.date }) {
            if let id = log.diveSiteId, !id.isEmpty {
                seen.insert(id)
                if seen.count >= target { return log.date }
            }
        }
        return nil
    }

    private static func dateWhenUniqueCentersReached(logs: [DiveLog], target: Int) -> Date? {
        var seen = Set<String>()
        for log in logs.sorted(by: { $0.date < $1.date }) {
            if let id = log.diveCenterId, !id.isEmpty {
                seen.insert(id)
                if seen.count >= target { return log.date }
            }
        }
        return nil
    }

    private static func dateWhenUniqueCountriesReached(logs: [DiveLog], target: Int) -> Date? {
        var seen = Set<String>()
        for log in logs.sorted(by: { $0.date < $1.date }) {
            let c = log.country?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() ?? ""
            if !c.isEmpty {
                seen.insert(c)
                if seen.count >= target { return log.date }
            }
        }
        return nil
    }

    private static func dateWhenFishCountReached(logs: [DiveLog], targetDistinct: Int) -> Date? {
        var set = Set<String>()
        for log in logs.sorted(by: { $0.date < $1.date }) {
            for s in log.fishSpecies {
                let t = s.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                if !t.isEmpty { set.insert(t) }
            }
            if set.count >= targetDistinct { return log.date }
        }
        return nil
    }

    private static func maxDivesInOneMonthDate(logs: [DiveLog], atLeast: Int) -> Date? {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM"
        var byMonth: [String: [DiveLog]] = [:]
        for log in logs {
            byMonth[f.string(from: log.date), default: []].append(log)
        }
        var candidates: [Date] = []
        for arr in byMonth.values {
            guard arr.count >= atLeast else { continue }
            let d = arr.sorted { $0.date < $1.date }[atLeast - 1].date
            candidates.append(d)
        }
        return candidates.min()
    }

    private static func yearWithMinDiveCountDate(logs: [DiveLog], atLeast: Int) -> Date? {
        let cal = Calendar.current
        var byYear: [Int: [DiveLog]] = [:]
        for log in logs {
            let y = cal.component(.year, from: log.date)
            byYear[y, default: []].append(log)
        }
        var candidates: [Date] = []
        for arr in byYear.values {
            guard arr.count >= atLeast else { continue }
            let d = arr.sorted { $0.date < $1.date }[atLeast - 1].date
            candidates.append(d)
        }
        return candidates.min()
    }

    private static func sameSiteMaxDate(logs: [DiveLog], atLeast: Int) -> Date? {
        var bySite: [String: [DiveLog]] = [:]
        for log in logs {
            guard let id = log.diveSiteId, !id.isEmpty else { continue }
            bySite[id, default: []].append(log)
        }
        guard let best = bySite.values.filter({ $0.count >= atLeast }).max(by: { $0.count < $1.count }) else { return nil }
        return best.sorted { $0.date < $1.date }[atLeast - 1].date
    }

    // MARK: - Progress (UI)

    private static func cap(_ lang: AppLanguage, _ key: String, _ args: CVarArg...) -> String {
        let code: String
        switch lang {
        case .russian: code = "ru"
        case .spanish: code = "es"
        case .german: code = "de"
        case .french: code = "fr"
        case .chinese: code = "zh"
        case .arabic: code = "ar"
        case .english: code = "en"
        }
        let template = achievementProgressPhrases[key]?[code] ?? achievementProgressPhrases[key]?["en"] ?? key
        if args.isEmpty { return template }
        return String(format: template, arguments: args)
    }

    /// Счётчик/доля; для пороговых бинарных — текст без полосы (`fraction` nil) или 0/1.
    private static func progressInfo(
        for rule: AchievementRule,
        context: AchievementContext,
        language: AppLanguage
    ) -> (Double?, String?) {
        let logs = context.logs.sorted { $0.date < $1.date }
        let u = context.user
        let clamp: (Double) -> Double = { v in min(max(v, 0), 1) }

        switch rule {
        case .minTotalDives(let n):
            let c = logs.count
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "dives", min(c, n), n))

        case .minMaxDepthEver(let d):
            let best = logs.map(\.maxDepth).max() ?? 0
            if logs.isEmpty {
                return (0, cap(language, "depth_empty", Int(d)))
            }
            return (clamp(best / d), cap(language, "depth_max", Int(round(best)), Int(d)))

        case .minSingleBottomMinutes(let m):
            let best = logs.map(\.bottomTime).max() ?? 0
            return (clamp(Double(best) / Double(max(m, 1))), cap(language, "bottom_one", best, m))

        case .minTotalBottomMinutes(let target), .minTotalBottomMinutesHuge(let target):
            let sum = logs.map(\.bottomTime).reduce(0, +)
            return (clamp(Double(sum) / Double(max(target, 1))), cap(language, "bottom_total", sum, target))

        case .minUniqueDiveSites(let n):
            let ids = Set(logs.compactMap(\.diveSiteId).filter { !$0.isEmpty })
            let c = ids.count
            if c == 0, logs.isEmpty { return (0, cap(language, "sites_empty", n)) }
            if c == 0, !logs.isEmpty { return (0, cap(language, "sites_unset", n)) }
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "sites_count", c, n))

        case .minUniqueDiveCenters(let n):
            let ids = Set(logs.compactMap(\.diveCenterId).filter { !$0.isEmpty })
            let c = ids.count
            if c == 0, !logs.isEmpty { return (0, cap(language, "centers_unset", n)) }
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "centers_count", c, n))

        case .minDivesWithAtLeastOnePhoto(let n):
            let c = logs.filter { !$0.photos.isEmpty }.count
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "photos", c, n))

        case .minPublishedDives(let n):
            let c = logs.filter { $0.isPublished == true }.count
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "published", c, n))

        case .minDivesWithVideo(let n):
            let c = logs.filter { !$0.videos.isEmpty }.count
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "video", c, n))

        case .minDistinctFishSpecies(let n):
            var set = Set<String>()
            for log in logs {
                for s in log.fishSpecies {
                    let x = s.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                    if !x.isEmpty { set.insert(x) }
                }
            }
            let c = set.count
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "species", c, n))

        case .minFishSpeciesInSingleDive(let n):
            let best = logs.map { $0.fishSpecies.count }.max() ?? 0
            return (clamp(Double(best) / Double(max(n, 1))), cap(language, "species_one", best, n))

        case .anyVisibilityAtLeast(let v):
            let withV = logs.compactMap { $0.visibility }
            if withV.isEmpty {
                return (nil, cap(language, "vis_missing"))
            }
            let best = withV.max() ?? 0
            if best >= v { return (1, cap(language, "vis_ok", Int(round(best)))) }
            return (clamp(best / v), cap(language, "depth_max", Int(round(best)), Int(v)))

        case .anyWaterTempAtMost(let t):
            let temps = logs.compactMap { $0.waterTemperature }
            if temps.isEmpty { return (nil, cap(language, "temp_missing")) }
            let coldest = temps.min()!
            if coldest <= t { return (1, cap(language, "temp_cold_ok", Int(round(coldest)))) }
            return (nil, cap(language, "temp_cold_need", Int(round(coldest)), Int(t)))

        case .anyWaterTempAtLeast(let t):
            let temps = logs.compactMap { $0.waterTemperature }
            if temps.isEmpty { return (nil, cap(language, "temp_missing")) }
            let w = temps.max() ?? 0
            if w >= t { return (1, cap(language, "temp_warm_ok", Int(round(w)))) }
            return (clamp(w / t), cap(language, "temp_warm_need", Int(round(w)), Int(t)))

        case .profileUsernameSet:
            let has = !((u?.username ?? "").trimmingCharacters(in: CharacterSet.whitespacesAndNewlines).isEmpty)
            return (has ? 1.0 : 0.0, cap(language, has ? "username_ok" : "username_need"))

        case .profileOnboardingComplete:
            let ok = u?.diverProfile?.onboardingCompleted == true
            return (ok ? 1.0 : 0.0, cap(language, ok ? "onboarding_ok" : "onboarding_need"))

        case .profileBioMinCharacters(let c):
            let len = (u?.bio ?? "").trimmingCharacters(in: .whitespacesAndNewlines).count
            return (clamp(Double(len) / Double(max(c, 1))), cap(language, "bio", min(len, c), c))

        case .maxDivesInSingleCalendarMonth(let need):
            let df = DateFormatter()
            df.dateFormat = "yyyy-MM"
            var by: [String: [DiveLog]] = [:]
            for log in logs { by[df.string(from: log.date), default: []].append(log) }
            let m = by.values.map(\.count).max() ?? 0
            return (clamp(Double(m) / Double(max(need, 1))), cap(language, "month", m, need))

        case .deepDiveCount(let minD, let count):
            let deep = logs.filter { $0.maxDepth >= minD }
            return (clamp(Double(deep.count) / Double(max(count, 1))), cap(language, "deep_count", deep.count, count, Int(minD)))

        case .averageMaxDepthWithMinDives(let minAvg, let minLogCount):
            let n = logs.count
            if n == 0 { return (0, cap(language, "avg_none", minLogCount)) }
            if n < minLogCount {
                return (clamp(Double(n) / Double(max(minLogCount, 1))), cap(language, "avg_need_logs", n, minLogCount, Int(minAvg)))
            }
            let sum = logs.map(\.maxDepth).reduce(0, +)
            let avg = sum / Double(n)
            let avgLabel = String(format: "%.1f", avg)
            if avg >= minAvg { return (1, cap(language, "avg_ok", avgLabel, Int(minAvg))) }
            return (clamp(avg / minAvg), cap(language, "avg_need", avgLabel, Int(minAvg)))

        case .nightDiveHeuristicCount(let need):
            let n = logs.filter { isNightDive($0) }.count
            return (clamp(Double(n) / Double(max(need, 1))), cap(language, "night", n, need))

        case .notesContainsWreck:
            let hit = logs.contains { containsWreckKeyword($0) }
            if hit { return (1, cap(language, "wreck_ok")) }
            return (0, cap(language, "wreck_need"))

        case .minDivesWithNonEmptyCurrentField(let n):
            let c = logs.filter { !($0.current?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true) }.count
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "current", c, n))

        case .minDivesWithNonEmptyBuddy(let n):
            let c = logs.filter { !($0.buddy?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true) }.count
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "buddy", c, n))

        case .minSameDiveSiteVisits(let need):
            var by: [String: [DiveLog]] = [:]
            for log in logs {
                guard let id = log.diveSiteId, !id.isEmpty else { continue }
                by[id, default: []].append(log)
            }
            let m = by.values.map(\.count).max() ?? 0
            if m == 0, !logs.isEmpty { return (0, cap(language, "same_site_none")) }
            return (clamp(Double(m) / Double(max(need, 1))), cap(language, "same_site", m, need))

        case .shortDiveMaxMinutes(let maxMin):
            let ok = logs.contains { $0.bottomTime > 0 && $0.bottomTime <= maxMin }
            return (ok ? 1.0 : 0.0, cap(language, ok ? "short_ok" : "short_need", maxMin))

        case .winterHemisphereDive:
            let cal = Calendar.current
            let ok = logs.contains { m in
                let mo = cal.component(.month, from: m.date)
                return mo == 12 || mo == 1 || mo == 2
            }
            return (ok ? 1.0 : 0.0, cap(language, ok ? "winter_ok" : "winter_need"))

        case .minPhotosInSingleDive(let n):
            let best = logs.map { $0.photos.count }.max() ?? 0
            return (clamp(Double(best) / Double(max(n, 1))), cap(language, "photos_one", best, n))

        case .notesMaxLengthInOneDive(let n):
            let best = logs.map { $0.notes.count }.max() ?? 0
            return (clamp(Double(best) / Double(max(n, 1))), cap(language, "notes_len", min(best, n), n))

        case .yearWithMinDiveCount(let need):
            let cal = Calendar.current
            var by: [Int: [DiveLog]] = [:]
            for log in logs { by[cal.component(.year, from: log.date), default: []].append(log) }
            let m = by.values.map(\.count).max() ?? 0
            return (clamp(Double(m) / Double(max(need, 1))), cap(language, "year", m, need))

        case .minFriends(let n):
            if !context.friendsCountReliable {
                return (nil, cap(language, "friends_unavailable"))
            }
            let c = context.friendsCount
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "friends", c, n))

        case .hasAnyDiveWithNonEmptyNotes:
            let hit = logs.contains { !$0.notes.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
            if hit { return (1, cap(language, "notes_ok")) }
            return (0, cap(language, "notes_need"))

        case .allDivesShallowMaxDepth(let maxD):
            let deep = logs.filter { $0.maxDepth > maxD }
            if !deep.isEmpty { return (0, cap(language, "shallow_over", Int(maxD))) }
            if logs.isEmpty { return (0, cap(language, "shallow_empty", Int(maxD))) }
            if logs.count < 10 { return (clamp(Double(logs.count) / 10.0), cap(language, "shallow_count", logs.count, Int(maxD))) }
            return (1, cap(language, "shallow_ok", Int(maxD)))

        case .minUniqueCountries(let n):
            let ids = Set(logs.compactMap { $0.country?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }.filter { !$0.isEmpty })
            let c = ids.count
            if c == 0, !logs.isEmpty {
                return (0, cap(language, "country_missing", n))
            }
            return (clamp(Double(c) / Double(max(n, 1))), cap(language, "countries", c, n))
        }
    }
}


private let achievementProgressPhrases: [String: [String: String]] = [
    "logs_unavailable": [
        "en": "Dive logs unavailable — pull to refresh",
        "ru": "Журнал недоступен — обновите",
        "es": "El cuaderno no está disponible. Desliza para actualizar.",
        "de": "Logbuch nicht verfügbar — zum Aktualisieren ziehen.",
        "fr": "Carnet indisponible — tirez pour actualiser.",
        "zh": "潜水日志不可用，下拉刷新。",
        "ar": "سجل الغوص غير متاح — اسحب للتحديث."
    ],
    "dives": [
        "en": "%1$d/%2$d dives",
        "ru": "%1$d/%2$d погр.",
        "es": "%1$d/%2$d inmersiones",
        "de": "%1$d/%2$d Tauchgänge",
        "fr": "%1$d/%2$d plongées",
        "zh": "%1$d/%2$d 次潜水",
        "ar": "%1$d/%2$d غوصات"
    ],
    "depth_empty": [
        "en": "0 m, need max ≥%1$d m",
        "ru": "0 м, макс. глубина ≥%1$d м",
        "es": "0 m, falta profundidad máxima ≥%1$d m",
        "de": "0 m, maximale Tiefe ≥%1$d m nötig",
        "fr": "0 m, profondeur max ≥%1$d m requise",
        "zh": "0 米，需要最大深度 ≥%1$d 米",
        "ar": "0 م، يلزم عمق أقصى ≥%1$d م"
    ],
    "depth_max": [
        "en": "max %1$d m / need %2$d m",
        "ru": "макс. %1$d м / ≥%2$d м",
        "es": "máx. %1$d m / hacen falta %2$d m",
        "de": "max. %1$d m / braucht %2$d m",
        "fr": "max %1$d m / il faut %2$d m",
        "zh": "最大 %1$d 米 / 需要 %2$d 米",
        "ar": "الأقصى %1$d م / المطلوب %2$d م"
    ],
    "bottom_one": [
        "en": "%1$d/%2$d min (one dive)",
        "ru": "%1$d/%2$d мин (лог)",
        "es": "%1$d/%2$d min (una inmersión)",
        "de": "%1$d/%2$d Min. (ein Tauchgang)",
        "fr": "%1$d/%2$d min (une plongée)",
        "zh": "%1$d/%2$d 分钟（一次）",
        "ar": "%1$d/%2$d د (غوصة واحدة)"
    ],
    "bottom_total": [
        "en": "%1$d/%2$d min on bottom",
        "ru": "%1$d/%2$d мин на дне",
        "es": "%1$d/%2$d min de fondo",
        "de": "%1$d/%2$d Min. Grundzeit",
        "fr": "%1$d/%2$d min de fond",
        "zh": "%1$d/%2$d 分钟水下",
        "ar": "%1$d/%2$d د في القاع"
    ],
    "sites_empty": [
        "en": "0/%1$d different sites (link a site to logs)",
        "ru": "0/%1$d — привяжите сайт к погр.",
        "es": "0/%1$d sitios distintos (vincula un sitio)",
        "de": "0/%1$d verschiedene Spots (Spot verknüpfen)",
        "fr": "0/%1$d sites différents (liez un site)",
        "zh": "0/%1$d 个不同潜点（请关联潜点）",
        "ar": "0/%1$d مواقع مختلفة (اربط موقعًا)"
    ],
    "sites_unset": [
        "en": "0/%1$d — set dive site on your logs",
        "ru": "0/%1$d — укажите дайв-сайт в логах",
        "es": "0/%1$d — indica el sitio en los registros",
        "de": "0/%1$d — Spot in den Logs angeben",
        "fr": "0/%1$d — indiquez le site dans les carnets",
        "zh": "0/%1$d — 请在日志里填写潜点",
        "ar": "0/%1$d — حدّد موقع الغوص في السجلات"
    ],
    "sites_count": [
        "en": "%1$d/%2$d different site IDs",
        "ru": "%1$d/%2$d id сайта",
        "es": "%1$d/%2$d sitios distintos",
        "de": "%1$d/%2$d verschiedene Spots",
        "fr": "%1$d/%2$d sites différents",
        "zh": "%1$d/%2$d 个不同潜点",
        "ar": "%1$d/%2$d مواقع مختلفة"
    ],
    "centers_unset": [
        "en": "0/%1$d different centers (link a center)",
        "ru": "0/%1$d центр. (id центра)",
        "es": "0/%1$d centros distintos (vincula un centro)",
        "de": "0/%1$d verschiedene Zentren (Zentrum verknüpfen)",
        "fr": "0/%1$d centres différents (liez un centre)",
        "zh": "0/%1$d 个不同潜店（请关联潜店）",
        "ar": "0/%1$d مراكز مختلفة (اربط مركزًا)"
    ],
    "centers_count": [
        "en": "%1$d/%2$d different center IDs",
        "ru": "%1$d/%2$d id дайв-центра",
        "es": "%1$d/%2$d centros distintos",
        "de": "%1$d/%2$d verschiedene Zentren",
        "fr": "%1$d/%2$d centres différents",
        "zh": "%1$d/%2$d 个不同潜店",
        "ar": "%1$d/%2$d مراكز مختلفة"
    ],
    "photos": [
        "en": "%1$d/%2$d with photos",
        "ru": "%1$d/%2$d с фото",
        "es": "%1$d/%2$d con fotos",
        "de": "%1$d/%2$d mit Fotos",
        "fr": "%1$d/%2$d avec photos",
        "zh": "%1$d/%2$d 次有照片",
        "ar": "%1$d/%2$d مع صور"
    ],
    "published": [
        "en": "%1$d/%2$d published to feed",
        "ru": "%1$d/%2$d публ. в ленту",
        "es": "%1$d/%2$d publicadas en el feed",
        "de": "%1$d/%2$d im Feed veröffentlicht",
        "fr": "%1$d/%2$d publiées dans le fil",
        "zh": "%1$d/%2$d 次已发布",
        "ar": "%1$d/%2$d منشورة في الخلاصة"
    ],
    "video": [
        "en": "%1$d/%2$d with video",
        "ru": "%1$d/%2$d с видео",
        "es": "%1$d/%2$d con vídeo",
        "de": "%1$d/%2$d mit Video",
        "fr": "%1$d/%2$d avec vidéo",
        "zh": "%1$d/%2$d 次有视频",
        "ar": "%1$d/%2$d مع فيديو"
    ],
    "species": [
        "en": "%1$d/%2$d different species (all logs)",
        "ru": "%1$d/%2$d уник. вид(ов)",
        "es": "%1$d/%2$d especies distintas",
        "de": "%1$d/%2$d verschiedene Arten",
        "fr": "%1$d/%2$d espèces différentes",
        "zh": "%1$d/%2$d 种不同鱼类",
        "ar": "%1$d/%2$d أنواع مختلفة"
    ],
    "species_one": [
        "en": "max %1$d in one / need %2$d",
        "ru": "до %1$d в одной / нужно %2$d",
        "es": "máx. %1$d en una / hacen falta %2$d",
        "de": "max. %1$d in einem / braucht %2$d",
        "fr": "max %1$d dans une / il faut %2$d",
        "zh": "单次最多 %1$d / 需要 %2$d",
        "ar": "الأقصى %1$d في واحدة / المطلوب %2$d"
    ],
    "vis_missing": [
        "en": "Log visibility (m) on a dive",
        "ru": "Добавьте видимость, м, в погр.",
        "es": "Anota la visibilidad (m) en una inmersión",
        "de": "Sichtweite (m) in einem Tauchgang eintragen",
        "fr": "Notez la visibilité (m) sur une plongée",
        "zh": "请在一次潜水中填写能见度（米）",
        "ar": "سجّل الرؤية (م) في غوصة"
    ],
    "vis_ok": [
        "en": "max %1$d m vis.",
        "ru": "видим. до %1$d м",
        "es": "visibilidad máx. %1$d m",
        "de": "Sicht max. %1$d m",
        "fr": "visibilité max %1$d m",
        "zh": "能见度最大 %1$d 米",
        "ar": "رؤية حتى %1$d م"
    ],
    "temp_missing": [
        "en": "Log water temperature (°C)",
        "ru": "Укажите темп. воды °C в логе",
        "es": "Anota la temperatura del agua (°C)",
        "de": "Wassertemperatur (°C) eintragen",
        "fr": "Notez la température de l’eau (°C)",
        "zh": "请填写水温（°C）",
        "ar": "سجّل حرارة الماء (°م)"
    ],
    "temp_cold_ok": [
        "en": "≤ %1$d°C",
        "ru": "≤ %1$d°C",
        "es": "≤ %1$d°C",
        "de": "≤ %1$d°C",
        "fr": "≤ %1$d°C",
        "zh": "≤ %1$d°C",
        "ar": "≤ %1$d°م"
    ],
    "temp_cold_need": [
        "en": "coldest %1$d°C, need ≤%2$d°C",
        "ru": "сам. хол. %1$d°C, нужно ≤%2$d°C",
        "es": "la más fría %1$d°C, hace falta ≤%2$d°C",
        "de": "kälteste %1$d°C, braucht ≤%2$d°C",
        "fr": "la plus froide %1$d°C, il faut ≤%2$d°C",
        "zh": "最低 %1$d°C，需要 ≤%2$d°C",
        "ar": "الأبرد %1$d°م، المطلوب ≤%2$d°م"
    ],
    "temp_warm_ok": [
        "en": "≥ %1$d°C",
        "ru": "≥ %1$d°C",
        "es": "≥ %1$d°C",
        "de": "≥ %1$d°C",
        "fr": "≥ %1$d°C",
        "zh": "≥ %1$d°C",
        "ar": "≥ %1$d°م"
    ],
    "temp_warm_need": [
        "en": "warmest %1$d°C / need ≥%2$d°C",
        "ru": "тёпл. %1$d°C / ≥ %2$d°C",
        "es": "la más cálida %1$d°C / hace falta ≥%2$d°C",
        "de": "wärmste %1$d°C / braucht ≥%2$d°C",
        "fr": "la plus chaude %1$d°C / il faut ≥%2$d°C",
        "zh": "最高 %1$d°C / 需要 ≥%2$d°C",
        "ar": "الأدفأ %1$d°م / المطلوب ≥%2$d°م"
    ],
    "username_ok": [
        "en": "Username set",
        "ru": "Ник задан",
        "es": "Nombre de usuario listo",
        "de": "Nutzername gesetzt",
        "fr": "Nom d’utilisateur défini",
        "zh": "用户名已设置",
        "ar": "اسم المستخدم جاهز"
    ],
    "username_need": [
        "en": "Set a unique @ handle in profile",
        "ru": "Укажите @ в профиле",
        "es": "Pon un @ único en el perfil",
        "de": "Lege einen eindeutigen @-Namen im Profil fest",
        "fr": "Choisissez un @ unique dans le profil",
        "zh": "请在资料里设置唯一的 @",
        "ar": "ضع @ فريدًا في الملف"
    ],
    "onboarding_ok": [
        "en": "Onboarding done",
        "ru": "Онбординг",
        "es": "Configuración hecha",
        "de": "Einrichtung fertig",
        "fr": "Configuration terminée",
        "zh": "资料设置已完成",
        "ar": "الإعداد اكتمل"
    ],
    "onboarding_need": [
        "en": "Complete diver onboarding",
        "ru": "Заверши настройку профиля",
        "es": "Completa la configuración del perfil",
        "de": "Schließe die Profileinrichtung ab",
        "fr": "Terminez la configuration du profil",
        "zh": "请完成潜水员资料设置",
        "ar": "أكمل إعداد ملف الغواص"
    ],
    "bio": [
        "en": "%1$d/%2$d characters in bio",
        "ru": "%1$d/%2$d симв. в «о себе»",
        "es": "%1$d/%2$d caracteres en la bio",
        "de": "%1$d/%2$d Zeichen in der Bio",
        "fr": "%1$d/%2$d caractères dans la bio",
        "zh": "简介 %1$d/%2$d 个字符",
        "ar": "%1$d/%2$d حرفًا في النبذة"
    ],
    "month": [
        "en": "best month: %1$d/%2$d dives",
        "ru": "лучш. месяц: %1$d/%2$d погр.",
        "es": "mejor mes: %1$d/%2$d inmersiones",
        "de": "bester Monat: %1$d/%2$d Tauchgänge",
        "fr": "meilleur mois : %1$d/%2$d plongées",
        "zh": "最好的月份：%1$d/%2$d 次",
        "ar": "أفضل شهر: %1$d/%2$d غوصات"
    ],
    "deep_count": [
        "en": "%1$d/%2$d dives at ≥%3$d m",
        "ru": "%1$d/%2$d погр. ≥%3$d м",
        "es": "%1$d/%2$d inmersiones a ≥%3$d m",
        "de": "%1$d/%2$d Tauchgänge ≥%3$d m",
        "fr": "%1$d/%2$d plongées à ≥%3$d m",
        "zh": "%1$d/%2$d 次深度 ≥%3$d 米",
        "ar": "%1$d/%2$d غوصات بعمق ≥%3$d م"
    ],
    "avg_none": [
        "en": "0/%1$d logs for average",
        "ru": "0/%1$d погр. для средн.",
        "es": "0/%1$d registros para la media",
        "de": "0/%1$d Logs für den Schnitt",
        "fr": "0/%1$d carnets pour la moyenne",
        "zh": "0/%1$d 条记录用于平均",
        "ar": "0/%1$d سجلات للمتوسط"
    ],
    "avg_need_logs": [
        "en": "%1$d/%2$d logs (then avg ≥ %3$d m)",
        "ru": "%1$d/%2$d погр. (потом ср. ≥ %3$d м)",
        "es": "%1$d/%2$d registros (luego media ≥ %3$d m)",
        "de": "%1$d/%2$d Logs (danach Schnitt ≥ %3$d m)",
        "fr": "%1$d/%2$d carnets (puis moyenne ≥ %3$d m)",
        "zh": "%1$d/%2$d 条（然后平均 ≥ %3$d 米）",
        "ar": "%1$d/%2$d سجلات (ثم متوسط ≥ %3$d م)"
    ],
    "avg_ok": [
        "en": "avg %1$@ m (≥ %2$d m)",
        "ru": "средн. %1$@ м",
        "es": "media %1$@ m (≥ %2$d m)",
        "de": "Schnitt %1$@ m (≥ %2$d m)",
        "fr": "moyenne %1$@ m (≥ %2$d m)",
        "zh": "平均 %1$@ 米（≥ %2$d 米）",
        "ar": "المتوسط %1$@ م (≥ %2$d م)"
    ],
    "avg_need": [
        "en": "avg %1$@ m / need ≥ %2$d m",
        "ru": "ср. %1$@ м / ≥ %2$d м",
        "es": "media %1$@ m / hace falta ≥ %2$d m",
        "de": "Schnitt %1$@ m / braucht ≥ %2$d m",
        "fr": "moyenne %1$@ m / il faut ≥ %2$d m",
        "zh": "平均 %1$@ 米 / 需要 ≥ %2$d 米",
        "ar": "المتوسط %1$@ م / المطلوب ≥ %2$d م"
    ],
    "night": [
        "en": "%1$d/%2$d night dives (time/notes)",
        "ru": "%1$d/%2$d «ночн.» (время/текст)",
        "es": "%1$d/%2$d inmersiones nocturnas",
        "de": "%1$d/%2$d Nachttauchgänge",
        "fr": "%1$d/%2$d plongées de nuit",
        "zh": "%1$d/%2$d 次夜潜",
        "ar": "%1$d/%2$d غوصات ليلية"
    ],
    "wreck_ok": [
        "en": "Keyword found in log",
        "ru": "Ключев. слов. в логе",
        "es": "Palabra clave encontrada",
        "de": "Stichwort im Log gefunden",
        "fr": "Mot-clé trouvé dans le carnet",
        "zh": "已在日志中找到关键词",
        "ar": "وُجدت الكلمة في السجل"
    ],
    "wreck_need": [
        "en": "Add wreck in notes or title",
        "ru": "Добав. wreck/врейк в лог, услов. или имя м.",
        "es": "Añade wreck o pecio en las notas o el título",
        "de": "Trag wreck oder Wrack in Notizen oder Titel ein",
        "fr": "Ajoutez wreck ou épave dans les notes ou le titre",
        "zh": "请在笔记或标题里写上 wreck 或沉船",
        "ar": "أضف wreck أو حطام في الملاحظات أو العنوان"
    ],
    "current": [
        "en": "%1$d/%2$d with current",
        "ru": "%1$d/%2$d с теч.",
        "es": "%1$d/%2$d con corriente",
        "de": "%1$d/%2$d mit Strömung",
        "fr": "%1$d/%2$d avec courant",
        "zh": "%1$d/%2$d 次有水流",
        "ar": "%1$d/%2$d مع تيار"
    ],
    "buddy": [
        "en": "%1$d/%2$d with buddy",
        "ru": "%1$d/%2$d с напарник.",
        "es": "%1$d/%2$d con compañero",
        "de": "%1$d/%2$d mit Buddy",
        "fr": "%1$d/%2$d avec binôme",
        "zh": "%1$d/%2$d 次有搭档",
        "ar": "%1$d/%2$d مع رفيق"
    ],
    "same_site_none": [
        "en": "Need the same site repeated",
        "ru": "Нужны повторы одного сайта",
        "es": "Hace falta repetir el mismo sitio",
        "de": "Derselbe Spot muss wiederholt werden",
        "fr": "Il faut répéter le même site",
        "zh": "需要重复同一个潜点",
        "ar": "يلزم تكرار الموقع نفسه"
    ],
    "same_site": [
        "en": "%1$d/%2$d at the same site",
        "ru": "%1$d/%2$d к тому же сайту",
        "es": "%1$d/%2$d en el mismo sitio",
        "de": "%1$d/%2$d am selben Spot",
        "fr": "%1$d/%2$d sur le même site",
        "zh": "%1$d/%2$d 次在同一潜点",
        "ar": "%1$d/%2$d في الموقع نفسه"
    ],
    "short_ok": [
        "en": "You have a ≤ %1$d min log",
        "ru": "Есть лог ≤ %1$d мин",
        "es": "Tienes un registro de ≤ %1$d min",
        "de": "Du hast einen Log ≤ %1$d Min.",
        "fr": "Vous avez un carnet ≤ %1$d min",
        "zh": "已有一条 ≤ %1$d 分钟的记录",
        "ar": "لديك سجل ≤ %1$d د"
    ],
    "short_need": [
        "en": "Add a log with bottom ≤ %1$d min",
        "ru": "Созд. погр. с временем на дне ≤ %1$d мин",
        "es": "Añade un registro con fondo ≤ %1$d min",
        "de": "Füge einen Log mit Grundzeit ≤ %1$d Min. hinzu",
        "fr": "Ajoutez un carnet avec fond ≤ %1$d min",
        "zh": "请添加一条水下时间 ≤ %1$d 分钟的记录",
        "ar": "أضف سجلًا بوقت قاع ≤ %1$d د"
    ],
    "winter_ok": [
        "en": "Dive in Dec / Jan / Feb",
        "ru": "Дек / янв / фев",
        "es": "Inmersión en dic / ene / feb",
        "de": "Tauchgang im Dez. / Jan. / Feb.",
        "fr": "Plongée en déc. / janv. / févr.",
        "zh": "十二月 / 一月 / 二月的潜水",
        "ar": "غوصة في ديسمبر / يناير / فبراير"
    ],
    "winter_need": [
        "en": "Log a dive in Dec, Jan, or Feb",
        "ru": "Сдел. погр. в дек, янв или февр.",
        "es": "Registra una inmersión en diciembre, enero o febrero",
        "de": "Trag einen Tauchgang im Dezember, Januar oder Februar ein",
        "fr": "Enregistrez une plongée en décembre, janvier ou février",
        "zh": "请记录十二月、一月或二月的潜水",
        "ar": "سجّل غوصة في ديسمبر أو يناير أو فبراير"
    ],
    "photos_one": [
        "en": "max %1$d in one / need %2$d photos",
        "ru": "макс. %1$d в одн. / нужно %2$d фото",
        "es": "máx. %1$d en una / hacen falta %2$d fotos",
        "de": "max. %1$d in einem / braucht %2$d Fotos",
        "fr": "max %1$d dans une / il faut %2$d photos",
        "zh": "单次最多 %1$d / 需要 %2$d 张照片",
        "ar": "الأقصى %1$d في واحدة / المطلوب %2$d صور"
    ],
    "notes_len": [
        "en": "longest notes: %1$d/%2$d chars",
        "ru": "сам. дл. notes: %1$d/%2$d с.",
        "es": "notas más largas: %1$d/%2$d caracteres",
        "de": "längste Notizen: %1$d/%2$d Zeichen",
        "fr": "notes les plus longues : %1$d/%2$d caractères",
        "zh": "最长笔记：%1$d/%2$d 个字符",
        "ar": "أطول ملاحظة: %1$d/%2$d حرفًا"
    ],
    "year": [
        "en": "best year: %1$d/%2$d logs",
        "ru": "лучш. год: %1$d/%2$d погр.",
        "es": "mejor año: %1$d/%2$d registros",
        "de": "bestes Jahr: %1$d/%2$d Logs",
        "fr": "meilleure année : %1$d/%2$d carnets",
        "zh": "最好的年份：%1$d/%2$d 条",
        "ar": "أفضل سنة: %1$d/%2$d سجلات"
    ],
    "friends_unavailable": [
        "en": "Friends unavailable — pull to refresh",
        "ru": "Друзья недоступны — обновите",
        "es": "Amigos no disponibles. Desliza para actualizar.",
        "de": "Freunde nicht verfügbar — zum Aktualisieren ziehen.",
        "fr": "Amis indisponibles — tirez pour actualiser.",
        "zh": "好友不可用，下拉刷新。",
        "ar": "الأصدقاء غير متاحين — اسحب للتحديث."
    ],
    "friends": [
        "en": "%1$d/%2$d in-app friends",
        "ru": "%1$d/%2$d друга(ей) в приложен.",
        "es": "%1$d/%2$d amigos en la app",
        "de": "%1$d/%2$d App-Freunde",
        "fr": "%1$d/%2$d amis dans l’app",
        "zh": "%1$d/%2$d 位应用好友",
        "ar": "%1$d/%2$d أصدقاء في التطبيق"
    ],
    "notes_ok": [
        "en": "You have notes in a log",
        "ru": "Заметка в погр. есть",
        "es": "Hay notas en un registro",
        "de": "Es gibt Notizen in einem Log",
        "fr": "Des notes sont dans un carnet",
        "zh": "已有一条带笔记的记录",
        "ar": "توجد ملاحظة في سجل"
    ],
    "notes_need": [
        "en": "Write a note in any dive",
        "ru": "Впиш. заметку в люб. погр.",
        "es": "Escribe una nota en cualquier inmersión",
        "de": "Schreibe eine Notiz in einem Tauchgang",
        "fr": "Écrivez une note dans une plongée",
        "zh": "请在任意一次潜水里写笔记",
        "ar": "اكتب ملاحظة في أي غوصة"
    ],
    "shallow_over": [
        "en": "Some logs exceed %1$d m (need all ≤ %1$d m)",
        "ru": "Есть погр. > %1$d м (нужны все ≤ %1$d м)",
        "es": "Algunos registros superan %1$d m (todos deben ser ≤ %1$d m)",
        "de": "Einige Logs sind tiefer als %1$d m (alle müssen ≤ %1$d m sein)",
        "fr": "Certains carnets dépassent %1$d m (tous doivent être ≤ %1$d m)",
        "zh": "有记录超过 %1$d 米（需要全部 ≤ %1$d 米）",
        "ar": "بعض السجلات أعمق من %1$d م (يلزم أن تكون كلها ≤ %1$d م)"
    ],
    "shallow_empty": [
        "en": "Need 10+ shallow logs (≤ %1$d m each)",
        "ru": "Нуж. 10+ погр. (каж. ≤ %1$d м)",
        "es": "Hacen falta 10+ registros poco profundos (≤ %1$d m cada uno)",
        "de": "10+ flache Logs nötig (jeder ≤ %1$d m)",
        "fr": "Il faut 10+ carnets peu profonds (≤ %1$d m chacun)",
        "zh": "需要 10 条以上浅水记录（每次 ≤ %1$d 米）",
        "ar": "يلزم 10 سجلات ضحلة أو أكثر (كل واحد ≤ %1$d م)"
    ],
    "shallow_count": [
        "en": "%1$d/10 shallow (≤ %2$d m) logs",
        "ru": "%1$d/10 мелк. (каж. ≤ %2$d м)",
        "es": "%1$d/10 poco profundos (≤ %2$d m)",
        "de": "%1$d/10 flach (jeder ≤ %2$d m)",
        "fr": "%1$d/10 peu profonds (≤ %2$d m)",
        "zh": "%1$d/10 条浅水（≤ %2$d 米）",
        "ar": "%1$d/10 ضحلة (≤ %2$d م)"
    ],
    "shallow_ok": [
        "en": "10+ shallow, all ≤ %1$d m",
        "ru": "10+ погр., все ≤ %1$d м",
        "es": "10+ poco profundos, todos ≤ %1$d m",
        "de": "10+ flach, alle ≤ %1$d m",
        "fr": "10+ peu profonds, tous ≤ %1$d m",
        "zh": "10 条以上浅水，全部 ≤ %1$d 米",
        "ar": "10+ ضحلة، كلها ≤ %1$d م"
    ],
    "country_missing": [
        "en": "0/%1$d — country missing (pick a dive site)",
        "ru": "0/%1$d — укажите страну/сайт",
        "es": "0/%1$d — falta el país (elige un sitio)",
        "de": "0/%1$d — Land fehlt (Spot wählen)",
        "fr": "0/%1$d — pays manquant (choisissez un site)",
        "zh": "0/%1$d — 缺少国家（请选择潜点）",
        "ar": "0/%1$d — الدولة ناقصة (اختر موقعًا)"
    ],
    "countries": [
        "en": "%1$d/%2$d countries",
        "ru": "%1$d/%2$d стран",
        "es": "%1$d/%2$d países",
        "de": "%1$d/%2$d Länder",
        "fr": "%1$d/%2$d pays",
        "zh": "%1$d/%2$d 个国家",
        "ar": "%1$d/%2$d دول"
    ],
]
