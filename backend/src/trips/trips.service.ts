import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { InjectDataSource } from '@nestjs/typeorm';
import { randomUUID } from 'crypto';
import { DataSource } from 'typeorm';
import {
  assertTripPriceOptionHasCapacity,
  quoteTripBookingTotal,
  resolveTripGuestUnitPrices,
  sumPricedGearCatalogTotal,
  tripHasPositiveAdditionalExpenses,
  tripRequiresPayment as tripRequiresPaymentQuote,
} from '../bookings/booking-pricing';
import { BookingsService } from '../bookings/bookings.service';
import { PaymentDto } from '../bookings/dto/payment.dto';
import { extractGearItemIdsFromRental } from '../bookings/payment-intent-binding';
import { ChatService } from '../chat/chat.service';
import { MailService } from '../mail/mail.service';

interface TripFilters {
  tripType?: string;
  country?: string;
  startDate?: string;
  endDate?: string;
  minCertificationLevel?: string;
  nitroxAvailable?: boolean;
  equipmentRentalAvailable?: boolean;
  availableSpots?: boolean;
  /** Dive center uuid — only trips organized by this center */
  organizerId?: string;
}

/**
 * Public catalog roster: no identities (userId/name/contacts).
 * Keeps only non-identifying seat shape for capacity / diving mix UI.
 */
function sanitizeParticipantsPublic(raw: unknown): unknown[] {
  if (!Array.isArray(raw)) {
    return [];
  }
  return raw.map((p) => {
    if (!p || typeof p !== 'object' || Array.isArray(p)) {
      return {};
    }
    const obj = p as Record<string, unknown>;
    const out: Record<string, unknown> = {};
    if (typeof obj.isDiving === 'boolean') out.isDiving = obj.isDiving;
    if (typeof obj.priceOptionId === 'string' && obj.priceOptionId.trim()) {
      out.priceOptionId = obj.priceOptionId.trim();
    } else if (
      typeof obj.price_option_id === 'string' &&
      obj.price_option_id.trim()
    ) {
      out.priceOptionId = obj.price_option_id.trim();
    }
    return out;
  });
}

/**
 * Co-bookers must not see other guests' email/phone on "my trips".
 * Keep contact fields only for the viewer's own seat(s).
 * userId/name of co-seats stay for trip-social UX (caller must be on the trip).
 */
function sanitizeParticipantsForViewer(
  raw: unknown,
  viewerId: string,
): unknown[] {
  if (!Array.isArray(raw)) {
    return [];
  }
  return raw.map((p) => {
    if (!p || typeof p !== 'object' || Array.isArray(p)) {
      return p;
    }
    const obj = p as Record<string, unknown>;
    if (typeof obj.userId === 'string' && obj.userId === viewerId) {
      return obj;
    }
    const {
      email: _e,
      phoneNumber: _ph,
      phone: _p,
      ...rest
    } = obj;
    return rest;
  });
}

const INSTRUCTOR_LANGS = new Set(['ru', 'en', 'es', 'de', 'fr', 'zh', 'ar']);

function normalizeInstructorLanguage(raw: unknown): string | null {
  const code = String(raw ?? '')
    .trim()
    .toLowerCase();
  return INSTRUCTOR_LANGS.has(code) ? code : null;
}

function optionalDiveCount(raw: unknown): number | null {
  if (raw == null || raw === '') return null;
  const n = typeof raw === 'number' ? raw : Number(raw);
  if (!Number.isInteger(n) || n < 0 || n > 100000) return null;
  return n;
}

function optionalMeasure(raw: unknown, min: number, max: number): number | null {
  if (raw == null || raw === '') return null;
  const n = typeof raw === 'number' ? raw : Number(raw);
  if (!Number.isFinite(n) || n < min || n > max) return null;
  return Math.round(n * 10) / 10;
}

function optionalDiveDay(raw: unknown): string | null {
  const s = String(raw ?? '').trim();
  return /^\d{4}-\d{2}-\d{2}$/.test(s) ? s : null;
}

function requestedCoursesForTrip(
  raw: unknown,
  allowed: unknown,
): { id: string; name: string }[] {
  const allow = new Set(
    (Array.isArray(allowed) ? allowed : [])
      .map((id) => String(id ?? '').trim())
      .filter(Boolean),
  );
  if (!Array.isArray(raw) || allow.size === 0) return [];
  const out: { id: string; name: string }[] = [];
  const seen = new Set<string>();
  for (const item of raw) {
    if (!item || typeof item !== 'object') continue;
    const id = String((item as { id?: unknown }).id ?? '').trim();
    if (!id || !allow.has(id) || seen.has(id)) continue;
    seen.add(id);
    const name = String((item as { name?: unknown }).name ?? '')
      .trim()
      .slice(0, 200);
    out.push({ id, name: name || id });
    if (out.length >= 20) break;
  }
  return out;
}

function participantUserIdFromSeat(p: unknown): string | null {
  if (!p || typeof p !== 'object' || Array.isArray(p)) return null;
  const id = String(
    (p as { userId?: unknown; user_id?: unknown }).userId ??
      (p as { user_id?: unknown }).user_id ??
      '',
  ).trim();
  return id || null;
}

@Injectable()
export class TripsService {
  constructor(
    @InjectDataSource()
    private dataSource: DataSource,
    private readonly chatService: ChatService,
    private readonly mailService: MailService,
    private readonly bookingsService: BookingsService,
  ) {}

