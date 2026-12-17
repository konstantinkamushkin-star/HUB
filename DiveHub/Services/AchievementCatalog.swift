//
//  AchievementCatalog.swift
//  DiveHub
//
//  Определения достижений (EN/RU) и правила разблокировки на основе логбука и профиля.
//

import Foundation

// MARK: - Правила

/// Условия вычисляются в `AchievementEngine` по `AchievementContext`.
enum AchievementRule: Equatable, Hashable {
    case minTotalDives(Int)
    case minMaxDepthEver(Double)
    case minSingleBottomMinutes(Int)
    case minTotalBottomMinutes(Int)
    case minUniqueDiveSites(Int)
    case minUniqueDiveCenters(Int)
    case minDivesWithAtLeastOnePhoto(Int)
    case minPublishedDives(Int)
    case minDivesWithVideo(Int)
    case minDistinctFishSpecies(Int)
    case minFishSpeciesInSingleDive(Int)
    case anyVisibilityAtLeast(Double)
    case anyWaterTempAtMost(Double)
    case anyWaterTempAtLeast(Double)
    case profileUsernameSet
    case profileOnboardingComplete
    case profileBioMinCharacters(Int)
    case maxDivesInSingleCalendarMonth(Int)
    case deepDiveCount(minDepthMeters: Double, count: Int)
    case averageMaxDepthWithMinDives(minAverage: Double, minLogCount: Int)
    case nightDiveHeuristicCount(Int)
    case notesContainsWreck
    case minDivesWithNonEmptyCurrentField(Int)
    case minDivesWithNonEmptyBuddy(Int)
    case minTotalBottomMinutesHuge(Int) // 100h etc.
    case minSameDiveSiteVisits(Int)
    case shortDiveMaxMinutes(Int) // "flash" dive
    case winterHemisphereDive
    case minPhotosInSingleDive(Int)
    case notesMaxLengthInOneDive(Int)
    case yearWithMinDiveCount(Int) // e.g. 8 dives in a calendar year
    case minFriends(Int)
    case hasAnyDiveWithNonEmptyNotes
    case allDivesShallowMaxDepth(Double) // "snorkel style" many shallow dives
    case minUniqueCountries(Int)
}

struct AchievementDefinition: Identifiable, Hashable {
    let id: String
    let titleEN: String
    let titleRU: String
    let descriptionEN: String
    let descriptionRU: String
    let iconName: String
    let rule: AchievementRule
}

