import type { PublicLang } from "@/lib/public-copy";

export type VerificationCopy = {
  title: string;
  intro: string;
  loadError: string;
  empty: string;
  total: (n: number) => string;
  needDecision: (n: number) => string;
  pending: string;
  verified: string;
  rejected: string;
  moreInfo: string;
  revoked: string;
  diveCenter: string;
  shop: string;
  user: string;
  untitled: string;
  noAddress: string;
  noEmail: string;
  phone: string;
  emailLabel: string;
  proofLoading: string;
  proof: string;
  noProof: string;
  noProofInRequest: string;
  openProofFailed: string;
  requestLine: (when: string, attempt: number) => string;
  comment: string;
  accept: string;
  reject: string;
  contact: string;
  openMail: string;
  decided: string;
  modalAccept: string;
  modalReject: string;
  modalContact: string;
  hintContact: string;
  hintAccept: string;
  hintReject: string;
  auditLabel: string;
  auditPlaceholder: string;
  noteLabel: string;
  notePlaceholder: string;
  cancel: string;
  saving: string;
  confirm: string;
  reasonTooShort: string;
  saveError: string;
  mailSubject: string;
  mailBody: (id: string) => string;
};

function doc(partial: VerificationCopy): VerificationCopy {
  return partial;
}

const COPY: Record<PublicLang, VerificationCopy> = {
  ru: doc({
    title: "Верификация",
    intro: "Заявки с публичной формы регистрации бизнеса. Решение — только у роли с правом verify:entities. Для каждого действия нужен комментарий в журнал аудита (мин. 3 символа).",
    loadError: "Не удалось загрузить заявки",
    empty: "Заявок пока нет.",
    total: (n) => `Всего: ${n}`,
    needDecision: (n) => `Требуют решения: ${n}`,
    pending: "Ожидает",
    verified: "Принято",
    rejected: "Отклонено",
    moreInfo: "Нужна информация",
    revoked: "Отозвано",
    diveCenter: "Дайв-центр",
    shop: "Магазин",
    user: "Пользователь",
    untitled: "Без названия",
    noAddress: "Адрес не указан",
    noEmail: "В заявке нет contactEmail — письмо партнёру вручную по другим данным.",
    phone: "Тел.:",
    emailLabel: "Почта:",
    proofLoading: "Загрузка документа…",
    proof: "Документ подтверждения",
    noProof: "Документ подтверждения не приложен",
    noProofInRequest: "Нет документа подтверждения в заявке",
    openProofFailed: "Не удалось открыть документ",
    requestLine: (when, attempt) => `Заявка · ${when} · попытка ${attempt}`,
    comment: "Комментарий:",
    accept: "Принять",
    reject: "Отклонить",
    contact: "Связаться с заявителем",
    openMail: "Открыть письмо…",
    decided: "Решение принято",
    modalAccept: "Принять заявку",
    modalReject: "Отклонить заявку",
    modalContact: "Связаться с заявителем",
    hintContact: "Статус заявки станет «Нужна информация». Опишите, что уточнить у заявителя; при необходимости используйте «Открыть письмо…» на карточке.",
    hintAccept: "Центр или магазин будет активирован, партнёру создадут вход, если в заявке указан email.",
    hintReject: "Заявка будет отклонена, объект останется неактивным.",
    auditLabel: "Комментарий для журнала аудита",
    auditPlaceholder: "Кратко: основание решения (обязательно, от 3 символов)",
    noteLabel: "Заметка к заявке (необязательно)",
    notePlaceholder: "Видна в истории заявки",
    cancel: "Отмена",
    saving: "Сохранение…",
    confirm: "Подтвердить",
    reasonTooShort: "Укажите комментарий для журнала аудита (не менее 3 символов).",
    saveError: "Ошибка сохранения",
    mailSubject: "DiveHub — заявка на верификацию",
    mailBody: (id) => `Здравствуйте!\n\nПо вашей заявке (ID ${id}…):\n\n`,
  }),
  en: doc({
    title: "Verification",
    intro: "Applications from the public business registration form. Only a role with verify:entities can decide. Every action needs an audit comment (at least 3 characters).",
    loadError: "Could not load applications",
    empty: "No applications yet.",
    total: (n) => `Total: ${n}`,
    needDecision: (n) => `Need a decision: ${n}`,
    pending: "Pending",
    verified: "Accepted",
    rejected: "Rejected",
    moreInfo: "More information",
    revoked: "Revoked",
    diveCenter: "Dive center",
    shop: "Shop",
    user: "User",
    untitled: "Untitled",
    noAddress: "No address",
    noEmail: "This application has no contact email. Contact the partner using the other details.",
    phone: "Phone:",
    emailLabel: "Email:",
    proofLoading: "Loading document…",
    proof: "Proof of ownership",
    noProof: "No proof document attached",
    noProofInRequest: "This application has no proof document",
    openProofFailed: "Could not open the document",
    requestLine: (when, attempt) => `Application · ${when} · attempt ${attempt}`,
    comment: "Comment:",
    accept: "Accept",
    reject: "Reject",
    contact: "Contact the applicant",
    openMail: "Open email…",
    decided: "Decision recorded",
    modalAccept: "Accept application",
    modalReject: "Reject application",
    modalContact: "Contact the applicant",
    hintContact: "The status becomes “More information”. Say what to clarify. Use Open email on the card if you need to write to them.",
    hintAccept: "The center or shop will be activated. A sign-in is created for the partner when the application has an email.",
    hintReject: "The application will be rejected. The listing stays inactive.",
    auditLabel: "Audit log comment",
    auditPlaceholder: "Short reason for the decision (required, at least 3 characters)",
    noteLabel: "Note on the application (optional)",
    notePlaceholder: "Shown in the application history",
    cancel: "Cancel",
    saving: "Saving…",
    confirm: "Confirm",
    reasonTooShort: "Enter an audit comment of at least 3 characters.",
    saveError: "Could not save",
    mailSubject: "DiveHub — verification application",
    mailBody: (id) => `Hello,\n\nAbout your application (ID ${id}…):\n\n`,
  }),
  es: doc({
    title: "Verificación",
    intro: "Solicitudes del formulario público de registro. Solo un rol con verify:entities puede decidir. Cada acción necesita un comentario de auditoría (mínimo 3 caracteres).",
    loadError: "No se pudieron cargar las solicitudes",
    empty: "Aún no hay solicitudes.",
    total: (n) => `Total: ${n}`,
    needDecision: (n) => `Requieren decisión: ${n}`,
    pending: "Pendiente",
    verified: "Aceptada",
    rejected: "Rechazada",
    moreInfo: "Falta información",
    revoked: "Revocada",
    diveCenter: "Centro de buceo",
    shop: "Tienda",
    user: "Usuario",
    untitled: "Sin nombre",
    noAddress: "Sin dirección",
    noEmail: "La solicitud no tiene email de contacto. Escribe al socio con los demás datos.",
    phone: "Tel.:",
    emailLabel: "Correo:",
    proofLoading: "Cargando documento…",
    proof: "Documento de titularidad",
    noProof: "No hay documento adjunto",
    noProofInRequest: "La solicitud no incluye un documento",
    openProofFailed: "No se pudo abrir el documento",
    requestLine: (when, attempt) => `Solicitud · ${when} · intento ${attempt}`,
    comment: "Comentario:",
    accept: "Aceptar",
    reject: "Rechazar",
    contact: "Contactar al solicitante",
    openMail: "Abrir correo…",
    decided: "Decisión registrada",
    modalAccept: "Aceptar solicitud",
    modalReject: "Rechazar solicitud",
    modalContact: "Contactar al solicitante",
    hintContact: "El estado pasará a «Falta información». Indica qué hay que aclarar. Si hace falta, usa «Abrir correo…» en la ficha.",
    hintAccept: "El centro o la tienda se activará. Si hay email, se creará un acceso para el socio.",
    hintReject: "La solicitud se rechazará y el anuncio seguirá inactivo.",
    auditLabel: "Comentario para el registro de auditoría",
    auditPlaceholder: "Motivo breve (obligatorio, desde 3 caracteres)",
    noteLabel: "Nota de la solicitud (opcional)",
    notePlaceholder: "Visible en el historial",
    cancel: "Cancelar",
    saving: "Guardando…",
    confirm: "Confirmar",
    reasonTooShort: "Escribe un comentario de auditoría de al menos 3 caracteres.",
    saveError: "No se pudo guardar",
    mailSubject: "DiveHub — solicitud de verificación",
    mailBody: (id) => `Hola:\n\nSobre tu solicitud (ID ${id}…):\n\n`,
  }),
  de: doc({
    title: "Verifizierung",
    intro: "Anträge aus dem öffentlichen Registrierungsformular. Entscheiden darf nur eine Rolle mit verify:entities. Jede Aktion braucht einen Audit-Kommentar (mindestens 3 Zeichen).",
    loadError: "Anträge konnten nicht geladen werden",
    empty: "Noch keine Anträge.",
    total: (n) => `Gesamt: ${n}`,
    needDecision: (n) => `Entscheidung nötig: ${n}`,
    pending: "Offen",
    verified: "Angenommen",
    rejected: "Abgelehnt",
    moreInfo: "Mehr Informationen",
    revoked: "Widerrufen",
    diveCenter: "Tauchbasis",
    shop: "Shop",
    user: "Nutzer",
    untitled: "Ohne Namen",
    noAddress: "Keine Adresse",
    noEmail: "Im Antrag fehlt die Kontakt-E-Mail. Schreiben Sie den Partner über die übrigen Angaben an.",
    phone: "Tel.:",
    emailLabel: "E-Mail:",
    proofLoading: "Dokument wird geladen…",
    proof: "Nachweis",
    noProof: "Kein Nachweis angehängt",
    noProofInRequest: "Im Antrag liegt kein Nachweis",
    openProofFailed: "Dokument konnte nicht geöffnet werden",
    requestLine: (when, attempt) => `Antrag · ${when} · Versuch ${attempt}`,
    comment: "Kommentar:",
    accept: "Annehmen",
    reject: "Ablehnen",
    contact: "Antragsteller kontaktieren",
    openMail: "E-Mail öffnen…",
    decided: "Entscheidung gespeichert",
    modalAccept: "Antrag annehmen",
    modalReject: "Antrag ablehnen",
    modalContact: "Antragsteller kontaktieren",
    hintContact: "Der Status wird „Mehr Informationen“. Beschreiben Sie, was zu klären ist. Nutzen Sie bei Bedarf „E-Mail öffnen…“ auf der Karte.",
    hintAccept: "Basis oder Shop wird aktiviert. Wenn eine E-Mail angegeben ist, wird ein Zugang angelegt.",
    hintReject: "Der Antrag wird abgelehnt. Der Eintrag bleibt inaktiv.",
    auditLabel: "Kommentar für das Audit-Protokoll",
    auditPlaceholder: "Kurze Begründung (Pflicht, mindestens 3 Zeichen)",
    noteLabel: "Notiz zum Antrag (optional)",
    notePlaceholder: "Sichtbar in der Historie",
    cancel: "Abbrechen",
    saving: "Speichern…",
    confirm: "Bestätigen",
    reasonTooShort: "Geben Sie einen Audit-Kommentar mit mindestens 3 Zeichen ein.",
    saveError: "Speichern fehlgeschlagen",
    mailSubject: "DiveHub — Verifizierungsantrag",
    mailBody: (id) => `Guten Tag,\n\nzu Ihrem Antrag (ID ${id}…):\n\n`,
  }),
  fr: doc({
    title: "Vérification",
    intro: "Demandes du formulaire public d’inscription. Seul un rôle avec verify:entities peut décider. Chaque action exige un commentaire d’audit (3 caractères minimum).",
    loadError: "Impossible de charger les demandes",
    empty: "Aucune demande pour le moment.",
    total: (n) => `Total : ${n}`,
    needDecision: (n) => `À trancher : ${n}`,
    pending: "En attente",
    verified: "Acceptée",
    rejected: "Refusée",
    moreInfo: "Informations requises",
    revoked: "Révoquée",
    diveCenter: "Centre de plongée",
    shop: "Magasin",
    user: "Utilisateur",
    untitled: "Sans nom",
    noAddress: "Adresse absente",
    noEmail: "La demande n’a pas d’e-mail de contact. Écrivez au partenaire avec les autres données.",
    phone: "Tél. :",
    emailLabel: "E-mail :",
    proofLoading: "Chargement du document…",
    proof: "Justificatif",
    noProof: "Aucun justificatif joint",
    noProofInRequest: "La demande ne contient pas de justificatif",
    openProofFailed: "Impossible d’ouvrir le document",
    requestLine: (when, attempt) => `Demande · ${when} · tentative ${attempt}`,
    comment: "Commentaire :",
    accept: "Accepter",
    reject: "Refuser",
    contact: "Contacter le demandeur",
    openMail: "Ouvrir l’e-mail…",
    decided: "Décision enregistrée",
    modalAccept: "Accepter la demande",
    modalReject: "Refuser la demande",
    modalContact: "Contacter le demandeur",
    hintContact: "Le statut devient « Informations requises ». Indiquez ce qu’il faut préciser. Utilisez « Ouvrir l’e-mail… » sur la fiche si besoin.",
    hintAccept: "Le centre ou le magasin sera activé. Un accès est créé si la demande contient un e-mail.",
    hintReject: "La demande sera refusée. La fiche reste inactive.",
    auditLabel: "Commentaire pour le journal d’audit",
    auditPlaceholder: "Motif court (obligatoire, 3 caractères minimum)",
    noteLabel: "Note sur la demande (facultatif)",
    notePlaceholder: "Visible dans l’historique",
    cancel: "Annuler",
    saving: "Enregistrement…",
    confirm: "Confirmer",
    reasonTooShort: "Saisissez un commentaire d’audit d’au moins 3 caractères.",
    saveError: "Enregistrement impossible",
    mailSubject: "DiveHub — demande de vérification",
    mailBody: (id) => `Bonjour,\n\nAu sujet de votre demande (ID ${id}…) :\n\n`,
  }),
  zh: doc({
    title: "核验",
    intro: "来自公开商家登记表的申请。只有拥有 verify:entities 权限的角色可以决定。每次操作都需要至少 3 个字符的审计备注。",
    loadError: "无法加载申请",
    empty: "还没有申请。",
    total: (n) => `共 ${n} 条`,
    needDecision: (n) => `待决定：${n}`,
    pending: "待处理",
    verified: "已通过",
    rejected: "已拒绝",
    moreInfo: "需要补充信息",
    revoked: "已撤销",
    diveCenter: "潜水中心",
    shop: "商店",
    user: "用户",
    untitled: "未命名",
    noAddress: "未填写地址",
    noEmail: "申请里没有联系邮箱。请用其他资料联系合作方。",
    phone: "电话：",
    emailLabel: "邮箱：",
    proofLoading: "正在加载文件…",
    proof: "所有权证明",
    noProof: "没有附上证明文件",
    noProofInRequest: "申请中没有证明文件",
    openProofFailed: "无法打开文件",
    requestLine: (when, attempt) => `申请 · ${when} · 第 ${attempt} 次`,
    comment: "备注：",
    accept: "通过",
    reject: "拒绝",
    contact: "联系申请人",
    openMail: "打开邮件…",
    decided: "已记录决定",
    modalAccept: "通过申请",
    modalReject: "拒绝申请",
    modalContact: "联系申请人",
    hintContact: "状态会变为「需要补充信息」。请写明要澄清的内容。需要发信时，使用卡片上的「打开邮件…」。",
    hintAccept: "中心或商店会被激活。如果申请里有邮箱，会为合作方创建登录。",
    hintReject: "申请会被拒绝，条目保持未激活。",
    auditLabel: "审计日志备注",
    auditPlaceholder: "简要说明决定理由（必填，至少 3 个字符）",
    noteLabel: "申请备注（可选）",
    notePlaceholder: "会显示在申请历史中",
    cancel: "取消",
    saving: "正在保存…",
    confirm: "确认",
    reasonTooShort: "请填写至少 3 个字符的审计备注。",
    saveError: "保存失败",
    mailSubject: "DiveHub — 核验申请",
    mailBody: (id) => `你好：\n\n关于你的申请（ID ${id}…）：\n\n`,
  }),
  ar: doc({
    title: "التحقق",
    intro: "طلبات نموذج تسجيل النشاط العام. القرار متاح فقط لدور يملك verify:entities. كل إجراء يحتاج تعليق تدقيق (3 أحرف على الأقل).",
    loadError: "تعذر تحميل الطلبات",
    empty: "لا توجد طلبات بعد.",
    total: (n) => `المجموع: ${n}`,
    needDecision: (n) => `بانتظار قرار: ${n}`,
    pending: "بانتظار",
    verified: "مقبول",
    rejected: "مرفوض",
    moreInfo: "يلزم مزيد من المعلومات",
    revoked: "مسحوب",
    diveCenter: "مركز غوص",
    shop: "متجر",
    user: "مستخدم",
    untitled: "بلا اسم",
    noAddress: "لا يوجد عنوان",
    noEmail: "لا يوجد بريد تواصل في الطلب. راسل الشريك باستخدام البيانات الأخرى.",
    phone: "الهاتف:",
    emailLabel: "البريد:",
    proofLoading: "جارٍ تحميل المستند…",
    proof: "إثبات الملكية",
    noProof: "لم يُرفق مستند إثبات",
    noProofInRequest: "لا يوجد مستند إثبات في الطلب",
    openProofFailed: "تعذر فتح المستند",
    requestLine: (when, attempt) => `طلب · ${when} · المحاولة ${attempt}`,
    comment: "تعليق:",
    accept: "قبول",
    reject: "رفض",
    contact: "التواصل مع مقدّم الطلب",
    openMail: "فتح البريد…",
    decided: "سُجّل القرار",
    modalAccept: "قبول الطلب",
    modalReject: "رفض الطلب",
    modalContact: "التواصل مع مقدّم الطلب",
    hintContact: "تصبح الحالة «يلزم مزيد من المعلومات». اذكر ما يجب توضيحه. استخدم «فتح البريد…» في البطاقة عند الحاجة.",
    hintAccept: "يُفعَّل المركز أو المتجر. يُنشأ دخول للشريك إذا كان البريد موجودًا في الطلب.",
    hintReject: "يُرفض الطلب ويبقى الكيان غير نشط.",
    auditLabel: "تعليق سجل التدقيق",
    auditPlaceholder: "سبب مختصر (إلزامي، 3 أحرف على الأقل)",
    noteLabel: "ملاحظة على الطلب (اختياري)",
    notePlaceholder: "تظهر في سجل الطلب",
    cancel: "إلغاء",
    saving: "جارٍ الحفظ…",
    confirm: "تأكيد",
    reasonTooShort: "أدخل تعليق تدقيق من 3 أحرف على الأقل.",
    saveError: "تعذر الحفظ",
    mailSubject: "DiveHub — طلب تحقق",
    mailBody: (id) => `مرحبًا،\n\nبخصوص طلبك (المعرّف ${id}…):\n\n`,
  }),
};

export function verificationCopy(lang: PublicLang): VerificationCopy {
  return COPY[lang];
}

export function verificationStatusLabel(copy: VerificationCopy, status: string): string {
  switch (status) {
    case "pending":
      return copy.pending;
    case "verified":
      return copy.verified;
    case "rejected":
      return copy.rejected;
    case "more_info":
      return copy.moreInfo;
    case "revoked":
      return copy.revoked;
    default:
      return status;
  }
}

export function verificationTargetLabel(copy: VerificationCopy, target: string): string {
  if (target === "dive_center") return copy.diveCenter;
  if (target === "shop") return copy.shop;
  if (target === "user") return copy.user;
  return target;
}
