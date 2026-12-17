export type LegalLang = "en" | "es" | "de" | "fr" | "zh" | "ar";

export type LegalBlock =
  | { k: "p"; v: string; muted?: boolean }
  | { k: "h"; v: string }
  | { k: "ul"; v: string[] };

export type LegalDoc = { title: string; blocks: LegalBlock[] };

const NOTE =
  "This is a translation of the Russian original dated 11 April 2026. If the texts differ, the Russian version prevails.";

function privacy(lang: LegalLang): LegalDoc {
  const t = PRIVACY_TEXT[lang];
  return {
    title: t.title,
    blocks: [
      { k: "p", v: t.updated, muted: true },
      { k: "p", v: t.note },
      { k: "p", v: t.intro },
      { k: "p", v: t.operator },
      { k: "p", v: t.contacts },
      { k: "p", v: t.use },
      { k: "p", v: t.age },
      { k: "h", v: t.terms },
      { k: "p", v: t.pd },
      { k: "p", v: t.user },
      { k: "p", v: t.agreement },
      { k: "h", v: t.s1 },
      { k: "p", v: t.law },
      { k: "p", v: t.account },
      { k: "p", v: t.profile },
      { k: "p", v: t.tech },
      { k: "p", v: t.geo },
      { k: "p", v: t.partner },
      { k: "p", v: t.extra },
      { k: "h", v: t.s2 },
      { k: "p", v: t.purposesLead },
      { k: "ul", v: t.purposes },
      { k: "h", v: t.s3 },
      { k: "p", v: t.share },
      { k: "p", v: t.abroad },
      { k: "h", v: t.s4 },
      { k: "p", v: t.cookies },
      { k: "h", v: t.s5 },
      { k: "p", v: t.rights },
      { k: "p", v: t.withdraw },
      { k: "h", v: t.s6 },
      { k: "p", v: t.keep },
      { k: "h", v: t.s7 },
      { k: "p", v: t.security },
      { k: "h", v: t.s8 },
      { k: "p", v: t.changes },
      { k: "h", v: t.s9 },
      { k: "p", v: t.claims },
    ],
  };
}

function agreement(lang: LegalLang): LegalDoc {
  const t = AGREEMENT_TEXT[lang];
  return {
    title: t.title,
    blocks: [
      { k: "p", v: t.updated, muted: true },
      { k: "p", v: t.note },
      { k: "p", v: t.intro },
      { k: "p", v: t.details },
      { k: "p", v: t.bank },
      { k: "p", v: t.accept },
      { k: "p", v: t.privacy },
      { k: "h", v: t.s1 },
      { k: "ul", v: t.terms },
      { k: "h", v: t.s2 },
      { k: "p", v: t.subject },
      { k: "h", v: t.s3 },
      { k: "p", v: t.ip },
      { k: "p", v: t.content },
      { k: "h", v: t.s4 },
      { k: "p", v: t.dutiesLead },
      { k: "ul", v: t.duties },
      { k: "p", v: t.liabilityUser },
      { k: "h", v: t.s5 },
      { k: "p", v: t.moderation },
      { k: "h", v: t.s6 },
      { k: "p", v: t.extra },
      { k: "h", v: t.s7 },
      { k: "p", v: t.limit },
      { k: "h", v: t.s8 },
      { k: "p", v: t.pd },
      { k: "h", v: t.s9 },
      { k: "p", v: t.disputes },
      { k: "h", v: t.s10 },
      { k: "p", v: t.changes },
      { k: "h", v: t.s11 },
      { k: "p", v: t.mail },
    ],
  };
}

const OPERATOR =
  "Popov-Tolmachev Denis Borisovich (individual entrepreneur; INN 772379972274, OGRNIP 310774632100411; EGRIP record No. 310774632100411 of 17 November 2010; registration certificate series 77 No. 013021083 of 17 November 2010)";

const ADDRESS =
  "109382, Moscow, Sovkhoznaya st., 19, apt. 29; phone +7 (965) 322-83-33; e-mail p-t.msib@yandex.ru";

const BANK =
  "Account 40802810426000000328 at VTB Bank (PJSC), Central branch; correspondent account 30101810145250000411; BIC 044525411.";

type PrivacyText = {
  title: string;
  updated: string;
  note: string;
  intro: string;
  operator: string;
  contacts: string;
  use: string;
  age: string;
  terms: string;
  pd: string;
  user: string;
  agreement: string;
  s1: string;
  law: string;
  account: string;
  profile: string;
  tech: string;
  geo: string;
  partner: string;
  extra: string;
  s2: string;
  purposesLead: string;
  purposes: string[];
  s3: string;
  share: string;
  abroad: string;
  s4: string;
  cookies: string;
  s5: string;
  rights: string;
  withdraw: string;
  s6: string;
  keep: string;
  s7: string;
  security: string;
  s8: string;
  changes: string;
  s9: string;
  claims: string;
};

type AgreementText = {
  title: string;
  updated: string;
  note: string;
  intro: string;
  details: string;
  bank: string;
  accept: string;
  privacy: string;
  s1: string;
  terms: string[];
  s2: string;
  subject: string;
  s3: string;
  ip: string;
  content: string;
  s4: string;
  dutiesLead: string;
  duties: string[];
  liabilityUser: string;
  s5: string;
  moderation: string;
  s6: string;
  extra: string;
  s7: string;
  limit: string;
  s8: string;
  pd: string;
  s9: string;
  disputes: string;
  s10: string;
  changes: string;
  s11: string;
  mail: string;
};

