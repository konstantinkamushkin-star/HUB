import type { PublicLang } from "@/lib/public-copy";

export type ContributionsCopy = {
  typeCorrection: string;
  typeNew: string;
  statusPending: string;
  statusApproved: string;
  statusRejected: string;
  filterPending: string;
  filterApproved: string;
  filterRejected: string;
  filterAll: string;
  address: string;
  description: string;
  coordinates: string;
  map: string;
  depth: string;
  difficulty: string;
  siteTypes: string;
  access: string;
  marine: string;
  attachments: string;
  photos: (n: number) => string;
  videos: (n: number) => string;
  allFields: string;
  messagesError: string;
  loadError: string;
  chatError: string;
  emptyServer: string;
  sendError: string;
  copyFailed: string;
  applyError: string;
  rejectError: string;
  title: string;
  buildHint: string;
  intro: string;
  status: string;
  empty: string;
  siteId: (id: string) => string;
  siteName: (name: string) => string;
  authorComment: string;
  rejection: (reason: string) => string;
  chatAuthor: string;
  approve: string;
  reject: string;
  rejectTitle: string;
  rejectHint: string;
  chatTitle: string;
  chatIntro: string;
  preparing: string;
  authorEmail: string;
  appLink: string;
  copy: string;
  conversationId: string;
  chatMissing: string;
  loadingMessages: string;
  noMessages: string;
  participant: string;
  messagePlaceholder: string;
  send: string;
  close: string;
};

