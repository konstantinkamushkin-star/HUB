import type { PublicLang } from "@/lib/public-copy";

export type AdminToolsCopy = {
  securityTitle: string;
  securityIntro: string;
  status: string;
  on: string;
  off: string;
  enableTitle: string;
  startSetup: string;
  setupHint: string;
  secret: string;
  confirmCode: string;
  confirmEnable: string;
  disableTitle: string;
  disableHint: string;
  password: string;
  totpCode: string;
  disable: string;
  loadProfileError: string;
  startError: string;
  confirmError: string;
  enabledOk: string;
  needCode: string;
  disableError: string;
  disabledOk: string;
  pushOnly: string;
  pushTitle: string;
  pushBody: string;
  userIds: string;
  recipientSearch: string;
  addRecipient: string;
  noUsers: string;
  removeRecipient: string;
  auditReason: string;
  sending: string;
  sendPush: string;
  needUser: string;
  confirmPush: (n: number) => string;
  recentCampaigns: string;
  campaignsEmpty: string;
  mergeIntro: string;
  mergeType: string;
  kindUsers: string;
  kindCenters: string;
  kindSites: string;
  sourceId: string;
  targetId: string;
  recordSearch: string;
  findRecord: string;
  noRecords: string;
  needIds: string;
  sameIds: string;
  needReason: string;
  confirmMerge: (kind: string, src: string, tgt: string, why: string) => string;
  merging: string;
  mergeSubmit: string;
  mergedDone: (kind: string, source: string, target: string) => string;
  chatsTitle: string;
  chatsIntro: string;
  user: string;
  lastMessage: string;
  updated: string;
  noChats: string;
  reply: string;
  chatFallback: string;
  close: string;
  preparing: string;
  appLink: string;
  copy: string;
  copyFailed: string;
  loadingMessages: string;
  noMessages: string;
  participant: string;
  replyPlaceholder: string;
  send: string;
  loadChatsError: string;
  messagesError: string;
  openError: string;
  emptyServer: string;
  sendError: string;
};