  async getTrips(filters: TripFilters = {}): Promise<any[]> {
    // Catalog list never exposes roster identities (userId/name/contacts).
    let query = `
      SELECT 
        id,
        organizer_id,
        organizer_type,
        trip_type,
        name,
        hotel_id,
        yacht_id,
        hotel_label,
        yacht_label,
        country,
        region,
        start_date,
        end_date,
        minimum_certification_level,
        minimum_dives,
        description,
        photo_urls,
        total_spots,
        booked_spots,
        participants,
        available_courses,
        nitrox_available,
        equipment_rental_available,
        group_leader_id,
        program_days,
        additional_expenses,
        price_details,
        created_at,
        updated_at
      FROM trips
      WHERE 1=1
    `;

    const params: any[] = [];
    let paramIndex = 1;

    if (filters.tripType) {
      query += ` AND trip_type = $${paramIndex}`;
      params.push(filters.tripType);
      paramIndex++;
    }

    if (filters.country) {
      query += ` AND country = $${paramIndex}`;
      params.push(filters.country);
      paramIndex++;
    }

    if (filters.startDate) {
      query += ` AND start_date >= $${paramIndex}`;
      params.push(filters.startDate);
      paramIndex++;
    }

    if (filters.endDate) {
      query += ` AND end_date <= $${paramIndex}`;
      params.push(filters.endDate);
      paramIndex++;
    }

    if (filters.minCertificationLevel) {
      query += ` AND minimum_certification_level = $${paramIndex}`;
      params.push(filters.minCertificationLevel);
      paramIndex++;
    }

    if (filters.nitroxAvailable !== undefined) {
      query += ` AND nitrox_available = $${paramIndex}`;
      params.push(filters.nitroxAvailable);
      paramIndex++;
    }

    if (filters.equipmentRentalAvailable !== undefined) {
      query += ` AND equipment_rental_available = $${paramIndex}`;
      params.push(filters.equipmentRentalAvailable);
      paramIndex++;
    }

    if (filters.availableSpots) {
      query += ` AND (total_spots - booked_spots) > 0`;
    }

    if (filters.organizerId) {
      query += ` AND organizer_id = $${paramIndex}`;
      params.push(filters.organizerId);
      paramIndex++;
    }

    query += ` ORDER BY start_date ASC`;

    try {
      const results = await this.dataSource.query(query, params);

      return results.map((row) => ({
        id: row.id,
        organizerId: row.organizer_id,
        organizerType: row.organizer_type,
        tripType: row.trip_type,
        name: row.name || '',
        hotelId: row.hotel_id || null,
        yachtId: row.yacht_id || null,
        hotelLabel: row.hotel_label || null,
        yachtLabel: row.yacht_label || null,
        country: row.country,
        region: row.region || null,
        startDate: row.start_date,
        endDate: row.end_date,
        minimumCertificationLevel: row.minimum_certification_level || null,
        minimumDives: row.minimum_dives || null,
        description: row.description || '',
        photos: Array.isArray(row.photo_urls) ? row.photo_urls : [],
        totalSpots: row.total_spots || 0,
        bookedSpots: row.booked_spots || 0,
        participants: sanitizeParticipantsPublic(row.participants),
        availableCourses: Array.isArray(row.available_courses) ? row.available_courses : [],
        nitroxAvailable: row.nitrox_available || false,
        equipmentRentalAvailable: row.equipment_rental_available || false,
        groupLeaderId: row.group_leader_id || null,
        programDays: row.program_days || [],
        additionalExpenses: row.additional_expenses || [],
        priceDetails: row.price_details || {},
        createdAt: row.created_at,
        updatedAt: row.updated_at,
      }));
    } catch (error) {
      console.error('Database query error in getTrips:', error);
      console.error('Query:', query);
      console.error('Params:', params);
      throw error;
    }
  }

  /** Trips where the user appears in participants (iOS/Android My Bookings). */
  async getTripsBookedByUser(userId: string): Promise<any[]> {
    const query = `
      SELECT
        id,
        organizer_id,
        organizer_type,
        trip_type,
        name,
        hotel_id,
        yacht_id,
        hotel_label,
        yacht_label,
        country,
        region,
        start_date,
        end_date,
        minimum_certification_level,
        minimum_dives,
        description,
        photo_urls,
        total_spots,
        booked_spots,
        participants,
        available_courses,
        nitrox_available,
        equipment_rental_available,
        group_leader_id,
        program_days,
        additional_expenses,
        price_details,
        created_at,
        updated_at
      FROM trips
      WHERE EXISTS (
        SELECT 1
        FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) AS p
        WHERE
          (jsonb_typeof(p) = 'object' AND p->>'userId' = $1)
          OR (jsonb_typeof(p) = 'string' AND p#>>'{}' = $1)
      )
      ORDER BY start_date DESC, created_at DESC
    `;
    const results = await this.dataSource.query(query, [userId]);
    return results.map((row: any) => ({
      id: row.id,
      organizerId: row.organizer_id,
      organizerType: row.organizer_type,
      tripType: row.trip_type,
      name: row.name || '',
      hotelId: row.hotel_id || null,
      yachtId: row.yacht_id || null,
      hotelLabel: row.hotel_label || null,
      yachtLabel: row.yacht_label || null,
      country: row.country,
      region: row.region || null,
      startDate: row.start_date,
      endDate: row.end_date,
      minimumCertificationLevel: row.minimum_certification_level || null,
      minimumDives: row.minimum_dives || null,
      description: row.description || '',
      photos: Array.isArray(row.photo_urls) ? row.photo_urls : [],
      totalSpots: row.total_spots || 0,
      bookedSpots: row.booked_spots || 0,
      participants: sanitizeParticipantsForViewer(row.participants, userId),
      availableCourses: Array.isArray(row.available_courses)
        ? row.available_courses
        : [],
      nitroxAvailable: row.nitrox_available || false,
      equipmentRentalAvailable: row.equipment_rental_available || false,
      groupLeaderId: row.group_leader_id || null,
      programDays: row.program_days || [],
      additionalExpenses: row.additional_expenses || [],
      priceDetails: row.price_details || {},
      createdAt: row.created_at,
      updatedAt: row.updated_at,
    }));
  }

