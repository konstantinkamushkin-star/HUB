import {
  assertPaymentIntentMetadataMatchesBooking,
  deriveBookingPriceOptionId,
  deriveNeedsEquipmentRental,
  deriveNeedsPrivateInstructor,
  encodeParticipantIsDiving,
  extractGearItemIdsFromRental,
  metadataRecordFromBound,
  type BookingPaymentAttachContext,
  type PaymentIntentBoundMetadata,
} from './payment-intent-binding';

describe('payment-intent-binding priceOptionId', () => {
  const baseBound: PaymentIntentBoundMetadata = {
    userId: 'u1',
    diveCenterId: 'dc1',
    pricingKind: 'trip',
    tripId: 't1',
    guests: 2,
    days: 1,
    amountCents: 10000,
    currency: 'USD',
    participantIsDiving: encodeParticipantIsDiving([true, true]),
    priceOptionId: 'cheap-cabin',
  };

  const baseCtx: BookingPaymentAttachContext = {
    userId: 'u1',
    diveCenterId: 'dc1',
    serviceId: 'trip:t1',
    participantsCount: 2,
    participants: [
      { isDiving: true, priceOptionId: 'cheap-cabin' },
      { isDiving: true, priceOptionId: 'cheap-cabin' },
    ],
    date: '2026-06-01',
    dateEnd: '2026-06-01',
    priceOptionId: 'cheap-cabin',
  };

  it('deriveBookingPriceOptionId prefers explicit then notes then participant', () => {
    expect(
      deriveBookingPriceOptionId({
        priceOptionId: 'a',
        notes: 'price_option_id=b',
        participants: [{ priceOptionId: 'c' }],
      }),
    ).toBe('a');
    expect(
      deriveBookingPriceOptionId({
        notes: 'hello\nprice_option_id=from-notes\n',
      }),
    ).toBe('from-notes');
    expect(
      deriveBookingPriceOptionId({
        participants: [{ price_option_id: 'snake' }],
      }),
    ).toBe('snake');
  });

  it('accepts matching trip priceOptionId', () => {
    const meta = metadataRecordFromBound(baseBound);
    expect(() =>
      assertPaymentIntentMetadataMatchesBooking(meta, 10000, 'usd', baseCtx),
    ).not.toThrow();
  });

  it('rejects cheap PI funding expensive cabin claim', () => {
    const meta = metadataRecordFromBound(baseBound);
    expect(() =>
      assertPaymentIntentMetadataMatchesBooking(meta, 10000, 'usd', {
        ...baseCtx,
        priceOptionId: 'expensive-suite',
        participants: [
          { isDiving: true, priceOptionId: 'expensive-suite' },
          { isDiving: true, priceOptionId: 'expensive-suite' },
        ],
      }),
    ).toThrow(/price option/);
  });

  it('accepts both-empty priceOptionId for non-catalog trips', () => {
    const bound: PaymentIntentBoundMetadata = {
      ...baseBound,
      priceOptionId: undefined,
    };
    const meta = metadataRecordFromBound(bound);
    expect(meta.priceOptionId).toBeUndefined();
    expect(() =>
      assertPaymentIntentMetadataMatchesBooking(meta, 10000, 'usd', {
        ...baseCtx,
        priceOptionId: undefined,
        participants: [{ isDiving: true }, { isDiving: true }],
      }),
    ).not.toThrow();
  });

  it('rejects same day-span on a different absolute bookingDate', () => {
    const bound: PaymentIntentBoundMetadata = {
      ...baseBound,
      bookingDate: '2026-06-01',
      bookingDateEnd: '2026-06-01',
    };
    const meta = metadataRecordFromBound(bound);
    expect(() =>
      assertPaymentIntentMetadataMatchesBooking(meta, 10000, 'usd', {
        ...baseCtx,
        date: '2026-06-08',
        dateEnd: '2026-06-08',
      }),
    ).toThrow(/bookingDate/);
  });

  it('accepts matching absolute bookingDate', () => {
    const bound: PaymentIntentBoundMetadata = {
      ...baseBound,
      bookingDate: '2026-06-01T12:00:00.000Z',
      bookingDateEnd: '2026-06-01T12:00:00.000Z',
    };
    const meta = metadataRecordFromBound(bound);
    expect(() =>
      assertPaymentIntentMetadataMatchesBooking(meta, 10000, 'usd', baseCtx),
    ).not.toThrow();
  });

  it('rejects course/service PI missing bookingDate (fail closed)', () => {
    const bound: PaymentIntentBoundMetadata = {
      userId: 'u1',
      diveCenterId: 'dc1',
      pricingKind: 'course',
      courseId: 'c1',
      guests: 1,
      days: 1,
      amountCents: 10000,
      currency: 'USD',
    };
    const meta = metadataRecordFromBound(bound);
    expect(() =>
      assertPaymentIntentMetadataMatchesBooking(meta, 10000, 'usd', {
        userId: 'u1',
        diveCenterId: 'dc1',
        serviceId: 'c1',
        participantsCount: 1,
        date: '2026-06-01',
        dateEnd: '2026-06-01',
      }),
    ).toThrow(/missing bookingDate/);
  });

  it('rejects multi-day course/service PI missing bookingDateEnd', () => {
    const bound: PaymentIntentBoundMetadata = {
      userId: 'u1',
      diveCenterId: 'dc1',
      pricingKind: 'service',
      serviceId: 's1',
      guests: 1,
      days: 3,
      amountCents: 10000,
      currency: 'USD',
      bookingDate: '2026-06-01',
    };
    const meta = metadataRecordFromBound(bound);
    expect(() =>
      assertPaymentIntentMetadataMatchesBooking(meta, 10000, 'usd', {
        userId: 'u1',
        diveCenterId: 'dc1',
        serviceId: 's1',
        participantsCount: 1,
        // daySpan(June1→June4)=3 nights/days semantics used by Android.
        date: '2026-06-01',
        dateEnd: '2026-06-04',
      }),
    ).toThrow(/missing bookingDateEnd/);
  });
});