const PRIVACY_TEXT: Record<LegalLang, PrivacyText> = {
  en: {
    title: "DiveHub Privacy Policy",
    updated: "Last updated: 11 April 2026",
    note: NOTE,
    intro:
      "This Privacy Policy explains how personal data of DiveHub users is processed. DiveHub means the mobile app, website, API, and related catalog, dive-center, booking, social, and information features (the “Service”).",
    operator: `Personal data operator: ${OPERATOR} (the “Operator”, “we”).`,
    contacts: `Operator contacts. Legal and actual address: ${ADDRESS}; INN 772379972274; OGRNIP 310774632100411.`,
    use: "By using the Service you confirm that you have read this Policy and the DiveHub Terms of Service. If you do not agree, stop using the Service.",
    age: "You confirm that you are old enough to consent to personal-data processing in your jurisdiction (at least 16), or that you have a lawful guardian’s permission.",
    terms: "Terms",
    pd: "Personal data means any information relating to an identified or identifiable natural person.",
    user: "User means a natural person who registered in the Service or uses its features, including without an account where that is technically possible.",
    agreement:
      "Agreement means the DiveHub Terms of Service published on the Operator’s website at the address shown in the Service.",
    s1: "1. What data we process",
    law: "We follow the personal-data law of the Russian Federation and the principles of minimization and purpose limitation.",
    account:
      "Account data: email address, first and last name or display name, password stored as a hash, and phone number if you provide one.",
    profile:
      "Profile and activity data: profile photo, profile text, feed posts, chat messages, reviews, dive logs, and booking or dive-center interactions, to the extent you place them in the Service.",
    tech: "Technical and de-identified data: IP address, device and OS data, browser type on the web, interface language, push identifiers, cookies and similar technologies, event and error logs, and aggregated usage analytics.",
    geo: "Location data: when you use maps, place search, and related features, coordinates or a region that you enter or that the operating system provides with your permission.",
    partner:
      "Partner application data (dive center or shop): organization name, contacts, address, map coordinates, description, and documents submitted for verification.",
    extra:
      "We may ask for additional information or copies of documents when needed for security, legal compliance, or a dispute.",
    s2: "2. Legal grounds and purposes",
    purposesLead: "We process data in order to:",
    purposes: [
      "register and authenticate you and provide the Service;",
      "contact you about use of the Service and support;",
      "improve, personalize, and develop the Service;",
      "send service messages and, with separate consent or another lawful basis, informational and marketing messages;",
      "keep the Service secure and prevent fraud and abuse;",
      "comply with the law and requests from competent authorities.",
    ],
    s3: "3. Sharing",
    share:
      "We do not sell personal data. We may share it with parties needed to run the Service (hosting, cloud services, notification delivery, analytics, and payment providers when you pay), with your consent, or when the law requires it.",
    abroad:
      "Some infrastructure may be outside the Russian Federation. In that case we take the measures required by applicable law, including contracts with recipients and confidentiality safeguards.",
    s4: "4. Cookies and similar technologies (web)",
    cookies:
      "The website may use cookies for the admin sign-in, saved settings, and analytics. You can limit cookies in your browser; some features may then be unavailable.",
    s5: "5. Your rights",
    rights:
      "Under Russian Federal Law No. 152-FZ “On Personal Data” and other applicable rules, you may ask us to correct, block, or delete data, withdraw consent where processing is based on consent, and challenge the Operator’s actions. Use the email above.",
    withdraw:
      "Withdrawing consent does not affect processing that was lawful before the withdrawal. Deleting an account may be limited where the law requires certain records to be kept.",
    s6: "6. How long we keep data",
    keep:
      "We keep data while you use the Service and for a reasonable period after the account is deleted, unless a longer period is needed to resolve disputes, comply with the law, or protect the Operator’s and users’ rights.",
    s7: "7. Security",
    security:
      "We use organizational and technical measures to protect personal data. No method of transmission over the Internet is completely secure. Use a strong password and do not share your credentials.",
    s8: "8. Changes",
    changes:
      "We may update this Policy. The current version is published on the Service website. Where practical, material changes are announced in the Service or by email.",
    s9: "9. Questions and complaints",
    claims:
      "For questions about personal data, write to p-t.msib@yandex.ru. We reply within the reasonable time required by law.",
  },
  es: {
    title: "Política de privacidad de DiveHub",
    updated: "Última actualización: 11 de abril de 2026",
    note: "Traducción del original en ruso del 11 de abril de 2026. Si los textos difieren, prevalece la versión rusa.",
    intro:
      "Esta Política explica el tratamiento de datos personales de los usuarios de DiveHub: la aplicación móvil, el sitio web, la API y las funciones de catálogo, centros de buceo, reservas, redes e información (el «Servicio»).",
    operator: `Responsable del tratamiento: ${OPERATOR} (el «Responsable», «nosotros»).`,
    contacts: `Contacto del Responsable. Domicilio legal y real: ${ADDRESS}; INN 772379972274; OGRNIP 310774632100411.`,
    use: "Al usar el Servicio confirmas que has leído esta Política y las Condiciones de DiveHub. Si no estás de acuerdo, deja de usarlo.",
    age: "Confirmas que tienes la edad para consentir el tratamiento en tu jurisdicción (al menos 16 años) o el permiso de tu representante legal.",
    terms: "Términos",
    pd: "Datos personales: cualquier información relativa a una persona física identificada o identificable.",
    user: "Usuario: persona física registrada en el Servicio o que usa sus funciones, incluso sin cuenta cuando sea técnicamente posible.",
    agreement:
      "Acuerdo: las Condiciones de uso de DiveHub publicadas en el sitio del Responsable en la dirección indicada en el Servicio.",
    s1: "1. Qué datos tratamos",
    law: "Aplicamos la legislación rusa de datos personales y los principios de minimización y limitación de la finalidad.",
    account:
      "Datos de la cuenta: correo, nombre y apellido o nombre visible, contraseña en forma de hash y teléfono si lo indicas.",
    profile:
      "Perfil y actividad: foto, texto del perfil, publicaciones, mensajes, reseñas, diarios de buceo e interacciones de reserva o con centros, en la medida en que tú los publicas.",
    tech: "Datos técnicos y disociados: IP, dispositivo y sistema, tipo de navegador en la web, idioma, identificadores push, cookies y tecnologías similares, registros de eventos y errores, y analítica agregada.",
    geo: "Ubicación: al usar mapas y búsqueda por lugar, coordenadas o región que indicas o que el sistema proporciona con tu permiso.",
    partner:
      "Solicitudes de socios (centro o tienda): nombre, contactos, dirección, coordenadas, descripción y documentos enviados para la verificación.",
    extra:
      "Podemos pedir datos o copias adicionales si hacen falta para la seguridad, el cumplimiento legal o un litigio.",
    s2: "2. Bases y fines",
    purposesLead: "Tratamos los datos para:",
    purposes: [
      "registrarte, autenticarte y prestar el Servicio;",
      "contactarte sobre el uso y el soporte;",
      "mejorar, personalizar y desarrollar el Servicio;",
      "enviar mensajes de servicio y, con consentimiento separado u otra base lícita, mensajes informativos y comerciales;",
      "proteger el Servicio y prevenir fraude y abuso;",
      "cumplir la ley y los requerimientos de autoridades competentes.",
    ],
    s3: "3. Cesiones",
    share:
      "No vendemos datos personales. Podemos comunicarlos a quienes hacen falta para el Servicio (alojamiento, nube, notificaciones, analítica y pagos), con tu consentimiento o cuando la ley lo exija.",
    abroad:
      "Parte de la infraestructura puede estar fuera de la Federación de Rusia. En ese caso aplicamos las medidas exigidas por la ley, incluidos contratos con los destinatarios y garantías de confidencialidad.",
    s4: "4. Cookies y similares (web)",
    cookies:
      "El sitio puede usar cookies para el acceso de administración, ajustes y analítica. Puedes limitarlas en el navegador; algunas funciones pueden dejar de estar disponibles.",
    s5: "5. Tus derechos",
    rights:
      "Según la Ley federal rusa n.º 152-FZ y otras normas aplicables, puedes pedir la rectificación, el bloqueo o la supresión, retirar el consentimiento cuando el tratamiento se base en él e impugnar las actuaciones del Responsable. Usa el correo indicado.",
    withdraw:
      "Retirar el consentimiento no afecta al tratamiento lícito anterior. La eliminación de la cuenta puede estar limitada si la ley exige conservar ciertos datos.",
    s6: "6. Conservación",
    keep:
      "Conservamos los datos mientras uses el Servicio y un plazo razonable después de eliminar la cuenta, salvo que haga falta más tiempo para litigios, la ley o la defensa de derechos.",
    s7: "7. Seguridad",
    security:
      "Aplicamos medidas organizativas y técnicas. Ninguna transmisión por Internet es absolutamente segura. Usa una contraseña robusta y no compartas tus credenciales.",
    s8: "8. Cambios",
    changes:
      "Podemos actualizar la Política. La versión vigente se publica en el sitio. Los cambios importantes se comunican, cuando sea posible, en el Servicio o por correo.",
    s9: "9. Reclamaciones y consultas",
    claims:
      "Para cuestiones de datos personales escribe a p-t.msib@yandex.ru. Respondemos en el plazo razonable que exige la ley.",
  },
  de: {
    title: "Datenschutzerklärung von DiveHub",
    updated: "Stand: 11. April 2026",
    note: "Übersetzung des russischen Originals vom 11. April 2026. Bei Abweichungen gilt der russische Text.",
    intro:
      "Diese Erklärung beschreibt die Verarbeitung personenbezogener Daten der Nutzer von DiveHub: mobile App, Website, API sowie Katalog, Tauchbasen, Buchungen, soziale und Informationsfunktionen (der „Dienst“).",
    operator: `Verantwortlicher: ${OPERATOR} (der „Verantwortliche“, „wir“).`,
    contacts: `Kontakt des Verantwortlichen. Sitz und tatsächliche Anschrift: ${ADDRESS}; INN 772379972274; OGRNIP 310774632100411.`,
    use: "Mit der Nutzung bestätigen Sie, dass Sie diese Erklärung und die Nutzungsbedingungen gelesen haben. Wenn Sie nicht einverstanden sind, nutzen Sie den Dienst nicht weiter.",
    age: "Sie bestätigen, dass Sie in Ihrer Rechtsordnung alt genug sind, selbst einzuwilligen (mindestens 16 Jahre), oder die Erlaubnis eines gesetzlichen Vertreters haben.",
    terms: "Begriffe",
    pd: "Personenbezogene Daten sind alle Informationen, die sich auf eine bestimmte oder bestimmbare natürliche Person beziehen.",
    user: "Nutzer ist eine natürliche Person, die sich registriert hat oder Funktionen nutzt, auch ohne Konto, soweit das technisch möglich ist.",
    agreement:
      "Vereinbarung sind die DiveHub-Nutzungsbedingungen auf der Website des Verantwortlichen unter der im Dienst angegebenen Adresse.",
    s1: "1. Welche Daten wir verarbeiten",
    law: "Wir beachten das russische Datenschutzrecht sowie die Grundsätze der Datenminimierung und Zweckbindung.",
    account:
      "Kontodaten: E-Mail, Vor- und Nachname oder Anzeigename, Passwort als Hash und Telefonnummer, wenn Sie sie angeben.",
    profile:
      "Profil und Aktivität: Profilfoto, Profiltext, Beiträge, Chatnachrichten, Bewertungen, Logbucheinträge sowie Buchungen und Kontakte zu Tauchbasen, soweit Sie sie selbst einstellen.",
    tech: "Technische und entpersonalisierte Daten: IP-Adresse, Gerät und Betriebssystem, Browsertyp im Web, Sprache, Push-Kennungen, Cookies und ähnliche Techniken, Ereignis- und Fehlerprotokolle sowie aggregierte Nutzungsanalyse.",
    geo: "Standortdaten: bei Karten und Ortssuche Koordinaten oder eine Region, die Sie eingeben oder die das Betriebssystem mit Ihrer Erlaubnis liefert.",
    partner:
      "Partneranträge (Tauchbasis oder Shop): Name, Kontakte, Adresse, Kartenkoordinaten, Beschreibung und zur Prüfung übermittelte Dokumente.",
    extra:
      "Wir können weitere Angaben oder Dokumentkopien verlangen, wenn das für Sicherheit, Recht oder eine Streitigkeit nötig ist.",
    s2: "2. Rechtsgrundlagen und Zwecke",
    purposesLead: "Wir verarbeiten Daten, um:",
    purposes: [
      "Sie zu registrieren, zu authentifizieren und den Dienst bereitzustellen;",
      "Sie zur Nutzung und zum Support zu kontaktieren;",
      "den Dienst zu verbessern, zu personalisieren und weiterzuentwickeln;",
      "Servicemitteilungen und, mit gesonderter Einwilligung oder anderer Rechtsgrundlage, Informations- und Werbemitteilungen zu senden;",
      "die Sicherheit zu gewährleisten und Betrug und Missbrauch zu verhindern;",
      "Gesetz und Anfragen zuständiger Behörden zu erfüllen.",
    ],
    s3: "3. Weitergabe",
    share:
      "Wir verkaufen keine personenbezogenen Daten. Eine Weitergabe ist zulässig, wenn sie für den Dienst nötig ist (Hosting, Cloud, Benachrichtigungen, Analyse, Zahlungsdienstleister), mit Ihrer Einwilligung oder auf gesetzliche Anordnung.",
    abroad:
      "Teile der Infrastruktur können außerhalb der Russischen Föderation liegen. Dann treffen wir die gesetzlich vorgesehenen Maßnahmen, einschließlich Verträgen mit Empfängern und Vertraulichkeit.",
    s4: "4. Cookies und Ähnliches (Web)",
    cookies:
      "Die Website kann Cookies für die Admin-Anmeldung, Einstellungen und Analyse verwenden. Sie können Cookies im Browser einschränken; einzelne Funktionen können dann entfallen.",
    s5: "5. Ihre Rechte",
    rights:
      "Nach dem russischen Bundesgesetz Nr. 152-FZ und sonstigen anwendbaren Regeln können Sie Berichtigung, Sperrung oder Löschung verlangen, eine einwilligungsbasierte Verarbeitung widerrufen und Handlungen des Verantwortlichen beanstanden. Nutzen Sie die oben genannte E-Mail.",
    withdraw:
      "Ein Widerruf berührt nicht die Rechtmäßigkeit der Verarbeitung vor dem Widerruf. Die Kontolöschung kann beschränkt sein, wenn das Gesetz eine Aufbewahrung verlangt.",
    s6: "6. Speicherdauer",
    keep:
      "Daten werden für die Nutzungsdauer und eine angemessene Zeit nach der Kontolöschung gespeichert, sofern nicht Streitigkeiten, Gesetz oder Rechtsverteidigung eine längere Frist verlangen.",
    s7: "7. Schutzmaßnahmen",
    security:
      "Wir setzen organisatorische und technische Schutzmaßnahmen ein. Keine Übertragung im Internet ist absolut sicher. Verwenden Sie ein starkes Passwort und geben Sie Zugangsdaten nicht weiter.",
    s8: "8. Änderungen",
    changes:
      "Wir können die Erklärung aktualisieren. Die aktuelle Fassung steht auf der Website. Wesentliche Änderungen werden nach Möglichkeit im Dienst oder per E-Mail mitgeteilt.",
    s9: "9. Beschwerden und Fragen",
    claims:
      "Fragen zum Datenschutz richten Sie an p-t.msib@yandex.ru. Wir antworten in der gesetzlich vorgesehenen angemessenen Frist.",
  },
  fr: {
    title: "Politique de confidentialité DiveHub",
    updated: "Dernière mise à jour : 11 avril 2026",
    note: "Traduction de l’original russe du 11 avril 2026. En cas de divergence, le texte russe prévaut.",
    intro:
      "La présente politique décrit le traitement des données personnelles des utilisateurs de DiveHub : application mobile, site, API et fonctions de catalogue, centres de plongée, réservations, réseau et information (le « Service »).",
    operator: `Responsable du traitement : ${OPERATOR} (le « Responsable », « nous »).`,
    contacts: `Coordonnées du Responsable. Adresse juridique et réelle : ${ADDRESS} ; INN 772379972274 ; OGRNIP 310774632100411.`,
    use: "En utilisant le Service, vous confirmez avoir lu cette politique et les conditions DiveHub. À défaut d’accord, cessez de l’utiliser.",
    age: "Vous confirmez avoir l’âge pour consentir au traitement dans votre juridiction (au moins 16 ans) ou l’autorisation de votre représentant légal.",
    terms: "Définitions",
    pd: "Donnée personnelle : toute information se rapportant à une personne physique identifiée ou identifiable.",
    user: "Utilisateur : personne physique inscrite au Service ou qui en utilise les fonctions, y compris sans compte lorsque c’est techniquement possible.",
    agreement:
      "Contrat : les conditions d’utilisation DiveHub publiées sur le site du Responsable à l’adresse indiquée dans le Service.",
    s1: "1. Données que nous traitons",
    law: "Nous appliquons le droit russe des données personnelles ainsi que les principes de minimisation et de limitation des finalités.",
    account:
      "Compte : adresse e-mail, nom et prénom ou nom affiché, mot de passe sous forme de hash, et téléphone si vous le fournissez.",
    profile:
      "Profil et activité : photo, texte de profil, publications, messages, avis, carnets de plongée et interactions de réservation ou avec des centres, dans la mesure où vous les publiez.",
    tech: "Données techniques et dissociées : adresse IP, appareil et système, type de navigateur, langue, identifiants push, cookies et techniques similaires, journaux d’événements et d’erreurs, analytique agrégée.",
    geo: "Localisation : pour les cartes et la recherche par lieu, coordonnées ou région que vous indiquez ou que le système fournit avec votre permission.",
    partner:
      "Demandes de partenaires (centre ou magasin) : nom, contacts, adresse, coordonnées, description et documents transmis pour vérification.",
    extra:
      "Nous pouvons demander des informations ou copies supplémentaires si la sécurité, la loi ou un litige l’exige.",
    s2: "2. Bases et finalités",
    purposesLead: "Le traitement a pour but de :",
    purposes: [
      "vous inscrire, vous authentifier et fournir le Service ;",
      "vous contacter au sujet de l’utilisation et de l’assistance ;",
      "améliorer, personnaliser et développer le Service ;",
      "envoyer des messages de service et, avec un consentement distinct ou une autre base légale, des messages d’information et commerciaux ;",
      "assurer la sécurité et prévenir la fraude et les abus ;",
      "respecter la loi et les demandes des autorités compétentes.",
    ],
    s3: "3. Communication des données",
    share:
      "Nous ne vendons pas les données personnelles. Une communication est possible si elle est nécessaire au Service (hébergement, cloud, notifications, analytique, paiement), avec votre consentement ou lorsque la loi l’exige.",
    abroad:
      "Une partie de l’infrastructure peut se trouver hors de la Fédération de Russie. Nous prenons alors les mesures prévues par la loi, y compris des contrats avec les destinataires et des garanties de confidentialité.",
    s4: "4. Cookies et équivalents (web)",
    cookies:
      "Le site peut utiliser des cookies pour la connexion d’administration, les réglages et l’analytique. Vous pouvez les limiter dans le navigateur ; certaines fonctions peuvent alors être indisponibles.",
    s5: "5. Vos droits",
    rights:
      "En vertu de la loi fédérale russe n° 152-FZ et des autres règles applicables, vous pouvez demander la rectification, le blocage ou l’effacement, retirer un consentement et contester les actes du Responsable. Utilisez l’e-mail indiqué.",
    withdraw:
      "Le retrait ne remet pas en cause la licéité du traitement antérieur. La suppression du compte peut être limitée si la loi impose de conserver certaines données.",
    s6: "6. Durée de conservation",
    keep:
      "Les données sont conservées pendant l’utilisation et un délai raisonnable après la suppression du compte, sauf besoin plus long pour un litige, la loi ou la défense de droits.",
    s7: "7. Sécurité",
    security:
      "Nous appliquons des mesures organisationnelles et techniques. Aucune transmission sur Internet n’est absolument sûre. Utilisez un mot de passe robuste et ne communiquez pas vos identifiants.",
    s8: "8. Modifications",
    changes:
      "Nous pouvons mettre à jour la politique. La version en vigueur est publiée sur le site. Les changements importants sont, dans la mesure du possible, signalés dans le Service ou par e-mail.",
    s9: "9. Réclamations et questions",
    claims:
      "Pour les questions de données personnelles, écrivez à p-t.msib@yandex.ru. Nous répondons dans le délai raisonnable prévu par la loi.",
  },
  zh: {
    title: "DiveHub 隐私政策",
    updated: "最近更新：2026年4月11日",
    note: "本页是 2026年4月11日俄文原文的译文。如有不一致，以俄文文本为准。",
    intro:
      "本政策说明 DiveHub 如何处理用户个人数据。DiveHub 包括移动应用、网站、API，以及潜水点目录、潜水中心、预订、社交和信息服务（下称“服务”）。",
    operator: `个人数据运营者：${OPERATOR}（下称“运营者”或“我们”）。`,
    contacts: `运营者联系方式。注册地址与实际地址：${ADDRESS}；INN 772379972274；OGRNIP 310774632100411。`,
    use: "使用服务即表示你已阅读本政策和 DiveHub 用户协议。若不同意，请停止使用。",
    age: "你确认已达到所在司法辖区可以自行同意处理个人数据的年龄（至少 16 岁），或已获得法定代理人的合法许可。",
    terms: "术语",
    pd: "个人数据指与已识别或可识别的自然人有关的任何信息。",
    user: "用户指在服务中注册或使用其功能的自然人，在技术上可行时也包括未注册的使用。",
    agreement: "协议指发布在运营者网站上、并在服务界面中标明地址的 DiveHub 用户协议。",
    s1: "1. 我们处理哪些数据",
    law: "我们遵守俄罗斯联邦个人数据法律，并遵循最小化与目的限制原则。",
    account: "账户数据：电子邮箱、姓名或显示名、以哈希形式保存的密码，以及你填写的电话号码。",
    profile: "资料与活动：头像、资料文字、动态、聊天消息、评价、潜水日志，以及你自行发布的预订和与潜水中心的互动。",
    tech: "技术数据与去标识数据：IP 地址、设备和操作系统、网页浏览器类型、界面语言、推送标识、Cookie 及类似技术、事件与错误日志、汇总使用分析。",
    geo: "位置数据：在使用地图、按地点搜索及相关功能时，你输入的坐标或地区，或经你许可由操作系统提供的位置。",
    partner: "合作方申请（潜水中心或商店）：机构名称、联系方式、地址、地图坐标、简介，以及为核验提交的文件。",
    extra: "为安全、守法或处理争议，我们可能要求补充信息或文件副本。",
    s2: "2. 法律依据与目的",
    purposesLead: "处理目的包括：",
    purposes: [
      "注册、验证身份并提供服务；",
      "就使用与支持与你联系；",
      "改进、个性化和开发服务；",
      "发送服务消息，并在另行同意或其他合法依据下发送信息和营销消息；",
      "保障安全，防止欺诈和滥用；",
      "遵守法律和主管机关的要求。",
    ],
    s3: "3. 提供与披露",
    share: "我们不出售个人数据。仅为运行服务所需（托管、云服务、通知、分析，以及你付款时的支付服务商）、经你同意或法律要求时，才会向第三方提供。",
    abroad: "部分基础设施可能位于俄罗斯联邦境外。在此情况下，我们采取适用法律要求的措施，包括与接收方签订合同并保障保密。",
    s4: "4. Cookie 及类似技术（网站）",
    cookies: "网站可能使用 Cookie 用于管理后台登录、保存设置和分析。你可以在浏览器中限制 Cookie，部分功能可能因此不可用。",
    s5: "5. 你的权利",
    rights: "根据俄罗斯联邦第 152-FZ 号《个人数据法》及其他适用规范，你可以要求更正、限制或删除数据，在基于同意的处理中撤回同意，并对运营者的行为提出异议。请使用上方邮箱。",
    withdraw: "撤回同意不影响撤回前已经合法进行的处理。若法律要求保留某些记录，删除账户可能受到限制。",
    s6: "6. 保存期限",
    keep: "数据在你使用服务期间以及删除账户后的合理期限内保存，除非为解决争议、遵守法律或保护运营者与用户权利需要更长时间。",
    s7: "7. 保护措施",
    security: "我们采取组织和技术措施保护个人数据。互联网传输没有绝对安全的方式。请使用复杂密码，不要把账户凭据交给他人。",
    s8: "8. 政策变更",
    changes: "我们可能更新本政策。现行版本发布在服务网站上。重大变更会尽可能通过服务界面或电子邮件告知。",
    s9: "9. 投诉与咨询",
    claims: "有关个人数据处理的问题，请写信至 p-t.msib@yandex.ru。我们将在法律规定的合理期限内回复。",
  },
  ar: {
    title: "سياسة خصوصية DiveHub",
    updated: "آخر تحديث: 11 أبريل 2026",
    note: "هذه ترجمة للنص الروسي الأصلي بتاريخ 11 أبريل 2026. عند الاختلاف يسري النص الروسي.",
    intro:
      "توضح هذه السياسة كيفية معالجة البيانات الشخصية لمستخدمي DiveHub: التطبيق والموقع وواجهة البرمجة ووظائف الدليل ومراكز الغوص والحجوزات والتواصل والمعلومات («الخدمة»).",
    operator: `مشغّل البيانات الشخصية: ${OPERATOR} («المشغّل»، «نحن»).`,
    contacts: `بيانات الاتصال. العنوان القانوني والفعلي: ${ADDRESS}؛ INN 772379972274؛ OGRNIP 310774632100411.`,
    use: "باستخدام الخدمة تؤكد أنك قرأت هذه السياسة وشروط استخدام DiveHub. إذا كنت لا توافق، توقف عن الاستخدام.",
    age: "تؤكد أنك بلغت السن الذي يسمح بالموافقة على المعالجة في ولايتك القضائية (16 عامًا على الأقل) أو أنك حصلت على إذن الممثل القانوني.",
    terms: "المصطلحات",
    pd: "البيانات الشخصية: أي معلومات تتعلق بشخص طبيعي محدد أو يمكن تحديده.",
    user: "المستخدم: شخص طبيعي سجّل في الخدمة أو يستخدم وظائفها، بما في ذلك دون حساب عندما يكون ذلك ممكنًا تقنيًا.",
    agreement: "الاتفاق: شروط استخدام DiveHub المنشورة على موقع المشغّل على العنوان المبيّن في الخدمة.",
    s1: "1. ما البيانات التي نعالجها",
    law: "نلتزم بقانون البيانات الشخصية في الاتحاد الروسي وبمبدأي التقليل وتحديد الغرض.",
    account: "بيانات الحساب: البريد الإلكتروني، الاسم أو الاسم المعروض، كلمة المرور بصيغة تجزئة، ورقم الهاتف إذا أدخلته.",
    profile: "الملف والنشاط: صورة الملف، نص الملف، المنشورات، الرسائل، التقييمات، سجلات الغوص، وتفاعلات الحجز ومراكز الغوص بالقدر الذي تنشره أنت.",
    tech: "بيانات تقنية وغير مرتبطة بالهوية مباشرة: عنوان IP، الجهاز ونظام التشغيل، نوع المتصفح، لغة الواجهة، معرفات الإشعارات، ملفات تعريف الارتباط والتقنيات المشابهة، سجلات الأحداث والأخطاء، وتحليلات استخدام مجمّعة.",
    geo: "بيانات الموقع: عند استخدام الخرائط والبحث حسب المكان، إحداثيات أو منطقة تدخلها أو يوفرها نظام التشغيل بإذنك.",
    partner: "طلبات الشركاء (مركز غوص أو متجر): الاسم، وسائل الاتصال، العنوان، الإحداثيات، الوصف، والمستندات المقدَّمة للتحقق.",
    extra: "قد نطلب معلومات أو نسخ مستندات إضافية إذا لزم ذلك للأمان أو الامتثال للقانون أو النظر في نزاع.",
    s2: "2. الأسس والأغراض",
    purposesLead: "تتم المعالجة من أجل:",
    purposes: [
      "تسجيلك والتحقق من هويتك وتقديم الخدمة؛",
      "التواصل معك بشأن الاستخدام والدعم؛",
      "تحسين الخدمة وتخصيصها وتطويرها؛",
      "إرسال رسائل الخدمة، ومع موافقة منفصلة أو أساس قانوني آخر، رسائل إعلامية وتسويقية؛",
      "تأمين الخدمة ومنع الاحتيال وإساءة الاستخدام؛",
      "الامتثال للقانون وطلبات الجهات المختصة.",
    ],
    s3: "3. النقل والإفصاح",
    share: "لا نبيع البيانات الشخصية. يجوز النقل إلى جهات لازمة لتشغيل الخدمة (الاستضافة والسحابة والإشعارات والتحليلات ومزودي الدفع عند الدفع)، أو بموافقتك، أو عندما يوجب القانون ذلك.",
    abroad: "قد توجد أجزاء من البنية خارج الاتحاد الروسي. نتخذ حينها التدابير التي يفرضها القانون، بما في ذلك العقود مع المستلمين وضمانات السرية.",
    s4: "4. ملفات تعريف الارتباط وما يشبهها (الويب)",
    cookies: "قد يستخدم الموقع ملفات تعريف الارتباط لتسجيل دخول الإدارة وحفظ الإعدادات والتحليلات. يمكنك تقييدها في المتصفح، وقد تتعطل بعض الوظائف.",
    s5: "5. حقوقك",
    rights: "بموجب القانون الاتحادي الروسي رقم 152-FZ والقواعد الأخرى الواجبة، يحق لك طلب التصحيح أو الحظر أو الحذف، وسحب الموافقة عندما تستند المعالجة إليها، والاعتراض على أفعال المشغّل. استخدم البريد أعلاه.",
    withdraw: "سحب الموافقة لا يؤثر في قانونية المعالجة السابقة. قد يُقيَّد حذف الحساب إذا أوجب القانون الاحتفاظ ببعض السجلات.",
    s6: "6. مدة الحفظ",
    keep: "تُحفظ البيانات طوال استخدامك وللمدة المعقولة بعد حذف الحساب، ما لم يلزم وقت أطول لتسوية نزاع أو للقانون أو لحماية الحقوق.",
    s7: "7. الحماية",
    security: "نطبق تدابير تنظيمية وتقنية. لا توجد وسيلة نقل عبر الإنترنت آمنة بشكل مطلق. استخدم كلمة مرور قوية ولا تشارك بيانات الدخول.",
    s8: "8. تغيير السياسة",
    changes: "قد نحدّث السياسة. تُنشر النسخة الحالية على موقع الخدمة. تُبلَّغ التغييرات الجوهرية عبر الواجهة أو البريد عندما يكون ذلك ممكنًا.",
    s9: "9. الشكاوى والأسئلة",
    claims: "لأسئلة معالجة البيانات راسل p-t.msib@yandex.ru. نرد خلال المدة المعقولة التي يفرضها القانون.",
  },
};

