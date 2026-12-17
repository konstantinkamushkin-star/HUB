import { BadRequestException } from '@nestjs/common';

/**
 * Booking-context fields bound into Stripe PaymentIntent.metadata at create time,
 * then re-checked when attaching a PI to a booking and on payment_intent.succeeded.
 */
export type PaymentIntentBoundMetadata = {
  userId: string;
  diveCenterId: string;
  pricingKind: 'service' | 'course' | 'trip';
  serviceId?: string;
  courseId?: string;
  tripId?: string;
  guests: number;
  days: number;
  amountCents: number;
  currency: string;
  needsEquipmentRental?: boolean;
  needsPrivateInstructor?: boolean;
  /**
   * Trip diving mix bound at PI create: "1,0,1" (1=diving, 0=non-diving).
   * Length must match guests; verified on attach / markPaid.
   */
  participantIsDiving?: string;
  /** Comma-separated center_gear_items UUIDs priced into the PI. */
  gearItemIds?: string;
  /** Selected roomPrices / yachtPrices row id for structured trip catalogs. */
  priceOptionId?: string;
  /** ISO date/datetime for orphan reclaim (avoids provisional "today"). */
  bookingDate?: string;
  bookingDateEnd?: string;
};

export type BookingPaymentAttachContext = {
  userId: string;
  diveCenterId: string;
  serviceId: string;
  participantsCount?: number | null;
  participants?: unknown;
  date: string | Date;
  dateEnd?: string | Date | null;
  equipmentRental?: Record<string, unknown> | null;
  /** Concrete rental SKUs on the booking (compared to PI gearItemIds). */
  gearRental?: unknown;
  /** Structured private-instructor flag (legacy rows may only have notes). */
  instructorPreferences?: Record<string, unknown> | null;
  notes?: string | null;
  /**
   * Trip cabin/room option claimed on the booking (participants / notes / DTO).
   * Compared to PI metadata.priceOptionId — both empty is OK for non-catalog trips.
   */
  priceOptionId?: string | null;
};

const GEAR_ITEM_UUID =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

/** Encode diving flags for Stripe metadata (compact, order-preserving). */
export function encodeParticipantIsDiving(flags: boolean[]): string {
  return flags.map((f) => (f ? '1' : '0')).join(',');
}

/** Parse "1,0,1" metadata back to booleans; invalid tokens → undefined. */
export function parseParticipantIsDiving(
  raw: string | undefined,
): boolean[] | undefined {
  const s = String(raw ?? '').trim();
  if (!s) return undefined;
  const parts = s.split(',').map((p) => p.trim());
  if (!parts.length || parts.some((p) => p !== '0' && p !== '1')) {
    return undefined;
  }
  return parts.map((p) => p === '1');
}

/** Derive diving flags from booking participants JSON (default diving=true). */
export function deriveParticipantIsDiving(participants: unknown): boolean[] | undefined {
  if (!Array.isArray(participants) || participants.length < 1) {
    return undefined;
  }
  return participants.map((p) => {
    if (!p || typeof p !== 'object') return true;
    return (p as { isDiving?: unknown }).isDiving !== false;
  });
}

/** Sorted unique gear SKU ids from PI metadata CSV. */
export function parseMetaGearItemIds(
  metadata: Record<string, string> | null | undefined,
): string[] {
  const raw = String(metadata?.gearItemIds ?? '').trim();
  if (!raw) return [];
  const ids = raw
    .split(',')
    .map((s) => s.trim())
    .filter((id) => GEAR_ITEM_UUID.test(id));
  return [...new Set(ids)].sort();
}

/**
 * Cabin/room option id from booking attach context (explicit field, notes, or
 * first participant stamp). Empty string when none.
 */