  async getTrip(id: string, viewerId?: string | null): Promise<any> {
    const query = `
      SELECT 
        id,
        organizer_id,
        organizer_type,
        trip_type,
        name,
        hotel_id,
        yacht_id,
        hotel_label,
        yacht_label,
        country,
        region,
        start_date,
        end_date,
        minimum_certification_level,
        minimum_dives,
        description,
        photo_urls,
        total_spots,
        booked_spots,
        participants,
        available_courses,
        nitrox_available,
        equipment_rental_available,
        group_leader_id,
        program_days,
        additional_expenses,
        price_details,
        created_at,
        updated_at
      FROM trips
      WHERE id = $1
    `;

    try {
      const results = await this.dataSource.query(query, [id]);
      if (results.length === 0) {
        throw new Error('Trip not found');
      }

      const row = results[0];
      const viewer = String(viewerId ?? '').trim();
      const seats = Array.isArray(row.participants) ? row.participants : [];
      const viewerOnTrip =
        !!viewer &&
        seats.some((p: unknown) => participantUserIdFromSeat(p) === viewer);
      const viewerIsUserOrganizer =
        !!viewer &&
        String(row.organizer_type ?? '') === 'user' &&
        String(row.organizer_id ?? '') === viewer;
      let viewerIsCenterOwner = false;
      if (
        viewer &&
        !viewerOnTrip &&
        !viewerIsUserOrganizer &&
        String(row.organizer_type ?? '') === 'dive_center'
      ) {
        const centerId = String(row.organizer_id ?? '').trim();
        if (centerId) {
          const owned = await this.dataSource.query(
            `SELECT 1 FROM dive_centers
             WHERE id = $1::uuid AND owner_id = $2::uuid AND deleted_at IS NULL
             LIMIT 1`,
            [centerId, viewer],
          );
          viewerIsCenterOwner = !!owned?.length;
        }
      }
      // Identities only for people on the trip / organizers. Anonymous and
      // logged-in browsers who are not on the trip get opaque seats (anti-scrape).
      const participants =
        viewer &&
        (viewerOnTrip || viewerIsUserOrganizer || viewerIsCenterOwner)
          ? sanitizeParticipantsForViewer(row.participants, viewer)
          : sanitizeParticipantsPublic(row.participants);
      return {
        id: row.id,
        organizerId: row.organizer_id,
        organizerType: row.organizer_type,
        tripType: row.trip_type,
        name: row.name || '',
        hotelId: row.hotel_id || null,
        yachtId: row.yacht_id || null,
        hotelLabel: row.hotel_label || null,
        yachtLabel: row.yacht_label || null,
        country: row.country,
        region: row.region || null,
        startDate: row.start_date,
        endDate: row.end_date,
        minimumCertificationLevel: row.minimum_certification_level || null,
        minimumDives: row.minimum_dives || null,
        description: row.description || '',
        photos: Array.isArray(row.photo_urls) ? row.photo_urls : [],
        totalSpots: row.total_spots || 0,
        bookedSpots: row.booked_spots || 0,
        participants,
        availableCourses: Array.isArray(row.available_courses) ? row.available_courses : [],
        nitroxAvailable: row.nitrox_available || false,
        equipmentRentalAvailable: row.equipment_rental_available || false,
        groupLeaderId: row.group_leader_id || null,
        programDays: row.program_days || [],
        additionalExpenses: row.additional_expenses || [],
        priceDetails: row.price_details || {},
        createdAt: row.created_at,
        updatedAt: row.updated_at,
      };
    } catch (error) {
      console.error('Database query error in getTrip:', error);
      throw error;
    }
  }

  /** Organizer (user or dive-center owner) cannot book / join their own trip. */
  private async assertNotBookingOwnTrip(
    userId: string,
    tripId: string,
  ): Promise<void> {
    const rows = await this.dataSource.query(
      `SELECT organizer_id, organizer_type FROM trips WHERE id = $1`,
      [tripId],
    );
    if (!rows.length) {
      throw new NotFoundException('Trip not found');
    }
    const organizerId = String(rows[0].organizer_id || '');
    const organizerType = String(rows[0].organizer_type || '').toLowerCase();
    if (organizerType === 'user' && organizerId === userId) {
      throw new BadRequestException('Cannot book your own trip');
    }
    if (organizerType === 'dive_center' && organizerId) {
      const owned = await this.dataSource.query(
        `
        SELECT 1 FROM dive_centers
        WHERE id = $1::uuid
          AND owner_id = $2::uuid
          AND deleted_at IS NULL
        LIMIT 1
        `,
        [organizerId, userId],
      );
      if (owned?.length) {
        throw new BadRequestException('Cannot book your own trip');
      }
    }
  }

  /** Diver requests one spot on a free trip (no payment). Priced trips must use bookTrip. */
  async joinTrip(
    userId: string,
    tripId: string,
  ): Promise<{
    ok: true;
    bookedSpots: number;
    totalSpots: number;
    chatConversationId: string | null;
  }> {
    await this.assertNotBookingOwnTrip(userId, tripId);

    // Lock trip before free/priced + capacity decisions so an organizer price
    // change cannot race a free join onto paid inventory.
    const joined = await this.dataSource.transaction(async (manager) => {
      const rows = await manager.query(
        `
        SELECT id, total_spots, booked_spots, participants,
               organizer_id, organizer_type, country, region, trip_type,
               price_details, additional_expenses
        FROM trips WHERE id = $1
        FOR UPDATE
        `,
        [tripId],
      );
      if (!rows.length) {
        throw new NotFoundException('Trip not found');
      }
      const row = rows[0];
      if (this.tripRequiresPayment(row.price_details, row.additional_expenses)) {
        throw new BadRequestException(
          'This trip requires payment — use the booking flow instead of free join',
        );
      }
      const participants = this.parseParticipantsArray(row.participants);

      const already = participants.some(
        (p) => this.participantUserId(p) === userId,
      );
      if (already) {
        throw new ConflictException('Already joined this trip');
      }

      const total = Number(row.total_spots) || 0;
      const booked = Number(row.booked_spots) || 0;
      if (booked >= total) {
        throw new BadRequestException('No spots available');
      }

      const newEntry = { userId, joinedAt: new Date().toISOString() };
      // Atomic: capacity + "not already a participant" in the same UPDATE.
      const updated = await manager.query(
        `
        UPDATE trips SET
          participants = COALESCE(participants, '[]'::jsonb) || $2::jsonb,
          booked_spots = booked_spots + 1,
          updated_at = NOW()
        WHERE id = $1
          AND booked_spots < total_spots
          AND NOT EXISTS (
            SELECT 1
            FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) elem
            WHERE elem->>'userId' = $3
          )
        RETURNING booked_spots, total_spots
        `,
        [tripId, JSON.stringify([newEntry]), userId],
      );
      if (!updated?.length) {
        const againParts = this.parseParticipantsArray(row.participants);
        if (againParts.some((p) => this.participantUserId(p) === userId)) {
          throw new ConflictException('Already joined this trip');
        }
        if (booked >= total) {
          throw new BadRequestException('No spots available');
        }
        throw new ConflictException('Could not join trip');
      }
      return {
        row,
        bookedSpots: Number(updated[0].booked_spots),
        totalSpots: Number(updated[0].total_spots),
      };
    });

    const chatConversationId = await this.ensureTripGroupChat({
      tripId,
      organizerId: String(joined.row.organizer_id || ''),
      organizerType: String(joined.row.organizer_type || ''),
      title: this.tripChatTitle(joined.row),
      memberUserIds: [userId],
    });
    return {
      ok: true,
      bookedSpots: joined.bookedSpots,
      totalSpots: joined.totalSpots,
      chatConversationId,
    };
  }

