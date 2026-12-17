import { BadRequestException, NotFoundException } from '@nestjs/common';
import { DataSource } from 'typeorm';
import {
  bookingDaySpan,
  encodeParticipantIsDiving,
  metadataRecordFromBound,
  parseMetaGearItemIds,
  parseParticipantIsDiving,
  type PaymentIntentBoundMetadata,
} from './payment-intent-binding';

export type PaymentIntentPricingInput = {
  /** Authenticated booker — bound into PI metadata (required). */
  userId: string;
  diveCenterId: string;
  /** Optional client estimate — rejected if it disagrees with server price. */
  clientAmount?: number;
  serviceId?: string;
  courseId?: string;
  tripId?: string;
  participantsCount?: number;
  days?: number;
  /** Preferred dates for orphan reclaim metadata (ISO). */
  bookingDate?: string;
  bookingDateEnd?: string;
  needsEquipmentRental?: boolean;
  needsPrivateInstructor?: boolean;
  /** Trip guest diving flags; length should match guests being booked. */
  participantIsDiving?: boolean[];
  /**
   * Concrete `center_gear_items` ids to price into the PaymentIntent.
   * When rental is requested without priced SKUs, card payment is refused.
   */
  gearItemIds?: string[];
  /**
   * Selected roomPrices / yachtPrices row id when the trip has a structured
   * cabin/room catalog. Required for honest trip quotes in that case.
   */
  priceOptionId?: string;
};

/** Normalize client/trip dates to ISO strings suitable for Stripe metadata. */
function toMetaDate(v: unknown): string | undefined {
  if (v === null || v === undefined || v === '') return undefined;
  const d = v instanceof Date ? v : new Date(String(v));
  if (!Number.isFinite(d.getTime())) return undefined;
  return d.toISOString();
}

export type ResolvedBookingPrice = {
  amount: number;
  currency: string;
  kind: 'service' | 'course' | 'trip';
  metadata: Record<string, string>;
};

function num(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null;
  const n = Number(v);
  return Number.isFinite(n) ? n : null;
}

function positivePrice(v: unknown): number | null {
  const n = num(v);
  if (n === null || n <= 0) return null;
  return n;
}

function structuredRoomYachtHasPositivePrice(
  pd: Record<string, unknown>,
): boolean {
  const positive = (v: unknown): boolean => {
    const n = Number(v);
    return Number.isFinite(n) && n > 0;
  };
  for (const key of ['roomPrices', 'yachtPrices'] as const) {
    const arr = pd[key];
    if (!Array.isArray(arr)) continue;
    for (const item of arr) {
      if (!item || typeof item !== 'object' || Array.isArray(item)) continue;
      const row = item as Record<string, unknown>;
      if (
        positive(row.divingPrice) ||
        positive(row.nonDivingPrice) ||
        positive(row.price) ||
        positive(row.amount)
      ) {
        return true;
      }
    }
  }
  return false;
}

/** Find a roomPrices / yachtPrices row by id (trip cabin/room catalog). */
function findTripPriceOption(
  pd: Record<string, unknown>,
  priceOptionId: string,
): Record<string, unknown> | null {
  const want = String(priceOptionId || '').trim();
  if (!want) return null;
  for (const key of ['roomPrices', 'yachtPrices'] as const) {
    const arr = pd[key];
    if (!Array.isArray(arr)) continue;
    for (const item of arr) {
      if (!item || typeof item !== 'object' || Array.isArray(item)) continue;
      const row = item as Record<string, unknown>;
      if (String(row.id ?? '').trim() === want) return row;
    }
  }
  return null;
}

/**
 * Inventory units for a selected cabin/room option (`cabinCount` / `roomCount`).
 * Clients default missing counts to 1 — match that so option capacity is honest.
 * Returns null when no structured option applies (root-priced trips).
 */
export function tripPriceOptionInventory(
  pd: Record<string, unknown>,
  priceOptionId?: string | null,
): { priceOptionId: string; inventory: number } | null {
  const optionId = String(priceOptionId ?? '').trim();
  if (!optionId || !structuredRoomYachtHasPositivePrice(pd)) return null;
  const option = findTripPriceOption(pd, optionId);
  if (!option) {
    throw new BadRequestException(
      'Selected cabin/room option was not found on this trip',
    );
  }
  const raw = num(option.cabinCount) ?? num(option.roomCount) ?? 1;
  const inventory = Math.max(0, Math.floor(raw));
  return { priceOptionId: optionId, inventory };
}

