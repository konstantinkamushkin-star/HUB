import type { PublicLang } from "@/lib/public-copy";

export type AdminOpsCopy = {
  devicesTitle: string;
  devicesHint: string;
  userUuid: string;
  load: string;
  needUuid: string;
  errorStatus: (status: number) => string;
  user: string;
  devicesCount: string;
  noDevices: string;
  platform: string;
  token: string;
  lastSeen: string;
  deviceId: string;
  enterUuid: string;
  noUsers: string;
  status: string;
  allStatuses: string;
  resolution: string;
  noReports: string;
  statusNew: string;
  statusReview: string;
  statusResolved: string;
  statusRejected: string;
  statusEscalated: string;
  priorityLow: string;
  priorityNormal: string;
  priorityHigh: string;
  priorityCritical: string;
};

function pack(partial: AdminOpsCopy): AdminOpsCopy {
  return partial;
}

const COPY: Record<PublicLang, AdminOpsCopy> = {
  ru: pack({
    devicesTitle: "Устройства и сессии",
    devicesHint: "Push-устройства как признак активных сессий. Нужно право manage:users.",
    userUuid: "Имя, почта или идентификатор",
    load: "Найти",
    needUuid: "Укажите человека",
    errorStatus: (status) => `Ошибка ${status}`,
    user: "Пользователь",
    devicesCount: "устройств:",
    noDevices: "Нет зарегистрированных устройств.",
    platform: "Платформа",
    token: "Токен",
    lastSeen: "Последняя активность",
    deviceId: "Код",
    enterUuid: "Найдите человека по имени или почте.",
    noUsers: "Никого не нашли.",
    status: "Статус",
    allStatuses: "все",
    resolution: "Резолюция / причина (мин. 3 символа):",
    noReports: "Жалоб нет",
    statusNew: "новые",
    statusReview: "на проверке",
    statusResolved: "решены",
    statusRejected: "отклонены",
    statusEscalated: "эскалированы",
    priorityLow: "низкий",
    priorityNormal: "обычный",
    priorityHigh: "высокий",
    priorityCritical: "критический",
  }),
  en: pack({
    devicesTitle: "Devices and sessions",
    devicesHint: "Push devices as a stand-in for active sessions. Requires manage:users.",
    userUuid: "Name, email, or identifier",
    load: "Find",
    needUuid: "Choose a person",
    errorStatus: (status) => `Error ${status}`,
    user: "User",
    devicesCount: "devices:",
    noDevices: "No registered devices.",
    platform: "Platform",
    token: "Token",
    lastSeen: "Last seen",
    deviceId: "Code",
    enterUuid: "Search by name or email.",
    noUsers: "No one matched.",
    status: "Status",
    allStatuses: "all",
    resolution: "Resolution / reason (at least 3 characters):",
    noReports: "No reports",
    statusNew: "new",
    statusReview: "in review",
    statusResolved: "resolved",
    statusRejected: "rejected",
    statusEscalated: "escalated",
    priorityLow: "low",
    priorityNormal: "normal",
    priorityHigh: "high",
    priorityCritical: "critical",
  }),
  es: pack({
    devicesTitle: "Dispositivos y sesiones",
    devicesHint: "Dispositivos push como señal de sesiones activas. Requiere manage:users.",
    userUuid: "Nombre, correo o identificador",
    load: "Buscar",
    needUuid: "Indica a la persona",
    errorStatus: (status) => `Error ${status}`,
    user: "Usuario",
    devicesCount: "dispositivos:",
    noDevices: "No hay dispositivos registrados.",
    platform: "Plataforma",
    token: "Token",
    lastSeen: "Última actividad",
    deviceId: "Código",
    enterUuid: "Busca por nombre o correo.",
    noUsers: "Nadie coincide.",
    status: "Estado",
    allStatuses: "todos",
    resolution: "Resolución / motivo (mínimo 3 caracteres):",
    noReports: "No hay denuncias",
    statusNew: "nuevas",
    statusReview: "en revisión",
    statusResolved: "resueltas",
    statusRejected: "rechazadas",
    statusEscalated: "escaladas",
    priorityLow: "baja",
    priorityNormal: "normal",
    priorityHigh: "alta",
    priorityCritical: "crítica",
  }),
  de: pack({
    devicesTitle: "Geräte und Sitzungen",
    devicesHint: "Push-Geräte als Hinweis auf aktive Sitzungen. Erfordert manage:users.",
    userUuid: "Name, E-Mail oder Kennung",
    load: "Suchen",
    needUuid: "Person angeben",
    errorStatus: (status) => `Fehler ${status}`,
    user: "Nutzer",
    devicesCount: "Geräte:",
    noDevices: "Keine registrierten Geräte.",
    platform: "Plattform",
    token: "Token",
    lastSeen: "Zuletzt aktiv",
    deviceId: "Kennung",
    enterUuid: "Nach Name oder E-Mail suchen.",
    noUsers: "Niemand gefunden.",
    status: "Status",
    allStatuses: "alle",
    resolution: "Entscheidung / Begründung (mindestens 3 Zeichen):",
    noReports: "Keine Meldungen",
    statusNew: "neu",
    statusReview: "in Prüfung",
    statusResolved: "erledigt",
    statusRejected: "abgelehnt",
    statusEscalated: "eskaliert",
    priorityLow: "niedrig",
    priorityNormal: "normal",
    priorityHigh: "hoch",
    priorityCritical: "kritisch",
  }),
  fr: pack({
    devicesTitle: "Appareils et sessions",
    devicesHint: "Appareils push comme signe de sessions actives. Requiert manage:users.",
    userUuid: "Nom, e-mail ou identifiant",
    load: "Chercher",
    needUuid: "Indiquez la personne",
    errorStatus: (status) => `Erreur ${status}`,
    user: "Utilisateur",
    devicesCount: "appareils :",
    noDevices: "Aucun appareil enregistré.",
    platform: "Plateforme",
    token: "Jeton",
    lastSeen: "Dernière activité",
    deviceId: "Code",
    enterUuid: "Cherchez par nom ou e-mail.",
    noUsers: "Aucun résultat.",
    status: "Statut",
    allStatuses: "tous",
    resolution: "Résolution / motif (3 caractères minimum) :",
    noReports: "Aucun signalement",
    statusNew: "nouveaux",
    statusReview: "en examen",
    statusResolved: "résolus",
    statusRejected: "refusés",
    statusEscalated: "escaladés",
    priorityLow: "basse",
    priorityNormal: "normale",
    priorityHigh: "haute",
    priorityCritical: "critique",
  }),
  zh: pack({
    devicesTitle: "设备与会话",
    devicesHint: "用推送设备代表活跃会话。需要 manage:users。",
    userUuid: "姓名、邮箱或标识",
    load: "查找",
    needUuid: "请指定用户",
    errorStatus: (status) => `错误 ${status}`,
    user: "用户",
    devicesCount: "设备数：",
    noDevices: "没有已注册的设备。",
    platform: "平台",
    token: "令牌",
    lastSeen: "最近活动",
    deviceId: "编号",
    enterUuid: "按姓名或邮箱查找。",
    noUsers: "没有匹配的人。",
    status: "状态",
    allStatuses: "全部",
    resolution: "处理说明 / 原因（至少 3 个字符）：",
    noReports: "没有举报",
    statusNew: "新建",
    statusReview: "审核中",
    statusResolved: "已解决",
    statusRejected: "已拒绝",
    statusEscalated: "已升级",
    priorityLow: "低",
    priorityNormal: "普通",
    priorityHigh: "高",
    priorityCritical: "紧急",
  }),
  ar: pack({
    devicesTitle: "الأجهزة والجلسات",
    devicesHint: "أجهزة الإشعارات كدليل على الجلسات النشطة. يتطلب manage:users.",
    userUuid: "الاسم أو البريد أو المعرّف",
    load: "بحث",
    needUuid: "حدّد الشخص",
    errorStatus: (status) => `خطأ ${status}`,
    user: "المستخدم",
    devicesCount: "الأجهزة:",
    noDevices: "لا توجد أجهزة مسجّلة.",
    platform: "المنصة",
    token: "الرمز",
    lastSeen: "آخر نشاط",
    deviceId: "المعرّف",
    enterUuid: "ابحث بالاسم أو البريد.",
    noUsers: "لا توجد نتائج.",
    status: "الحالة",
    allStatuses: "الكل",
    resolution: "القرار / السبب (3 أحرف على الأقل):",
    noReports: "لا توجد بلاغات",
    statusNew: "جديدة",
    statusReview: "قيد المراجعة",
    statusResolved: "محلولة",
    statusRejected: "مرفوضة",
    statusEscalated: "مُصعَّدة",
    priorityLow: "منخفض",
    priorityNormal: "عادي",
    priorityHigh: "مرتفع",
    priorityCritical: "حرج",
  }),
};

export function adminOpsCopy(lang: PublicLang): AdminOpsCopy {
  return COPY[lang];
}

export function reportStatusLabel(copy: AdminOpsCopy, status: string): string {
  switch (status) {
    case "new":
      return copy.statusNew;
    case "in_review":
      return copy.statusReview;
    case "resolved":
      return copy.statusResolved;
    case "rejected":
      return copy.statusRejected;
    case "escalated":
      return copy.statusEscalated;
    default:
      return status;
  }
}

export function reportPriorityLabel(copy: AdminOpsCopy, priority: string): string {
  switch (priority) {
    case "low":
      return copy.priorityLow;
    case "normal":
      return copy.priorityNormal;
    case "high":
      return copy.priorityHigh;
    case "critical":
      return copy.priorityCritical;
    default:
      return priority;
  }
}