enum AchievementCatalog {
    static let all: [AchievementDefinition] = [
        // Количество погружений
        .init(id: "ach.dives.1", titleEN: "First Splash", titleRU: "Первый всплеск", descriptionEN: "Log your first dive.", descriptionRU: "Добавьте первую запись в логбук.", iconName: "drop.fill", rule: .minTotalDives(1)),
        .init(id: "ach.dives.5", titleEN: "Getting Hooked", titleRU: "Зацепило", descriptionEN: "Log 5 dives.", descriptionRU: "5 записей в логбуке.", iconName: "5.circle.fill", rule: .minTotalDives(5)),
        .init(id: "ach.dives.10", titleEN: "Double Digits", titleRU: "Двузначные", descriptionEN: "Log 10 dives.", descriptionRU: "10 погружений в логе.", iconName: "10.circle.fill", rule: .minTotalDives(10)),
        .init(id: "ach.dives.25", titleEN: "Quarter Century", titleRU: "Четверть века", descriptionEN: "Log 25 dives.", descriptionRU: "25 погружений.", iconName: "25.square.fill", rule: .minTotalDives(25)),
        .init(id: "ach.dives.50", titleEN: "Half Hundred", titleRU: "Полсотни", descriptionEN: "Log 50 dives.", descriptionRU: "50 погружений в логбуке.", iconName: "50.circle.fill", rule: .minTotalDives(50)),
        .init(id: "ach.dives.100", titleEN: "Century Club", titleRU: "Сотня", descriptionEN: "Log 100 dives.", descriptionRU: "100 погружений.", iconName: "100.circle.fill", rule: .minTotalDives(100)),
        .init(id: "ach.dives.200", titleEN: "Deep Catalog", titleRU: "Каталог", descriptionEN: "Log 200 dives.", descriptionRU: "200 записей в логе.", iconName: "book.closed.fill", rule: .minTotalDives(200)),
        // Глубина (м)
        .init(id: "ach.depth.12", titleEN: "Deeper than Snorkel", titleRU: "Ниже сноркла", descriptionEN: "Log a dive to at least 12m.", descriptionRU: "Погружение глубиной ≥ 12м.", iconName: "arrow.down.to.line", rule: .minMaxDepthEver(12)),
        .init(id: "ach.depth.18", titleEN: "Open Water Depth", titleRU: "OW глубина", descriptionEN: "Log a dive to at least 18m.", descriptionRU: "≥ 18м в логе.", iconName: "arrow.down", rule: .minMaxDepthEver(18)),
        .init(id: "ach.depth.30", titleEN: "Deep 30", titleRU: "Глубина 30", descriptionEN: "Log a dive to at least 30m.", descriptionRU: "Погружение глубиной ≥ 30м.", iconName: "arrow.down.circle", rule: .minMaxDepthEver(30)),
        .init(id: "ach.depth.40", titleEN: "40 Meter Club", titleRU: "40 метров", descriptionEN: "Log a dive to at least 40m.", descriptionRU: "≥ 40м.", iconName: "arrow.down.circle.fill", rule: .minMaxDepthEver(40)),
        .init(id: "ach.depth.50", titleEN: "Fifty Meters", titleRU: "Пятьдесят метров", descriptionEN: "Log a dive to at least 50m.", descriptionRU: "≥ 50м (тех/OC).", iconName: "diamond.fill", rule: .minMaxDepthEver(50)),
        .init(id: "ach.depth.60", titleEN: "Sixty Below", titleRU: "60 метров", descriptionEN: "Log a dive to at least 60m.", descriptionRU: "≥ 60м.", iconName: "triangle.fill", rule: .minMaxDepthEver(60)),
        // Время
        .init(id: "ach.btm.45", titleEN: "Long Run", titleRU: "Долгое погружение", descriptionEN: "One dive with bottom time ≥ 45 minutes.", descriptionRU: "Время погружения ≥ 45 мин (один лог).", iconName: "timer", rule: .minSingleBottomMinutes(45)),
        .init(id: "ach.btm.60", titleEN: "Hour Power", titleRU: "Сила часа", descriptionEN: "One dive with bottom time ≥ 60 minutes.", descriptionRU: "Время погружения ≥ 60 мин (один лог).", iconName: "hourglass", rule: .minSingleBottomMinutes(60)),
        .init(id: "ach.btm.90", titleEN: "Iron Lungs", titleRU: "Дыхание железа", descriptionEN: "One dive with bottom time ≥ 90 minutes.", descriptionRU: "Погружение ≥ 90 мин (один лог).", iconName: "lungs.fill", rule: .minSingleBottomMinutes(90)),
        .init(id: "ach.tbt.500", titleEN: "500 Bottom Minutes", titleRU: "500 минут", descriptionEN: "Total bottom time of at least 500 min.", descriptionRU: "Суммарно ≥ 500 минут на дне.", iconName: "clock.badge", rule: .minTotalBottomMinutes(500)),
        .init(id: "ach.tbt.3000", titleEN: "3k Minutes", titleRU: "3000 минут", descriptionEN: "Total bottom time of at least 3,000 min.", descriptionRU: "Суммарно ≥ 3000 мин на дне.", iconName: "clock.arrow.circlepath", rule: .minTotalBottomMinutes(3000)),
        .init(id: "ach.tbt.6000", titleEN: "Hundred Hour Bottom", titleRU: "100 часов на дне", descriptionEN: "Total bottom time of at least 6,000 min (100h).", descriptionRU: "Суммарно ≥ 6000 мин (100 ч).", iconName: "clock.badge.checkmark", rule: .minTotalBottomMinutesHuge(6000)),
        // Места и центры
        .init(id: "ach.sites.3", titleEN: "Site Collector", titleRU: "Сбор сайтов", descriptionEN: "Dive at 3 different sites (by site id).", descriptionRU: "3 разных дайв-сайта (по id).", iconName: "mappin.and.ellipse", rule: .minUniqueDiveSites(3)),
        .init(id: "ach.sites.10", titleEN: "Wanderer", titleRU: "Путник", descriptionEN: "Dive at 10 different sites.", descriptionRU: "10 разных дайв-сайтов.", iconName: "map", rule: .minUniqueDiveSites(10)),
        .init(id: "ach.sites.25", titleEN: "Globe Trotter", titleRU: "Турист", descriptionEN: "Dive at 25 different sites.", descriptionRU: "25 уникальных сайтов.", iconName: "globe", rule: .minUniqueDiveSites(25)),
        .init(id: "ach.sites.50", titleEN: "Fifty Spots", titleRU: "Пятьдесят точек", descriptionEN: "Dive at 50 different sites.", descriptionRU: "50 уникальных дайв-сайтов.", iconName: "globe.europe.africa.fill", rule: .minUniqueDiveSites(50)),
        .init(id: "ach.centers.2", titleEN: "Multi-Center", titleRU: "Два центра", descriptionEN: "Dives with at least 2 different center IDs.", descriptionRU: "Погружения из ≥ 2 дайв-центров.", iconName: "building.2", rule: .minUniqueDiveCenters(2)),
        .init(id: "ach.centers.4", titleEN: "Center Hopper", titleRU: "Четыре центра", descriptionEN: "Dives with at least 4 different center IDs.", descriptionRU: "≥ 4 дайв-центра в логе.", iconName: "building.2.crop.circle", rule: .minUniqueDiveCenters(4)),
        .init(id: "ach.same_site.5", titleEN: "Favourite Home Reef", titleRU: "Риф дома", descriptionEN: "Log 5+ dives at the same site.", descriptionRU: "5+ погружений в одной точке (тот же id).", iconName: "house.and.flag", rule: .minSameDiveSiteVisits(5)),
        // Медиа, рыба, публикации
        .init(id: "ach.photo.1", titleEN: "Proof of Dive", titleRU: "Снимок", descriptionEN: "Attach a photo to a dive log.", descriptionRU: "Прикрепить фото к погружению.", iconName: "photo", rule: .minDivesWithAtLeastOnePhoto(1)),
        .init(id: "ach.photo.10d", titleEN: "Album Builder", titleRU: "Создатель альбома", descriptionEN: "10 dives with at least one photo each.", descriptionRU: "10 погружений, у каждого ≥ 1 фото.", iconName: "photo.on.rectangle", rule: .minDivesWithAtLeastOnePhoto(10)),
        .init(id: "ach.photo.5one", titleEN: "Shutter Bursts", titleRU: "Серия кадров", descriptionEN: "One dive with 5+ photos in the log.", descriptionRU: "Одно погружение, у которого ≥5 фото.", iconName: "camera.fill", rule: .minPhotosInSingleDive(5)),
        .init(id: "ach.video.1", titleEN: "Moving Memories", titleRU: "Кино", descriptionEN: "Log a dive with at least one video.", descriptionRU: "Погружение с видео (список не пустой).", iconName: "video.fill", rule: .minDivesWithVideo(1)),
        .init(id: "ach.published.1", titleEN: "First Share", titleRU: "Первый пост", descriptionEN: "Publish a dive to the feed.", descriptionRU: "Опубликуйте погружение в ленте.", iconName: "square.and.arrow.up", rule: .minPublishedDives(1)),
        .init(id: "ach.published.10", titleEN: "Social Butterfly", titleRU: "Соцсети", descriptionEN: "Publish 10 dives to the feed.", descriptionRU: "Опубликуйте 10 погружений в ленте.", iconName: "antenna.radiowaves.left.and.right", rule: .minPublishedDives(10)),
        .init(id: "ach.fish.1", titleEN: "Checklist", titleRU: "Список", descriptionEN: "List at least one fish species in a log.", descriptionRU: "В логе указан вид рыб.", iconName: "fish", rule: .minDistinctFishSpecies(1)),
        .init(id: "ach.fish.5", titleEN: "Ichthyology Kickoff", titleRU: "Погружение в ихтио", descriptionEN: "5+ different species across your logs.", descriptionRU: "≥5 разных видов по всем логам.", iconName: "leaf", rule: .minDistinctFishSpecies(5)),
        .init(id: "ach.fish.15", titleEN: "Field Guide", titleRU: "Определитель", descriptionEN: "15+ different fish species in logs.", descriptionRU: "15+ уникальных видов.", iconName: "book", rule: .minDistinctFishSpecies(15)),
        .init(id: "ach.fish.3in1", titleEN: "Biodiversity in One", titleRU: "3 в одном", descriptionEN: "One log lists 3+ species at once.", descriptionRU: "В одной записи 3+ вида.", iconName: "aqi.medium", rule: .minFishSpeciesInSingleDive(3)),
        // Условия среды
        .init(id: "ach.vis.30", titleEN: "Glass Water", titleRU: "Прозрачно", descriptionEN: "A dive with visibility at least 30m (if recorded).", descriptionRU: "Видимость в логе ≥ 30м (если указана).", iconName: "eye", rule: .anyVisibilityAtLeast(30)),
        .init(id: "ach.cold.12", titleEN: "Chilly Dip", titleRU: "Прохладно", descriptionEN: "A dive in water 12°C or colder (if temp logged).", descriptionRU: "Темп. воды в логе ≤ 12°C (если указана).", iconName: "snowflake", rule: .anyWaterTempAtMost(12)),
        .init(id: "ach.cold.6", titleEN: "Icebox", titleRU: "Морозилка", descriptionEN: "Water 6°C or below (if logged).", descriptionRU: "Темп. ≤ 6°C (если указана).", iconName: "thermometer.snowflake", rule: .anyWaterTempAtMost(6)),
        .init(id: "ach.warm.28", titleEN: "Tropical Vibes", titleRU: "Тёплое", descriptionEN: "A dive in water 28°C or warmer (if logged).", descriptionRU: "Вода в логе ≥ 28°C (если указана).", iconName: "sun.max.fill", rule: .anyWaterTempAtLeast(28)),
        .init(id: "ach.winter", titleEN: "Winter Line", titleRU: "Зимняя", descriptionEN: "A log dated in Dec, Jan, or Feb.", descriptionRU: "Погружение (дата) в дек, янв, фев.", iconName: "thermometer.low", rule: .winterHemisphereDive),
        // Профиль
        .init(id: "ach.prof.username", titleEN: "Handle", titleRU: "Ник", descriptionEN: "Set a public username in your profile.", descriptionRU: "Укажите уникальный @ник в профиле.", iconName: "at", rule: .profileUsernameSet),
        .init(id: "ach.prof.onboarding", titleEN: "Onboarded", titleRU: "Профиль заполнен", descriptionEN: "Complete the diver profile onboarding once.", descriptionRU: "Пройдите настройку профиля (onboarding).", iconName: "checkmark.seal", rule: .profileOnboardingComplete),
        .init(id: "ach.prof.bio", titleEN: "Storyteller", titleRU: "Рассказчик", descriptionEN: "Write a 40+ character bio in account settings.", descriptionRU: "Био в аккаунте 40+ символов (про себя).", iconName: "text.alignleft", rule: .profileBioMinCharacters(40)),
        // Интенсивность, техника
        .init(id: "ach.month.4", titleEN: "Productive Month", titleRU: "Плодотворный месяц", descriptionEN: "4+ logs in a single calendar month.", descriptionRU: "4+ погружения за один календарный месяц.", iconName: "calendar", rule: .maxDivesInSingleCalendarMonth(4)),
        .init(id: "ach.month.8", titleEN: "Dive-Heavy Month", titleRU: "8 в месяц", descriptionEN: "8+ logs in a single month.", descriptionRU: "8+ погружений в одном календарном месяце.", iconName: "calendar.badge.clock", rule: .maxDivesInSingleCalendarMonth(8)),
        .init(id: "ach.year.12", titleEN: "Year in Review", titleRU: "8 за год", descriptionEN: "How to: log at least 8 dives in one calendar year (any year counts).", descriptionRU: "Как получить: не меньше 8 погружений за один календарный год (год не важен).", iconName: "calendar.badge.exclamationmark", rule: .yearWithMinDiveCount(8)),
        .init(id: "ach.deep5x30", titleEN: "Recreational Max", titleRU: "5× 30", descriptionEN: "5 dives logged with max depth at least 30m.", descriptionRU: "5 погружений, у каждого maxDepth ≥ 30м в логе.", iconName: "arrow.triangle.2.circlepath", rule: .deepDiveCount(minDepthMeters: 30, count: 5)),
        .init(id: "ach.avgdepth", titleEN: "Consistently Down", titleRU: "Средняя вниз", descriptionEN: "10+ logs with average max depth of all dives at least 20m.", descriptionRU: "≥10 погр., средн. max глубина по логу ≥ 20м.", iconName: "water.waves", rule: .averageMaxDepthWithMinDives(minAverage: 20, minLogCount: 10)),
        .init(id: "ach.night.3", titleEN: "Night Trilogy", titleRU: "Ночная тройка", descriptionEN: "3 dives logged as “night” (time or “night” in notes).", descriptionRU: "3 “ночных” погруж. (время/ночь в заметках).", iconName: "moon.stars.fill", rule: .nightDiveHeuristicCount(3)),
        .init(id: "ach.wreck", titleEN: "Wreck Hunter", titleRU: "Охотник", descriptionEN: "Notes/conditions/title mention a wreck (keyword).", descriptionRU: "В логе есть “wreck/врейк” в примечаниях.", iconName: "sailboat", rule: .notesContainsWreck),
        .init(id: "ach.current.5", titleEN: "Drift Lover", titleRU: "Течение", descriptionEN: "5+ dives with a non-empty current field.", descriptionRU: "5+ погр., в поле течения есть текст (current).", iconName: "wind", rule: .minDivesWithNonEmptyCurrentField(5)),
        .init(id: "ach.buddy.10", titleEN: "Buddy Pro", titleRU: "С напарником", descriptionEN: "10+ dives with buddy name filled.", descriptionRU: "10+ погр. с непустым «напарником» (buddy).", iconName: "person.2.fill", rule: .minDivesWithNonEmptyBuddy(10)),
        .init(id: "ach.short.15", titleEN: "Sprint Dive", titleRU: "Спринт", descriptionEN: "A very short log (≤ 15 min bottom).", descriptionRU: "Погр. в логе с временем погр. ≤ 15 мин (однократно).", iconName: "hare.fill", rule: .shortDiveMaxMinutes(15)),
        .init(id: "ach.notes.500", titleEN: "Essay in the Log", titleRU: "Эссе", descriptionEN: "One log with notes 500+ characters long.", descriptionRU: "В одной записи поле “заметки” 500+ симв.", iconName: "doc.richtext", rule: .notesMaxLengthInOneDive(500)),
        .init(id: "ach.notes.any", titleEN: "Journaling", titleRU: "Журнал", descriptionEN: "You noted something for at least one dive (notes non-empty).", descriptionRU: "Краткие заметки: хотя бы погр. с непуст. notes.", iconName: "note.text", rule: .hasAnyDiveWithNonEmptyNotes),
        // Соц / мелкое
        .init(id: "ach.friend.1", titleEN: "Fins Together", titleRU: "С друзьями", descriptionEN: "Add at least 1 app friend (friends list).", descriptionRU: "≥ 1 друга в подводном приложении.", iconName: "hand.wave", rule: .minFriends(1)),
        .init(id: "ach.friend.5", titleEN: "Pod", titleRU: "Стая", descriptionEN: "5+ app friends (friends list).", descriptionRU: "≥5 друзей (список друзей).", iconName: "person.3.fill", rule: .minFriends(5)),
        // Style
        .init(id: "ach.shallow.5", titleEN: "Mermaid", titleRU: "Русалка", descriptionEN: "10+ logs all with max depth ≤ 12m (snorkel-ish).", descriptionRU: "10+ погр., max глуб. у каждого ≤ 12м.", iconName: "figure.pool.swim", rule: .allDivesShallowMaxDepth(12)),
        // Countries
        .init(id: "ach.countries.3", titleEN: "Three Flags", titleRU: "Три флага", descriptionEN: "Log dives in at least 3 different countries (country on the dive or linked site).", descriptionRU: "Погружения минимум в 3 разных странах (поле country в логе или у сайта).", iconName: "globe.asia.australia.fill", rule: .minUniqueCountries(3)),
    ]
}