const COPY: Record<PublicLang, ContributionsCopy> = {
  ru: {
    typeCorrection: "Исправление",
    typeNew: "Новый сайт",
    statusPending: "Ожидает",
    statusApproved: "Принято",
    statusRejected: "Отклонено",
    filterPending: "Ожидают",
    filterApproved: "Принятые",
    filterRejected: "Отклонённые",
    filterAll: "Все",
    address: "Адрес",
    description: "Описание",
    coordinates: "Координаты",
    map: "Карта ↗",
    depth: "Глубина, м",
    difficulty: "Сложность",
    siteTypes: "Типы сайта",
    access: "Доступ",
    marine: "Обитатели / интерес",
    attachments: "Вложения",
    photos: (n) => ` · ${n} фото`,
    videos: (n) => ` · ${n} видео`,
    allFields: "Все поля (JSON)",
    messagesError: "Не удалось загрузить сообщения",
    loadError: "Не удалось загрузить заявки",
    chatError: "Не удалось получить чат",
    emptyServer: "Пустой ответ сервера",
    sendError: "Не удалось отправить",
    copyFailed: "Не удалось скопировать — выделите ссылку вручную",
    applyError: "Не удалось применить",
    rejectError: "Не удалось отклонить",
    title: "Заявки на дайв-сайты",
    buildHint: "Версия этой страницы",
    intro:
      "Новые точки и правки карточек из приложения. Модераторы: ADMIN и SUPER_ADMIN. Чат с автором ведётся в приложении DiveHub — нажмите «Чат с автором», скопируйте ссылку и откройте её на телефоне с установленным приложением.",
    status: "Статус",
    empty: "Нет записей.",
    siteId: (id) => `ID дайв-сайта: ${id}`,
    siteName: (name) => `Дайв-сайт: ${name}`,
    authorComment: "Комментарий автора",
    rejection: (reason) => `Причина отклонения: ${reason}`,
    chatAuthor: "Чат с автором",
    approve: "Одобрить",
    reject: "Отклонить",
    rejectTitle: "Отклонить заявку",
    rejectHint: "Укажите причину (необязательно).",
    chatTitle: "Чат по заявке",
    chatIntro:
      "Тот же тред, что в приложении: автор заявки и поддержка. Ниже можно писать из браузера.",
    preparing: "Подготовка чата…",
    authorEmail: "Email автора:",
    appLink: "Ссылка в приложение",
    copy: "Копировать",
    conversationId: "ID беседы:",
    chatMissing:
      "Чат ещё не создан. На сервере задайте пользователя поддержки: переменная окружения DIVE_SITE_SUPPORT_ADMIN_USER_ID (UUID) или убедитесь, что в базе есть ADMIN / SUPER_ADMIN.",
    loadingMessages: "Загрузка сообщений…",
    noMessages: "Пока нет сообщений — напишите первым.",
    participant: "Участник",
    messagePlaceholder: "Сообщение автору…",
    send: "Отправить",
    close: "Закрыть",
  },
  en: {
    typeCorrection: "Correction",
    typeNew: "New site",
    statusPending: "Pending",
    statusApproved: "Approved",
    statusRejected: "Rejected",
    filterPending: "Pending",
    filterApproved: "Approved",
    filterRejected: "Rejected",
    filterAll: "All",
    address: "Address",
    description: "Description",
    coordinates: "Coordinates",
    map: "Map ↗",
    depth: "Depth, m",
    difficulty: "Difficulty",
    siteTypes: "Site types",
    access: "Access",
    marine: "Marine life",
    attachments: "Attachments",
    photos: (n) => ` · ${n} photos`,
    videos: (n) => ` · ${n} videos`,
    allFields: "All fields (JSON)",
    messagesError: "Could not load messages",
    loadError: "Could not load submissions",
    chatError: "Could not open the chat",
    emptyServer: "Empty server response",
    sendError: "Could not send",
    copyFailed: "Could not copy — select the link manually",
    applyError: "Could not apply",
    rejectError: "Could not reject",
    title: "Dive site submissions",
    buildHint: "Version of this page",
    intro:
      "New places and card edits from the app. Moderators: ADMIN and SUPER_ADMIN. The chat with the author lives in DiveHub — choose Chat with author, copy the link, and open it on a phone with the app installed.",
    status: "Status",
    empty: "No records.",
    siteId: (id) => `Dive site ID: ${id}`,
    siteName: (name) => `Dive site: ${name}`,
    authorComment: "Author comment",
    rejection: (reason) => `Rejection reason: ${reason}`,
    chatAuthor: "Chat with author",
    approve: "Approve",
    reject: "Reject",
    rejectTitle: "Reject submission",
    rejectHint: "Add a reason (optional).",
    chatTitle: "Submission chat",
    chatIntro:
      "The same thread as in the app: the author and support. You can write from the browser below.",
    preparing: "Opening the chat…",
    authorEmail: "Author email:",
    appLink: "Link into the app",
    copy: "Copy",
    conversationId: "Conversation ID:",
    chatMissing:
      "The chat does not exist yet. Set the support user on the server: DIVE_SITE_SUPPORT_ADMIN_USER_ID (UUID), or make sure an ADMIN / SUPER_ADMIN exists.",
    loadingMessages: "Loading messages…",
    noMessages: "No messages yet — write the first one.",
    participant: "Participant",
    messagePlaceholder: "Message to the author…",
    send: "Send",
    close: "Close",
  },
  es: {
    typeCorrection: "Corrección",
    typeNew: "Sitio nuevo",
    statusPending: "Pendiente",
    statusApproved: "Aceptada",
    statusRejected: "Rechazada",
    filterPending: "Pendientes",
    filterApproved: "Aceptadas",
    filterRejected: "Rechazadas",
    filterAll: "Todas",
    address: "Dirección",
    description: "Descripción",
    coordinates: "Coordenadas",
    map: "Mapa ↗",
    depth: "Profundidad, m",
    difficulty: "Dificultad",
    siteTypes: "Tipos de sitio",
    access: "Acceso",
    marine: "Vida marina",
    attachments: "Adjuntos",
    photos: (n) => ` · ${n} fotos`,
    videos: (n) => ` · ${n} vídeos`,
    allFields: "Todos los campos (JSON)",
    messagesError: "No se pudieron cargar los mensajes",
    loadError: "No se pudieron cargar las solicitudes",
    chatError: "No se pudo abrir el chat",
    emptyServer: "Respuesta vacía del servidor",
    sendError: "No se pudo enviar",
    copyFailed: "No se pudo copiar: selecciona el enlace a mano",
    applyError: "No se pudo aplicar",
    rejectError: "No se pudo rechazar",
    title: "Solicitudes de sitios de buceo",
    buildHint: "Versión de esta página",
    intro:
      "Sitios nuevos y correcciones de fichas desde la app. Moderadores: ADMIN y SUPER_ADMIN. El chat con el autor está en DiveHub: pulsa Chat con el autor, copia el enlace y ábrelo en un teléfono con la app.",
    status: "Estado",
    empty: "No hay registros.",
    siteId: (id) => `ID del sitio de buceo: ${id}`,
    siteName: (name) => `Sitio de buceo: ${name}`,
    authorComment: "Comentario del autor",
    rejection: (reason) => `Motivo del rechazo: ${reason}`,
    chatAuthor: "Chat con el autor",
    approve: "Aprobar",
    reject: "Rechazar",
    rejectTitle: "Rechazar solicitud",
    rejectHint: "Indica un motivo (opcional).",
    chatTitle: "Chat de la solicitud",
    chatIntro:
      "El mismo hilo que en la app: el autor y soporte. Abajo puedes escribir desde el navegador.",
    preparing: "Abriendo el chat…",
    authorEmail: "Email del autor:",
    appLink: "Enlace a la app",
    copy: "Copiar",
    conversationId: "ID de la conversación:",
    chatMissing:
      "El chat aún no existe. Define el usuario de soporte en el servidor: DIVE_SITE_SUPPORT_ADMIN_USER_ID (UUID), o comprueba que haya un ADMIN / SUPER_ADMIN.",
    loadingMessages: "Cargando mensajes…",
    noMessages: "Aún no hay mensajes: escribe el primero.",
    participant: "Participante",
    messagePlaceholder: "Mensaje al autor…",
    send: "Enviar",
    close: "Cerrar",
  },
  de: {
    typeCorrection: "Korrektur",
    typeNew: "Neuer Platz",
    statusPending: "Offen",
    statusApproved: "Angenommen",
    statusRejected: "Abgelehnt",
    filterPending: "Offene",
    filterApproved: "Angenommene",
    filterRejected: "Abgelehnte",
    filterAll: "Alle",
    address: "Adresse",
    description: "Beschreibung",
    coordinates: "Koordinaten",
    map: "Karte ↗",
    depth: "Tiefe, m",
    difficulty: "Schwierigkeit",
    siteTypes: "Platztypen",
    access: "Zugang",
    marine: "Meeresleben",
    attachments: "Anhänge",
    photos: (n) => ` · ${n} Fotos`,
    videos: (n) => ` · ${n} Videos`,
    allFields: "Alle Felder (JSON)",
    messagesError: "Nachrichten konnten nicht geladen werden",
    loadError: "Einreichungen konnten nicht geladen werden",
    chatError: "Chat konnte nicht geöffnet werden",
    emptyServer: "Leere Serverantwort",
    sendError: "Senden fehlgeschlagen",
    copyFailed: "Kopieren fehlgeschlagen — Link manuell markieren",
    applyError: "Konnte nicht übernommen werden",
    rejectError: "Ablehnen fehlgeschlagen",
    title: "Einreichungen zu Tauchplätzen",
    buildHint: "Version dieser Seite",
    intro:
      "Neue Tauchplätze und Kartenkorrekturen aus der App. Moderatoren: ADMIN und SUPER_ADMIN. Der Chat mit der Person läuft in DiveHub — Chat mit Autor wählen, Link kopieren und auf einem Telefon mit der App öffnen.",
    status: "Status",
    empty: "Keine Einträge.",
    siteId: (id) => `Tauchplatz-ID: ${id}`,
    siteName: (name) => `Tauchplatz: ${name}`,
    authorComment: "Kommentar der Person",
    rejection: (reason) => `Ablehnungsgrund: ${reason}`,
    chatAuthor: "Chat mit Autor",
    approve: "Annehmen",
    reject: "Ablehnen",
    rejectTitle: "Einreichung ablehnen",
    rejectHint: "Grund angeben (optional).",
    chatTitle: "Chat zur Einreichung",
    chatIntro:
      "Derselbe Thread wie in der App: Autor und Support. Unten kannst du aus dem Browser schreiben.",
    preparing: "Chat wird geöffnet…",
    authorEmail: "E-Mail des Autors:",
    appLink: "Link in die App",
    copy: "Kopieren",
    conversationId: "Gesprächs-ID:",
    chatMissing:
      "Der Chat existiert noch nicht. Support-Nutzer auf dem Server setzen: DIVE_SITE_SUPPORT_ADMIN_USER_ID (UUID), oder sicherstellen, dass ein ADMIN / SUPER_ADMIN existiert.",
    loadingMessages: "Nachrichten werden geladen…",
    noMessages: "Noch keine Nachrichten — schreib die erste.",
    participant: "Teilnehmer",
    messagePlaceholder: "Nachricht an den Autor…",
    send: "Senden",
    close: "Schließen",
  },
  fr: {
    typeCorrection: "Correction",
    typeNew: "Nouveau site",
    statusPending: "En attente",
    statusApproved: "Acceptée",
    statusRejected: "Refusée",
    filterPending: "En attente",
    filterApproved: "Acceptées",
    filterRejected: "Refusées",
    filterAll: "Toutes",
    address: "Adresse",
    description: "Description",
    coordinates: "Coordonnées",
    map: "Carte ↗",
    depth: "Profondeur, m",
    difficulty: "Difficulté",
    siteTypes: "Types de site",
    access: "Accès",
    marine: "Faune marine",
    attachments: "Pièces jointes",
    photos: (n) => ` · ${n} photos`,
    videos: (n) => ` · ${n} vidéos`,
    allFields: "Tous les champs (JSON)",
    messagesError: "Impossible de charger les messages",
    loadError: "Impossible de charger les demandes",
    chatError: "Impossible d’ouvrir le chat",
    emptyServer: "Réponse vide du serveur",
    sendError: "Envoi impossible",
    copyFailed: "Copie impossible — sélectionnez le lien à la main",
    applyError: "Application impossible",
    rejectError: "Refus impossible",
    title: "Demandes de sites de plongée",
    buildHint: "Version de cette page",
    intro:
      "Nouveaux sites de plongée et corrections de fiches depuis l’application. Modérateurs : ADMIN et SUPER_ADMIN. Le chat avec l’auteur est dans DiveHub — choisissez Chat avec l’auteur, copiez le lien et ouvrez-le sur un téléphone où l’app est installée.",
    status: "Statut",
    empty: "Aucun enregistrement.",
    siteId: (id) => `ID du site de plongée : ${id}`,
    siteName: (name) => `Site de plongée : ${name}`,
    authorComment: "Commentaire de l’auteur",
    rejection: (reason) => `Motif du refus : ${reason}`,
    chatAuthor: "Chat avec l’auteur",
    approve: "Approuver",
    reject: "Refuser",
    rejectTitle: "Refuser la demande",
    rejectHint: "Indiquez un motif (facultatif).",
    chatTitle: "Chat de la demande",
    chatIntro:
      "Le même fil que dans l’application : l’auteur et l’assistance. Vous pouvez écrire depuis le navigateur ci-dessous.",
    preparing: "Ouverture du chat…",
    authorEmail: "E-mail de l’auteur :",
    appLink: "Lien vers l’application",
    copy: "Copier",
    conversationId: "ID de la conversation :",
    chatMissing:
      "Le chat n’existe pas encore. Définissez l’utilisateur d’assistance sur le serveur : DIVE_SITE_SUPPORT_ADMIN_USER_ID (UUID), ou vérifiez qu’un ADMIN / SUPER_ADMIN existe.",
    loadingMessages: "Chargement des messages…",
    noMessages: "Pas encore de messages — écrivez le premier.",
    participant: "Participant",
    messagePlaceholder: "Message à l’auteur…",
    send: "Envoyer",
    close: "Fermer",
  },
  zh: {
    typeCorrection: "更正",
    typeNew: "新潜水点",
    statusPending: "待处理",
    statusApproved: "已通过",
    statusRejected: "已拒绝",
    filterPending: "待处理",
    filterApproved: "已通过",
    filterRejected: "已拒绝",
    filterAll: "全部",
    address: "地址",
    description: "描述",
    coordinates: "坐标",
    map: "地图 ↗",
    depth: "深度（米）",
    difficulty: "难度",
    siteTypes: "站点类型",
    access: "进入方式",
    marine: "海洋生物",
    attachments: "附件",
    photos: (n) => ` · ${n} 张照片`,
    videos: (n) => ` · ${n} 个视频`,
    allFields: "全部字段（JSON）",
    messagesError: "无法加载消息",
    loadError: "无法加载申请",
    chatError: "无法打开聊天",
    emptyServer: "服务器返回为空",
    sendError: "无法发送",
    copyFailed: "无法复制——请手动选择链接",
    applyError: "无法应用",
    rejectError: "无法拒绝",
    title: "潜水点申请",
    buildHint: "此页面的版本",
    intro:
      "来自应用的新潜点和卡片修改。审核员：ADMIN 和 SUPER_ADMIN。与作者的聊天在 DiveHub 里——点「与作者聊天」，复制链接，在已安装应用的手机上打开。",
    status: "状态",
    empty: "没有记录。",
    siteId: (id) => `潜点 ID：${id}`,
    siteName: (name) => `潜点：${name}`,
    authorComment: "作者备注",
    rejection: (reason) => `拒绝原因：${reason}`,
    chatAuthor: "与作者聊天",
    approve: "通过",
    reject: "拒绝",
    rejectTitle: "拒绝申请",
    rejectHint: "填写原因（可选）。",
    chatTitle: "申请聊天",
    chatIntro: "和应用里是同一条会话：申请作者和支持人员。可以在下面用浏览器回复。",
    preparing: "正在打开聊天…",
    authorEmail: "作者邮箱：",
    appLink: "应用内链接",
    copy: "复制",
    conversationId: "会话 ID：",
    chatMissing:
      "聊天尚未创建。请在服务器上设置支持用户：环境变量 DIVE_SITE_SUPPORT_ADMIN_USER_ID（UUID），或确认数据库里有 ADMIN / SUPER_ADMIN。",
    loadingMessages: "正在加载消息…",
    noMessages: "还没有消息——先写第一条。",
    participant: "参与者",
    messagePlaceholder: "发给作者的消息…",
    send: "发送",
    close: "关闭",
  },
  ar: {
    typeCorrection: "تصحيح",
    typeNew: "موقع جديد",
    statusPending: "بانتظار",
    statusApproved: "مقبول",
    statusRejected: "مرفوض",
    filterPending: "بانتظار",
    filterApproved: "مقبولة",
    filterRejected: "مرفوضة",
    filterAll: "الكل",
    address: "العنوان",
    description: "الوصف",
    coordinates: "الإحداثيات",
    map: "الخريطة ↗",
    depth: "العمق، م",
    difficulty: "الصعوبة",
    siteTypes: "أنواع الموقع",
    access: "الوصول",
    marine: "الكائنات البحرية",
    attachments: "المرفقات",
    photos: (n) => ` · ${n} صور`,
    videos: (n) => ` · ${n} فيديو`,
    allFields: "كل الحقول (JSON)",
    messagesError: "تعذر تحميل الرسائل",
    loadError: "تعذر تحميل الطلبات",
    chatError: "تعذر فتح المحادثة",
    emptyServer: "استجابة فارغة من الخادم",
    sendError: "تعذر الإرسال",
    copyFailed: "تعذر النسخ — حدّد الرابط يدويًا",
    applyError: "تعذر التطبيق",
    rejectError: "تعذر الرفض",
    title: "طلبات مواقع الغوص",
    buildHint: "إصدار هذه الصفحة",
    intro:
      "مواقع غوص جديدة وتعديلات البطاقات من التطبيق. المشرفون: ADMIN وSUPER_ADMIN. المحادثة مع المؤلف داخل DiveHub — اختر محادثة مع المؤلف، انسخ الرابط وافتحه على هاتف فيه التطبيق.",
    status: "الحالة",
    empty: "لا سجلات.",
    siteId: (id) => `معرّف موقع الغوص: ${id}`,
    siteName: (name) => `موقع الغوص: ${name}`,
    authorComment: "تعليق المؤلف",
    rejection: (reason) => `سبب الرفض: ${reason}`,
    chatAuthor: "محادثة مع المؤلف",
    approve: "قبول",
    reject: "رفض",
    rejectTitle: "رفض الطلب",
    rejectHint: "اذكر السبب (اختياري).",
    chatTitle: "محادثة الطلب",
    chatIntro: "نفس المحادثة في التطبيق: المؤلف والدعم. يمكن الكتابة من المتصفح أدناه.",
    preparing: "جارٍ فتح المحادثة…",
    authorEmail: "بريد المؤلف:",
    appLink: "رابط داخل التطبيق",
    copy: "نسخ",
    conversationId: "معرّف المحادثة:",
    chatMissing:
      "المحادثة غير مُنشأة بعد. عيّن مستخدم الدعم على الخادم: DIVE_SITE_SUPPORT_ADMIN_USER_ID (UUID) أو تأكد من وجود ADMIN / SUPER_ADMIN.",
    loadingMessages: "جارٍ تحميل الرسائل…",
    noMessages: "لا رسائل بعد — اكتب الأولى.",
    participant: "مشارك",
    messagePlaceholder: "رسالة إلى المؤلف…",
    send: "إرسال",
    close: "إغلاق",
  },
};

export function contributionsCopy(lang: PublicLang): ContributionsCopy {
  return COPY[lang];
}

export function contributionTypeLabel(copy: ContributionsCopy, type: string): string {
  if (type === "correction") return copy.typeCorrection;
  if (type === "new_site") return copy.typeNew;
  return type;
}

export function contributionStatusLabel(copy: ContributionsCopy, status: string): string {
  if (status === "pending") return copy.statusPending;
  if (status === "approved") return copy.statusApproved;
  if (status === "rejected") return copy.statusRejected;
  return status;
}
