import type { PublicLang } from "@/lib/public-copy";

export type SupportTicketsCopy = {
  renderErrorTitle: string;
  renderErrorBody: string;
  loadError: string;
  unknownError: string;
  messagesError: string;
  openError: string;
  emptyServer: string;
  saveError: string;
  sendError: string;
  copyFailed: string;
  title: string;
  intro: string;
  subject: string;
  category: string;
  status: string;
  chat: string;
  created: string;
  email: string;
  noTickets: string;
  hasChat: string;
  reply: string;
  close: string;
  ticketBody: string;
  note: string;
  notePlaceholder: string;
  chatReply: string;
  preparing: string;
  chatUnavailable: string;
  appLink: string;
  copy: string;
  loadingMessages: string;
  noMessages: string;
  participant: string;
  messagePlaceholder: string;
  send: string;
  statusOpen: string;
  statusPending: string;
  statusProgress: string;
  statusResolved: string;
  statusClosed: string;
  categoryWord: Record<string, string>;
};

const COPY: Record<PublicLang, SupportTicketsCopy> = {
  ru: {
    renderErrorTitle: "Ошибка отображения списка",
    renderErrorBody: "Обновите страницу. Если повторяется — сообщите разработчикам.",
    loadError: "Ошибка загрузки",
    unknownError: "Неизвестная ошибка",
    messagesError: "Не удалось загрузить сообщения",
    openError: "Не удалось открыть чат",
    emptyServer: "Пустой ответ сервера",
    saveError: "Не удалось сохранить",
    sendError: "Не удалось отправить",
    copyFailed: "Не удалось скопировать — выделите ссылку вручную",
    title: "Тикеты (отзывы и ошибки)",
    intro:
      "Формы обратной связи. Кнопка «Ответить» открывает чат в приложении (если есть пользователь) или письмо на email.",
    subject: "Тема",
    category: "Категория",
    status: "Статус",
    chat: "Чат",
    created: "Создан",
    email: "Почта",
    noTickets: "Нет тикетов",
    hasChat: "есть",
    reply: "Ответить",
    close: "Закрыть",
    ticketBody: "Текст заявки",
    note: "Заметка (внутренняя)",
    notePlaceholder: "Краткий итог…",
    chatReply: "Ответ в чате приложения",
    preparing: "Подготовка чата…",
    chatUnavailable: "Чат недоступен. Ответьте по email, если он указан.",
    appLink: "Ссылка в приложение",
    copy: "Копировать",
    loadingMessages: "Загрузка сообщений…",
    noMessages: "Пока нет сообщений — напишите первым.",
    participant: "Участник",
    messagePlaceholder: "Сообщение пользователю…",
    send: "Отправить",
    statusOpen: "открыт",
    statusPending: "ожидает",
    statusProgress: "в работе",
    statusResolved: "решён",
    statusClosed: "закрыт",
    categoryWord: { feedback: "Отзыв", bug: "Ошибка", other: "Другое" },
  },
  en: {
    renderErrorTitle: "Could not show the list",
    renderErrorBody: "Refresh the page. If it keeps happening, tell the developers.",
    loadError: "Could not load",
    unknownError: "Unknown error",
    messagesError: "Could not load messages",
    openError: "Could not open the chat",
    emptyServer: "Empty server response",
    saveError: "Could not save",
    sendError: "Could not send",
    copyFailed: "Could not copy — select the link manually",
    title: "Tickets (feedback and bugs)",
    intro:
      "Feedback forms. Reply opens the in-app chat when a user is attached, otherwise an email.",
    subject: "Subject",
    category: "Category",
    status: "Status",
    chat: "Chat",
    created: "Created",
    email: "Email",
    noTickets: "No tickets",
    hasChat: "yes",
    reply: "Reply",
    close: "Close",
    ticketBody: "Request text",
    note: "Note (internal)",
    notePlaceholder: "Short summary…",
    chatReply: "Reply in the app chat",
    preparing: "Opening the chat…",
    chatUnavailable: "Chat is unavailable. Reply by email if one is listed.",
    appLink: "Link into the app",
    copy: "Copy",
    loadingMessages: "Loading messages…",
    noMessages: "No messages yet — write the first one.",
    participant: "Participant",
    messagePlaceholder: "Message to the user…",
    send: "Send",
    statusOpen: "open",
    statusPending: "pending",
    statusProgress: "in progress",
    statusResolved: "resolved",
    statusClosed: "closed",
    categoryWord: { feedback: "Feedback", bug: "Bug", other: "Other" },
  },
  es: {
    renderErrorTitle: "No se pudo mostrar la lista",
    renderErrorBody: "Actualiza la página. Si se repite, avisa a los desarrolladores.",
    loadError: "Error al cargar",
    unknownError: "Error desconocido",
    messagesError: "No se pudieron cargar los mensajes",
    openError: "No se pudo abrir el chat",
    emptyServer: "Respuesta vacía del servidor",
    saveError: "No se pudo guardar",
    sendError: "No se pudo enviar",
    copyFailed: "No se pudo copiar: selecciona el enlace a mano",
    title: "Tickets (opiniones y errores)",
    intro:
      "Formularios de contacto. Responder abre el chat de la app si hay usuario, o un correo si no.",
    subject: "Asunto",
    category: "Categoría",
    status: "Estado",
    chat: "Chat",
    created: "Creado",
    email: "Correo",
    noTickets: "No hay tickets",
    hasChat: "sí",
    reply: "Responder",
    close: "Cerrar",
    ticketBody: "Texto de la solicitud",
    note: "Nota (interna)",
    notePlaceholder: "Resumen breve…",
    chatReply: "Respuesta en el chat de la app",
    preparing: "Abriendo el chat…",
    chatUnavailable: "El chat no está disponible. Responde por email si aparece.",
    appLink: "Enlace a la app",
    copy: "Copiar",
    loadingMessages: "Cargando mensajes…",
    noMessages: "Aún no hay mensajes: escribe el primero.",
    participant: "Participante",
    messagePlaceholder: "Mensaje al usuario…",
    send: "Enviar",
    statusOpen: "abierto",
    statusPending: "pendiente",
    statusProgress: "en curso",
    statusResolved: "resuelto",
    statusClosed: "cerrado",
    categoryWord: { feedback: "Comentario", bug: "Error", other: "Otro" },
  },
  de: {
    renderErrorTitle: "Liste konnte nicht angezeigt werden",
    renderErrorBody: "Seite neu laden. Wenn es bleibt, die Entwicklung informieren.",
    loadError: "Laden fehlgeschlagen",
    unknownError: "Unbekannter Fehler",
    messagesError: "Nachrichten konnten nicht geladen werden",
    openError: "Chat konnte nicht geöffnet werden",
    emptyServer: "Leere Serverantwort",
    saveError: "Speichern fehlgeschlagen",
    sendError: "Senden fehlgeschlagen",
    copyFailed: "Kopieren fehlgeschlagen — Link manuell markieren",
    title: "Tickets (Feedback und Fehler)",
    intro:
      "Kontaktformulare. Antworten öffnet den App-Chat, wenn ein Nutzer hinterlegt ist, sonst eine E-Mail.",
    subject: "Betreff",
    category: "Kategorie",
    status: "Status",
    chat: "Chat",
    created: "Erstellt",
    email: "E-Mail",
    noTickets: "Keine Tickets",
    hasChat: "ja",
    reply: "Antworten",
    close: "Schließen",
    ticketBody: "Text der Anfrage",
    note: "Notiz (intern)",
    notePlaceholder: "Kurze Zusammenfassung…",
    chatReply: "Antwort im App-Chat",
    preparing: "Chat wird geöffnet…",
    chatUnavailable: "Chat ist nicht verfügbar. Antworte per E-Mail, falls eine angegeben ist.",
    appLink: "Link in die App",
    copy: "Kopieren",
    loadingMessages: "Nachrichten werden geladen…",
    noMessages: "Noch keine Nachrichten — schreib die erste.",
    participant: "Teilnehmer",
    messagePlaceholder: "Nachricht an die Person…",
    send: "Senden",
    statusOpen: "offen",
    statusPending: "wartet",
    statusProgress: "in Arbeit",
    statusResolved: "erledigt",
    statusClosed: "geschlossen",
    categoryWord: { feedback: "Rückmeldung", bug: "Fehler", other: "Sonstiges" },
  },
  fr: {
    renderErrorTitle: "Impossible d’afficher la liste",
    renderErrorBody: "Actualisez la page. Si cela se répète, prévenez les développeurs.",
    loadError: "Échec du chargement",
    unknownError: "Erreur inconnue",
    messagesError: "Impossible de charger les messages",
    openError: "Impossible d’ouvrir le chat",
    emptyServer: "Réponse vide du serveur",
    saveError: "Enregistrement impossible",
    sendError: "Envoi impossible",
    copyFailed: "Copie impossible — sélectionnez le lien à la main",
    title: "Tickets (retours et bugs)",
    intro:
      "Formulaires de contact. Répondre ouvre le chat de l’application s’il y a un utilisateur, sinon un e-mail.",
    subject: "Sujet",
    category: "Catégorie",
    status: "Statut",
    chat: "Chat",
    created: "Créé",
    email: "E-mail",
    noTickets: "Aucun ticket",
    hasChat: "oui",
    reply: "Répondre",
    close: "Fermer",
    ticketBody: "Texte de la demande",
    note: "Note (interne)",
    notePlaceholder: "Résumé court…",
    chatReply: "Réponse dans le chat de l’application",
    preparing: "Ouverture du chat…",
    chatUnavailable: "Le chat est indisponible. Répondez par e-mail s’il est indiqué.",
    appLink: "Lien vers l’application",
    copy: "Copier",
    loadingMessages: "Chargement des messages…",
    noMessages: "Pas encore de messages — écrivez le premier.",
    participant: "Participant",
    messagePlaceholder: "Message à la personne…",
    send: "Envoyer",
    statusOpen: "ouvert",
    statusPending: "en attente",
    statusProgress: "en cours",
    statusResolved: "résolu",
    statusClosed: "fermé",
    categoryWord: { feedback: "Retour", bug: "Bogue", other: "Autre" },
  },
  zh: {
    renderErrorTitle: "无法显示列表",
    renderErrorBody: "请刷新页面。如果反复出现，请告诉开发人员。",
    loadError: "加载失败",
    unknownError: "未知错误",
    messagesError: "无法加载消息",
    openError: "无法打开聊天",
    emptyServer: "服务器返回为空",
    saveError: "无法保存",
    sendError: "无法发送",
    copyFailed: "无法复制——请手动选择链接",
    title: "工单（反馈与缺陷）",
    intro: "来自反馈表单。回复会在有用户时打开应用内聊天，否则打开邮件。",
    subject: "主题",
    category: "类别",
    status: "状态",
    chat: "聊天",
    created: "创建时间",
    email: "邮箱",
    noTickets: "没有工单",
    hasChat: "有",
    reply: "回复",
    close: "关闭",
    ticketBody: "申请正文",
    note: "备注（内部）",
    notePlaceholder: "简短结论…",
    chatReply: "在应用聊天中回复",
    preparing: "正在打开聊天…",
    chatUnavailable: "聊天不可用。如果列出了邮箱，请用邮件回复。",
    appLink: "应用内链接",
    copy: "复制",
    loadingMessages: "正在加载消息…",
    noMessages: "还没有消息——先写第一条。",
    participant: "参与者",
    messagePlaceholder: "发给用户的消息…",
    send: "发送",
    statusOpen: "待处理",
    statusPending: "等待中",
    statusProgress: "处理中",
    statusResolved: "已解决",
    statusClosed: "已关闭",
    categoryWord: { feedback: "反馈", bug: "故障", other: "其他" },
  },
  ar: {
    renderErrorTitle: "تعذر عرض القائمة",
    renderErrorBody: "حدّث الصفحة. إذا تكرر ذلك، أخبر المطوّرين.",
    loadError: "فشل التحميل",
    unknownError: "خطأ غير معروف",
    messagesError: "تعذر تحميل الرسائل",
    openError: "تعذر فتح المحادثة",
    emptyServer: "استجابة فارغة من الخادم",
    saveError: "تعذر الحفظ",
    sendError: "تعذر الإرسال",
    copyFailed: "تعذر النسخ — حدّد الرابط يدويًا",
    title: "التذاكر (الملاحظات والأعطال)",
    intro: "نماذج التواصل. الرد يفتح محادثة التطبيق إذا وُجد مستخدم، وإلا بريدًا إلكترونيًا.",
    subject: "الموضوع",
    category: "الفئة",
    status: "الحالة",
    chat: "المحادثة",
    created: "أُنشئت",
    email: "البريد",
    noTickets: "لا توجد تذاكر",
    hasChat: "نعم",
    reply: "رد",
    close: "إغلاق",
    ticketBody: "نص الطلب",
    note: "ملاحظة (داخلية)",
    notePlaceholder: "خلاصة قصيرة…",
    chatReply: "الرد في محادثة التطبيق",
    preparing: "جارٍ فتح المحادثة…",
    chatUnavailable: "المحادثة غير متاحة. رد بالبريد إن كان مذكورًا.",
    appLink: "رابط داخل التطبيق",
    copy: "نسخ",
    loadingMessages: "جارٍ تحميل الرسائل…",
    noMessages: "لا رسائل بعد — اكتب الأولى.",
    participant: "مشارك",
    messagePlaceholder: "رسالة إلى المستخدم…",
    send: "إرسال",
    statusOpen: "مفتوحة",
    statusPending: "بانتظار",
    statusProgress: "قيد العمل",
    statusResolved: "محلولة",
    statusClosed: "مغلقة",
    categoryWord: { feedback: "ملاحظة", bug: "خلل", other: "أخرى" },
  },
};

export function supportTicketsCopy(lang: PublicLang): SupportTicketsCopy {
  return COPY[lang];
}

export function ticketStatusLabel(copy: SupportTicketsCopy, status: string): string {
  switch (status) {
    case "open":
      return copy.statusOpen;
    case "pending":
      return copy.statusPending;
    case "in_progress":
      return copy.statusProgress;
    case "resolved":
      return copy.statusResolved;
    case "closed":
      return copy.statusClosed;
    default:
      return status;
  }
}

export function ticketCategoryLabel(copy: SupportTicketsCopy, category: string): string {
  return copy.categoryWord[category] ?? category;
}
