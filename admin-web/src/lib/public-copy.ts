export const PUBLIC_LANGS = ["ru", "en", "es", "de", "fr", "zh", "ar"] as const;

export type PublicLang = (typeof PUBLIC_LANGS)[number];

export const PUBLIC_LANG_LABELS: Record<PublicLang, string> = {
  ru: "Русский",
  en: "English",
  es: "Español",
  de: "Deutsch",
  fr: "Français",
  zh: "中文",
  ar: "العربية",
};

type PublicCopy = {
  navLabel: string;
  navAbout: string;
  navDownload: string;
  navPartners: string;
  langLabel: string;
  heroTitle: string;
  heroBody: string;
  heroPhotoCaption: string;
  heroPhotoAlt: string;
  ctaDownload: string;
  ctaPartner: string;
  aboutTitle: string;
  aboutBody: string;
  featureMapTitle: string;
  featureMapText: string;
  featureMapAlt: string;
  featureBookTitle: string;
  featureBookText: string;
  featureBookAlt: string;
  featureBizTitle: string;
  featureBizText: string;
  featureBizAlt: string;
  downloadTitle: string;
  downloadBody: string;
  downloadPhotoAlt: string;
  storeOnAppStore: string;
  storeGetItOn: string;
  storeDownload: string;
  bizTitle: string;
  bizBody: string;
  bizCta: string;
  footerPartner: string;
  footerDownload: string;
  cookieBody: string;
  cookiePrivacy: string;
  cookieEssential: string;
  cookieAccept: string;
  backHome: string;
  faqTitle: string;
  faqPrivacy: string;
  faqAgreement: string;
  faqAndroid: string;
  faqDocsLead: string;
  apkReady: string;
  apkMissing: string;
  apkDownload: string;
  apkUnavailable: string;
  apkShaMissing: string;
  apkSize: string;
  apkPublished: string;
  apkChecksum: string;
  faqs: { q: string; a: string }[];
};