/** How many roster seats already consume this cabin/room option. */
export function countTripParticipantsForPriceOption(
  participants: unknown,
  priceOptionId: string,
): number {
  const want = String(priceOptionId || '').trim();
  if (!want) return 0;
  let list: unknown[] = [];
  if (Array.isArray(participants)) list = participants;
  else if (typeof participants === 'string') {
    try {
      const parsed = JSON.parse(participants);
      if (Array.isArray(parsed)) list = parsed;
    } catch {
      list = [];
    }
  }
  let n = 0;
  for (const p of list) {
    if (!p || typeof p !== 'object' || Array.isArray(p)) continue;
    const row = p as {
      priceOptionId?: unknown;
      price_option_id?: unknown;
    };
    // Count pre-stamped roster seats (camel or snake) toward cabin/room usage.
    const stamped =
      String(row.priceOptionId ?? '').trim() ||
      String(row.price_option_id ?? '').trim();
    if (stamped === want) {
      n += 1;
    }
  }
  return n;
}

/**
 * Refuse when adding `guestsNeeded` would exceed cabinCount/roomCount for the
 * selected option (in addition to trip-level total_spots).
 */
export function assertTripPriceOptionHasCapacity(
  pd: Record<string, unknown>,
  participants: unknown,
  priceOptionId: string | null | undefined,
  guestsNeeded: number,
): void {
  const inv = tripPriceOptionInventory(pd, priceOptionId);
  if (!inv) return;
  const need = Math.max(0, Math.floor(Number(guestsNeeded) || 0));
  if (need < 1) return;
  const used = countTripParticipantsForPriceOption(participants, inv.priceOptionId);
  if (used + need > inv.inventory) {
    throw new BadRequestException(
      `Selected cabin/room is full (need ${need}, ${Math.max(0, inv.inventory - used)} left)`,
    );
  }
}

/**
 * True when trip price_details implies a charge — free join must not soft-hold
 * those seats via direct POST /bookings.
 */
export function tripHasPositiveCatalogPrice(priceDetails: unknown): boolean {
  if (
    !priceDetails ||
    typeof priceDetails !== 'object' ||
    Array.isArray(priceDetails)
  ) {
    return false;
  }
  const pd = priceDetails as Record<string, unknown>;
  const positive = (v: unknown): boolean => {
    const n = Number(v);
    return Number.isFinite(n) && n > 0;
  };
  if (positive(pd.divingPrice) || positive(pd.nonDivingPrice)) return true;
  for (const key of ['roomPrices', 'yachtPrices'] as const) {
    const arr = pd[key];
    if (!Array.isArray(arr)) continue;
    for (const item of arr) {
      if (!item || typeof item !== 'object' || Array.isArray(item)) continue;
      const row = item as Record<string, unknown>;
      if (
        positive(row.divingPrice) ||
        positive(row.nonDivingPrice) ||
        positive(row.price) ||
        positive(row.amount)
      ) {
        return true;
      }
    }
  }
  return false;
}

/**
 * True when additional_expenses includes a positive cost (flight/transfer/etc.).
 * Expense-only trips must use bookTrip — free join must not skip payment.
 */
export function tripHasPositiveAdditionalExpenses(
  additionalExpenses: unknown,
): boolean {
  if (!Array.isArray(additionalExpenses)) return false;
  for (const exp of additionalExpenses) {
    if (!exp || typeof exp !== 'object' || Array.isArray(exp)) continue;
    const cost = Number((exp as { cost?: unknown }).cost);
    if (Number.isFinite(cost) && cost > 0) return true;
  }
  return false;
}

/**
 * Catalog and/or expenses imply a charge — free `joinTrip` must not apply.
 */
export function tripRequiresPayment(
  priceDetails: unknown,
  additionalExpenses?: unknown,
): boolean {
  return (
    tripHasPositiveCatalogPrice(priceDetails) ||
    tripHasPositiveAdditionalExpenses(additionalExpenses)
  );
}

/**
 * Server-authoritative trip booking total (guests + additional expenses).
 * Shared by bookTrip and direct POST /bookings trip soft-holds.
 */