describe('deriveNeedsEquipmentRental / deriveNeedsPrivateInstructor', () => {
  const gearUuid = 'aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee';

  it('falls back to notes when equipmentRental missing (legacy rows)', () => {
    expect(
      deriveNeedsEquipmentRental({
        notes: 'Hello\nEquipment rental: required\n',
      }),
    ).toBe(true);
    expect(
      deriveNeedsEquipmentRental({
        notes: 'Equipment rental: not required',
      }),
    ).toBe(false);
  });

  it('treats concrete gear SKUs as rental even without structured flag', () => {
    expect(
      deriveNeedsEquipmentRental({
        gearItemIds: [gearUuid],
      }),
    ).toBe(true);
    expect(
      deriveNeedsEquipmentRental({
        gearRental: [{ gearItemId: gearUuid }],
        notes: 'Equipment rental: not required',
      }),
    ).toBe(true);
  });

  it('prefers structured privateInstructor then notes', () => {
    expect(
      deriveNeedsPrivateInstructor({
        instructorPreferences: { privateInstructor: true },
        notes: 'no private line',
      }),
    ).toBe(true);
    expect(
      deriveNeedsPrivateInstructor({
        notes: 'Private instructor: requested',
      }),
    ).toBe(true);
    expect(
      deriveNeedsPrivateInstructor({
        notes: 'Equipment rental: required\nParticipants count: 2',
      }),
    ).toBe(false);
  });
});

describe('extractGearItemIdsFromRental', () => {
  const gearUuid = 'aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee';

  it('reads gearItemId / gear_item_id and skips rental-request', () => {
    expect(
      extractGearItemIdsFromRental([
        { gearItemId: gearUuid },
        { gear_item_id: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb' },
        { gearItemId: 'rental-request' },
        { id: 'not-a-uuid' },
      ]),
    ).toEqual([
      'aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee',
      'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb',
    ]);
  });

  it('parses JSON-string gear_rental (legacy / driver edge)', () => {
    expect(
      extractGearItemIdsFromRental(
        JSON.stringify([{ gearItemId: gearUuid }, { gearItemId: 'rental-request' }]),
      ),
    ).toEqual([gearUuid]);
    expect(extractGearItemIdsFromRental('not-json')).toEqual([]);
    expect(extractGearItemIdsFromRental(null)).toEqual([]);
  });
});