private let achievementExtraCopy: [String: [String: (title: String, description: String)]] = [
    "es": [
        "ach.dives.1": (title: "Primer chapuzón", description: "Registra tu primera inmersión."),
        "ach.dives.5": (title: "Enganchado", description: "Registra 5 inmersiones."),
        "ach.dives.10": (title: "Dos cifras", description: "Registra 10 inmersiones."),
        "ach.dives.25": (title: "Un cuarto de centenar", description: "Registra 25 inmersiones."),
        "ach.dives.50": (title: "Medio centenar", description: "Registra 50 inmersiones."),
        "ach.dives.100": (title: "Club del centenar", description: "Registra 100 inmersiones."),
        "ach.dives.200": (title: "Catálogo profundo", description: "Registra 200 inmersiones."),
        "ach.depth.12": (title: "Más hondo que el esnórquel", description: "Registra una inmersión de al menos 12 m."),
        "ach.depth.18": (title: "Profundidad de aguas abiertas", description: "Registra una inmersión de al menos 18 m."),
        "ach.depth.30": (title: "Treinta metros", description: "Registra una inmersión de al menos 30 m."),
        "ach.depth.40": (title: "Club de los 40 metros", description: "Registra una inmersión de al menos 40 m."),
        "ach.depth.50": (title: "Cincuenta metros", description: "Registra una inmersión de al menos 50 m."),
        "ach.depth.60": (title: "Sesenta metros", description: "Registra una inmersión de al menos 60 m."),
        "ach.btm.45": (title: "Tramo largo", description: "Una inmersión con al menos 45 minutos de fondo."),
        "ach.btm.60": (title: "Hora completa", description: "Una inmersión con al menos 60 minutos de fondo."),
        "ach.btm.90": (title: "Pulmones de hierro", description: "Una inmersión con al menos 90 minutos de fondo."),
        "ach.tbt.500": (title: "500 minutos de fondo", description: "Tiempo de fondo total de al menos 500 min."),
        "ach.tbt.3000": (title: "3000 minutos", description: "Tiempo de fondo total de al menos 3000 min."),
        "ach.tbt.6000": (title: "Cien horas de fondo", description: "Tiempo de fondo total de al menos 6000 min (100 h)."),
        "ach.sites.3": (title: "Coleccionista de sitios", description: "Bucea en 3 sitios distintos."),
        "ach.sites.10": (title: "Viajero", description: "Bucea en 10 sitios distintos."),
        "ach.sites.25": (title: "Trotamundos", description: "Bucea en 25 sitios distintos."),
        "ach.sites.50": (title: "Cincuenta sitios", description: "Bucea en 50 sitios distintos."),
        "ach.centers.2": (title: "Varios centros", description: "Inmersiones en al menos 2 centros distintos."),
        "ach.centers.4": (title: "De centro en centro", description: "Inmersiones en al menos 4 centros distintos."),
        "ach.same_site.5": (title: "Arrecife de casa", description: "Registra 5 o más inmersiones en el mismo sitio."),
        "ach.photo.1": (title: "Prueba del buceo", description: "Adjunta una foto a un registro."),
        "ach.photo.10d": (title: "Álbum", description: "10 inmersiones con al menos una foto cada una."),
        "ach.photo.5one": (title: "Ráfaga", description: "Una inmersión con 5 o más fotos."),
        "ach.video.1": (title: "Recuerdos en movimiento", description: "Registra una inmersión con al menos un vídeo."),
        "ach.published.1": (title: "Primer compartido", description: "Publica una inmersión en el feed."),
        "ach.published.10": (title: "Mariposa social", description: "Publica 10 inmersiones en el feed."),
        "ach.fish.1": (title: "Lista", description: "Anota al menos una especie de pez."),
        "ach.fish.5": (title: "Inicio de ictiología", description: "5 o más especies distintas en tus registros."),
        "ach.fish.15": (title: "Guía de campo", description: "15 o más especies de peces distintas."),
        "ach.fish.3in1": (title: "Biodiversidad en una", description: "Un registro con 3 o más especies a la vez."),
        "ach.vis.30": (title: "Agua de cristal", description: "Una inmersión con visibilidad de al menos 30 m, si está anotada."),
        "ach.cold.12": (title: "Chapuzón fresco", description: "Una inmersión en agua de 12 °C o menos, si la temperatura está anotada."),
        "ach.cold.6": (title: "Nevera", description: "Agua de 6 °C o menos, si está anotada."),
        "ach.warm.28": (title: "Ambiente tropical", description: "Una inmersión en agua de 28 °C o más, si está anotada."),
        "ach.winter": (title: "Línea de invierno", description: "Un registro con fecha en diciembre, enero o febrero."),
        "ach.prof.username": (title: "Usuario", description: "Pon un nombre de usuario público en el perfil."),
        "ach.prof.onboarding": (title: "Perfil listo", description: "Completa la configuración del perfil de buceador."),
        "ach.prof.bio": (title: "Narrador", description: "Escribe una biografía de 40 caracteres o más."),
        "ach.month.4": (title: "Mes productivo", description: "4 o más registros en un mismo mes."),
        "ach.month.8": (title: "Mes intenso", description: "8 o más registros en un mismo mes."),
        "ach.year.12": (title: "El año en resumen", description: "Registra al menos 8 inmersiones en un año natural."),
        "ach.deep5x30": (title: "Máximo recreativo", description: "5 inmersiones con profundidad máxima de al menos 30 m."),
        "ach.avgdepth": (title: "Siempre abajo", description: "10 o más registros con profundidad máxima media de al menos 20 m."),
        "ach.night.3": (title: "Trilogía nocturna", description: "3 inmersiones nocturnas: hora de noche o la palabra night en las notas."),
        "ach.wreck": (title: "Cazador de pecios", description: "Las notas, las condiciones o el título mencionan un pecio (wreck)."),
        "ach.current.5": (title: "Amante de la deriva", description: "5 o más inmersiones con el campo de corriente relleno."),
        "ach.buddy.10": (title: "Compañero experto", description: "10 o más inmersiones con el nombre del compañero."),
        "ach.short.15": (title: "Inmersión sprint", description: "Un registro muy corto: 15 min de fondo o menos."),
        "ach.notes.500": (title: "Ensayo en el registro", description: "Un registro con notas de 500 caracteres o más."),
        "ach.notes.any": (title: "Diario", description: "Escribe una nota en al menos una inmersión."),
        "ach.friend.1": (title: "Aletas juntas", description: "Añade al menos 1 amigo en la app."),
        "ach.friend.5": (title: "Grupo", description: "5 o más amigos en la app."),
        "ach.shallow.5": (title: "Sirena", description: "10 o más registros, todos con profundidad máxima de 12 m o menos."),
        "ach.countries.3": (title: "Tres banderas", description: "Registra inmersiones en al menos 3 países distintos.")
    ],
    "de": [
        "ach.dives.1": (title: "Erster Sprung", description: "Trag deinen ersten Tauchgang ein."),
        "ach.dives.5": (title: "Hängengeblieben", description: "Trag 5 Tauchgänge ein."),
        "ach.dives.10": (title: "Zweistellig", description: "Trag 10 Tauchgänge ein."),
        "ach.dives.25": (title: "Vierteljahrhundert", description: "Trag 25 Tauchgänge ein."),
        "ach.dives.50": (title: "Fünfzig", description: "Trag 50 Tauchgänge ein."),
        "ach.dives.100": (title: "Hunderterclub", description: "Trag 100 Tauchgänge ein."),
        "ach.dives.200": (title: "Tiefer Katalog", description: "Trag 200 Tauchgänge ein."),
        "ach.depth.12": (title: "Tiefer als Schnorcheln", description: "Trag einen Tauchgang von mindestens 12 m ein."),
        "ach.depth.18": (title: "Open-Water-Tiefe", description: "Trag einen Tauchgang von mindestens 18 m ein."),
        "ach.depth.30": (title: "Tiefe 30", description: "Trag einen Tauchgang von mindestens 30 m ein."),
        "ach.depth.40": (title: "40-Meter-Club", description: "Trag einen Tauchgang von mindestens 40 m ein."),
        "ach.depth.50": (title: "Fünfzig Meter", description: "Trag einen Tauchgang von mindestens 50 m ein."),
        "ach.depth.60": (title: "Sechzig Meter", description: "Trag einen Tauchgang von mindestens 60 m ein."),
        "ach.btm.45": (title: "Langer Lauf", description: "Ein Tauchgang mit mindestens 45 Minuten Grundzeit."),
        "ach.btm.60": (title: "Volle Stunde", description: "Ein Tauchgang mit mindestens 60 Minuten Grundzeit."),
        "ach.btm.90": (title: "Eiserne Lungen", description: "Ein Tauchgang mit mindestens 90 Minuten Grundzeit."),
        "ach.tbt.500": (title: "500 Grundminuten", description: "Gesamte Grundzeit von mindestens 500 Min."),
        "ach.tbt.3000": (title: "3000 Minuten", description: "Gesamte Grundzeit von mindestens 3000 Min."),
        "ach.tbt.6000": (title: "Hundert Stunden Grundzeit", description: "Gesamte Grundzeit von mindestens 6000 Min. (100 h)."),
        "ach.sites.3": (title: "Sammler", description: "Tauche an 3 verschiedenen Spots."),
        "ach.sites.10": (title: "Wanderer", description: "Tauche an 10 verschiedenen Spots."),
        "ach.sites.25": (title: "Weltenbummler", description: "Tauche an 25 verschiedenen Spots."),
        "ach.sites.50": (title: "Fünfzig Spots", description: "Tauche an 50 verschiedenen Spots."),
        "ach.centers.2": (title: "Mehrere Zentren", description: "Tauchgänge mit mindestens 2 verschiedenen Zentren."),
        "ach.centers.4": (title: "Von Zentrum zu Zentrum", description: "Tauchgänge mit mindestens 4 verschiedenen Zentren."),
        "ach.same_site.5": (title: "Hausriff", description: "Trag 5 oder mehr Tauchgänge am selben Spot ein."),
        "ach.photo.1": (title: "Beweis", description: "Hänge ein Foto an einen Tauchgang."),
        "ach.photo.10d": (title: "Album", description: "10 Tauchgänge mit jeweils mindestens einem Foto."),
        "ach.photo.5one": (title: "Serienbilder", description: "Ein Tauchgang mit 5 oder mehr Fotos."),
        "ach.video.1": (title: "Bewegte Erinnerungen", description: "Trag einen Tauchgang mit mindestens einem Video ein."),
        "ach.published.1": (title: "Erstes Teilen", description: "Veröffentliche einen Tauchgang im Feed."),
        "ach.published.10": (title: "Gesellig", description: "Veröffentliche 10 Tauchgänge im Feed."),
        "ach.fish.1": (title: "Liste", description: "Trag mindestens eine Fischart ein."),
        "ach.fish.5": (title: "Einstieg in die Fischkunde", description: "5 oder mehr verschiedene Arten in deinen Logs."),
        "ach.fish.15": (title: "Feldführer", description: "15 oder mehr verschiedene Fischarten."),
        "ach.fish.3in1": (title: "Vielfalt in einem", description: "Ein Log mit 3 oder mehr Arten auf einmal."),
        "ach.vis.30": (title: "Glasklares Wasser", description: "Ein Tauchgang mit Sicht von mindestens 30 m, falls eingetragen."),
        "ach.cold.12": (title: "Kühle Runde", description: "Ein Tauchgang in Wasser von 12 °C oder kälter, falls die Temperatur eingetragen ist."),
        "ach.cold.6": (title: "Eisfach", description: "Wasser von 6 °C oder kälter, falls eingetragen."),
        "ach.warm.28": (title: "Tropen", description: "Ein Tauchgang in Wasser von 28 °C oder wärmer, falls eingetragen."),
        "ach.winter": (title: "Winterlinie", description: "Ein Log mit Datum im Dezember, Januar oder Februar."),
        "ach.prof.username": (title: "Nutzername", description: "Lege einen öffentlichen Nutzernamen im Profil fest."),
        "ach.prof.onboarding": (title: "Profil fertig", description: "Schließe die Profileinrichtung einmal ab."),
        "ach.prof.bio": (title: "Erzähler", description: "Schreibe eine Bio mit 40 oder mehr Zeichen."),
        "ach.month.4": (title: "Produktiver Monat", description: "4 oder mehr Logs in einem Kalendermonat."),
        "ach.month.8": (title: "Voller Monat", description: "8 oder mehr Logs in einem Monat."),
        "ach.year.12": (title: "Jahr im Rückblick", description: "Trag mindestens 8 Tauchgänge in einem Kalenderjahr ein."),
        "ach.deep5x30": (title: "Freizeitmaximum", description: "5 Tauchgänge mit Maximaltiefe von mindestens 30 m."),
        "ach.avgdepth": (title: "Stetig tief", description: "10 oder mehr Logs mit mittlerer Maximaltiefe von mindestens 20 m."),
        "ach.night.3": (title: "Nachttrilogie", description: "3 Nachttauchgänge: Nachtzeit oder das Wort night in den Notizen."),
        "ach.wreck": (title: "Wrackjäger", description: "Notizen, Bedingungen oder Titel erwähnen ein Wrack (wreck)."),
        "ach.current.5": (title: "Driftfan", description: "5 oder mehr Tauchgänge mit ausgefülltem Strömungsfeld."),
        "ach.buddy.10": (title: "Buddy-Profi", description: "10 oder mehr Tauchgänge mit Buddy-Namen."),
        "ach.short.15": (title: "Sprint", description: "Ein sehr kurzer Log: höchstens 15 Min. Grundzeit."),
        "ach.notes.500": (title: "Aufsatz im Log", description: "Ein Log mit Notizen von 500 oder mehr Zeichen."),
        "ach.notes.any": (title: "Tagebuch", description: "Schreibe bei mindestens einem Tauchgang eine Notiz."),
        "ach.friend.1": (title: "Flossen zusammen", description: "Füge mindestens 1 App-Freund hinzu."),
        "ach.friend.5": (title: "Gruppe", description: "5 oder mehr App-Freunde."),
        "ach.shallow.5": (title: "Meerjungfrau", description: "10 oder mehr Logs, alle mit Maximaltiefe von höchstens 12 m."),
        "ach.countries.3": (title: "Drei Flaggen", description: "Trag Tauchgänge in mindestens 3 verschiedenen Ländern ein.")
    ],
    "fr": [
        "ach.dives.1": (title: "Premier plongeon", description: "Enregistrez votre première plongée."),
        "ach.dives.5": (title: "Accro", description: "Enregistrez 5 plongées."),
        "ach.dives.10": (title: "Deux chiffres", description: "Enregistrez 10 plongées."),
        "ach.dives.25": (title: "Quart de centaine", description: "Enregistrez 25 plongées."),
        "ach.dives.50": (title: "Demi-centaine", description: "Enregistrez 50 plongées."),
        "ach.dives.100": (title: "Club des cent", description: "Enregistrez 100 plongées."),
        "ach.dives.200": (title: "Catalogue profond", description: "Enregistrez 200 plongées."),
        "ach.depth.12": (title: "Plus profond que le tuba", description: "Enregistrez une plongée d’au moins 12 m."),
        "ach.depth.18": (title: "Profondeur Open Water", description: "Enregistrez une plongée d’au moins 18 m."),
        "ach.depth.30": (title: "Trente mètres", description: "Enregistrez une plongée d’au moins 30 m."),
        "ach.depth.40": (title: "Club des 40 mètres", description: "Enregistrez une plongée d’au moins 40 m."),
        "ach.depth.50": (title: "Cinquante mètres", description: "Enregistrez une plongée d’au moins 50 m."),
        "ach.depth.60": (title: "Soixante mètres", description: "Enregistrez une plongée d’au moins 60 m."),
        "ach.btm.45": (title: "Longue plongée", description: "Une plongée avec au moins 45 minutes de fond."),
        "ach.btm.60": (title: "Pleine heure", description: "Une plongée avec au moins 60 minutes de fond."),
        "ach.btm.90": (title: "Poumons d’acier", description: "Une plongée avec au moins 90 minutes de fond."),
        "ach.tbt.500": (title: "500 minutes de fond", description: "Temps de fond total d’au moins 500 min."),
        "ach.tbt.3000": (title: "3000 minutes", description: "Temps de fond total d’au moins 3000 min."),
        "ach.tbt.6000": (title: "Cent heures de fond", description: "Temps de fond total d’au moins 6000 min (100 h)."),
        "ach.sites.3": (title: "Collection de sites", description: "Plongez sur 3 sites différents."),
        "ach.sites.10": (title: "Voyageur", description: "Plongez sur 10 sites différents."),
        "ach.sites.25": (title: "Globe-trotter", description: "Plongez sur 25 sites différents."),
        "ach.sites.50": (title: "Cinquante sites", description: "Plongez sur 50 sites différents."),
        "ach.centers.2": (title: "Plusieurs centres", description: "Des plongées dans au moins 2 centres différents."),
        "ach.centers.4": (title: "De centre en centre", description: "Des plongées dans au moins 4 centres différents."),
        "ach.same_site.5": (title: "Récif de la maison", description: "Enregistrez 5 plongées ou plus sur le même site."),
        "ach.photo.1": (title: "Preuve de plongée", description: "Ajoutez une photo à un carnet."),
        "ach.photo.10d": (title: "Album", description: "10 plongées avec au moins une photo chacune."),
        "ach.photo.5one": (title: "Rafale", description: "Une plongée avec 5 photos ou plus."),
        "ach.video.1": (title: "Souvenirs en mouvement", description: "Enregistrez une plongée avec au moins une vidéo."),
        "ach.published.1": (title: "Premier partage", description: "Publiez une plongée dans le fil."),
        "ach.published.10": (title: "Papillon social", description: "Publiez 10 plongées dans le fil."),
        "ach.fish.1": (title: "Liste", description: "Notez au moins une espèce de poisson."),
        "ach.fish.5": (title: "Début d’ichtyologie", description: "5 espèces différentes ou plus dans vos carnets."),
        "ach.fish.15": (title: "Guide de terrain", description: "15 espèces de poissons différentes ou plus."),
        "ach.fish.3in1": (title: "Biodiversité en une", description: "Un carnet avec 3 espèces ou plus en même temps."),
        "ach.vis.30": (title: "Eau de verre", description: "Une plongée avec une visibilité d’au moins 30 m, si elle est notée."),
        "ach.cold.12": (title: "Bain frais", description: "Une plongée dans une eau à 12 °C ou moins, si la température est notée."),
        "ach.cold.6": (title: "Glacière", description: "Eau à 6 °C ou moins, si elle est notée."),
        "ach.warm.28": (title: "Ambiance tropicale", description: "Une plongée dans une eau à 28 °C ou plus, si elle est notée."),
        "ach.winter": (title: "Ligne d’hiver", description: "Un carnet daté de décembre, janvier ou février."),
        "ach.prof.username": (title: "Pseudo", description: "Choisissez un nom d’utilisateur public dans le profil."),
        "ach.prof.onboarding": (title: "Profil prêt", description: "Terminez une fois la configuration du profil de plongeur."),
        "ach.prof.bio": (title: "Conteur", description: "Écrivez une bio de 40 caractères ou plus."),
        "ach.month.4": (title: "Mois productif", description: "4 carnets ou plus dans un même mois."),
        "ach.month.8": (title: "Mois chargé", description: "8 carnets ou plus dans un même mois."),
        "ach.year.12": (title: "L’année en revue", description: "Enregistrez au moins 8 plongées dans une année civile."),
        "ach.deep5x30": (title: "Maximum loisir", description: "5 plongées avec une profondeur max d’au moins 30 m."),
        "ach.avgdepth": (title: "Toujours en bas", description: "10 carnets ou plus avec une profondeur max moyenne d’au moins 20 m."),
        "ach.night.3": (title: "Trilogie de nuit", description: "3 plongées de nuit : heure de nuit ou le mot night dans les notes."),
        "ach.wreck": (title: "Chasseur d’épaves", description: "Les notes, les conditions ou le titre mentionnent une épave (wreck)."),
        "ach.current.5": (title: "Amateur de dérive", description: "5 plongées ou plus avec le champ courant rempli."),
        "ach.buddy.10": (title: "Binôme confirmé", description: "10 plongées ou plus avec le nom du binôme."),
        "ach.short.15": (title: "Plongée sprint", description: "Un carnet très court : 15 min de fond ou moins."),
        "ach.notes.500": (title: "Essai dans le carnet", description: "Un carnet avec des notes de 500 caractères ou plus."),
        "ach.notes.any": (title: "Journal", description: "Écrivez une note pour au moins une plongée."),
        "ach.friend.1": (title: "Palmes ensemble", description: "Ajoutez au moins 1 ami dans l’app."),
        "ach.friend.5": (title: "Groupe", description: "5 amis ou plus dans l’app."),
        "ach.shallow.5": (title: "Sirène", description: "10 carnets ou plus, tous avec une profondeur max de 12 m ou moins."),
        "ach.countries.3": (title: "Trois drapeaux", description: "Enregistrez des plongées dans au moins 3 pays différents.")
    ],
    "zh": [
        "ach.dives.1": (title: "第一次入水", description: "记录第一次潜水。"),
        "ach.dives.5": (title: "上瘾了", description: "记录 5 次潜水。"),
        "ach.dives.10": (title: "两位数", description: "记录 10 次潜水。"),
        "ach.dives.25": (title: "二十五次", description: "记录 25 次潜水。"),
        "ach.dives.50": (title: "五十次", description: "记录 50 次潜水。"),
        "ach.dives.100": (title: "百次俱乐部", description: "记录 100 次潜水。"),
        "ach.dives.200": (title: "潜水目录", description: "记录 200 次潜水。"),
        "ach.depth.12": (title: "比浮潜更深", description: "记录一次至少 12 米的潜水。"),
        "ach.depth.18": (title: "开放水域深度", description: "记录一次至少 18 米的潜水。"),
        "ach.depth.30": (title: "三十米", description: "记录一次至少 30 米的潜水。"),
        "ach.depth.40": (title: "四十米俱乐部", description: "记录一次至少 40 米的潜水。"),
        "ach.depth.50": (title: "五十米", description: "记录一次至少 50 米的潜水。"),
        "ach.depth.60": (title: "六十米", description: "记录一次至少 60 米的潜水。"),
        "ach.btm.45": (title: "长时间", description: "一次水下时间至少 45 分钟的潜水。"),
        "ach.btm.60": (title: "整整一小时", description: "一次水下时间至少 60 分钟的潜水。"),
        "ach.btm.90": (title: "铁肺", description: "一次水下时间至少 90 分钟的潜水。"),
        "ach.tbt.500": (title: "500 分钟水下", description: "累计水下时间至少 500 分钟。"),
        "ach.tbt.3000": (title: "3000 分钟", description: "累计水下时间至少 3000 分钟。"),
        "ach.tbt.6000": (title: "一百小时水下", description: "累计水下时间至少 6000 分钟（100 小时）。"),
        "ach.sites.3": (title: "潜点收藏", description: "在 3 个不同潜点潜水。"),
        "ach.sites.10": (title: "漫游者", description: "在 10 个不同潜点潜水。"),
        "ach.sites.25": (title: "环球旅人", description: "在 25 个不同潜点潜水。"),
        "ach.sites.50": (title: "五十个潜点", description: "在 50 个不同潜点潜水。"),
        "ach.centers.2": (title: "多个中心", description: "潜水记录来自至少 2 个不同潜店。"),
        "ach.centers.4": (title: "潜店穿梭", description: "潜水记录来自至少 4 个不同潜店。"),
        "ach.same_site.5": (title: "自家礁", description: "在同一潜点记录 5 次或更多潜水。"),
        "ach.photo.1": (title: "潜水凭证", description: "给一条潜水记录附上照片。"),
        "ach.photo.10d": (title: "相册", description: "10 次潜水，每次至少一张照片。"),
        "ach.photo.5one": (title: "连拍", description: "一次潜水有 5 张或更多照片。"),
        "ach.video.1": (title: "动态回忆", description: "记录一次带至少一段视频的潜水。"),
        "ach.published.1": (title: "第一次分享", description: "把一次潜水发布到动态。"),
        "ach.published.10": (title: "社交达人", description: "把 10 次潜水发布到动态。"),
        "ach.fish.1": (title: "清单", description: "在记录里写下至少一种鱼。"),
        "ach.fish.5": (title: "鱼类入门", description: "全部记录里有 5 种或更多不同鱼类。"),
        "ach.fish.15": (title: "野外指南", description: "记录里有 15 种或更多不同鱼类。"),
        "ach.fish.3in1": (title: "一次三种", description: "一条记录同时列出 3 种或更多鱼类。"),
        "ach.vis.30": (title: "玻璃水", description: "一次能见度至少 30 米的潜水（若已填写）。"),
        "ach.cold.12": (title: "凉水", description: "一次水温 12°C 或更低的潜水（若已填写水温）。"),
        "ach.cold.6": (title: "冰柜", description: "水温 6°C 或更低（若已填写）。"),
        "ach.warm.28": (title: "热带", description: "一次水温 28°C 或更高的潜水（若已填写）。"),
        "ach.winter": (title: "冬日", description: "日期在十二月、一月或二月的记录。"),
        "ach.prof.username": (title: "用户名", description: "在资料里设置公开用户名。"),
        "ach.prof.onboarding": (title: "资料已完成", description: "完成一次潜水员资料设置。"),
        "ach.prof.bio": (title: "讲述者", description: "写一段至少 40 个字符的简介。"),
        "ach.month.4": (title: "充实的一个月", description: "同一个月里有 4 条或更多记录。"),
        "ach.month.8": (title: "密集的一个月", description: "同一个月里有 8 条或更多记录。"),
        "ach.year.12": (title: "年度回顾", description: "在同一个公历年记录至少 8 次潜水。"),
        "ach.deep5x30": (title: "休闲极限", description: "5 次最大深度至少 30 米的潜水。"),
        "ach.avgdepth": (title: "一直在深处", description: "10 条或更多记录，平均最大深度至少 20 米。"),
        "ach.night.3": (title: "夜间三部曲", description: "3 次夜潜：夜间时间，或笔记里有 night。"),
        "ach.wreck": (title: "沉船猎人", description: "笔记、条件或标题提到沉船（wreck）。"),
        "ach.current.5": (title: "喜欢流潜", description: "5 次或更多填写了水流的潜水。"),
        "ach.buddy.10": (title: "搭档老手", description: "10 次或更多填写了搭档姓名的潜水。"),
        "ach.short.15": (title: "冲刺潜水", description: "一条很短的记录：水下时间不超过 15 分钟。"),
        "ach.notes.500": (title: "日志长文", description: "一条笔记不少于 500 个字符的记录。"),
        "ach.notes.any": (title: "写日记", description: "至少为一次潜水写过笔记。"),
        "ach.friend.1": (title: "一起踢水", description: "在应用里添加至少 1 位好友。"),
        "ach.friend.5": (title: "一小队", description: "应用里有 5 位或更多好友。"),
        "ach.shallow.5": (title: "美人鱼", description: "10 条或更多记录，每次最大深度都不超过 12 米。"),
        "ach.countries.3": (title: "三面旗", description: "在至少 3 个不同国家记录潜水。")
    ],
    "ar": [
        "ach.dives.1": (title: "أول غطسة", description: "سجّل أول غوصة."),
        "ach.dives.5": (title: "بدأت العادة", description: "سجّل 5 غوصات."),
        "ach.dives.10": (title: "خانتان", description: "سجّل 10 غوصات."),
        "ach.dives.25": (title: "ربع المئة", description: "سجّل 25 غوصة."),
        "ach.dives.50": (title: "نصف المئة", description: "سجّل 50 غوصة."),
        "ach.dives.100": (title: "نادي المئة", description: "سجّل 100 غوصة."),
        "ach.dives.200": (title: "سجل عميق", description: "سجّل 200 غوصة."),
        "ach.depth.12": (title: "أعمق من السنوركل", description: "سجّل غوصة بعمق 12 مترًا على الأقل."),
        "ach.depth.18": (title: "عمق المياه المفتوحة", description: "سجّل غوصة بعمق 18 مترًا على الأقل."),
        "ach.depth.30": (title: "ثلاثون مترًا", description: "سجّل غوصة بعمق 30 مترًا على الأقل."),
        "ach.depth.40": (title: "نادي الأربعين مترًا", description: "سجّل غوصة بعمق 40 مترًا على الأقل."),
        "ach.depth.50": (title: "خمسون مترًا", description: "سجّل غوصة بعمق 50 مترًا على الأقل."),
        "ach.depth.60": (title: "ستون مترًا", description: "سجّل غوصة بعمق 60 مترًا على الأقل."),
        "ach.btm.45": (title: "وقت طويل", description: "غوصة بوقت قاع لا يقل عن 45 دقيقة."),
        "ach.btm.60": (title: "ساعة كاملة", description: "غوصة بوقت قاع لا يقل عن 60 دقيقة."),
        "ach.btm.90": (title: "رئتان من حديد", description: "غوصة بوقت قاع لا يقل عن 90 دقيقة."),
        "ach.tbt.500": (title: "500 دقيقة في القاع", description: "إجمالي وقت القاع 500 دقيقة على الأقل."),
        "ach.tbt.3000": (title: "3000 دقيقة", description: "إجمالي وقت القاع 3000 دقيقة على الأقل."),
        "ach.tbt.6000": (title: "مئة ساعة في القاع", description: "إجمالي وقت القاع 6000 دقيقة على الأقل (100 ساعة)."),
        "ach.sites.3": (title: "جامع المواقع", description: "اغوص في 3 مواقع مختلفة."),
        "ach.sites.10": (title: "جوّال", description: "اغوص في 10 مواقع مختلفة."),
        "ach.sites.25": (title: "رحّالة", description: "اغوص في 25 موقعًا مختلفًا."),
        "ach.sites.50": (title: "خمسون موقعًا", description: "اغوص في 50 موقعًا مختلفًا."),
        "ach.centers.2": (title: "أكثر من مركز", description: "غوصات من مركزين مختلفين على الأقل."),
        "ach.centers.4": (title: "بين المراكز", description: "غوصات من 4 مراكز مختلفة على الأقل."),
        "ach.same_site.5": (title: "شعاب البيت", description: "سجّل 5 غوصات أو أكثر في الموقع نفسه."),
        "ach.photo.1": (title: "دليل الغوص", description: "أرفق صورة بسجل غوص."),
        "ach.photo.10d": (title: "ألبوم", description: "10 غوصات، لكل واحدة صورة واحدة على الأقل."),
        "ach.photo.5one": (title: "دفقة صور", description: "غوصة واحدة فيها 5 صور أو أكثر."),
        "ach.video.1": (title: "ذكريات متحركة", description: "سجّل غوصة فيها فيديو واحد على الأقل."),
        "ach.published.1": (title: "أول مشاركة", description: "انشر غوصة في الخلاصة."),
        "ach.published.10": (title: "اجتماعي", description: "انشر 10 غوصات في الخلاصة."),
        "ach.fish.1": (title: "قائمة", description: "اذكر نوع سمك واحدًا على الأقل في سجل."),
        "ach.fish.5": (title: "بداية علم الأسماك", description: "5 أنواع مختلفة أو أكثر في سجلاتك."),
        "ach.fish.15": (title: "دليل ميداني", description: "15 نوعًا مختلفًا من الأسماك أو أكثر."),
        "ach.fish.3in1": (title: "تنوع في غوصة", description: "سجل واحد يذكر 3 أنواع أو أكثر معًا."),
        "ach.vis.30": (title: "ماء كالزجاج", description: "غوصة برؤية 30 مترًا على الأقل، إن كانت مسجّلة."),
        "ach.cold.12": (title: "غطسة باردة", description: "غوصة في ماء 12 °م أو أبرد، إن كانت الحرارة مسجّلة."),
        "ach.cold.6": (title: "ثلّاجة", description: "ماء 6 °م أو أبرد، إن كان مسجّلًا."),
        "ach.warm.28": (title: "أجواء استوائية", description: "غوصة في ماء 28 °م أو أدفأ، إن كانت الحرارة مسجّلة."),
        "ach.winter": (title: "خط الشتاء", description: "سجل بتاريخ في ديسمبر أو يناير أو فبراير."),
        "ach.prof.username": (title: "اسم المستخدم", description: "ضع اسم مستخدم عامًا في الملف."),
        "ach.prof.onboarding": (title: "الملف جاهز", description: "أكمل إعداد ملف الغواص مرة واحدة."),
        "ach.prof.bio": (title: "راوٍ", description: "اكتب نبذة من 40 حرفًا أو أكثر."),
        "ach.month.4": (title: "شهر منتج", description: "4 سجلات أو أكثر في شهر تقويمي واحد."),
        "ach.month.8": (title: "شهر مزدحم", description: "8 سجلات أو أكثر في شهر واحد."),
        "ach.year.12": (title: "عام في مراجعة", description: "سجّل 8 غوصات على الأقل في سنة تقويمية واحدة."),
        "ach.deep5x30": (title: "حد الترفيه", description: "5 غوصات بعمق أقصى 30 مترًا على الأقل."),
        "ach.avgdepth": (title: "دائمًا في الأسفل", description: "10 سجلات أو أكثر بمتوسط عمق أقصى 20 مترًا على الأقل."),
        "ach.night.3": (title: "ثلاثية ليلية", description: "3 غوصات ليلية: وقت الليل أو كلمة night في الملاحظات."),
        "ach.wreck": (title: "صياد الحطام", description: "الملاحظات أو الظروف أو العنوان تذكر حطامًا (wreck)."),
        "ach.current.5": (title: "محب الانجراف", description: "5 غوصات أو أكثر مع حقل التيار معبّأ."),
        "ach.buddy.10": (title: "رفيق محترف", description: "10 غوصات أو أكثر مع اسم الرفيق."),
        "ach.short.15": (title: "غوصة سريعة", description: "سجل قصير جدًا: 15 دقيقة قاع أو أقل."),
        "ach.notes.500": (title: "مقال في السجل", description: "سجل بملاحظات من 500 حرف أو أكثر."),
        "ach.notes.any": (title: "تدوين", description: "اكتب ملاحظة لغوصة واحدة على الأقل."),
        "ach.friend.1": (title: "زعانف معًا", description: "أضف صديقًا واحدًا على الأقل في التطبيق."),
        "ach.friend.5": (title: "مجموعة", description: "5 أصدقاء أو أكثر في التطبيق."),
        "ach.shallow.5": (title: "حورية", description: "10 سجلات أو أكثر، كلها بعمق أقصى 12 مترًا أو أقل."),
        "ach.countries.3": (title: "ثلاثة أعلام", description: "سجّل غوصات في 3 دول مختلفة على الأقل.")
    ],
]

extension AchievementDefinition {
    func displayTitle(_ lang: AppLanguage) -> String {
        switch lang {
        case .russian: return titleRU
        case .english: return titleEN
        default:
            return achievementExtraCopy[lang.rawValue]?[id]?.title ?? titleEN
        }
    }

    func displayDescription(_ lang: AppLanguage) -> String {
        switch lang {
        case .russian: return descriptionRU
        case .english: return descriptionEN
        default:
            return achievementExtraCopy[lang.rawValue]?[id]?.description ?? descriptionEN
        }
    }
}
