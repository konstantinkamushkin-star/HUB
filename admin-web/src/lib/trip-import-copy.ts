import type { PublicLang } from "@/lib/public-copy";

export type TripImportCopy = {
  title: string;
  intro: string;
  warning: string;
  centerId: string;
  chooseCenter: string;
  centersError: string;
  importError: string;
  listError: string;
  oneTitle: string;
  oneHint: string;
  importing: string;
  importOne: string;
  tripId: string;
  photos: (mirrored: number, kept: number) => string;
  listTitle: string;
  listHint: string;
  maxTrips: string;
  importingList: string;
  importList: string;
  summary: (imported: number, skipped: number, candidates: number) => string;
  skipped: (urls: string) => string;
};

const COPY: Record<PublicLang, TripImportCopy> = {
  ru: {
    title: "Импорт поездок с сайта",
    intro:
      "Сервер читает страницу, забирает текст и фото и сохраняет поездку для выбранного дайв-центра. Нужно право модерировать контент.",
    warning:
      "Убедитесь, что у вас есть право на разбор целевого сайта. Страницы только с JS без HTML (SPA без серверного рендера) могут не импортироваться.",
    centerId: "Дайв-центр (организатор)",
    chooseCenter: "Выберите центр",
    centersError: "Не удалось загрузить центры. Вставьте идентификатор вручную.",
    importError: "Ошибка импорта",
    listError: "Ошибка импорта списка",
    oneTitle: "Одна поездка — прямая ссылка",
    oneHint: "URL страницы конкретного тура, сафари или поездки.",
    importing: "Импорт…",
    importOne: "Импортировать",
    tripId: "ID поездки",
    photos: (mirrored, kept) => `зеркально: ${mirrored} · внешние оставлены: ${kept}`,
    listTitle: "Несколько поездок — страница каталога",
    listHint:
      "Укажите URL списка туров на том же домене. Модель выберет ссылки на карточки, затем каждая страница импортируется как отдельная поездка.",
    maxTrips: "Макс. туров",
    importingList: "Импорт списка…",
    importList: "Импортировать каталог",
    summary: (imported, skipped, candidates) =>
      `импортировано ${imported} · пропущено ${skipped} · кандидатов ${candidates}`,
    skipped: (urls) => `пропущено: ${urls}`,
  },
  en: {
    title: "Import trips from a website",
    intro:
      "The server reads the page, takes the text and photos, and saves a trip for the selected dive center. This needs permission to moderate content.",
    warning:
      "Make sure you may parse the target site. JavaScript-only pages with no HTML (an SPA without server rendering) may fail to import.",
    centerId: "Dive center (organizer)",
    chooseCenter: "Choose a center",
    centersError: "Could not load centers. Paste the identifier.",
    importError: "Import failed",
    listError: "Listing import failed",
    oneTitle: "One trip — direct link",
    oneHint: "URL of a specific tour, safari, or trip page.",
    importing: "Importing…",
    importOne: "Import",
    tripId: "Trip ID",
    photos: (mirrored, kept) => `mirrored: ${mirrored} · kept external: ${kept}`,
    listTitle: "Several trips — catalog page",
    listHint:
      "Enter a tour-list URL on the same domain. The model picks tour-card links, then each page is imported as its own trip.",
    maxTrips: "Max tours",
    importingList: "Importing the list…",
    importList: "Import catalog",
    summary: (imported, skipped, candidates) =>
      `imported ${imported} · skipped ${skipped} · candidates ${candidates}`,
    skipped: (urls) => `skipped: ${urls}`,
  },
  es: {
    title: "Importar viajes desde un sitio web",
    intro:
      "El servidor lee la página, toma el texto y las fotos y guarda un viaje para el centro de buceo elegido. Hace falta permiso para moderar el contenido.",
    warning:
      "Asegúrate de tener derecho a analizar el sitio web de destino. Las páginas que solo se cargan en el navegador pueden no importarse.",
    centerId: "Centro de buceo (organizador)",
    chooseCenter: "Elige un centro",
    centersError: "No se pudieron cargar los centros. Pega el identificador.",
    importError: "Error de importación",
    listError: "Error al importar la lista",
    oneTitle: "Un viaje — enlace directo",
    oneHint: "URL de la página de un tour, safari o viaje concreto.",
    importing: "Importando…",
    importOne: "Importar",
    tripId: "ID del viaje",
    photos: (mirrored, kept) => `copiadas: ${mirrored} · externas conservadas: ${kept}`,
    listTitle: "Varios viajes — página de catálogo",
    listHint:
      "Indica la URL de una lista de tours del mismo dominio. El modelo elegirá enlaces a fichas y cada página se importará como un viaje.",
    maxTrips: "Máx. de tours",
    importingList: "Importando la lista…",
    importList: "Importar catálogo",
    summary: (imported, skipped, candidates) =>
      `importados ${imported} · omitidos ${skipped} · candidatos ${candidates}`,
    skipped: (urls) => `omitidos: ${urls}`,
  },
  de: {
    title: "Reisen von einer Website importieren",
    intro:
      "Der Server liest die Seite, übernimmt Text und Fotos und speichert eine Reise für die gewählte Tauchbasis. Dafür braucht es das Recht, Inhalte zu moderieren.",
    warning:
      "Stell sicher, dass das Auslesen der Zielseite erlaubt ist. Reine JavaScript-Seiten ohne HTML (SPA ohne Server-Rendering) lassen sich möglicherweise nicht importieren.",
    centerId: "Tauchzentrum (Veranstalter)",
    chooseCenter: "Zentrum wählen",
    centersError: "Zentren konnten nicht geladen werden. Kennung einfügen.",
    importError: "Import fehlgeschlagen",
    listError: "Listenimport fehlgeschlagen",
    oneTitle: "Eine Reise — direkter Link",
    oneHint: "URL einer konkreten Tour-, Safari- oder Reiseseite.",
    importing: "Import läuft…",
    importOne: "Importieren",
    tripId: "Reise-ID",
    photos: (mirrored, kept) => `gespiegelt: ${mirrored} · extern belassen: ${kept}`,
    listTitle: "Mehrere Reisen — Katalogseite",
    listHint:
      "Gib die URL einer Tourliste auf derselben Domain an. Das Modell wählt Karten-Links, danach wird jede Seite als eigene Reise importiert.",
    maxTrips: "Max. Touren",
    importingList: "Liste wird importiert…",
    importList: "Katalog importieren",
    summary: (imported, skipped, candidates) =>
      `importiert ${imported} · übersprungen ${skipped} · Kandidaten ${candidates}`,
    skipped: (urls) => `übersprungen: ${urls}`,
  },
  fr: {
    title: "Importer des voyages depuis un site web",
    intro:
      "Le serveur lit la page, prend le texte et les photos et enregistre un voyage pour le centre de plongée choisi. Il faut le droit de modérer le contenu.",
    warning:
      "Vérifiez que vous avez le droit d’analyser le site web cible. Les pages qui ne se chargent que dans le navigateur peuvent ne pas s’importer.",
    centerId: "Centre de plongée (organisateur)",
    chooseCenter: "Choisir un centre",
    centersError: "Impossible de charger les centres. Collez l’identifiant.",
    importError: "Échec de l’import",
    listError: "Échec de l’import de la liste",
    oneTitle: "Un voyage — lien direct",
    oneHint: "URL de la page d’un circuit, d’un safari ou d’un voyage précis.",
    importing: "Import…",
    importOne: "Importer",
    tripId: "ID du voyage",
    photos: (mirrored, kept) => `copiées : ${mirrored} · externes conservées : ${kept}`,
    listTitle: "Plusieurs voyages — page catalogue",
    listHint:
      "Indiquez l’URL d’une liste de circuits sur le même domaine. Le modèle choisit les liens de fiches, puis chaque page est importée comme un voyage.",
    maxTrips: "Tours max.",
    importingList: "Import de la liste…",
    importList: "Importer le catalogue",
    summary: (imported, skipped, candidates) =>
      `importés ${imported} · ignorés ${skipped} · candidats ${candidates}`,
    skipped: (urls) => `ignorés : ${urls}`,
  },
  zh: {
    title: "从网站导入行程",
    intro:
      "服务器读取页面，提取文字和照片，并为所选潜水中心保存行程。需要内容审核权限。",
    warning: "请确认你有权抓取目标网站。只有 JavaScript、没有 HTML 的页面（无服务端渲染的单页应用）可能无法导入。",
    centerId: "潜水中心（组织者）",
    chooseCenter: "选择中心",
    centersError: "无法加载中心列表。请手动粘贴标识。",
    importError: "导入失败",
    listError: "列表导入失败",
    oneTitle: "单个行程——直接链接",
    oneHint: "某个具体行程、船潜或旅行页面的 URL。",
    importing: "正在导入…",
    importOne: "导入",
    tripId: "行程 ID",
    photos: (mirrored, kept) => `已镜像 ${mirrored} · 保留外部 ${kept}`,
    listTitle: "多个行程——目录页",
    listHint: "填写同一域名下的行程列表 URL。模型会选出卡片链接，然后把每个页面导入为单独的行程。",
    maxTrips: "最多行程数",
    importingList: "正在导入列表…",
    importList: "导入目录",
    summary: (imported, skipped, candidates) =>
      `已导入 ${imported} · 已跳过 ${skipped} · 候选 ${candidates}`,
    skipped: (urls) => `已跳过：${urls}`,
  },
  ar: {
    title: "استيراد الرحلات من موقع ويب",
    intro:
      "يقرأ الخادم الصفحة ويستخرج النص والصور ويحفظ رحلة لمركز الغوص المختار. يلزم إذن الإشراف على المحتوى.",
    warning:
      "تأكد أن لديك حق تحليل موقع الويب المستهدف. الصفحات التي تُحمَّل في المتصفح فقط قد لا تُستورَد.",
    centerId: "مركز الغوص (المنظّم)",
    chooseCenter: "اختر مركزاً",
    centersError: "تعذر تحميل المراكز. الصق المعرّف يدوياً.",
    importError: "فشل الاستيراد",
    listError: "فشل استيراد القائمة",
    oneTitle: "رحلة واحدة — رابط مباشر",
    oneHint: "عنوان صفحة جولة أو سفاري أو رحلة محددة.",
    importing: "جارٍ الاستيراد…",
    importOne: "استيراد",
    tripId: "معرّف الرحلة",
    photos: (mirrored, kept) => `منسوخة: ${mirrored} · خارجية مُبقاة: ${kept}`,
    listTitle: "عدة رحلات — صفحة فهرس",
    listHint:
      "أدخل عنوان قائمة الجولات على النطاق نفسه. يختار النموذج روابط البطاقات ثم تُستورَد كل صفحة كرحلة مستقلة.",
    maxTrips: "الحد الأقصى للجولات",
    importingList: "جارٍ استيراد القائمة…",
    importList: "استيراد الفهرس",
    summary: (imported, skipped, candidates) =>
      `مستورَد ${imported} · متجاوز ${skipped} · مرشحون ${candidates}`,
    skipped: (urls) => `تم التجاوز: ${urls}`,
  },
};

export function tripImportCopy(lang: PublicLang): TripImportCopy {
  return COPY[lang];
}
