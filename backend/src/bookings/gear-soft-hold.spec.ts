import { ConflictException } from '@nestjs/common';
import { DataSource } from 'typeorm';
import { BookingsService } from './bookings.service';

describe('BookingsService gear soft-hold', () => {
  const bookingId = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
  const centerId = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb';
  const gearId = 'cccccccc-cccc-4ccc-8ccc-cccccccccccc';

  function makeService(query: jest.Mock): BookingsService {
    const ds = {
      query,
      transaction: async (fn: (m: { query: jest.Mock }) => Promise<void>) =>
        fn({ query }),
    } as unknown as DataSource;
    return new BookingsService(
      ds,
      {} as never,
      {} as never,
      {} as never,
    );
  }

  it('marks available SKUs reserved and links reservedBookingId', async () => {
    const query = jest.fn(async (sql: string) => {
      const s = String(sql);
      if (s.includes('FOR UPDATE')) {
        return [{ id: gearId, status: 'available', payload: {}, updated_at: new Date() }];
      }
      if (s.includes("SET status = 'reserved'")) {
        expect(s).toMatch(/status.*=.*'available'/i);
        return [{ id: gearId }];
      }
      return [];
    });
    const svc = makeService(query);
    await (svc as unknown as {
      reserveGearItemsForBooking: (
        a: string,
        b: string,
        c: unknown,
      ) => Promise<void>;
    }).reserveGearItemsForBooking(bookingId, centerId, [
      { gearItemId: gearId },
    ]);
    const claimCall = (query.mock.calls as unknown as [string, unknown?][]).find(
      (c) => String(c[0]).includes("SET status = 'reserved'"),
    );
    expect(claimCall).toBeTruthy();
    expect(claimCall![1]).toEqual([bookingId, centerId, [gearId]]);
  });

  it('409 when SKU already reserved by another booking', async () => {
    const query = jest.fn(async (sql: string) => {
      const s = String(sql);
      if (s.includes('FOR UPDATE')) {
        return [
          {
            id: gearId,
            status: 'reserved',
            payload: {
              reservedBookingId: 'dddddddd-dddd-4ddd-8ddd-dddddddddddd',
              reservedAt: new Date().toISOString(),
            },
            updated_at: new Date(),
          },
        ];
      }
      if (s.includes('FROM bookings WHERE id')) {
        // Active paid hold — not expired.
        return [
          {
            id: 'dddddddd-dddd-4ddd-8ddd-dddddddddddd',
            status: 'confirmed',
            payment: { status: 'paid' },
            created_at: new Date(),
          },
        ];
      }
      return [];
    });
    const svc = makeService(query);
    await expect(
      (svc as unknown as {
        reserveGearItemsForBooking: (
          a: string,
          b: string,
          c: unknown,
        ) => Promise<void>;
      }).reserveGearItemsForBooking(bookingId, centerId, [
        { gearItemId: gearId },
      ]),
    ).rejects.toBeInstanceOf(ConflictException);
  });

  it('release clears reserved rows for booking id', async () => {
    const query = jest.fn(async (sql: string) => {
      expect(String(sql)).toMatch(/reservedBookingId/);
      expect(String(sql)).toMatch(/status\s*=\s*'available'/i);
      return [];
    });
    const svc = makeService(query);
    await (svc as unknown as {
      releaseGearItemsForBooking: (
        a: string,
        m?: unknown,
      ) => Promise<void>;
    }).releaseGearItemsForBooking(bookingId, { query });
    expect(query).toHaveBeenCalled();
    const first = query.mock.calls[0] as unknown as [string, unknown?];
    expect(first[1]).toEqual([bookingId]);
  });
});