const COPY: Record<PublicLang, AdminToolsCopy> = {
  ru: {
    securityTitle: "Безопасность",
    securityIntro:
      "TOTP (2FA) для входа в админ-консоль. При отключении нужны пароль и текущий код аутентификатора.",
    status: "Статус 2FA:",
    on: "включена",
    off: "выключена",
    enableTitle: "Включить 2FA",
    startSetup: "Начать настройку",
    setupHint: "Добавьте секрет в приложение-аутентификатор, затем введите код.",
    secret: "Секрет:",
    confirmCode: "Код подтверждения",
    confirmEnable: "Подтвердить и включить",
    disableTitle: "Отключить 2FA",
    disableHint:
      "Нужны пароль аккаунта и текущий код из аутентификатора. Одного пароля недостаточно.",
    password: "Пароль",
    totpCode: "Код 2FA",
    disable: "Отключить 2FA",
    loadProfileError: "Не удалось загрузить профиль",
    startError: "Не удалось начать настройку 2FA",
    confirmError: "Неверный код подтверждения",
    enabledOk: "Двухфакторная аутентификация включена",
    needCode: "Введите текущий код 2FA, чтобы отключить защиту",
    disableError: "Не удалось отключить 2FA",
    disabledOk: "Двухфакторная аутентификация отключена",
    pushOnly:
      "Сейчас уходит только уведомление на телефон. Почта и SMS недоступны.",
    pushTitle: "Заголовок",
    pushBody: "Текст",
    userIds: "Получатели",
    recipientSearch: "Имя или почта",
    addRecipient: "Добавить",
    noUsers: "Никого не нашли",
    removeRecipient: "Убрать",
    auditReason: "Причина (попадёт в журнал)",
    sending: "Отправка…",
    sendPush: "Отправить уведомление",
    needUser: "Укажите хотя бы одного пользователя. Отправить всем нельзя.",
    confirmPush: (n) => `Отправить уведомление ${n} пользователям?`,
    recentCampaigns: "Последние кампании",
    campaignsEmpty: "Пока пусто",
    mergeIntro:
      "Слияние нельзя отменить. Дубликат исчезнет, а его данные перейдут в оставшуюся запись. Нужно право объединять записи и подтверждение.",
    mergeType: "Тип",
    kindUsers: "Пользователи",
    kindCenters: "Дайв-центры",
    kindSites: "Дайв-сайты",
    sourceId: "Дубликат (эта запись исчезнет)",
    targetId: "Запись, которая останется",
    recordSearch: "Название или почта",
    findRecord: "Найти",
    noRecords: "Ничего не нашли",
    needIds: "Укажите дубликат и запись, которая останется",
    sameIds: "Дубликат и оставшаяся запись должны отличаться",
    needReason: "Причина обязательна (минимум 3 символа)",
    confirmMerge: (kind, src, tgt, why) =>
      `Слить ${kind}: ${src} → ${tgt}?\nЭто необратимо. Причина: ${why}`,
    merging: "Сливаю…",
    mergeSubmit: "Слить дубликаты",
    mergedDone: (kind, source, target) =>
      `${kind}: ${source} объединён с ${target}.`,
    chatsTitle: "Чаты поддержки",
    chatsIntro:
      "Живые обращения из приложения (как «DiveHub Support»). Отвечайте здесь — пользователь увидит сообщение в чате.",
    user: "Пользователь",
    lastMessage: "Последнее сообщение",
    updated: "Обновлён",
    noChats: "Нет чатов поддержки",
    reply: "Ответить",
    chatFallback: "Чат поддержки",
    close: "Закрыть",
    preparing: "Подготовка чата…",
    appLink: "Ссылка в приложение",
    copy: "Копировать",
    copyFailed: "Не удалось скопировать — выделите ссылку вручную",
    loadingMessages: "Загрузка сообщений…",
    noMessages: "Пока нет сообщений",
    participant: "Участник",
    replyPlaceholder: "Ответ пользователю…",
    send: "Отправить",
    loadChatsError: "Не удалось загрузить чаты",
    messagesError: "Не удалось загрузить сообщения",
    openError: "Не удалось открыть чат",
    emptyServer: "Пустой ответ сервера",
    sendError: "Не удалось отправить",
  },
  en: {
    securityTitle: "Security",
    securityIntro:
      "TOTP (2FA) for the admin console. Turning it off requires your password and the current authenticator code.",
    status: "2FA status:",
    on: "on",
    off: "off",
    enableTitle: "Turn on 2FA",
    startSetup: "Start setup",
    setupHint: "Add the secret to an authenticator app, then enter the code.",
    secret: "Secret:",
    confirmCode: "Confirmation code",
    confirmEnable: "Confirm and turn on",
    disableTitle: "Turn off 2FA",
    disableHint:
      "The account password and the current authenticator code are both required. A password alone is not enough.",
    password: "Password",
    totpCode: "2FA code",
    disable: "Turn off 2FA",
    loadProfileError: "Could not load the profile",
    startError: "Could not start 2FA setup",
    confirmError: "Wrong confirmation code",
    enabledOk: "Two-factor authentication is on",
    needCode: "Enter the current 2FA code to turn protection off",
    disableError: "Could not turn off 2FA",
    disabledOk: "Two-factor authentication is off",
    pushOnly:
      "Only a phone notification is sent. Email and SMS are not available.",
    pushTitle: "Title",
    pushBody: "Message",
    userIds: "Recipients",
    recipientSearch: "Name or email",
    addRecipient: "Add",
    noUsers: "No one matched",
    removeRecipient: "Remove",
    auditReason: "Reason (saved in the log)",
    sending: "Sending…",
    sendPush: "Send notification",
    needUser: "Enter at least one user. Sending to everyone is not allowed.",
    confirmPush: (n) => `Send a notification to ${n} users?`,
    recentCampaigns: "Recent campaigns",
    campaignsEmpty: "Nothing yet",
    mergeIntro:
      "This cannot be undone. The duplicate disappears and its data moves into the record you keep. You need permission to merge records and must confirm.",
    mergeType: "Type",
    kindUsers: "Users",
    kindCenters: "Dive centers",
    kindSites: "Dive sites",
    sourceId: "Duplicate (this record disappears)",
    targetId: "Record to keep",
    recordSearch: "Name or email",
    findRecord: "Find",
    noRecords: "Nothing matched",
    needIds: "Enter the duplicate and the record to keep",
    sameIds: "The duplicate and the record to keep must be different",
    needReason: "A reason is required (at least 3 characters)",
    confirmMerge: (kind, src, tgt, why) =>
      `Merge ${kind}: ${src} → ${tgt}?\nThis cannot be undone. Reason: ${why}`,
    merging: "Merging…",
    mergeSubmit: "Merge duplicates",
    mergedDone: (kind, source, target) =>
      `${kind}: ${source} was merged into ${target}.`,
    chatsTitle: "Support chats",
    chatsIntro:
      "Live requests from the app (the “DiveHub Support” thread). Reply here and the user sees the message in chat.",
    user: "User",
    lastMessage: "Last message",
    updated: "Updated",
    noChats: "No support chats",
    reply: "Reply",
    chatFallback: "Support chat",
    close: "Close",
    preparing: "Opening the chat…",
    appLink: "Link into the app",
    copy: "Copy",
    copyFailed: "Could not copy — select the link manually",
    loadingMessages: "Loading messages…",
    noMessages: "No messages yet",
    participant: "Participant",
    replyPlaceholder: "Reply to the user…",
    send: "Send",
    loadChatsError: "Could not load chats",
    messagesError: "Could not load messages",
    openError: "Could not open the chat",
    emptyServer: "Empty server response",
    sendError: "Could not send",
  },
  es: {
    securityTitle: "Seguridad",
    securityIntro:
      "TOTP (2FA) para la consola de administración. Para desactivarla hacen falta la contraseña y el código actual del autenticador.",
    status: "Estado de 2FA:",
    on: "activada",
    off: "desactivada",
    enableTitle: "Activar 2FA",
    startSetup: "Empezar la configuración",
    setupHint: "Añade el secreto a una app de autenticación y luego introduce el código.",
    secret: "Secreto:",
    confirmCode: "Código de confirmación",
    confirmEnable: "Confirmar y activar",
    disableTitle: "Desactivar 2FA",
    disableHint:
      "Hacen falta la contraseña de la cuenta y el código actual del autenticador. La contraseña sola no basta.",
    password: "Contraseña",
    totpCode: "Código 2FA",
    disable: "Desactivar 2FA",
    loadProfileError: "No se pudo cargar el perfil",
    startError: "No se pudo empezar la configuración de 2FA",
    confirmError: "Código de confirmación incorrecto",
    enabledOk: "La autenticación en dos pasos está activada",
    needCode: "Introduce el código 2FA actual para desactivar la protección",
    disableError: "No se pudo desactivar 2FA",
    disabledOk: "La autenticación en dos pasos está desactivada",
    pushOnly:
      "Solo se envía un aviso al teléfono. El correo y el SMS no están disponibles.",
    pushTitle: "Título",
    pushBody: "Texto",
    userIds: "Destinatarios",
    recipientSearch: "Nombre o correo",
    addRecipient: "Añadir",
    noUsers: "Nadie coincide",
    removeRecipient: "Quitar",
    auditReason: "Motivo (queda en el registro)",
    sending: "Enviando…",
    sendPush: "Enviar aviso",
    needUser: "Indica al menos un usuario. El envío a todos no está permitido.",
    confirmPush: (n) => `¿Enviar un aviso a ${n} usuarios?`,
    recentCampaigns: "Campañas recientes",
    campaignsEmpty: "Aún vacío",
    mergeIntro:
      "No se puede deshacer. El duplicado desaparece y sus datos pasan al registro que se conserva. Hace falta permiso para fusionar registros y confirmar.",
    mergeType: "Tipo",
    kindUsers: "Usuarios",
    kindCenters: "Centros de buceo",
    kindSites: "Sitios de buceo",
    sourceId: "Duplicado (este registro desaparece)",
    targetId: "Registro que se conserva",
    recordSearch: "Nombre o correo",
    findRecord: "Buscar",
    noRecords: "Nada coincide",
    needIds: "Indica el duplicado y el registro que se conserva",
    sameIds: "El duplicado y el registro que se conserva deben ser distintos",
    needReason: "El motivo es obligatorio (mínimo 3 caracteres)",
    confirmMerge: (kind, src, tgt, why) =>
      `¿Fusionar ${kind}: ${src} → ${tgt}?\nNo se puede deshacer. Motivo: ${why}`,
    merging: "Fusionando…",
    mergeSubmit: "Fusionar duplicados",
    mergedDone: (kind, source, target) =>
      `${kind}: ${source} se fusionó con ${target}.`,
    chatsTitle: "Chats de soporte",
    chatsIntro:
      "Consultas en vivo desde la app (como «DiveHub Support»). Responde aquí y el usuario verá el mensaje en el chat.",
    user: "Usuario",
    lastMessage: "Último mensaje",
    updated: "Actualizado",
    noChats: "No hay chats de soporte",
    reply: "Responder",
    chatFallback: "Chat de soporte",
    close: "Cerrar",
    preparing: "Abriendo el chat…",
    appLink: "Enlace a la app",
    copy: "Copiar",
    copyFailed: "No se pudo copiar: selecciona el enlace a mano",
    loadingMessages: "Cargando mensajes…",
    noMessages: "Aún no hay mensajes",
    participant: "Participante",
    replyPlaceholder: "Respuesta al usuario…",
    send: "Enviar",
    loadChatsError: "No se pudieron cargar los chats",
    messagesError: "No se pudieron cargar los mensajes",
    openError: "No se pudo abrir el chat",
    emptyServer: "Respuesta vacía del servidor",
    sendError: "No se pudo enviar",
  },
  de: {
    securityTitle: "Sicherheit",
    securityIntro:
      "TOTP (2FA) für die Admin-Konsole. Zum Abschalten brauchst du das Passwort und den aktuellen Code aus der Authenticator-App.",
    status: "2FA-Status:",
    on: "aktiv",
    off: "aus",
    enableTitle: "2FA einschalten",
    startSetup: "Einrichtung starten",
    setupHint: "Trag das Geheimnis in eine Authenticator-App ein und gib dann den Code ein.",
    secret: "Geheimnis:",
    confirmCode: "Bestätigungscode",
    confirmEnable: "Bestätigen und einschalten",
    disableTitle: "2FA ausschalten",
    disableHint:
      "Kontopasswort und aktueller Authenticator-Code sind beide nötig. Das Passwort allein reicht nicht.",
    password: "Passwort",
    totpCode: "2FA-Code",
    disable: "2FA ausschalten",
    loadProfileError: "Profil konnte nicht geladen werden",
    startError: "2FA-Einrichtung konnte nicht gestartet werden",
    confirmError: "Falscher Bestätigungscode",
    enabledOk: "Zwei-Faktor-Authentifizierung ist aktiv",
    needCode: "Gib den aktuellen 2FA-Code ein, um den Schutz auszuschalten",
    disableError: "2FA konnte nicht ausgeschaltet werden",
    disabledOk: "Zwei-Faktor-Authentifizierung ist aus",
    pushOnly:
      "Es geht nur eine Benachrichtigung aufs Telefon. E-Mail und SMS sind nicht verfügbar.",
    pushTitle: "Titel",
    pushBody: "Text",
    userIds: "Empfänger",
    recipientSearch: "Name oder E-Mail",
    addRecipient: "Hinzufügen",
    noUsers: "Niemand gefunden",
    removeRecipient: "Entfernen",
    auditReason: "Begründung (wird im Protokoll gespeichert)",
    sending: "Wird gesendet…",
    sendPush: "Benachrichtigung senden",
    needUser: "Gib mindestens einen Nutzer an. Ein Versand an alle ist nicht erlaubt.",
    confirmPush: (n) => `Benachrichtigung an ${n} Nutzer senden?`,
    recentCampaigns: "Letzte Kampagnen",
    campaignsEmpty: "Noch leer",
    mergeIntro:
      "Das lässt sich nicht rückgängig machen. Das Duplikat verschwindet, seine Daten gehen in den bleibenden Datensatz. Du brauchst das Recht, Datensätze zusammenzuführen, und musst bestätigen.",
    mergeType: "Typ",
    kindUsers: "Nutzer",
    kindCenters: "Tauchbasen",
    kindSites: "Tauchplätze",
    sourceId: "Duplikat (dieser Datensatz verschwindet)",
    targetId: "Datensatz, der bleibt",
    recordSearch: "Name oder E-Mail",
    findRecord: "Suchen",
    noRecords: "Nichts gefunden",
    needIds: "Gib das Duplikat und den bleibenden Datensatz an",
    sameIds: "Duplikat und bleibender Datensatz müssen sich unterscheiden",
    needReason: "Eine Begründung ist Pflicht (mindestens 3 Zeichen)",
    confirmMerge: (kind, src, tgt, why) =>
      `${kind} zusammenführen: ${src} → ${tgt}?\nDas lässt sich nicht rückgängig machen. Begründung: ${why}`,
    merging: "Wird zusammengeführt…",
    mergeSubmit: "Duplikate zusammenführen",
    mergedDone: (kind, source, target) =>
      `${kind}: ${source} wurde mit ${target} zusammengeführt.`,
    chatsTitle: "Support-Chats",
    chatsIntro:
      "Live-Anfragen aus der App (wie „DiveHub Support“). Antworte hier — die Person sieht die Nachricht im Chat.",
    user: "Nutzer",
    lastMessage: "Letzte Nachricht",
    updated: "Aktualisiert",
    noChats: "Keine Support-Chats",
    reply: "Antworten",
    chatFallback: "Support-Chat",
    close: "Schließen",
    preparing: "Chat wird geöffnet…",
    appLink: "Link in die App",
    copy: "Kopieren",
    copyFailed: "Kopieren fehlgeschlagen — Link manuell markieren",
    loadingMessages: "Nachrichten werden geladen…",
    noMessages: "Noch keine Nachrichten",
    participant: "Teilnehmer",
    replyPlaceholder: "Antwort an die Person…",
    send: "Senden",
    loadChatsError: "Chats konnten nicht geladen werden",
    messagesError: "Nachrichten konnten nicht geladen werden",
    openError: "Chat konnte nicht geöffnet werden",
    emptyServer: "Leere Serverantwort",
    sendError: "Senden fehlgeschlagen",
  },
  fr: {
    securityTitle: "Sécurité",
    securityIntro:
      "TOTP (2FA) pour la console d’administration. La désactivation exige le mot de passe et le code actuel de l’authentificateur.",
    status: "État de la 2FA :",
    on: "activée",
    off: "désactivée",
    enableTitle: "Activer la 2FA",
    startSetup: "Commencer la configuration",
    setupHint: "Ajoutez le secret dans une application d’authentification, puis saisissez le code.",
    secret: "Secret :",
    confirmCode: "Code de confirmation",
    confirmEnable: "Confirmer et activer",
    disableTitle: "Désactiver la 2FA",
    disableHint:
      "Le mot de passe du compte et le code actuel de l’authentificateur sont tous les deux requis. Le mot de passe seul ne suffit pas.",
    password: "Mot de passe",
    totpCode: "Code 2FA",
    disable: "Désactiver la 2FA",
    loadProfileError: "Impossible de charger le profil",
    startError: "Impossible de démarrer la configuration 2FA",
    confirmError: "Code de confirmation incorrect",
    enabledOk: "L’authentification à deux facteurs est activée",
    needCode: "Saisissez le code 2FA actuel pour désactiver la protection",
    disableError: "Impossible de désactiver la 2FA",
    disabledOk: "L’authentification à deux facteurs est désactivée",
    pushOnly:
      "Seul un avis sur le téléphone part. L’e-mail et le SMS ne sont pas disponibles.",
    pushTitle: "Titre",
    pushBody: "Texte",
    userIds: "Destinataires",
    recipientSearch: "Nom ou e-mail",
    addRecipient: "Ajouter",
    noUsers: "Aucun résultat",
    removeRecipient: "Retirer",
    auditReason: "Motif (enregistré dans le journal)",
    sending: "Envoi…",
    sendPush: "Envoyer l’avis",
    needUser: "Indiquez au moins un utilisateur. L’envoi à tout le monde n’est pas permis.",
    confirmPush: (n) => `Envoyer un avis à ${n} utilisateurs ?`,
    recentCampaigns: "Campagnes récentes",
    campaignsEmpty: "Encore vide",
    mergeIntro:
      "C’est irréversible. Le doublon disparaît et ses données passent dans la fiche conservée. Il faut le droit de fusionner les fiches et confirmer.",
    mergeType: "Type",
    kindUsers: "Utilisateurs",
    kindCenters: "Centres de plongée",
    kindSites: "Sites de plongée",
    sourceId: "Doublon (cette fiche disparaît)",
    targetId: "Fiche conservée",
    recordSearch: "Nom ou e-mail",
    findRecord: "Chercher",
    noRecords: "Aucun résultat",
    needIds: "Indiquez le doublon et la fiche conservée",
    sameIds: "Le doublon et la fiche conservée doivent être différents",
    needReason: "Le motif est obligatoire (3 caractères minimum)",
    confirmMerge: (kind, src, tgt, why) =>
      `Fusionner ${kind} : ${src} → ${tgt} ?\nC’est irréversible. Motif : ${why}`,
    merging: "Fusion…",
    mergeSubmit: "Fusionner les doublons",
    mergedDone: (kind, source, target) =>
      `${kind} : ${source} a été fusionné avec ${target}.`,
    chatsTitle: "Chats d’assistance",
    chatsIntro:
      "Demandes en direct depuis l’application (comme « DiveHub Support »). Répondez ici : la personne verra le message dans le chat.",
    user: "Utilisateur",
    lastMessage: "Dernier message",
    updated: "Mis à jour",
    noChats: "Aucun chat d’assistance",
    reply: "Répondre",
    chatFallback: "Chat d’assistance",
    close: "Fermer",
    preparing: "Ouverture du chat…",
    appLink: "Lien vers l’application",
    copy: "Copier",
    copyFailed: "Copie impossible — sélectionnez le lien à la main",
    loadingMessages: "Chargement des messages…",
    noMessages: "Pas encore de messages",
    participant: "Participant",
    replyPlaceholder: "Réponse à la personne…",
    send: "Envoyer",
    loadChatsError: "Impossible de charger les chats",
    messagesError: "Impossible de charger les messages",
    openError: "Impossible d’ouvrir le chat",
    emptyServer: "Réponse vide du serveur",
    sendError: "Envoi impossible",
  },
  zh: {
    securityTitle: "安全",
    securityIntro: "管理后台登录使用 TOTP（双重验证）。关闭时需要密码和验证器中的当前验证码。",
    status: "双重验证状态：",
    on: "已开启",
    off: "已关闭",
    enableTitle: "开启双重验证",
    startSetup: "开始设置",
    setupHint: "把密钥加入验证器应用，然后输入验证码。",
    secret: "密钥：",
    confirmCode: "确认码",
    confirmEnable: "确认并开启",
    disableTitle: "关闭双重验证",
    disableHint: "需要账号密码和验证器中的当前验证码。只填密码不够。",
    password: "密码",
    totpCode: "双重验证码",
    disable: "关闭双重验证",
    loadProfileError: "无法加载个人资料",
    startError: "无法开始双重验证设置",
    confirmError: "确认码不正确",
    enabledOk: "已开启双重验证",
    needCode: "请输入当前双重验证码才能关闭保护",
    disableError: "无法关闭双重验证",
    disabledOk: "已关闭双重验证",
    pushOnly: "目前只会发到手机通知。邮件和短信不可用。",
    pushTitle: "标题",
    pushBody: "正文",
    userIds: "收件人",
    recipientSearch: "姓名或邮箱",
    addRecipient: "添加",
    noUsers: "没有匹配的人",
    removeRecipient: "移除",
    auditReason: "原因（会写入记录）",
    sending: "正在发送…",
    sendPush: "发送通知",
    needUser: "请至少填写一位用户。不能发给所有人。",
    confirmPush: (n) => `向 ${n} 位用户发送推送？`,
    recentCampaigns: "最近的活动",
    campaignsEmpty: "还是空的",
    mergeIntro:
      "合并后无法撤销。重复记录会消失，数据并入保留的记录。需要合并记录的权限，并确认操作。",
    mergeType: "类型",
    kindUsers: "用户",
    kindCenters: "潜水中心",
    kindSites: "潜水点",
    sourceId: "重复记录（这条会消失）",
    targetId: "要保留的记录",
    recordSearch: "名称或邮箱",
    findRecord: "查找",
    noRecords: "没有匹配",
    needIds: "请填写重复记录和要保留的记录",
    sameIds: "重复记录和保留记录必须不同",
    needReason: "必须填写原因（至少 3 个字符）",
    confirmMerge: (kind, src, tgt, why) =>
      `合并${kind}：${src} → ${tgt}？\n此操作无法撤销。原因：${why}`,
    merging: "正在合并…",
    mergeSubmit: "合并重复项",
    mergedDone: (kind, source, target) =>
      `${kind}：${source} 已并入 ${target}。`,
    chatsTitle: "客服聊天",
    chatsIntro: "来自应用的实时咨询（即「DiveHub Support」）。在这里回复，用户会在聊天里看到消息。",
    user: "用户",
    lastMessage: "最近一条消息",
    updated: "更新时间",
    noChats: "没有客服聊天",
    reply: "回复",
    chatFallback: "客服聊天",
    close: "关闭",
    preparing: "正在打开聊天…",
    appLink: "应用内链接",
    copy: "复制",
    copyFailed: "无法复制——请手动选择链接",
    loadingMessages: "正在加载消息…",
    noMessages: "还没有消息",
    participant: "参与者",
    replyPlaceholder: "回复用户…",
    send: "发送",
    loadChatsError: "无法加载聊天",
    messagesError: "无法加载消息",
    openError: "无法打开聊天",
    emptyServer: "服务器返回为空",
    sendError: "无法发送",
  },
  ar: {
    securityTitle: "الأمان",
    securityIntro:
      "TOTP (التحقق بخطوتين) لدخول لوحة الإدارة. يتطلب الإيقاف كلمة المرور والرمز الحالي من تطبيق المصادقة.",
    status: "حالة التحقق بخطوتين:",
    on: "مفعّلة",
    off: "متوقفة",
    enableTitle: "تفعيل التحقق بخطوتين",
    startSetup: "بدء الإعداد",
    setupHint: "أضف السر إلى تطبيق المصادقة ثم أدخل الرمز.",
    secret: "السر:",
    confirmCode: "رمز التأكيد",
    confirmEnable: "تأكيد وتفعيل",
    disableTitle: "إيقاف التحقق بخطوتين",
    disableHint: "يلزم كلمة مرور الحساب والرمز الحالي من تطبيق المصادقة. كلمة المرور وحدها لا تكفي.",
    password: "كلمة المرور",
    totpCode: "رمز التحقق",
    disable: "إيقاف التحقق بخطوتين",
    loadProfileError: "تعذر تحميل الملف",
    startError: "تعذر بدء إعداد التحقق بخطوتين",
    confirmError: "رمز التأكيد غير صحيح",
    enabledOk: "تم تفعيل التحقق بخطوتين",
    needCode: "أدخل رمز التحقق الحالي لإيقاف الحماية",
    disableError: "تعذر إيقاف التحقق بخطوتين",
    disabledOk: "تم إيقاف التحقق بخطوتين",
    pushOnly: "يُرسل الآن إشعار الهاتف فقط. البريد والرسائل القصيرة غير متاحين.",
    pushTitle: "العنوان",
    pushBody: "النص",
    userIds: "المستلمون",
    recipientSearch: "الاسم أو البريد",
    addRecipient: "إضافة",
    noUsers: "لا توجد نتائج",
    removeRecipient: "إزالة",
    auditReason: "السبب (يُحفظ في السجل)",
    sending: "جارٍ الإرسال…",
    sendPush: "إرسال إشعار",
    needUser: "أدخل معرّف مستخدم واحدًا على الأقل (الإرسال للجميع ممنوع)",
    confirmPush: (n) => `إرسال إشعار إلى ${n} مستخدمين؟`,
    recentCampaigns: "آخر الحملات",
    campaignsEmpty: "لا شيء بعد",
    mergeIntro:
      "لا يمكن التراجع عن الدمج. يختفي التكرار وتنتقل بياناته إلى السجل الذي يبقى. يلزم إذن دمج السجلات وتأكيد الإجراء.",
    mergeType: "النوع",
    kindUsers: "المستخدمون",
    kindCenters: "مراكز الغوص",
    kindSites: "مواقع الغوص",
    sourceId: "التكرار (هذا السجل يختفي)",
    targetId: "السجل الذي يبقى",
    recordSearch: "الاسم أو البريد",
    findRecord: "بحث",
    noRecords: "لا توجد نتائج",
    needIds: "أدخل التكرار والسجل الذي يبقى",
    sameIds: "يجب أن يختلف التكرار عن السجل الذي يبقى",
    needReason: "السبب إلزامي (3 أحرف على الأقل)",
    confirmMerge: (kind, src, tgt, why) =>
      `دمج ${kind}: ${src} → ${tgt}؟\nلا يمكن التراجع. السبب: ${why}`,
    merging: "جارٍ الدمج…",
    mergeSubmit: "دمج التكرارات",
    mergedDone: (kind, source, target) =>
      `${kind}: دُمج ${source} في ${target}.`,
    chatsTitle: "محادثات الدعم",
    chatsIntro:
      "طلبات مباشرة من التطبيق (مثل «DiveHub Support»). أجب هنا وسيظهر الرد للمستخدم في المحادثة.",
    user: "المستخدم",
    lastMessage: "آخر رسالة",
    updated: "آخر تحديث",
    noChats: "لا توجد محادثات دعم",
    reply: "رد",
    chatFallback: "محادثة الدعم",
    close: "إغلاق",
    preparing: "جارٍ فتح المحادثة…",
    appLink: "رابط داخل التطبيق",
    copy: "نسخ",
    copyFailed: "تعذر النسخ — حدّد الرابط يدويًا",
    loadingMessages: "جارٍ تحميل الرسائل…",
    noMessages: "لا رسائل بعد",
    participant: "مشارك",
    replyPlaceholder: "رد على المستخدم…",
    send: "إرسال",
    loadChatsError: "تعذر تحميل المحادثات",
    messagesError: "تعذر تحميل الرسائل",
    openError: "تعذر فتح المحادثة",
    emptyServer: "استجابة فارغة من الخادم",
    sendError: "تعذر الإرسال",
  },
};

export function adminToolsCopy(lang: PublicLang): AdminToolsCopy {
  return COPY[lang];
}