export function quoteTripBookingTotal(
  priceDetails: unknown,
  additionalExpenses: unknown,
  divingFlags: boolean[],
  priceOptionId?: string | null,
): { amount: number; currency: string; priceOptionId?: string } {
  const expensesPositive = tripHasPositiveAdditionalExpenses(additionalExpenses);
  // Expense-only trips may omit price_details (or leave diving units null).
  if (
    !priceDetails ||
    typeof priceDetails !== 'object' ||
    Array.isArray(priceDetails)
  ) {
    if (!expensesPositive) {
      throw new BadRequestException('Trip price is on request');
    }
    return sumTripExpensesOnly(additionalExpenses, divingFlags);
  }
  const pd = priceDetails as Record<string, unknown>;
  const { diveUnit, nonUnit, priceOptionId: boundOptionId } =
    resolveTripGuestUnitPrices(pd, priceOptionId);
  const flags = divingFlags.length ? divingFlags : [true];
  let total = 0;
  for (const isDiving of flags) {
    total += isDiving ? diveUnit : nonUnit;
  }
  const expenses = Array.isArray(additionalExpenses) ? additionalExpenses : [];
  const guestCount = flags.length;
  for (const exp of expenses) {
    if (!exp || typeof exp !== 'object') {
      throw new BadRequestException('Trip additional expense is on request');
    }
    const cost = num((exp as { cost?: unknown }).cost);
    if (cost === null || cost < 0) {
      throw new BadRequestException('Trip additional expense is on request');
    }
    const unit = String(
      (exp as { pricingUnit?: unknown }).pricingUnit ?? 'per_person',
    )
      .trim()
      .toLowerCase();
    const qty =
      unit === 'per_booking' || unit === 'once' || unit === 'per_trip'
        ? 1
        : guestCount;
    total += cost * qty;
  }
  const currency =
    String(pd.currency ?? 'USD').trim().toUpperCase() || 'USD';
  return {
    amount: Math.max(0, total),
    currency,
    ...(boundOptionId ? { priceOptionId: boundOptionId } : {}),
  };
}

/** Expense-only quote when price_details is absent (currency defaults USD). */
function sumTripExpensesOnly(
  additionalExpenses: unknown,
  divingFlags: boolean[],
): { amount: number; currency: string } {
  const flags = divingFlags.length ? divingFlags : [true];
  const guestCount = flags.length;
  const expenses = Array.isArray(additionalExpenses) ? additionalExpenses : [];
  let total = 0;
  let currency = 'USD';
  for (const exp of expenses) {
    if (!exp || typeof exp !== 'object') {
      throw new BadRequestException('Trip additional expense is on request');
    }
    const cost = num((exp as { cost?: unknown }).cost);
    if (cost === null || cost < 0) {
      throw new BadRequestException('Trip additional expense is on request');
    }
    const unit = String(
      (exp as { pricingUnit?: unknown }).pricingUnit ?? 'per_person',
    )
      .trim()
      .toLowerCase();
    const qty =
      unit === 'per_booking' || unit === 'once' || unit === 'per_trip'
        ? 1
        : guestCount;
    total += cost * qty;
    const cur = String((exp as { currency?: unknown }).currency ?? '')
      .trim()
      .toUpperCase();
    if (cur) currency = cur;
  }
  return { amount: Math.max(0, total), currency };
}

/**
 * Resolve per-guest diving / non-diving unit prices.
 * When a room/yacht catalog has positive prices, `priceOptionId` is required.
 */
export function resolveTripGuestUnitPrices(
  pd: Record<string, unknown>,
  priceOptionId?: string | null,
): { diveUnit: number; nonUnit: number; priceOptionId?: string } {
  const optionId = String(priceOptionId ?? '').trim();
  if (structuredRoomYachtHasPositivePrice(pd)) {
    if (!optionId) {
      throw new BadRequestException(
        'Trip has room/yacht prices that cannot be quoted without cabin selection',
      );
    }
    const option = findTripPriceOption(pd, optionId);
    if (!option) {
      throw new BadRequestException(
        'Selected cabin/room option was not found on this trip',
      );
    }
    const diveUnit =
      num(option.divingPrice) ?? num(option.price) ?? num(option.amount);
    const nonUnit = num(option.nonDivingPrice) ?? diveUnit;
    if (
      diveUnit === null ||
      nonUnit === null ||
      !Number.isFinite(diveUnit) ||
      !Number.isFinite(nonUnit) ||
      diveUnit < 0 ||
      nonUnit < 0
    ) {
      throw new BadRequestException(
        'Selected cabin/room option has on-request prices',
      );
    }
    return { diveUnit, nonUnit, priceOptionId: optionId };
  }

  const diveUnit =
    pd.divingPrice === undefined || pd.divingPrice === null
      ? null
      : num(pd.divingPrice);
  const nonUnit =
    pd.nonDivingPrice === undefined || pd.nonDivingPrice === null
      ? null
      : num(pd.nonDivingPrice);
  // Both root units absent → $0 catalog (expense-only trips). Partial null stays on-request.
  if (diveUnit === null && nonUnit === null) {
    return { diveUnit: 0, nonUnit: 0 };
  }
  if (
    diveUnit === null ||
    nonUnit === null ||
    !Number.isFinite(diveUnit) ||
    !Number.isFinite(nonUnit) ||
    diveUnit < 0 ||
    nonUnit < 0
  ) {
    throw new BadRequestException('Trip price is on request');
  }
  return { diveUnit, nonUnit };
}