const AGREEMENT_TEXT: Record<LegalLang, AgreementText> = {
  en: {
    title: "DiveHub Terms of Service",
    updated: "Last updated: 11 April 2026",
    note: NOTE,
    intro: `These Terms govern the relationship between you (the “User”) and ${OPERATOR} (the “Operator”, “we”) for use of DiveHub: the mobile app, website, API, and related features (the “Service”).`,
    details: `Operator details. Address: ${ADDRESS}; INN 772379972274; OGRNIP 310774632100411.`,
    bank: `Bank details for non-cash payment of the Operator’s services, when the Service interface provides for payment: ${BANK}`,
    accept:
      "You accept these Terms by starting to use the Service, including creating an account, installing the app, or sending a partner application. If you do not agree, do not use the Service.",
    privacy: "The DiveHub Privacy Policy published on the Service website forms part of these Terms.",
    s1: "1. Definitions",
    terms: [
      "Account: the User’s registration in the Service.",
      "Content: any material the User places in the Service (text, images, video, links, and similar).",
      "Registration: creating an Account using the Operator’s form.",
    ],
    s2: "2. Subject",
    subject:
      "The Operator grants the User a right to use the available features: catalog, map, profile, bookings, logbook, social features, partner applications, and other features as they appear. The Service is provided “as is”. The Operator may change features, perform maintenance, and limit access if these Terms or the law are breached.",
    s3: "3. Intellectual property",
    ip: "Rights in the software, design, trademarks, and other elements of the Service belong to the Operator or to rightsholders under contract with the Operator. The User receives a simple non-exclusive license to use the Service for personal non-commercial and/or commercial purposes within its purpose, without a right to copy the code, decompile it, or bypass technical limits, except where the law expressly allows it.",
    content:
      "Rights in the User’s Content remain with the User. By posting Content, the User grants the Operator a free non-exclusive license to use, store, reproduce, display, and technically process that Content to operate and promote the Service, including in the app and on the website, to the extent needed to provide the services.",
    s4: "4. User duties and limits",
    dutiesLead: "The User agrees to:",
    duties: [
      "provide accurate registration data and keep it up to date;",
      "keep the password confidential and bear the risk of use of the Account;",
      "not infringe third-party rights or applicable law;",
      "not post unlawful, offensive, or defamatory content, spam, or malicious code;",
      "not interfere with the Service or the security of other users.",
    ],
    liabilityUser:
      "The User is responsible for their Content and for dealings with other users and organizations, including dive centers. The Operator does not organize on-site diving and does not replace a contract between the User and a dive center.",
    s5: "5. Moderation and blocking",
    moderation:
      "The Operator may remove or restrict Content or an Account if these Terms are breached or a competent authority requires it, and will notify the User where the law allows.",
    s6: "6. Additional features",
    extra:
      "Some features may have special terms published in the Service. When you use external services, those providers may process data. The Operator acts within applicable law.",
    s7: "7. Limitation of liability",
    limit:
      "To the maximum extent allowed by law, the Operator is not liable for indirect loss, lost profit, interruptions caused by third parties or force majeure, or the acts of users and partners. The Service is not a medical or rescue service. Decisions about diving and health are the User’s own.",
    s8: "8. Personal data",
    pd: "Personal data is processed under the DiveHub Privacy Policy.",
    s9: "9. Disputes",
    disputes:
      "The law of the Russian Federation applies. Disputes are heard by the court at the Operator’s place of registration, unless mandatory consumer rules of the country where the consumer is located provide otherwise.",
    s10: "10. Changes",
    changes:
      "The Operator may change these Terms. A new version takes effect when published on the Service website, unless a later date is stated. Continued use after the change means acceptance, unless the law forbids that.",
    s11: "11. Notices",
    mail: "Send claims and formal correspondence to the Operator’s address and email stated at the start of these Terms.",
  },
  es: {
    title: "Condiciones de uso de DiveHub",
    updated: "Última actualización: 11 de abril de 2026",
    note: "Traducción del original en ruso del 11 de abril de 2026. Si los textos difieren, prevalece la versión rusa.",
    intro: `Estas condiciones regulan la relación entre tú (el «Usuario») y ${OPERATOR} (el «Responsable», «nosotros») por el uso de DiveHub: aplicación, sitio, API y funciones relacionadas (el «Servicio»).`,
    details: `Datos del Responsable. Dirección: ${ADDRESS}; INN 772379972274; OGRNIP 310774632100411.`,
    bank: `Datos bancarios para pagos sin efectivo de servicios del Responsable, cuando la interfaz lo prevea: ${BANK}`,
    accept:
      "Aceptas estas condiciones al empezar a usar el Servicio, incluida la creación de una cuenta, la instalación de la aplicación o el envío de una solicitud de socio. Si no estás de acuerdo, no uses el Servicio.",
    privacy: "La Política de privacidad de DiveHub publicada en el sitio forma parte de estas condiciones.",
    s1: "1. Definiciones",
    terms: [
      "Cuenta: el registro del Usuario en el Servicio.",
      "Contenido: cualquier material que el Usuario publique (textos, imágenes, vídeo, enlaces y similares).",
      "Registro: creación de una Cuenta con el formulario del Responsable.",
    ],
    s2: "2. Objeto",
    subject:
      "El Responsable concede el derecho a usar las funciones disponibles: catálogo, mapa, perfil, reservas, diario, funciones sociales, solicitudes de socios y otras que aparezcan. El Servicio se ofrece «tal cual». El Responsable puede cambiar funciones, hacer mantenimiento y limitar el acceso si se incumplen estas condiciones o la ley.",
    s3: "3. Propiedad intelectual",
    ip: "Los derechos sobre el software, el diseño, las marcas y demás elementos pertenecen al Responsable o a titulares con los que haya contratado. El Usuario recibe una licencia simple no exclusiva para usar el Servicio con fines personales no comerciales y/o comerciales dentro de su finalidad, sin derecho a copiar el código, descompilarlo o eludir límites técnicos, salvo que la ley lo permita expresamente.",
    content:
      "Los derechos sobre el Contenido del Usuario siguen siendo del Usuario. Al publicarlo, concede al Responsable una licencia gratuita no exclusiva para usarlo, almacenarlo, reproducirlo, mostrarlo y tratarlo técnicamente a fin de operar y promocionar el Servicio, en la app y en el sitio, en la medida necesaria para prestar los servicios.",
    s4: "4. Obligaciones y límites",
    dutiesLead: "El Usuario se obliga a:",
    duties: [
      "dar datos veraces al registrarse y mantenerlos actualizados;",
      "guardar la confidencialidad de la contraseña y asumir el riesgo de uso de la Cuenta;",
      "no vulnerar derechos de terceros ni la ley aplicable;",
      "no publicar contenido ilícito, ofensivo o difamatorio, spam ni código malicioso;",
      "no interferir en el Servicio ni en la seguridad de otros usuarios.",
    ],
    liabilityUser:
      "El Usuario responde de su Contenido y de su relación con otros usuarios y organizaciones, incluidos los centros de buceo. El Responsable no organiza la actividad de buceo in situ ni sustituye el contrato entre el Usuario y un centro.",
    s5: "5. Moderación y bloqueo",
    moderation:
      "El Responsable puede retirar o limitar Contenido o una Cuenta si se incumplen estas condiciones o lo exige una autoridad, y avisará al Usuario cuando la ley lo permita.",
    s6: "6. Funciones adicionales",
    extra:
      "Algunas funciones pueden tener condiciones especiales publicadas en el Servicio. Al usar servicios externos, esos proveedores pueden tratar datos. El Responsable actúa dentro de la ley aplicable.",
    s7: "7. Limitación de responsabilidad",
    limit:
      "En la máxima medida permitida por la ley, el Responsable no responde de daños indirectos, lucro cesante, interrupciones por terceros o fuerza mayor, ni de actos de usuarios y socios. El Servicio no es un servicio médico ni de rescate. Las decisiones de inmersión y salud son del Usuario.",
    s8: "8. Datos personales",
    pd: "Los datos personales se tratan conforme a la Política de privacidad de DiveHub.",
    s9: "9. Litigios",
    disputes:
      "Se aplica el derecho de la Federación de Rusia. Los litigios se someten al tribunal del lugar de registro del Responsable, salvo normas imperativas de protección del consumidor del país donde se encuentre el consumidor.",
    s10: "10. Cambios",
    changes:
      "El Responsable puede modificar estas condiciones. La nueva versión entra en vigor al publicarse en el sitio, salvo que se indique otra fecha. Seguir usando el Servicio implica aceptación, salvo que la ley lo prohíba.",
    s11: "11. Notificaciones",
    mail: "Envía reclamaciones y correspondencia formal a la dirección y el correo del Responsable indicados al inicio.",
  },
  de: {
    title: "Nutzungsbedingungen von DiveHub",
    updated: "Stand: 11. April 2026",
    note: "Übersetzung des russischen Originals vom 11. April 2026. Bei Abweichungen gilt der russische Text.",
    intro: `Diese Bedingungen regeln das Verhältnis zwischen Ihnen (dem „Nutzer“) und ${OPERATOR} (dem „Verantwortlichen“, „wir“) zur Nutzung von DiveHub: App, Website, API und zugehörige Funktionen (der „Dienst“).`,
    details: `Angaben des Verantwortlichen. Anschrift: ${ADDRESS}; INN 772379972274; OGRNIP 310774632100411.`,
    bank: `Bankverbindung für unbare Zahlung von Leistungen des Verantwortlichen, soweit die Oberfläche eine Zahlung vorsieht: ${BANK}`,
    accept:
      "Sie nehmen diese Bedingungen an, indem Sie den Dienst zu nutzen beginnen, einschließlich Konto, Installation der App oder Partnerantrag. Wenn Sie nicht einverstanden sind, nutzen Sie den Dienst nicht.",
    privacy: "Die auf der Website veröffentlichte Datenschutzerklärung ist Bestandteil dieser Bedingungen.",
    s1: "1. Begriffe",
    terms: [
      "Konto: die Registrierung des Nutzers im Dienst.",
      "Inhalte: alle Materialien, die der Nutzer einstellt (Texte, Bilder, Videos, Links und Ähnliches).",
      "Registrierung: Anlegen eines Kontos über das Formular des Verantwortlichen.",
    ],
    s2: "2. Gegenstand",
    subject:
      "Der Verantwortliche räumt das Recht ein, die verfügbaren Funktionen zu nutzen: Katalog, Karte, Profil, Buchungen, Logbuch, soziale Funktionen, Partneranträge und weitere Funktionen, sobald sie erscheinen. Der Dienst wird „wie besehen“ bereitgestellt. Funktionen können geändert, gewartet und bei Verstoß gegen diese Bedingungen oder das Gesetz eingeschränkt werden.",
    s3: "3. Geistiges Eigentum",
    ip: "Rechte an Software, Design, Marken und sonstigen Elementen stehen dem Verantwortlichen oder Vertragspartnern zu. Der Nutzer erhält eine einfache nicht ausschließliche Lizenz zur persönlichen nicht kommerziellen und/oder kommerziellen Nutzung im Rahmen des Zwecks, ohne Recht, den Code zu kopieren, zu dekompilieren oder technische Schranken zu umgehen, soweit das Gesetz das nicht ausdrücklich erlaubt.",
    content:
      "Rechte an Nutzerinhalten verbleiben beim Nutzer. Mit dem Einstellen räumt der Nutzer eine unentgeltliche nicht ausschließliche Lizenz ein, die Inhalte zu nutzen, zu speichern, zu vervielfältigen, zu zeigen und technisch zu verarbeiten, um den Dienst zu betreiben und zu bewerben, in dem für die Leistung nötigen Umfang.",
    s4: "4. Pflichten und Grenzen",
    dutiesLead: "Der Nutzer verpflichtet sich:",
    duties: [
      "bei der Registrierung zutreffende Angaben zu machen und sie aktuell zu halten;",
      "das Passwort vertraulich zu halten und das Risiko der Kontonutzung zu tragen;",
      "Rechte Dritter und geltendes Recht nicht zu verletzen;",
      "keine rechtswidrigen, beleidigenden oder diffamierenden Inhalte, keinen Spam und keinen Schadcode einzustellen;",
      "den Dienst und die Sicherheit anderer Nutzer nicht zu beeinträchtigen.",
    ],
    liabilityUser:
      "Der Nutzer haftet für seine Inhalte und den Umgang mit anderen Nutzern und Organisationen, einschließlich Tauchbasen. Der Verantwortliche organisiert keine Tauchgänge vor Ort und ersetzt keinen Vertrag zwischen Nutzer und Tauchbasis.",
    s5: "5. Moderation und Sperre",
    moderation:
      "Der Verantwortliche darf Inhalte oder ein Konto entfernen oder beschränken, wenn diese Bedingungen verletzt werden oder eine Behörde es verlangt, und benachrichtigt den Nutzer, soweit das Gesetz das zulässt.",
    s6: "6. Zusätzliche Funktionen",
    extra:
      "Einzelne Funktionen können besonderen, im Dienst veröffentlichten Bedingungen unterliegen. Bei externen Diensten können deren Anbieter Daten verarbeiten. Der Verantwortliche handelt im Rahmen des anwendbaren Rechts.",
    s7: "7. Haftungsbeschränkung",
    limit:
      "Soweit gesetzlich zulässig, haftet der Verantwortliche nicht für mittelbare Schäden, entgangenen Gewinn, Unterbrechungen durch Dritte oder höhere Gewalt oder für Handlungen von Nutzern und Partnern. Der Dienst ist kein medizinischer oder Rettungsdienst. Entscheidungen zu Tauchgängen und Gesundheit trifft der Nutzer selbst.",
    s8: "8. Personenbezogene Daten",
    pd: "Personenbezogene Daten werden nach der Datenschutzerklärung von DiveHub verarbeitet.",
    s9: "9. Streitigkeiten",
    disputes:
      "Es gilt das Recht der Russischen Föderation. Streitigkeiten werden am Registerort des Verantwortlichen verhandelt, soweit nicht zwingendes Verbraucherrecht des Aufenthaltslandes etwas anderes vorschreibt.",
    s10: "10. Änderungen",
    changes:
      "Der Verantwortliche darf diese Bedingungen ändern. Die neue Fassung gilt mit Veröffentlichung auf der Website, sofern kein späterer Zeitpunkt genannt ist. Die weitere Nutzung gilt als Zustimmung, soweit das Gesetz das nicht verbietet.",
    s11: "11. Mitteilungen",
    mail: "Ansprüche und förmliche Schreiben senden Sie an die am Anfang genannte Anschrift und E-Mail.",
  },
  fr: {
    title: "Conditions d’utilisation DiveHub",
    updated: "Dernière mise à jour : 11 avril 2026",
    note: "Traduction de l’original russe du 11 avril 2026. En cas de divergence, le texte russe prévaut.",
    intro: `Les présentes conditions régissent les relations entre vous (l’« Utilisateur ») et ${OPERATOR} (le « Responsable », « nous ») pour l’utilisation de DiveHub : application, site, API et fonctions associées (le « Service »).`,
    details: `Coordonnées du Responsable. Adresse : ${ADDRESS} ; INN 772379972274 ; OGRNIP 310774632100411.`,
    bank: `Coordonnées bancaires pour le paiement sans espèces des services du Responsable, lorsque l’interface le prévoit : ${BANK}`,
    accept:
      "Vous acceptez ces conditions en commençant à utiliser le Service, y compris en créant un compte, en installant l’application ou en envoyant une demande de partenaire. À défaut d’accord, n’utilisez pas le Service.",
    privacy: "La politique de confidentialité DiveHub publiée sur le site fait partie des présentes conditions.",
    s1: "1. Définitions",
    terms: [
      "Compte : l’inscription de l’Utilisateur au Service.",
      "Contenu : tout élément publié par l’Utilisateur (textes, images, vidéos, liens et similaires).",
      "Inscription : création d’un Compte via le formulaire du Responsable.",
    ],
    s2: "2. Objet",
    subject:
      "Le Responsable concède le droit d’utiliser les fonctions disponibles : catalogue, carte, profil, réservations, carnet, fonctions sociales, demandes de partenaires et autres fonctions à mesure qu’elles apparaissent. Le Service est fourni « en l’état ». Le Responsable peut modifier les fonctions, effectuer une maintenance et limiter l’accès en cas de violation des présentes ou de la loi.",
    s3: "3. Propriété intellectuelle",
    ip: "Les droits sur le logiciel, le design, les marques et les autres éléments appartiennent au Responsable ou à des titulaires liés par contrat. L’Utilisateur reçoit une licence simple non exclusive pour un usage personnel non commercial et/ou commercial dans le cadre de la destination du Service, sans droit de copier le code, de le décompiler ou de contourner les limites techniques, sauf autorisation expresse de la loi.",
    content:
      "Les droits sur le Contenu de l’Utilisateur lui restent. En le publiant, il concède au Responsable une licence gratuite non exclusive pour utiliser, stocker, reproduire, montrer et traiter techniquement ce Contenu afin d’exploiter et de promouvoir le Service, dans l’application et sur le site, dans la mesure nécessaire à la prestation.",
    s4: "4. Obligations et limites",
    dutiesLead: "L’Utilisateur s’engage à :",
    duties: [
      "fournir des données exactes à l’inscription et les tenir à jour ;",
      "préserver la confidentialité du mot de passe et supporter le risque d’usage du Compte ;",
      "ne pas porter atteinte aux droits des tiers ni au droit applicable ;",
      "ne pas publier de contenu illicite, offensant ou diffamatoire, de spam ou de code malveillant ;",
      "ne pas perturber le Service ni la sécurité des autres utilisateurs.",
    ],
    liabilityUser:
      "L’Utilisateur répond de son Contenu et de ses relations avec d’autres utilisateurs et organisations, y compris les centres de plongée. Le Responsable n’organise pas les plongées sur place et ne remplace pas un contrat entre l’Utilisateur et un centre.",
    s5: "5. Modération et blocage",
    moderation:
      "Le Responsable peut retirer ou limiter un Contenu ou un Compte en cas de violation ou sur demande d’une autorité, et en informe l’Utilisateur lorsque la loi le permet.",
    s6: "6. Fonctions supplémentaires",
    extra:
      "Certaines fonctions peuvent être soumises à des conditions particulières publiées dans le Service. Avec des services externes, leurs fournisseurs peuvent traiter des données. Le Responsable agit dans le cadre du droit applicable.",
    s7: "7. Limitation de responsabilité",
    limit:
      "Dans la mesure maximale permise par la loi, le Responsable n’est pas responsable des dommages indirects, du manque à gagner, des interruptions dues à des tiers ou à la force majeure, ni des actes des utilisateurs et partenaires. Le Service n’est pas un service médical ou de secours. Les décisions de plongée et de santé appartiennent à l’Utilisateur.",
    s8: "8. Données personnelles",
    pd: "Les données personnelles sont traitées conformément à la politique de confidentialité DiveHub.",
    s9: "9. Litiges",
    disputes:
      "Le droit de la Fédération de Russie s’applique. Les litiges sont portés devant le tribunal du lieu d’immatriculation du Responsable, sauf règles impératives de protection du consommateur du pays où il se trouve.",
    s10: "10. Modifications",
    changes:
      "Le Responsable peut modifier ces conditions. La nouvelle version prend effet à sa publication sur le site, sauf date ultérieure indiquée. Poursuivre l’utilisation vaut acceptation, sauf interdiction légale.",
    s11: "11. Notifications",
    mail: "Adressez les réclamations et la correspondance officielle à l’adresse et à l’e-mail indiqués au début.",
  },
  zh: {
    title: "DiveHub 用户协议",
    updated: "最近更新：2026年4月11日",
    note: "本页是 2026年4月11日俄文原文的译文。如有不一致，以俄文文本为准。",
    intro: `本协议规范你（“用户”）与 ${OPERATOR}（“运营者”或“我们”）之间就使用 DiveHub 的关系。DiveHub 包括移动应用、网站、API 及相关功能（“服务”）。`,
    details: `运营者信息。地址：${ADDRESS}；INN 772379972274；OGRNIP 310774632100411。`,
    bank: `当服务界面提供付款时，向运营者支付服务费的银行信息：${BANK}`,
    accept: "开始使用服务即视为接受本协议，包括注册账户、安装应用或提交合作方申请。若不同意，请不要使用服务。",
    privacy: "发布在服务网站上的 DiveHub 隐私政策是本协议的组成部分。",
    s1: "1. 定义",
    terms: [
      "账户：用户在服务中的注册记录。",
      "内容：用户在服务中发布的任何材料（文字、图片、视频、链接等）。",
      "注册：通过运营者的表格创建账户。",
    ],
    s2: "2. 协议标的",
    subject:
      "运营者授予用户使用现有功能的权利：目录、地图、资料、预订、日志、社交、合作方申请，以及此后出现的其他功能。服务按“现状”提供。运营者可以变更功能、进行维护，并在违反本协议或法律时限制访问。",
    s3: "3. 知识产权",
    ip: "软件、设计、商标及服务的其他要素归运营者或与其签约的权利人所有。用户获得一项普通的非独占许可，可在服务用途范围内为个人非商业和/或商业目的使用，但无权复制代码、反编译或绕过技术限制，法律明确允许的除外。",
    content:
      "用户内容的权利仍归用户。发布内容即授予运营者一项免费的非独占许可，以便为运营和推广服务而使用、存储、复制、公开展示和技术处理该内容，包括在应用和网站中，范围为提供服务所必需。",
    s4: "4. 用户义务与限制",
    dutiesLead: "用户承诺：",
    duties: [
      "注册时提供真实数据并及时更新；",
      "对密码保密，并承担账户被使用的风险；",
      "不侵犯第三方权利，不违反适用法律；",
      "不发布违法、侮辱或诽谤内容、垃圾信息或恶意代码；",
      "不干扰服务运行或其他用户的安全。",
    ],
    liabilityUser:
      "用户对自己的内容以及与其他用户和组织（包括潜水中心）的往来负责。运营者不组织现场潜水活动，也不替代用户与潜水中心之间的合同。",
    s5: "5. 审核与限制",
    moderation: "若违反本协议或主管机关要求，运营者可以删除或限制内容与账户，并在法律允许时通知用户。",
    s6: "6. 附加功能",
    extra: "部分功能可能适用在服务界面公布的特别条件。使用外部服务时，相应提供方可能处理数据。运营者在适用法律范围内行事。",
    s7: "7. 责任限制",
    limit:
      "在法律允许的最大范围内，运营者不对间接损失、可得利益损失、因第三方或不可抗力造成的中断，以及用户和合作方的行为承担责任。服务不是医疗或救援服务。潜水与健康决定由用户自行作出。",
    s8: "8. 个人数据",
    pd: "个人数据依照 DiveHub 隐私政策处理。",
    s9: "9. 争议解决",
    disputes: "双方关系适用俄罗斯联邦法律。争议由运营者注册地法院审理，但消费者所在国的强制性规范另有规定的除外。",
    s10: "10. 协议变更",
    changes: "运营者可以修改本协议。新版本自在服务网站公布时生效，除非另定日期。变更后继续使用即表示同意，法律禁止的除外。",
    s11: "11. 通知",
    mail: "索赔和正式信函请寄至本协议开头所列的地址和电子邮箱。",
  },
  ar: {
    title: "شروط استخدام DiveHub",
    updated: "آخر تحديث: 11 أبريل 2026",
    note: "هذه ترجمة للنص الروسي الأصلي بتاريخ 11 أبريل 2026. عند الاختلاف يسري النص الروسي.",
    intro: `تنظّم هذه الشروط العلاقة بينك («المستخدم») و${OPERATOR} («المشغّل»، «نحن») بشأن استخدام DiveHub: التطبيق والموقع وواجهة البرمجة والوظائف المرتبطة («الخدمة»).`,
    details: `بيانات المشغّل. العنوان: ${ADDRESS}؛ INN 772379972274؛ OGRNIP 310774632100411.`,
    bank: `البيانات المصرفية للدفع غير النقدي لخدمات المشغّل عندما تتيح الواجهة الدفع: ${BANK}`,
    accept:
      "يُعد قبول الشروط أي فعل يبدأ استخدام الخدمة، بما في ذلك إنشاء حساب أو تثبيت التطبيق أو إرسال طلب شريك. إذا كنت لا توافق، لا تستخدم الخدمة.",
    privacy: "سياسة خصوصية DiveHub المنشورة على الموقع جزء من هذه الشروط.",
    s1: "1. التعريفات",
    terms: [
      "الحساب: تسجيل المستخدم في الخدمة.",
      "المحتوى: أي مواد ينشرها المستخدم (نصوص وصور وفيديو وروابط وما شابه).",
      "التسجيل: إنشاء حساب عبر نموذج المشغّل.",
    ],
    s2: "2. موضوع الاتفاق",
    subject:
      "يمنح المشغّل حق استخدام الوظائف المتاحة: الدليل والخريطة والملف والحجوزات وسجل الغوص والوظائف الاجتماعية وطلبات الشركاء وغيرها عند ظهورها. تُقدَّم الخدمة «كما هي». يجوز تغيير الوظائف وإجراء الصيانة وتقييد الوصول عند مخالفة هذه الشروط أو القانون.",
    s3: "3. الحقوق الفكرية",
    ip: "تعود حقوق البرمجيات والتصميم والعلامات والعناصر الأخرى إلى المشغّل أو إلى أصحاب حقوق تعاقد معهم. يحصل المستخدم على ترخيص بسيط غير حصري للاستخدام الشخصي غير التجاري و/أو التجاري في حدود غرض الخدمة، دون حق نسخ الشيفرة أو فك ترجمتها أو تجاوز القيود التقنية إلا إذا أباح القانون ذلك صراحة.",
    content:
      "تبقى حقوق محتوى المستخدم له. بنشره يمنح المشغّل ترخيصًا مجانيًا غير حصري لاستخدام المحتوى وتخزينه وإعادة إنتاجه وعرضه ومعالجته تقنيًا لتشغيل الخدمة والترويج لها، في التطبيق وعلى الموقع، بالقدر اللازم لتقديم الخدمات.",
    s4: "4. التزامات المستخدم وحدوده",
    dutiesLead: "يلتزم المستخدم بما يلي:",
    duties: [
      "تقديم بيانات صحيحة عند التسجيل وتحديثها؛",
      "الحفاظ على سرية كلمة المرور وتحمّل خطر استخدام الحساب؛",
      "عدم انتهاك حقوق الغير أو القانون الواجب؛",
      "عدم نشر محتوى غير قانوني أو مسيء أو تشهيري أو بريدًا عشوائيًا أو شيفرة خبيثة؛",
      "عدم الإخلال بعمل الخدمة أو أمان المستخدمين الآخرين.",
    ],
    liabilityUser:
      "يتحمّل المستخدم مسؤولية محتواه وتعامله مع المستخدمين والجهات الأخرى، بما فيها مراكز الغوص. لا ينظّم المشغّل نشاط الغوص في الموقع ولا يحل محل عقد بين المستخدم ومركز الغوص.",
    s5: "5. الإشراف والحظر",
    moderation:
      "يجوز للمشغّل حذف المحتوى أو الحساب أو تقييد الوصول عند المخالفة أو بطلب جهة مختصة، مع إخطار المستخدم إذا لم يمنع القانون ذلك.",
    s6: "6. وظائف إضافية",
    extra:
      "قد تخضع بعض الوظائف لشروط خاصة تُنشر في الواجهة. عند استخدام خدمات خارجية قد يعالج مزودوها البيانات. يتصرف المشغّل في حدود القانون الواجب.",
    s7: "7. تحديد المسؤولية",
    limit:
      "إلى أقصى حد يسمح به القانون، لا يتحمّل المشغّل الخسائر غير المباشرة أو فوات الربح أو الانقطاع بسبب الغير أو القوة القاهرة أو أفعال المستخدمين والشركاء. الخدمة ليست خدمة طبية أو إنقاذ. قرارات الغوص والصحة يتخذها المستخدم بنفسه.",
    s8: "8. البيانات الشخصية",
    pd: "تُعالَج البيانات الشخصية وفق سياسة خصوصية DiveHub.",
    s9: "9. النزاعات",
    disputes:
      "يسري قانون الاتحاد الروسي. تُنظر النزاعات أمام محكمة مكان تسجيل المشغّل، ما لم تفرض قواعد المستهلك الآمرة في بلد إقامته خلاف ذلك.",
    s10: "10. تعديل الشروط",
    changes:
      "يجوز للمشغّل تعديل الشروط. تسري النسخة الجديدة من نشرها على الموقع ما لم يُذكر موعد لاحق. استمرار الاستخدام يعني القبول ما لم يمنع القانون ذلك.",
    s11: "11. المراسلات",
    mail: "أرسِل المطالبات والمراسلات الرسمية إلى العنوان والبريد المذكورين في بداية هذه الشروط.",
  },
};

export const PRIVACY_I18N: Record<LegalLang, LegalDoc> = {
  en: privacy("en"),
  es: privacy("es"),
  de: privacy("de"),
  fr: privacy("fr"),
  zh: privacy("zh"),
  ar: privacy("ar"),
};

export const AGREEMENT_I18N: Record<LegalLang, LegalDoc> = {
  en: agreement("en"),
  es: agreement("es"),
  de: agreement("de"),
  fr: agreement("fr"),
  zh: agreement("zh"),
  ar: agreement("ar"),
};