  /**
   * Book one or more participant spots (iOS TripBookingView).
   * Returns the updated trip payload (same shape as getTrip) plus chatConversationId.
   * Optional card payment creates a pending booking (`serviceId=trip:{id}`) so Stripe
   * webhook can mark paid — clients must not invent paid status.
   */
  async bookTrip(
    userId: string,
    tripId: string,
    participantsInput: Array<{
      id?: string;
      userId?: string;
      name: string;
      email?: string | null;
      phoneNumber?: string | null;
      certificationLevel?: string | null;
      instructorLanguage?: string | null;
      numberOfDives?: number | null;
      canSwim?: boolean | null;
      heightCm?: number | null;
      weightKg?: number | null;
      lastDiveDate?: string | null;
      isDiving?: boolean;
      bookedAt?: string;
    }>,
    options?: {
      payment?: PaymentDto;
      notes?: string;
      clientRequestId?: string;
      priceOptionId?: string;
      gearRental?: unknown[];
      requestedCourses?: Array<{ id?: string; name?: string }>;
    },
  ): Promise<any> {
    await this.assertNotBookingOwnTrip(userId, tripId);

    if (!participantsInput?.length) {
      throw new BadRequestException('At least one participant is required');
    }

    type BookEntry = {
      id: string;
      userId: string | null;
      name: string;
      email: string | null;
      phoneNumber: string | null;
      certificationLevel: string | null;
      instructorLanguage: string | null;
      numberOfDives: number | null;
      canSwim: boolean | null;
      heightCm: number | null;
      weightKg: number | null;
      lastDiveDate: string | null;
      isDiving: boolean;
      bookedAt: string;
      priceOptionId?: string;
      requestedCourses?: { id: string; name: string }[];
    };
    type BookDecision = {
      row: any;
      organizerId: string;
      organizerType: string;
      priceOptionId?: string;
      gearRental: unknown[] | undefined;
      paymentInput: PaymentDto;
      nowIso: string;
      newEntries: BookEntry[];
      path: 'card_retry' | 'card_new' | 'onsite';
    };

    // Soft-ownership / capacity / conflict decisions must see a locked trip
    // row — same pattern as claimTripSpotsForOrphanReclaim. Booking writes
    // happen after commit to avoid deadlocking createBooking's own trip lock.
    const decision = await this.dataSource.transaction(
      async (manager): Promise<BookDecision> => {
        const rows = await manager.query(
          `
          SELECT id, total_spots, booked_spots, participants,
                 organizer_id, organizer_type, country, region, trip_type,
                 start_date, end_date, name, price_details, additional_expenses,
                 available_courses
          FROM trips WHERE id = $1
          FOR UPDATE
          `,
          [tripId],
        );
        if (!rows.length) {
          throw new NotFoundException('Trip not found');
        }
        const row = rows[0];
        // Free inventory is join-only (single seat, no multi-guest / payment path).
        // Expense-only trips (zero catalog, positive additional_expenses) must book.
        if (
          !this.tripRequiresPayment(row.price_details, row.additional_expenses)
        ) {
          throw new BadRequestException(
            'This trip is free — use join instead of book',
          );
        }
        const priceOptionId =
          String(options?.priceOptionId ?? '').trim() || undefined;
        // Room/yacht catalogs require a selected option id; otherwise root units
        // (or expense-only when diving prices are null / price_details absent).
        this.assertBookTripQuoteable(
          row.price_details,
          priceOptionId,
          row.additional_expenses,
        );

        const existing = this.parseParticipantsArray(row.participants);
        const organizerType = String(row.organizer_type || '');
        const organizerId = String(row.organizer_id || '');

        const paymentInput = options?.payment;
        if (!paymentInput?.method) {
          throw new BadRequestException(
            'Payment is required for priced trips',
          );
        }
        const cardMethods = new Set(['online', 'apple_pay', 'google_pay']);
        const wantsCard = cardMethods.has(String(paymentInput.method || ''));
        const wantsOnSite = String(paymentInput.method || '') === 'on_site';
        if (!wantsCard && !wantsOnSite) {
          throw new BadRequestException(
            'Unsupported payment method for trip booking',
          );
        }
        if (wantsCard) {
          if (organizerType !== 'dive_center' || !organizerId) {
            throw new BadRequestException(
              'Card payment is only available for dive center trips; choose pay on site',
            );
          }
          const tx = String(paymentInput.transactionId ?? '').trim();
          if (!tx.startsWith('pi_') || tx.includes('_secret_')) {
            throw new BadRequestException(
              'Card payment requires a Stripe PaymentIntent id (pi_…)',
            );
          }
          if (!(Number(paymentInput.amount) > 0)) {
            throw new BadRequestException(
              'Card payment requires amount greater than zero',
            );
          }
        }

        // Server quote from root or selected cabin/room (+ priced gear when present)
        // — one honest surface before createBooking.
        let expectedAmount = this.quoteTripBookingAmount(
          row.price_details,
          row.additional_expenses,
          participantsInput.map((p) => p.isDiving !== false),
          priceOptionId,
        );
        const gearRental = options?.gearRental;
        const gearIds = extractGearItemIdsFromRental(gearRental);
        if (gearIds.length) {
          if (organizerType !== 'dive_center' || !organizerId) {
            throw new BadRequestException(
              'Rental gear is only available on dive center trips',
            );
          }
          const gear = await sumPricedGearCatalogTotal(
            this.dataSource,
            organizerId,
            gearIds,
          );
          expectedAmount += gear.amount;
        }
        const clientAmount = Number(paymentInput.amount);
        if (
          !Number.isFinite(clientAmount) ||
          Math.round(clientAmount * 100) !== Math.round(expectedAmount * 100)
        ) {
          throw new BadRequestException(
            `Trip amount mismatch: client=${Number.isFinite(clientAmount) ? clientAmount.toFixed(2) : 'n/a'} server=${expectedAmount.toFixed(2)}`,
          );
        }

        const nowIso = new Date().toISOString();

        // Only the booker may be account-linked. Friendship is not consent to join
        // the trip roster or group chat — other seats stay guest rows (null userId).
        const newEntries: BookEntry[] = participantsInput.map((p, index) => {
          const requested =
            p.userId && String(p.userId).trim()
              ? String(p.userId).trim()
              : null;
          if (requested && requested !== userId) {
            throw new BadRequestException(
              'Cannot add other users to the trip roster without their consent; leave userId empty for guests',
            );
          }
          return {
            id: (p.id && String(p.id).trim()) || randomUUID(),
            userId: requested === userId ? userId : null,
            name: String(p.name || '').trim() || `Participant ${index + 1}`,
            email: p.email ?? null,
            phoneNumber: p.phoneNumber ?? null,
            certificationLevel: p.certificationLevel ?? null,
            instructorLanguage: normalizeInstructorLanguage(p.instructorLanguage),
            numberOfDives: optionalDiveCount(p.numberOfDives),
            canSwim: typeof p.canSwim === 'boolean' ? p.canSwim : null,
            heightCm: optionalMeasure(p.heightCm, 30, 300),
            weightKg: optionalMeasure(p.weightKg, 10, 400),
            lastDiveDate: optionalDiveDay(p.lastDiveDate),
            isDiving: p.isDiving !== false,
            bookedAt: p.bookedAt || nowIso,
            ...(priceOptionId ? { priceOptionId } : {}),
          };
        });

        // Booker must appear once; guests stay null until they join themselves.
        if (!newEntries.some((e) => e.userId === userId)) {
          newEntries[0] = { ...newEntries[0], userId };
        }
        const requestedCourses = requestedCoursesForTrip(
          options?.requestedCourses,
          row.available_courses,
        );
        if (requestedCourses.length) {
          const bookerIndex = Math.max(
            0,
            newEntries.findIndex((e) => e.userId === userId),
          );
          newEntries[bookerIndex] = {
            ...newEntries[bookerIndex],
            requestedCourses,
          };
        }

        const incomingIds = new Set(
          newEntries
            .map((e) => e.userId)
            .filter((id): id is string => Boolean(id)),
        );
        const conflict = existing.some((p) => {
          const uid = this.participantUserId(p);
          return uid != null && incomingIds.has(uid);
        });

        const seatOptionId = (p: unknown): string => {
          if (!p || typeof p !== 'object') return '';
          const o = p as Record<string, unknown>;
          return String(o.priceOptionId ?? o.price_option_id ?? '').trim();
        };
        const wantOption = priceOptionId ?? '';

        // Card retry when already on roster (e.g. prior on-site join): attach PI only.
        // PI guests + diving mix + cabin option must cover seats already held.
        if (conflict) {
          if (wantsCard && paymentInput) {
            const bookerSeat = existing.find(
              (p) => this.participantUserId(p) === userId,
            );
            const claimAt = bookerSeat
              ? String((bookerSeat as { bookedAt?: string }).bookedAt ?? '')
              : '';
            // Same on-site claim batch: booker + null-userId guests sharing bookedAt,
            // plus any linked friends from this request already on the roster.
            const ownedSeats = existing.filter((p) => {
              const uid = this.participantUserId(p);
              if (uid != null && incomingIds.has(uid)) return true;
              if (
                claimAt &&
                uid == null &&
                String((p as { bookedAt?: string }).bookedAt ?? '') === claimAt
              ) {
                return true;
              }
              return false;
            });
            if (ownedSeats.length > newEntries.length) {
              throw new BadRequestException(
                'Card payment guests do not cover seats already held on this trip',
              );
            }
            if (ownedSeats.length === newEntries.length && ownedSeats.length > 0) {
              const ownedDiving = ownedSeats.filter(
                (p) => (p as { isDiving?: boolean }).isDiving !== false,
              ).length;
              const piDiving = newEntries.filter(
                (e) => e.isDiving !== false,
              ).length;
              if (ownedDiving !== piDiving) {
                throw new BadRequestException(
                  'Card payment diving mix does not match seats already held on this trip',
                );
              }
              if (ownedSeats.some((p) => seatOptionId(p) !== wantOption)) {
                throw new BadRequestException(
                  'Card payment cabin/room option does not match seats already held on this trip',
                );
              }
            }
            // Hand off roster seat ids into the payment booking so markPaid claim
            // is idempotent by participant id (soft booker match is no longer enough).
            const seededEntries = newEntries.map((e, i) => {
              const prior = ownedSeats[i] as { id?: string } | undefined;
              const priorId = prior?.id ? String(prior.id).trim() : '';
              return priorId ? { ...e, id: priorId } : e;
            });
            return {
              row,
              organizerId,
              organizerType,
              priceOptionId,
              gearRental,
              paymentInput,
              nowIso,
              newEntries: seededEntries,
              path: 'card_retry',
            };
          }
          throw new ConflictException('Already booked this trip');
        }

        // Cabin/room inventory (in addition to trip seats) when an option is selected.
        assertTripPriceOptionHasCapacity(
          row.price_details && typeof row.price_details === 'object'
            ? (row.price_details as Record<string, unknown>)
            : {},
          existing,
          priceOptionId,
          newEntries.length,
        );

        const total = Number(row.total_spots) || 0;
        const booked = Number(row.booked_spots) || 0;
        const spotsNeeded = newEntries.length;
        if (booked + spotsNeeded > total) {
          throw new BadRequestException('Not enough spots available');
        }

        if (wantsCard && paymentInput) {
          return {
            row,
            organizerId,
            organizerType,
            priceOptionId,
            gearRental,
            paymentInput,
            nowIso,
            newEntries,
            path: 'card_new',
          };
        }

        if (wantsOnSite && paymentInput) {
          return {
            row,
            organizerId,
            organizerType,
            priceOptionId,
            gearRental,
            paymentInput,
            nowIso,
            newEntries,
            path: 'onsite',
          };
        }

        throw new BadRequestException(
          'Payment is required for priced trips',
        );
      },
    );

    const {
      row,
      organizerId,
      organizerType,
      priceOptionId,
      gearRental,
      paymentInput,
      nowIso,
      newEntries,
    } = decision;

    // Card path: createBooking soft-holds roster seats (and cabin/room option
    // capacity) on the pending booking. Soft-hold TTL / cancel / markPaid miss
    // release them — abandoned PaymentSheets hold capacity only until TTL.
    if (decision.path === 'card_retry' || decision.path === 'card_new') {
      const attached = await this.attachTripCardPaymentBooking({
        userId,
        tripId,
        row,
        organizerId,
        newEntries,
        paymentInput,
        notes: options?.notes,
        clientRequestId: options?.clientRequestId,
        nowIso,
        priceOptionId,
        gearRental,
      });
      if (decision.path === 'card_retry') {
        // Consent: only booker (and organizer) join chat — not force-linked friends.
        const chatConversationId = await this.ensureTripGroupChat({
          tripId,
          organizerId,
          organizerType,
          title: this.tripChatTitle(row),
          memberUserIds: [userId],
        });
        const trip = await this.getTrip(tripId);
        return {
          ...trip,
          chatConversationId,
          paymentBookingId: attached.paymentBookingId,
          payment: attached.payment,
        };
      }
      const trip = await this.getTrip(tripId);
      return {
        ...trip,
        chatConversationId: null,
        paymentBookingId: attached.paymentBookingId,
        payment: attached.payment,
      };
    }

    // Priced on-site (dive-center or instructor/user): create a booking hold so
    // soft-hold TTL / cancel can release seats — never claim permanent capacity.
    if (!organizerId) {
      throw new BadRequestException(
        'Trip organizer is required for on-site booking',
      );
    }
    const isCenter = organizerType === 'dive_center';
    const isUserOrganizer = organizerType === 'user';
    if (!isCenter && !isUserOrganizer) {
      throw new BadRequestException(
        'Unsupported trip organizer for on-site booking',
      );
    }
    const startRaw = row.start_date
      ? new Date(row.start_date).toISOString()
      : nowIso;
    const endRaw = row.end_date
      ? new Date(row.end_date).toISOString()
      : null;
    const noteParts = [
      `trip_id=${tripId}`,
      priceOptionId ? `price_option_id=${priceOptionId}` : '',
      options?.notes?.trim() || '',
    ].filter(Boolean);
    const created = await this.bookingsService.createBooking(userId, {
      // Instructor trips: nullable dive_center_id + instructorId = organizer.
      diveCenterId: isCenter ? organizerId : undefined,
      instructorId: isUserOrganizer ? organizerId : undefined,
      serviceId: `trip:${tripId}`,
      date: startRaw,
      dateEnd: endRaw ?? undefined,
      startTime: '09:00',
      participants: newEntries.map((e) => ({
        id: e.id,
        userId: e.userId,
        name: e.name,
        email: e.email,
        phoneNumber: e.phoneNumber,
        certificationLevel: e.certificationLevel,
        instructorLanguage: e.instructorLanguage,
        numberOfDives: e.numberOfDives,
        canSwim: e.canSwim,
        heightCm: e.heightCm,
        weightKg: e.weightKg,
        lastDiveDate: e.lastDiveDate,
        ...(e.requestedCourses?.length
          ? { requestedCourses: e.requestedCourses }
          : {}),
        isDiving: e.isDiving !== false,
        ...(priceOptionId ? { priceOptionId } : {}),
      })),
      gearRental: Array.isArray(gearRental) ? gearRental : undefined,
      payment: {
        method: 'on_site',
        amount: Number(paymentInput.amount) || 0,
        currency: String(paymentInput.currency || 'USD'),
        status: 'pending',
        transactionId: null,
        paidAt: null,
      },
      notes: noteParts.join('\n'),
      requestMode: 'manual_approval',
      participantsCount: newEntries.length,
      clientRequestId: options?.clientRequestId?.trim() || undefined,
      priceOptionId,
    });

    // Consent: only booker joins chat; guests get email invite, not chat force-add.
    const chatConversationId = await this.ensureTripGroupChat({
      tripId,
      organizerId,
      organizerType,
      title: this.tripChatTitle(row),
      memberUserIds: [userId],
    });

    await this.sendTripGuestInvites({
      bookerUserId: userId,
      tripTitle: this.tripChatTitle(row),
      participants: newEntries,
    });

    const trip = await this.getTrip(tripId);
    return {
      ...trip,
      chatConversationId,
      paymentBookingId: created?.id ?? null,
      payment: (created?.payment as Record<string, unknown>) ?? {
        method: 'on_site',
        amount: Number(paymentInput.amount) || 0,
        currency: String(paymentInput.currency || 'USD'),
        status: 'pending',
        transactionId: null,
        paidAt: null,
      },
    };
  }

