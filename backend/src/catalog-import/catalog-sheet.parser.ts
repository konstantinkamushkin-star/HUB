import * as crypto from 'crypto';

export type CatalogKind = 'dive_centers' | 'shops';

export type CatalogLocation = {
  address: string | null;
  /** Street-focused query preferred by Nominatim (optional). */
  geocodeQuery?: string | null;
  phone: string | null;
  email: string | null;
  city: string | null;
  country: string | null;
  latitude?: number | null;
  longitude?: number | null;
  photoUrls?: string[];
};

export type ParsedCatalogEntity = {
  name: string;
  website: string | null;
  phone: string | null;
  email: string | null;
  city: string | null;
  country: string | null;
  address: string | null;
  photoUrls: string[];
  certificationAgency: string | null;
  description: string | null;
  locations: CatalogLocation[];
  externalImportKey: string;
};

function isHttpUrl(value: string): boolean {
  return /^https?:\/\//i.test(value.trim());
}

function isImageUrl(value: string): boolean {
  const v = value.trim();
  if (!isHttpUrl(v)) return false;
  if (/\.(png|jpe?g|gif|webp|svg|avif)(\?|#|$)/i.test(v)) return true;
  if (/\/logo|\/images\/|tildacdn|static\.|wp-content|upload|media\//i.test(v)) return true;
  return false;
}

function extractUrls(text: string): string[] {
  const matches = text.match(/https?:\/\/[^\s,;|"'<>]+/gi) || [];
  return matches.map((u) => u.replace(/[)\].,;]+$/g, '').trim()).filter(Boolean);
}

/** Known same-brand domains that don't share a parent host. */
const DOMAIN_ALIASES: Record<string, string> = {
  'diveclubche.ru': 'diveche.ru',
  'shop.diveche.ru': 'diveche.ru',
  'rdiving.ru': 'r-diving.ru',
  'omsk.aquateam.shop': 'aquateam.shop',
};

/** Normalize brand names that appear under different spellings. */
const NAME_ALIASES: Record<string, string> = {
  'dive club che': 'черепаха',
  cherepaha: 'черепаха',
  черепаха: 'черепаха',
  'lld love live dive': 'love live dive',
  'love live dive': 'love live dive',
  глубина: 'глубина',
  rudive: 'rudive',
  'ru dive': 'rudive',
};

function websiteDomain(url: string | null): string | null {
  if (!url) return null;
  try {
    const u = new URL(url.startsWith('http') ? url : `https://${url}`);
    return u.hostname.replace(/^www\./, '').toLowerCase();
  } catch {
    return null;
  }
}

/** omsk.aquateam.shop → aquateam.shop; shop.diveche.ru → diveche.ru */
function websiteRootDomain(url: string | null): string | null {
  const host = websiteDomain(url);
  if (!host) return null;
  const aliased = DOMAIN_ALIASES[host] || host;
  const parts = aliased.split('.');
  if (parts.length >= 3) {
    return parts.slice(-2).join('.');
  }
  return aliased;
}

function canonicalName(name: string): string {
  const n = normalizeName(name);
  return NAME_ALIASES[n] || n;
}

function cleanPhone(raw: string | null): string | null {
  if (!raw) return null;
  let text = raw
    .replace(/электронная\s*почта\s*:[^\n]*/gi, ' ')
    .replace(/e-?mail\s*:[^\n]*/gi, ' ')
    .replace(/телефон\s*:/gi, ' ')
    .replace(/phone\s*:/gi, ' ')
    .replace(/—\s*[А-ЯA-Z][а-яa-z]+\s+[А-ЯA-Z][а-яa-z]+/g, ' ') // — Евгений Лукоянов
    .trim();
  const emails = text.match(/[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/gi) || [];
  for (const e of emails) text = text.replace(e, ' ');
  const cleaned = text.replace(/[^\d+\s,;/()-]/g, ' ').replace(/\s+/g, ' ').trim();
  if (!cleaned || cleaned.replace(/\D/g, '').length < 7) return null;
  // Prefer first number for storage (varchar limits downstream)
  const first = cleaned.split(/[,;/]/)[0]?.trim() || cleaned;
  return first.slice(0, 50);
}

function cleanEmail(raw: string | null): string | null {
  if (!raw) return null;
  const m = raw.match(/[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/i);
  return m ? m[0].toLowerCase() : null;
}

export type ParsedAddress = {
  /** Human-readable full address for cards */
  display: string;
  /** Street-focused string for geocoding */
  geocodeQuery: string;
  label: string | null;
  cityHint: string | null;
};

/**
 * Normalize messy sheet addresses into a clean display line + geocode query.
 * Examples:
 *  "Бассейн ТРУД - м. Тульская, Варшавское шоссе, д. 14 стр. 1"
 *    → display "Бассейн ТРУД, Варшавское шоссе, д. 14 стр. 1"
 *  "Москва | Профсоюзная улица | Дом 83 Б | Бассейн МИССиС."
 *    → "Профсоюзная улица, д. 83 Б, Бассейн МИССиС"
 */
export function parseAddress(raw: string | null): ParsedAddress | null {
  if (!raw) return null;
  let a = raw
    .replace(/^адрес\s*:/i, '')
    .replace(/\r\n|\n|\r/g, ', ')
    .replace(/\s*\|\s*/g, ', ')
    .replace(/\s+/g, ' ')
    .replace(/,\s*,+/g, ', ')
    .trim();
  if (!a) return null;

  let cityHint: string | null = null;
  let label: string | null = null;

  // Leading postal / junk dots
  a = a.replace(/^\d{5,6}\s*,?\s*/g, '').replace(/^\.+/, '');

  // Leading "г. Москва," / "Москва,"
  const cityLead = a.match(
    /^(?:г\.?\s*)?(москва|санкт-петербург|спб|химки|жуковский|сочи|новосибирск|екатеринбург|калининград|владивосток|краснодар|ростов(?:-на-дону)?|самара|омск|воронеж|саратов|волгоград|севастополь)\s*[,.]?\s*/i,
  );
  if (cityLead) {
    cityHint = titleCity(cityLead[1]) || cityHint;
    a = a.slice(cityLead[0].length).trim();
  }

  // Venue — street: only spaced dashes ("Бассейн ТРУД - м. …"), not "пр-т" / "Спас-Каменка"
  const venueDash = a.match(
    /^(бассейн|фок|аквапарк|спорткомплекс|клуб|дайвинг[-\s]?центр|тц|парк-отель)\s+(.+?)\s+[-–—]\s+/i,
  );
  if (venueDash && venueDash[2].length <= 50 && !/[,.]/.test(venueDash[2])) {
    label = `${venueDash[1]} ${venueDash[2]}`.replace(/\s+/g, ' ').trim();
    a = a.slice(venueDash[0].length).trim();
  } else {
    // "Дайвинг-центр в «Москвариуме»," or "Дайвинг-центр «Лодочная»,"
    const venueQuoted = a.match(
      /^(дайвинг[-\s]?центр(?:\s+в)?\s+[«"][^»"]+[»"]|дайвинг[-\s]?центр(?:\s+в)?\s+[^\s,]{2,40})\s*,?\s*/i,
    );
    if (venueQuoted) {
      label = venueQuoted[1].replace(/[«»"]/g, '').trim();
      a = a.slice(venueQuoted[0].length).trim();
    }
  }

  // Keep metro in display; strip for geocode
  const displayStreet = a
    .replace(/^\s*,\s*/, '')
    .replace(/\s+/g, ' ')
    .replace(/,\s*,+/g, ', ')
    .trim();

  let geocodeStreet = displayStreet
    // Only strip metro crumbs that end with a comma (avoid eating the street)
    .replace(/(?:^|,\s*)м\.\s*[^,]{1,40},\s*/gi, '')
    .replace(/(?:^|,\s*)метро\s+[^,]{1,40},\s*/gi, '')
    .replace(/^\s*,\s*/, '')
    .replace(/,\s*,+/g, ', ')
    .trim();

  // Trailing city
  const cityTrail = displayStreet.match(
    /,\s*(?:г\.?\s*)?(москва|санкт-петербург|химки|жуковский|ростов-на-дону)\s*\.?$/i,
  );
  if (cityTrail) {
    cityHint = titleCity(cityTrail[1]) || cityHint;
  }
  const stripCity = (s: string) =>
    s
      .replace(
        /,\s*(?:г\.?\s*)?(москва|санкт-петербург|химки|жуковский|ростов-на-дону)\s*\.?$/i,
        '',
      )
      .replace(/,\s*\d{5,6}\s*$/g, '')
      .replace(/(?:^|[\s,])дом\s+/gi, (m) => m.replace(/дом/i, 'д.'))
      .replace(/\s+/g, ' ')
      .replace(/[.,\s]+$/g, '')
      .trim();

  const streetClean = stripCity(displayStreet);
  geocodeStreet = stripCity(geocodeStreet);

  if (!streetClean && !label) return null;

  const displayParts = [label, streetClean || null].filter(Boolean);
  const display = displayParts.join(', ').slice(0, 500);
  const geocodeQuery = geocodeStreet || streetClean || display;

  return { display, geocodeQuery, label, cityHint };
}

function cleanAddress(raw: string | null): string | null {
  const p = parseAddress(raw);
  return p?.display || null;
}

function normalizeName(name: string): string {
  return name
    .trim()
    .toLowerCase()
    .replace(/ё/g, 'е')
    .replace(/["«»]/g, '')
    .replace(/\s+/g, ' ');
}

function normalizeAddressKey(address: string | null): string {
  const a = (address || '')
    .toLowerCase()
    .replace(/ё/g, 'е')
    .replace(/переулок/g, 'пер')
    .replace(/улица/g, 'ул')
    .replace(/проспект|просп\.?/g, 'пр');
  const street =
    a.match(
      /(?:ул\.?|пер\.?|проезд|шоссе|пр\.?|наб\.?)\s*[а-яa-z0-9\-]+|[а-яa-z0-9\-]+\s*(?:ул\.?|пер\.?|проезд|шоссе)/i,
    )?.[0] || a.slice(0, 40);
  const nums = (a.match(/\d+[а-яa-z]?/g) || []).slice(0, 2).join('-');
  return `${street}${nums}`.replace(/[^а-яa-z0-9-]/g, '');
}

function isGenericBrandName(name: string): boolean {
  const n = normalizeName(name);
  return /^(дайв\s*клуб|dive\s*club|магазин|shop|клуб|без названия)$/.test(n);
}

function entityGroupKey(
  website: string | null,
  nameHint: string | null,
  address: string | null,
  phone: string | null,
): string | null {
  const domain = websiteRootDomain(website);
  if (domain) return `d:${domain}`;
  if (!nameHint) return null;
  // Placeholder labels like "ДАЙВ КЛУБ" must not merge unrelated venues
  if (isGenericBrandName(nameHint)) {
    const addr = normalizeAddressKey(address);
    const ph = (phone || '').replace(/\D/g, '').slice(-10);
    if (addr || ph) return `n:${canonicalName(nameHint)}|${addr}|${ph}`;
    return null;
  }
  return `n:${canonicalName(nameHint)}`;
}

function detectCityHeader(cell: string): string | null {
  const t = cell.trim();
  if (!t) return null;
  if (/^город\s+/i.test(t)) return t.replace(/^город\s+/i, '').trim();
  if (/^города\s+в\s+/i.test(t)) return t.replace(/^города\s+в\s+/i, '').trim();
  if (/^city\s+/i.test(t)) return t.replace(/^city\s+/i, '').trim();
  return null;
}

function titleCity(city: string | null): string | null {
  if (!city) return null;
  const c = city.trim();
  if (!c) return null;
  const known: Record<string, string> = {
    москва: 'Москва',
    'санкт-петербург': 'Санкт-Петербург',
    спб: 'Санкт-Петербург',
    химки: 'Химки',
    жуковский: 'Жуковский',
    сочи: 'Сочи',
    новосибирск: 'Новосибирск',
    екатеринбург: 'Екатеринбург',
    калининград: 'Калининград',
    владивосток: 'Владивосток',
    краснодар: 'Краснодар',
    'ростов-на-дону': 'Ростов-на-Дону',
    ростов: 'Ростов-на-Дону',
    самара: 'Самара',
    омск: 'Омск',
    воронеж: 'Воронеж',
    саратов: 'Саратов',
    волгоград: 'Волгоград',
    севастополь: 'Севастополь',
    крым: 'Крым',
    крыму: 'Крым',
  };
  const lower = c.toLowerCase().replace(/^г\.?\s*/, '');
  if (known[lower]) return known[lower];
  // Keep ALL CAPS city headers readable
  if (c === c.toUpperCase() && /[А-ЯA-Z]/.test(c)) {
    return c
      .toLowerCase()
      .split(/([\s-])/)
      .map((p) => (p.length > 1 ? p[0].toUpperCase() + p.slice(1) : p))
      .join('');
  }
  return c;
}

function inferCityFromAddress(address: string | null, fallback: string | null): string | null {
  if (!address) return fallback;
  if (/москва|moscow/i.test(address)) return 'Москва';
  if (/санкт-петербург|petersburg|спб/i.test(address)) return 'Санкт-Петербург';
  if (/химки/i.test(address)) return 'Химки';
  if (/жуковский/i.test(address)) return 'Жуковский';
  if (/сочи/i.test(address)) return 'Сочи';
  if (/новосибирск/i.test(address)) return 'Новосибирск';
  if (/екатеринбург/i.test(address)) return 'Екатеринбург';
  if (/калининград/i.test(address)) return 'Калининград';
  if (/владивосток/i.test(address)) return 'Владивосток';
  if (/краснодар/i.test(address)) return 'Краснодар';
  if (/ростов/i.test(address)) return 'Ростов-на-Дону';
  return fallback;
}

function makeImportKey(
  kind: CatalogKind,
  name: string,
  website: string | null,
  address?: string | null,
): string {
  const domain = websiteRootDomain(website) || '';
  // Without a domain, address must participate — otherwise all "ДАЙВ КЛУБ" collide
  const addrPart = domain ? '' : normalizeAddressKey(address || null);
  const basis = [kind, canonicalName(name), domain, addrPart].join('|');
  return crypto.createHash('sha256').update(basis).digest('hex').slice(0, 64);
}

export function parseCsv(text: string): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let field = '';
  let inQuotes = false;
  const s = text.replace(/^\uFEFF/, '');

  for (let i = 0; i < s.length; i++) {
    const ch = s[i];
    if (inQuotes) {
      if (ch === '"') {
        if (s[i + 1] === '"') {
          field += '"';
          i++;
        } else {
          inQuotes = false;
        }
      } else {
        field += ch;
      }
      continue;
    }
    if (ch === '"') {
      inQuotes = true;
      continue;
    }
    if (ch === ',') {
      row.push(field);
      field = '';
      continue;
    }
    if (ch === '\n') {
      row.push(field);
      field = '';
      if (row.some((c) => c.trim() !== '')) rows.push(row);
      row = [];
      continue;
    }
    if (ch === '\r') continue;
    field += ch;
  }
  row.push(field);
  if (row.some((c) => c.trim() !== '')) rows.push(row);
  return rows;
}

function firstWebsite(cells: string[]): string | null {
  for (const c of cells) {
    const urls = extractUrls(c);
    for (const u of urls) {
      if (!isImageUrl(u)) return u;
    }
  }
  for (const c of cells) {
    const t = c.trim();
    if (/^[a-z0-9.-]+\.[a-z]{2,}(\/|#|$)/i.test(t) && !/\s/.test(t) && !isImageUrl(t)) {
      return t.startsWith('http') ? t : `https://${t}`;
    }
  }
  return null;
}

function collectPhotos(cells: string[]): string[] {
  const out: string[] = [];
  for (const c of cells) {
    for (const u of extractUrls(c)) {
      if (isImageUrl(u) && !out.includes(u)) out.push(u);
    }
  }
  return out.slice(0, 8);
}

function looksLikeJunk(text: string): boolean {
  return /пока что все|сейчас буду заниматься|нету норм|^</i.test(text);
}

function looksLikeName(value: string): boolean {
  const t = value.trim();
  if (!t || t.length < 2 || t.length > 120) return false;
  if (isHttpUrl(t) || isImageUrl(t)) return false;
  if (/^нету\s/i.test(t)) return false;
  if (/^\d[\d\s()+-]*$/.test(t)) return false;
  if (detectCityHeader(t)) return false;
  if (/пока что все/i.test(t)) return false;
  // Do not treat street/venue blobs as brand names
  if (looksLikeAddress(t) && /ул\.|улица|шоссе|проезд|д\.|дом\s|\d{1,4}/i.test(t)) {
    return false;
  }
  if (/^(дайвинг[-\s]?центр|бассейн|филиал|пвз)\b/i.test(t)) return false;
  return true;
}

function looksLikeAddress(value: string): boolean {
  const t = value.trim();
  if (!t || t.length < 5) return false;
  if (isHttpUrl(t) || isImageUrl(t)) return false;
  if (detectCityHeader(t)) return false;
  if (/телефон|email|почта/i.test(t) && !/ул\.|улица|шоссе|проезд|пер\.|д\.|дом|москва|петербург|наб/i.test(t)) {
    return false;
  }
  return (
    /[а-яА-Яa-zA-Z]/.test(t) &&
    (/\d/.test(t) ||
      /ул\.|улица|шоссе|проезд|пер\.|наб\.|просп|бассейн|м\.\s|метро|пос\.|пгт|деревня/i.test(t) ||
      /москва|петербург|химки|форос|крым|севастополь|сочи|янтарн/i.test(t))
  );
}

function looksLikeBranchLabel(value: string): boolean {
  // "Дайвинг-центр в «Москвариуме»…" or "Бассейн ОЦСП - …" as additional location under previous brand
  const t = value.trim();
  if (!t || t.length < 8) return false;
  return /^(дайвинг-центр|бассейн|вторая база|филиал|пвз|пункт выдачи)/i.test(t) || looksLikeAddress(t);
}

type DraftBranch = {
  nameHint: string | null;
  website: string | null;
  address: string | null;
  geocodeQuery: string | null;
  phone: string | null;
  email: string | null;
  city: string | null;
  photos: string[];
  certificationAgency: string | null;
  isPrimary: boolean;
};

function draftFromParsedAddress(
  rawAddress: string | null,
  currentCity: string | null,
): { address: string | null; geocodeQuery: string | null; city: string | null } {
  const parsed = parseAddress(rawAddress);
  if (!parsed) {
    return {
      address: null,
      geocodeQuery: null,
      city: titleCity(inferCityFromAddress(rawAddress, currentCity)),
    };
  }
  return {
    address: parsed.display,
    geocodeQuery: parsed.geocodeQuery,
    city: titleCity(parsed.cityHint || inferCityFromAddress(rawAddress, currentCity)),
  };
}

/**
 * Parse open-source sheets into grouped catalog entities (one brand → many addresses).
 */
export function parseCatalogCsv(csvText: string, kind: CatalogKind): ParsedCatalogEntity[] {
  const matrix = parseCsv(csvText);
  let currentCity: string | null = kind === 'shops' ? 'Москва' : null;
  const drafts: DraftBranch[] = [];

  for (const rawCells of matrix) {
    const cells = rawCells.map((c) =>
      c.replace(/\r\n|\n|\r/g, ', ').replace(/\s+/g, ' ').trim(),
    );
    const joined = cells.filter(Boolean).join(' | ');
    if (!joined) continue;
    if (/^</.test(joined) || /<!DOCTYPE|<html/i.test(joined)) continue;
    if (/ссылк|название|адрес|логотип|система обучения/i.test(joined) && /название|адрес/i.test(joined)) {
      continue;
    }
    if (looksLikeJunk(joined)) continue;

    if (cells[0] && detectCityHeader(cells[0]) && !cells.slice(1).some((c) => c && looksLikeName(c))) {
      currentCity = titleCity(detectCityHeader(cells[0]));
      continue;
    }
    if (cells[0] && /^города\s+в\s+/i.test(cells[0]) && !cells.slice(1).some(Boolean)) {
      currentCity = titleCity(cells[0].replace(/^города\s+в\s+/i, ''));
      continue;
    }

    const website = firstWebsite(cells);
    const photos = collectPhotos(cells);

    let name: string | null = null;
    if (cells[1] && looksLikeName(cells[1])) name = cells[1];
    if (!name) {
      for (const c of cells) {
        if (looksLikeName(c) && !isImageUrl(c)) {
          name = c;
          break;
        }
      }
    }

    let rawAddress: string | null = null;
    if (cells[2] && looksLikeAddress(cells[2])) rawAddress = cells[2];
    if (!rawAddress) {
      for (const c of cells) {
        if (c !== name && looksLikeAddress(c)) {
          rawAddress = c;
          break;
        }
      }
    }
    const addrParts = draftFromParsedAddress(rawAddress, currentCity);
    const address = addrParts.address;
    const geocodeQuery = addrParts.geocodeQuery;

    let phone: string | null = null;
    let email: string | null = null;
    for (const c of cells) {
      if (!phone) phone = cleanPhone(c);
      if (!email) email = cleanEmail(c);
    }

    let certificationAgency: string | null = null;
    if (kind === 'dive_centers') {
      for (let i = cells.length - 1; i >= 0; i--) {
        const c = cells[i];
        if (!c || isHttpUrl(c) || c === name || c === address || c === rawAddress) continue;
        if (/padi|ssi|cmas|tdi|sdi|ndl|iantd|naui|gue|snsi|molchanovs|iso|efr|cmas/i.test(c)) {
          certificationAgency = c.replace(/[()]/g, '').trim().slice(0, 80);
          break;
        }
      }
    }

    const city = addrParts.city || titleCity(currentCity);

    // Branch / secondary location without its own brand name
    if (!name || (!website && looksLikeBranchLabel(cells[0] || name || ''))) {
      const branchRaw =
        rawAddress ||
        (cells[0] && looksLikeBranchLabel(cells[0]) ? cells[0] : null) ||
        (name && looksLikeBranchLabel(name) ? name : null);
      const branchParts = draftFromParsedAddress(branchRaw, currentCity);
      if (!branchParts.address) continue;
      const last = drafts[drafts.length - 1];
      if (!last) continue;
      // Placeholder "ДАЙВ КЛУБ" must not absorb the next club as a branch
      if (last.nameHint && isGenericBrandName(last.nameHint)) {
        const venueMatch = (branchRaw || '').match(
          /^(дайвинг\s*центр|дайв-?центр|бассейн)\s+[^,:(]{2,40}/i,
        );
        const venueName = (venueMatch?.[0] || branchParts.address || 'Дайв клуб')
          .replace(/\s+/g, ' ')
          .trim()
          .slice(0, 80);
        drafts.push({
          nameHint: venueName,
          website: null,
          address: branchParts.address,
          geocodeQuery: branchParts.geocodeQuery,
          phone: phone,
          email: email,
          city: branchParts.city || currentCity,
          photos: photos.length ? photos : [],
          certificationAgency: null,
          isPrimary: true,
        });
        continue;
      }
      drafts.push({
        nameHint: null,
        website: last.website,
        address: branchParts.address,
        geocodeQuery: branchParts.geocodeQuery,
        phone: phone || last.phone,
        email: email || last.email,
        city: branchParts.city || last.city,
        photos: photos.length ? photos : last.photos.slice(0, 1),
        certificationAgency: null,
        isPrimary: false,
      });
      continue;
    }

    // Skip rows that are only secondary website links under same brand
    if (!address && !phone && website && drafts.length) {
      const last = drafts[drafts.length - 1];
      const lastDomain = websiteRootDomain(last.website);
      const thisDomain = websiteRootDomain(website);
      if (lastDomain && thisDomain && lastDomain === thisDomain) {
        continue;
      }
    }

    // Skip sheet placeholders ("ДАЙВ КЛУБ" with no address)
    if (!address && name && isGenericBrandName(name)) continue;
    if (!address && !website && !phone) continue;

    drafts.push({
      nameHint: name,
      website,
      address,
      geocodeQuery,
      phone,
      email,
      city,
      photos,
      certificationAgency,
      isPrimary: true,
    });
  }

  // Group into entities
  type Acc = {
    name: string;
    website: string | null;
    phone: string | null;
    email: string | null;
    city: string | null;
    photos: string[];
    certificationAgency: string | null;
    locations: CatalogLocation[];
  };
  const byKey = new Map<string, Acc>();
  const order: string[] = [];

  let lastKey: string | null = null;

  for (const d of drafts) {
    let key: string | null = null;
    if (d.isPrimary && d.nameHint) {
      key = entityGroupKey(d.website, d.nameHint, d.address, d.phone);
    } else if (lastKey) {
      key = lastKey;
    } else {
      continue;
    }
    if (!key) continue;

    if (!byKey.has(key)) {
      if (!d.nameHint && !d.isPrimary) continue;
      byKey.set(key, {
        name: d.nameHint || 'Без названия',
        website: d.website,
        phone: d.phone,
        email: d.email,
        city: d.city,
        photos: [...d.photos],
        certificationAgency: d.certificationAgency,
        locations: [],
      });
      order.push(key);
    }

    const acc = byKey.get(key)!;
    if (d.isPrimary && d.nameHint) {
      // Prefer longer / more formal name
      if (d.nameHint.length > acc.name.length) acc.name = d.nameHint;
      if (d.website && !acc.website) acc.website = d.website;
      // Prefer root / shorter apex website (not subdomain shop.*)
      if (d.website && acc.website) {
        const dRoot = websiteRootDomain(d.website);
        const aHost = websiteDomain(acc.website);
        const dHost = websiteDomain(d.website);
        if (dRoot && aHost && dHost && aHost !== dRoot && dHost === dRoot) {
          acc.website = d.website;
        }
      }
      if (d.certificationAgency && !acc.certificationAgency) {
        acc.certificationAgency = d.certificationAgency;
      }
      for (const p of d.photos) {
        if (!acc.photos.includes(p)) acc.photos.push(p);
      }
    }
    if (d.phone && !acc.phone) acc.phone = d.phone;
    if (d.email && !acc.email) acc.email = d.email;
    if (d.city && !acc.city) acc.city = d.city;

    const loc: CatalogLocation = {
      address: d.address,
      geocodeQuery: d.geocodeQuery,
      phone: d.phone || acc.phone,
      email: d.email || acc.email,
      city: d.city || acc.city,
      country: 'Russia',
      photoUrls: d.photos.length ? d.photos : undefined,
    };
    // Soft-dedupe near-identical streets (пер. vs переулок)
    const addrKey = normalizeAddressKey(loc.address);
    if (addrKey && acc.locations.some((l) => normalizeAddressKey(l.address) === addrKey)) {
      lastKey = key;
      continue;
    }
    // Skip empty location shells
    if (!loc.address && !loc.phone) {
      lastKey = key;
      continue;
    }
    acc.locations.push(loc);
    lastKey = key;
  }

  const results: ParsedCatalogEntity[] = [];
  for (const key of order) {
    const acc = byKey.get(key)!;
    if (!acc.locations.length) {
      // Still keep entity with city-only if we have a name (online-ish)
      acc.locations.push({
        address: null,
        phone: acc.phone,
        email: acc.email,
        city: acc.city,
        country: 'Russia',
      });
    }
    const primary = acc.locations[0];
    const cities = [...new Set(acc.locations.map((l) => l.city).filter(Boolean))] as string[];
    results.push({
      name: acc.name.trim().slice(0, 255),
      website: acc.website,
      phone: acc.phone || primary.phone,
      email: acc.email || primary.email,
      city: cities.length === 1 ? cities[0]! : acc.city || primary.city,
      country: 'Russia',
      address: primary.address,
      photoUrls: acc.photos.slice(0, 8),
      certificationAgency: acc.certificationAgency,
      description: [
        kind === 'dive_centers' && acc.certificationAgency
          ? `Система обучения: ${acc.certificationAgency}`
          : null,
        kind === 'shops'
          ? 'Данные взяты из открытых источников.'
          : 'Данные взяты из открытых источников. Бронирование недоступно.',
      ]
        .filter(Boolean)
        .join('\n'),
      locations: acc.locations,
      externalImportKey: makeImportKey(kind, acc.name, acc.website),
    });
  }

  return results;
}

export function googleSheetExportUrl(spreadsheetUrl: string, gid = '0'): string {
  const m = spreadsheetUrl.match(/\/spreadsheets\/d\/([a-zA-Z0-9-_]+)/);
  if (!m) {
    throw new Error('Некорректная ссылка на Google Sheets');
  }
  const id = m[1];
  const gidMatch = spreadsheetUrl.match(/[?&#]gid=(\d+)/);
  const resolvedGid = gidMatch?.[1] || gid;
  return `https://docs.google.com/spreadsheets/d/${id}/export?format=csv&gid=${resolvedGid}`;
}