/**
 * Server-authoritative quote for Stripe PaymentIntents.
 * Client-supplied amounts are never used to create the charge.
 */
export async function resolvePaymentIntentPrice(
  dataSource: DataSource,
  input: PaymentIntentPricingInput,
): Promise<ResolvedBookingPrice> {
  const userId = String(input.userId || '').trim();
  if (!userId) {
    throw new BadRequestException('userId is required for PaymentIntent binding');
  }
  const diveCenterId = String(input.diveCenterId || '').trim();
  if (!diveCenterId) {
    throw new BadRequestException('diveCenterId is required');
  }

  const serviceId = input.serviceId?.trim() || '';
  const courseId = input.courseId?.trim() || '';
  const tripId = input.tripId?.trim() || '';
  const kinds = [serviceId && 'service', courseId && 'course', tripId && 'trip'].filter(
    Boolean,
  );
  if (kinds.length !== 1) {
    throw new BadRequestException(
      'Provide exactly one of serviceId, courseId, or tripId for payment pricing',
    );
  }

  let resolved: ResolvedBookingPrice;
  if (tripId) {
    resolved = await priceTrip(dataSource, diveCenterId, tripId, input);
  } else if (courseId) {
    resolved = await priceCourse(dataSource, diveCenterId, courseId, input);
  } else {
    resolved = await priceService(dataSource, diveCenterId, serviceId, input);
  }

  // Course/service capacity is calendar-day keyed — refuse minting a PI that
  // cannot later attach/reclaim to a concrete day (legacy omit → wrong-day seats).
  if (!tripId && !toMetaDate(input.bookingDate)) {
    throw new BadRequestException(
      'bookingDate is required for course/service card payment',
    );
  }

  resolved = await applyGearRentalToQuote(dataSource, diveCenterId, resolved, input);

  if (!(resolved.amount > 0)) {
    throw new BadRequestException(
      'Quoted price is on request or zero; use pay on site',
    );
  }

  if (input.clientAmount !== undefined && input.clientAmount !== null) {
    const client = Number(input.clientAmount);
    if (Number.isFinite(client)) {
      const serverCents = Math.round(resolved.amount * 100);
      const clientCents = Math.round(client * 100);
      if (serverCents !== clientCents) {
        throw new BadRequestException(
          `Amount mismatch: client=${client.toFixed(2)} server=${resolved.amount.toFixed(2)} ${resolved.currency}`,
        );
      }
    }
  }

  return resolved;
}

/**
 * Price concrete rental SKUs into the PI, or refuse card when rental is
 * requested without a catalog price (honesty: never undercharge gear).
 */
