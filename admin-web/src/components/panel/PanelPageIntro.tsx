"use client";

import Link from "next/link";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import type { PublicLang } from "@/lib/public-copy";

type Intro = { title: string; hint?: string; link?: string };

const PAGES = [
  "/users",
  "/roles",
  "/dive-logs",
  "/dive-centers",
  "/shops",
  "/dive-sites",
  "/marine-life",
  "/feed",
  "/comments",
  "/reports",
  "/notifications",
  "/subscriptions",
  "/settings",
  "/feature-flags",
  "/audit-logs",
  "/integrations",
  "/cms",
  "/import-export",
  "/merge",
  "/legal",
  "/analytics",
] as const;

export type PanelPageId = (typeof PAGES)[number];

const INTRO: Record<PublicLang, Record<PanelPageId, Intro>> = {
  ru: {
    "/users": { title: "Пользователи", hint: "Поиск, статус аккаунта и роль. Опасные действия требуют причину." },
    "/roles": { title: "Роли и права", hint: "Матрица ролей и разрешений. Требуется manage:roles." },
    "/dive-logs": { title: "Журнал", hint: "Модерация журнала: скрыть или восстановить." },
    "/dive-centers": { title: "Дайв-центры", hint: "Реестр дайв-центров. Право: verify:entities." },
    "/shops": { title: "Магазины", hint: "Реестр магазинов. Право: verify:entities." },
    "/dive-sites": { title: "Дайв-сайты", hint: "Справочник опубликованных точек. Заявки пользователей — в {link}.", link: "Заявки на дайв-сайты" },
    "/marine-life": { title: "Морская жизнь", hint: "Каталог видов. Удаление — опасное действие. Право: manage:marine_life." },
    "/feed": { title: "Лента", hint: "Модерация постов: скрыть или восстановить (опасное действие с причиной)." },
    "/comments": { title: "Комментарии", hint: "Модерация комментариев: скрыть или восстановить." },
    "/reports": { title: "Жалобы и модерация", hint: "Очередь жалоб. Смена статуса — опасное действие с причиной в аудите." },
    "/notifications": { title: "Уведомления", hint: "Push-кампании с явным списком получателей. Требуется manage:settings." },
    "/subscriptions": { title: "Тарифы и подписки", hint: "Каталог планов. Назначение пользователю — в разделе «Пользователи». Право: manage:billing." },
    "/settings": { title: "Системные настройки", hint: "Ключ и значение. Сохранение — опасное действие и требует причину. Нужно право manage:settings." },
    "/feature-flags": { title: "Флаги функций", hint: "Включение и выключение флагов — опасное действие с причиной. Требуется manage:settings." },
    "/audit-logs": { title: "Аудит действий администраторов", hint: "Фильтры: ID администратора, действие, тип объекта. Право: view:audit_logs." },
    "/integrations": { title: "Интеграции", hint: "Сохранение, правка и удаление — опасные действия и требуют причину. Право: manage:integrations." },
    "/cms": { title: "CMS (страницы)", hint: "Создание, смена статуса, удаление. Право: manage:cms." },
    "/import-export": { title: "Импорт и экспорт", hint: "Очередь заданий импорта и экспорта. Право: view:audit_logs." },
    "/merge": { title: "Слияние дубликатов" },
    "/legal": { title: "Право и соответствие", hint: "Запросы на экспорт и удаление данных (GDPR). Требуется manage:users." },
    "/analytics": { title: "Аналитика", hint: "Сводка, ошибки и неудачные входы. Право: view:admin_dashboard." },
  },
  en: {
    "/users": { title: "Users", hint: "Search, account status, and role. Dangerous actions require a reason." },
    "/roles": { title: "Roles and permissions", hint: "Role and permission matrix. Requires manage:roles." },
    "/dive-logs": { title: "Dive logs", hint: "Logbook moderation: hide or restore." },
    "/dive-centers": { title: "Dive centers", hint: "Dive center registry. Permission: verify:entities." },
    "/shops": { title: "Shops", hint: "Shop registry. Permission: verify:entities." },
    "/dive-sites": { title: "Dive sites", hint: "Catalog of published sites. User submissions are in {link}.", link: "Dive site submissions" },
    "/marine-life": { title: "Marine life", hint: "Species catalog. Deletion is a dangerous action. Permission: manage:marine_life." },
    "/feed": { title: "Feed", hint: "Post moderation: hide or restore (a dangerous action with a reason)." },
    "/comments": { title: "Comments", hint: "Comment moderation: hide or restore." },
    "/reports": { title: "Reports and moderation", hint: "Report queue. Status changes are a dangerous action with an audit reason." },
    "/notifications": { title: "Notifications", hint: "Push campaigns with an explicit recipient list. Requires manage:settings." },
    "/subscriptions": { title: "Plans and subscriptions", hint: "Plan catalog. Assign a plan from Users. Permission: manage:billing." },
    "/settings": { title: "System settings", hint: "Key and value. Saving is a dangerous action and needs a reason. Requires manage:settings." },
    "/feature-flags": { title: "Feature flags", hint: "Turning flags on or off is a dangerous action with a reason. Requires manage:settings." },
    "/audit-logs": { title: "Admin action audit", hint: "Filters: admin ID, action, and target type. Permission: view:audit_logs." },
    "/integrations": { title: "Integrations", hint: "Saving, editing, and deleting are dangerous actions and need a reason. Permission: manage:integrations." },
    "/cms": { title: "CMS (pages)", hint: "Create, change status, and delete. Permission: manage:cms." },
    "/import-export": { title: "Import and export", hint: "Queue of import and export jobs. Permission: view:audit_logs." },
    "/merge": { title: "Merge duplicates" },
    "/legal": { title: "Legal and compliance", hint: "Data export and deletion requests (GDPR). Requires manage:users." },
    "/analytics": { title: "Analytics", hint: "Summary, errors, and failed sign-ins. Permission: view:admin_dashboard." },
  },
  es: {
    "/users": { title: "Usuarios", hint: "Búsqueda, estado de la cuenta y rol. Las acciones peligrosas exigen un motivo." },
    "/roles": { title: "Roles y permisos", hint: "Matriz de roles y permisos. Requiere manage:roles." },
    "/dive-logs": { title: "Registros de buceo", hint: "Moderación del diario: ocultar o restaurar." },
    "/dive-centers": { title: "Centros de buceo", hint: "Registro de centros. Permiso: verify:entities." },
    "/shops": { title: "Tiendas", hint: "Registro de tiendas. Permiso: verify:entities." },
    "/dive-sites": { title: "Sitios de buceo", hint: "Catálogo de sitios de buceo publicados. Las propuestas están en {link}.", link: "Propuestas de sitios" },
    "/marine-life": { title: "Vida marina", hint: "Catálogo de especies. Borrar es una acción peligrosa. Permiso: manage:marine_life." },
    "/feed": { title: "Publicaciones", hint: "Moderación de publicaciones: ocultar o restaurar (acción peligrosa con motivo)." },
    "/comments": { title: "Comentarios", hint: "Moderación de comentarios: ocultar o restaurar." },
    "/reports": { title: "Denuncias y moderación", hint: "Cola de denuncias. Cambiar el estado es una acción peligrosa con motivo de auditoría." },
    "/notifications": { title: "Avisos", hint: "Campañas push con lista explícita de destinatarios. Requiere manage:settings." },
    "/subscriptions": { title: "Planes y suscripciones", hint: "Catálogo de planes. La asignación está en Usuarios. Permiso: manage:billing." },
    "/settings": { title: "Ajustes del sistema", hint: "Clave y valor. Guardar es una acción peligrosa y exige un motivo. Requiere manage:settings." },
    "/feature-flags": { title: "Indicadores", hint: "Activar o desactivar indicadores es una acción peligrosa con motivo. Requiere manage:settings." },
    "/audit-logs": { title: "Auditoría de acciones", hint: "Filtros: ID de admin, acción y tipo de objeto. Permiso: view:audit_logs." },
    "/integrations": { title: "Integraciones", hint: "Guardar, editar y eliminar son acciones peligrosas y exigen un motivo. Permiso: manage:integrations." },
    "/cms": { title: "CMS (páginas)", hint: "Crear, cambiar estado y eliminar. Permiso: manage:cms." },
    "/import-export": { title: "Importar y exportar", hint: "Cola de tareas de importación y exportación. Permiso: view:audit_logs." },
    "/merge": { title: "Unir duplicados" },
    "/legal": { title: "Legal y cumplimiento", hint: "Solicitudes de exportación y borrado (GDPR). Requiere manage:users." },
    "/analytics": { title: "Analítica", hint: "Resumen, errores y accesos fallidos. Permiso: view:admin_dashboard." },
  },
  de: {
    "/users": { title: "Nutzer", hint: "Suche, Kontostatus und Rolle. Gefährliche Aktionen brauchen eine Begründung." },
    "/roles": { title: "Rollen und Rechte", hint: "Matrix aus Rollen und Rechten. Erfordert manage:roles." },
    "/dive-logs": { title: "Logbuch", hint: "Logbuch-Moderation: ausblenden oder wiederherstellen." },
    "/dive-centers": { title: "Tauchbasen", hint: "Register der Tauchbasen. Recht: verify:entities." },
    "/shops": { title: "Geschäfte", hint: "Register der Geschäfte. Recht: verify:entities." },
    "/dive-sites": { title: "Tauchplätze", hint: "Katalog veröffentlichter Plätze. Meldungen stehen unter {link}.", link: "Tauchplatz-Meldungen" },
    "/marine-life": { title: "Meeresleben", hint: "Artenkatalog. Löschen ist eine gefährliche Aktion. Recht: manage:marine_life." },
    "/feed": { title: "Beiträge", hint: "Beitragsmoderation: ausblenden oder wiederherstellen (gefährliche Aktion mit Begründung)." },
    "/comments": { title: "Kommentare", hint: "Kommentarmoderation: ausblenden oder wiederherstellen." },
    "/reports": { title: "Meldungen und Moderation", hint: "Meldungswarteschlange. Statuswechsel ist eine gefährliche Aktion mit Audit-Begründung." },
    "/notifications": { title: "Benachrichtigungen", hint: "Push-Kampagnen mit ausdrücklicher Empfängerliste. Erfordert manage:settings." },
    "/subscriptions": { title: "Tarife und Abos", hint: "Plankatalog. Zuweisung unter Nutzer. Recht: manage:billing." },
    "/settings": { title: "Systemeinstellungen", hint: "Schlüssel und Wert. Speichern ist eine gefährliche Aktion und braucht eine Begründung. Erfordert manage:settings." },
    "/feature-flags": { title: "Funktionsflags", hint: "Flags ein- oder auszuschalten ist eine gefährliche Aktion mit Begründung. Erfordert manage:settings." },
    "/audit-logs": { title: "Audit der Admin-Aktionen", hint: "Filter: Admin-ID, Aktion und Zieltyp. Recht: view:audit_logs." },
    "/integrations": { title: "Integrationen", hint: "Speichern, Bearbeiten und Löschen sind gefährliche Aktionen und brauchen eine Begründung. Recht: manage:integrations." },
    "/cms": { title: "CMS (Seiten)", hint: "Anlegen, Status ändern, löschen. Recht: manage:cms." },
    "/import-export": { title: "Import und Export", hint: "Warteschlange der Import- und Export-Aufträge. Recht: view:audit_logs." },
    "/merge": { title: "Duplikate zusammenführen" },
    "/legal": { title: "Recht und Compliance", hint: "Anträge auf Export und Löschung (DSGVO). Erfordert manage:users." },
    "/analytics": { title: "Analysen", hint: "Übersicht, Fehler und fehlgeschlagene Anmeldungen. Recht: view:admin_dashboard." },
  },
  fr: {
    "/users": { title: "Utilisateurs", hint: "Recherche, statut du compte et rôle. Les actions dangereuses exigent un motif." },
    "/roles": { title: "Rôles et droits", hint: "Matrice des rôles et permissions. Requiert manage:roles." },
    "/dive-logs": { title: "Carnet", hint: "Modération du carnet : masquer ou restaurer." },
    "/dive-centers": { title: "Centres de plongée", hint: "Registre des centres. Droit : verify:entities." },
    "/shops": { title: "Magasins", hint: "Registre des magasins. Droit : verify:entities." },
    "/dive-sites": { title: "Sites de plongée", hint: "Catalogue des sites publiés. Les propositions sont dans {link}.", link: "Propositions de sites" },
    "/marine-life": { title: "Vie marine", hint: "Catalogue des espèces. La suppression est une action dangereuse. Droit : manage:marine_life." },
    "/feed": { title: "Fil", hint: "Modération des publications : masquer ou restaurer (action dangereuse avec motif)." },
    "/comments": { title: "Commentaires", hint: "Modération des commentaires : masquer ou restaurer." },
    "/reports": { title: "Signalements et modération", hint: "File des signalements. Changer le statut est une action dangereuse avec motif d’audit." },
    "/notifications": { title: "Notifications", hint: "Campagnes push avec liste explicite de destinataires. Requiert manage:settings." },
    "/subscriptions": { title: "Offres et abonnements", hint: "Catalogue des offres. L’attribution se fait dans Utilisateurs. Droit : manage:billing." },
    "/settings": { title: "Réglages système", hint: "Clé et valeur. Enregistrer est une action dangereuse et exige un motif. Requiert manage:settings." },
    "/feature-flags": { title: "Indicateurs", hint: "Activer ou désactiver un indicateur est une action dangereuse avec motif. Requiert manage:settings." },
    "/audit-logs": { title: "Audit des actions admin", hint: "Filtres : ID admin, action et type de cible. Droit : view:audit_logs." },
    "/integrations": { title: "Intégrations", hint: "Enregistrer, modifier et supprimer sont des actions dangereuses et exigent un motif. Droit : manage:integrations." },
    "/cms": { title: "CMS (pages)", hint: "Créer, changer le statut, supprimer. Droit : manage:cms." },
    "/import-export": { title: "Import et export", hint: "File des tâches d’import et d’export. Droit : view:audit_logs." },
    "/merge": { title: "Fusion des doublons" },
    "/legal": { title: "Droit et conformité", hint: "Demandes d’export et de suppression (RGPD). Requiert manage:users." },
    "/analytics": { title: "Analytique", hint: "Synthèse, erreurs et connexions échouées. Droit : view:admin_dashboard." },
  },
  zh: {
    "/users": { title: "用户", hint: "搜索、账号状态和角色。危险操作需要填写原因。" },
    "/roles": { title: "角色与权限", hint: "角色和权限矩阵。需要 manage:roles。" },
    "/dive-logs": { title: "潜水日志", hint: "日志审核：隐藏或恢复。" },
    "/dive-centers": { title: "潜水中心", hint: "潜水中心名录。权限：verify:entities。" },
    "/shops": { title: "商店", hint: "商店名录。权限：verify:entities。" },
    "/dive-sites": { title: "潜点", hint: "已发布潜点目录。用户提交在{link}。", link: "潜点提交" },
    "/marine-life": { title: "海洋生物", hint: "物种目录。删除是危险操作。权限：manage:marine_life。" },
    "/feed": { title: "动态", hint: "动态审核：隐藏或恢复（需填写原因的危险操作）。" },
    "/comments": { title: "评论", hint: "评论审核：隐藏或恢复。" },
    "/reports": { title: "举报与审核", hint: "举报队列。更改状态是需要审计原因的危险操作。" },
    "/notifications": { title: "通知", hint: "带明确接收人列表的推送活动。需要 manage:settings。" },
    "/subscriptions": { title: "套餐与订阅", hint: "套餐目录。在用户页分配。权限：manage:billing。" },
    "/settings": { title: "系统设置", hint: "键和值。保存是需要填写原因的危险操作。需要 manage:settings。" },
    "/feature-flags": { title: "功能开关", hint: "开关功能旗标是需要原因的危险操作。需要 manage:settings。" },
    "/audit-logs": { title: "管理员操作审计", hint: "筛选：管理员 ID、操作、对象类型。权限：view:audit_logs。" },
    "/integrations": { title: "集成", hint: "保存、编辑和删除是需要填写原因的危险操作。权限：manage:integrations。" },
    "/cms": { title: "CMS（页面）", hint: "创建、更改状态、删除。权限：manage:cms。" },
    "/import-export": { title: "导入与导出", hint: "数据任务队列。权限：view:audit_logs。" },
    "/merge": { title: "合并重复项" },
    "/legal": { title: "法律与合规", hint: "数据导出和删除请求（GDPR）。需要 manage:users。" },
    "/analytics": { title: "分析", hint: "汇总、错误和登录失败。权限：view:admin_dashboard。" },
  },
  ar: {
    "/users": { title: "المستخدمون", hint: "بحث وحالة الحساب والدور. الإجراءات الخطرة تحتاج سببًا." },
    "/roles": { title: "الأدوار والصلاحيات", hint: "مصفوفة الأدوار والصلاحيات. يتطلب manage:roles." },
    "/dive-logs": { title: "سجلات الغوص", hint: "إشراف السجل: إخفاء أو استعادة." },
    "/dive-centers": { title: "مراكز الغوص", hint: "سجل مراكز الغوص. الصلاحية: verify:entities." },
    "/shops": { title: "المتاجر", hint: "سجل المتاجر. الصلاحية: verify:entities." },
    "/dive-sites": { title: "مواقع الغوص", hint: "دليل المواقع المنشورة. مقترحات المستخدمين في {link}.", link: "مقترحات المواقع" },
    "/marine-life": { title: "الحياة البحرية", hint: "دليل الأنواع. الحذف إجراء خطر. الصلاحية: manage:marine_life." },
    "/feed": { title: "الخلاصة", hint: "إشراف المنشورات: إخفاء أو استعادة (إجراء خطر مع سبب)." },
    "/comments": { title: "التعليقات", hint: "إشراف التعليقات: إخفاء أو استعادة." },
    "/reports": { title: "البلاغات والإشراف", hint: "طابور البلاغات. تغيير الحالة إجراء خطر مع سبب تدقيق." },
    "/notifications": { title: "الإشعارات", hint: "حملات دفع بقائمة مستلمين صريحة. يتطلب manage:settings." },
    "/subscriptions": { title: "الخطط والاشتراكات", hint: "دليل الخطط. التعيين من صفحة المستخدمين. الصلاحية: manage:billing." },
    "/settings": { title: "إعدادات النظام", hint: "مفتاح وقيمة. الحفظ إجراء خطر ويحتاج سببًا. يتطلب manage:settings." },
    "/feature-flags": { title: "أعلام الميزات", hint: "تشغيل الأعلام أو إيقافها إجراء خطر مع سبب. يتطلب manage:settings." },
    "/audit-logs": { title: "تدقيق إجراءات المشرفين", hint: "التصفية: معرّف المسؤول والإجراء ونوع الهدف. الصلاحية: view:audit_logs." },
    "/integrations": { title: "التكاملات", hint: "الحفظ والتحرير والحذف إجراءات خطرة وتحتاج سببًا. الصلاحية: manage:integrations." },
    "/cms": { title: "CMS (صفحات)", hint: "إنشاء وتغيير الحالة والحذف. الصلاحية: manage:cms." },
    "/import-export": { title: "استيراد وتصدير", hint: "طابور مهام البيانات. الصلاحية: view:audit_logs." },
    "/merge": { title: "دمج التكرارات" },
    "/legal": { title: "القانون والامتثال", hint: "طلبات تصدير البيانات وحذفها (GDPR). يتطلب manage:users." },
    "/analytics": { title: "التحليلات", hint: "ملخص وأخطاء ومحاولات دخول فاشلة. الصلاحية: view:admin_dashboard." },
  },
};

export function PanelPageIntro({ page }: { page: PanelPageId }) {
  const { lang } = usePublicLocale();
  const intro = INTRO[lang][page];
  const hint = intro.hint ?? "";
  const parts = hint.split("{link}");
  return (
    <div>
      <h1 className="text-xl font-semibold text-white">{intro.title}</h1>
      {hint ? (
        <p className="mt-1 max-w-3xl text-sm text-zinc-400">
          {parts.length === 2 && intro.link ? (
            <>
              {parts[0]}
              <Link
                href="/dive-site-contributions"
                className="font-medium text-sky-400 underline decoration-sky-500/50 underline-offset-2 hover:text-sky-300"
              >
                {intro.link}
              </Link>
              {parts[1]}
            </>
          ) : (
            hint
          )}
        </p>
      ) : null}
    </div>
  );
}
