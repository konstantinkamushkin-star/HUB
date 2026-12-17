import type { PublicLang } from "@/lib/public-copy";

export type AdminPeopleCopy = {
  userSearchPlaceholder: string;
  shown: (shown: number, total: number) => string;
  status: string;
  role: string;
  assign: string;
  statusReason: (status: string) => string;
  roleReason: (role: string) => string;
  statusActive: string;
  statusPending: string;
  statusSuspended: string;
  statusBanned: string;
  searchTitle: string;
  query: string;
  loadingMark: string;
  minChars: string;
  errorStatus: (status: number) => string;
  posts: string;
  logs: string;
  reports: string;
  emptySearchHint: string;
  roles: Record<string, string>;
};

function pack(partial: AdminPeopleCopy): AdminPeopleCopy {
  return partial;
}

const COPY: Record<PublicLang, AdminPeopleCopy> = {
  ru: pack({
    userSearchPlaceholder: "email / имя / id",
    shown: (shown, total) => `Показано ${shown} из ${total}. Опасные действия требуют причину и заголовок подтверждения.`,
    status: "Статус",
    role: "Роль",
    assign: "— назначить —",
    statusReason: (status) => `Причина смены статуса → ${status}:`,
    roleReason: (role) => `Причина смены роли → ${role}:`,
    statusActive: "активен",
    statusPending: "ожидает",
    statusSuspended: "приостановлен",
    statusBanned: "заблокирован",
    searchTitle: "Глобальный поиск",
    query: "Запрос:",
    loadingMark: "(загрузка…)",
    minChars: "Минимум 2 символа.",
    errorStatus: (status) => `Ошибка ${status}`,
    posts: "Посты",
    logs: "Логи",
    reports: "Жалобы",
    emptySearchHint: "Используйте глобальный поиск в шапке панели (от 2 символов).",
    roles: {
      USER: "Пользователь",
      SUPER_ADMIN: "Супер-админ",
      ADMIN: "Админ",
      MODERATOR: "Модератор",
      SUPPORT: "Поддержка",
      CONTENT_MANAGER: "Контент",
      FINANCE_MANAGER: "Финансы",
      DIVE_CENTER_ADMIN: "Админ центра",
      SHOP_ADMIN: "Админ магазина",
    },
  }),
  en: pack({
    userSearchPlaceholder: "email / name / id",
    shown: (shown, total) => `Showing ${shown} of ${total}. Dangerous actions require a reason and a confirmation header.`,
    status: "Status",
    role: "Role",
    assign: "— assign —",
    statusReason: (status) => `Reason for status change → ${status}:`,
    roleReason: (role) => `Reason for role change → ${role}:`,
    statusActive: "active",
    statusPending: "pending",
    statusSuspended: "suspended",
    statusBanned: "banned",
    searchTitle: "Global search",
    query: "Query:",
    loadingMark: "(loading…)",
    minChars: "At least 2 characters.",
    errorStatus: (status) => `Error ${status}`,
    posts: "Posts",
    logs: "Logs",
    reports: "Reports",
    emptySearchHint: "Use global search in the panel header (at least 2 characters).",
    roles: {
      USER: "User",
      SUPER_ADMIN: "Super admin",
      ADMIN: "Admin",
      MODERATOR: "Moderator",
      SUPPORT: "Support",
      CONTENT_MANAGER: "Content",
      FINANCE_MANAGER: "Finance",
      DIVE_CENTER_ADMIN: "Center admin",
      SHOP_ADMIN: "Shop admin",
    },
  }),
  es: pack({
    userSearchPlaceholder: "email / nombre / id",
    shown: (shown, total) => `Se muestran ${shown} de ${total}. Las acciones peligrosas exigen un motivo y la cabecera de confirmación.`,
    status: "Estado",
    role: "Rol",
    assign: "— asignar —",
    statusReason: (status) => `Motivo del cambio de estado → ${status}:`,
    roleReason: (role) => `Motivo del cambio de rol → ${role}:`,
    statusActive: "activo",
    statusPending: "pendiente",
    statusSuspended: "suspendido",
    statusBanned: "bloqueado",
    searchTitle: "Búsqueda global",
    query: "Consulta:",
    loadingMark: "(cargando…)",
    minChars: "Mínimo 2 caracteres.",
    errorStatus: (status) => `Error ${status}`,
    posts: "Publicaciones",
    logs: "Registros",
    reports: "Denuncias",
    emptySearchHint: "Usa la búsqueda global de la cabecera (mínimo 2 caracteres).",
    roles: {
      USER: "Usuario",
      SUPER_ADMIN: "Superadmin",
      ADMIN: "Admin",
      MODERATOR: "Moderador",
      SUPPORT: "Soporte",
      CONTENT_MANAGER: "Contenido",
      FINANCE_MANAGER: "Finanzas",
      DIVE_CENTER_ADMIN: "Admin del centro",
      SHOP_ADMIN: "Admin de la tienda",
    },
  }),
  de: pack({
    userSearchPlaceholder: "E-Mail / Name / ID",
    shown: (shown, total) => `${shown} von ${total} angezeigt. Gefährliche Aktionen brauchen eine Begründung und den Bestätigungskopf.`,
    status: "Status",
    role: "Rolle",
    assign: "— zuweisen —",
    statusReason: (status) => `Grund für die Statusänderung → ${status}:`,
    roleReason: (role) => `Grund für die Rollenänderung → ${role}:`,
    statusActive: "aktiv",
    statusPending: "ausstehend",
    statusSuspended: "pausiert",
    statusBanned: "gesperrt",
    searchTitle: "Globale Suche",
    query: "Anfrage:",
    loadingMark: "(laden…)",
    minChars: "Mindestens 2 Zeichen.",
    errorStatus: (status) => `Fehler ${status}`,
    posts: "Beiträge",
    logs: "Tauchlogs",
    reports: "Meldungen",
    emptySearchHint: "Nutzen Sie die globale Suche in der Kopfzeile (mindestens 2 Zeichen).",
    roles: {
      USER: "Nutzer",
      SUPER_ADMIN: "Super-Admin",
      ADMIN: "Admin",
      MODERATOR: "Moderator",
      SUPPORT: "Support",
      CONTENT_MANAGER: "Inhalte",
      FINANCE_MANAGER: "Finanzen",
      DIVE_CENTER_ADMIN: "Basis-Admin",
      SHOP_ADMIN: "Geschäfts-Admin",
    },
  }),
  fr: pack({
    userSearchPlaceholder: "e-mail / nom / id",
    shown: (shown, total) => `${shown} sur ${total} affichés. Les actions dangereuses exigent un motif et l’en-tête de confirmation.`,
    status: "Statut",
    role: "Rôle",
    assign: "— attribuer —",
    statusReason: (status) => `Motif du changement de statut → ${status} :`,
    roleReason: (role) => `Motif du changement de rôle → ${role} :`,
    statusActive: "actif",
    statusPending: "en attente",
    statusSuspended: "suspendu",
    statusBanned: "banni",
    searchTitle: "Recherche globale",
    query: "Requête :",
    loadingMark: "(chargement…)",
    minChars: "2 caractères minimum.",
    errorStatus: (status) => `Erreur ${status}`,
    posts: "Publications",
    logs: "Carnets",
    reports: "Signalements",
    emptySearchHint: "Utilisez la recherche globale dans l’en-tête (2 caractères minimum).",
    roles: {
      USER: "Utilisateur",
      SUPER_ADMIN: "Super-admin",
      ADMIN: "Admin",
      MODERATOR: "Modérateur",
      SUPPORT: "Assistance",
      CONTENT_MANAGER: "Contenu",
      FINANCE_MANAGER: "Finances",
      DIVE_CENTER_ADMIN: "Admin du centre",
      SHOP_ADMIN: "Admin du magasin",
    },
  }),
  zh: pack({
    userSearchPlaceholder: "邮箱 / 姓名 / id",
    shown: (shown, total) => `显示 ${shown} / ${total}。危险操作需要原因和确认请求头。`,
    status: "状态",
    role: "角色",
    assign: "— 指定 —",
    statusReason: (status) => `更改状态的原因 → ${status}：`,
    roleReason: (role) => `更改角色的原因 → ${role}：`,
    statusActive: "正常",
    statusPending: "待处理",
    statusSuspended: "已暂停",
    statusBanned: "已封禁",
    searchTitle: "全局搜索",
    query: "查询：",
    loadingMark: "（加载中…）",
    minChars: "至少 2 个字符。",
    errorStatus: (status) => `错误 ${status}`,
    posts: "动态",
    logs: "日志",
    reports: "举报",
    emptySearchHint: "请使用顶栏的全局搜索（至少 2 个字符）。",
    roles: {
      USER: "用户",
      SUPER_ADMIN: "超级管理员",
      ADMIN: "管理员",
      MODERATOR: "版主",
      SUPPORT: "支持",
      CONTENT_MANAGER: "内容",
      FINANCE_MANAGER: "财务",
      DIVE_CENTER_ADMIN: "中心管理员",
      SHOP_ADMIN: "商店管理员",
    },
  }),
  ar: pack({
    userSearchPlaceholder: "البريد / الاسم / المعرّف",
    shown: (shown, total) => `يُعرض ${shown} من ${total}. الإجراءات الخطرة تحتاج سببًا وترويسة تأكيد.`,
    status: "الحالة",
    role: "الدور",
    assign: "— تعيين —",
    statusReason: (status) => `سبب تغيير الحالة → ${status}:`,
    roleReason: (role) => `سبب تغيير الدور → ${role}:`,
    statusActive: "نشط",
    statusPending: "بانتظار",
    statusSuspended: "موقوف",
    statusBanned: "محظور",
    searchTitle: "بحث عام",
    query: "الاستعلام:",
    loadingMark: "(جارٍ التحميل…)",
    minChars: "حرفان على الأقل.",
    errorStatus: (status) => `خطأ ${status}`,
    posts: "المنشورات",
    logs: "السجلات",
    reports: "البلاغات",
    emptySearchHint: "استخدم البحث العام في رأس اللوحة (حرفان على الأقل).",
    roles: {
      USER: "مستخدم",
      SUPER_ADMIN: "المشرف الأعلى",
      ADMIN: "مسؤول",
      MODERATOR: "مشرف",
      SUPPORT: "الدعم",
      CONTENT_MANAGER: "المحتوى",
      FINANCE_MANAGER: "المالية",
      DIVE_CENTER_ADMIN: "مسؤول المركز",
      SHOP_ADMIN: "مسؤول المتجر",
    },
  }),
};

export function adminPeopleCopy(lang: PublicLang): AdminPeopleCopy {
  return COPY[lang];
}

export function roleLabel(copy: AdminPeopleCopy, role: string): string {
  return copy.roles[role] ?? role;
}

export function accountStatusLabel(copy: AdminPeopleCopy, status: string): string {
  switch (status) {
    case "active":
      return copy.statusActive;
    case "pending":
      return copy.statusPending;
    case "suspended":
      return copy.statusSuspended;
    case "banned":
      return copy.statusBanned;
    default:
      return status;
  }
}