async function applyGearRentalToQuote(
  dataSource: DataSource,
  diveCenterId: string,
  quote: ResolvedBookingPrice,
  input: PaymentIntentPricingInput,
): Promise<ResolvedBookingPrice> {
  const rawIds = Array.isArray(input.gearItemIds) ? input.gearItemIds : [];
  const ids = [
    ...new Set(
      rawIds
        .map((id) => String(id || '').trim())
        .filter((id) => id && id !== 'rental-request'),
    ),
  ].slice(0, 50);
  const wantsRental = input.needsEquipmentRental === true;

  if (ids.length === 0) {
    if (wantsRental) {
      throw new BadRequestException(
        'Equipment rental selected but no priced gear SKUs; use pay on site or select priced gear',
      );
    }
    return quote;
  }

  const rows = await dataSource.query(
    `
    SELECT id, payload, status
    FROM center_gear_items
    WHERE dive_center_id = $1::uuid
      AND id = ANY($2::uuid[])
    `,
    [diveCenterId, ids],
  );
  if (rows.length !== ids.length) {
    throw new BadRequestException(
      'One or more rental gear items were not found for this dive center',
    );
  }

  let gearTotal = 0;
  for (const row of rows) {
    const status = String(row.status ?? '')
      .trim()
      .toLowerCase();
    if (status && status !== 'available' && status !== 'reserved') {
      throw new BadRequestException(
        'One or more rental gear items are unavailable; refresh and retry',
      );
    }
    const payload =
      row.payload && typeof row.payload === 'object'
        ? (row.payload as Record<string, unknown>)
        : {};
    const rawPrice = payload.price ?? payload.rentalPrice ?? payload.rental_price;
    const price = positivePrice(rawPrice);
    if (price === null) {
      throw new BadRequestException(
        'Selected rental gear has no catalog price; use pay on site',
      );
    }
    const gearCur =
      typeof payload.currency === 'string'
        ? payload.currency.trim().toUpperCase()
        : '';
    if (gearCur && gearCur !== quote.currency) {
      throw new BadRequestException(
        `Gear currency ${gearCur} does not match booking currency ${quote.currency}`,
      );
    }
    gearTotal += price;
  }

  // Stripe metadata values max 500 chars — never truncate (would under-hold vs charge).
  const gearItemIdsCsv = ids.join(',');
  if (gearItemIdsCsv.length > 500) {
    throw new BadRequestException(
      'Too many rental gear SKUs for card payment; reduce selection or use pay on site',
    );
  }

  const amount = quote.amount + gearTotal;
  const amountCents = Math.round(amount * 100);
  return {
    ...quote,
    amount,
    metadata: {
      ...quote.metadata,
      amountCents: String(amountCents),
      expectedAmountCents: String(amountCents),
      gearAddOnCents: String(Math.round(gearTotal * 100)),
      gearItemIds: gearItemIdsCsv,
      needsEquipmentRental: 'true',
    },
  };
}

async function priceService(
  dataSource: DataSource,
  diveCenterId: string,
  serviceId: string,
  input: PaymentIntentPricingInput,
): Promise<ResolvedBookingPrice> {
  // Placeholder / free-text service ids have no catalog price.
  if (
    !serviceId ||
    serviceId === 'open_water_request' ||
    serviceId === 'pool_session_request'
  ) {
    throw new BadRequestException(
      'Service has no catalog price; use pay on site',
    );
  }

  const rows = await dataSource.query(
    `
    SELECT *
    FROM center_services
    WHERE id = $1 AND dive_center_id = $2 AND is_active = true
    LIMIT 1
    `,
    [serviceId, diveCenterId],
  );
  if (!rows.length) {
    throw new NotFoundException('Service not found for this dive center');
  }
  const row = rows[0];
  const base = positivePrice(row.base_price_amount);
  if (base === null) {
    throw new BadRequestException('Service price is on request');
  }

  const unit = String(row.pricing_unit ?? 'per_person')
    .trim()
    .toLowerCase();
  const guests = Math.max(1, Math.min(200, Number(input.participantsCount) || 1));
  const days = Math.max(1, Math.min(365, Number(input.days) || 1));

  let total = (() => {
    switch (unit) {
      case 'per_person':
      case 'per_dive':
        return base * guests;
      case 'per_day':
        return base * days;
      case 'per_group':
        return base;
      default:
        return base;
    }
  })();

  // Concrete SKUs imply rental — never stack own-gear discount on top of gear.
  const hasGearSkus = Array.isArray(input.gearItemIds)
    ? input.gearItemIds.some((id) => {
        const s = String(id || '').trim();
        return Boolean(s && s !== 'rental-request');
      })
    : false;
  const needsGear = input.needsEquipmentRental === true || hasGearSkus;
  if (!needsGear) {
    const ownGearPct = num(row.own_gear_discount_percent);
    if (ownGearPct !== null && ownGearPct > 0) {
      total -= total * (ownGearPct / 100);
    }
  }

  const threshold = num(row.group_discount_threshold);
  const groupPct = num(row.group_discount_percent);
  if (
    threshold !== null &&
    groupPct !== null &&
    guests >= threshold &&
    groupPct > 0
  ) {
    total -= total * (groupPct / 100);
  }

  const type = String(row.service_type ?? '')
    .trim()
    .toLowerCase();
  if (type === 'night_dive' || type === 'nightdive' || type.includes('night')) {
    const night = positivePrice(row.night_dive_surcharge_amount);
    if (night !== null) {
      // Per-person / per-dive catalog units apply the night surcharge per guest.
      const nightMult =
        unit === 'per_person' || unit === 'per_dive' ? guests : 1;
      total += night * nightMult;
    }
  }
  if (input.needsPrivateInstructor === true) {
    const priv = positivePrice(row.private_instructor_surcharge_amount);
    if (priv !== null) {
      // Align with night-dive: per-person / per-dive units apply surcharge per guest.
      const privMult =
        unit === 'per_person' || unit === 'per_dive' ? guests : 1;
      total += priv * privMult;
    }
  }

  total = Math.max(0, total);
  const currency = String(row.currency ?? 'USD').trim().toUpperCase() || 'USD';
  const amountCents = Math.round(total * 100);
  const bookingDate = toMetaDate(input.bookingDate);
  const bookingDateEnd = toMetaDate(input.bookingDateEnd);
  const bound: PaymentIntentBoundMetadata = {
    userId: String(input.userId).trim(),
    diveCenterId,
    pricingKind: 'service',
    serviceId,
    guests,
    days,
    amountCents,
    currency,
    needsEquipmentRental: needsGear,
    needsPrivateInstructor: input.needsPrivateInstructor === true,
    ...(bookingDate ? { bookingDate } : {}),
    ...(bookingDateEnd ? { bookingDateEnd } : {}),
  };

  return {
    amount: total,
    currency,
    kind: 'service',
    metadata: metadataRecordFromBound(bound),
  };
}

