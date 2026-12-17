package com.divehub.app.services

internal object AchievementProgressPhrases {
    fun format(languageTag: String, key: String, vararg args: Any): String {
        val lang = langKey(languageTag)
        val template = phrases[key]?.get(lang) ?: phrases[key]?.get("en") ?: key
        if (args.isEmpty()) return template
        return template.format(*args)
    }

    private fun langKey(tag: String): String {
        val t = tag.lowercase()
        return when {
            t.startsWith("ru") -> "ru"
            t.startsWith("es") -> "es"
            t.startsWith("de") -> "de"
            t.startsWith("fr") -> "fr"
            t.startsWith("zh") -> "zh"
            t.startsWith("ar") -> "ar"
            else -> "en"
        }
    }
}

private val phrases: Map<String, Map<String, String>> = mapOf(
    "logs_unavailable" to L(
        "Dive logs unavailable — pull to refresh",
        "Журнал недоступен — обновите",
        "El cuaderno no está disponible. Desliza para actualizar.",
        "Logbuch nicht verfügbar — zum Aktualisieren ziehen.",
        "Carnet indisponible — tirez pour actualiser.",
        "潜水日志不可用，下拉刷新。",
        "سجل الغوص غير متاح — اسحب للتحديث.",
    ),
    "dives" to L("%1\$d/%2\$d dives", "%1\$d/%2\$d погр.", "%1\$d/%2\$d inmersiones", "%1\$d/%2\$d Tauchgänge", "%1\$d/%2\$d plongées", "%1\$d/%2\$d 次潜水", "%1\$d/%2\$d غوصات"),
    "depth_empty" to L("0 m, need max ≥%1\$d m", "0 м, макс. глубина ≥%1\$d м", "0 m, falta profundidad máxima ≥%1\$d m", "0 m, maximale Tiefe ≥%1\$d m nötig", "0 m, profondeur max ≥%1\$d m requise", "0 米，需要最大深度 ≥%1\$d 米", "0 م، يلزم عمق أقصى ≥%1\$d م"),
    "depth_max" to L("max %1\$d m / need %2\$d m", "макс. %1\$d м / ≥%2\$d м", "máx. %1\$d m / hacen falta %2\$d m", "max. %1\$d m / braucht %2\$d m", "max %1\$d m / il faut %2\$d m", "最大 %1\$d 米 / 需要 %2\$d 米", "الأقصى %1\$d م / المطلوب %2\$d م"),
    "bottom_one" to L("%1\$d/%2\$d min (one dive)", "%1\$d/%2\$d мин (лог)", "%1\$d/%2\$d min (una inmersión)", "%1\$d/%2\$d Min. (ein Tauchgang)", "%1\$d/%2\$d min (une plongée)", "%1\$d/%2\$d 分钟（一次）", "%1\$d/%2\$d د (غوصة واحدة)"),
    "bottom_total" to L("%1\$d/%2\$d min on bottom", "%1\$d/%2\$d мин на дне", "%1\$d/%2\$d min de fondo", "%1\$d/%2\$d Min. Grundzeit", "%1\$d/%2\$d min de fond", "%1\$d/%2\$d 分钟水下", "%1\$d/%2\$d د في القاع"),
    "sites_empty" to L("0/%1\$d different sites (link a site to logs)", "0/%1\$d — привяжите сайт к погр.", "0/%1\$d sitios distintos (vincula un sitio)", "0/%1\$d verschiedene Spots (Spot verknüpfen)", "0/%1\$d sites différents (liez un site)", "0/%1\$d 个不同潜点（请关联潜点）", "0/%1\$d مواقع مختلفة (اربط موقعًا)"),
    "sites_unset" to L("0/%1\$d — set dive site on your logs", "0/%1\$d — укажите дайв-сайт в логах", "0/%1\$d — indica el sitio en los registros", "0/%1\$d — Spot in den Logs angeben", "0/%1\$d — indiquez le site dans les carnets", "0/%1\$d — 请在日志里填写潜点", "0/%1\$d — حدّد موقع الغوص في السجلات"),
    "sites_count" to L("%1\$d/%2\$d different site IDs", "%1\$d/%2\$d id сайта", "%1\$d/%2\$d sitios distintos", "%1\$d/%2\$d verschiedene Spots", "%1\$d/%2\$d sites différents", "%1\$d/%2\$d 个不同潜点", "%1\$d/%2\$d مواقع مختلفة"),
    "centers_unset" to L("0/%1\$d different centers (link a center)", "0/%1\$d центр. (id центра)", "0/%1\$d centros distintos (vincula un centro)", "0/%1\$d verschiedene Zentren (Zentrum verknüpfen)", "0/%1\$d centres différents (liez un centre)", "0/%1\$d 个不同潜店（请关联潜店）", "0/%1\$d مراكز مختلفة (اربط مركزًا)"),
    "centers_count" to L("%1\$d/%2\$d different center IDs", "%1\$d/%2\$d id дайв-центра", "%1\$d/%2\$d centros distintos", "%1\$d/%2\$d verschiedene Zentren", "%1\$d/%2\$d centres différents", "%1\$d/%2\$d 个不同潜店", "%1\$d/%2\$d مراكز مختلفة"),
    "photos" to L("%1\$d/%2\$d with photos", "%1\$d/%2\$d с фото", "%1\$d/%2\$d con fotos", "%1\$d/%2\$d mit Fotos", "%1\$d/%2\$d avec photos", "%1\$d/%2\$d 次有照片", "%1\$d/%2\$d مع صور"),
    "published" to L("%1\$d/%2\$d published to feed", "%1\$d/%2\$d публ. в ленту", "%1\$d/%2\$d publicadas en el feed", "%1\$d/%2\$d im Feed veröffentlicht", "%1\$d/%2\$d publiées dans le fil", "%1\$d/%2\$d 次已发布", "%1\$d/%2\$d منشورة في الخلاصة"),
    "video" to L("%1\$d/%2\$d with video", "%1\$d/%2\$d с видео", "%1\$d/%2\$d con vídeo", "%1\$d/%2\$d mit Video", "%1\$d/%2\$d avec vidéo", "%1\$d/%2\$d 次有视频", "%1\$d/%2\$d مع فيديو"),
    "species" to L("%1\$d/%2\$d different species (all logs)", "%1\$d/%2\$d уник. вид(ов)", "%1\$d/%2\$d especies distintas", "%1\$d/%2\$d verschiedene Arten", "%1\$d/%2\$d espèces différentes", "%1\$d/%2\$d 种不同鱼类", "%1\$d/%2\$d أنواع مختلفة"),
    "species_one" to L("max %1\$d in one / need %2\$d", "до %1\$d в одной / нужно %2\$d", "máx. %1\$d en una / hacen falta %2\$d", "max. %1\$d in einem / braucht %2\$d", "max %1\$d dans une / il faut %2\$d", "单次最多 %1\$d / 需要 %2\$d", "الأقصى %1\$d في واحدة / المطلوب %2\$d"),
    "vis_missing" to L("Log visibility (m) on a dive", "Добавьте видимость, м, в погр.", "Anota la visibilidad (m) en una inmersión", "Sichtweite (m) in einem Tauchgang eintragen", "Notez la visibilité (m) sur une plongée", "请在一次潜水中填写能见度（米）", "سجّل الرؤية (م) في غوصة"),
    "vis_ok" to L("max %1\$d m vis.", "видим. до %1\$d м", "visibilidad máx. %1\$d m", "Sicht max. %1\$d m", "visibilité max %1\$d m", "能见度最大 %1\$d 米", "رؤية حتى %1\$d م"),
    "temp_missing" to L("Log water temperature (°C)", "Укажите темп. воды °C в логе", "Anota la temperatura del agua (°C)", "Wassertemperatur (°C) eintragen", "Notez la température de l’eau (°C)", "请填写水温（°C）", "سجّل حرارة الماء (°م)"),
    "temp_cold_ok" to L("≤ %1\$d°C", "≤ %1\$d°C", "≤ %1\$d°C", "≤ %1\$d°C", "≤ %1\$d°C", "≤ %1\$d°C", "≤ %1\$d°م"),
    "temp_cold_need" to L("coldest %1\$d°C, need ≤%2\$d°C", "сам. хол. %1\$d°C, нужно ≤%2\$d°C", "la más fría %1\$d°C, hace falta ≤%2\$d°C", "kälteste %1\$d°C, braucht ≤%2\$d°C", "la plus froide %1\$d°C, il faut ≤%2\$d°C", "最低 %1\$d°C，需要 ≤%2\$d°C", "الأبرد %1\$d°م، المطلوب ≤%2\$d°م"),
    "temp_warm_ok" to L("≥ %1\$d°C", "≥ %1\$d°C", "≥ %1\$d°C", "≥ %1\$d°C", "≥ %1\$d°C", "≥ %1\$d°C", "≥ %1\$d°م"),
    "temp_warm_need" to L("warmest %1\$d°C / need ≥%2\$d°C", "тёпл. %1\$d°C / ≥ %2\$d°C", "la más cálida %1\$d°C / hace falta ≥%2\$d°C", "wärmste %1\$d°C / braucht ≥%2\$d°C", "la plus chaude %1\$d°C / il faut ≥%2\$d°C", "最高 %1\$d°C / 需要 ≥%2\$d°C", "الأدفأ %1\$d°م / المطلوب ≥%2\$d°م"),
    "username_ok" to L("Username set", "Ник задан", "Nombre de usuario listo", "Nutzername gesetzt", "Nom d’utilisateur défini", "用户名已设置", "اسم المستخدم جاهز"),
    "username_need" to L("Set a unique @ handle in profile", "Укажите @ в профиле", "Pon un @ único en el perfil", "Lege einen eindeutigen @-Namen im Profil fest", "Choisissez un @ unique dans le profil", "请在资料里设置唯一的 @", "ضع @ فريدًا في الملف"),
    "onboarding_ok" to L("Onboarding done", "Онбординг", "Configuración hecha", "Einrichtung fertig", "Configuration terminée", "资料设置已完成", "الإعداد اكتمل"),
    "onboarding_need" to L("Complete diver onboarding", "Заверши настройку профиля", "Completa la configuración del perfil", "Schließe die Profileinrichtung ab", "Terminez la configuration du profil", "请完成潜水员资料设置", "أكمل إعداد ملف الغواص"),
    "bio" to L("%1\$d/%2\$d characters in bio", "%1\$d/%2\$d симв. в «о себе»", "%1\$d/%2\$d caracteres en la bio", "%1\$d/%2\$d Zeichen in der Bio", "%1\$d/%2\$d caractères dans la bio", "简介 %1\$d/%2\$d 个字符", "%1\$d/%2\$d حرفًا في النبذة"),
    "month" to L("best month: %1\$d/%2\$d dives", "лучш. месяц: %1\$d/%2\$d погр.", "mejor mes: %1\$d/%2\$d inmersiones", "bester Monat: %1\$d/%2\$d Tauchgänge", "meilleur mois : %1\$d/%2\$d plongées", "最好的月份：%1\$d/%2\$d 次", "أفضل شهر: %1\$d/%2\$d غوصات"),
    "deep_count" to L("%1\$d/%2\$d dives at ≥%3\$d m", "%1\$d/%2\$d погр. ≥%3\$d м", "%1\$d/%2\$d inmersiones a ≥%3\$d m", "%1\$d/%2\$d Tauchgänge ≥%3\$d m", "%1\$d/%2\$d plongées à ≥%3\$d m", "%1\$d/%2\$d 次深度 ≥%3\$d 米", "%1\$d/%2\$d غوصات بعمق ≥%3\$d م"),
    "avg_none" to L("0/%1\$d logs for average", "0/%1\$d погр. для средн.", "0/%1\$d registros para la media", "0/%1\$d Logs für den Schnitt", "0/%1\$d carnets pour la moyenne", "0/%1\$d 条记录用于平均", "0/%1\$d سجلات للمتوسط"),
    "avg_need_logs" to L("%1\$d/%2\$d logs (then avg ≥ %3\$d m)", "%1\$d/%2\$d погр. (потом ср. ≥ %3\$d м)", "%1\$d/%2\$d registros (luego media ≥ %3\$d m)", "%1\$d/%2\$d Logs (danach Schnitt ≥ %3\$d m)", "%1\$d/%2\$d carnets (puis moyenne ≥ %3\$d m)", "%1\$d/%2\$d 条（然后平均 ≥ %3\$d 米）", "%1\$d/%2\$d سجلات (ثم متوسط ≥ %3\$d م)"),
    "avg_ok" to L("avg %1\$s m (≥ %2\$d m)", "средн. %1\$s м", "media %1\$s m (≥ %2\$d m)", "Schnitt %1\$s m (≥ %2\$d m)", "moyenne %1\$s m (≥ %2\$d m)", "平均 %1\$s 米（≥ %2\$d 米）", "المتوسط %1\$s م (≥ %2\$d م)"),
    "avg_need" to L("avg %1\$s m / need ≥ %2\$d m", "ср. %1\$s м / ≥ %2\$d м", "media %1\$s m / hace falta ≥ %2\$d m", "Schnitt %1\$s m / braucht ≥ %2\$d m", "moyenne %1\$s m / il faut ≥ %2\$d m", "平均 %1\$s 米 / 需要 ≥ %2\$d 米", "المتوسط %1\$s م / المطلوب ≥ %2\$d م"),
    "night" to L("%1\$d/%2\$d night dives (time/notes)", "%1\$d/%2\$d «ночн.» (время/текст)", "%1\$d/%2\$d inmersiones nocturnas", "%1\$d/%2\$d Nachttauchgänge", "%1\$d/%2\$d plongées de nuit", "%1\$d/%2\$d 次夜潜", "%1\$d/%2\$d غوصات ليلية"),
    "wreck_ok" to L("Keyword found in log", "Ключев. слов. в логе", "Palabra clave encontrada", "Stichwort im Log gefunden", "Mot-clé trouvé dans le carnet", "已在日志中找到关键词", "وُجدت الكلمة في السجل"),
    "wreck_need" to L("Add wreck in notes or title", "Добав. wreck/врейк в лог, услов. или имя м.", "Añade wreck o pecio en las notas o el título", "Trag wreck oder Wrack in Notizen oder Titel ein", "Ajoutez wreck ou épave dans les notes ou le titre", "请在笔记或标题里写上 wreck 或沉船", "أضف wreck أو حطام في الملاحظات أو العنوان"),
    "current" to L("%1\$d/%2\$d with current", "%1\$d/%2\$d с теч.", "%1\$d/%2\$d con corriente", "%1\$d/%2\$d mit Strömung", "%1\$d/%2\$d avec courant", "%1\$d/%2\$d 次有水流", "%1\$d/%2\$d مع تيار"),
    "buddy" to L("%1\$d/%2\$d with buddy", "%1\$d/%2\$d с напарник.", "%1\$d/%2\$d con compañero", "%1\$d/%2\$d mit Buddy", "%1\$d/%2\$d avec binôme", "%1\$d/%2\$d 次有搭档", "%1\$d/%2\$d مع رفيق"),
    "same_site_none" to L("Need the same site repeated", "Нужны повторы одного сайта", "Hace falta repetir el mismo sitio", "Derselbe Spot muss wiederholt werden", "Il faut répéter le même site", "需要重复同一个潜点", "يلزم تكرار الموقع نفسه"),
    "same_site" to L("%1\$d/%2\$d at the same site", "%1\$d/%2\$d к тому же сайту", "%1\$d/%2\$d en el mismo sitio", "%1\$d/%2\$d am selben Spot", "%1\$d/%2\$d sur le même site", "%1\$d/%2\$d 次在同一潜点", "%1\$d/%2\$d في الموقع نفسه"),
    "short_ok" to L("You have a ≤ %1\$d min log", "Есть лог ≤ %1\$d мин", "Tienes un registro de ≤ %1\$d min", "Du hast einen Log ≤ %1\$d Min.", "Vous avez un carnet ≤ %1\$d min", "已有一条 ≤ %1\$d 分钟的记录", "لديك سجل ≤ %1\$d د"),
    "short_need" to L("Add a log with bottom ≤ %1\$d min", "Созд. погр. с временем на дне ≤ %1\$d мин", "Añade un registro con fondo ≤ %1\$d min", "Füge einen Log mit Grundzeit ≤ %1\$d Min. hinzu", "Ajoutez un carnet avec fond ≤ %1\$d min", "请添加一条水下时间 ≤ %1\$d 分钟的记录", "أضف سجلًا بوقت قاع ≤ %1\$d د"),
    "winter_ok" to L("Dive in Dec / Jan / Feb", "Дек / янв / фев", "Inmersión en dic / ene / feb", "Tauchgang im Dez. / Jan. / Feb.", "Plongée en déc. / janv. / févr.", "十二月 / 一月 / 二月的潜水", "غوصة في ديسمبر / يناير / فبراير"),
    "winter_need" to L("Log a dive in Dec, Jan, or Feb", "Сдел. погр. в дек, янв или февр.", "Registra una inmersión en diciembre, enero o febrero", "Trag einen Tauchgang im Dezember, Januar oder Februar ein", "Enregistrez une plongée en décembre, janvier ou février", "请记录十二月、一月或二月的潜水", "سجّل غوصة في ديسمبر أو يناير أو فبراير"),
    "photos_one" to L("max %1\$d in one / need %2\$d photos", "макс. %1\$d в одн. / нужно %2\$d фото", "máx. %1\$d en una / hacen falta %2\$d fotos", "max. %1\$d in einem / braucht %2\$d Fotos", "max %1\$d dans une / il faut %2\$d photos", "单次最多 %1\$d / 需要 %2\$d 张照片", "الأقصى %1\$d في واحدة / المطلوب %2\$d صور"),
    "notes_len" to L("longest notes: %1\$d/%2\$d chars", "сам. дл. notes: %1\$d/%2\$d с.", "notas más largas: %1\$d/%2\$d caracteres", "längste Notizen: %1\$d/%2\$d Zeichen", "notes les plus longues : %1\$d/%2\$d caractères", "最长笔记：%1\$d/%2\$d 个字符", "أطول ملاحظة: %1\$d/%2\$d حرفًا"),
    "year" to L("best year: %1\$d/%2\$d logs", "лучш. год: %1\$d/%2\$d погр.", "mejor año: %1\$d/%2\$d registros", "bestes Jahr: %1\$d/%2\$d Logs", "meilleure année : %1\$d/%2\$d carnets", "最好的年份：%1\$d/%2\$d 条", "أفضل سنة: %1\$d/%2\$d سجلات"),
    "friends_unavailable" to L("Friends unavailable — pull to refresh", "Друзья недоступны — обновите", "Amigos no disponibles. Desliza para actualizar.", "Freunde nicht verfügbar — zum Aktualisieren ziehen.", "Amis indisponibles — tirez pour actualiser.", "好友不可用，下拉刷新。", "الأصدقاء غير متاحين — اسحب للتحديث."),
    "friends" to L("%1\$d/%2\$d in-app friends", "%1\$d/%2\$d друга(ей) в приложен.", "%1\$d/%2\$d amigos en la app", "%1\$d/%2\$d App-Freunde", "%1\$d/%2\$d amis dans l’app", "%1\$d/%2\$d 位应用好友", "%1\$d/%2\$d أصدقاء في التطبيق"),
    "notes_ok" to L("You have notes in a log", "Заметка в погр. есть", "Hay notas en un registro", "Es gibt Notizen in einem Log", "Des notes sont dans un carnet", "已有一条带笔记的记录", "توجد ملاحظة في سجل"),
    "notes_need" to L("Write a note in any dive", "Впиш. заметку в люб. погр.", "Escribe una nota en cualquier inmersión", "Schreibe eine Notiz in einem Tauchgang", "Écrivez une note dans une plongée", "请在任意一次潜水里写笔记", "اكتب ملاحظة في أي غوصة"),
    "shallow_over" to L("Some logs exceed %1\$d m (need all ≤ %1\$d m)", "Есть погр. > %1\$d м (нужны все ≤ %1\$d м)", "Algunos registros superan %1\$d m (todos deben ser ≤ %1\$d m)", "Einige Logs sind tiefer als %1\$d m (alle müssen ≤ %1\$d m sein)", "Certains carnets dépassent %1\$d m (tous doivent être ≤ %1\$d m)", "有记录超过 %1\$d 米（需要全部 ≤ %1\$d 米）", "بعض السجلات أعمق من %1\$d م (يلزم أن تكون كلها ≤ %1\$d م)"),
    "shallow_empty" to L("Need 10+ shallow logs (≤ %1\$d m each)", "Нуж. 10+ погр. (каж. ≤ %1\$d м)", "Hacen falta 10+ registros poco profundos (≤ %1\$d m cada uno)", "10+ flache Logs nötig (jeder ≤ %1\$d m)", "Il faut 10+ carnets peu profonds (≤ %1\$d m chacun)", "需要 10 条以上浅水记录（每次 ≤ %1\$d 米）", "يلزم 10 سجلات ضحلة أو أكثر (كل واحد ≤ %1\$d م)"),
    "shallow_count" to L("%1\$d/10 shallow (≤ %2\$d m) logs", "%1\$d/10 мелк. (каж. ≤ %2\$d м)", "%1\$d/10 poco profundos (≤ %2\$d m)", "%1\$d/10 flach (jeder ≤ %2\$d m)", "%1\$d/10 peu profonds (≤ %2\$d m)", "%1\$d/10 条浅水（≤ %2\$d 米）", "%1\$d/10 ضحلة (≤ %2\$d م)"),
    "shallow_ok" to L("10+ shallow, all ≤ %1\$d m", "10+ погр., все ≤ %1\$d м", "10+ poco profundos, todos ≤ %1\$d m", "10+ flach, alle ≤ %1\$d m", "10+ peu profonds, tous ≤ %1\$d m", "10 条以上浅水，全部 ≤ %1\$d 米", "10+ ضحلة، كلها ≤ %1\$d م"),
    "country_missing" to L("0/%1\$d — country missing (pick a dive site)", "0/%1\$d — укажите страну/сайт", "0/%1\$d — falta el país (elige un sitio)", "0/%1\$d — Land fehlt (Spot wählen)", "0/%1\$d — pays manquant (choisissez un site)", "0/%1\$d — 缺少国家（请选择潜点）", "0/%1\$d — الدولة ناقصة (اختر موقعًا)"),
    "countries" to L("%1\$d/%2\$d countries", "%1\$d/%2\$d стран", "%1\$d/%2\$d países", "%1\$d/%2\$d Länder", "%1\$d/%2\$d pays", "%1\$d/%2\$d 个国家", "%1\$d/%2\$d دول"),
)

private fun L(en: String, ru: String, es: String, de: String, fr: String, zh: String, ar: String) =
    mapOf("en" to en, "ru" to ru, "es" to es, "de" to de, "fr" to fr, "zh" to zh, "ar" to ar)