export const PUBLIC_COPY: Record<PublicLang, PublicCopy> = {
  ru: {
    navLabel: "Основная навигация",
    navAbout: "О приложении",
    navDownload: "Скачать",
    navPartners: "Партнерам",
    langLabel: "Язык",
    heroTitle: "Платформа для дайверов, инструкторов и дайв-центров",
    heroBody:
      "Карта погружений, бронирования и журнал в одном приложении. Для бизнеса — заявка в каталог: после проверки карточка появится у пользователей DiveHub.",
    heroPhotoCaption: "Фото: Филиппины, 2024",
    heroPhotoAlt: "Подводная съёмка, Филиппины 2024",
    ctaDownload: "Скачать приложение",
    ctaPartner: "Заявка для дайв-центра или магазина",
    aboutTitle: "Кратко о DiveHub",
    aboutBody:
      "Мобильное приложение объединяет любителей подводного мира и профессиональные площадки: от поиска точек до бронирований и сообщества.",
    featureMapTitle: "Карта и каталог",
    featureMapText: "Находите дайв-сайты и центры, планируйте погружения и открывайте новые локации.",
    featureMapAlt: "Подводная съёмка, Филиппины",
    featureBookTitle: "Бронирования и журнал",
    featureBookText: "Записывайтесь на дайвинг, ведите журнал погружений и историю активности.",
    featureBookAlt: "Подводный мир",
    featureBizTitle: "Для бизнеса",
    featureBizText: "Дайв-центры и магазины подключаются к каталогу после верификации супер-админом.",
    featureBizAlt: "Дайвинг, Филиппины",
    downloadTitle: "Скачать приложение",
    downloadBody:
      "Кнопки ниже открывают магазин приложений или страницу загрузки Android.",
    downloadPhotoAlt: "Подводная съёмка для блока «Скачать»",
    storeOnAppStore: "Загрузить в",
    storeGetItOn: "Доступно в",
    storeDownload: "Скачать",
    bizTitle: "Дайв-центру или магазину",
    bizBody: "Подайте заявку на подключение к каталогу — отдельная страница с формой и картой точки.",
    bizCta: "Открыть форму заявки",
    footerPartner: "Анкета партнера",
    footerDownload: "Скачать приложение",
    cookieBody:
      "Мы используем обязательные cookie для работы сайта и, с вашего согласия, аналитические cookie для улучшения сервиса. Подробнее в",
    cookiePrivacy: "Политике конфиденциальности",
    cookieEssential: "Только обязательные",
    cookieAccept: "Принять",
    backHome: "На главную",
    faqTitle: "Частые вопросы DiveHub",
    faqPrivacy: "политика конфиденциальности",
    faqAgreement: "пользовательское соглашение",
    faqAndroid: "Android APK",
    faqDocsLead: "Документы:",
    apkReady: "Скачайте актуальную сборку. Если Android предупредит о неизвестном источнике — разрешите установку из браузера в настройках.",
    apkMissing: "Сборка ещё не опубликована на этом сервере. Зайдите позже или напишите на support@dive-hub.ru.",
    apkDownload: "Скачать APK",
    apkUnavailable: "APK ещё не опубликован",
    apkShaMissing: "ещё не опубликован",
    apkSize: "Размер",
    apkPublished: "Опубликовано (UTC)",
    apkChecksum: "Контрольная сумма",
    faqs: [
      { q: "Как забронировать дайв?", a: "Откройте «Исследовать», выберите дайв-сайт, центр или поездку и пройдите мастер бронирования. Заявка уходит центру и появляется в списке бронирований." },
      { q: "Как записать погружение в журнал?", a: "В разделе «Журнал» нажмите «Добавить погружение», укажите дайв-сайт или точку на карте, глубину, время и при желании фото." },
      { q: "Как добавить друзей?", a: "В «Бадди» найдите человека по имени (не короче двух символов) и отправьте запрос. После принятия можно открыть профиль и написать в чат." },
      { q: "Где политика и условия?", a: "Актуальные документы — политика конфиденциальности и пользовательское соглашение на этом сайте." },
      { q: "Как связаться с поддержкой?", a: "Пишите на support@dive-hub.ru или через форму в приложении: Профиль → Помощь." },
    ],
  },
  en: {
    navLabel: "Main navigation",
    navAbout: "About",
    navDownload: "Download",
    navPartners: "Partners",
    langLabel: "Language",
    heroTitle: "A platform for divers, instructors, and dive centers",
    heroBody:
      "Dive map, bookings, and a logbook in one app. Businesses apply to the catalog: after review, the listing appears for DiveHub users.",
    heroPhotoCaption: "Photo: Philippines, 2024",
    heroPhotoAlt: "Underwater photo, Philippines 2024",
    ctaDownload: "Download the app",
    ctaPartner: "Apply as a dive center or shop",
    aboutTitle: "About DiveHub",
    aboutBody:
      "The mobile app brings divers and professional sites together, from finding spots to bookings and the community.",
    featureMapTitle: "Map and catalog",
    featureMapText: "Find dive sites and centers, plan dives, and discover new locations.",
    featureMapAlt: "Underwater photo, Philippines",
    featureBookTitle: "Bookings and logbook",
    featureBookText: "Book dives, keep a dive log, and track your activity.",
    featureBookAlt: "Underwater world",
    featureBizTitle: "For business",
    featureBizText: "Dive centers and shops join the catalog after super-admin verification.",
    featureBizAlt: "Diving, Philippines",
    downloadTitle: "Download the app",
    downloadBody:
      "The buttons below open the store or the Android download page.",
    downloadPhotoAlt: "Underwater photo for the download section",
    storeOnAppStore: "Download on the",
    storeGetItOn: "Get it on",
    storeDownload: "Download",
    bizTitle: "Dive center or shop",
    bizBody: "Apply to join the catalog — a separate page with a form and a map pin.",
    bizCta: "Open the application form",
    footerPartner: "Partner application",
    footerDownload: "Download the app",
    cookieBody:
      "We use essential cookies to run the site and, with your consent, analytics cookies to improve the service. Details are in the",
    cookiePrivacy: "Privacy Policy",
    cookieEssential: "Essential only",
    cookieAccept: "Accept",
    backHome: "Home",
    faqTitle: "DiveHub FAQ",
    faqPrivacy: "Privacy Policy",
    faqAgreement: "Terms of Service",
    faqAndroid: "Android APK",
    faqDocsLead: "Documents:",
    apkReady: "Download the current build. If Android warns about an unknown source, allow installs from the browser in settings.",
    apkMissing: "This server does not have a published build yet. Check back later or email support@dive-hub.ru.",
    apkDownload: "Download APK",
    apkUnavailable: "APK is not published yet",
    apkShaMissing: "not published yet",
    apkSize: "Size",
    apkPublished: "Published (UTC)",
    apkChecksum: "Checksum",
    faqs: [
      { q: "How do I book a dive?", a: "Open Explore, choose a dive site, center, or trip, and finish the booking wizard. The request goes to the center and appears in your bookings." },
      { q: "How do I log a dive?", a: "In Logbook, tap Add dive, set a dive site or a map point, depth, time, and photos if you want." },
      { q: "How do I add friends?", a: "In Buddies, search by name (at least two characters) and send a request. After they accept, you can open the profile and chat." },
      { q: "Where are the policy and terms?", a: "The current Privacy Policy and Terms of Service are on this website." },
      { q: "How do I contact support?", a: "Email support@dive-hub.ru or use the in-app form: Profile → Help." },
    ],
  },
  es: {
    navLabel: "Navegación principal",
    navAbout: "La app",
    navDownload: "Descargar",
    navPartners: "Socios",
    langLabel: "Idioma",
    heroTitle: "Plataforma para buceadores, instructores y centros de buceo",
    heroBody:
      "Mapa de inmersiones, reservas y diario en una app. Los negocios solicitan entrar al catálogo: tras la revisión, la ficha aparece para los usuarios de DiveHub.",
    heroPhotoCaption: "Foto: Filipinas, 2024",
    heroPhotoAlt: "Foto submarina, Filipinas 2024",
    ctaDownload: "Descargar la app",
    ctaPartner: "Solicitud para centro o tienda",
    aboutTitle: "Sobre DiveHub",
    aboutBody:
      "La app móvil une a aficionados y sitios profesionales: desde buscar puntos hasta reservas y la comunidad.",
    featureMapTitle: "Mapa y catálogo",
    featureMapText: "Encuentra sitios y centros, planifica inmersiones y descubre lugares nuevos.",
    featureMapAlt: "Foto submarina, Filipinas",
    featureBookTitle: "Reservas y diario",
    featureBookText: "Reserva inmersiones, lleva tu diario y el historial de actividad.",
    featureBookAlt: "Mundo submarino",
    featureBizTitle: "Para negocios",
    featureBizText: "Los centros y tiendas entran al catálogo tras la verificación del superadministrador.",
    featureBizAlt: "Buceo, Filipinas",
    downloadTitle: "Descargar la app",
    downloadBody:
      "Los botones de abajo abren la tienda o la página de descarga de Android.",
    downloadPhotoAlt: "Foto submarina de la sección de descarga",
    storeOnAppStore: "Descargar en",
    storeGetItOn: "Disponible en",
    storeDownload: "Descargar",
    bizTitle: "Centro o tienda de buceo",
    bizBody: "Solicita unirte al catálogo: una página con formulario y un punto en el mapa.",
    bizCta: "Abrir el formulario",
    footerPartner: "Solicitud de socio",
    footerDownload: "Descargar la app",
    cookieBody:
      "Usamos cookies esenciales para el sitio y, con tu consentimiento, cookies de analítica para mejorar el servicio. Más en la",
    cookiePrivacy: "Política de privacidad",
    cookieEssential: "Solo esenciales",
    cookieAccept: "Aceptar",
    backHome: "Inicio",
    faqTitle: "Preguntas frecuentes de DiveHub",
    faqPrivacy: "política de privacidad",
    faqAgreement: "condiciones de uso",
    faqAndroid: "APK de Android",
    faqDocsLead: "Documentos:",
    apkReady: "Descarga la compilación actual. Si Android avisa de un origen desconocido, permite la instalación desde el navegador en ajustes.",
    apkMissing: "Esta compilación aún no está publicada en este servidor. Vuelve más tarde o escribe a support@dive-hub.ru.",
    apkDownload: "Descargar APK",
    apkUnavailable: "El APK aún no está publicado",
    apkShaMissing: "aún no publicado",
    apkSize: "Tamaño",
    apkPublished: "Publicado (UTC)",
    apkChecksum: "Suma de comprobación",
    faqs: [
      { q: "¿Cómo reservo un buceo?", a: "Abre Explorar, elige un sitio, un centro o un viaje y completa el asistente. La solicitud llega al centro y aparece en tus reservas." },
      { q: "¿Cómo registro una inmersión?", a: "En Diario pulsa Añadir inmersión, indica el sitio de buceo o un punto del mapa, la profundidad, el tiempo y, si quieres, fotos." },
      { q: "¿Cómo añado amigos?", a: "En Compañeros busca por nombre (al menos dos caracteres) y envía una solicitud. Cuando la acepte, puedes abrir el perfil y chatear." },
      { q: "¿Dónde están la política y las condiciones?", a: "La política de privacidad y las condiciones vigentes están en este sitio." },
      { q: "¿Cómo contactar con soporte?", a: "Escribe a support@dive-hub.ru o usa el formulario de la app: Perfil → Ayuda." },
    ],
  },
  de: {
    navLabel: "Hauptnavigation",
    navAbout: "Über die App",
    navDownload: "Herunterladen",
    navPartners: "Partner",
    langLabel: "Sprache",
    heroTitle: "Plattform für Taucher, Instruktoren und Tauchbasen",
    heroBody:
      "Tauchkarte, Buchungen und Logbuch in einer App. Betriebe bewerben sich für den Katalog: nach der Prüfung erscheint der Eintrag für DiveHub-Nutzer.",
    heroPhotoCaption: "Foto: Philippinen, 2024",
    heroPhotoAlt: "Unterwasserfoto, Philippinen 2024",
    ctaDownload: "App herunterladen",
    ctaPartner: "Antrag für Basis oder Shop",
    aboutTitle: "Kurz über DiveHub",
    aboutBody:
      "Die App verbindet Taucher und professionelle Standorte: von der Suche über Buchungen bis zur Community.",
    featureMapTitle: "Karte und Katalog",
    featureMapText: "Tauchplätze und Basen finden, Tauchgänge planen und neue Orte entdecken.",
    featureMapAlt: "Unterwasserfoto, Philippinen",
    featureBookTitle: "Buchungen und Logbuch",
    featureBookText: "Tauchgänge buchen, ein Logbuch führen und die Aktivität nachverfolgen.",
    featureBookAlt: "Unterwasserwelt",
    featureBizTitle: "Für Betriebe",
    featureBizText: "Tauchbasen und Shops kommen nach Prüfung durch den Super-Admin in den Katalog.",
    featureBizAlt: "Tauchen, Philippinen",
    downloadTitle: "App herunterladen",
    downloadBody:
      "Die Schaltflächen unten öffnen den Store oder die Android-Downloadseite.",
    downloadPhotoAlt: "Unterwasserfoto für den Download-Bereich",
    storeOnAppStore: "Laden im",
    storeGetItOn: "Jetzt bei",
    storeDownload: "Herunterladen",
    bizTitle: "Tauchbasis oder Shop",
    bizBody: "Katalog-Antrag stellen — eigene Seite mit Formular und Kartenpunkt.",
    bizCta: "Antragsformular öffnen",
    footerPartner: "Partnerantrag",
    footerDownload: "App herunterladen",
    cookieBody:
      "Wir verwenden notwendige Cookies für den Betrieb und, mit Ihrer Zustimmung, Analyse-Cookies zur Verbesserung. Details in der",
    cookiePrivacy: "Datenschutzerklärung",
    cookieEssential: "Nur notwendige",
    cookieAccept: "Akzeptieren",
    backHome: "Startseite",
    faqTitle: "DiveHub FAQ",
    faqPrivacy: "Datenschutzerklärung",
    faqAgreement: "Nutzungsbedingungen",
    faqAndroid: "Android-APK",
    faqDocsLead: "Dokumente:",
    apkReady: "Lade den aktuellen Build. Warnt Android vor einer unbekannten Quelle, erlaube die Installation aus dem Browser in den Einstellungen.",
    apkMissing: "Auf diesem Server ist noch kein Build veröffentlicht. Schau später wieder vorbei oder schreib an support@dive-hub.ru.",
    apkDownload: "APK herunterladen",
    apkUnavailable: "APK ist noch nicht veröffentlicht",
    apkShaMissing: "noch nicht veröffentlicht",
    apkSize: "Größe",
    apkPublished: "Veröffentlicht (UTC)",
    apkChecksum: "Prüfsumme",
    faqs: [
      { q: "Wie buche ich einen Tauchgang?", a: "Öffne Erkunden, wähle einen Tauchplatz, ein Tauchzentrum oder eine Reise und schließe den Assistenten ab. Die Anfrage geht an das Zentrum und erscheint in deinen Buchungen." },
      { q: "Wie trage ich einen Tauchgang ein?", a: "Im Logbuch auf Tauchgang hinzufügen tippen, Tauchplatz oder Kartenpunkt, Tiefe, Zeit und optional Fotos angeben." },
      { q: "Wie füge ich Freunde hinzu?", a: "Unter Buddys nach dem Namen suchen (mindestens zwei Zeichen) und eine Anfrage senden. Nach der Annahme kannst du das Profil öffnen und chatten." },
      { q: "Wo sind Datenschutz und Bedingungen?", a: "Die aktuelle Datenschutzerklärung und die Nutzungsbedingungen stehen auf dieser Website." },
      { q: "Wie erreiche ich den Support?", a: "Schreib an support@dive-hub.ru oder nutze das Formular in der App: Profil → Hilfe." },
    ],
  },
  fr: {
    navLabel: "Navigation principale",
    navAbout: "L’application",
    navDownload: "Télécharger",
    navPartners: "Partenaires",
    langLabel: "Langue",
    heroTitle: "Plateforme pour plongeurs, instructeurs et centres de plongée",
    heroBody:
      "Carte, réservations et carnet de plongée dans une seule app. Les professionnels demandent à rejoindre le catalogue : après vérification, la fiche apparaît pour les utilisateurs DiveHub.",
    heroPhotoCaption: "Photo : Philippines, 2024",
    heroPhotoAlt: "Photo sous-marine, Philippines 2024",
    ctaDownload: "Télécharger l’app",
    ctaPartner: "Demande pour un centre ou un magasin",
    aboutTitle: "DiveHub en bref",
    aboutBody:
      "L’application relie passionnés et sites professionnels, de la recherche de spots aux réservations et à la communauté.",
    featureMapTitle: "Carte et catalogue",
    featureMapText: "Trouvez sites et centres, planifiez vos plongées et découvrez de nouveaux lieux.",
    featureMapAlt: "Photo sous-marine, Philippines",
    featureBookTitle: "Réservations et carnet",
    featureBookText: "Réservez, tenez votre carnet et suivez votre activité.",
    featureBookAlt: "Monde sous-marin",
    featureBizTitle: "Pour les pros",
    featureBizText: "Centres et magasins rejoignent le catalogue après vérification par le super-admin.",
    featureBizAlt: "Plongée, Philippines",
    downloadTitle: "Télécharger l’app",
    downloadBody:
      "Les boutons ci-dessous ouvrent la boutique ou la page de téléchargement Android.",
    downloadPhotoAlt: "Photo sous-marine de la section téléchargement",
    storeOnAppStore: "Télécharger dans",
    storeGetItOn: "Disponible sur",
    storeDownload: "Télécharger",
    bizTitle: "Centre ou magasin",
    bizBody: "Demandez à rejoindre le catalogue — page dédiée avec formulaire et point sur la carte.",
    bizCta: "Ouvrir le formulaire",
    footerPartner: "Demande partenaire",
    footerDownload: "Télécharger l’app",
    cookieBody:
      "Nous utilisons des cookies essentiels et, avec votre accord, des cookies d’analyse pour améliorer le service. Détails dans la",
    cookiePrivacy: "Politique de confidentialité",
    cookieEssential: "Essentiels seulement",
    cookieAccept: "Accepter",
    backHome: "Accueil",
    faqTitle: "FAQ DiveHub",
    faqPrivacy: "politique de confidentialité",
    faqAgreement: "conditions d’utilisation",
    faqAndroid: "APK Android",
    faqDocsLead: "Documents :",
    apkReady: "Téléchargez la version actuelle. Si Android signale une source inconnue, autorisez l’installation depuis le navigateur dans les réglages.",
    apkMissing: "Aucune version n’est encore publiée sur ce serveur. Revenez plus tard ou écrivez à support@dive-hub.ru.",
    apkDownload: "Télécharger l’APK",
    apkUnavailable: "L’APK n’est pas encore publié",
    apkShaMissing: "pas encore publié",
    apkSize: "Taille",
    apkPublished: "Publié (UTC)",
    apkChecksum: "Somme de contrôle",
    faqs: [
      { q: "Comment réserver une plongée ?", a: "Ouvrez Explorer, choisissez un site, un centre ou un voyage, puis terminez l’assistant. La demande part au centre et apparaît dans vos réservations." },
      { q: "Comment noter une plongée ?", a: "Dans le carnet, touchez Ajouter une plongée, indiquez le site de plongée ou un point sur la carte, la profondeur, la durée et, si vous voulez, des photos." },
      { q: "Comment ajouter des amis ?", a: "Dans Binômes, cherchez par nom (au moins deux caractères) et envoyez une demande. Après acceptation, le profil et le chat sont disponibles." },
      { q: "Où sont la politique et les conditions ?", a: "La politique de confidentialité et les conditions en vigueur sont sur ce site." },
      { q: "Comment contacter le support ?", a: "Écrivez à support@dive-hub.ru ou utilisez le formulaire dans l’app : Profil → Aide." },
    ],
  },
  zh: {
    navLabel: "主导航",
    navAbout: "关于应用",
    navDownload: "下载",
    navPartners: "合作伙伴",
    langLabel: "语言",
    heroTitle: "面向潜水员、教练和潜水中心的平台",
    heroBody:
      "一张应用里完成潜点地图、预订和潜水日志。商家申请加入目录，审核通过后会展示给 DiveHub 用户。",
    heroPhotoCaption: "照片：菲律宾，2024",
    heroPhotoAlt: "水下照片，菲律宾 2024",
    ctaDownload: "下载应用",
    ctaPartner: "潜水中心或商店申请",
    aboutTitle: "关于 DiveHub",
    aboutBody: "这款应用把潜水爱好者和专业场地连在一起：从找潜点、预订到社区。",
    featureMapTitle: "地图与目录",
    featureMapText: "查找潜点和中心，计划潜水，发现新地点。",
    featureMapAlt: "水下照片，菲律宾",
    featureBookTitle: "预订与日志",
    featureBookText: "预约潜水，记录日志，查看活动历史。",
    featureBookAlt: "水下世界",
    featureBizTitle: "面向商家",
    featureBizText: "潜水中心和商店经超级管理员核验后加入目录。",
    featureBizAlt: "潜水，菲律宾",
    downloadTitle: "下载应用",
    downloadBody: "下面的按钮会打开应用商店或 Android 下载页。",
    downloadPhotoAlt: "下载区块的水下照片",
    storeOnAppStore: "下载于",
    storeGetItOn: "获取于",
    storeDownload: "下载",
    bizTitle: "潜水中心或商店",
    bizBody: "申请加入目录——单独页面包含表单和地图位置。",
    bizCta: "打开申请表",
    footerPartner: "合作申请",
    footerDownload: "下载应用",
    cookieBody: "我们使用必要 Cookie 维持网站运行；在您同意后，也会使用分析 Cookie 改进服务。详见",
    cookiePrivacy: "隐私政策",
    cookieEssential: "仅必要",
    cookieAccept: "接受",
    backHome: "首页",
    faqTitle: "DiveHub 常见问题",
    faqPrivacy: "隐私政策",
    faqAgreement: "用户协议",
    faqAndroid: "Android APK",
    faqDocsLead: "文档：",
    apkReady: "下载当前版本。如果 Android 提示未知来源，请在设置中允许从浏览器安装。",
    apkMissing: "此服务器尚未发布安装包。请稍后再来，或写信至 support@dive-hub.ru。",
    apkDownload: "下载 APK",
    apkUnavailable: "APK 尚未发布",
    apkShaMissing: "尚未发布",
    apkSize: "大小",
    apkPublished: "发布时间 (UTC)",
    apkChecksum: "校验和",
    faqs: [
      { q: "如何预订潜水？", a: "打开「探索」，选择潜点、潜水中心或行程，完成预订向导。申请会发给中心，并出现在你的预订里。" },
      { q: "如何记录一次潜水？", a: "在日志中点添加潜水，填写潜点或地图位置、深度、时间，也可以加照片。" },
      { q: "如何添加好友？", a: "在「搭伴」里按姓名搜索（至少两个字符）并发送请求。对方接受后可以打开资料并聊天。" },
      { q: "政策和条款在哪里？", a: "当前的隐私政策和用户协议都在本网站上。" },
      { q: "如何联系支持？", a: "写信到 support@dive-hub.ru，或在应用里打开 个人资料 → 帮助。" },
    ],
  },
  ar: {
    navLabel: "التنقل الرئيسي",
    navAbout: "عن التطبيق",
    navDownload: "تنزيل",
    navPartners: "الشركاء",
    langLabel: "اللغة",
    heroTitle: "منصة للغواصين والمدربين ومراكز الغوص",
    heroBody:
      "خريطة غوص وحجوزات وسجل في تطبيق واحد. تتقدم الأنشطة بطلب للانضمام إلى الدليل، وبعد المراجعة تظهر البطاقة لمستخدمي DiveHub.",
    heroPhotoCaption: "صورة: الفلبين، 2024",
    heroPhotoAlt: "صورة تحت الماء، الفلبين 2024",
    ctaDownload: "تنزيل التطبيق",
    ctaPartner: "طلب لمركز غوص أو متجر",
    aboutTitle: "نبذة عن DiveHub",
    aboutBody: "يجمع التطبيق الهواة والمواقع المهنية: من البحث عن المواقع إلى الحجوزات والمجتمع.",
    featureMapTitle: "الخريطة والدليل",
    featureMapText: "اعثر على مواقع ومراكز الغوص، وخطط للغوص، واكتشف أماكن جديدة.",
    featureMapAlt: "صورة تحت الماء، الفلبين",
    featureBookTitle: "الحجوزات والسجل",
    featureBookText: "احجز الغوص، واحتفظ بسجل الغطسات وتاريخ النشاط.",
    featureBookAlt: "عالم تحت الماء",
    featureBizTitle: "للأعمال",
    featureBizText: "تنضم مراكز الغوص والمتاجر إلى الدليل بعد تحقق المشرف الأعلى.",
    featureBizAlt: "غوص، الفلبين",
    downloadTitle: "تنزيل التطبيق",
    downloadBody:
      "الأزرار في الأسفل تفتح المتجر أو صفحة تنزيل Android.",
    downloadPhotoAlt: "صورة تحت الماء لقسم التنزيل",
    storeOnAppStore: "التنزيل من",
    storeGetItOn: "متوفر على",
    storeDownload: "تنزيل",
    bizTitle: "مركز غوص أو متجر",
    bizBody: "قدّم طلب الانضمام إلى الدليل — صفحة مستقلة فيها نموذج ونقطة على الخريطة.",
    bizCta: "فتح نموذج الطلب",
    footerPartner: "طلب الشريك",
    footerDownload: "تنزيل التطبيق",
    cookieBody:
      "نستخدم ملفات تعريف الارتباط الضرورية لتشغيل الموقع، وبموافقتك ملفات التحليل لتحسين الخدمة. التفاصيل في",
    cookiePrivacy: "سياسة الخصوصية",
    cookieEssential: "الضرورية فقط",
    cookieAccept: "قبول",
    backHome: "الرئيسية",
    faqTitle: "أسئلة DiveHub الشائعة",
    faqPrivacy: "سياسة الخصوصية",
    faqAgreement: "شروط الاستخدام",
    faqAndroid: "ملف Android APK",
    faqDocsLead: "المستندات:",
    apkReady: "نزّل الإصدار الحالي. إذا حذّر Android من مصدر غير معروف، اسمح بالتثبيت من المتصفح في الإعدادات.",
    apkMissing: "لم يُنشر إصدار على هذا الخادم بعد. عُد لاحقًا أو راسل support@dive-hub.ru.",
    apkDownload: "تنزيل APK",
    apkUnavailable: "ملف APK غير منشور بعد",
    apkShaMissing: "غير منشور بعد",
    apkSize: "الحجم",
    apkPublished: "تاريخ النشر (UTC)",
    apkChecksum: "المجموع الاختباري",
    faqs: [
      { q: "كيف أحجز غوصة؟", a: "افتح «استكشاف»، اختر موقع غوص أو مركزًا أو رحلة، وأكمل معالج الحجز. يصل الطلب إلى المركز ويظهر في حجوزاتك." },
      { q: "كيف أسجّل غوصة؟", a: "في السجل اضغط إضافة غوصة، وحدد موقع الغوص أو نقطة على الخريطة والعمق والوقت، ويمكنك إضافة صور." },
      { q: "كيف أضيف أصدقاء؟", a: "في «بادي» ابحث بالاسم (حرفان على الأقل) وأرسل طلبًا. بعد القبول يمكنك فتح الملف والدردشة." },
      { q: "أين السياسة والشروط؟", a: "سياسة الخصوصية وشروط الاستخدام الحالية موجودة على هذا الموقع." },
      { q: "كيف أتواصل مع الدعم؟", a: "راسل support@dive-hub.ru أو استخدم النموذج في التطبيق: الملف الشخصي → المساعدة." },
    ],
  },
};

export function isPublicLang(value: string | null | undefined): value is PublicLang {
  return PUBLIC_LANGS.includes(value as PublicLang);
}