async function priceCourse(
  dataSource: DataSource,
  diveCenterId: string,
  courseId: string,
  input: PaymentIntentPricingInput,
): Promise<ResolvedBookingPrice> {
  const rows = await dataSource.query(
    `
    SELECT id, dive_center_id, price_amount, currency
    FROM courses
    WHERE id = $1::uuid
      AND dive_center_id = $2::uuid
    LIMIT 1
    `,
    [courseId, diveCenterId],
  );
  if (!rows.length) {
    // Distinguish missing vs wrong-center for clearer client errors.
    const any = await dataSource.query(
      `SELECT dive_center_id FROM courses WHERE id = $1::uuid LIMIT 1`,
      [courseId],
    );
    if (!any.length) {
      throw new NotFoundException('Course not found');
    }
    throw new BadRequestException('Course does not belong to this dive center');
  }
  const row = rows[0];

  // Server + clients: courses.price_amount is per person (no pricing_unit column).
  const unitPrice = positivePrice(row.price_amount);
  if (unitPrice === null) {
    throw new BadRequestException('Course price is on request');
  }
  const currency = String(row.currency ?? 'USD').trim().toUpperCase() || 'USD';
  const guests = Math.max(1, Math.min(200, Number(input.participantsCount) || 1));
  const days = Math.max(1, Math.min(365, Number(input.days) || 1));
  const amount = unitPrice * guests;
  const amountCents = Math.round(amount * 100);
  const bookingDate = toMetaDate(input.bookingDate);
  const bookingDateEnd = toMetaDate(input.bookingDateEnd);
  const bound: PaymentIntentBoundMetadata = {
    userId: String(input.userId).trim(),
    diveCenterId,
    pricingKind: 'course',
    courseId,
    guests,
    days,
    amountCents,
    currency,
    ...(bookingDate ? { bookingDate } : {}),
    ...(bookingDateEnd ? { bookingDateEnd } : {}),
  };

  return {
    amount,
    currency,
    kind: 'course',
    metadata: metadataRecordFromBound(bound),
  };
}