  private async createTripCardPaymentBooking(args: {
    userId: string;
    tripId: string;
    row: any;
    organizerId: string;
    newEntries: Array<{
      id: string;
      userId: string | null;
      name: string;
      email?: string | null;
      phoneNumber?: string | null;
      certificationLevel?: string | null;
      instructorLanguage?: string | null;
      numberOfDives?: number | null;
      canSwim?: boolean | null;
      heightCm?: number | null;
      weightKg?: number | null;
      lastDiveDate?: string | null;
      requestedCourses?: { id: string; name: string }[];
      isDiving?: boolean;
      priceOptionId?: string;
    }>;
    paymentInput: PaymentDto;
    notes?: string;
    clientRequestId?: string;
    nowIso: string;
    priceOptionId?: string;
    gearRental?: unknown[];
  }): Promise<{
    paymentBookingId: string | null;
    payment: Record<string, unknown> | null;
  }> {
    const {
      userId,
      tripId,
      row,
      organizerId,
      newEntries,
      paymentInput,
      notes,
      clientRequestId,
      nowIso,
      priceOptionId,
      gearRental,
    } = args;
    const startRaw = row.start_date
      ? new Date(row.start_date).toISOString()
      : nowIso;
    const endRaw = row.end_date ? new Date(row.end_date).toISOString() : null;
    const optionId =
      String(priceOptionId ?? '').trim() ||
      String(newEntries[0]?.priceOptionId ?? '').trim() ||
      undefined;
    const noteParts = [
      `trip_id=${tripId}`,
      optionId ? `price_option_id=${optionId}` : '',
      notes?.trim() || '',
    ].filter(Boolean);
    const created = await this.bookingsService.createBooking(userId, {
      diveCenterId: organizerId,
      serviceId: `trip:${tripId}`,
      date: startRaw,
      dateEnd: endRaw ?? undefined,
      startTime: '09:00',
      participants: newEntries.map((e) => ({
        id: e.id,
        userId: e.userId,
        name: e.name,
        email: e.email,
        phoneNumber: e.phoneNumber,
        certificationLevel: e.certificationLevel,
        instructorLanguage: e.instructorLanguage ?? null,
        numberOfDives: e.numberOfDives ?? null,
        canSwim: e.canSwim ?? null,
        heightCm: e.heightCm ?? null,
        weightKg: e.weightKg ?? null,
        lastDiveDate: e.lastDiveDate ?? null,
        ...(e.requestedCourses?.length
          ? { requestedCourses: e.requestedCourses }
          : {}),
        isDiving: e.isDiving !== false,
        ...(optionId ? { priceOptionId: optionId } : {}),
      })),
      gearRental: Array.isArray(gearRental) ? gearRental : undefined,
      payment: {
        method: paymentInput.method,
        amount: paymentInput.amount,
        currency: paymentInput.currency,
        status: 'pending',
        transactionId: String(paymentInput.transactionId).trim(),
        paidAt: null,
      },
      status: 'pending',
      notes: noteParts.join('\n'),
      requestMode: 'manual_approval',
      participantsCount: newEntries.length,
      clientRequestId: clientRequestId?.trim() || undefined,
      priceOptionId: optionId,
    });
    return {
      paymentBookingId: created?.id ?? null,
      payment: (created?.payment as Record<string, unknown>) ?? null,
    };
  }