export function deriveBookingPriceOptionId(ctx: {
  priceOptionId?: string | null;
  notes?: string | null;
  participants?: unknown;
}): string {
  const explicit = String(ctx.priceOptionId ?? '').trim();
  if (explicit) return explicit;
  const noteMatch = String(ctx.notes ?? '').match(
    /(?:^|\n)price_option_id=([^\s\n]+)/,
  );
  if (noteMatch?.[1]) {
    const fromNotes = String(noteMatch[1]).trim();
    if (fromNotes) return fromNotes;
  }
  if (Array.isArray(ctx.participants) && ctx.participants.length > 0) {
    const first = ctx.participants[0];
    if (first && typeof first === 'object' && !Array.isArray(first)) {
      const row = first as {
        priceOptionId?: unknown;
        price_option_id?: unknown;
      };
      const stamped =
        String(row.priceOptionId ?? '').trim() ||
        String(row.price_option_id ?? '').trim();
      if (stamped) return stamped;
    }
  }
  return '';
}

/**
 * Coerce gear_rental payloads that arrived as JSON text (legacy rows / drivers).
 */
function coerceGearRentalArray(gearRental: unknown): unknown[] {
  if (Array.isArray(gearRental)) return gearRental;
  if (typeof gearRental === 'string') {
    const trimmed = gearRental.trim();
    if (!trimmed) return [];
    try {
      const parsed: unknown = JSON.parse(trimmed);
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  }
  return [];
}

/** Sorted unique gear SKU ids from booking gear_rental JSON. */
export function extractGearItemIdsFromRental(gearRental: unknown): string[] {
  const rows = coerceGearRentalArray(gearRental);
  const ids: string[] = [];
  for (const entry of rows) {
    if (!entry || typeof entry !== 'object') continue;
    const raw =
      (entry as Record<string, unknown>).gearItemId ??
      (entry as Record<string, unknown>).gear_item_id ??
      (entry as Record<string, unknown>).id;
    const id = String(raw ?? '').trim();
    if (!id || id === 'rental-request') continue;
    if (!GEAR_ITEM_UUID.test(id)) continue;
    ids.push(id);
  }
  return [...new Set(ids)].sort();
}

/** Calendar-day span matching Android BookingWizard daySpan (UTC dates). */
export function bookingDaySpan(
  date: string | Date,
  dateEnd?: string | Date | null,
): number {
  const start = toUtcDateOnly(date);
  if (!start) return 1;
  const endRaw = dateEnd ?? date;
  const end = toUtcDateOnly(endRaw) ?? start;
  const ms = end.getTime() - start.getTime();
  const days = Math.round(ms / 86_400_000);
  return Math.max(1, days);
}

export function toUtcDateOnly(v: string | Date): Date | null {
  const d = v instanceof Date ? v : new Date(v);
  if (!Number.isFinite(d.getTime())) return null;
  return new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
}

/** YYYY-MM-DD UTC calendar key for absolute bookingDate equality checks. */
export function utcDayKey(v: string | Date | null | undefined): string | null {
  if (v == null || v === '') return null;
  const d = toUtcDateOnly(v);
  if (!d) return null;
  return d.toISOString().slice(0, 10);
}

export function resolveBookingGuests(ctx: {
  participantsCount?: number | null;
  participants?: unknown;
}): number {
  const fromArray =
    Array.isArray(ctx.participants) && ctx.participants.length >= 1
      ? Math.min(200, ctx.participants.length)
      : null;
  const rawCount = Number(ctx.participantsCount);
  const fromCount =
    Number.isFinite(rawCount) && rawCount >= 1
      ? Math.min(200, Math.floor(rawCount))
      : null;

  // Count may exceed named participants (unnamed guests). A longer array than
  // the stated count must not win capacity/pricing under a smaller count.
  if (fromCount !== null && fromArray !== null && fromArray > fromCount) {
    throw new BadRequestException(
      `participants length (${fromArray}) exceeds participantsCount (${fromCount})`,
    );
  }
  if (fromCount !== null) return fromCount;
  if (fromArray !== null) return fromArray;
  return 1;
}

function hasConcreteGearSkus(ctx: {
  gearRental?: unknown;
  gearItemIds?: string[];
}): boolean {
  const fromIds = Array.isArray(ctx.gearItemIds)
    ? ctx.gearItemIds
        .map((id) => String(id || '').trim())
        .filter((id) => id && id !== 'rental-request' && GEAR_ITEM_UUID.test(id))
    : [];
  if (fromIds.length) return true;
  if (!Array.isArray(ctx.gearRental)) return false;
  return ctx.gearRental.some((g) => {
    if (!g || typeof g !== 'object') return false;
    const id = String(
      (g as { gearItemId?: unknown; gear_item_id?: unknown }).gearItemId ??
        (g as { gear_item_id?: unknown }).gear_item_id ??
        '',
    ).trim();
    return Boolean(id && id !== 'rental-request' && GEAR_ITEM_UUID.test(id));
  });
}

/**
 * Structured equipmentRental.required wins when true; concrete SKUs imply rental
 * (blocks own-gear discount undercharge); then explicit false; then notes.
 */
export function deriveNeedsEquipmentRental(ctx: {
  equipmentRental?: Record<string, unknown> | null;
  notes?: string | null;
  gearRental?: unknown;
  gearItemIds?: string[];
}): boolean | undefined {
  const er = ctx.equipmentRental;
  if (er && typeof er === 'object' && er.required === true) {
    return true;
  }
  if (hasConcreteGearSkus(ctx)) return true;
  if (er && typeof er === 'object' && er.required === false) {
    return false;
  }
  const notes = String(ctx.notes ?? '');
  if (/Equipment rental:\s*required/i.test(notes)) return true;
  if (/Equipment rental:\s*not required/i.test(notes)) return false;
  return undefined;
}

/** Structured instructorPreferences.privateInstructor, then notes fallback. */
export function deriveNeedsPrivateInstructor(ctx: {
  instructorPreferences?: Record<string, unknown> | null;
  notes?: string | null;
}): boolean | undefined {
  const prefs = ctx.instructorPreferences;
  if (prefs && typeof prefs === 'object') {
    const flag =
      (prefs as { privateInstructor?: unknown }).privateInstructor ??
      (prefs as { private_instructor?: unknown }).private_instructor;
    if (typeof flag === 'boolean') return flag;
  }
  const notes = String(ctx.notes ?? '');
  if (/Private instructor:\s*requested/i.test(notes)) return true;
  if (notes.length > 0 && !/Private instructor:/i.test(notes)) return false;
  return undefined;
}

export function metadataRecordFromBound(
  bound: PaymentIntentBoundMetadata,
): Record<string, string> {
  const meta: Record<string, string> = {
    userId: bound.userId,
    diveCenterId: bound.diveCenterId,
    pricingKind: bound.pricingKind,
    guests: String(bound.guests),
    days: String(bound.days),
    amountCents: String(bound.amountCents),
    // Alias kept for older assert paths / dashboards.
    expectedAmountCents: String(bound.amountCents),
    currency: bound.currency.trim().toUpperCase(),
  };
  if (bound.serviceId) meta.serviceId = bound.serviceId;
  if (bound.courseId) meta.courseId = bound.courseId;
  if (bound.tripId) meta.tripId = bound.tripId;
  if (bound.needsEquipmentRental !== undefined) {
    meta.needsEquipmentRental = bound.needsEquipmentRental ? 'true' : 'false';
  }
  if (bound.needsPrivateInstructor !== undefined) {
    meta.needsPrivateInstructor = bound.needsPrivateInstructor ? 'true' : 'false';
  }
  if (bound.participantIsDiving) {
    if (bound.participantIsDiving.length > 500) {
      throw new BadRequestException(
        'participantIsDiving metadata exceeds Stripe 500-char limit',
      );
    }
    meta.participantIsDiving = bound.participantIsDiving;
  }
  if (bound.gearItemIds) {
    if (bound.gearItemIds.length > 500) {
      throw new BadRequestException(
        'Too many rental gear SKUs for card payment; reduce selection or use pay on site',
      );
    }
    meta.gearItemIds = bound.gearItemIds;
  }
  if (bound.priceOptionId) {
    const opt = String(bound.priceOptionId).trim();
    if (opt.length > 120) {
      throw new BadRequestException(
        'priceOptionId exceeds Stripe metadata limit',
      );
    }
    meta.priceOptionId = opt;
  }
  if (bound.bookingDate) meta.bookingDate = bound.bookingDate;
  if (bound.bookingDateEnd) meta.bookingDateEnd = bound.bookingDateEnd;
  return meta;
}

function metaFlag(raw: string | undefined): boolean | undefined {
  if (raw === undefined || raw === '') return undefined;
  if (raw === 'true') return true;
  if (raw === 'false') return false;
  return undefined;
}

/**
 * Ensure PaymentIntent.metadata matches the booking row / create context.
 * Rejects missing binding fields and any mismatch (blocks cheap-PI reuse).
 */
export function assertPaymentIntentMetadataMatchesBooking(
  metadata: Record<string, string> | null | undefined,
  intentAmountCents: number,
  intentCurrency: string,
  ctx: BookingPaymentAttachContext,
): void {
  const meta = metadata ?? {};
  const userId = String(meta.userId ?? '').trim();
  const diveCenterId = String(meta.diveCenterId ?? '').trim();
  const amountCents = Number(
    meta.amountCents ?? meta.expectedAmountCents ?? NaN,
  );
  const currency = String(meta.currency ?? '')
    .trim()
    .toUpperCase();
  const guests = Number(meta.guests ?? meta.participantsCount ?? NaN);
  const days = Number(meta.days ?? NaN);
  const serviceId = String(meta.serviceId ?? '').trim();
  const courseId = String(meta.courseId ?? '').trim();
  const tripId = String(meta.tripId ?? '').trim();

  if (!userId || !diveCenterId || !currency || !Number.isFinite(amountCents)) {
    throw new BadRequestException(
      'PaymentIntent is missing required booking-binding metadata',
    );
  }
  if (![serviceId, courseId, tripId].filter(Boolean).length) {
    throw new BadRequestException(
      'PaymentIntent metadata missing serviceId/courseId/tripId',
    );
  }
  if (!Number.isFinite(guests) || guests < 1) {
    throw new BadRequestException(
      'PaymentIntent metadata missing guests',
    );
  }
  if (!Number.isFinite(days) || days < 1) {
    throw new BadRequestException('PaymentIntent metadata missing days');
  }

  if (userId !== ctx.userId) {
    throw new BadRequestException(
      'PaymentIntent user does not match booking',
    );
  }
  if (diveCenterId !== ctx.diveCenterId) {
    throw new BadRequestException(
      'PaymentIntent dive center does not match booking',
    );
  }

  const bookingServiceId = String(ctx.serviceId ?? '').trim();
  if (tripId) {
    const expected = `trip:${tripId}`;
    if (bookingServiceId !== expected && bookingServiceId !== tripId) {
      throw new BadRequestException(
        'PaymentIntent trip does not match booking',
      );
    }
  } else if (courseId) {
    if (bookingServiceId !== courseId) {
      throw new BadRequestException(
        'PaymentIntent course does not match booking',
      );
    }
  } else if (serviceId) {
    if (bookingServiceId !== serviceId) {
      throw new BadRequestException(
        'PaymentIntent service does not match booking',
      );
    }
  }

  const ctxGuests = resolveBookingGuests(ctx);
  if (guests !== ctxGuests) {
    throw new BadRequestException(
      `PaymentIntent guests (${guests}) do not match booking (${ctxGuests})`,
    );
  }

  const ctxDays = bookingDaySpan(ctx.date, ctx.dateEnd);
  if (days !== ctxDays) {
    throw new BadRequestException(
      `PaymentIntent days (${days}) do not match booking (${ctxDays})`,
    );
  }

  // Absolute calendar day (not only span): PI priced for Monday must not attach
  // to a sold-out Saturday with the same day count. Fail closed when metadata
  // omits bookingDate for capacity-limited course/service (legacy PIs cannot
  // attach to an arbitrary day with only a matching day span).
  const metaStartKey = utcDayKey(meta.bookingDate);
  const ctxStartKey = utcDayKey(ctx.date);
  if (!tripId) {
    if (!metaStartKey) {
      throw new BadRequestException(
        'PaymentIntent is missing bookingDate metadata; create a new PaymentIntent',
      );
    }
    if (!ctxStartKey || metaStartKey !== ctxStartKey) {
      throw new BadRequestException(
        'PaymentIntent bookingDate does not match booking date',
      );
    }
  } else if (metaStartKey) {
    if (!ctxStartKey || metaStartKey !== ctxStartKey) {
      throw new BadRequestException(
        'PaymentIntent bookingDate does not match booking date',
      );
    }
  }
  const metaEndKey = utcDayKey(meta.bookingDateEnd);
  if (metaEndKey) {
    const ctxEndKey = utcDayKey(ctx.dateEnd ?? ctx.date);
    if (!ctxEndKey || metaEndKey !== ctxEndKey) {
      throw new BadRequestException(
        'PaymentIntent bookingDateEnd does not match booking dateEnd',
      );
    }
  } else if (!tripId && days > 1) {
    throw new BadRequestException(
      'PaymentIntent is missing bookingDateEnd metadata; create a new PaymentIntent',
    );
  }

  if (amountCents !== intentAmountCents) {
    throw new BadRequestException(
      'PaymentIntent amount does not match server quote metadata',
    );
  }
  const intentCur = String(intentCurrency || '')
    .trim()
    .toUpperCase();
  if (currency !== intentCur) {
    throw new BadRequestException(
      'PaymentIntent currency does not match metadata',
    );
  }

  const metaGear = metaFlag(meta.needsEquipmentRental);
  const ctxGear = deriveNeedsEquipmentRental(ctx);
  if (metaGear !== undefined && ctxGear !== undefined && metaGear !== ctxGear) {
    throw new BadRequestException(
      'PaymentIntent equipment-rental flag does not match booking',
    );
  }

  const metaPriv = metaFlag(meta.needsPrivateInstructor);
  const ctxPriv = deriveNeedsPrivateInstructor(ctx);
  if (
    metaPriv !== undefined &&
    ctxPriv !== undefined &&
    metaPriv !== ctxPriv
  ) {
    throw new BadRequestException(
      'PaymentIntent private-instructor flag does not match booking',
    );
  }

  // Trip diving mix: cheap non-diving PI must not fund a diving roster.
  // Require bound flags — legacy trip PIs without participantIsDiving cannot attach.
  // Empty booking participants must not skip the mix compare (orphan skeletons).
  if (tripId) {
    const metaDiving = parseParticipantIsDiving(meta.participantIsDiving);
    if (!metaDiving) {
      throw new BadRequestException(
        'PaymentIntent is missing participantIsDiving metadata; create a new PaymentIntent',
      );
    }
    const ctxDiving = deriveParticipantIsDiving(ctx.participants);
    if (!ctxDiving) {
      throw new BadRequestException(
        'Booking participants required to verify trip PaymentIntent diving mix',
      );
    }
    if (
      metaDiving.length !== ctxDiving.length ||
      metaDiving.some((d, i) => d !== ctxDiving[i])
    ) {
      throw new BadRequestException(
        'PaymentIntent diving mix does not match booking participants',
      );
    }
  }

  // Priced gear SKUs must match the booking hold list (blocks free soft-hold).
  const metaGearIds = parseMetaGearItemIds(meta);
  const ctxGearIds = extractGearItemIdsFromRental(ctx.gearRental);
  if (
    metaGearIds.length !== ctxGearIds.length ||
    metaGearIds.some((id, i) => id !== ctxGearIds[i])
  ) {
    throw new BadRequestException(
      'PaymentIntent gear items do not match booking rental selection',
    );
  }

  // Trip cabin/room: cheap PI option must not fund an expensive inventory claim.
  // Both empty is OK (trips without structured room/yacht catalog).
  if (tripId) {
    const metaOption = String(meta.priceOptionId ?? '').trim();
    const ctxOption = deriveBookingPriceOptionId(ctx);
    if (metaOption !== ctxOption) {
      throw new BadRequestException(
        'PaymentIntent price option does not match booking cabin/room selection',
      );
    }
  }
}