async function priceTrip(
  dataSource: DataSource,
  diveCenterId: string,
  tripId: string,
  input: PaymentIntentPricingInput,
): Promise<ResolvedBookingPrice> {
  const rows = await dataSource.query(
    `
    SELECT id, organizer_id, organizer_type, price_details, additional_expenses,
           start_date, end_date, total_spots, booked_spots, participants
    FROM trips
    WHERE id = $1
    LIMIT 1
    `,
    [tripId],
  );
  if (!rows.length) {
    throw new NotFoundException('Trip not found');
  }
  const row = rows[0];
  if (String(row.organizer_type || '') !== 'dive_center') {
    throw new BadRequestException(
      'Card payment is only available for dive center trips',
    );
  }
  if (String(row.organizer_id || '') !== diveCenterId) {
    throw new BadRequestException('Trip organizer does not match diveCenterId');
  }

  const pd =
    row.price_details && typeof row.price_details === 'object'
      ? (row.price_details as Record<string, unknown>)
      : {};
  // Root units or selected room/yacht option (required when catalog exists).
  const { diveUnit, nonUnit, priceOptionId: boundOptionId } =
    resolveTripGuestUnitPrices(pd, input.priceOptionId);

  const flags = Array.isArray(input.participantIsDiving)
    ? input.participantIsDiving.map((v) => v !== false)
    : null;
  const guests = flags?.length
    ? flags.length
    : Math.max(1, Math.min(200, Number(input.participantsCount) || 1));
  const divingFlags =
    flags && flags.length
      ? flags
      : Array.from({ length: guests }, () => true);

  // Reject PI create when the trip cannot seat these guests (avoids overbook + stranded capture).
  const totalSpots = Number(row.total_spots);
  const bookedSpots = Number(row.booked_spots) || 0;
  if (
    Number.isFinite(totalSpots) &&
    totalSpots >= 0 &&
    bookedSpots + divingFlags.length > totalSpots
  ) {
    throw new BadRequestException(
      `Trip is full (need ${divingFlags.length} seats, ${Math.max(0, totalSpots - bookedSpots)} left)`,
    );
  }
  // Cabin/room inventory is separate from trip seats — enforce when option selected.
  assertTripPriceOptionHasCapacity(
    pd,
    row.participants,
    boundOptionId,
    divingFlags.length,
  );

  let total = 0;
  for (const isDiving of divingFlags) {
    total += isDiving ? diveUnit : nonUnit;
  }

  // Product intent (CreateTrip / booking UIs / expense types flight|transfer|
  // nutrition): unit costs are per guest — same as divingPrice — not once per
  // booking. Optional pricingUnit 'per_booking'|'once' keeps rare group fees.
  const expenses = Array.isArray(row.additional_expenses)
    ? row.additional_expenses
    : [];
  const guestCount = divingFlags.length;
  for (const exp of expenses) {
    if (!exp || typeof exp !== 'object') {
      throw new BadRequestException('Trip additional expense is on request');
    }
    const cost = num((exp as { cost?: unknown }).cost);
    if (cost === null || cost < 0) {
      throw new BadRequestException('Trip additional expense is on request');
    }
    const unit = String(
      (exp as { pricingUnit?: unknown }).pricingUnit ?? 'per_person',
    )
      .trim()
      .toLowerCase();
    const qty =
      unit === 'per_booking' || unit === 'once' || unit === 'per_trip'
        ? 1
        : guestCount;
    total += cost * qty;
  }

  const currency =
    String(pd.currency ?? 'USD').trim().toUpperCase() || 'USD';
  const amount = Math.max(0, total);
  const amountCents = Math.round(amount * 100);
  const tripDays = bookingDaySpan(
    row.start_date ?? new Date(),
    row.end_date ?? row.start_date,
  );
  // Prefer client dates; fall back to trip schedule so reclaim never needs provisional "today".
  const bookingDate =
    toMetaDate(input.bookingDate) ?? toMetaDate(row.start_date);
  const bookingDateEnd =
    toMetaDate(input.bookingDateEnd) ??
    toMetaDate(row.end_date) ??
    bookingDate;
  const bound: PaymentIntentBoundMetadata = {
    userId: String(input.userId).trim(),
    diveCenterId,
    pricingKind: 'trip',
    tripId,
    guests: divingFlags.length,
    days: tripDays,
    amountCents,
    currency,
    participantIsDiving: encodeParticipantIsDiving(divingFlags),
    ...(boundOptionId ? { priceOptionId: boundOptionId } : {}),
    ...(bookingDate ? { bookingDate } : {}),
    ...(bookingDateEnd ? { bookingDateEnd } : {}),
  };

  return {
    amount,
    currency,
    kind: 'trip',
    metadata: metadataRecordFromBound(bound),
  };
}

/**
 * Sum catalog rental prices for concrete gear SKUs (on-site soft-hold honesty).
 * Unpriced / missing SKUs are skipped (caller may still refuse hold separately).
 */