  /** Idempotent card attach when the user is already on the trip (post-charge retry). */
  private async attachTripCardPaymentBooking(args: {
    userId: string;
    tripId: string;
    row: any;
    organizerId: string;
    newEntries: Array<{
      id: string;
      userId: string | null;
      name: string;
      email?: string | null;
      phoneNumber?: string | null;
      certificationLevel?: string | null;
      instructorLanguage?: string | null;
      numberOfDives?: number | null;
      canSwim?: boolean | null;
      heightCm?: number | null;
      weightKg?: number | null;
      lastDiveDate?: string | null;
      requestedCourses?: { id: string; name: string }[];
      isDiving?: boolean;
      priceOptionId?: string;
    }>;
    paymentInput: PaymentDto;
    notes?: string;
    clientRequestId?: string;
    nowIso: string;
    priceOptionId?: string;
    gearRental?: unknown[];
  }): Promise<{
    paymentBookingId: string | null;
    payment: Record<string, unknown> | null;
  }> {
    const tx = String(args.paymentInput.transactionId ?? '').trim();
    const existing = await this.dataSource.query(
      `
      SELECT id, payment
      FROM bookings
      WHERE user_id = $1
        AND service_id = $2
        AND payment->>'transactionId' = $3
      ORDER BY created_at DESC
      LIMIT 1
      `,
      [args.userId, `trip:${args.tripId}`, tx],
    );
    if (existing?.length) {
      return {
        paymentBookingId: existing[0].id,
        payment: existing[0].payment ?? null,
      };
    }
    // Different PI (or missing) while an active trip booking already exists —
    // do not insert a second paid-capable row for the same seats.
    const activeOther = await this.dataSource.query(
      `
      SELECT id
      FROM bookings
      WHERE user_id = $1
        AND service_id = $2
        AND LOWER(COALESCE(status, '')) NOT IN ('cancelled', 'refunded')
      ORDER BY created_at DESC
      LIMIT 1
      `,
      [args.userId, `trip:${args.tripId}`],
    );
    if (activeOther?.length) {
      throw new ConflictException(
        'You already have an active booking for this trip',
      );
    }
    return this.createTripCardPaymentBooking(args);
  }

