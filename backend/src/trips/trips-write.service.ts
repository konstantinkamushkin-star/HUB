import {
  BadRequestException,
  ForbiddenException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { InjectDataSource } from '@nestjs/typeorm';
import { DataSource } from 'typeorm';
import { isAdminRole } from '../auth/rbac/admin-roles';
import { Permission, ROLE_PERMISSIONS } from '../auth/rbac/permissions';
import { filterPublicMediaUrls } from '../common/media-url.util';
import { UpdateTripDto } from './dto/update-trip.dto';
import { tripPricingFieldsChanged } from './trip-pricing-freeze.util';

export type CreateTripRowInput = {
  organizerId: string;
  organizerType: 'dive_center' | 'user';
  tripType: 'daily' | 'safari';
  name: string;
  hotelId: string | null;
  yachtId: string | null;
  hotelLabel: string | null;
  yachtLabel: string | null;
  country: string;
  region: string | null;
  startDate: string;
  endDate: string;
  minimumCertificationLevel: string | null;
  minimumDives: number | null;
  description: string;
  photoUrls: string[];
  totalSpots: number;
  nitroxAvailable: boolean;
  equipmentRentalAvailable: boolean;
  groupLeaderId: string | null;
  programDays: unknown[];
  additionalExpenses: unknown[];
  priceDetails: Record<string, unknown>;
  availableCourseIds: string[];
};

/**
 * Прямая запись в таблицу trips (публичный API создания в Nest пока не подключён).
 */
@Injectable()
export class TripsWriteService {
  constructor(
    @InjectDataSource()
    private readonly ds: DataSource,
  ) {}

  async createTrip(input: CreateTripRowInput): Promise<{ id: string }> {
    const q = `
      INSERT INTO trips (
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
        price_details
      ) VALUES (
        $1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11::date, $12::date,
        $13, $14, $15, $16::text[], $17, 0, '[]'::jsonb, $18::uuid[],
        $19, $20, $21, $22::jsonb, $23::jsonb, $24::jsonb
      )
      RETURNING id
    `;
    const rows = await this.ds.query(q, [
      input.organizerId,
      input.organizerType,
      input.tripType,
      input.name.trim(),
      input.hotelId,
      input.yachtId,
      input.hotelLabel,
      input.yachtLabel,
      input.country,
      input.region,
      input.startDate,
      input.endDate,
      input.minimumCertificationLevel,
      input.minimumDives,
      input.description,
      filterPublicMediaUrls(input.photoUrls),
      input.totalSpots,
      input.availableCourseIds?.length ? input.availableCourseIds : [],
      input.nitroxAvailable,
      input.equipmentRentalAvailable,
      input.groupLeaderId,
      JSON.stringify(input.programDays ?? []),
      JSON.stringify(input.additionalExpenses ?? []),
      JSON.stringify(input.priceDetails ?? { currency: 'USD' }),
    ]);
    return { id: rows[0]?.id };
  }

  async assertDiveCenterExists(id: string): Promise<void> {
    const r = await this.ds.query(
      `SELECT 1 FROM dive_centers WHERE id = $1 LIMIT 1`,
      [id],
    );
    if (!r?.length) {
      throw new NotFoundException(`Dive center not found: ${id}`);
    }
  }

  /**
   * Priced center-trip writes: center owner, or global staff with MANAGE_BILLING.
   * Roster `instructor_ids` alone must not create/update/delete priced trips
   * (same rule as courses / center services). Catalog email is not ownership.
   */
  async assertUserCanImportTripsForDiveCenter(
    diveCenterId: string,
    userId: string,
    userRole?: string,
  ): Promise<void> {
    const roleUpper = (userRole ?? '').toUpperCase();
    if (roleUpper === 'SUPER_ADMIN') {
      await this.assertDiveCenterExists(diveCenterId);
      return;
    }
    if (isAdminRole(userRole)) {
      const perms = ROLE_PERMISSIONS[roleUpper] ?? [];
      if (!perms.includes(Permission.MANAGE_BILLING)) {
        throw new ForbiddenException(
          'MANAGE_BILLING permission required to manage center trips as staff',
        );
      }
      await this.assertDiveCenterExists(diveCenterId);
      return;
    }
    const r = await this.ds.query(
      `SELECT id FROM dive_centers
       WHERE id = $1 AND deleted_at IS NULL AND owner_id = $2
       LIMIT 1`,
      [diveCenterId, userId],
    );
    if (!r?.length) {
      // Distinguish missing center vs unauthorized instructor.
      const exists = await this.ds.query(
        `SELECT id FROM dive_centers WHERE id = $1 AND deleted_at IS NULL LIMIT 1`,
        [diveCenterId],
      );
      if (!exists?.length) {
        throw new NotFoundException(`Dive center not found: ${diveCenterId}`);
      }
      throw new ForbiddenException(
        'No permission to manage trips for this dive center',
      );
    }
  }

  /** DIVER_PRO with active subscription — publish trips as organizerType=user (see TRIPS_BACKEND_REQUIREMENTS). */
  async assertUserCanCreateUserTrip(
    userId: string,
    userRole?: string,
  ): Promise<void> {
    const roleUpper = (userRole ?? '').toUpperCase();
    if (roleUpper === 'SUPER_ADMIN') {
      return;
    }
    const rows = await this.ds.query(
      `SELECT role, "subscriptionTier", "subscriptionExpiresAt" FROM users WHERE id = $1 LIMIT 1`,
      [userId],
    );
    if (!rows?.length) {
      throw new ForbiddenException('User not found');
    }
    const row = rows[0] as {
      role?: string;
      subscriptionTier?: string | null;
      subscriptionExpiresAt?: Date | string | null;
    };
    const role = String(row.role ?? '').toUpperCase();
    const tier = String(row.subscriptionTier ?? '').toLowerCase();
    if (role !== 'DIVER_PRO' || tier !== 'active') {
      throw new ForbiddenException(
        'Active PRO subscription required to publish trips as a diver',
      );
    }
    if (row.subscriptionExpiresAt) {
      const expires = new Date(row.subscriptionExpiresAt);
      if (!Number.isNaN(expires.getTime()) && expires < new Date()) {
        throw new ForbiddenException('PRO subscription has expired');
      }
    }
  }

  /**
   * Organizer is either a dive center (owner / MANAGE_BILLING staff) or a user
   * row (organizer_id === userId). Roster instructors cannot mutate priced trips.
   */
  async assertUserCanManageTrip(
    tripId: string,
    userId: string,
    userRole?: string,
  ): Promise<{
    organizerId: string;
    organizerType: string;
    bookedSpots: number;
  }> {
    const r = await this.ds.query(
      `SELECT organizer_id, organizer_type, booked_spots FROM trips WHERE id = $1 LIMIT 1`,
      [tripId],
    );
    if (!r?.length) {
      throw new NotFoundException('Trip not found');
    }
    const row = r[0] as {
      organizer_id: string;
      organizer_type: string;
      booked_spots: string | number;
    };
    const organizerId = String(row.organizer_id ?? '');
    const organizerType = String(row.organizer_type ?? '').toLowerCase();
    const bookedSpots = Number(row.booked_spots) || 0;

    if (organizerType === 'user') {
      if (organizerId === userId) {
        return { organizerId, organizerType, bookedSpots };
      }
      throw new ForbiddenException('You cannot modify this trip');
    }

    if (organizerType === 'dive_center') {
      await this.assertUserCanImportTripsForDiveCenter(
        organizerId,
        userId,
        userRole,
      );
      return { organizerId, organizerType, bookedSpots };
    }

    throw new ForbiddenException('You cannot modify this trip');
  }

  async updateTripById(
    tripId: string,
    dto: UpdateTripDto,
    userId: string,
    userRole?: string,
  ): Promise<{ id: string }> {
    if (dto.endDate < dto.startDate) {
      throw new BadRequestException('endDate must be on or after startDate');
    }
    const { bookedSpots } = await this.assertUserCanManageTrip(
      tripId,
      userId,
      userRole,
    );
    if (dto.totalSpots < bookedSpots) {
      throw new BadRequestException(
        `totalSpots must be at least bookedSpots (${bookedSpots})`,
      );
    }

    const rows = await this.ds.query(`SELECT * FROM trips WHERE id = $1 LIMIT 1`, [
      tripId,
    ]);
    if (!rows?.length) {
      throw new NotFoundException('Trip not found');
    }
    const row = rows[0] as Record<string, unknown>;

    const tripType = dto.tripType;
    let hotelId =
      dto.hotelId === undefined
        ? (row.hotel_id as string | null)
        : dto.hotelId;
    let yachtId =
      dto.yachtId === undefined
        ? (row.yacht_id as string | null)
        : dto.yachtId;
    let hotelLabel =
      dto.hotelLabel === undefined
        ? ((row.hotel_label as string | null) ?? null)
        : dto.hotelLabel?.toString().trim() || null;
    let yachtLabel =
      dto.yachtLabel === undefined
        ? ((row.yacht_label as string | null) ?? null)
        : dto.yachtLabel?.toString().trim() || null;
    if (tripType === 'daily') {
      yachtId = null;
      yachtLabel = null;
    } else {
      hotelId = null;
      hotelLabel = null;
    }

    const region =
      dto.region === undefined
        ? ((row.region as string | null) ?? null)
        : dto.region?.trim() || null;
    const minimumCertificationLevel =
      dto.minimumCertificationLevel === undefined
        ? ((row.minimum_certification_level as string | null) ?? null)
        : dto.minimumCertificationLevel?.trim() || null;
    const minimumDives =
      dto.minimumDives === undefined
        ? row.minimum_dives != null
          ? Number(row.minimum_dives)
          : null
        : dto.minimumDives;
    const nitroxAvailable =
      dto.nitroxAvailable === undefined || dto.nitroxAvailable === null
        ? Boolean(row.nitrox_available)
        : dto.nitroxAvailable;
    const equipmentRentalAvailable =
      dto.equipmentRentalAvailable === undefined ||
      dto.equipmentRentalAvailable === null
        ? Boolean(row.equipment_rental_available)
        : dto.equipmentRentalAvailable;
    const groupLeaderId =
      dto.groupLeaderId === undefined
        ? ((row.group_leader_id as string | null) ?? null)
        : dto.groupLeaderId;

    let programDays: unknown = row.program_days ?? [];
    if (!Array.isArray(programDays)) {
      programDays = [];
    }
    if (dto.programDays !== undefined) {
      programDays = dto.programDays;
    }
    let additionalExpenses: unknown = row.additional_expenses ?? [];
    if (!Array.isArray(additionalExpenses)) {
      additionalExpenses = [];
    }
    if (dto.additionalExpenses !== undefined) {
      additionalExpenses = dto.additionalExpenses;
    }
    let priceDetails: Record<string, unknown> =
      (row.price_details as Record<string, unknown>) || { currency: 'USD' };
    if (dto.priceDetails !== undefined && dto.priceDetails !== null) {
      priceDetails = dto.priceDetails as Record<string, unknown>;
    }

    // Freeze catalog + expenses once guests hold seats / paid quotes —
    // organizers must not silently re-quote under active bookings.
    if (
      tripPricingFieldsChanged({
        dtoAdditionalExpenses: dto.additionalExpenses,
        dtoPriceDetails: dto.priceDetails,
        currentAdditionalExpenses: row.additional_expenses ?? [],
        currentPriceDetails: row.price_details ?? { currency: 'USD' },
      })
    ) {
      const hasActive = await this.tripHasActiveBookings(tripId, bookedSpots);
      if (hasActive) {
        throw new BadRequestException(
          'Cannot change priceDetails or additionalExpenses while the trip has active bookings',
        );
      }
    }

    let photoUrls: string[] = Array.isArray(row.photo_urls)
      ? (row.photo_urls as string[])
      : [];
    if (dto.photoUrls !== undefined) {
      // Reject planted off-origin absolute URLs (Android Coil Bearer exfil fuel).
      photoUrls = filterPublicMediaUrls(dto.photoUrls);
    }
    let availableCourseIds: string[] = Array.isArray(row.available_courses)
      ? (row.available_courses as string[])
      : [];
    if (dto.availableCourseIds !== undefined) {
      availableCourseIds = dto.availableCourseIds;
    }

    await this.ds.query(
      `
      UPDATE trips SET
        trip_type = $2,
        name = $3,
        hotel_id = $4,
        yacht_id = $5,
        hotel_label = $6,
        yacht_label = $7,
        country = $8,
        region = $9,
        start_date = $10::date,
        end_date = $11::date,
        minimum_certification_level = $12,
        minimum_dives = $13,
        description = $14,
        photo_urls = $15::text[],
        total_spots = $16,
        available_courses = $17::uuid[],
        nitrox_available = $18,
        equipment_rental_available = $19,
        group_leader_id = $20,
        program_days = $21::jsonb,
        additional_expenses = $22::jsonb,
        price_details = $23::jsonb,
        updated_at = NOW()
      WHERE id = $1
      `,
      [
        tripId,
        tripType,
        dto.name.trim(),
        hotelId,
        yachtId,
        hotelLabel,
        yachtLabel,
        dto.country.trim(),
        region,
        dto.startDate,
        dto.endDate,
        minimumCertificationLevel,
        minimumDives,
        dto.description.trim(),
        photoUrls,
        dto.totalSpots,
        availableCourseIds,
        nitroxAvailable,
        equipmentRentalAvailable,
        groupLeaderId,
        JSON.stringify(Array.isArray(programDays) ? programDays : []),
        JSON.stringify(
          Array.isArray(additionalExpenses) ? additionalExpenses : [],
        ),
        JSON.stringify(priceDetails ?? { currency: 'USD' }),
      ],
    );

    return { id: tripId };
  }

  /**
   * Seats claimed on the trip row, or any non-cancelled booking for this trip
   * (covers paid orphans that never incremented booked_spots).
   */
  async tripHasActiveBookings(
    tripId: string,
    bookedSpots: number,
  ): Promise<boolean> {
    if (bookedSpots > 0) return true;
    const rows = await this.ds.query(
      `
      SELECT id FROM bookings
      WHERE service_id = $1
        AND status NOT IN ('cancelled', 'refunded')
      LIMIT 1
      `,
      [`trip:${tripId}`],
    );
    return rows.length > 0;
  }

  async deleteTripById(
    tripId: string,
    userId: string,
    userRole?: string,
  ): Promise<void> {
    const { bookedSpots } = await this.assertUserCanManageTrip(
      tripId,
      userId,
      userRole,
    );
    if (bookedSpots > 0) {
      throw new BadRequestException(
        'Cannot delete a trip that already has bookings',
      );
    }
    // Orphan paid (or needs_review) trip bookings may exist without booked_spots
    // if seats were never claimed — do not delete those trips.
    const paidOrphans = await this.ds.query(
      `
      SELECT id FROM bookings
      WHERE service_id = $1
        AND LOWER(COALESCE(payment->>'status', '')) IN ('paid', 'needs_review')
        AND status NOT IN ('cancelled', 'refunded')
      LIMIT 1
      `,
      [`trip:${tripId}`],
    );
    if (paidOrphans?.length) {
      throw new BadRequestException(
        'Cannot delete a trip that has paid or unresolved payment bookings',
      );
    }
    const del = await this.ds.query(
      `DELETE FROM trips WHERE id = $1 RETURNING id`,
      [tripId],
    );
    if (!del?.length) {
      throw new NotFoundException('Trip not found');
    }
  }
}
