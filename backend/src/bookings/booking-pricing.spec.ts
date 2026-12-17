import { BadRequestException } from '@nestjs/common';
import { DataSource } from 'typeorm';
import {
  quoteTripBookingTotal,
  resolvePaymentIntentPrice,
  tripHasPositiveAdditionalExpenses,
  tripHasPositiveCatalogPrice,
  tripRequiresPayment,
} from './booking-pricing';

const POOL_SERVICE_ID = '11111111-1111-4111-8111-111111111111';
const CENTER_ID = '22222222-2222-4222-8222-222222222222';
const USER_ID = '33333333-3333-4333-8333-333333333333';

/**
 * Regression: pool + equipmentRental.required + rental-request + amount 0
 * must not produce a successful card quote (closest harness to createBooking 400).
 */
describe('resolvePaymentIntentPrice rental-request honesty', () => {
  function mockPoolServiceDs(basePrice = 80): DataSource {
    return {
      query: jest.fn(async (sql: string) => {
        const s = String(sql);
        if (s.includes('FROM center_services')) {
          return [
            {
              id: POOL_SERVICE_ID,
              dive_center_id: CENTER_ID,
              is_active: true,
              base_price_amount: basePrice,
              pricing_unit: 'per_person',
              currency: 'EUR',
              own_gear_discount_percent: 10,
              group_discount_threshold: null,
              group_discount_percent: null,
              service_type: 'pool',
              night_dive_surcharge_amount: null,
              private_instructor_surcharge_amount: null,
            },
          ];
        }
        if (s.includes('FROM center_gear_items')) {
          return [];
        }
        return [];
      }),
    } as unknown as DataSource;
  }

  it('refuses pool + needsEquipmentRental + rental-request + clientAmount 0', async () => {
    const ds = mockPoolServiceDs(80);
    await expect(
      resolvePaymentIntentPrice(ds, {
        userId: USER_ID,
        diveCenterId: CENTER_ID,
        serviceId: POOL_SERVICE_ID,
        participantsCount: 1,
        days: 1,
        bookingDate: '2026-06-01',
        needsEquipmentRental: true,
        gearItemIds: ['rental-request'],
        clientAmount: 0,
      }),
    ).rejects.toBeInstanceOf(BadRequestException);

    await expect(
      resolvePaymentIntentPrice(ds, {
        userId: USER_ID,
        diveCenterId: CENTER_ID,
        serviceId: POOL_SERVICE_ID,
        participantsCount: 1,
        days: 1,
        bookingDate: '2026-06-01',
        needsEquipmentRental: true,
        gearItemIds: ['rental-request'],
        clientAmount: 0,
      }),
    ).rejects.toThrow(/Equipment rental selected but no priced gear SKUs/i);
  });

  it('does not apply own-gear discount when concrete gear SKUs are selected', async () => {
    const gearId = '44444444-4444-4444-8444-444444444444';
    const ds = {
      query: jest.fn(async (sql: string, params?: unknown[]) => {
        const s = String(sql);
        if (s.includes('FROM center_services')) {
          return [
            {
              id: POOL_SERVICE_ID,
              dive_center_id: CENTER_ID,
              is_active: true,
              base_price_amount: 100,
              pricing_unit: 'per_person',
              currency: 'USD',
              own_gear_discount_percent: 20,
              group_discount_threshold: null,
              group_discount_percent: null,
              service_type: 'pool',
              night_dive_surcharge_amount: null,
              private_instructor_surcharge_amount: null,
            },
          ];
        }
        if (s.includes('FROM center_gear_items')) {
          return [
            {
              id: gearId,
              status: 'available',
              payload: { price: 15, currency: 'USD' },
            },
          ];
        }
        return [];
      }),
    } as unknown as DataSource;

    const resolved = await resolvePaymentIntentPrice(ds, {
      userId: USER_ID,
      diveCenterId: CENTER_ID,
      serviceId: POOL_SERVICE_ID,
      participantsCount: 1,
      days: 1,
      bookingDate: '2026-06-01',
      // Flag omitted — SKUs alone must block own-gear discount undercharge.
      gearItemIds: [gearId],
    });
    // 100 service (no 20% own-gear discount) + 15 gear
    expect(resolved.amount).toBe(115);
    expect(resolved.metadata.needsEquipmentRental).toBe('true');
  });
});

describe('tripRequiresPayment (join vs book gate)', () => {
  it('treats expense-only trips as requiring payment', () => {
    const priceDetails = {
      divingPrice: 0,
      nonDivingPrice: 0,
      currency: 'USD',
    };
    const expenses = [{ cost: 120, description: 'Transfer', expenseType: 'transfer' }];
    expect(tripHasPositiveCatalogPrice(priceDetails)).toBe(false);
    expect(tripHasPositiveAdditionalExpenses(expenses)).toBe(true);
    expect(tripRequiresPayment(priceDetails, expenses)).toBe(true);
  });

  it('allows free join when catalog and expenses are zero/empty', () => {
    const priceDetails = {
      divingPrice: 0,
      nonDivingPrice: 0,
      currency: 'USD',
    };
    expect(tripRequiresPayment(priceDetails, [])).toBe(false);
    expect(tripRequiresPayment(priceDetails, undefined)).toBe(false);
  });

  it('requires payment when catalog diving price is positive', () => {
    expect(
      tripRequiresPayment(
        { divingPrice: 50, nonDivingPrice: 0, currency: 'EUR' },
        [],
      ),
    ).toBe(true);
  });
});

describe('quoteTripBookingTotal expense-only (null diving prices)', () => {
  it('quotes expenses when root diving prices are null', () => {
    const quoted = quoteTripBookingTotal(
      { divingPrice: null, nonDivingPrice: null, currency: 'USD' },
      [{ cost: 120, description: 'Transfer', pricingUnit: 'per_person' }],
      [true, false],
    );
    expect(quoted.amount).toBe(240);
    expect(quoted.currency).toBe('USD');
  });

  it('quotes expenses when price_details is absent', () => {
    const quoted = quoteTripBookingTotal(
      null,
      [{ cost: 50, pricingUnit: 'per_booking', currency: 'EUR' }],
      [true],
    );
    expect(quoted.amount).toBe(50);
    expect(quoted.currency).toBe('EUR');
  });

  it('still rejects partial null root units without a room option', () => {
    expect(() =>
      quoteTripBookingTotal(
        { divingPrice: 80, nonDivingPrice: null, currency: 'USD' },
        [{ cost: 10 }],
        [true],
      ),
    ).toThrow(/on request/i);
  });
});