  /** Undo spot claim when card payment booking insert fails after UPDATE. */
  private async rollbackTripSpotClaim(
    tripId: string,
    newEntries: Array<{ id: string }>,
    spotsNeeded: number,
  ): Promise<void> {
    const entryIds = newEntries.map((e) => e.id);
    await this.dataSource.query(
      `
      UPDATE trips SET
        participants = COALESCE((
          SELECT jsonb_agg(elem)
          FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) elem
          WHERE NOT (elem->>'id' = ANY($2::text[]))
        ), '[]'::jsonb),
        booked_spots = GREATEST(0, booked_spots - $3::int),
        updated_at = NOW()
      WHERE id = $1
      `,
      [tripId, entryIds, spotsNeeded],
    );
  }

  /** Lightweight lookup for trip group chat (organizer or participant). */
  async getTripChat(
    userId: string,
    tripId: string,
  ): Promise<{ conversationId: string }> {
    const rows = await this.dataSource.query(
      `
      SELECT id, organizer_id, organizer_type, participants,
             country, region, trip_type
      FROM trips WHERE id = $1
      `,
      [tripId],
    );
    if (!rows.length) {
      throw new NotFoundException('Trip not found');
    }
    const row = rows[0];
    const allowed = await this.userHasTripChatAccess(userId, row);
    if (!allowed) {
      throw new ForbiddenException('No access to trip chat');
    }

    let conversationId =
      await this.chatService.findTripGroupConversationId(tripId);

    // Trips booked before group-chat rollout (or with no join yet): create on open.
    if (!conversationId) {
      const memberUserIds = this.parseParticipantsArray(row.participants)
        .map((p) => this.participantUserId(p))
        .filter((id): id is string => Boolean(id));
      if (!memberUserIds.includes(userId)) {
        memberUserIds.push(userId);
      }
      conversationId = await this.ensureTripGroupChat({
        tripId,
        organizerId: String(row.organizer_id || ''),
        organizerType: String(row.organizer_type || ''),
        title: this.tripChatTitle(row),
        memberUserIds,
      });
    }

    if (!conversationId) {
      throw new NotFoundException('Trip chat not found');
    }
    await this.chatService.addUserToTripGroupChat(conversationId, userId);
    return { conversationId };
  }

  private async sendTripGuestInvites(params: {
    bookerUserId: string;
    tripTitle: string;
    participants: Array<{
      name: string;
      email?: string | null;
      userId: string | null;
    }>;
  }): Promise<void> {
    if (!this.mailService.isSmtpConfigured()) {
      return;
    }
    const bookerRows = await this.dataSource.query(
      `
      SELECT email, "firstName", "lastName"
      FROM users WHERE id = $1::uuid LIMIT 1
      `,
      [params.bookerUserId],
    );
    const booker = bookerRows?.[0];
    const bookerEmail = booker?.email
      ? String(booker.email).trim().toLowerCase()
      : '';
    const inviterName = [booker?.firstName, booker?.lastName]
      .map((x: unknown) => (x == null ? '' : String(x).trim()))
      .filter(Boolean)
      .join(' ')
      .trim() || 'Участник DiveHub';

    const seen = new Set<string>();
    for (const p of params.participants) {
      const email = p.email != null ? String(p.email).trim().toLowerCase() : '';
      if (!email || !email.includes('@')) continue;
      if (bookerEmail && email === bookerEmail) continue;
      if (seen.has(email)) continue;
      seen.add(email);
      try {
        await this.mailService.sendTripParticipantInvite({
          to: email,
          inviteeName: p.name,
          inviterName,
          tripTitle: params.tripTitle,
        });
      } catch (err) {
        console.error('sendTripGuestInvites failed', email, err);
      }
    }
  }

