import { createHmac } from 'crypto';

const EARTH_RADIUS_KM = 6371;

export function haversineKm(
  lat1: number,
  lon1: number,
  lat2: number,
  lon2: number,
): number {
  const toRad = (d: number) => (d * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) *
      Math.cos(toRad(lat2)) *
      Math.sin(dLon / 2) ** 2;
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  return EARTH_RADIUS_KM * c;
}

export type BlurCoordinateOpts = {
  /**
   * Subject whose location is being blurred. With `pepper`, offsets are
   * deterministic so repeated discover calls cannot average out Math.random()
   * to recover the true point.
   */
  subjectId?: string;
  /** Server secret (e.g. JWT signing secret). Required with subjectId. */
  pepper?: string;
};

/**
 * Blur coordinates ~1 km for discover list (privacy).
 * Prefer deterministic blur (`subjectId` + `pepper`) — random offsets are
 * recoverable by averaging many API responses.
 */
export function blurCoordinates(
  lat: number,
  lon: number,
  opts?: BlurCoordinateOpts,
): { latitude: number; longitude: number } {
  let u1: number;
  let u2: number;
  const subject = opts?.subjectId?.trim();
  const pepper = opts?.pepper?.trim();
  if (subject && pepper) {
    const digest = createHmac('sha256', pepper)
      .update(`discover-blur:${subject}`, 'utf8')
      .digest();
    u1 = digest[0]! / 255;
    u2 = digest[1]! / 255;
  } else {
    u1 = Math.random();
    u2 = Math.random();
  }
  const offsetLat = (u1 - 0.5) * 0.018;
  const offsetLon = (u2 - 0.5) * 0.018;
  return {
    latitude: lat + offsetLat,
    longitude: lon + offsetLon,
  };
}

/** Coarse public distance so exact haversine cannot multilaterate a true point. */
export function bucketDistanceKm(km: number, bucketKm = 0.5): number {
  if (!Number.isFinite(km) || km < 0) return 0;
  const b = bucketKm > 0 ? bucketKm : 0.5;
  return Math.round(km / b) * b;
}
