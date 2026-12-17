/** Escape text for SVG/XML attribute and text nodes. */
function xmlEscape(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');
}

function fmtCoord(n: number): string {
  return `${Math.abs(n).toFixed(5)}°`;
}

export type DiveMapSvgInput = {
  name: string;
  latitude: number;
  longitude: number;
  country?: string | null;
  region?: string | null;
  depthMax?: number | null;
  siteTypes?: string[] | null;
  /** Depth in meters (positive down). Row-major north→south, west→east. */
  bathymetry?: {
    size: number;
    stepDeg: number;
    depths: number[];
  } | null;
};

export type BathymetryGrid = {
  size: number;
  stepDeg: number;
  depths: number[];
};

const bathyCache = new Map<string, BathymetryGrid | null>();

function iso(x: number, y: number, z: number): { x: number; y: number } {
  // classic isometric: x right, y depth into page, z up
  return {
    x: 450 + (x - y) * 0.86,
    y: 380 + (x + y) * 0.5 - z,
  };
}

function poly(points: Array<{ x: number; y: number }>): string {
  return points.map((p, i) => `${i === 0 ? 'M' : 'L'}${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ') + ' Z';
}

function niceDepths(maxDepth: number): number[] {
  const candidates = [10, 15, 20, 25, 30, 40, 50, 60, 70, 80, 100, 120, 150, 200];
  const picks = candidates.filter((d) => d < maxDepth * 0.95);
  if (picks.length <= 4) return picks.length ? picks : [Math.round(maxDepth / 2)];
  // keep ~4 evenly spaced
  const step = Math.max(1, Math.floor(picks.length / 4));
  const out: number[] = [];
  for (let i = 0; i < picks.length && out.length < 4; i += step) out.push(picks[i]!);
  if (out[out.length - 1] !== picks[picks.length - 1]) out.push(picks[picks.length - 1]!);
  return out;
}

/**
 * Illustrated dive-plan style chart (isometric reef / site) from GEBCO + catalog depth.
 * Visual language inspired by classic Red Sea dive sketches — original drawing, not a copy.
 */
export function buildDiveSiteMapSvg(input: DiveMapSvgInput): string {
  const name = xmlEscape((input.name || 'Dive site').slice(0, 80));
  const lat = Number(input.latitude) || 0;
  const lon = Number(input.longitude) || 0;
  const country = xmlEscape(String(input.country || '').slice(0, 60));
  const region = xmlEscape(String(input.region || '').slice(0, 60));
  const catalogDepth =
    input.depthMax != null && Number.isFinite(Number(input.depthMax))
      ? Number(input.depthMax)
      : null;
  const types = (input.siteTypes || [])
    .map((t) => String(t))
    .filter(Boolean)
    .slice(0, 4);
  const place = [region, country].filter(Boolean).join(' · ') || '—';
  const latLabel = `${fmtCoord(lat)}${lat >= 0 ? 'N' : 'S'}`;
  const lonLabel = `${fmtCoord(lon)}${lon >= 0 ? 'E' : 'W'}`;

  const bathy = input.bathymetry;
  const size =
    bathy?.size && bathy.depths?.length === bathy.size * bathy.size ? bathy.size : 0;
  const depths = size
    ? bathy!.depths.map((d) => (Number.isFinite(d) ? Math.max(0, d) : 0))
    : [];

  const mid = size ? Math.floor(size / 2) : 0;
  const centerGebco = size ? depths[mid * size + mid] ?? 0 : 0;
  // Shop-style maps show recreational wall range, not full ocean abyss
  const displayMax = Math.min(
    Math.max(catalogDepth ?? 0, centerGebco > 0 && centerGebco < 150 ? centerGebco : 0, 40),
    100,
  );

  // Classic elongated plateau silhouette (dive-plan language).
  const nSeg = 11;
  const ridge: number[] = [];
  const halfW: number[] = [];
  const wallH = 155; // pixel height of wall = displayMax meters
  const isWreck = types.some((x) => /wreck|ship/i.test(x));
  const isPinnacle = types.some((x) => /pinnacle|seamount|mountain/i.test(x));
  for (let i = 0; i < nSeg; i++) {
    const t = i / (nSeg - 1);
    // flat top, gently falling tips — finger-reef look
    const tipDrop = Math.pow(Math.abs(t - 0.5) * 2, 2.4) * (isPinnacle ? 55 : 22);
    ridge.push(wallH - tipDrop);
    const midWide = isWreck ? 40 : isPinnacle ? 48 : 18;
    const tipNarrow = isPinnacle ? 22 : 7;
    halfW.push(tipNarrow + Math.exp(-Math.pow((t - 0.5) * 2.4, 2)) * midWide);
  }

  const len = 280; // long finger along N–S
  const floorZ = 0;
  const topPtsL: Array<{ x: number; y: number }> = [];
  const topPtsR: Array<{ x: number; y: number }> = [];
  const wallNear: Array<{ x: number; y: number }> = [];
  const wallFar: Array<{ x: number; y: number }> = [];

  for (let i = 0; i < nSeg; i++) {
    const y = -len / 2 + (i / (nSeg - 1)) * len;
    const h = ridge[i]!;
    const w = halfW[i]!;
    topPtsL.push(iso(-w, y, floorZ + h));
    topPtsR.push(iso(w, y, floorZ + h));
    wallNear.push(iso(w, y, floorZ + h));
  }
  for (let i = nSeg - 1; i >= 0; i--) {
    const y = -len / 2 + (i / (nSeg - 1)) * len;
    wallNear.push(iso(halfW[i]!, y, floorZ));
  }
  for (let i = 0; i < nSeg; i++) {
    const y = -len / 2 + (i / (nSeg - 1)) * len;
    wallFar.push(iso(-halfW[i]!, y, floorZ + ridge[i]!));
  }
  for (let i = nSeg - 1; i >= 0; i--) {
    const y = -len / 2 + (i / (nSeg - 1)) * len;
    wallFar.push(iso(-halfW[i]!, y, floorZ));
  }

  const topSurface = [...topPtsL, ...topPtsR.slice().reverse()];

  // North / south end caps
  const yN = -len / 2;
  const yS = len / 2;
  const endN = poly([
    iso(-halfW[0]!, yN, floorZ + ridge[0]!),
    iso(halfW[0]!, yN, floorZ + ridge[0]!),
    iso(halfW[0]!, yN, floorZ),
    iso(-halfW[0]!, yN, floorZ),
  ]);
  const endS = poly([
    iso(-halfW[nSeg - 1]!, yS, floorZ + ridge[nSeg - 1]!),
    iso(halfW[nSeg - 1]!, yS, floorZ + ridge[nSeg - 1]!),
    iso(halfW[nSeg - 1]!, yS, floorZ),
    iso(-halfW[nSeg - 1]!, yS, floorZ),
  ]);

  // Depth labels along near wall (evenly spaced in meters → wall pixels)
  const depthMarks = niceDepths(displayMax);
  const midIdx = Math.floor(nSeg / 2);
  let depthLabels = '';
  for (const d of depthMarks) {
    const z = floorZ + wallH * (1 - d / displayMax);
    const p = iso(halfW[midIdx]! + 10, 8, z);
    depthLabels += `<text x="${(p.x + 10).toFixed(1)}" y="${(p.y + 4).toFixed(1)}" font-family="Georgia, 'Times New Roman', serif" font-size="14" fill="#1a4a66">${d} m</text>`;
    const tick0 = iso(halfW[midIdx]!, 8, z);
    const tick1 = iso(halfW[midIdx]! + 7, 8, z);
    depthLabels += `<line x1="${tick0.x.toFixed(1)}" y1="${tick0.y.toFixed(1)}" x2="${tick1.x.toFixed(1)}" y2="${tick1.y.toFixed(1)}" stroke="#1a4a66" stroke-width="1.4"/>`;
  }
  // surface + bottom ticks
  {
    const zTop = floorZ + wallH;
    const zBot = floorZ;
    const a = iso(halfW[midIdx]! + 2, 8, zTop);
    const b = iso(halfW[midIdx]! + 2, 8, zBot);
    depthLabels += `<line x1="${a.x.toFixed(1)}" y1="${a.y.toFixed(1)}" x2="${b.x.toFixed(1)}" y2="${b.y.toFixed(1)}" stroke="#1a4a66" stroke-opacity="0.35" stroke-width="1" stroke-dasharray="3 4"/>`;
  }

  const pN = iso(0, yN - 18, floorZ + ridge[0]! + 12);
  const pS = iso(0, yS + 18, floorZ + ridge[nSeg - 1]! + 12);
  const pTitle = { x: 450, y: 48 };

  // Mini top-down inset from bathymetry
  let inset = '';
  if (size >= 3) {
    const ox = 48;
    const oy = 520;
    const cell = 72 / size;
    let cells = '';
    const gMax = Math.max(...depths, 1);
    for (let r = 0; r < size; r++) {
      for (let c = 0; c < size; c++) {
        const d = depths[r * size + c] ?? 0;
        const t = Math.min(1, d / gMax);
        const fill =
          d <= 0
            ? '#cbb89a'
            : `rgb(${Math.round(90 + 40 * (1 - t))},${Math.round(170 - 90 * t)},${Math.round(190 - 80 * t)})`;
        cells += `<rect x="${(ox + c * cell).toFixed(1)}" y="${(oy + r * cell).toFixed(1)}" width="${(cell + 0.3).toFixed(1)}" height="${(cell + 0.3).toFixed(1)}" fill="${fill}"/>`;
      }
    }
    inset = `
      <rect x="${ox - 8}" y="${oy - 28}" width="${size * cell + 16}" height="${size * cell + 44}" rx="8" fill="#fff" fill-opacity="0.55" stroke="#8aabb8" stroke-width="1"/>
      <text x="${ox + (size * cell) / 2}" y="${oy - 12}" text-anchor="middle" font-family="Georgia, serif" font-size="11" fill="#335566">plan · N↑</text>
      ${cells}
      <circle cx="${ox + (size / 2) * cell}" cy="${oy + (size / 2) * cell}" r="3.5" fill="#e8a317" stroke="#fff" stroke-width="1"/>
    `;
  }

  // Soft fish silhouettes (original, not logos)
  const fauna = `
    <g opacity="0.55" fill="#2a6a88">
      <ellipse cx="700" cy="210" rx="18" ry="8"/>
      <polygon points="682,210 672,204 672,216"/>
      <ellipse cx="730" cy="520" rx="14" ry="6"/>
      <polygon points="716,520 708,515 708,525"/>
      <path d="M180 240 c12 -8 28 -6 36 4 c-10 2 -22 6 -36 2 z" fill="#2a6a88"/>
    </g>
  `;

  const typesLine = types.length ? xmlEscape(types.join(' · ')) : 'reef / wall';
  const maxLabel =
    catalogDepth != null
      ? `${catalogDepth.toFixed(0)} m`
      : `${Math.round(displayMax)} m`;
  const bathyNote = size
    ? `GEBCO-informed diagram · max depth ${maxLabel}`
    : `schematic diagram · max depth ${maxLabel}`;

  return `<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" width="900" height="700" viewBox="0 0 900 700" role="img" aria-label="Dive site map for ${name}">
  <defs>
    <linearGradient id="paper" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#eef6f8"/>
      <stop offset="55%" stop-color="#d5ebe8"/>
      <stop offset="100%" stop-color="#b7d6d8"/>
    </linearGradient>
    <linearGradient id="reefTop" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0%" stop-color="#d8c09a"/>
      <stop offset="50%" stop-color="#c4a574"/>
      <stop offset="100%" stop-color="#a88858"/>
    </linearGradient>
    <linearGradient id="reefWall" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#8ec4c0"/>
      <stop offset="40%" stop-color="#4a8f9a"/>
      <stop offset="100%" stop-color="#1e4d66"/>
    </linearGradient>
    <linearGradient id="reefFar" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#7aada8"/>
      <stop offset="100%" stop-color="#2a5a6e"/>
    </linearGradient>
    <filter id="soft" x="-10%" y="-10%" width="120%" height="120%">
      <feDropShadow dx="0" dy="6" stdDeviation="8" flood-color="#1a3a4a" flood-opacity="0.18"/>
    </filter>
  </defs>

  <rect width="900" height="700" fill="url(#paper)"/>
  <!-- soft sea vignette -->
  <ellipse cx="450" cy="400" rx="380" ry="220" fill="#9fd0d4" fill-opacity="0.35"/>

  <text x="${pTitle.x}" y="${pTitle.y}" text-anchor="middle" font-family="Georgia, 'Times New Roman', serif" font-size="28" font-weight="700" fill="#16384a">${name}</text>
  <text x="${pTitle.x}" y="${pTitle.y + 24}" text-anchor="middle" font-family="Georgia, 'Times New Roman', serif" font-size="14" fill="#3d6a7a">${place}</text>

  ${fauna}

  <g filter="url(#soft)">
    <path d="${endN}" fill="#6a9aa0" stroke="#2f5a66" stroke-width="1" opacity="0.95"/>
    <path d="${poly(wallFar)}" fill="url(#reefFar)" stroke="#2f5a66" stroke-width="1"/>
    <path d="${poly(wallNear)}" fill="url(#reefWall)" stroke="#234a58" stroke-width="1.2"/>
    <path d="${endS}" fill="#5a8e96" stroke="#2f5a66" stroke-width="1"/>
    <path d="${poly(topSurface)}" fill="url(#reefTop)" stroke="#6a5238" stroke-width="1.2"/>
  </g>

  <!-- plateau texture dashes -->
  <g stroke="#6a5238" stroke-opacity="0.25" stroke-width="1" fill="none">
    ${ridge
      .map((_, i) => {
        if (i % 2 !== 0 || i === 0 || i === nSeg - 1) return '';
        const y = -len / 2 + (i / (nSeg - 1)) * len;
        const a = iso(-halfW[i]! * 0.7, y, floorZ + ridge[i]! + 0.5);
        const b = iso(halfW[i]! * 0.7, y, floorZ + ridge[i]! + 0.5);
        return `<line x1="${a.x.toFixed(1)}" y1="${a.y.toFixed(1)}" x2="${b.x.toFixed(1)}" y2="${b.y.toFixed(1)}"/>`;
      })
      .join('')}
  </g>

  <text x="${pN.x.toFixed(1)}" y="${pN.y.toFixed(1)}" text-anchor="middle" font-family="Georgia, serif" font-size="14" font-weight="700" fill="#16384a">${
    /reef|wall|plateau|elphin/i.test(`${input.name} ${types.join(' ')}`)
      ? 'North plateau'
      : 'N'
  }</text>
  <text x="${pS.x.toFixed(1)}" y="${pS.y.toFixed(1)}" text-anchor="middle" font-family="Georgia, serif" font-size="14" font-weight="700" fill="#16384a">${
    /reef|wall|plateau|elphin/i.test(`${input.name} ${types.join(' ')}`)
      ? 'South plateau'
      : 'S'
  }</text>

  ${depthLabels}

  <!-- compass -->
  <g transform="translate(820 90)">
    <circle r="26" fill="#fff" fill-opacity="0.7" stroke="#3d6a7a" stroke-width="1.5"/>
    <polygon points="0,-16 5,4 0,1 -5,4" fill="#c45c2a"/>
    <text y="22" text-anchor="middle" font-family="Georgia, serif" font-size="11" fill="#16384a" font-weight="700">N</text>
  </g>

  ${inset}

  <g font-family="Georgia, 'Times New Roman', serif" fill="#16384a">
    <text x="48" y="640" font-size="13">${typesLine}</text>
    <text x="48" y="662" font-size="12" fill="#3d6a7a">${latLabel}, ${lonLabel} · wall to ~${Math.round(displayMax)} m</text>
    <text x="48" y="682" font-size="11" fill="#5a7a88">${xmlEscape(bathyNote)} — original diagram, not a shop tracing</text>
  </g>
</svg>
`;
}

/** Relative API path clients resolve against the API host. */
export function generatedDiveMapPath(siteId: string): string {
  return `/api/dive-sites/${siteId}/dive-map.svg`;
}

export function resolveDiveMapUrl(
  siteId: string,
  existing?: string | null,
): string {
  const raw = (existing || '').trim();
  if (raw) return raw;
  return generatedDiveMapPath(siteId);
}

/**
 * Sample GEBCO 2020 elevations around a point (OpenTopoData, public).
 * Returns positive-down depths in meters.
 */
export async function fetchGebcoBathymetry(
  latitude: number,
  longitude: number,
  // OpenTopoData free tier: max 100 locations per request → keep size² ≤ 100
  size = 9,
  stepDeg = 0.003,
): Promise<BathymetryGrid | null> {
  const key = `${latitude.toFixed(3)},${longitude.toFixed(3)},${size},${stepDeg}`;
  if (bathyCache.has(key)) return bathyCache.get(key) ?? null;

  const half = Math.floor(size / 2);
  const locs: string[] = [];
  for (let r = 0; r < size; r++) {
    for (let c = 0; c < size; c++) {
      const lat = latitude + (half - r) * stepDeg;
      const lon = longitude + (c - half) * stepDeg;
      locs.push(`${lat.toFixed(5)},${lon.toFixed(5)}`);
    }
  }

  const url = `https://api.opentopodata.org/v1/gebco2020?locations=${locs.join('|')}`;
  try {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 12000);
    const res = await fetch(url, {
      headers: { 'User-Agent': 'DiveHubCatalog/1.0 (dive site bathymetry maps)' },
      signal: controller.signal,
    });
    clearTimeout(timer);
    if (!res.ok) {
      bathyCache.set(key, null);
      return null;
    }
    const data = (await res.json()) as {
      status?: string;
      results?: Array<{ elevation: number | null }>;
    };
    if (
      data.status !== 'OK' ||
      !Array.isArray(data.results) ||
      data.results.length !== size * size
    ) {
      bathyCache.set(key, null);
      return null;
    }
    const depthList = data.results.map((r) => {
      const elev = r.elevation;
      if (elev == null || !Number.isFinite(elev)) return 0;
      return elev < 0 ? -elev : 0;
    });
    const grid = { size, stepDeg, depths: depthList };
    bathyCache.set(key, grid);
    return grid;
  } catch {
    bathyCache.set(key, null);
    return null;
  }
}