  /**
   * True when catalog and/or additional_expenses imply a charge —
   * free join must not consume those seats.
   */
  private tripRequiresPayment(
    priceDetails: unknown,
    additionalExpenses?: unknown,
  ): boolean {
    return tripRequiresPaymentQuote(priceDetails, additionalExpenses);
  }

  /**
   * Honest book quote: structured room/yacht catalogs require `priceOptionId`;
   * otherwise root diving/nonDiving units must be present.
   */
  private assertBookTripQuoteable(
    priceDetails: unknown,
    priceOptionId?: string,
    additionalExpenses?: unknown,
  ): void {
    if (
      !priceDetails ||
      typeof priceDetails !== 'object' ||
      Array.isArray(priceDetails)
    ) {
      // Expense-only trips may omit price_details; quoteTripBookingTotal sums expenses.
      if (tripHasPositiveAdditionalExpenses(additionalExpenses)) {
        return;
      }
      throw new BadRequestException('Trip price is on request');
    }
    const pd = priceDetails as Record<string, unknown>;
    // Throws when catalog needs selection or root/option units are unusable.
    // Null diving + null nonDiving → $0 units (expense-only honesty).
    resolveTripGuestUnitPrices(pd, priceOptionId);
  }

  /** Server-authoritative trip booking total (guests + additional expenses). */
  private quoteTripBookingAmount(
    priceDetails: unknown,
    additionalExpenses: unknown,
    divingFlags: boolean[],
    priceOptionId?: string,
  ): number {
    return quoteTripBookingTotal(
      priceDetails,
      additionalExpenses,
      divingFlags,
      priceOptionId,
    ).amount;
  }

  private parseParticipantsArray(rawParts: unknown): unknown[] {
    if (Array.isArray(rawParts)) return rawParts;
    if (typeof rawParts === 'string') {
      try {
        const parsed = JSON.parse(rawParts) as unknown;
        return Array.isArray(parsed) ? parsed : [];
      } catch {
        return [];
      }
    }
    return [];
  }

  private participantUserId(p: unknown): string | null {
    if (typeof p === 'string') return p;
    if (p && typeof p === 'object' && 'userId' in p) {
      const uid = (p as { userId?: string }).userId;
      return uid ? String(uid) : null;
    }
    return null;
  }

  private tripChatTitle(row: {
    region?: string | null;
    country?: string | null;
    trip_type?: string | null;
    id?: string;
  }): string {
    const parts = [row.region, row.country]
      .map((x) => (x == null ? '' : String(x).trim()))
      .filter(Boolean);
    if (parts.length) return parts.join(', ').slice(0, 255);
    const tt = row.trip_type ? String(row.trip_type) : 'Trip';
    return `${tt} ${row.id || ''}`.trim().slice(0, 255);
  }

  private async resolveOrganizerUserId(
    organizerId: string,
    organizerType: string,
  ): Promise<string | null> {
    const ot = (organizerType || '').toLowerCase();
    if (ot === 'user' && organizerId) return organizerId;
    if (ot === 'dive_center' && organizerId) {
      const owned = await this.dataSource.query(
        `
        SELECT owner_id FROM dive_centers
        WHERE id = $1::uuid AND deleted_at IS NULL
        LIMIT 1
        `,
        [organizerId],
      );
      const ownerId = owned?.[0]?.owner_id;
      return ownerId ? String(ownerId) : null;
    }
    return null;
  }

  private async ensureTripGroupChat(params: {
    tripId: string;
    organizerId: string;
    organizerType: string;
    title: string;
    memberUserIds: string[];
  }): Promise<string | null> {
    const orgUserId = await this.resolveOrganizerUserId(
      params.organizerId,
      params.organizerType,
    );
    const members = [
      ...new Set(
        [orgUserId, ...params.memberUserIds]
          .filter((x): x is string => Boolean(x && String(x).trim()))
          .map((x) => String(x).trim()),
      ),
    ];
    if (!members.length) return null;

    try {
      const conversationId = await this.chatService.createTripGroupChat(
        params.tripId,
        params.title || 'Trip',
        members,
      );
      for (const uid of members) {
        await this.chatService.addUserToTripGroupChat(conversationId, uid);
      }
      return conversationId;
    } catch (err) {
      console.error('ensureTripGroupChat failed', err);
      const existing =
        await this.chatService.findTripGroupConversationId(params.tripId);
      if (existing) {
        for (const uid of members) {
          await this.chatService.addUserToTripGroupChat(existing, uid);
        }
        return existing;
      }
      // Seats are already committed — do not 503 (clients treat that as join/book
      // failure while the roster changed). Return null; clients open chat via
      // GET /trips/:id/chat or show a non-blocking chat warning.
      console.error(
        'ensureTripGroupChat: seats committed but no conversation; returning null',
      );
      return null;
    }
  }

  private async userHasTripChatAccess(
    userId: string,
    row: {
      organizer_id?: string;
      organizer_type?: string;
      participants?: unknown;
    },
  ): Promise<boolean> {
    const organizerId = String(row.organizer_id || '');
    const organizerType = String(row.organizer_type || '').toLowerCase();
    if (organizerType === 'user' && organizerId === userId) return true;
    if (organizerType === 'dive_center' && organizerId) {
      const owned = await this.dataSource.query(
        `
        SELECT 1 FROM dive_centers
        WHERE id = $1::uuid
          AND owner_id = $2::uuid
          AND deleted_at IS NULL
        LIMIT 1
        `,
        [organizerId, userId],
      );
      if (owned?.length) return true;
    }
    return this.parseParticipantsArray(row.participants).some(
      (p) => this.participantUserId(p) === userId,
    );
  }
}
