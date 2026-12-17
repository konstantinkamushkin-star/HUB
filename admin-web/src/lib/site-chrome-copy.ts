import { isPublicLang, type PublicLang } from "@/lib/public-copy";

export type SiteChromeCopy = {
  notFound: string;
  notFoundBody: string;
  backHome: string;
  partnerRegister: string;
  loading: string;
  pageErrorTitle: string;
  pageErrorBody: string;
  retry: string;
  fatalTitle: string;
  fatalBody: string;
  privacy: string;
  agreement: string;
  metaDescription: string;
  privacyTitle: string;
  privacyDescription: string;
  agreementTitle: string;
  agreementDescription: string;
  presentationSubtitle: string;
  scenarioSearch: string;
  scenarioBooking: string;
  scenarioLogbook: string;
  scenarioSupport: string;
};

const COPY: Record<PublicLang, SiteChromeCopy> = {
  ru: {
    notFound: "Страница не найдена",
    notFoundBody: "Похоже, эта страница уплыла глубже, чем мы ныряли. Проверьте адрес или вернитесь на главную.",
    backHome: "На главную",
    partnerRegister: "Регистрация партнёра",
    loading: "Загрузка…",
    pageErrorTitle: "Не удалось загрузить страницу",
    pageErrorBody: "После обновления сайта иногда мешает кэш браузера. Попробуйте жёсткое обновление: Ctrl+Shift+R (на Mac — Cmd+Shift+R).",
    retry: "Повторить",
    fatalTitle: "Критическая ошибка интерфейса",
    fatalBody: "Обновите страницу без кэша: Ctrl+Shift+R (на Mac — Cmd+Shift+R). Если ошибка повторяется, попробуйте чуть позже.",
    privacy: "Политика конфиденциальности",
    agreement: "Пользовательское соглашение",
    metaDescription: "Платформа для дайверов и дайв-бизнеса. Скачайте приложение и подайте заявку на подключение к каталогу.",
    privacyTitle: "Политика конфиденциальности — DiveHub",
    privacyDescription: "Политика обработки персональных данных сервиса DiveHub. Оператор: ИП Попов-Толмачёв Д. Б.",
    agreementTitle: "Пользовательское соглашение — DiveHub",
    agreementDescription: "Условия использования сервиса DiveHub. Оператор: ИП Попов-Толмачёв Д. Б.",
    presentationSubtitle: "Актуальные сценарии приложения",
    scenarioSearch: "Поиск",
    scenarioBooking: "Бронирование",
    scenarioLogbook: "Логбук",
    scenarioSupport: "Поддержка",
  },
  en: {
    notFound: "Page not found",
    notFoundBody: "This page seems to have drifted deeper than we dive. Check the address or go back home.",
    backHome: "Home",
    partnerRegister: "Partner registration",
    loading: "Loading…",
    pageErrorTitle: "Could not load the page",
    pageErrorBody: "After a site update the browser cache can get in the way. Try a hard refresh: Ctrl+Shift+R (on Mac, Cmd+Shift+R).",
    retry: "Try again",
    fatalTitle: "Critical interface error",
    fatalBody: "Refresh and bypass the cache (Ctrl+Shift+R or Cmd+Shift+R). If it keeps happening, try again in a moment.",
    privacy: "Privacy Policy",
    agreement: "Terms of Service",
    metaDescription: "A platform for divers and dive businesses. Download the app and apply to join the catalog.",
    privacyTitle: "Privacy Policy — DiveHub",
    privacyDescription: "DiveHub personal-data policy. Operator: IE Popov-Tolmachev D. B.",
    agreementTitle: "Terms of Service — DiveHub",
    agreementDescription: "DiveHub terms of use. Operator: IE Popov-Tolmachev D. B.",
    presentationSubtitle: "Live app scenarios",
    scenarioSearch: "Search",
    scenarioBooking: "Booking",
    scenarioLogbook: "Logbook",
    scenarioSupport: "Support",
  },
  es: {
    notFound: "Página no encontrada",
    notFoundBody: "Esta página parece haberse ido más hondo de lo que buceamos. Revisa la dirección o vuelve al inicio.",
    backHome: "Inicio",
    partnerRegister: "Registro de socio",
    loading: "Cargando…",
    pageErrorTitle: "No se pudo cargar la página",
    pageErrorBody: "Tras una actualización, la caché del navegador a veces estorba. Prueba una recarga forzada: Ctrl+Shift+R (en Mac, Cmd+Shift+R).",
    retry: "Reintentar",
    fatalTitle: "Error crítico de la interfaz",
    fatalBody: "Recarga omitiendo la caché (Ctrl+Shift+R o Cmd+Shift+R). Si se repite, inténtalo de nuevo dentro de un momento.",
    privacy: "Política de privacidad",
    agreement: "Condiciones de uso",
    metaDescription: "Plataforma para buceadores y negocios de buceo. Descarga la app y solicita entrar en el catálogo.",
    privacyTitle: "Política de privacidad — DiveHub",
    privacyDescription: "Política de datos personales de DiveHub. Operador: IE Popov-Tolmachev D. B.",
    agreementTitle: "Condiciones de uso — DiveHub",
    agreementDescription: "Condiciones de uso de DiveHub. Operador: IE Popov-Tolmachev D. B.",
    presentationSubtitle: "Escenarios actuales de la app",
    scenarioSearch: "Búsqueda",
    scenarioBooking: "Reservas",
    scenarioLogbook: "Cuaderno",
    scenarioSupport: "Soporte",
  },
  de: {
    notFound: "Seite nicht gefunden",
    notFoundBody: "Diese Seite ist tiefer abgetrieben, als wir tauchen. Prüfe die Adresse oder geh zurück zur Startseite.",
    backHome: "Zur Startseite",
    partnerRegister: "Partnerregistrierung",
    loading: "Wird geladen…",
    pageErrorTitle: "Seite konnte nicht geladen werden",
    pageErrorBody: "Nach einem Update stört manchmal der Browser-Cache. Versuch ein hartes Neuladen: Strg+Umschalt+R (am Mac Befehl+Umschalt+R).",
    retry: "Erneut versuchen",
    fatalTitle: "Kritischer Oberflächenfehler",
    fatalBody: "Seite ohne Cache neu laden (Strg+Umschalt+R oder Befehl+Umschalt+R). Wenn es bleibt, versuche es gleich noch einmal.",
    privacy: "Datenschutzerklärung",
    agreement: "Nutzungsbedingungen",
    metaDescription: "Plattform für Taucher und Tauchbetriebe. App laden und Aufnahme in den Katalog beantragen.",
    privacyTitle: "Datenschutzerklärung — DiveHub",
    privacyDescription: "DiveHub-Richtlinie zu personenbezogenen Daten. Betreiber: IE Popov-Tolmachev D. B.",
    agreementTitle: "Nutzungsbedingungen — DiveHub",
    agreementDescription: "Nutzungsbedingungen von DiveHub. Betreiber: IE Popov-Tolmachev D. B.",
    presentationSubtitle: "Aktuelle App-Szenarien",
    scenarioSearch: "Suche",
    scenarioBooking: "Buchung",
    scenarioLogbook: "Logbuch",
    scenarioSupport: "Support",
  },
  fr: {
    notFound: "Page introuvable",
    notFoundBody: "Cette page a dérivé plus profond que nos plongées. Vérifiez l’adresse ou revenez à l’accueil.",
    backHome: "Accueil",
    partnerRegister: "Inscription partenaire",
    loading: "Chargement…",
    pageErrorTitle: "Impossible de charger la page",
    pageErrorBody: "Après une mise à jour, le cache du navigateur peut gêner. Essayez un rechargement forcé : Ctrl+Maj+R (sur Mac, Cmd+Maj+R).",
    retry: "Réessayer",
    fatalTitle: "Erreur critique de l’interface",
    fatalBody: "Rechargez en ignorant le cache (Ctrl+Maj+R ou Cmd+Maj+R). Si cela se répète, réessayez dans un instant.",
    privacy: "Politique de confidentialité",
    agreement: "Conditions d’utilisation",
    metaDescription: "Plateforme pour plongeurs et entreprises de plongée. Téléchargez l’application et demandez à rejoindre le catalogue.",
    privacyTitle: "Politique de confidentialité — DiveHub",
    privacyDescription: "Politique de données personnelles de DiveHub. Opérateur : IE Popov-Tolmachev D. B.",
    agreementTitle: "Conditions d’utilisation — DiveHub",
    agreementDescription: "Conditions d’utilisation de DiveHub. Opérateur : IE Popov-Tolmachev D. B.",
    presentationSubtitle: "Scénarios actuels de l’application",
    scenarioSearch: "Recherche",
    scenarioBooking: "Réservation",
    scenarioLogbook: "Carnet",
    scenarioSupport: "Assistance",
  },
  zh: {
    notFound: "找不到页面",
    notFoundBody: "这个页面似乎潜到了我们到不了的深处。请检查地址，或返回首页。",
    backHome: "返回首页",
    partnerRegister: "合作方注册",
    loading: "加载中…",
    pageErrorTitle: "无法加载页面",
    pageErrorBody: "网站更新后，浏览器缓存有时会挡路。请强制刷新：Ctrl+Shift+R（Mac 上是 Cmd+Shift+R）。",
    retry: "重试",
    fatalTitle: "界面严重错误",
    fatalBody: "请跳过缓存刷新页面（Ctrl+Shift+R 或 Cmd+Shift+R）。如果反复出现，请稍后再试。",
    privacy: "隐私政策",
    agreement: "用户协议",
    metaDescription: "面向潜水员和潜水商家的平台。下载应用并申请加入目录。",
    privacyTitle: "隐私政策 — DiveHub",
    privacyDescription: "DiveHub 个人数据处理政策。运营者：IE Popov-Tolmachev D. B.",
    agreementTitle: "用户协议 — DiveHub",
    agreementDescription: "DiveHub 使用条款。运营者：IE Popov-Tolmachev D. B.",
    presentationSubtitle: "应用中的实际场景",
    scenarioSearch: "搜索",
    scenarioBooking: "预订",
    scenarioLogbook: "日志",
    scenarioSupport: "支持",
  },
  ar: {
    notFound: "الصفحة غير موجودة",
    notFoundBody: "يبدو أن هذه الصفحة غاصت أعمق مما نغوص. تحقق من العنوان أو عد إلى الرئيسية.",
    backHome: "إلى الرئيسية",
    partnerRegister: "تسجيل الشريك",
    loading: "جارٍ التحميل…",
    pageErrorTitle: "تعذر تحميل الصفحة",
    pageErrorBody: "بعد تحديث الموقع قد تعيق ذاكرة المتصفح العرض. جرّب تحديثًا قويًا: Ctrl+Shift+R (على ماك Cmd+Shift+R).",
    retry: "إعادة المحاولة",
    fatalTitle: "خطأ حرج في الواجهة",
    fatalBody: "حدّث الصفحة مع تجاهل الذاكرة المؤقتة (Ctrl+Shift+R أو Cmd+Shift+R). إذا تكرر، أعد المحاولة بعد قليل.",
    privacy: "سياسة الخصوصية",
    agreement: "شروط الاستخدام",
    metaDescription: "منصة للغواصين وأعمال الغوص. نزّل التطبيق وقدّم طلب الانضمام إلى الدليل.",
    privacyTitle: "سياسة الخصوصية — DiveHub",
    privacyDescription: "سياسة بيانات DiveHub الشخصية. المشغّل: IE Popov-Tolmachev D. B.",
    agreementTitle: "شروط الاستخدام — DiveHub",
    agreementDescription: "شروط استخدام DiveHub. المشغّل: IE Popov-Tolmachev D. B.",
    presentationSubtitle: "سيناريوهات التطبيق الحالية",
    scenarioSearch: "بحث",
    scenarioBooking: "حجز",
    scenarioLogbook: "سجل الغوص",
    scenarioSupport: "الدعم",
  },
};

export function siteChromeCopy(lang: PublicLang): SiteChromeCopy {
  return COPY[lang];
}

export function langFromAccept(header: string | null): PublicLang {
  if (!header) return "ru";
  const tags = header.split(",").map((part) => part.trim().split(";")[0] ?? "");
  for (const tag of tags) {
    const code = tag.slice(0, 2).toLowerCase();
    if (isPublicLang(code)) return code;
  }
  return "ru";
}