export async function sumPricedGearCatalogTotal(
  dataSource: DataSource,
  diveCenterId: string,
  gearItemIds: string[],
): Promise<{ amount: number; currency: string | null }> {
  const ids = [
    ...new Set(
      gearItemIds
        .map((id) => String(id || '').trim())
        .filter((id) => id && id !== 'rental-request'),
    ),
  ].slice(0, 50);
  if (!ids.length) {
    return { amount: 0, currency: null };
  }
  const rows = await dataSource.query(
    `
    SELECT id, payload
    FROM center_gear_items
    WHERE dive_center_id = $1::uuid
      AND id = ANY($2::uuid[])
    `,
    [diveCenterId, ids],
  );
  let total = 0;
  let currency: string | null = null;
  for (const row of rows) {
    const payload =
      row.payload && typeof row.payload === 'object'
        ? (row.payload as Record<string, unknown>)
        : {};
    const rawPrice =
      payload.price ?? payload.rentalPrice ?? payload.rental_price;
    const price = positivePrice(rawPrice);
    if (price === null) continue;
    total += price;
    const gearCur =
      typeof payload.currency === 'string'
        ? payload.currency.trim().toUpperCase()
        : '';
    if (gearCur) currency = currency ?? gearCur;
  }
  return { amount: total, currency };
}

/**
 * Settle-time TOCTOU check: re-quote trip/course/service (+ gear) against the
 * live catalog using PaymentIntent metadata. Callers should refund on throw.
 *
 * Covered: service base/discounts/surcharges, course per-person, trip units
 * (incl. cabin/room option + expenses), and priced gear SKUs.
 * Not covered: ad-hoc manual_verified_price notes (ops overrides).
 */
export async function assertLiveCatalogPriceMatchesIntent(
  dataSource: DataSource,
  metadata: Record<string, string> | null | undefined,
  paidAmountCents: number,
  paidCurrency: string,
): Promise<void> {
  const meta = metadata ?? {};
  const userId = String(meta.userId ?? '').trim();
  const diveCenterId = String(meta.diveCenterId ?? '').trim();
  if (!userId || !diveCenterId) {
    throw new BadRequestException(
      'PaymentIntent metadata missing userId/diveCenterId for live catalog re-quote',
    );
  }
  const guests = Number(meta.guests ?? meta.participantsCount ?? NaN);
  const days = Number(meta.days ?? NaN);
  if (!Number.isFinite(guests) || guests < 1) {
    throw new BadRequestException(
      'PaymentIntent metadata missing guests for live catalog re-quote',
    );
  }
  const gearItemIds = parseMetaGearItemIds(meta);
  const participantIsDiving = parseParticipantIsDiving(meta.participantIsDiving);
  if (
    String(meta.tripId ?? '').trim() &&
    String(meta.participantIsDiving ?? '').trim() &&
    !participantIsDiving
  ) {
    throw new BadRequestException(
      'PaymentIntent participantIsDiving metadata is invalid',
    );
  }

  const input: PaymentIntentPricingInput = {
    userId,
    diveCenterId,
    serviceId: String(meta.serviceId ?? '').trim() || undefined,
    courseId: String(meta.courseId ?? '').trim() || undefined,
    tripId: String(meta.tripId ?? '').trim() || undefined,
    participantsCount: Math.floor(guests),
    days: Number.isFinite(days) && days >= 1 ? Math.floor(days) : undefined,
    bookingDate: String(meta.bookingDate ?? '').trim() || undefined,
    bookingDateEnd: String(meta.bookingDateEnd ?? '').trim() || undefined,
    needsEquipmentRental:
      meta.needsEquipmentRental === 'true'
        ? true
        : meta.needsEquipmentRental === 'false'
          ? false
          : undefined,
    needsPrivateInstructor:
      meta.needsPrivateInstructor === 'true'
        ? true
        : meta.needsPrivateInstructor === 'false'
          ? false
          : undefined,
    participantIsDiving,
    gearItemIds: gearItemIds.length ? gearItemIds : undefined,
    priceOptionId: String(meta.priceOptionId ?? '').trim() || undefined,
  };

  const live = await resolvePaymentIntentPrice(dataSource, input);
  const liveCents = Math.round(live.amount * 100);
  const paidCur = String(paidCurrency || '')
    .trim()
    .toUpperCase();
  const liveCur = String(live.currency || '')
    .trim()
    .toUpperCase();
  if (
    !Number.isFinite(paidAmountCents) ||
    paidAmountCents !== liveCents ||
    !paidCur ||
    paidCur !== liveCur
  ) {
    throw new BadRequestException(
      `Live catalog price mismatch: paid=${paidAmountCents} ${paidCur} live=${liveCents} ${liveCur}`,
    );
  }
}
