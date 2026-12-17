import {
  BadRequestException,
  ConflictException,
  ForbiddenException,
  Injectable,
  Logger,
  NotFoundException,
  ServiceUnavailableException,
} from '@nestjs/common';
import { InjectDataSource } from '@nestjs/typeorm';
import { randomUUID } from 'crypto';
import { DataSource, EntityManager } from 'typeorm';
import { isAdminRole } from '../auth/rbac/admin-roles';
import { Permission, ROLE_PERMISSIONS } from '../auth/rbac/permissions';
import { CreateBookingDto } from './dto/create-booking.dto';
import { BookingsStripeService } from './bookings-stripe.service';
import {
  assertLiveCatalogPriceMatchesIntent,
  assertTripPriceOptionHasCapacity,
  quoteTripBookingTotal,
  resolvePaymentIntentPrice,
  sumPricedGearCatalogTotal,
  tripRequiresPayment,
  tripPriceOptionInventory,
} from './booking-pricing';
import { evaluateOnSiteConfirmHonesty } from './on-site-confirm-honesty';
import { buildRefundPaymentAmounts } from './partial-refund-payment.util';
import {
  bookingDaySpan,
  deriveNeedsEquipmentRental,
  deriveNeedsPrivateInstructor,
  deriveParticipantIsDiving,
  extractGearItemIdsFromRental,
  parseParticipantIsDiving,
  resolveBookingGuests,
  utcDayKey,
  type BookingPaymentAttachContext,
} from './payment-intent-binding';
import { NotificationsService } from '../notifications/notifications.service';
import { PushService } from '../push/push.service';

type BookingStatus =
  | 'pending'
  | 'quoted'
  | 'confirmed'
  | 'completed'
  | 'cancelled'
  | 'refunded'
  | 'needs_review';

/** Non-enumerable flag on createBooking results — controller maps to 201 vs 200. */
export const BOOKING_CREATE_CREATED = Symbol('bookingCreateCreated');

@Injectable()
export class BookingsService {
  private readonly logger = new Logger(BookingsService.name);

  /** Tag mapped booking with whether this call inserted a new row. */
  private tagCreateResult<T extends object>(row: T, created: boolean): T {
    Object.defineProperty(row, BOOKING_CREATE_CREATED, {
      value: created,
      enumerable: false,
      configurable: true,
    });
    return row;
  }

  /** Mapped booking plus center, service, site, and instructor names. */
  private async namedMapRow(row: any): Promise<Record<string, unknown>> {
    const mapped = this.mapRow(row);
    const [named] = await this.attachServiceNames([mapped]);
    return (named ?? mapped) as Record<string, unknown>;
  }

  constructor(
    @InjectDataSource()
    private readonly dataSource: DataSource,
    private readonly bookingsStripe: BookingsStripeService,
    private readonly notificationsService: NotificationsService,
    private readonly pushService: PushService,
  ) {}

  async createBooking(userId: string, dto: CreateBookingDto): Promise<any> {
    const clientRequestId = dto.clientRequestId?.trim() || null;
    const serviceId = String(dto.serviceId ?? '').trim();
    const isTripService = /^trip:/i.test(serviceId);
    const diveCenterId = String(dto.diveCenterId ?? '').trim() || null;
    if (!diveCenterId && !isTripService) {
      throw new BadRequestException('diveCenterId is required');
    }
    if (clientRequestId) {
      const existingForClient = await this.findBookingByClientRequestId(
        userId,
        clientRequestId,
      );
      if (existingForClient) {
        this.assertClientRequestIdPaymentMatches(
          existingForClient,
          dto.payment?.transactionId,
        );
        // Same service/center/amount/date pin as PI idempotency — retry must not
        // look like success for a different catalog hold.
        this.assertPaymentIntentBookingContextMatches(
          existingForClient,
          userId,
          dto,
        );
        await this.rejectOrSettleTerminalIdempotentHit(
          existingForClient,
          'clientRequestId',
        );
        this.logger.log(
          `createBooking: returning existing booking ${existingForClient.id} for clientRequestId ${clientRequestId}`,
        );
        return this.tagCreateResult(await this.namedMapRow(existingForClient), false);
      }
    }

    // Idempotent path: if this PI already funded a booking (e.g. orphan reclaim
    // or a prior create that timed out), return that row instead of failing.
    // Upgrade skeletal orphan-reclaim rows with the client's real booking details.
    const existingForPi = await this.findBookingByPaymentIntentId(
      dto.payment?.transactionId,
    );
    if (existingForPi) {
      if (String(existingForPi.user_id) !== String(userId)) {
        throw new BadRequestException(
          'PaymentIntent is already attached to another booking',
        );
      }
      this.assertPaymentIntentBookingContextMatches(existingForPi, userId, dto);
      if (this.isUpgradeableOrphanSkeleton(existingForPi)) {
        this.logger.log(
          `createBooking: upgrading orphan-reclaim booking ${existingForPi.id} for PI ${dto.payment?.transactionId}`,
        );
        return this.tagCreateResult(
          await this.upgradeOrphanReclaimBooking(userId, existingForPi, dto),
          false,
        );
      }
      await this.rejectOrSettleTerminalIdempotentHit(
        existingForPi,
        'paymentIntent',
      );
      this.logger.log(
        `createBooking: returning existing booking ${existingForPi.id} for PI ${dto.payment?.transactionId}`,
      );
      return this.tagCreateResult(await this.namedMapRow(existingForPi), false);
    }

    const tripMatch = String(dto.serviceId ?? '').match(
      /^trip:([0-9a-f-]{36})$/i,
    );
    // Roster entries resolved before insert (booker-only account link; guests
    // stay null userId — friendship is not consent to join roster/chat).
    let tripParticipants: Awaited<
      ReturnType<BookingsService['buildTripRosterEntries']>
    > | null = null;
    if (tripMatch) {
      await this.assertNotBookingOwnTrip(userId, tripMatch[1]);
      // Block a second active trip booking with a different PI (markPaid would
      // otherwise soft-match the first claim and mark the second paid seatless).
      await this.assertNoDuplicateActiveTripBooking(
        userId,
        tripMatch[1],
        dto.payment?.transactionId,
      );
      const guests = resolveBookingGuests({
        participantsCount: dto.participantsCount,
        participants: dto.participants,
      });
      const priceOptionId = await this.resolveTripPriceOptionIdForBooking(
        dto,
        dto.payment?.transactionId,
      );
      tripParticipants = await this.buildTripRosterEntries(
        userId,
        guests,
        Array.isArray(dto.participants) ? dto.participants : undefined,
        priceOptionId,
      );
    }

    await this.assertInstructorBelongsToCenter(
      diveCenterId,
      dto.instructorId,
    );

    const participantsCount = resolveBookingGuests({
      participantsCount: dto.participantsCount,
      participants: tripParticipants ?? dto.participants,
    });
    // Prefer roster-stamped option (from PI for card); fall back to DTO for on-site.
    const attachPriceOptionId =
      String(tripParticipants?.[0]?.priceOptionId ?? '').trim() ||
      String(dto.priceOptionId ?? '').trim() ||
      undefined;
    // Trip soft-holds via POST /bookings must match bookTrip quote integrity
    // (no $0 / underquoted on-site holds on priced trips).
    if (tripMatch) {
      await this.assertTripCreatePaymentHonest(
        tripMatch[1],
        tripParticipants ?? dto.participants,
        attachPriceOptionId,
        dto.payment,
        diveCenterId,
        dto.gearRental,
      );
    } else {
      // Non-trip on-site: priced course/service (+ gear) must match catalog quote
      // — blocks $0 soft-holds of catalog inventory for ~7d.
      await this.assertOnSiteCatalogPaymentHonest(
        userId,
        diveCenterId,
        dto.serviceId,
        participantsCount,
        dto,
      );
    }
    const payment = await this.sanitizeClientPayment(dto.payment, {
      userId,
      diveCenterId: diveCenterId ?? '',
      serviceId: dto.serviceId,
      participantsCount,
      participants: tripParticipants ?? dto.participants,
      date: dto.date,
      dateEnd: dto.dateEnd,
      equipmentRental: dto.equipmentRental ?? null,
      gearRental: dto.gearRental ?? null,
      instructorPreferences:
        (dto.instructorPreferences as Record<string, unknown> | undefined) ??
        null,
      notes: dto.notes ?? null,
      priceOptionId: attachPriceOptionId,
    });
    const participantsJson = tripParticipants
      ? JSON.stringify(tripParticipants)
      : JSON.stringify(Array.isArray(dto.participants) ? dto.participants : []);
    const guestsForCapacity = participantsCount;

    // Trip roster (incl. cabin/room option capacity): soft-hold immediately for
    // on-site and unpaid card. Soft-hold TTL / cancel / failed markPaid release
    // seats — abandoned PaymentSheets must not hold capacity past TTL.
    // Gear SKUs still defer until payment_intent.succeeded (webhook markPaid).
    const cardMethodsCreate = new Set(['online', 'apple_pay', 'google_pay']);
    const unpaidCard =
      cardMethodsCreate.has(String(payment.method ?? '')) &&
      String(payment.status ?? '').toLowerCase() !== 'paid';

    let rows: any[];
    try {
      // Single TX: catalog capacity lock → insert → gear soft-hold → trip seats.
      // Capacity lock is taken before insert so concurrent creates serialize on
      // the course/service row and cannot both pass the same seat count.
      rows = await this.dataSource.transaction(async (manager) => {
        await this.assertCatalogCapacity(
          manager,
          diveCenterId ?? '',
          dto.serviceId,
          guestsForCapacity,
          dto.date,
        );

        const inserted = await manager.query(
          `
      INSERT INTO bookings (
        user_id,
        dive_center_id,
        service_id,
        dive_site_id,
        instructor_id,
        date,
        date_end,
        start_time,
        participants,
        gear_rental,
        payment,
        status,
        notes,
        booking_type,
        request_mode,
        session_id,
        participants_count,
        instructor_preferences,
        equipment_rental,
        client_request_id
      ) VALUES (
        $1, $2, $3, $4, $5, $6::timestamptz, $7::timestamptz, $8,
        $9::jsonb, $10::jsonb, $11::jsonb, $12, $13, $14, $15, $16,
        $17, $18::jsonb, $19::jsonb, $20
      )
      RETURNING *
      `,
          [
            userId,
            diveCenterId,
            dto.serviceId,
            dto.diveSiteId ?? null,
            dto.instructorId ?? null,
            dto.date,
            dto.dateEnd ?? null,
            dto.startTime,
            participantsJson,
            dto.gearRental ? JSON.stringify(dto.gearRental) : null,
            JSON.stringify(payment),
            'pending',
            this.sanitizeClientBookingNotes(dto.notes),
            dto.bookingType ?? null,
            dto.requestMode ?? null,
            dto.sessionId ?? null,
            participantsCount,
            dto.instructorPreferences
              ? JSON.stringify(dto.instructorPreferences)
              : null,
            dto.equipmentRental ? JSON.stringify(dto.equipmentRental) : null,
            clientRequestId,
          ],
        );
        const bookingId = String(inserted[0].id);

        // Unpaid card: defer gear soft-holds until PaymentIntent succeeds
        // (abandoned PaymentSheets must not lock rental SKUs past settle).
        if (!unpaidCard) {
          await this.reserveGearItemsForBooking(
            bookingId,
            diveCenterId ?? '',
            dto.gearRental,
            manager,
          );
        }

        // On-site + unpaid card trip seats (cabin/room option inventory included):
        // claim inside the TX so insert rolls back on full. Soft-hold TTL frees
        // abandoned unpaid card holds. Already-paid creates claim after commit
        // so a seat miss can refund a persisted booking row.
        if (
          tripMatch &&
          tripParticipants &&
          String(payment.status) !== 'paid'
        ) {
          const seatResult = await this.claimTripSpotsForOrphanReclaim(
            tripMatch[1],
            userId,
            tripParticipants.length,
            tripParticipants,
            manager,
          );
          if (seatResult !== 'claimed' && seatResult !== 'already') {
            throw new BadRequestException(
              seatResult === 'full'
                ? 'Trip is full; could not reserve seats'
                : 'Could not claim trip seats for this booking',
            );
          }
          // Persist seat ids (incl. UUID-drift adoption) for cancel/TTL release.
          await manager.query(
            `
            UPDATE bookings
            SET participants = $2::jsonb, updated_at = NOW()
            WHERE id = $1
            `,
            [bookingId, JSON.stringify(tripParticipants)],
          );
          inserted[0].participants = tripParticipants;
        }

        return inserted;
      });
    } catch (err: unknown) {
      // Race: concurrent create with same clientRequestId and/or PI unique index.
      if (this.isUniqueViolation(err)) {
        if (clientRequestId) {
          const byClient = await this.findBookingByClientRequestId(
            userId,
            clientRequestId,
          );
          if (byClient) {
            this.assertClientRequestIdPaymentMatches(
              byClient,
              dto.payment?.transactionId,
            );
            this.assertPaymentIntentBookingContextMatches(
              byClient,
              userId,
              dto,
            );
            await this.rejectOrSettleTerminalIdempotentHit(
              byClient,
              'clientRequestId',
            );
            return this.tagCreateResult(await this.namedMapRow(byClient), false);
          }
        }
        const byPi = await this.findBookingByPaymentIntentId(
          dto.payment?.transactionId,
        );
        if (byPi && String(byPi.user_id) === String(userId)) {
          this.assertPaymentIntentBookingContextMatches(byPi, userId, dto);
          if (this.isUpgradeableOrphanSkeleton(byPi)) {
            return this.tagCreateResult(
              await this.upgradeOrphanReclaimBooking(userId, byPi, dto),
              false,
            );
          }
          await this.rejectOrSettleTerminalIdempotentHit(byPi, 'paymentIntent');
          return this.tagCreateResult(await this.namedMapRow(byPi), false);
        }
        if (byPi) {
          throw new BadRequestException(
            'PaymentIntent is already attached to another booking',
          );
        }
      }
      throw err;
    }

    const bookingId = String(rows[0].id);

    // Already-paid trip create: claim seats after commit; refund if full.
    if (
      tripMatch &&
      tripParticipants &&
      !unpaidCard &&
      String(payment.status) === 'paid'
    ) {
      const seatResult = await this.claimTripSpotsForOrphanReclaim(
        tripMatch[1],
        userId,
        tripParticipants.length,
        tripParticipants,
      );
      if (seatResult !== 'claimed' && seatResult !== 'already') {
        // refundOverbooked settles Stripe first, then releases gear/seats.
        await this.refundOverbookedTripReclaim(
          bookingId,
          payment,
          seatResult === 'missing' || seatResult === 'error'
            ? seatResult
            : 'full',
          tripMatch[1],
        );
        throw new BadRequestException(
          seatResult === 'full'
            ? 'Trip is full; payment was refunded'
            : 'Could not claim trip seats; payment was refunded',
        );
      }
      await this.persistTripRosterParticipants(bookingId, tripParticipants);
      rows[0].participants = tripParticipants;
    }

    // On-site creates are immediately actionable for the center / instructor.
    const method = String(payment.method ?? 'on_site').toLowerCase();
    if (method === 'on_site' || method === 'onsite' || method === 'cash') {
      await this.notifyCenterStaffOfBookingEvent(
        {
          id: bookingId,
          diveCenterId: diveCenterId ?? undefined,
          instructorId: dto.instructorId ?? null,
          excludeUserId: userId,
        },
        {
          title: 'New on-site booking',
          body: 'A diver created a new on-site booking. Open the app to review.',
        },
        'new_booking',
      );
    }

    return this.tagCreateResult(await this.namedMapRow(rows[0]), true);
  }

  async getBookingsForUser(
    actorId: string,
    actorRole: string | undefined,
    requestedUserId?: string,
  ): Promise<any[]> {
    const targetUserId = requestedUserId?.trim() || actorId;
    // Cross-user booking *list* for ops: MANAGE_USERS or MANAGE_BILLING.
    // Guest email/phone + Stripe PI stay billing-only (SUPPORT must not dump PII).
    const perms = isAdminRole(actorRole)
      ? ROLE_PERMISSIONS[actorRole] ?? []
      : [];
    const canListOtherUsers =
      perms.includes(Permission.MANAGE_USERS) ||
      perms.includes(Permission.MANAGE_BILLING);
    const canSeeBillingPii = perms.includes(Permission.MANAGE_BILLING);
    if (!canListOtherUsers && targetUserId !== actorId) {
      throw new ForbiddenException('You can only view your own bookings');
    }

    const rows = await this.dataSource.query(
      `SELECT * FROM bookings WHERE user_id = $1 ORDER BY created_at DESC`,
      [targetUserId],
    );
    const mappedRows = rows.map((row: any) => {
      const mapped = this.mapRow(row);
      if (targetUserId === actorId || canSeeBillingPii) return mapped;
      // SUPPORT (MANAGE_USERS): list OK, but notes may hold phones/medical/pi_.
      return {
        ...mapped,
        participants: this.stripParticipantContacts(mapped.participants),
        payment: this.stripPaymentSecretsForRosterPeer(mapped.payment),
        notes: null,
      };
    });
    return this.attachServiceNames(mappedRows);
  }

  async getAdminBookings(
    actorId: string,
    actorRole: string | undefined,
    centerId?: string,
  ): Promise<any[]> {
    const centers = await this.resolveAllowedDiveCenters(actorId, actorRole);
    const perms = isAdminRole(actorRole)
      ? ROLE_PERMISSIONS[actorRole] ?? []
      : [];
    // Global list for ops: MANAGE_USERS (SUPPORT) or MANAGE_BILLING.
    // Unredacted guest contacts / Stripe PIs require MANAGE_BILLING only.
    const canListGlobally =
      perms.includes(Permission.MANAGE_BILLING) ||
      perms.includes(Permission.MANAGE_USERS);
    const canSeeBillingPii = perms.includes(Permission.MANAGE_BILLING);

    if (!canListGlobally && !centers.length) {
      throw new ForbiddenException('No booking access for this account');
    }

    const params: any[] = [];
    const where: string[] = [];

    if (canListGlobally) {
      if (centerId?.trim()) {
        params.push(centerId.trim());
        where.push(`dive_center_id = $${params.length}`);
      }
    } else {
      if (centerId?.trim()) {
        const normalized = centerId.trim();
        if (!centers.includes(normalized)) {
          throw new ForbiddenException('No access to this dive center');
        }
        params.push(normalized);
        where.push(`dive_center_id = $${params.length}`);
      } else {
        // Center-scoped staff: owned/assigned centers PLUS own null-center
        // instructor trip holds (previously only visible via /instructor/bookings).
        params.push(centers);
        const centersParam = params.length;
        params.push(actorId);
        where.push(
          `(dive_center_id = ANY($${centersParam}::uuid[]) OR (dive_center_id IS NULL AND instructor_id = $${params.length}::uuid))`,
        );
      }
    }

    const whereSql = where.length ? `WHERE ${where.join(' AND ')}` : '';
    const rows = await this.dataSource.query(
      `SELECT * FROM bookings ${whereSql} ORDER BY created_at DESC`,
      params,
    );

    // Roster instructors may list center bookings for schedule, but must not
    // receive guest email/phone (owner / billing admin keep full contacts).
    // SUPPORT global list: same redaction unless MANAGE_BILLING.
    let ownedCenterIds = new Set<string>();
    if (!canListGlobally) {
      const owned = await this.dataSource.query(
        `SELECT id FROM dive_centers WHERE owner_id = $1 AND deleted_at IS NULL`,
        [actorId],
      );
      ownedCenterIds = new Set(
        (owned as { id: string }[]).map((r) => String(r.id)),
      );
    }

    const mappedRows = rows.map((row: any) => {
      const mapped = this.mapRow(row);
      if (canSeeBillingPii) return mapped;
      if (canListGlobally) {
        // SUPPORT global list: same redaction as roster peers for notes.
        return {
          ...mapped,
          participants: this.stripParticipantContacts(mapped.participants),
          payment: this.stripPaymentSecretsForRosterPeer(mapped.payment),
          notes: null,
        };
      }
      const cid = String(row.dive_center_id ?? '').trim();
      const ownsCenter = cid !== '' && ownedCenterIds.has(cid);
      const ownsInstructorHold =
        !cid && String(row.instructor_id ?? '').trim() === actorId;
      if (ownsCenter || ownsInstructorHold) return mapped;
      const isAssigned =
        String(row.instructor_id ?? '').trim() === actorId;
      // Roster peers: schedule OK. Never expose Stripe PI ids. Ops notes only for
      // the assigned instructor (other peers must not read negotiation/PII notes).
      return {
        ...mapped,
        participants: this.stripParticipantContacts(mapped.participants),
        notes: isAssigned ? mapped.notes : null,
        payment: this.stripPaymentSecretsForRosterPeer(mapped.payment),
      };
    });
    return this.attachServiceNames(mappedRows);
  }

  async getInstructorBookings(
    actorId: string,
    actorRole: string | undefined,
  ): Promise<any[]> {
    // Assigned bookings for this instructor only. Center owners also see all
    // bookings at centers they own (schedule overview) — peer instructors do not.
    const ownedCenters = await this.dataSource.query(
      `SELECT id FROM dive_centers WHERE owner_id = $1 AND deleted_at IS NULL`,
      [actorId],
    );
    const ownedIds = (ownedCenters as { id: string }[]).map((r) => String(r.id));

    const ownedSet = new Set(ownedIds);
    if (ownedIds.length) {
      const rows = await this.dataSource.query(
        `SELECT * FROM bookings
         WHERE instructor_id = $1 OR dive_center_id = ANY($2::uuid[])
         ORDER BY date ASC`,
        [actorId, ownedIds],
      );
      // Full mapRow only for centers the actor owns. Assigned-at-other-center
      // rows must not leak guest email/phone or Stripe PI (same bar as
      // assigned-only schedule / admin roster peer redaction).
      const mappedRows = rows.map((row: any) => {
        const mapped = this.mapRow(row);
        const centerId = String(row.dive_center_id ?? '').trim();
        if (centerId && ownedSet.has(centerId)) {
          return mapped;
        }
        return {
          ...mapped,
          participants: this.stripParticipantContacts(mapped.participants),
          payment: this.stripPaymentSecretsForRosterPeer(mapped.payment),
        };
      });
      return this.attachServiceNames(mappedRows);
    }

    const rows = await this.dataSource.query(
      `SELECT * FROM bookings WHERE instructor_id = $1 ORDER BY date ASC`,
      [actorId],
    );
    // Assigned-only schedule: keep notes needed for the dive, strip contacts + Stripe PI.
    const mappedRows = rows.map((row: any) => {
      const mapped = this.mapRow(row);
      return {
        ...mapped,
        participants: this.stripParticipantContacts(mapped.participants),
        payment: this.stripPaymentSecretsForRosterPeer(mapped.payment),
      };
    });
    return this.attachServiceNames(mappedRows);
  }

  async updateBookingStatus(
    bookingId: string,
    nextStatus: BookingStatus,
    actorId: string,
    actorRole: string | undefined,
    finalPriceAmount?: number,
    finalPriceCurrency?: string,
    manualVerificationNote?: string,
  ): Promise<any> {
    // Auth against a fresh row, then serialize status writes so concurrent
    // cancel vs complete cannot both apply (lost-update).
    const bookingForAuth = await this.getBookingRowOrThrow(bookingId);
    await this.assertCanManageBooking(bookingForAuth, actorId, actorRole);

    const shouldApplyManualPrice =
      finalPriceAmount !== undefined && Number.isFinite(finalPriceAmount);

    // Cancel/refund/manual price are financial writes — center owners / billing
    // admins only, not every instructor on the roster.
    if (
      nextStatus === 'cancelled' ||
      nextStatus === 'refunded' ||
      shouldApplyManualPrice
    ) {
      await this.assertCanSettleBookingFinancials(
        bookingForAuth,
        actorId,
        actorRole,
      );
    }

    // Quoted / confirm / complete advance money or seat lifecycle — assigned
    // instructor or center owner (same bar as POST /instructor/.../complete).
    // Roster peers must not pending→quoted (or confirm/complete) for others.
    if (
      nextStatus === 'quoted' ||
      nextStatus === 'confirmed' ||
      nextStatus === 'completed'
    ) {
      await this.assertCanAccessAsInstructor(
        bookingForAuth,
        actorId,
        actorRole,
      );
    }

    // Phase 1: lock + validate under TX (no Stripe — refund must not roll back).
    const plan = await this.dataSource.transaction(async (manager) => {
      const locked = await manager.query(
        `SELECT * FROM bookings WHERE id = $1 FOR UPDATE`,
        [bookingId],
      );
      if (!locked.length) {
        throw new NotFoundException('Booking not found');
      }
      const booking = locked[0];
      const expectedStatus = String(booking.status ?? '') as BookingStatus;

      this.assertTransitionAllowed(expectedStatus, nextStatus);

      const currentPayment =
        booking.payment && typeof booking.payment === 'object'
          ? { ...booking.payment }
          : {};

      // Card bookings must not be confirmed/completed while Stripe capture is still pending.
      if (nextStatus === 'confirmed' || nextStatus === 'completed') {
        this.assertCardBookingPaidIfRequired(currentPayment, nextStatus);
      }

      return {
        booking,
        expectedStatus,
        currentPayment,
      };
    });

    // On-site confirm/complete: re-assert live catalog vs payment.amount (or
    // require manual_verified_price / verification note when amount diverges).
    if (nextStatus === 'confirmed' || nextStatus === 'completed') {
      await this.assertOnSiteConfirmPaymentHonest(plan.booking, plan.currentPayment, {
        finalPriceAmount: shouldApplyManualPrice
          ? Number(finalPriceAmount)
          : undefined,
        finalPriceCurrency: shouldApplyManualPrice
          ? finalPriceCurrency
          : undefined,
        manualVerificationNote,
      });
      // Safety net: paid/confirmed rows with concrete SKUs must soft-hold
      // center_gear_items (idempotent if already reserved at create / markPaid).
      const confirmGear = this.extractGearItemIds(plan.booking.gear_rental);
      if (confirmGear.length) {
        await this.reserveGearItemsForBooking(
          String(plan.booking.id),
          String(plan.booking.dive_center_id ?? ''),
          plan.booking.gear_rental,
        );
      }
    }

    let nextPayment: Record<string, unknown> = shouldApplyManualPrice
      ? {
          ...plan.currentPayment,
          amount: Number(finalPriceAmount),
          currency:
            finalPriceCurrency?.trim().toUpperCase() ||
            String(plan.currentPayment.currency ?? 'USD'),
        }
      : { ...plan.currentPayment };

    // Phase 2: Stripe settle OUTSIDE any DB transaction so a later Conflict /
    // seat-release failure cannot undo a completed refund/cancel on Stripe.
    if (nextStatus === 'cancelled' || nextStatus === 'refunded') {
      nextPayment = await this.settleStripeOnCancelOrRefund(nextPayment);
    }

    const manualLines: string[] = [];
    if (shouldApplyManualPrice) {
      manualLines.push(
        `manual_verified_price=${Number(finalPriceAmount).toFixed(2)} ${
          finalPriceCurrency?.trim().toUpperCase() ||
          String(plan.currentPayment.currency ?? 'USD')
        }`,
      );
    }
    if (manualVerificationNote?.trim()) {
      manualLines.push(`manual_note=${manualVerificationNote.trim()}`);
    }
    const existingNotes = String(plan.booking.notes ?? '').trim();
    const mergedNotes = manualLines.length
      ? [existingNotes, ...manualLines].filter(Boolean).join('\n')
      : existingNotes || null;

    // Phase 3: apply status + release capacity. If concurrent conflict after
    // Stripe already settled, still persist payment settlement on the row.
    const mapped = await this.dataSource.transaction(async (manager) => {
      const locked = await manager.query(
        `SELECT * FROM bookings WHERE id = $1 FOR UPDATE`,
        [bookingId],
      );
      if (!locked.length) {
        throw new NotFoundException('Booking not found');
      }
      const booking = locked[0];
      const liveStatus = String(booking.status ?? '') as BookingStatus;

      const updated = await manager.query(
        `
        UPDATE bookings
        SET status = $2, payment = $3::jsonb, notes = $4, updated_at = NOW()
        WHERE id = $1 AND status = $5
        RETURNING *
        `,
        [
          bookingId,
          nextStatus,
          JSON.stringify(nextPayment),
          mergedNotes,
          plan.expectedStatus,
        ],
      );
      if (updated.length) {
        if (nextStatus === 'cancelled' || nextStatus === 'refunded') {
          await this.releaseTripSpotsForBooking(updated[0], manager);
          await this.releaseGearItemsForBooking(String(booking.id), manager);
        }
        return this.mapRow(updated[0]);
      }

      // Status raced after Stripe settle — money already left. Never leave a
      // refunded/cancelled PI while booking stays completed/confirmed with seats.
      const settledPay = String(nextPayment.status ?? '').toLowerCase();
      if (
        (nextStatus === 'cancelled' || nextStatus === 'refunded') &&
        (settledPay === 'refunded' || settledPay === 'cancelled')
      ) {
        const terminalStatus: BookingStatus =
          settledPay === 'refunded' ? 'refunded' : 'cancelled';
        const liveLower = String(liveStatus ?? '').toLowerCase();
        if (liveLower === 'cancelled' || liveLower === 'refunded') {
          // Already terminal (peer cancel/refund) — sync payment JSON only.
          const patched = await manager.query(
            `
            UPDATE bookings
            SET payment = $2::jsonb, updated_at = NOW()
            WHERE id = $1
            RETURNING *
            `,
            [bookingId, JSON.stringify(nextPayment)],
          );
          if (patched.length) {
            this.logger.warn(
              `Booking ${bookingId} already terminal (${liveStatus}); synced Stripe settlement after race`,
            );
            return this.mapRow(patched[0]);
          }
        } else {
          // Force terminal + release capacity — e.g. complete won the status race.
          const forced = await manager.query(
            `
            UPDATE bookings
            SET status = $2, payment = $3::jsonb, updated_at = NOW()
            WHERE id = $1
              AND LOWER(COALESCE(status, '')) NOT IN ('cancelled', 'refunded')
            RETURNING *
            `,
            [bookingId, terminalStatus, JSON.stringify(nextPayment)],
          );
          if (forced.length) {
            await this.releaseTripSpotsForBooking(forced[0], manager);
            await this.releaseGearItemsForBooking(String(bookingId), manager);
            this.logger.warn(
              `Booking ${bookingId} status raced (${liveStatus}→${terminalStatus}); forced terminal after Stripe settle + released capacity`,
            );
            return this.mapRow(forced[0]);
          }
          // Concurrent peer already terminal — payment-only sync.
          const patched = await manager.query(
            `
            UPDATE bookings
            SET payment = $2::jsonb, updated_at = NOW()
            WHERE id = $1
            RETURNING *
            `,
            [bookingId, JSON.stringify(nextPayment)],
          );
          if (patched.length) {
            return this.mapRow(patched[0]);
          }
        }
      }

      throw new ConflictException(
        'Booking status changed concurrently; refresh and retry',
      );
    });

    const [namedMapped] = await this.attachServiceNames([mapped]);
    const bookingOut = namedMapped ?? mapped;

    // Notify when status is the requested transition, or when we forced
    // terminal cancel/refund after a post-Stripe race (money already settled).
    const mappedStatus = String(bookingOut.status ?? '');
    if (
      mappedStatus === nextStatus ||
      ((nextStatus === 'cancelled' || nextStatus === 'refunded') &&
        (mappedStatus === 'cancelled' || mappedStatus === 'refunded'))
    ) {
      await this.notifyBookingOwnerOfStatusChange(
        bookingOut,
        mappedStatus as BookingStatus,
      );
    }
    // Assigned instructors / roster must not learn Stripe PI ids from the
    // mutation response (list already redacts; keep the same bar here).
    return this.redactBookingForNonOwnerActor(
      bookingOut,
      plan.booking,
      actorId,
      actorRole,
    );
  }

  /**
   * Inbox + push for the booking owner when staff/webhook changes status.
   * Always pass data.type = booking so PushService honors bookingReminders.
   */
  private async notifyBookingOwnerOfStatusChange(
    booking: { id?: string; userId?: string; status?: string },
    nextStatus: BookingStatus,
  ): Promise<void> {
    const copy = this.bookingStatusNotifyCopy(nextStatus);
    if (!copy) {
      return;
    }
    await this.notifyBookingOwner(booking, copy, 'booking');
  }

  /**
   * Inbox + push when Stripe marks a booking paid (webhook / orphan reclaim).
   */
  private async notifyBookingOwnerPaymentReceived(booking: {
    id?: string;
    userId?: string;
  }): Promise<void> {
    await this.notifyBookingOwner(
      booking,
      {
        title: 'Payment received',
        body: 'Your dive booking payment was received. Open the app for details.',
      },
      'booking',
    );
  }

  /**
   * Inbox + push for scheduled booking_reminder (24h / day-of).
   */
  private async notifyBookingOwnerReminder(
    booking: { id?: string; userId?: string },
    kind: 'h24' | 'dayOf',
  ): Promise<void> {
    const copy =
      kind === 'h24'
        ? {
            title: 'Dive tomorrow',
            body: 'Your dive booking is about 24 hours away. Check the app for details.',
          }
        : {
            title: 'Dive today',
            body: 'Your dive booking is today. Open the app for time and details.',
          };
    await this.notifyBookingOwner(booking, copy, 'booking_reminder');
  }

  private async notifyBookingOwner(
    booking: { id?: string; userId?: string },
    copy: { title: string; body: string },
    type: 'booking' | 'booking_reminder',
  ): Promise<void> {
    const userId = String(booking?.userId ?? '').trim();
    const bookingId = String(booking?.id ?? '').trim();
    if (!userId || !bookingId) {
      return;
    }
    const actionUrl = `divehub://bookings?bookingId=${bookingId}`;
    try {
      await this.notificationsService.createForUser(userId, {
        type,
        title: copy.title,
        message: copy.body,
        icon: 'calendar',
        actionUrl,
      });
    } catch (e) {
      this.logger.warn(
        `booking ${type} inbox notify failed: ${e instanceof Error ? e.message : String(e)}`,
      );
    }
    try {
      await this.pushService.notifyUsers([userId], copy.title, copy.body, {
        type,
        bookingId,
        actionUrl,
      });
    } catch (e) {
      this.logger.warn(
        `booking ${type} push notify failed: ${e instanceof Error ? e.message : String(e)}`,
      );
    }
  }

  /**
   * Inbox + push when payment escalates to needs_review (mismatch / dispute).
   * Uses type=booking so bookingReminders applies; money-adjacent ops signal.
   */
  private async notifyBookingOwnerPaymentNeedsReview(
    booking: { id?: string; userId?: string },
    reason: string,
  ): Promise<void> {
    const isDispute = /dispute/i.test(reason);
    await this.notifyBookingOwner(
      booking,
      isDispute
        ? {
            title: 'Payment dispute',
            body: 'A payment dispute was opened on your dive booking. Open the app or contact support.',
          }
        : {
            title: 'Payment needs review',
            body: 'Your dive booking payment needs review. Open the app for details or contact support.',
          },
      'booking',
    );
  }

  /**
   * Notify dive-center owner (+ assigned instructor) of a booking event.
   * Push type center_booking / booking_payment_review → master switch only
   * (not bookingReminders — staff alerts must not depend on diver prefs).
   */
  private async notifyCenterStaffOfBookingEvent(
    booking: {
      id?: string;
      diveCenterId?: string;
      instructorId?: string | null;
      excludeUserId?: string | null;
    },
    copy: { title: string; body: string },
    kind: 'new_booking' | 'payment_review',
  ): Promise<void> {
    const bookingId = String(booking?.id ?? '').trim();
    if (!bookingId) {
      return;
    }
    const diveCenterId = String(booking?.diveCenterId ?? '').trim();
    const recipients = diveCenterId
      ? await this.resolveCenterNotifyUserIds(diveCenterId, {
          instructorId: booking.instructorId,
          excludeUserId: booking.excludeUserId,
        })
      : (() => {
          // Instructor/user trip hold: no center — notify assigned instructor.
          const instructorId = String(booking.instructorId ?? '').trim();
          const exclude = String(booking.excludeUserId ?? '').trim();
          if (!instructorId || instructorId === exclude) return [] as string[];
          return [instructorId];
        })();
    if (!recipients.length) {
      return;
    }
    const type =
      kind === 'payment_review' ? 'booking_payment_review' : 'center_booking';
    // Staff land on admin bookings — not diver My Bookings (`divehub://bookings`).
    const actionUrl = `divehub://admin_bookings?bookingId=${bookingId}`;
    for (const userId of recipients) {
      try {
        await this.notificationsService.createForUser(userId, {
          type,
          title: copy.title,
          message: copy.body,
          icon: 'calendar',
          actionUrl,
        });
      } catch (e) {
        this.logger.warn(
          `center ${type} inbox notify failed: ${e instanceof Error ? e.message : String(e)}`,
        );
      }
    }
    try {
      await this.pushService.notifyUsers(recipients, copy.title, copy.body, {
        type,
        bookingId,
        diveCenterId: diveCenterId || undefined,
        actionUrl,
      });
    } catch (e) {
      this.logger.warn(
        `center ${type} push notify failed: ${e instanceof Error ? e.message : String(e)}`,
      );
    }
  }

  /** Center owner + assigned instructor (not full roster — avoid spam). */
  private async resolveCenterNotifyUserIds(
    diveCenterId: string,
    opts?: {
      instructorId?: string | null;
      excludeUserId?: string | null;
    },
  ): Promise<string[]> {
    const rows = await this.dataSource.query(
      `
      SELECT owner_id
      FROM dive_centers
      WHERE id = $1::uuid AND deleted_at IS NULL
      LIMIT 1
      `,
      [diveCenterId],
    );
    const ids = new Set<string>();
    if (rows.length) {
      const ownerId = String(rows[0].owner_id ?? '').trim();
      if (ownerId) {
        ids.add(ownerId);
      }
    }
    const instructorId = String(opts?.instructorId ?? '').trim();
    if (instructorId) {
      ids.add(instructorId);
    }
    const exclude = String(opts?.excludeUserId ?? '').trim();
    if (exclude) {
      ids.delete(exclude);
    }
    return [...ids];
  }

  private bookingStatusNotifyCopy(
    status: BookingStatus,
  ): { title: string; body: string } | null {
    switch (status) {
      case 'quoted':
        return {
          title: 'Booking quote ready',
          body: 'Your dive booking has a new quote. Open the app to review.',
        };
      case 'confirmed':
        return {
          title: 'Booking confirmed',
          body: 'Your dive booking is confirmed. See you underwater!',
        };
      case 'completed':
        return {
          title: 'Booking completed',
          body: 'Your dive booking was marked completed. Thanks for diving with us.',
        };
      case 'cancelled':
        return {
          title: 'Booking cancelled',
          body: 'Your dive booking was cancelled. Check the app for details.',
        };
      case 'refunded':
        return {
          title: 'Booking refunded',
          body: 'Your dive booking payment was refunded. Check the app for details.',
        };
      default:
        return null;
    }
  }

  /**
   * Cron: send booking_reminder (24h-before + day-of) for confirmed bookings.
   * PushService filters by bookingReminders; reminder_state prevents duplicates.
   */
  async processBookingReminders(): Promise<{ h24: number; dayOf: number }> {
    const counts = { h24: 0, dayOf: 0 };
    const h24Rows = await this.dataSource.query(
      `
      SELECT id, user_id
      FROM bookings
      WHERE status = 'confirmed'
        AND (reminder_state->>'h24') IS NULL
        AND date > NOW() + INTERVAL '23 hours'
        AND date <= NOW() + INTERVAL '25 hours'
      ORDER BY date ASC
      LIMIT 200
      `,
    );
    for (const row of h24Rows) {
      const claimed = await this.claimReminderSlot(String(row.id), 'h24');
      if (!claimed) continue;
      await this.notifyBookingOwnerReminder(
        { id: String(row.id), userId: String(row.user_id) },
        'h24',
      );
      counts.h24 += 1;
    }

    // Day-of window uses the diver's profile timezone when set (else UTC),
    // so evening local dives are not missed / early-fired on UTC date boundaries.
    // Invalid IANA zones abort AT TIME ZONE — fall back to UTC-only query.
    let dayOfRows: { id: string; user_id: string }[] = [];
    try {
      dayOfRows = await this.dataSource.query(
        `
        SELECT b.id, b.user_id
        FROM bookings b
        JOIN users u ON u.id = b.user_id
        WHERE b.status = 'confirmed'
          AND (b.reminder_state->>'dayOf') IS NULL
          AND (
            b.date AT TIME ZONE COALESCE(NULLIF(TRIM(u.timezone), ''), 'UTC')
          )::date
            = (
              NOW() AT TIME ZONE COALESCE(NULLIF(TRIM(u.timezone), ''), 'UTC')
            )::date
          AND b.date > NOW() - INTERVAL '1 hour'
          AND b.date <= NOW() + INTERVAL '20 hours'
        ORDER BY b.date ASC
        LIMIT 200
        `,
      );
    } catch (e) {
      this.logger.warn(
        `booking dayOf reminder tz query failed; UTC fallback: ${
          e instanceof Error ? e.message : String(e)
        }`,
      );
      dayOfRows = await this.dataSource.query(
        `
        SELECT id, user_id
        FROM bookings
        WHERE status = 'confirmed'
          AND (reminder_state->>'dayOf') IS NULL
          AND (date AT TIME ZONE 'UTC')::date = (NOW() AT TIME ZONE 'UTC')::date
          AND date > NOW() - INTERVAL '1 hour'
          AND date <= NOW() + INTERVAL '20 hours'
        ORDER BY date ASC
        LIMIT 200
        `,
      );
    }
    for (const row of dayOfRows) {
      const claimed = await this.claimReminderSlot(String(row.id), 'dayOf');
      if (!claimed) continue;
      await this.notifyBookingOwnerReminder(
        { id: String(row.id), userId: String(row.user_id) },
        'dayOf',
      );
      counts.dayOf += 1;
    }

    if (counts.h24 || counts.dayOf) {
      this.logger.log(
        `booking reminders sent: h24=${counts.h24} dayOf=${counts.dayOf}`,
      );
    }
    return counts;
  }

  private async claimReminderSlot(
    bookingId: string,
    kind: 'h24' | 'dayOf',
  ): Promise<boolean> {
    const patch = JSON.stringify({ [kind]: new Date().toISOString() });
    const updated = await this.dataSource.query(
      `
      UPDATE bookings
      SET reminder_state = COALESCE(reminder_state, '{}'::jsonb) || $2::jsonb,
          updated_at = NOW()
      WHERE id = $1
        AND (reminder_state->>$3) IS NULL
      RETURNING id
      `,
      [bookingId, patch, kind],
    );
    return Array.isArray(updated) && updated.length > 0;
  }

  /**
   * Look up a booking row by Stripe PaymentIntent id (`payment.transactionId`).
   */
  async findBookingByPaymentIntentId(
    paymentIntentId: string | null | undefined,
  ): Promise<any | null> {
    const pi = paymentIntentId?.trim();
    if (!pi || !pi.startsWith('pi_') || pi.includes('_secret_')) {
      return null;
    }
    const rows = await this.dataSource.query(
      `
      SELECT * FROM bookings
      WHERE payment->>'transactionId' = $1
      LIMIT 1
      `,
      [pi],
    );
    return rows.length ? rows[0] : null;
  }

  /**
   * Reclaim a succeeded PaymentIntent that never got a booking row
   * (client confirmed Stripe, then create booking failed / never ran).
   *
   * Creates a pending booking from PI metadata and marks payment paid.
   * Idempotent: if a booking already has this transactionId, returns it
   * (and marks paid if still pending).
   *
   * @param actorUserId when set (user reclaim), must match PI metadata userId
   * @param asAdmin skip user ownership check (admin reclaim)
   */
  async reclaimOrphanPaymentIntent(
    paymentIntentId: string,
    opts?: { actorUserId?: string; asAdmin?: boolean },
  ): Promise<{ booking: any; created: boolean }> {
    const pi = paymentIntentId?.trim();
    if (!pi || !pi.startsWith('pi_') || pi.includes('_secret_')) {
      throw new BadRequestException('Invalid PaymentIntent id');
    }

    const existing = await this.findBookingByPaymentIntentId(pi);
    if (existing) {
      if (
        opts?.actorUserId &&
        !opts.asAdmin &&
        String(existing.user_id) !== String(opts.actorUserId)
      ) {
        throw new ForbiddenException(
          'PaymentIntent booking belongs to another user',
        );
      }
      await this.rejectTerminalOrphanReclaimHit(existing, pi);
      const marked = await this.markPaidByPaymentIntentId(pi);
      const row = marked
        ? ((await this.findBookingByPaymentIntentId(pi)) ?? existing)
        : existing;
      return { booking: await this.namedMapRow(row), created: false };
    }

    const stripe = this.bookingsStripe.getStripe();
    if (!stripe) {
      throw new BadRequestException('Stripe is not configured');
    }
    const intent = await stripe.paymentIntents.retrieve(pi);
    if (intent.status !== 'succeeded') {
      throw new BadRequestException(
        `PaymentIntent is not succeeded (${intent.status})`,
      );
    }

    const meta = (intent.metadata ?? {}) as Record<string, string>;
    const userId = String(meta.userId ?? '').trim();
    const diveCenterId = String(meta.diveCenterId ?? '').trim();
    const serviceIdMeta = String(meta.serviceId ?? '').trim();
    const courseId = String(meta.courseId ?? '').trim();
    const tripId = String(meta.tripId ?? '').trim();
    const guests = Math.max(1, Math.min(200, Number(meta.guests) || 1));
    const days = Math.max(1, Math.min(365, Number(meta.days) || 1));
    const currency = String(intent.currency || meta.currency || 'usd')
      .trim()
      .toUpperCase();
    const amountCents =
      intent.amount_received > 0 ? intent.amount_received : intent.amount;
    const amount = amountCents / 100;

    // Ownership before any settle/refund — never let a peer force-refund a
    // stranger's succeeded PI by probing catalog mismatch / broken metadata.
    if (
      userId &&
      opts?.actorUserId &&
      !opts.asAdmin &&
      String(opts.actorUserId) !== userId
    ) {
      throw new ForbiddenException(
        'PaymentIntent does not belong to this user',
      );
    }

    if (!userId || !diveCenterId) {
      // Succeeded PI with broken metadata would otherwise 400 forever (webhook
      // stops retrying) while capture stays live. Settle first, then reject.
      await this.settleSucceededPiWithoutBookingOrRetry(
        pi,
        amount,
        currency,
        'metadata missing userId/diveCenterId',
      );
      throw new BadRequestException(
        'PaymentIntent metadata missing userId/diveCenterId; payment was refunded',
      );
    }

    // Live catalog TOCTOU: never trust a stale succeeded PI vs current prices.
    // Mismatch → refund (no booking row yet) so seats are not granted at old charge.
    await this.assertLiveCatalogOrRefundSucceededPi(
      pi,
      meta,
      amountCents,
      currency,
      { amount, currency, status: 'paid', transactionId: pi },
    );

    let serviceId = serviceIdMeta;
    if (!serviceId && courseId) serviceId = courseId;
    if (!serviceId && tripId) serviceId = `trip:${tripId}`;
    if (!serviceId) {
      await this.settleSucceededPiWithoutBookingOrRetry(
        pi,
        amount,
        currency,
        'metadata missing serviceId/courseId/tripId',
      );
      throw new BadRequestException(
        'PaymentIntent metadata missing serviceId/courseId/tripId; payment was refunded',
      );
    }

    let dateIso: string;
    let dateEndIso: string | null = null;
    let provisionalDate = false;

    // Prefer PI metadata dates (bound at create) over trip lookup / provisional today.
    // Date span must match priced `days` — otherwise reclaim would under/over-serve
    // a per_day quote that attach would have rejected.
    const metaStart = meta.bookingDate ? new Date(meta.bookingDate) : null;
    const metaEnd = meta.bookingDateEnd
      ? new Date(meta.bookingDateEnd)
      : null;
    if (metaStart && Number.isFinite(metaStart.getTime())) {
      dateIso = metaStart.toISOString();
      if (metaEnd && Number.isFinite(metaEnd.getTime())) {
        dateEndIso = metaEnd.toISOString();
        const span = bookingDaySpan(dateIso, dateEndIso);
        if (span !== days) {
          await this.settleSucceededPiWithoutBookingOrRetry(
            pi,
            amount,
            currency,
            `date span (${span}) != priced days (${days})`,
          );
          throw new BadRequestException(
            `PaymentIntent date span (${span}) does not match priced days (${days}); payment was refunded`,
          );
        }
      } else if (days > 1) {
        // Match attach fail-closed: never invent dateEnd from days-1 (that
        // yields bookingDaySpan = days-1 and under-scopes a paid multi-day PI).
        await this.settleSucceededPiWithoutBookingOrRetry(
          pi,
          amount,
          currency,
          'metadata missing bookingDateEnd for multi-day reclaim',
        );
        throw new BadRequestException(
          'PaymentIntent metadata missing bookingDateEnd; payment was refunded',
        );
      }
    } else if (tripId) {
      const trips = await this.dataSource.query(
        `SELECT start_date, end_date FROM trips WHERE id = $1 LIMIT 1`,
        [tripId],
      );
      if (trips.length) {
        dateIso = new Date(trips[0].start_date).toISOString();
        dateEndIso = trips[0].end_date
          ? new Date(trips[0].end_date).toISOString()
          : null;
      } else {
        provisionalDate = true;
        dateIso = new Date().toISOString();
      }
    } else {
      // Course/service capacity is day-keyed. A succeeded PI without bookingDate
      // must not claim seats on "today" (wrong-day overbook / underbook). Refund.
      await this.settleSucceededPiWithoutBookingOrRetry(
        pi,
        amount,
        currency,
        'metadata missing bookingDate for course/service reclaim',
      );
      throw new BadRequestException(
        'PaymentIntent metadata missing bookingDate; payment was refunded',
      );
    }

    const needsEquipment = meta.needsEquipmentRental === 'true';
    const reclaimGearIds = String(meta.gearItemIds ?? '')
      .split(',')
      .map((s) => s.trim())
      .filter((id) => BookingsService.GEAR_ITEM_UUID.test(id));
    const reclaimGearRental = reclaimGearIds.length
      ? reclaimGearIds.map((id) => ({ gearItemId: id }))
      : null;
    const reclaimOptionNote = String(meta.priceOptionId ?? '').trim();
    const reclaimNote =
      `[orphan-reclaim] Created from succeeded PaymentIntent ${pi}` +
      (reclaimOptionNote ? `\nprice_option_id=${reclaimOptionNote}` : '') +
      (provisionalDate
        ? '; date is provisional — confirm with guest'
        : '');

    const payment = {
      method: 'online',
      amount,
      currency,
      status: 'paid',
      transactionId: pi,
      paidAt: new Date().toISOString(),
    };
    const equipmentRental = needsEquipment
      ? { required: true }
      : meta.needsEquipmentRental === 'false'
        ? { required: false }
        : null;

    let rows: any[];
    try {
      // Insert first so a capacity miss can refund a persisted paid row (same as trip).
      rows = await this.dataSource.query(
        `
        INSERT INTO bookings (
          user_id, dive_center_id, service_id, dive_site_id, instructor_id,
          date, date_end, start_time, participants, gear_rental, payment,
          status, notes, booking_type, request_mode, session_id,
          participants_count, instructor_preferences, equipment_rental
        ) VALUES (
          $1, $2, $3, NULL, NULL,
          $4::timestamptz, $5::timestamptz, $6,
          $7::jsonb, $8::jsonb, $9::jsonb,
          'pending', $10, NULL, NULL, NULL,
          $11, NULL, $12::jsonb
        )
        RETURNING *
        `,
        [
          userId,
          diveCenterId,
          serviceId,
          dateIso,
          dateEndIso,
          '09:00',
          JSON.stringify([]),
          reclaimGearRental ? JSON.stringify(reclaimGearRental) : null,
          JSON.stringify(payment),
          reclaimNote,
          guests,
          equipmentRental ? JSON.stringify(equipmentRental) : null,
        ],
      );
    } catch (err: unknown) {
      // Unique index on payment.transactionId — concurrent reclaim/create won.
      // Must not return a refunded/cancelled peer as silent success (early path
      // already ConflictException; this catch previously bypassed it).
      if (!this.isUniqueViolation(err)) {
        throw err;
      }
      const existingAfter = await this.findBookingByPaymentIntentId(pi);
      if (!existingAfter) {
        throw err;
      }
      await this.rejectTerminalOrphanReclaimHit(existingAfter, pi);
      const marked = await this.markPaidByPaymentIntentId(pi);
      const row = marked
        ? ((await this.findBookingByPaymentIntentId(pi)) ?? existingAfter)
        : existingAfter;
      return { booking: await this.namedMapRow(row), created: false };
    }

    this.logger.warn(
      `Reclaimed orphan PaymentIntent ${pi} → booking ${rows[0].id}`,
    );

    // Paid gear SKUs must be soft-held (or refund) — never drop priced inventory.
    if (reclaimGearRental?.length) {
      try {
        await this.reserveGearItemsForBooking(
          String(rows[0].id),
          diveCenterId,
          reclaimGearRental,
        );
      } catch (err: unknown) {
        await this.refundOverbookedTripReclaim(
          rows[0].id,
          payment,
          'full',
          serviceId,
        );
        throw new BadRequestException(
          err instanceof ConflictException
            ? 'Rental gear unavailable; payment was refunded'
            : 'Could not reserve rental gear; payment was refunded',
        );
      }
    }

    // Course/service cap: verify occupancy including this row; refund if over.
    try {
      await this.dataSource.transaction(async (manager) => {
        await this.assertCatalogCapacity(
          manager,
          diveCenterId,
          serviceId,
          guests,
          dateIso,
          String(rows[0].id),
          { verifyIncludingSelf: true },
        );
      });
    } catch (err: unknown) {
      if (
        err instanceof ConflictException ||
        err instanceof BadRequestException
      ) {
        await this.refundOverbookedTripReclaim(
          rows[0].id,
          payment,
          'full',
          serviceId,
        );
        throw new BadRequestException(
          'Course or service is full; payment was refunded',
        );
      }
      throw err;
    }

    // Trip PIs: claim seats using PI diving mix (never default all-diving).
    // Missing/invalid participantIsDiving → refund (cheap non-diving PI must not
    // seat a diving roster).
    if (tripId) {
      const metaDiving = parseParticipantIsDiving(meta.participantIsDiving);
      if (!metaDiving || metaDiving.length !== guests) {
        await this.refundOverbookedTripReclaim(
          rows[0].id,
          payment,
          'full',
          tripId,
        );
        throw new BadRequestException(
          !metaDiving
            ? 'PaymentIntent is missing participantIsDiving metadata; payment was refunded'
            : `PaymentIntent diving flags (${metaDiving.length}) do not match guests (${guests}); payment was refunded`,
        );
      }
      // Build roster once so seat ids can be persisted on the booking row for
      // idempotent create/upgrade (guest placeholders have null userId).
      const reclaimOptionId =
        String(meta.priceOptionId ?? '').trim() || undefined;
      const divingPlaceholders = metaDiving.map((isDiving) => ({
        isDiving,
        ...(reclaimOptionId ? { priceOptionId: reclaimOptionId } : {}),
      }));
      const rosterEntries = await this.buildTripRosterEntries(
        userId,
        guests,
        divingPlaceholders,
        reclaimOptionId,
      );
      const seatResult = await this.claimTripSpotsForOrphanReclaim(
        tripId,
        userId,
        guests,
        rosterEntries,
      );
      if (seatResult !== 'claimed' && seatResult !== 'already') {
        await this.refundOverbookedTripReclaim(
          rows[0].id,
          payment,
          seatResult,
          tripId,
        );
        throw new BadRequestException(
          seatResult === 'full'
            ? 'Trip is full; payment was refunded'
            : 'Could not claim trip seats; payment was refunded',
        );
      }
      // Hand off claimed seat/participant ids into the skeleton so a later
      // create/upgrade reuses them instead of minting new guest UUIDs → 'full'.
      const persisted = await this.dataSource.query(
        `
        UPDATE bookings
        SET participants = $2::jsonb, updated_at = NOW()
        WHERE id = $1
        RETURNING *
        `,
        [rows[0].id, JSON.stringify(rosterEntries)],
      );
      if (persisted?.length) {
        rows[0] = persisted[0];
      } else {
        rows[0].participants = rosterEntries;
      }
    }

    await this.notifyBookingOwnerPaymentReceived({
      id: String(rows[0].id),
      userId,
    });
    await this.notifyCenterStaffOfBookingEvent(
      {
        id: String(rows[0].id),
        diveCenterId,
        instructorId: null,
        excludeUserId: userId,
      },
      {
        title: 'New paid booking',
        body: 'A diver paid for a booking (orphan reclaim). Open the app to review.',
      },
      'new_booking',
    );
    return { booking: await this.namedMapRow(rows[0]), created: true };
  }

  /** Server-only prefix; never accept from client notes (forge → paid rewrite). */
  private static readonly ORPHAN_RECLAIM_NOTE_PREFIX = '[orphan-reclaim]';

  /**
   * Orphan reclaim creates placeholder participants / provisional dates.
   * A later client create with the same PI should merge real details while
   * keeping the seat ids handed off from reclaim.
   */
  private isUpgradeableOrphanSkeleton(row: any): boolean {
    const notes = String(row.notes ?? '');
    // Prefix-only (server reclaim). Substring match let clients forge upgrades.
    if (!notes.startsWith(BookingsService.ORPHAN_RECLAIM_NOTE_PREFIX)) {
      return false;
    }
    let participants: unknown = row.participants;
    if (typeof participants === 'string') {
      try {
        participants = JSON.parse(participants);
      } catch {
        participants = [];
      }
    }
    // Real bookings (or already-upgraded skeletons) have roster rows.
    if (Array.isArray(participants) && participants.length > 0) {
      return false;
    }
    return true;
  }

  /** Strip / reject client attempts to plant the orphan-reclaim upgrade marker. */
  private sanitizeClientBookingNotes(
    notes: string | null | undefined,
  ): string | null {
    const raw = typeof notes === 'string' ? notes.trim() : '';
    if (!raw) return null;
    if (raw.includes(BookingsService.ORPHAN_RECLAIM_NOTE_PREFIX)) {
      throw new BadRequestException(
        'notes may not contain the reserved orphan-reclaim marker',
      );
    }
    return raw;
  }

  /** Terminal booking/payment — must not be returned as create/idempotent success. */
  private isTerminalBookingRow(row: any): boolean {
    const bookingStatus = String(row?.status ?? '').toLowerCase();
    if (bookingStatus === 'cancelled' || bookingStatus === 'refunded') {
      return true;
    }
    const payment =
      row?.payment && typeof row.payment === 'object'
        ? row.payment
        : typeof row?.payment === 'string'
          ? (() => {
              try {
                return JSON.parse(row.payment);
              } catch {
                return {};
              }
            })()
          : {};
    const payStatus = String(payment?.status ?? '').toLowerCase();
    // needs_review stays returnable (client must surface review) — not fake-success.
    return payStatus === 'refunded' || payStatus === 'cancelled';
  }

  /**
   * Idempotent create hits on cancelled/refunded rows look like success to
   * clients. Settle any stranded succeeded PI, then refuse so retries use a
   * fresh clientRequestId / PaymentIntent. Settle failures fail closed (503)
   * — never tell the client to mint a new PI while capture may still be live.
   */
  /**
   * Orphan reclaim must not ACK a cancelled/refunded/needs_review peer as
   * success (unique-violation catch previously returned mapRow silently).
   */
  private async rejectTerminalOrphanReclaimHit(
    row: any,
    paymentIntentId: string,
  ): Promise<void> {
    const payment =
      row?.payment && typeof row.payment === 'object'
        ? row.payment
        : typeof row?.payment === 'string'
          ? (() => {
              try {
                return JSON.parse(row.payment);
              } catch {
                return {};
              }
            })()
          : {};
    const payStatus = String(payment?.status ?? '').toLowerCase();
    const bookingStatus = String(row?.status ?? '').toLowerCase();
    if (
      payStatus !== 'refunded' &&
      payStatus !== 'needs_review' &&
      bookingStatus !== 'refunded' &&
      bookingStatus !== 'cancelled'
    ) {
      return;
    }
    if (payStatus !== 'refunded' && payStatus !== 'needs_review') {
      await this.markPaidByPaymentIntentId(paymentIntentId);
    }
    throw new ConflictException(
      'PaymentIntent booking was cancelled or refunded; start a new payment',
    );
  }

  private async rejectOrSettleTerminalIdempotentHit(
    row: any,
    via: 'clientRequestId' | 'paymentIntent',
  ): Promise<void> {
    if (!this.isTerminalBookingRow(row)) return;
    const tx = this.paymentTransactionIdFromRow(row.payment);
    if (tx?.startsWith('pi_')) {
      try {
        await this.markPaidByPaymentIntentId(tx);
      } catch (err: unknown) {
        const detail =
          err instanceof Error ? err.message : String(err);
        this.logger.warn(
          `terminal idempotent settle via ${via} for ${row.id}: ${detail}`,
        );
        throw new ServiceUnavailableException(
          'Could not settle prior PaymentIntent for this booking; retry later',
        );
      }
    }
    throw new ConflictException(
      via === 'clientRequestId'
        ? 'A previous booking with this clientRequestId was cancelled or refunded; retry with a new clientRequestId'
        : 'PaymentIntent booking was cancelled or refunded; start a new payment',
    );
  }

  /**
   * Merge client booking fields into an orphan-reclaim skeleton while keeping
   * the already-paid PaymentIntent attachment.
   */
  private async upgradeOrphanReclaimBooking(
    userId: string,
    row: any,
    dto: CreateBookingDto,
  ): Promise<any> {
    const existingPayment =
      typeof row.payment === 'string'
        ? (() => {
            try {
              return JSON.parse(row.payment);
            } catch {
              return {};
            }
          })()
        : (row.payment ?? {});

    await this.assertInstructorBelongsToCenter(
      dto.diveCenterId,
      dto.instructorId,
    );

    const tripMatch = String(dto.serviceId ?? '').match(
      /^trip:([0-9a-f-]{36})$/i,
    );
    let tripParticipants: Awaited<
      ReturnType<BookingsService['buildTripRosterEntries']>
    > | null = null;
    if (tripMatch) {
      await this.assertNotBookingOwnTrip(userId, tripMatch[1]);
      const guests = resolveBookingGuests({
        participantsCount: dto.participantsCount,
        participants: dto.participants,
      });
      // Prefer seat ids persisted at orphan reclaim; fall back to the trip
      // roster batch already held by this booker (legacy empty skeletons).
      let priorSeatIds = this.parseParticipantsArray(row.participants);
      if (priorSeatIds.length < guests) {
        const fromTrip = await this.loadBookerTripSeatBatch(
          tripMatch[1],
          userId,
          guests,
        );
        if (fromTrip.length >= guests) {
          priorSeatIds = fromTrip;
        }
      }
      const seeded = this.seedParticipantIdsFromPrior(
        Array.isArray(dto.participants) ? dto.participants : undefined,
        priorSeatIds,
        guests,
      );
      const priceOptionId = await this.resolveTripPriceOptionIdForBooking(
        dto,
        dto.payment?.transactionId ??
          (existingPayment as { transactionId?: string })?.transactionId,
      );
      tripParticipants = await this.buildTripRosterEntries(
        userId,
        guests,
        seeded,
        priceOptionId,
      );
    }

    const participantsCount = resolveBookingGuests({
      participantsCount: dto.participantsCount,
      participants: tripParticipants ?? dto.participants,
    });
    const guestsForCapacity = participantsCount;

    const upgradePriceOptionId =
      String(tripParticipants?.[0]?.priceOptionId ?? '').trim() ||
      String(dto.priceOptionId ?? '').trim() ||
      undefined;
    const ctx: BookingPaymentAttachContext = {
      userId,
      diveCenterId: dto.diveCenterId,
      serviceId: dto.serviceId,
      participantsCount,
      participants: tripParticipants ?? dto.participants,
      date: dto.date,
      dateEnd: dto.dateEnd,
      equipmentRental: dto.equipmentRental ?? null,
      gearRental: dto.gearRental ?? null,
      instructorPreferences:
        (dto.instructorPreferences as Record<string, unknown> | undefined) ??
        null,
      notes: dto.notes ?? null,
      priceOptionId: upgradePriceOptionId,
    };

    const tx = String(
      dto.payment?.transactionId ?? existingPayment.transactionId ?? '',
    ).trim();
    if (!tx.startsWith('pi_') || tx.includes('_secret_')) {
      throw new BadRequestException(
        'Card payment requires a Stripe PaymentIntent id (pi_…)',
      );
    }

    const verified = await this.bookingsStripe.assertPaymentIntentForBooking(
      tx,
      ctx,
    );
    const method = String(
      dto.payment?.method ?? existingPayment.method ?? 'online',
    );
    const wasPaid =
      String(existingPayment.status ?? '') === 'paid' ||
      String(verified.status).toLowerCase() === 'succeeded';
    // Succeeded / already-paid skeleton: re-quote live catalog before upgrading
    // seats/gear (markPaid early-returns when status is already paid).
    if (wasPaid) {
      await this.assertLiveCatalogOrRefundSucceededPi(
        tx,
        verified.metadata,
        verified.amountCents,
        verified.currency,
        {
          method,
          amount: verified.amount,
          currency: verified.currency,
          status: 'paid',
          transactionId: tx,
        },
        String(row.id),
      );
    }
    const payment = {
      method,
      amount: verified.amount,
      currency: verified.currency,
      status: wasPaid ? 'paid' : 'pending',
      transactionId: tx,
      paidAt: wasPaid
        ? (existingPayment.paidAt ?? new Date().toISOString())
        : null,
    };

    const clientNotes = this.sanitizeClientBookingNotes(dto.notes);
    const priorNotes = String(row.notes ?? '');
    // Client notes replace the reclaim marker once the skeleton is upgraded.
    // Omitting notes keeps the server marker for ops until a later edit.
    const notes = clientNotes
      ? clientNotes
      : priorNotes.startsWith(BookingsService.ORPHAN_RECLAIM_NOTE_PREFIX)
        ? priorNotes
        : priorNotes || null;

    const participantsJson = tripParticipants
      ? JSON.stringify(tripParticipants)
      : JSON.stringify(Array.isArray(dto.participants) ? dto.participants : []);

    const clientRequestId =
      dto.clientRequestId?.trim() || row.client_request_id || null;

    let updated: any[];
    try {
      updated = await this.dataSource.transaction(async (manager) => {
        await this.assertCatalogCapacity(
          manager,
          dto.diveCenterId,
          dto.serviceId,
          guestsForCapacity,
          dto.date,
          String(row.id),
        );

        const rows = await manager.query(
          `
      UPDATE bookings SET
        dive_center_id = $2,
        service_id = $3,
        dive_site_id = $4,
        instructor_id = $5,
        date = $6::timestamptz,
        date_end = $7::timestamptz,
        start_time = $8,
        participants = $9::jsonb,
        gear_rental = $10::jsonb,
        payment = $11::jsonb,
        notes = $12,
        booking_type = $13,
        request_mode = $14,
        session_id = $15,
        participants_count = $16,
        instructor_preferences = $17::jsonb,
        equipment_rental = $18::jsonb,
        client_request_id = COALESCE(client_request_id, $19),
        updated_at = NOW()
      WHERE id = $1 AND user_id = $20
      RETURNING *
      `,
          [
            row.id,
            dto.diveCenterId,
            dto.serviceId,
            dto.diveSiteId ?? null,
            dto.instructorId ?? null,
            dto.date,
            dto.dateEnd ?? null,
            dto.startTime,
            participantsJson,
            dto.gearRental ? JSON.stringify(dto.gearRental) : null,
            JSON.stringify(payment),
            notes,
            dto.bookingType ?? null,
            dto.requestMode ?? null,
            dto.sessionId ?? null,
            participantsCount,
            dto.instructorPreferences
              ? JSON.stringify(dto.instructorPreferences)
              : null,
            dto.equipmentRental ? JSON.stringify(dto.equipmentRental) : null,
            clientRequestId,
            userId,
          ],
        );
        if (!rows?.length) {
          throw new NotFoundException('Booking not found for upgrade');
        }

        const upgradedId = String(rows[0].id);
        await this.reserveGearItemsForBooking(
          upgradedId,
          dto.diveCenterId,
          dto.gearRental,
          manager,
        );

        // Non-paid trip upgrades: claim inside TX. Paid path claims after commit
        // so a seat miss can refund the persisted skeleton.
        if (
          tripMatch &&
          tripParticipants &&
          String(payment.status) !== 'paid'
        ) {
          const seatResult = await this.claimTripSpotsForOrphanReclaim(
            tripMatch[1],
            userId,
            tripParticipants.length,
            tripParticipants,
            manager,
          );
          if (seatResult !== 'claimed' && seatResult !== 'already') {
            throw new BadRequestException(
              seatResult === 'full'
                ? 'Trip is full; could not reserve seats'
                : 'Could not claim trip seats for this booking',
            );
          }
        }

        return rows;
      });
    } catch (err) {
      // Keep paid skeleton for ops; surface conflict so client can retry without SKUs.
      throw err;
    }

    const upgradedId = String(updated[0].id);

    // Trip skeleton upgrades (already paid): claim seats or refund.
    if (tripMatch && tripParticipants && String(payment.status) === 'paid') {
      const seatResult = await this.claimTripSpotsForOrphanReclaim(
        tripMatch[1],
        userId,
        tripParticipants.length,
        tripParticipants,
      );
      if (seatResult !== 'claimed' && seatResult !== 'already') {
        await this.refundOverbookedTripReclaim(
          upgradedId,
          payment,
          seatResult === 'missing' || seatResult === 'error'
            ? seatResult
            : 'full',
          tripMatch[1],
        );
        throw new BadRequestException(
          seatResult === 'full'
            ? 'Trip is full; payment was refunded'
            : 'Could not claim trip seats; payment was refunded',
        );
      }
      // Soft-already may have rewritten placeholder ids onto tripParticipants.
      await this.persistTripRosterParticipants(upgradedId, tripParticipants);
      updated[0].participants = tripParticipants;
    }

    return this.namedMapRow(updated[0]);
  }

  /** Persist roster seat ids after claim (incl. UUID-drift adoption). */
  private async persistTripRosterParticipants(
    bookingId: string,
    rosterEntries: unknown[],
  ): Promise<void> {
    if (!bookingId || !Array.isArray(rosterEntries) || !rosterEntries.length) {
      return;
    }
    await this.dataSource.query(
      `
      UPDATE bookings
      SET participants = $2::jsonb, updated_at = NOW()
      WHERE id = $1
      `,
      [bookingId, JSON.stringify(rosterEntries)],
    );
  }

  /** Parse booking/trip participants JSON into a plain array. */
  private parseParticipantsArray(raw: unknown): any[] {
    if (Array.isArray(raw)) return raw;
    if (typeof raw === 'string') {
      try {
        const parsed = JSON.parse(raw);
        return Array.isArray(parsed) ? parsed : [];
      } catch {
        return [];
      }
    }
    return [];
  }

  /**
   * Prefer prior seat ids (orphan reclaim / trip roster) over client-minted
   * UUIDs so claimTripSpotsForOrphanReclaim stays idempotent for multi-guest.
   */
  private seedParticipantIdsFromPrior(
    clientParticipants:
      | Array<{
          id?: string;
          userId?: string | null;
          user_id?: string;
          name?: string;
          email?: string | null;
          phoneNumber?: string | null;
          certificationLevel?: string | null;
          isDiving?: boolean;
        }>
      | undefined,
    priorParticipants: any[],
    guests: number,
  ): Array<{
    id?: string;
    userId?: string | null;
    user_id?: string;
    name?: string;
    email?: string | null;
    phoneNumber?: string | null;
    certificationLevel?: string | null;
    isDiving?: boolean;
  }> {
    const spots = Math.max(1, Math.min(200, guests));
    const client = Array.isArray(clientParticipants) ? clientParticipants : [];
    return Array.from({ length: spots }, (_, i) => {
      const src = client[i] ?? {};
      const prior = priorParticipants[i];
      const priorId = prior?.id ? String(prior.id).trim() : '';
      const clientId = src?.id ? String(src.id).trim() : '';
      return {
        ...src,
        // Prior reclaim/trip seat id wins — client UUIDs never match placeholders.
        id: priorId || clientId || undefined,
        isDiving:
          src?.isDiving !== undefined
            ? src.isDiving !== false
            : prior?.isDiving !== false,
      };
    });
  }

  /**
   * Roster seats this booker already holds on a trip (booker row + same
   * bookedAt null-userId guests + linked friends). Used to hand off seat ids
   * when an older orphan skeleton stored empty booking.participants.
   */
  private async loadBookerTripSeatBatch(
    tripId: string,
    userId: string,
    guests: number,
  ): Promise<any[]> {
    const spots = Math.max(1, Math.min(200, guests));
    try {
      const trips = await this.dataSource.query(
        `SELECT participants FROM trips WHERE id = $1 LIMIT 1`,
        [tripId],
      );
      if (!trips.length) return [];
      const existing = this.parseParticipantsArray(trips[0].participants);
      const bookerSeat = existing.find(
        (p) => String(p?.userId ?? p?.user_id ?? '') === String(userId),
      );
      if (!bookerSeat) return [];
      const claimAt = String(
        (bookerSeat as { bookedAt?: string }).bookedAt ?? '',
      );
      const owned = existing.filter((p) => {
        const uid = String(p?.userId ?? p?.user_id ?? '');
        if (uid === String(userId)) return true;
        if (
          claimAt &&
          !uid &&
          String((p as { bookedAt?: string }).bookedAt ?? '') === claimAt
        ) {
          return true;
        }
        return false;
      });
      return owned.slice(0, spots);
    } catch {
      return [];
    }
  }

  /**
   * Build trip roster rows (same consent rules as bookTrip):
   * only the booker may be account-linked; other requested userIds are refused;
   * guests stay userId null. Optional priceOptionId stamps cabin/room inventory.
   */
  private async buildTripRosterEntries(
    userId: string,
    guests: number,
    participantsInput?: Array<{
      id?: string;
      userId?: string | null;
      user_id?: string;
      name?: string;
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
    }>,
    priceOptionId?: string | null,
  ): Promise<
    Array<{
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
      requestedCourses?: { id: string; name: string }[];
      isDiving: boolean;
      bookedAt: string;
      priceOptionId?: string;
    }>
  > {
    const spots = Math.max(1, Math.min(200, guests));
    const nowIso = new Date().toISOString();
    const fromClient = Array.isArray(participantsInput)
      ? participantsInput.slice(0, spots)
      : [];
    const optionId =
      String(priceOptionId ?? '').trim() ||
      String(fromClient[0]?.priceOptionId ?? '').trim() ||
      undefined;

    const entries = Array.from({ length: spots }, (_, i) => {
      const src = fromClient[i];
      const requestedRaw =
        (src?.userId && String(src.userId).trim()) ||
        (src?.user_id && String(src.user_id).trim()) ||
        '';
      const requested = requestedRaw || null;
      if (requested && requested !== userId) {
        throw new BadRequestException(
          'Cannot add other users to the trip roster without their consent; leave userId empty for guests',
        );
      }
      const priorOption = String(src?.priceOptionId ?? '').trim();
      // Bound optionId (PI metadata / caller) wins over client-stamped seats so a
      // cheap PaymentIntent cannot be upgraded to expensive cabin inventory.
      const stampedOption = optionId || priorOption || undefined;
      return {
        id: (src?.id && String(src.id).trim()) || randomUUID(),
        userId: requested === userId ? userId : null,
        name:
          (src?.name && String(src.name).trim()) ||
          (i === 0
            ? 'Guest (trip booking)'
            : `Guest ${i + 1} (trip booking)`),
        email: src?.email ?? null,
        phoneNumber: src?.phoneNumber ?? null,
        certificationLevel: src?.certificationLevel ?? null,
        instructorLanguage: ['ru', 'en', 'es', 'de', 'fr', 'zh', 'ar'].includes(
          String(src?.instructorLanguage ?? '')
            .trim()
            .toLowerCase(),
        )
          ? String(src?.instructorLanguage).trim().toLowerCase()
          : null,
        numberOfDives:
          typeof src?.numberOfDives === 'number' &&
          Number.isInteger(src.numberOfDives) &&
          src.numberOfDives >= 0 &&
          src.numberOfDives <= 100000
            ? src.numberOfDives
            : null,
        canSwim: typeof src?.canSwim === 'boolean' ? src.canSwim : null,
        heightCm:
          typeof src?.heightCm === 'number' &&
          src.heightCm >= 30 &&
          src.heightCm <= 300
            ? Math.round(src.heightCm * 10) / 10
            : null,
        weightKg:
          typeof src?.weightKg === 'number' &&
          src.weightKg >= 10 &&
          src.weightKg <= 400
            ? Math.round(src.weightKg * 10) / 10
            : null,
        lastDiveDate: /^\d{4}-\d{2}-\d{2}$/.test(
          String(src?.lastDiveDate ?? '').trim(),
        )
          ? String(src?.lastDiveDate).trim()
          : null,
        ...(Array.isArray(src?.requestedCourses) && src.requestedCourses.length
          ? {
              requestedCourses: src.requestedCourses
                .filter(
                  (course) =>
                    course &&
                    typeof course.id === 'string' &&
                    course.id.trim() &&
                    typeof course.name === 'string' &&
                    course.name.trim(),
                )
                .slice(0, 20)
                .map((course) => ({
                  id: course.id.trim(),
                  name: course.name.trim().slice(0, 200),
                })),
            }
          : {}),
        isDiving: src?.isDiving !== false,
        bookedAt: nowIso,
        ...(stampedOption ? { priceOptionId: stampedOption } : {}),
      };
    });

    // Booker must appear once; guests stay null until they join themselves.
    if (!entries.some((e) => e.userId === userId)) {
      entries[0] = { ...entries[0], userId };
    }
    return entries;
  }

  /**
   * Resolve cabin/room option id for trip seat stamping.
   * Card bookings (pi_…): option comes **only** from PaymentIntent metadata so
   * clients cannot escalate a cheap PI into expensive cabin inventory via DTO/notes.
   * On-site / unpaid: DTO then notes (no PI binding yet).
   */
  private async resolveTripPriceOptionIdForBooking(
    dto: { priceOptionId?: string; notes?: string | null },
    transactionId?: string | null,
  ): Promise<string | undefined> {
    const tx = String(transactionId ?? '').trim();
    const isCardPi =
      tx.startsWith('pi_') && !tx.includes('_secret_');
    if (isCardPi) {
      // Fail closed: a Stripe blip must not stamp seats without the PI's cabin
      // option (cheap/root claim against expensive inventory, or the reverse).
      const stripe = this.bookingsStripe.getStripe();
      if (!stripe) {
        throw new BadRequestException('Card payment is not configured');
      }
      try {
        const intent = await stripe.paymentIntents.retrieve(tx);
        const fromMeta = String(intent.metadata?.priceOptionId ?? '').trim();
        return fromMeta || undefined;
      } catch (err: unknown) {
        if (err instanceof BadRequestException) throw err;
        throw new BadRequestException(
          'Could not verify PaymentIntent cabin/room option',
        );
      }
    }
    const fromDto = String(dto.priceOptionId ?? '').trim();
    if (fromDto) return fromDto;
    const noteMatch = String(dto.notes ?? '').match(
      /(?:^|\n)price_option_id=([^\s\n]+)/,
    );
    if (noteMatch?.[1]) return String(noteMatch[1]).trim() || undefined;
    return undefined;
  }

  /**
   * Seat claim for trip bookings (orphan reclaim, createBooking, skeleton upgrade).
   * Returns status so callers can refund / roll back when seats cannot be reserved.
   * 'already' when this booking's participant ids are on the roster, OR when the
   * booker's same-bookedAt guest batch fully covers the seats (UUID drift after
   * reclaim — duplicate active trip bookings are blocked separately).
   * Non-booker userIds on the request are refused (no friend force-link).
   */
  private async claimTripSpotsForOrphanReclaim(
    tripId: string,
    userId: string,
    guests: number,
    participantsInput?: Array<{
      id?: string;
      userId?: string | null;
      user_id?: string;
      name?: string;
      email?: string | null;
      phoneNumber?: string | null;
      certificationLevel?: string | null;
      isDiving?: boolean;
      priceOptionId?: string;
    }>,
    manager?: EntityManager,
  ): Promise<'claimed' | 'already' | 'full' | 'missing' | 'error'> {
    const spots = Math.max(1, Math.min(200, guests));
    const optionId =
      String(participantsInput?.[0]?.priceOptionId ?? '').trim() || undefined;
    // Consent / option validation throws — do not swallow into 'error'.
    const placeholders = await this.buildTripRosterEntries(
      userId,
      spots,
      participantsInput,
      optionId,
    );
    // Roster/soft-ownership 'already'/'full' decisions must see a locked trip
    // row — a plain SELECT races with concurrent claim/cancel. When the caller
    // already has a TX, lock on that connection; otherwise open one so
    // FOR UPDATE holds across read → decide → update.
    if (manager) {
      return this.claimTripSpotsWithTripLock(
        tripId,
        userId,
        spots,
        placeholders,
        manager,
      );
    }
    return this.dataSource.transaction(async (tx) =>
      this.claimTripSpotsWithTripLock(
        tripId,
        userId,
        spots,
        placeholders,
        tx,
      ),
    );
  }

  private async claimTripSpotsWithTripLock(
    tripId: string,
    userId: string,
    spots: number,
    placeholders: Array<{
      id: string;
      userId: string | null;
      name: string;
      email: string | null;
      phoneNumber: string | null;
      certificationLevel: string | null;
      isDiving: boolean;
      bookedAt: string;
      priceOptionId?: string;
    }>,
    manager: EntityManager,
  ): Promise<'claimed' | 'already' | 'full' | 'missing' | 'error'> {
    const q = this.releaseQueryRunner(manager);
    try {
      const trips = await q.query(
        `
        SELECT id, total_spots, booked_spots, participants, price_details
        FROM trips WHERE id = $1 LIMIT 1
        FOR UPDATE
        `,
        [tripId],
      );
      if (!trips.length) {
        this.logger.warn(
          `trip seat claim: trip ${tripId} missing — cannot claim seats`,
        );
        return 'missing';
      }
      const trip = trips[0];
      let existing: any[] = [];
      const raw = trip.participants;
      if (Array.isArray(raw)) existing = raw;
      else if (typeof raw === 'string') {
        try {
          const parsed = JSON.parse(raw);
          if (Array.isArray(parsed)) existing = parsed;
        } catch {
          existing = [];
        }
      }

      const incomingLinked = new Set(
        placeholders
          .map((e) => e.userId)
          .filter((id): id is string => Boolean(id)),
      );
      const incomingIds = new Set(
        placeholders.map((e) => e.id).filter((id) => Boolean(id)),
      );
      // Strong ownership: this booking's participant ids already on the roster.
      // Soft booker/bookedAt match alone must NOT return 'already' — a second
      // card PI for the same trip would mark paid without claiming its own seats.
      const idMatched = existing.filter((p) => {
        const id = String(p?.id ?? '');
        return Boolean(id && incomingIds.has(id));
      });
      const bookerSeat = existing.find(
        (p) => String(p?.userId ?? p?.user_id ?? '') === String(userId),
      );
      const claimAt = bookerSeat
        ? String((bookerSeat as { bookedAt?: string }).bookedAt ?? '')
        : '';
      // Soft ownership for UUID-drift recovery: booker row + null-userId guests
      // sharing bookedAt only (not linked-friend userIds).
      const bookerBatchOwned = existing.filter((p) => {
        const uid = String(p?.userId ?? p?.user_id ?? '');
        if (uid === String(userId)) return true;
        if (
          claimAt &&
          !uid &&
          String((p as { bookedAt?: string }).bookedAt ?? '') === claimAt
        ) {
          return true;
        }
        return false;
      });
      const softOwned = existing.filter((p) => {
        const uid = String(p?.userId ?? p?.user_id ?? '');
        if (uid && incomingLinked.has(uid)) return true;
        if (
          claimAt &&
          !uid &&
          String((p as { bookedAt?: string }).bookedAt ?? '') === claimAt
        ) {
          return true;
        }
        return false;
      });

      const divingMixOk = (owned: any[]): boolean => {
        const priorDiving = owned.filter((p) => p?.isDiving !== false).length;
        const piDiving = placeholders.filter((p) => p.isDiving).length;
        return priorDiving === piDiving;
      };
      // Cheap PI / root quote must not mark-paid seats stamped with a cabin
      // option (and vice versa) — soft-ownership 'already' would skip inventory.
      const cabinOptionOk = (owned: any[]): boolean => {
        const want = String(placeholders[0]?.priceOptionId ?? '').trim();
        return owned.every((p) => {
          const got = String(
            (p as { priceOptionId?: string; price_option_id?: string })
              ?.priceOptionId ??
              (p as { price_option_id?: string })?.price_option_id ??
              '',
          ).trim();
          return got === want;
        });
      };

      if (idMatched.length === spots) {
        // Same seat count — diving headcount must match PI-priced mix
        // (order of roster rows is not guaranteed).
        if (!divingMixOk(idMatched)) {
          this.logger.warn(
            `trip seat claim: trip ${tripId} diving mix mismatch idMatched`,
          );
          return 'full';
        }
        if (!cabinOptionOk(idMatched)) {
          this.logger.warn(
            `trip seat claim: trip ${tripId} cabin/room option mismatch idMatched`,
          );
          return 'full';
        }
        return 'already';
      }
      if (idMatched.length > spots) {
        this.logger.warn(
          `trip seat claim: trip ${tripId} under-scoped PI idMatched=${idMatched.length} piGuests=${spots}`,
        );
        return 'full';
      }
      // Multi-guest reclaim → upgrade UUID drift: seats already held in the
      // booker's bookedAt batch but client/reclaim minted different guest ids.
      // Safe because assertNoDuplicateActiveTripBooking blocks a second PI.
      // Mutate placeholders in place so callers that persist rosterEntries keep
      // the real seat ids (cancel/release looks up by participant id).
      if (
        bookerBatchOwned.length === spots &&
        idMatched.length < spots &&
        divingMixOk(bookerBatchOwned) &&
        cabinOptionOk(bookerBatchOwned)
      ) {
        for (let i = 0; i < spots; i++) {
          const prior = bookerBatchOwned[i] as { id?: string } | undefined;
          const priorId = prior?.id ? String(prior.id).trim() : '';
          if (priorId && placeholders[i]) {
            placeholders[i].id = priorId;
          }
        }
        this.logger.log(
          `trip seat claim: trip ${tripId} adopting booker batch ids after guest UUID drift (idMatched=${idMatched.length})`,
        );
        return 'already';
      }
      if (idMatched.length > 0 || softOwned.length > 0) {
        // Partial id match, or booker already holds seats that are not this
        // booking's ids (second PI / joinTrip then larger card) — fail closed.
        this.logger.warn(
          `trip seat claim: trip ${tripId} seat ownership mismatch idMatched=${idMatched.length} softOwned=${softOwned.length} need=${spots}`,
        );
        return 'full';
      }

      const total = Number(trip.total_spots) || 0;
      const booked = Number(trip.booked_spots) || 0;
      if (booked + spots > total) {
        this.logger.warn(
          `trip seat claim: trip ${tripId} full (need ${spots})`,
        );
        return 'full';
      }

      // Cabin/room option inventory (claimed seats, incl. unpaid-card soft-hold).
      // JS pre-check for clear errors; atomic SQL below is the race guard and
      // counts pre-stamped roster seats (priceOptionId / price_option_id).
      let optionIdForClaim = '';
      let optionInventory: number | null = null;
      try {
        const pd =
          trip.price_details && typeof trip.price_details === 'object'
            ? (trip.price_details as Record<string, unknown>)
            : {};
        const claimOption = String(
          placeholders[0]?.priceOptionId ?? '',
        ).trim();
        assertTripPriceOptionHasCapacity(
          pd,
          existing,
          claimOption || undefined,
          spots,
        );
        if (claimOption) {
          const inv = tripPriceOptionInventory(pd, claimOption);
          if (inv) {
            optionIdForClaim = inv.priceOptionId;
            optionInventory = inv.inventory;
          }
        }
      } catch (capErr: unknown) {
        if (capErr instanceof BadRequestException) {
          this.logger.warn(
            `trip seat claim: trip ${tripId} cabin/room option full`,
          );
          return 'full';
        }
        throw capErr;
      }

      const updated = await q.query(
        `
        UPDATE trips SET
          participants = COALESCE(participants, '[]'::jsonb) || $2::jsonb,
          booked_spots = booked_spots + $3::int,
          updated_at = NOW()
        WHERE id = $1
          AND booked_spots + $3::int <= total_spots
          AND (
            NULLIF($4::text, '') IS NULL
            OR $5::int IS NULL
            OR (
              (
                SELECT COUNT(*)::int
                FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) elem
                WHERE COALESCE(
                  NULLIF(elem->>'priceOptionId', ''),
                  NULLIF(elem->>'price_option_id', ''),
                  ''
                ) = $4
              ) + $3::int
            ) <= $5::int
          )
        RETURNING id
        `,
        [
          tripId,
          JSON.stringify(placeholders),
          spots,
          optionIdForClaim,
          optionInventory,
        ],
      );
      if (!updated?.length) {
        this.logger.warn(
          `trip seat claim: race claiming seats on trip ${tripId}`,
        );
        return 'full';
      }
      return 'claimed';
    } catch (err: unknown) {
      if (
        err instanceof ForbiddenException ||
        err instanceof BadRequestException ||
        err instanceof NotFoundException
      ) {
        throw err;
      }
      this.logger.warn(
        `trip seat claim: failed for ${tripId}: ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
      return 'error';
    }
  }

  /**
   * One active trip booking per user unless retrying the same PaymentIntent.
   * Prevents two unpaid card rows where the second markPaid sees soft 'already'.
   */
  private async assertNoDuplicateActiveTripBooking(
    userId: string,
    tripId: string,
    transactionId?: string | null,
  ): Promise<void> {
    const rows = await this.dataSource.query(
      `
      SELECT id, payment
      FROM bookings
      WHERE user_id = $1::uuid
        AND service_id = $2
        AND LOWER(COALESCE(status, '')) NOT IN ('cancelled', 'refunded')
      ORDER BY created_at DESC
      LIMIT 10
      `,
      [userId, `trip:${tripId}`],
    );
    if (!rows?.length) return;

    const tx = String(transactionId ?? '').trim();
    const parsePay = (raw: unknown): Record<string, unknown> => {
      if (raw && typeof raw === 'object') return raw as Record<string, unknown>;
      if (typeof raw === 'string') {
        try {
          const parsed = JSON.parse(raw);
          return parsed && typeof parsed === 'object' ? parsed : {};
        } catch {
          return {};
        }
      }
      return {};
    };

    if (tx.startsWith('pi_') && !tx.includes('_secret_')) {
      const samePi = rows.some((r: { payment?: unknown }) => {
        const pay = parsePay(r.payment);
        return String(pay.transactionId ?? '').trim() === tx;
      });
      // Same PI — createBooking early-return / upgrade handles reuse.
      if (samePi) return;
    }

    throw new ConflictException(
      'You already have an active booking for this trip',
    );
  }

  /** Organizer (user or dive-center owner) cannot book their own trip. */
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

  private static readonly GEAR_ITEM_UUID =
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

  /** Extract concrete center_gear_items ids from booking gear_rental JSON. */
  private extractGearItemIds(gearRental: unknown): string[] {
    return extractGearItemIdsFromRental(gearRental);
  }

  /** Soft-hold TTL minutes for unpaid card (env `GEAR_SOFT_HOLD_TTL_MINUTES`, default 45, clamp 15–180). */
  private gearSoftHoldTtlMinutes(): number {
    const raw = Number(process.env.GEAR_SOFT_HOLD_TTL_MINUTES ?? 45);
    if (!Number.isFinite(raw)) return 45;
    return Math.max(15, Math.min(180, Math.floor(raw)));
  }

  /**
   * Soft-hold TTL for on-site/cash pending bookings (env `ON_SITE_SOFT_HOLD_TTL_MINUTES`,
   * default 7 days). Much longer than card — centers often confirm overnight/weekend.
   * Clamp 1–30 days.
   */
  private onSiteSoftHoldTtlMinutes(): number {
    const raw = Number(process.env.ON_SITE_SOFT_HOLD_TTL_MINUTES ?? 10080);
    if (!Number.isFinite(raw)) return 10080;
    return Math.max(24 * 60, Math.min(30 * 24 * 60, Math.floor(raw)));
  }

  private softHoldTtlMinutesForMethod(method: string): number {
    const m = method.toLowerCase();
    if (m === 'on_site' || m === 'onsite' || m === 'cash') {
      return this.onSiteSoftHoldTtlMinutes();
    }
    return this.gearSoftHoldTtlMinutes();
  }

  /**
   * Soft-hold rental SKUs for a booking: FOR UPDATE + status available → reserved,
   * linked via payload.reservedBookingId + reservedAt. Conflict → 409.
   * Expired unpaid holds may be reclaimed under the row lock.
   */
  private async reserveGearItemsForBooking(
    bookingId: string,
    diveCenterId: string,
    gearRental: unknown,
    manager?: EntityManager,
  ): Promise<void> {
    const ids = this.extractGearItemIds(gearRental);
    if (!ids.length) return;
    if (!String(diveCenterId ?? '').trim()) {
      throw new BadRequestException(
        'Gear rental requires a dive center booking',
      );
    }

    const run = async (m: EntityManager) => {
      const locked = await m.query(
        `
        SELECT id, status, payload, updated_at FROM center_gear_items
        WHERE dive_center_id = $1::uuid
          AND id = ANY($2::uuid[])
        FOR UPDATE
        `,
        [diveCenterId, ids],
      );
      if (locked.length !== ids.length) {
        throw new ConflictException(
          'One or more rental gear items are unavailable; refresh and retry',
        );
      }
      const toClaim: string[] = [];
      const ttl = this.gearSoftHoldTtlMinutes();
      for (const row of locked) {
        const st = String(row.status ?? '')
          .trim()
          .toLowerCase();
        const payload =
          row.payload && typeof row.payload === 'object' ? row.payload : {};
        const heldBy = String(
          (payload as Record<string, unknown>).reservedBookingId ?? '',
        ).trim();
        // Idempotent: already held by this booking is OK (upgrade/retry).
        if (st === 'reserved' && heldBy === bookingId) {
          continue;
        }
        if (st === 'reserved' && heldBy) {
          const expired = await this.isUnpaidGearSoftHoldExpired(
            m,
            heldBy,
            payload as Record<string, unknown>,
            row.updated_at,
            ttl,
          );
          if (expired) {
            // Clear stale hold so the conditional UPDATE below can claim.
            await m.query(
              `
              UPDATE center_gear_items
              SET status = 'available',
                  payload = COALESCE(payload, '{}'::jsonb)
                    - 'reservedBookingId' - 'reservedAt',
                  updated_at = NOW()
              WHERE id = $1::uuid
                AND LOWER(COALESCE(status, '')) = 'reserved'
                AND payload->>'reservedBookingId' = $2
              `,
              [row.id, heldBy],
            );
            toClaim.push(String(row.id));
            continue;
          }
          throw new ConflictException(
            'One or more rental gear items are unavailable; refresh and retry',
          );
        }
        if (st !== 'available') {
          throw new ConflictException(
            'One or more rental gear items are unavailable; refresh and retry',
          );
        }
        toClaim.push(String(row.id));
      }
      if (!toClaim.length) return;
      const updated = await m.query(
        `
        UPDATE center_gear_items
        SET status = 'reserved',
            payload = COALESCE(payload, '{}'::jsonb) || jsonb_build_object(
              'reservedBookingId', $1::text,
              'reservedAt', NOW()
            ),
            updated_at = NOW()
        WHERE dive_center_id = $2::uuid
          AND id = ANY($3::uuid[])
          AND LOWER(COALESCE(status, '')) = 'available'
        RETURNING id
        `,
        [bookingId, diveCenterId, toClaim],
      );
      if (updated.length !== toClaim.length) {
        throw new ConflictException(
          'One or more rental gear items are unavailable; refresh and retry',
        );
      }
    };

    if (manager) {
      await run(manager);
      return;
    }
    await this.dataSource.transaction(async (m) => run(m));
  }

  /**
   * True when a reservedBookingId points at a missing / cancelled booking, or an
   * unpaid pending/quoted booking whose soft-hold is older than TTL.
   */
  private async isUnpaidGearSoftHoldExpired(
    manager: EntityManager,
    heldByBookingId: string,
    gearPayload: Record<string, unknown>,
    gearUpdatedAt: unknown,
    ttlMinutes: number,
  ): Promise<boolean> {
    const rows = await manager.query(
      `SELECT id, status, payment, created_at FROM bookings WHERE id = $1::uuid`,
      [heldByBookingId],
    );
    if (!rows.length) return true;
    const b = rows[0];
    const status = String(b.status ?? '')
      .trim()
      .toLowerCase();
    if (status === 'cancelled' || status === 'refunded') return true;
    const payment =
      b.payment && typeof b.payment === 'object'
        ? b.payment
        : typeof b.payment === 'string'
          ? (() => {
              try {
                return JSON.parse(b.payment);
              } catch {
                return {};
              }
            })()
          : {};
    if (String(payment.status ?? '').toLowerCase() === 'paid') return false;
    if (status !== 'pending' && status !== 'quoted') return false;

    const reservedRaw = gearPayload.reservedAt;
    let heldAt: Date | null = null;
    if (typeof reservedRaw === 'string' && reservedRaw.trim()) {
      const d = new Date(reservedRaw);
      if (!Number.isNaN(d.getTime())) heldAt = d;
    } else if (reservedRaw instanceof Date) {
      heldAt = reservedRaw;
    }
    if (!heldAt && gearUpdatedAt) {
      const d = new Date(gearUpdatedAt as string | Date);
      if (!Number.isNaN(d.getTime())) heldAt = d;
    }
    if (!heldAt && b.created_at) {
      const d = new Date(b.created_at);
      if (!Number.isNaN(d.getTime())) heldAt = d;
    }
    if (!heldAt) return false;
    return Date.now() - heldAt.getTime() >= ttlMinutes * 60_000;
  }

  /**
   * Course / center-service seat cap under row lock.
   * - Per booking: guests must be ≤ maxParticipants (when max > 0).
   * - Same calendar day: sum of active booking seats must stay ≤ max.
   * Trips and non-UUID placeholder service ids are skipped.
   */
  private async assertCatalogCapacity(
    manager: EntityManager,
    diveCenterId: string,
    serviceId: string,
    guests: number,
    bookingDate: string | Date | null | undefined,
    excludeBookingId?: string,
    opts?: { verifyIncludingSelf?: boolean },
  ): Promise<void> {
    const sid = String(serviceId ?? '').trim();
    if (!sid || /^trip:/i.test(sid)) return;
    if (!BookingsService.GEAR_ITEM_UUID.test(sid)) return;
    if (
      sid === 'open_water_request' ||
      sid === 'pool_session_request'
    ) {
      return;
    }

    const spots = Math.max(1, Math.min(200, guests));
    let max = 0;
    let kind: 'course' | 'service' | null = null;

    // Courses: lock by id, then enforce center ownership (on-site previously
    // skipped this — card path checks in priceCourse). Wrong-center course must
    // not fall through to center_services and silently skip capacity.
    const courses = await manager.query(
      `
      SELECT id, max_participants, dive_center_id
      FROM courses
      WHERE id = $1::uuid
      FOR UPDATE
      `,
      [sid],
    );
    if (courses.length) {
      const courseCenter = String(courses[0].dive_center_id ?? '').trim();
      if (!courseCenter || courseCenter !== String(diveCenterId).trim()) {
        throw new BadRequestException(
          'Course does not belong to this dive center',
        );
      }
      kind = 'course';
      max = Math.max(1, Math.min(100, Number(courses[0].max_participants) || 8));
    } else {
      const services = await manager.query(
        `
        SELECT id, max_participants
        FROM center_services
        WHERE id = $1::uuid
          AND dive_center_id = $2::uuid
        FOR UPDATE
        `,
        [sid, diveCenterId],
      );
      if (!services.length) return;
      kind = 'service';
      max = Math.max(0, Math.min(200, Number(services[0].max_participants) || 0));
      if (max <= 0) return; // 0 = unlimited for center services
    }

    if (spots > max) {
      throw new BadRequestException(
        kind === 'course'
          ? `Too many participants for this course (max ${max})`
          : `Too many participants for this service (max ${max})`,
      );
    }

    let day: string | null = null;
    if (bookingDate != null && String(bookingDate).trim()) {
      const d = new Date(bookingDate);
      if (!Number.isNaN(d.getTime())) {
        day = d.toISOString().slice(0, 10);
      }
    }
    if (!day) return;

    // verifyIncludingSelf: booking already inserted — count everyone (no exclude)
    // and require total ≤ max. Otherwise exclude self and reserve `spots`.
    const excludeId = opts?.verifyIncludingSelf
      ? null
      : (excludeBookingId ?? null);

    const counted = await manager.query(
      `
      SELECT COALESCE(SUM(
        GREATEST(
          1,
          LEAST(
            200,
            COALESCE(
              NULLIF(participants_count, 0),
              CASE
                WHEN jsonb_typeof(participants) = 'array'
                  THEN jsonb_array_length(participants)
                ELSE 1
              END,
              1
            )
          )
        )
      ), 0)::int AS seats
      FROM bookings
      WHERE service_id = $1
        AND dive_center_id = $2::uuid
        AND status NOT IN ('cancelled', 'refunded')
        AND (date AT TIME ZONE 'UTC')::date = $3::date
        AND ($4::uuid IS NULL OR id <> $4::uuid)
      `,
      [sid, diveCenterId, day, excludeId],
    );
    const used = Number(counted[0]?.seats ?? 0) || 0;
    const over = opts?.verifyIncludingSelf
      ? used > max
      : used + spots > max;
    if (over) {
      throw new ConflictException(
        kind === 'course'
          ? `Course is full for this date (max ${max} seats)`
          : `Service is full for this date (max ${max} seats)`,
      );
    }
  }

  /**
   * Cron / ops: cancel abandoned unpaid bookings past soft-hold TTL and
   * release any reserved gear (and trip seats if claimed).
   * Card methods use a short TTL (abandoned PaymentSheet). On-site/cash use a
   * much longer TTL so legitimate “await center confirm” bookings survive nights/weekends.
   */
  async expireAbandonedUnpaidSoftHolds(
    ttlMinutes?: number,
  ): Promise<number> {
    const cardTtl = ttlMinutes ?? this.gearSoftHoldTtlMinutes();
    const onSiteTtl = this.onSiteSoftHoldTtlMinutes();
    const candidates = await this.dataSource.query(
      `
      SELECT DISTINCT b.id
      FROM bookings b
      WHERE LOWER(COALESCE(b.status, '')) IN ('pending', 'quoted')
        AND LOWER(COALESCE(b.payment->>'status', '')) IS DISTINCT FROM 'paid'
        AND (
          (
            LOWER(COALESCE(b.payment->>'method', '')) IN (
              'online', 'apple_pay', 'google_pay'
            )
            AND b.created_at < NOW() - make_interval(mins => $1::int)
          )
          OR (
            LOWER(COALESCE(b.payment->>'method', '')) IN (
              'on_site', 'onsite', 'cash'
            )
            AND b.created_at < NOW() - make_interval(mins => $2::int)
          )
        )
        AND (
          EXISTS (
            SELECT 1 FROM center_gear_items g
            WHERE LOWER(COALESCE(g.status, '')) = 'reserved'
              AND g.payload->>'reservedBookingId' = b.id::text
          )
          OR (
            b.service_id ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$'
            AND b.service_id NOT ILIKE 'trip:%'
          )
          OR b.service_id ILIKE 'trip:%'
        )
      ORDER BY b.id
      LIMIT 100
      `,
      [cardTtl, onSiteTtl],
    );

    let expired = 0;
    for (const row of candidates as { id: string }[]) {
      const bookingId = String(row.id);
      try {
        // Peek local payment before cancel — a succeeded PI must never be
        // TTL-cancelled / refunded. Stripe outside TX.
        // Do NOT call settleStripeOnCancelOrRefund here: that refunds succeeded
        // PIs (peek→settle race). Cancel open intents only; if pay succeeds
        // between peek and cancel, markPaid instead.
        const peek = await this.dataSource.query(
          `SELECT payment FROM bookings WHERE id = $1 LIMIT 1`,
          [bookingId],
        );
        if (!peek.length) continue;
        const peekPay =
          peek[0].payment && typeof peek[0].payment === 'object'
            ? peek[0].payment
            : {};
        const peekTx = String(peekPay.transactionId ?? '').trim();
        let settledPayment: Record<string, unknown> | null = null;
        if (
          peekTx.startsWith('pi_') &&
          !peekTx.includes('_secret_') &&
          String(peekPay.status ?? '').toLowerCase() !== 'paid'
        ) {
          const stripe = this.bookingsStripe.getStripe();
          if (!stripe) {
            // Card soft-hold with PI but Stripe unset — never locally cancel /
            // release seats while a charge may still be open or captured.
            this.logger.warn(
              `soft-hold TTL skip expire ${bookingId}: Stripe unset with PI ${peekTx}`,
            );
            continue;
          }
          try {
            const intent = await stripe.paymentIntents.retrieve(peekTx);
            if (intent.status === 'succeeded') {
              await this.markPaidByPaymentIntentId(peekTx);
              continue;
            }
            if (
              intent.status === 'processing' ||
              intent.status === 'requires_capture'
            ) {
              // Still settling — do not expire soft-hold yet.
              continue;
            }
            if (
              intent.status === 'requires_payment_method' ||
              intent.status === 'requires_confirmation' ||
              intent.status === 'requires_action'
            ) {
              try {
                await stripe.paymentIntents.cancel(peekTx);
                settledPayment = {
                  ...peekPay,
                  status: 'cancelled',
                  cancelledAt: new Date().toISOString(),
                };
              } catch (cancelErr: unknown) {
                // Race: PI may have succeeded between retrieve and cancel.
                try {
                  const again = await stripe.paymentIntents.retrieve(peekTx);
                  if (again.status === 'succeeded') {
                    await this.markPaidByPaymentIntentId(peekTx);
                    continue;
                  }
                  if (
                    again.status === 'processing' ||
                    again.status === 'requires_capture'
                  ) {
                    continue;
                  }
                  if (again.status === 'canceled') {
                    settledPayment = {
                      ...peekPay,
                      status: 'cancelled',
                      cancelledAt: new Date().toISOString(),
                    };
                  } else {
                    this.logger.warn(
                      `soft-hold TTL PI cancel race for ${bookingId}: ${
                        cancelErr instanceof Error
                          ? cancelErr.message
                          : String(cancelErr)
                      } (status=${again.status}); skip expire`,
                    );
                    continue;
                  }
                } catch (recheckErr: unknown) {
                  this.logger.warn(
                    `soft-hold TTL PI recheck failed for ${bookingId}: ${
                      recheckErr instanceof Error
                        ? recheckErr.message
                        : String(recheckErr)
                    }; skip expire`,
                  );
                  continue;
                }
              }
            } else if (intent.status === 'canceled') {
              settledPayment = {
                ...peekPay,
                status: 'cancelled',
                cancelledAt: new Date().toISOString(),
              };
            } else {
              // Unknown / terminal non-cancelable — do not refund or cancel booking.
              this.logger.warn(
                `soft-hold TTL skip expire ${bookingId}: PI ${peekTx} status=${intent.status}`,
              );
              continue;
            }
          } catch (err: unknown) {
            this.logger.warn(
              `soft-hold TTL Stripe peek failed for ${bookingId}: ${
                err instanceof Error ? err.message : String(err)
              }`,
            );
            // Stripe unreachable: skip expire so we never locally cancel while
            // a charge may still be in flight (safer than blind refund).
            continue;
          }
        }

        const did = await this.dataSource.transaction(async (manager) => {
          const locked = await manager.query(
            `SELECT * FROM bookings WHERE id = $1 FOR UPDATE`,
            [bookingId],
          );
          if (!locked.length) return false;
          const b = locked[0];
          const status = String(b.status ?? '')
            .trim()
            .toLowerCase();
          if (status !== 'pending' && status !== 'quoted') return false;
          const payment =
            b.payment && typeof b.payment === 'object' ? b.payment : {};
          const payStatus = String(payment.status ?? '').toLowerCase();
          // Pay may land between Stripe peek and this lock (webhook markPaid
          // waits on FOR UPDATE). Never free seats once payment is paid.
          if (payStatus === 'paid') {
            return false;
          }
          const method = String(payment.method ?? '').toLowerCase();
          if (
            ![
              'online',
              'apple_pay',
              'google_pay',
              'on_site',
              'onsite',
              'cash',
            ].includes(method)
          ) {
            return false;
          }
          const methodTtl = this.softHoldTtlMinutesForMethod(method);
          const created = new Date(b.created_at);
          if (
            Number.isNaN(created.getTime()) ||
            Date.now() - created.getTime() < methodTtl * 60_000
          ) {
            return false;
          }

          const lockedTx = String(payment.transactionId ?? '').trim();
          // Card soft-hold still pointing at a live PI: only expire after the
          // outer Stripe peek cancelled (or found canceled) that same PI.
          // Stale settledPayment for a replaced transactionId must not win.
          if (
            lockedTx.startsWith('pi_') &&
            !lockedTx.includes('_secret_') &&
            payStatus !== 'cancelled' &&
            payStatus !== 'refunded'
          ) {
            if (!settledPayment) {
              return false;
            }
            const settledTx = String(
              settledPayment.transactionId ?? peekTx ?? '',
            ).trim();
            if (settledTx && settledTx !== lockedTx) {
              return false;
            }
          }

          const note =
            '[soft-hold-ttl] Auto-cancelled unpaid abandoned booking';
          const priorNotes = String(b.notes ?? '').trim();
          const notes = priorNotes.includes('[soft-hold-ttl]')
            ? priorNotes
            : priorNotes
              ? `${priorNotes}\n${note}`
              : note;

          // Merge onto locked payment — never replace with a stale peek snapshot
          // that could clobber a newer transactionId written between peek/lock.
          const nextPayment = settledPayment
            ? {
                ...payment,
                ...settledPayment,
                status: 'cancelled',
                cancelledAt:
                  settledPayment.cancelledAt ?? new Date().toISOString(),
                transactionId: lockedTx || settledPayment.transactionId,
              }
            : payment;

          // Cancel first (paid-guard in WHERE); only then release seats/gear.
          // If pay flipped to paid under the lock wait, UPDATE matches nothing
          // and we never free inventory.
          const updated = await manager.query(
            `
            UPDATE bookings
            SET status = 'cancelled',
                payment = $2::jsonb,
                notes = $3,
                updated_at = NOW()
            WHERE id = $1
              AND LOWER(COALESCE(status, '')) IN ('pending', 'quoted')
              AND LOWER(COALESCE(payment->>'status', '')) IS DISTINCT FROM 'paid'
            RETURNING id
            `,
            [bookingId, JSON.stringify(nextPayment), notes],
          );
          if (!Array.isArray(updated) || updated.length === 0) {
            return false;
          }

          await this.releaseGearItemsForBooking(bookingId, manager);
          await this.releaseTripSpotsForBooking(b, manager);
          return true;
        });
        if (did) expired += 1;
      } catch (err: unknown) {
        this.logger.warn(
          `soft-hold TTL expire failed for ${bookingId}: ${
            err instanceof Error ? err.message : String(err)
          }`,
        );
      }
    }
    return expired;
  }

  /** Query runner that shares the caller's transaction when provided. */
  private releaseQueryRunner(manager?: EntityManager): {
    query: (sql: string, params?: unknown[]) => Promise<any>;
  } {
    return manager ?? this.dataSource;
  }

  /** Release gear soft-holds linked to a booking (cancel / failed seat claim). */
  private async releaseGearItemsForBooking(
    bookingId: string,
    manager?: EntityManager,
  ): Promise<void> {
    const id = String(bookingId ?? '').trim();
    if (!id) return;
    await this.releaseQueryRunner(manager).query(
      `
      UPDATE center_gear_items
      SET status = 'available',
          payload = COALESCE(payload, '{}'::jsonb)
            - 'reservedBookingId' - 'reservedAt',
          updated_at = NOW()
      WHERE LOWER(COALESCE(status, '')) = 'reserved'
        AND payload->>'reservedBookingId' = $1
      `,
      [id],
    );
  }

  /**
   * When a trip:{id} booking is cancelled/refunded, free roster seats this
   * booking claimed. Prefer participant ids (same as rollbackTripSpotClaim).
   * Never strip by booker userId when ids are present — that would kick a prior
   * free/on-site join off the roster when a later card-attach booking cancels.
   */
  private async releaseTripSpotsForBooking(
    bookingRow: any,
    manager?: EntityManager,
  ): Promise<void> {
    const tripMatch = String(bookingRow.service_id ?? '').match(
      /^trip:([0-9a-f-]{36})$/i,
    );
    if (!tripMatch) return;
    const tripId = tripMatch[1];
    const userId = String(bookingRow.user_id ?? '');
    if (!userId) return;

    let bookingParticipantIds: string[] = [];
    let parts = bookingRow.participants;
    if (typeof parts === 'string') {
      try {
        parts = JSON.parse(parts);
      } catch {
        parts = [];
      }
    }
    if (Array.isArray(parts)) {
      bookingParticipantIds = parts
        .map((p: any) => String(p?.id ?? '').trim())
        .filter(Boolean);
    }
    const guests = Math.max(
      1,
      Math.min(
        200,
        Number(bookingRow.participants_count) ||
          (Array.isArray(parts) ? parts.length : 0) ||
          1,
      ),
    );

    const q = this.releaseQueryRunner(manager);

    // Legacy orphan skeletons may store empty participants while seats were
    // claimed (booker + null-userId guests sharing bookedAt). Only release that
    // way when no other active trip booking exists for this user (prior
    // free/on-site join must stay on the roster).
    if (bookingParticipantIds.length === 0) {
      const others = await q.query(
        `
        SELECT id FROM bookings
        WHERE user_id = $1
          AND service_id = $2
          AND id IS DISTINCT FROM $3
          AND LOWER(COALESCE(status, '')) NOT IN ('cancelled', 'refunded')
        LIMIT 1
        `,
        [userId, `trip:${tripId}`, String(bookingRow.id ?? '')],
      );
      if (others?.length) {
        this.logger.log(
          `releaseTripSpots: skip userId release for booking ${bookingRow.id} — other active trip booking exists`,
        );
        return;
      }
    }

    try {
      if (bookingParticipantIds.length > 0) {
        await q.query(
          `
          UPDATE trips SET
            participants = COALESCE((
              SELECT jsonb_agg(elem)
              FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) elem
              WHERE NOT (elem->>'id' = ANY($2::text[]))
            ), '[]'::jsonb),
            booked_spots = GREATEST(
              0,
              booked_spots - LEAST(
                $3::int,
                (
                  SELECT COUNT(*)::int
                  FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) elem
                  WHERE elem->>'id' = ANY($2::text[])
                )
              )
            ),
            updated_at = NOW()
          WHERE id = $1
          `,
          [tripId, bookingParticipantIds, guests],
        );
      } else {
        // Free the whole reclaim/on-site batch: booker userId + null-userId
        // guests that share the booker's bookedAt (multi-guest placeholders).
        // Stripping only by userId left ghost guest seats and under-decremented
        // booked_spots after refund/cancel.
        const tripRows = await q.query(
          `SELECT participants FROM trips WHERE id = $1 LIMIT 1`,
          [tripId],
        );
        const existing = this.parseParticipantsArray(tripRows?.[0]?.participants);
        const bookerSeat = existing.find(
          (p) => String(p?.userId ?? p?.user_id ?? '') === userId,
        );
        const claimAt = bookerSeat
          ? String((bookerSeat as { bookedAt?: string }).bookedAt ?? '')
          : '';
        const releaseIds = existing
          .filter((p) => {
            const uid = String(p?.userId ?? p?.user_id ?? '');
            if (uid === userId) return true;
            if (
              claimAt &&
              !uid &&
              String((p as { bookedAt?: string }).bookedAt ?? '') === claimAt
            ) {
              return true;
            }
            return false;
          })
          .map((p) => String(p?.id ?? '').trim())
          .filter(Boolean)
          .slice(0, guests);

        if (releaseIds.length > 0) {
          await q.query(
            `
            UPDATE trips SET
              participants = COALESCE((
                SELECT jsonb_agg(elem)
                FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) elem
                WHERE NOT (elem->>'id' = ANY($2::text[]))
              ), '[]'::jsonb),
              booked_spots = GREATEST(
                0,
                booked_spots - LEAST(
                  $3::int,
                  (
                    SELECT COUNT(*)::int
                    FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) elem
                    WHERE elem->>'id' = ANY($2::text[])
                  )
                )
              ),
              updated_at = NOW()
            WHERE id = $1
            `,
            [tripId, releaseIds, guests],
          );
        } else {
          await q.query(
            `
            UPDATE trips SET
              participants = COALESCE((
                SELECT jsonb_agg(elem)
                FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) elem
                WHERE NOT (elem->>'userId' = $2 OR elem->>'user_id' = $2)
              ), '[]'::jsonb),
              booked_spots = GREATEST(
                0,
                booked_spots - LEAST(
                  $3::int,
                  (
                    SELECT COUNT(*)::int
                    FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) elem
                    WHERE elem->>'userId' = $2 OR elem->>'user_id' = $2
                  )
                )
              ),
              updated_at = NOW()
            WHERE id = $1
            `,
            [tripId, userId, guests],
          );
        }
      }
    } catch (err: unknown) {
      this.logger.error(
        `Failed to release trip seats for booking ${bookingRow.id} trip ${tripId}: ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
      // Do not ack cancel as settled while capacity stays inflated.
      throw err instanceof Error
        ? err
        : new ServiceUnavailableException(
            `Failed to release trip seats for booking ${bookingRow.id}`,
          );
    }
  }

  /**
   * After orphan reclaim / markPaid overbook — refund the PI and mark the
   * booking cancelled/refunded.
   *
   * Settle Stripe FIRST, then release seats/gear. Freeing capacity before
   * settle left capture live on settle fail while webhook mapped to 400
   * (no Stripe retry). Transient settle / release failures throw 503.
   */
  private async refundOverbookedTripReclaim(
    bookingId: string,
    payment: Record<string, unknown>,
    reason: 'full' | 'missing' | 'error',
    tripId: string,
  ): Promise<void> {
    let settled: Record<string, unknown>;
    try {
      // Force mustSettle: markPaid callers pass pending payment while PI succeeded.
      settled = await this.settleStripeOnCancelOrRefund({
        ...payment,
        status: 'paid',
      });
    } catch (err: unknown) {
      if (err instanceof ServiceUnavailableException) {
        throw err;
      }
      const detail = err instanceof Error ? err.message : String(err);
      this.logger.error(
        `refundOverbookedTripReclaim: settle failed for ${bookingId} trip ${tripId}: ${detail}`,
      );
      throw new ServiceUnavailableException(
        `Could not settle PaymentIntent before overbook refund for ${bookingId}; retry later`,
      );
    }
    const settledStatus = String(settled.status ?? '').toLowerCase();
    if (settledStatus !== 'refunded' && settledStatus !== 'cancelled') {
      this.logger.error(
        `refundOverbookedTripReclaim: settle incomplete for ${bookingId} (status=${settledStatus})`,
      );
      throw new ServiceUnavailableException(
        `Could not settle PaymentIntent before overbook refund for ${bookingId}; retry later`,
      );
    }

    // Money left — now free capacity. Release failures 503 so webhook retries.
    try {
      const seatRows = await this.dataSource.query(
        `
        SELECT id, user_id, service_id, participants, participants_count, status
        FROM bookings
        WHERE id = $1
        LIMIT 1
        `,
        [bookingId],
      );
      if (seatRows?.length) {
        await this.releaseTripSpotsForBooking(seatRows[0]);
      }
    } catch (releaseErr: unknown) {
      this.logger.error(
        `refundOverbookedTripReclaim: seat release failed for ${bookingId} trip ${tripId}: ${
          releaseErr instanceof Error ? releaseErr.message : String(releaseErr)
        }`,
      );
      throw new ServiceUnavailableException(
        `Failed to release trip seats after overbook settle for ${bookingId}`,
      );
    }

    try {
      await this.releaseGearItemsForBooking(bookingId);
    } catch (gearErr: unknown) {
      this.logger.error(
        `refundOverbookedTripReclaim: gear release failed for ${bookingId}: ${
          gearErr instanceof Error ? gearErr.message : String(gearErr)
        }`,
      );
      throw new ServiceUnavailableException(
        `Failed to release gear after overbook settle for ${bookingId}`,
      );
    }

    const note =
      `[orphan-reclaim] Auto-refunded: trip ${tripId} seats unavailable (${reason})`;
    const nextStatus: BookingStatus =
      settledStatus === 'refunded' ? 'refunded' : 'cancelled';
    const updated = await this.dataSource.query(
      `
      UPDATE bookings SET
        status = $2,
        payment = $3::jsonb,
        notes = CASE
          WHEN notes IS NULL OR notes = '' THEN $4
          ELSE notes || E'\\n' || $4
        END,
        updated_at = NOW()
      WHERE id = $1
      RETURNING id, user_id
      `,
      [bookingId, nextStatus, JSON.stringify(settled), note],
    );
    this.logger.warn(
      `orphan reclaim: refunded booking ${bookingId} after failed seat claim (${reason})`,
    );
    if (updated.length) {
      await this.notifyBookingOwnerOfStatusChange(
        {
          id: String(updated[0].id),
          userId: String(updated[0].user_id),
          status: nextStatus,
        },
        nextStatus,
      );
    }
  }

  /**
   * Stripe webhook only: set payment.status=paid when PaymentIntent succeeds.
   * Matches bookings.payment.transactionId === paymentIntentId (pi_…).
   * Verifies Stripe amount/currency and bound PI metadata against the booking row
   * (no silent underpay / no PI reuse on a different booking context).
   *
   * Permanent amount/metadata mismatches auto-refund (or cancel) the PI when safe
   * so money is not left captured indefinitely. Disputes stay needs_review for ops.
   * Transient ops issues throw ServiceUnavailableException (503).
   */
  async markPaidByPaymentIntentId(paymentIntentId: string): Promise<boolean> {
    const pi = paymentIntentId?.trim();
    if (!pi || !pi.startsWith('pi_') || pi.includes('_secret_')) {
      return false;
    }
    const rows = await this.dataSource.query(
      `
      SELECT id, user_id, dive_center_id, service_id, instructor_id, date, date_end,
             participants, participants_count, equipment_rental, gear_rental, notes,
             payment, status
      FROM bookings
      WHERE payment->>'transactionId' = $1
      LIMIT 1
      `,
      [pi],
    );
    if (!rows.length) {
      return false;
    }
    const row = rows[0];
    const current =
      row.payment && typeof row.payment === 'object' ? row.payment : {};
    const payStatus = String(current.status ?? '').toLowerCase();
    if (payStatus === 'paid') {
      return true;
    }
    // Already escalated — ack only after settle retry (or dispute). Prior bug
    // gated on !autoRefundAttemptedAt so a failed settle that escalated then
    // ACKed forever while capture stayed live. Retry whenever not yet refunded.
    if (payStatus === 'needs_review') {
      const priorReason = String(current.needsReviewReason ?? '');
      if (!/dispute/i.test(priorReason) && !current.autoRefundedAt) {
        await this.autoRefundPermanentPaymentMismatch(
          row.id,
          current,
          priorReason || 'needs_review retry settle',
        );
      }
      return true;
    }
    // Never revive a refunded settlement as paid; ack so Stripe stops.
    if (payStatus === 'refunded') {
      return true;
    }
    // payStatus === 'cancelled' may be a local soft-hold cancel while Stripe
    // still holds a captured charge — do not early-ack; settle below.
    const bookingStatus = String(row.status ?? '').toLowerCase();
    if (
      payStatus === 'cancelled' ||
      bookingStatus === 'cancelled' ||
      bookingStatus === 'refunded'
    ) {
      // Soft-hold TTL (or concurrent cancel) may have cancelled while Stripe
      // still holds a captured charge — refund instead of acking stranded money.
      // Force mustSettle (status paid): local payment may still be pending/cancelled
      // while the webhook proves capture. Never escalate+ACK on settle fail —
      // 503 so Stripe retries while capture may be live.
      try {
        const settled = await this.settleStripeOnCancelOrRefund({
          ...current,
          // Treat as captured for settle fail-closed; PI succeeded webhook.
          status: 'paid',
          transactionId: pi,
        });
        const settledStatus = String(settled.status ?? '').toLowerCase();
        if (
          settledStatus === 'refunded' ||
          settledStatus === 'cancelled'
        ) {
          // Soft-hold TTL writes payment.status=cancelled — must allow
          // cancelled → refunded/cancelled settlement (prior NOT IN excluded
          // cancelled so Stripe refunds were never persisted while webhook acked).
          const written = await this.persistPaymentSettlementAllowingCancelled(
            row.id,
            settled,
          );
          if (!written) {
            await this.flagPaymentNeedsReview(
              row.id,
              { ...settled, transactionId: pi },
              'payment succeeded after booking cancelled; refunded but could not persist settlement',
            );
          }
          return true;
        }
        // mustSettle should have thrown; incomplete settle → 503 for retry.
        throw new ServiceUnavailableException(
          `Could not settle PaymentIntent after cancel for ${row.id}; retry later`,
        );
      } catch (err: unknown) {
        if (err instanceof ServiceUnavailableException) {
          throw err;
        }
        this.logger.warn(
          `markPaid on cancelled booking ${row.id}: settle failed: ${
            err instanceof Error ? err.message : String(err)
          }`,
        );
        throw new ServiceUnavailableException(
          `Could not settle PaymentIntent after cancel for ${row.id}; retry later`,
        );
      }
    }

    const stripe = this.bookingsStripe.getStripe();
    if (!stripe) {
      this.logger.error(
        `Cannot mark booking ${row.id} paid: Stripe not configured (transient)`,
      );
      throw new ServiceUnavailableException('Stripe is not configured');
    }
    let intent: Awaited<ReturnType<typeof stripe.paymentIntents.retrieve>>;
    try {
      intent = await stripe.paymentIntents.retrieve(pi);
    } catch (err: unknown) {
      this.logger.warn(
        `Stripe retrieve failed for ${pi} (transient): ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
      throw new ServiceUnavailableException(
        `Could not retrieve PaymentIntent ${pi}`,
      );
    }
    if (intent.status !== 'succeeded') {
      if (
        intent.status === 'processing' ||
        intent.status === 'requires_capture'
      ) {
        throw new ServiceUnavailableException(
          `PaymentIntent ${pi} not settled yet (${intent.status})`,
        );
      }
      await this.autoRefundPermanentPaymentMismatch(
        row.id,
        current,
        `PaymentIntent status is ${intent.status} after payment_intent.succeeded`,
      );
      return true;
    }
    const received =
      intent.amount_received > 0 ? intent.amount_received : intent.amount;
    const bookingCents = Math.round(Number(current.amount ?? 0) * 100);
    const currency = String(intent.currency || '').toUpperCase();
    const bookingCurrency = String(current.currency ?? '')
      .trim()
      .toUpperCase();
    if (
      !Number.isFinite(bookingCents) ||
      bookingCents <= 0 ||
      received !== bookingCents ||
      (bookingCurrency && currency && bookingCurrency !== currency)
    ) {
      await this.autoRefundPermanentPaymentMismatch(
        row.id,
        current,
        `amount/currency mismatch stripe=${received} ${currency} booking=${bookingCents} ${bookingCurrency}`,
      );
      return true;
    }

    // Catalog price TOCTOU: re-quote trip/course/service (+ gear) against live DB.
    // Price changed / SKU removed / cabin option gone → refuse capture (refund).
    try {
      const meta = (intent.metadata ?? {}) as Record<string, string>;
      await assertLiveCatalogPriceMatchesIntent(
        this.dataSource,
        meta,
        received,
        currency,
      );
    } catch (err: unknown) {
      const detail =
        err instanceof BadRequestException || err instanceof NotFoundException
          ? (() => {
              const resp = err.getResponse();
              const msg =
                typeof resp === 'string'
                  ? resp
                  : ((resp as { message?: string | string[] })?.message ??
                    err.message);
              return Array.isArray(msg) ? msg.join('; ') : String(msg);
            })()
          : err instanceof Error
            ? err.message
            : String(err);
      await this.autoRefundPermanentPaymentMismatch(
        row.id,
        current,
        `live catalog re-quote failed: ${detail}`.slice(0, 500),
      );
      return true;
    }

    try {
      this.bookingsStripe.assertIntentMetadataForBookingRow(intent, {
        userId: String(row.user_id),
        diveCenterId: String(row.dive_center_id),
        serviceId: String(row.service_id),
        participantsCount: row.participants_count,
        participants: row.participants,
        date: row.date,
        dateEnd: row.date_end,
        equipmentRental:
          row.equipment_rental && typeof row.equipment_rental === 'object'
            ? row.equipment_rental
            : null,
        gearRental: row.gear_rental ?? null,
        instructorPreferences:
          row.instructor_preferences &&
          typeof row.instructor_preferences === 'object'
            ? row.instructor_preferences
            : null,
        notes: row.notes ?? null,
      });
    } catch (err: unknown) {
      if (err instanceof BadRequestException) {
        const msg =
          typeof err.getResponse() === 'string'
            ? String(err.getResponse())
            : ((err.getResponse() as { message?: string | string[] })
                ?.message ?? err.message);
        const detail = Array.isArray(msg) ? msg.join('; ') : String(msg);
        await this.autoRefundPermanentPaymentMismatch(
          row.id,
          current,
          `metadata mismatch: ${detail}`,
        );
        return true;
      }
      throw err;
    }

    // Trip bookings must hold roster seats before payment is marked paid
    // (covers legacy rows created before createBooking claimed seats).
    const tripMatchPaid = String(row.service_id ?? '').match(
      /^trip:([0-9a-f-]{36})$/i,
    );
    /** True only when this call newly claimed seats (must release on !applied). */
    let seatsClaimedThisCall = false;
    if (tripMatchPaid) {
      let parts = row.participants;
      if (typeof parts === 'string') {
        try {
          parts = JSON.parse(parts);
        } catch {
          parts = [];
        }
      }
      const guests = resolveBookingGuests({
        participantsCount: row.participants_count,
        participants: parts,
      });
      let seatResult: 'claimed' | 'already' | 'full' | 'missing' | 'error';
      try {
        seatResult = await this.claimTripSpotsForOrphanReclaim(
          tripMatchPaid[1],
          String(row.user_id),
          guests,
          Array.isArray(parts) ? parts : undefined,
        );
      } catch (err: unknown) {
        if (
          err instanceof ForbiddenException ||
          err instanceof BadRequestException
        ) {
          const detail =
            err instanceof BadRequestException
              ? (() => {
                  const msg =
                    typeof err.getResponse() === 'string'
                      ? String(err.getResponse())
                      : ((err.getResponse() as { message?: string | string[] })
                          ?.message ?? err.message);
                  return Array.isArray(msg) ? msg.join('; ') : String(msg);
                })()
              : err.message;
          await this.autoRefundPermanentPaymentMismatch(
            row.id,
            current,
            `trip seat claim refused: ${detail}`.slice(0, 500),
          );
          return true;
        }
        throw err;
      }
      if (seatResult !== 'claimed' && seatResult !== 'already') {
        await this.refundOverbookedTripReclaim(
          row.id,
          current,
          seatResult === 'missing' || seatResult === 'error'
            ? seatResult
            : 'full',
          tripMatchPaid[1],
        );
        return true;
      }
      seatsClaimedThisCall = seatResult === 'claimed';
    }

    // Deferred unpaid-card gear soft-holds: claim SKUs before flipping paid.
    const markPaidGearIds = this.extractGearItemIds(row.gear_rental);
    if (markPaidGearIds.length) {
      try {
        await this.reserveGearItemsForBooking(
          String(row.id),
          String(row.dive_center_id),
          row.gear_rental,
        );
      } catch (err: unknown) {
        // Keep seats held until Stripe settles — refundOverbooked settles first,
        // then releases seats/gear. Early release + settle fail leaked capacity
        // while capture stayed live (webhook 400, no retry).
        await this.refundOverbookedTripReclaim(
          row.id,
          current,
          'full',
          String(row.service_id ?? ''),
        );
        return true;
      }
    }

    const nextPayment = {
      ...current,
      amount: received / 100,
      currency: currency || bookingCurrency || 'USD',
      status: 'paid',
      transactionId: pi,
      paidAt: new Date().toISOString(),
    };
    // Lock + status-guarded UPDATE so a concurrent payment_failed cannot cancel
    // a just-paid row (and paid cannot revive a cancelled/refunded settlement).
    const applied = await this.dataSource.transaction(async (manager) => {
      const locked = await manager.query(
        `
        SELECT id, payment, status
        FROM bookings
        WHERE id = $1
        FOR UPDATE
        `,
        [row.id],
      );
      if (!locked.length) {
        return false;
      }
      const lockedRow = locked[0];
      const lockedPay =
        lockedRow.payment && typeof lockedRow.payment === 'object'
          ? lockedRow.payment
          : {};
      const lockedPayStatus = String(lockedPay.status ?? '').toLowerCase();
      const lockedBookingStatus = String(lockedRow.status ?? '').toLowerCase();
      if (
        lockedPayStatus === 'paid' ||
        lockedPayStatus === 'needs_review' ||
        lockedPayStatus === 'refunded' ||
        lockedPayStatus === 'cancelled' ||
        lockedBookingStatus === 'cancelled' ||
        lockedBookingStatus === 'refunded'
      ) {
        return lockedPayStatus === 'paid' || lockedPayStatus === 'needs_review';
      }
      const updated = await manager.query(
        `
        UPDATE bookings
        SET payment = $2::jsonb, updated_at = NOW()
        WHERE id = $1
          AND COALESCE(LOWER(payment->>'status'), '') NOT IN (
            'paid', 'refunded', 'cancelled', 'needs_review'
          )
          AND LOWER(COALESCE(status, '')) NOT IN ('cancelled', 'refunded')
        RETURNING id
        `,
        [row.id, JSON.stringify(nextPayment)],
      );
      return updated.length > 0;
    });
    if (!applied) {
      // Concurrent cancel/refund won after we claimed seats/gear.
      // Settle Stripe FIRST — releasing capacity before settle left seats free
      // while capture stayed live when settle failed and the webhook ACKed.
      const racePayment =
        row.payment && typeof row.payment === 'object'
          ? { ...(row.payment as Record<string, unknown>) }
          : {};
      let settled: Record<string, unknown>;
      try {
        settled = await this.settleStripeOnCancelOrRefund({
          ...racePayment,
          // Treat as captured for settle fail-closed; PI is succeeded here.
          status: 'paid',
          transactionId: pi,
        });
      } catch (err: unknown) {
        this.logger.error(
          `markPaid race-after-cancel settle failed for ${row.id}: ${
            err instanceof Error ? err.message : String(err)
          }`,
        );
        if (err instanceof ServiceUnavailableException) {
          throw err;
        }
        throw new ServiceUnavailableException(
          `Failed to settle PaymentIntent after cancel race for ${row.id}; retry later`,
        );
      }
      const settledStatus = String(settled.status ?? '').toLowerCase();
      if (
        settledStatus !== 'refunded' &&
        settledStatus !== 'cancelled'
      ) {
        throw new ServiceUnavailableException(
          `Failed to settle PaymentIntent after cancel race for ${row.id}; retry later`,
        );
      }
      // Money settled — now release phantoms claimed this call.
      if (seatsClaimedThisCall) {
        try {
          await this.releaseTripSpotsForBooking(row);
        } catch (err: unknown) {
          this.logger.error(
            `markPaid: failed to release phantom seats for ${row.id}: ${
              err instanceof Error ? err.message : String(err)
            }`,
          );
          throw new ServiceUnavailableException(
            `Failed to release phantom seats for ${row.id}`,
          );
        }
      }
      if (markPaidGearIds.length) {
        try {
          await this.releaseGearItemsForBooking(String(row.id));
        } catch (err: unknown) {
          this.logger.error(
            `markPaid: failed to release phantom gear for ${row.id}: ${
              err instanceof Error ? err.message : String(err)
            }`,
          );
          throw new ServiceUnavailableException(
            `Failed to release phantom gear for ${row.id}`,
          );
        }
      }
      const written = await this.persistPaymentSettlementAllowingCancelled(
        String(row.id),
        settled,
      );
      if (!written) {
        await this.flagPaymentNeedsReview(
          String(row.id),
          { ...settled, transactionId: pi },
          'payment_intent.succeeded lost race to cancel; refunded but could not persist',
        );
      }
      return true;
    }
    const paidUserId = String(row.user_id);
    await this.notifyBookingOwnerPaymentReceived({
      id: String(row.id),
      userId: paidUserId,
    });
    await this.notifyCenterStaffOfBookingEvent(
      {
        id: String(row.id),
        diveCenterId: String(row.dive_center_id ?? ''),
        instructorId: row.instructor_id ? String(row.instructor_id) : null,
        excludeUserId: paidUserId,
      },
      {
        title: 'New paid booking',
        body: 'A diver paid for a booking. Open the app to confirm.',
      },
      'new_booking',
    );
    return true;
  }

  /**
   * Stripe webhook: Dashboard / API refund → sync booking payment + release seats.
   * Matches bookings.payment.transactionId === paymentIntentId.
   * Partial refunds (amount_refunded < amount) only record refund progress —
   * they do NOT flip status to refunded or release capacity.
   */
  async markRefundedByPaymentIntentId(
    paymentIntentId: string,
    opts?: {
      refundId?: string | null;
      /** Charge.amount (smallest currency unit). */
      amount?: number | null;
      /** Charge.amount_refunded (smallest currency unit). */
      amountRefunded?: number | null;
      /** Charge.refunded — true only when fully refunded. */
      fullyRefunded?: boolean | null;
    },
  ): Promise<boolean> {
    const pi = paymentIntentId?.trim();
    if (!pi || !pi.startsWith('pi_') || pi.includes('_secret_')) {
      return false;
    }
    const amount =
      typeof opts?.amount === 'number' && Number.isFinite(opts.amount)
        ? Math.max(0, Math.floor(opts.amount))
        : null;
    const amountRefunded =
      typeof opts?.amountRefunded === 'number' &&
      Number.isFinite(opts.amountRefunded)
        ? Math.max(0, Math.floor(opts.amountRefunded))
        : null;
    const hasAmountHint = amount !== null && amountRefunded !== null;
    // Full only when Stripe says so, or amount hints prove full coverage.
    // Missing hints must NOT default to full — that would release seats/gear
    // on an ambiguous partial charge.refunded payload.
    const fullyRefunded =
      opts?.fullyRefunded === true ||
      (hasAmountHint && amount! > 0 && amountRefunded! >= amount!);
    if (
      !fullyRefunded &&
      !hasAmountHint &&
      opts?.fullyRefunded !== true &&
      opts?.fullyRefunded !== false
    ) {
      this.logger.warn(
        `charge.refunded for ${pi}: missing amount hints and fullyRefunded flag — treating as partial (capacity kept)`,
      );
    }
    // Lock + status-guarded UPDATE — same race safety as payment_failed /
    // markPaid so concurrent webhooks cannot double-release seats or leave
    // a paid row while capacity is freed.
    const applied = await this.dataSource.transaction(async (manager) => {
      const rows = await manager.query(
        `
        SELECT id, user_id, dive_center_id, instructor_id, service_id,
               participants, participants_count, payment, status
        FROM bookings
        WHERE payment->>'transactionId' = $1
        LIMIT 1
        FOR UPDATE
        `,
        [pi],
      );
      if (!rows.length) {
        return null;
      }
      const row = rows[0];
      const current =
        row.payment && typeof row.payment === 'object' ? row.payment : {};
      const payStatus = String(current.status ?? '').toLowerCase();
      const bookingStatus = String(row.status ?? '').toLowerCase();
      if (payStatus === 'refunded' && bookingStatus === 'refunded') {
        return { skipped: true as const, row, kind: 'full' as const };
      }

      // Partial refund: persist amount progress only; keep seats/gear.
      if (!fullyRefunded) {
        const amounts = buildRefundPaymentAmounts({
          current,
          chargeAmount: amount,
          amountRefunded,
          fullyRefunded: false,
        });
        const nextPayment: Record<string, unknown> = {
          ...current,
          amountRefunded: amounts.amountRefunded,
          refundAmount: amounts.refundAmount,
          partiallyRefundedAt: new Date().toISOString(),
        };
        if (amounts.chargeAmount !== undefined) {
          nextPayment.chargeAmount = amounts.chargeAmount;
        }
        if (opts?.refundId) {
          nextPayment.lastPartialRefundId = opts.refundId;
        }
        await manager.query(
          `
          UPDATE bookings
          SET payment = $2::jsonb, updated_at = NOW()
          WHERE id = $1
            AND COALESCE(LOWER(payment->>'status'), '') <> 'refunded'
            AND LOWER(COALESCE(status, '')) <> 'refunded'
          `,
          [row.id, JSON.stringify(nextPayment)],
        );
        return { skipped: false as const, row, kind: 'partial' as const };
      }

      const amounts = buildRefundPaymentAmounts({
        current,
        chargeAmount: amount,
        amountRefunded,
        fullyRefunded: true,
      });
      const nextPayment: Record<string, unknown> = {
        ...current,
        status: 'refunded',
        refundedAt: new Date().toISOString(),
      };
      if (opts?.refundId) {
        nextPayment.refundId = opts.refundId;
      }
      if (amounts.chargeAmount !== undefined) {
        nextPayment.chargeAmount = amounts.chargeAmount;
      }
      if (amounts.refundAmount !== undefined) {
        nextPayment.amountRefunded = amounts.amountRefunded;
        nextPayment.refundAmount = amounts.refundAmount;
      }

      // Flip refunded first (status guard); only then release. Same TX — a
      // release failure still rolls back the refunded status. Avoids committing
      // freed seats when the guarded UPDATE matches nothing.
      const updated = await manager.query(
        `
        UPDATE bookings
        SET status = 'refunded', payment = $2::jsonb, updated_at = NOW()
        WHERE id = $1
          AND COALESCE(LOWER(payment->>'status'), '') <> 'refunded'
          AND LOWER(COALESCE(status, '')) <> 'refunded'
        RETURNING id
        `,
        [row.id, JSON.stringify(nextPayment)],
      );
      if (!updated.length) {
        return { skipped: true as const, row, kind: 'full' as const };
      }
      if (bookingStatus !== 'cancelled' && bookingStatus !== 'refunded') {
        await this.releaseTripSpotsForBooking(row, manager);
        await this.releaseGearItemsForBooking(String(row.id), manager);
      }
      return { skipped: false as const, row, kind: 'full' as const };
    });
    if (!applied) {
      return false;
    }
    if (applied.skipped) {
      return true;
    }
    const row = applied.row;
    if (applied.kind === 'partial') {
      this.logger.log(
        `Webhook partial refund: booking ${row.id} recorded for PI ${pi} (capacity kept)`,
      );
      return true;
    }
    this.logger.log(
      `Webhook refund: booking ${row.id} marked refunded for PI ${pi}`,
    );
    const refundUserId = String(row.user_id ?? '');
    await this.notifyBookingOwnerOfStatusChange(
      { id: String(row.id), userId: refundUserId, status: 'refunded' },
      'refunded',
    );
    await this.notifyCenterStaffOfBookingEvent(
      {
        id: String(row.id),
        diveCenterId: String(row.dive_center_id ?? ''),
        instructorId: row.instructor_id ? String(row.instructor_id) : null,
        excludeUserId: refundUserId,
      },
      {
        title: 'Booking refunded',
        body: 'A booking payment was refunded (Dashboard/API). Open the app to review.',
      },
      'new_booking',
    );
    return true;
  }

  /**
   * Stripe webhook: payment_intent.payment_failed → cancel unpaid card booking
   * and release any seats that were claimed (legacy path).
   */
  async markPaymentFailedByPaymentIntentId(
    paymentIntentId: string,
  ): Promise<boolean> {
    const pi = paymentIntentId?.trim();
    if (!pi || !pi.startsWith('pi_') || pi.includes('_secret_')) {
      return false;
    }
    const applied = await this.dataSource.transaction(async (manager) => {
      const rows = await manager.query(
        `
        SELECT id, user_id, dive_center_id, instructor_id, service_id,
               participants, participants_count, payment, status
        FROM bookings
        WHERE payment->>'transactionId' = $1
        LIMIT 1
        FOR UPDATE
        `,
        [pi],
      );
      if (!rows.length) {
        return null;
      }
      const row = rows[0];
      const current =
        row.payment && typeof row.payment === 'object' ? row.payment : {};
      const payStatus = String(current.status ?? '').toLowerCase();
      const bookingStatus = String(row.status ?? '').toLowerCase();
      // Do not unwind a settled charge from a failure event.
      if (payStatus === 'paid' || payStatus === 'refunded') {
        return { skipped: true as const, row };
      }
      if (bookingStatus === 'cancelled' || bookingStatus === 'refunded') {
        return { skipped: true as const, row };
      }

      const nextPayment = {
        ...current,
        status: 'failed',
        failedAt: new Date().toISOString(),
      };
      // Cancel first (paid-guard); only then release. A release-then-missed
      // UPDATE used to commit freed seats while the booking stayed live.
      const updated = await manager.query(
        `
        UPDATE bookings
        SET status = 'cancelled', payment = $2::jsonb, updated_at = NOW()
        WHERE id = $1
          AND COALESCE(LOWER(payment->>'status'), '') NOT IN ('paid', 'refunded')
          AND LOWER(COALESCE(status, '')) NOT IN ('cancelled', 'refunded')
        RETURNING id
        `,
        [row.id, JSON.stringify(nextPayment)],
      );
      if (!updated.length) {
        return { skipped: true as const, row };
      }
      await this.releaseTripSpotsForBooking(row, manager);
      await this.releaseGearItemsForBooking(String(row.id), manager);
      return { skipped: false as const, row };
    });
    if (!applied) {
      return false;
    }
    if (applied.skipped) {
      return true;
    }
    const row = applied.row;
    this.logger.log(
      `Webhook payment_failed/canceled: booking ${row.id} cancelled for PI ${pi}`,
    );
    const failedUserId = String(row.user_id ?? '');
    await this.notifyBookingOwnerOfStatusChange(
      { id: String(row.id), userId: failedUserId, status: 'cancelled' },
      'cancelled',
    );
    await this.notifyCenterStaffOfBookingEvent(
      {
        id: String(row.id),
        diveCenterId: String(row.dive_center_id ?? ''),
        instructorId: row.instructor_id ? String(row.instructor_id) : null,
        excludeUserId: failedUserId,
      },
      {
        title: 'Booking payment failed',
        body: 'A card payment failed and the booking was cancelled. Open the app to review.',
      },
      'new_booking',
    );
    return true;
  }

  /**
   * Stripe webhook: charge.dispute.created → escalate payment for ops review.
   */
  async markDisputedByPaymentIntentId(
    paymentIntentId: string,
    opts?: { disputeId?: string | null },
  ): Promise<boolean> {
    const pi = paymentIntentId?.trim();
    if (!pi || !pi.startsWith('pi_') || pi.includes('_secret_')) {
      return false;
    }
    const rows = await this.dataSource.query(
      `
      SELECT id, payment, status
      FROM bookings
      WHERE payment->>'transactionId' = $1
      LIMIT 1
      `,
      [pi],
    );
    if (!rows.length) {
      return false;
    }
    const row = rows[0];
    const current =
      row.payment && typeof row.payment === 'object' ? row.payment : {};
    const payStatus = String(current.status ?? '').toLowerCase();
    if (payStatus === 'needs_review') {
      // Older escalates may have left booking.status confirmed — freeze seats.
      await this.dataSource.query(
        `
        UPDATE bookings
        SET status = 'needs_review', updated_at = NOW()
        WHERE id = $1
          AND LOWER(COALESCE(status, '')) NOT IN (
            'cancelled', 'refunded', 'needs_review'
          )
        `,
        [row.id],
      );
      return true;
    }
    const reason = opts?.disputeId
      ? `Stripe dispute ${opts.disputeId}`
      : 'Stripe charge.dispute.created';
    await this.flagPaymentNeedsReview(
      row.id,
      {
        ...current,
        disputeId: opts?.disputeId ?? null,
        disputedAt: new Date().toISOString(),
      },
      reason,
    );
    return true;
  }

  /**
   * Permanent amount/metadata (or similar) verification failure: refund/cancel the
   * PI when safe, release seats/gear, and mark the booking settled. Disputes use
   * {@link flagPaymentNeedsReview} instead (do not auto-refund while disputed).
   */
  private async autoRefundPermanentPaymentMismatch(
    bookingId: string,
    payment: Record<string, unknown>,
    reason: string,
  ): Promise<void> {
    const note = `[payment-auto-refund] ${reason}`.slice(0, 500);
    // Force mustSettle: callers often pass pending payment while the PI already
    // succeeded. Escalate+ACK on settle fail stopped Stripe retries with live capture.
    let settled: Record<string, unknown>;
    try {
      settled = await this.settleStripeOnCancelOrRefund({
        ...payment,
        status: 'paid',
        needsReviewReason: reason.slice(0, 500),
        autoRefundAttemptedAt: new Date().toISOString(),
      });
    } catch (err: unknown) {
      this.logger.error(
        `auto-refund settle failed booking=${bookingId}: ${
          err instanceof Error ? err.message : String(err)
        }`,
      );
      if (err instanceof ServiceUnavailableException) {
        throw err;
      }
      throw new ServiceUnavailableException(
        `Could not auto-refund PaymentIntent for booking ${bookingId}; retry later`,
      );
    }
    const settledStatus = String(settled.status ?? '').toLowerCase();
    if (settledStatus !== 'refunded' && settledStatus !== 'cancelled') {
      this.logger.error(
        `auto-refund could not settle PI for booking=${bookingId} (status=${settledStatus})`,
      );
      throw new ServiceUnavailableException(
        `Could not auto-refund PaymentIntent for booking ${bookingId}; retry later`,
      );
    }
    const nextStatus: BookingStatus =
      settledStatus === 'refunded' ? 'refunded' : 'cancelled';
    const nextPayment = {
      ...settled,
      status: settledStatus,
      autoRefundedAt: new Date().toISOString(),
      needsReviewReason: reason.slice(0, 500),
    };
    const updated = await this.dataSource.transaction(async (manager) => {
      const locked = await manager.query(
        `
        SELECT id, user_id, dive_center_id, instructor_id, service_id,
               participants, participants_count, payment, status
        FROM bookings
        WHERE id = $1
        FOR UPDATE
        `,
        [bookingId],
      );
      if (!locked.length) {
        return null;
      }
      const row = locked[0];
      const payStatus = String(
        (row.payment && typeof row.payment === 'object'
          ? row.payment.status
          : '') ?? '',
      ).toLowerCase();
      const bookingStatus = String(row.status ?? '').toLowerCase();
      if (payStatus === 'refunded' || bookingStatus === 'refunded') {
        return { skipped: true as const, row };
      }
      // Booking already cancelled (soft-hold / race): still persist durable
      // payment settlement so refundId is not lost; do not revive status.
      // Allow overwriting needs_review — prior settle-fail escalate left that
      // status; excluding it stranded refunded Stripe money as forever-review.
      if (bookingStatus === 'cancelled') {
        const payOnly = await manager.query(
          `
          UPDATE bookings SET
            payment = $2::jsonb,
            notes = CASE
              WHEN notes IS NULL OR notes = '' THEN $3
              WHEN notes LIKE '%' || $3 || '%' THEN notes
              ELSE notes || E'\\n' || $3
            END,
            updated_at = NOW()
          WHERE id = $1
            AND COALESCE(LOWER(payment->>'status'), '') NOT IN (
              'paid', 'refunded'
            )
          RETURNING id, user_id, dive_center_id, instructor_id
          `,
          [bookingId, JSON.stringify(nextPayment), note],
        );
        if (!payOnly.length) {
          return { skipped: true as const, row };
        }
        return { skipped: false as const, row: payOnly[0] };
      }
      // Status/payment flip first; release only after the row actually moves
      // terminal — release-then-missed-UPDATE used to free seats while live.
      const result = await manager.query(
        `
        UPDATE bookings SET
          status = $2,
          payment = $3::jsonb,
          notes = CASE
            WHEN notes IS NULL OR notes = '' THEN $4
            WHEN notes LIKE '%' || $4 || '%' THEN notes
            ELSE notes || E'\\n' || $4
          END,
          updated_at = NOW()
        WHERE id = $1
          AND COALESCE(LOWER(payment->>'status'), '') NOT IN ('refunded')
          AND LOWER(COALESCE(status, '')) NOT IN ('cancelled', 'refunded')
        RETURNING id, user_id, dive_center_id, instructor_id
        `,
        [bookingId, nextStatus, JSON.stringify(nextPayment), note],
      );
      if (!result.length) {
        return { skipped: true as const, row };
      }
      await this.releaseTripSpotsForBooking(row, manager);
      await this.releaseGearItemsForBooking(String(row.id), manager);
      return { skipped: false as const, row: result[0] };
    });
    this.logger.error(
      `PAYMENT AUTO-REFUND booking=${bookingId}: ${reason}`,
    );
    if (!updated || updated.skipped) {
      return;
    }
    const row = updated.row;
    const userId = String(row.user_id ?? '');
    await this.notifyBookingOwnerOfStatusChange(
      { id: String(row.id), userId, status: nextStatus },
      nextStatus,
    );
    await this.notifyCenterStaffOfBookingEvent(
      {
        id: String(row.id),
        diveCenterId: String(row.dive_center_id ?? ''),
        instructorId: row.instructor_id ? String(row.instructor_id) : null,
        excludeUserId: userId,
      },
      {
        title: 'Booking payment auto-refunded',
        body: 'A mismatched card payment was automatically refunded. Open the app for details.',
      },
      'payment_review',
    );
  }

  /**
   * Persist Stripe settle payload after soft-hold / cancel races.
   * Allows overwriting local `cancelled`/`pending` payment status (soft-hold TTL)
   * with durable `refunded`/`cancelled` + refundId. Never overwrites paid /
   * refunded / needs_review. Returns false when 0 rows updated and current
   * payment is not already terminal-settled.
   */
  private async persistPaymentSettlementAllowingCancelled(
    bookingId: string,
    settled: Record<string, unknown>,
  ): Promise<boolean> {
    // Allow needs_review → refunded/cancelled so settle retries can persist
    // after a prior escalate left review status while Stripe was later refunded.
    const updated = await this.dataSource.query(
      `
      UPDATE bookings
      SET payment = $2::jsonb, updated_at = NOW()
      WHERE id = $1
        AND COALESCE(LOWER(payment->>'status'), '') NOT IN (
          'paid', 'refunded'
        )
      RETURNING id
      `,
      [bookingId, JSON.stringify(settled)],
    );
    if (updated.length) {
      return true;
    }
    const rows = await this.dataSource.query(
      `SELECT payment FROM bookings WHERE id = $1 LIMIT 1`,
      [bookingId],
    );
    if (!rows.length) {
      return false;
    }
    const st = String(
      (rows[0].payment && typeof rows[0].payment === 'object'
        ? rows[0].payment.status
        : '') ?? '',
    ).toLowerCase();
    // Concurrent writer already persisted a terminal settlement — treat as OK.
    return st === 'refunded' || st === 'needs_review';
  }

  /**
   * Ops-only escalate (e.g. Stripe dispute): payment.status=needs_review and
   * booking.status=needs_review (unless already cancelled/refunded).
   * Does NOT refund or release seats/gear — capacity stays occupied
   * (`status NOT IN ('cancelled','refunded')`) so the slot is not treated as free
   * while chargeback ops run. Notifies diver + center (idempotent escalate).
   */
  private async flagPaymentNeedsReview(
    bookingId: string,
    payment: Record<string, unknown>,
    reason: string,
  ): Promise<void> {
    const note = `[payment-needs-review] ${reason}`;
    const nextPayment = {
      ...payment,
      status: 'needs_review',
      needsReviewAt: new Date().toISOString(),
      needsReviewReason: reason.slice(0, 500),
    };
    const updated = await this.dataSource.query(
      `
      UPDATE bookings SET
        payment = $2::jsonb,
        status = CASE
          WHEN LOWER(COALESCE(status, '')) IN ('cancelled', 'refunded')
            THEN status
          ELSE 'needs_review'
        END,
        notes = CASE
          WHEN notes IS NULL OR notes = '' THEN $3
          WHEN notes LIKE '%' || $3 || '%' THEN notes
          ELSE notes || E'\\n' || $3
        END,
        updated_at = NOW()
      WHERE id = $1
        AND LOWER(COALESCE(payment->>'status', '')) IS DISTINCT FROM 'needs_review'
      RETURNING id, user_id, dive_center_id, instructor_id
      `,
      [bookingId, JSON.stringify(nextPayment), note],
    );
    this.logger.error(
      `PAYMENT NEEDS REVIEW booking=${bookingId}: ${reason}`,
    );
    if (!updated.length) {
      // Already escalated — keep prior notes/payment; avoid duplicate alerts.
      return;
    }
    const row = updated[0];
    const userId = String(row.user_id ?? '');
    await this.notifyBookingOwnerPaymentNeedsReview(
      { id: String(row.id), userId },
      reason,
    );
    const isDispute = /dispute/i.test(reason);
    await this.notifyCenterStaffOfBookingEvent(
      {
        id: String(row.id),
        diveCenterId: String(row.dive_center_id ?? ''),
        instructorId: row.instructor_id ? String(row.instructor_id) : null,
        excludeUserId: userId,
      },
      isDispute
        ? {
            title: 'Booking payment disputed',
            body: 'A Stripe dispute was opened on a booking payment. Open the app for ops review.',
          }
        : {
            title: 'Booking payment needs review',
            body: 'A booking payment was flagged for review. Open the app for details.',
          },
      'payment_review',
    );
  }

  async markCompletedByInstructor(
    bookingId: string,
    actorId: string,
    actorRole: string | undefined,
    opts?: {
      finalPriceAmount?: number;
      finalPriceCurrency?: string;
      manualVerificationNote?: string;
    },
  ): Promise<any> {
    const bookingForAuth = await this.getBookingRowOrThrow(bookingId);
    await this.assertCanAccessAsInstructor(
      bookingForAuth,
      actorId,
      actorRole,
    );

    const shouldApplyManualPrice =
      opts?.finalPriceAmount !== undefined &&
      Number.isFinite(opts.finalPriceAmount);
    // Price override is a financial write — same gate as admin status PATCH.
    if (shouldApplyManualPrice) {
      await this.assertCanSettleBookingFinancials(
        bookingForAuth,
        actorId,
        actorRole,
      );
    }

    return this.dataSource.transaction(async (manager) => {
      const locked = await manager.query(
        `SELECT * FROM bookings WHERE id = $1 FOR UPDATE`,
        [bookingId],
      );
      if (!locked.length) {
        throw new NotFoundException('Booking not found');
      }
      const booking = locked[0];
      const expectedStatus = String(booking.status ?? '');

      // Instructor trip holds (null dive_center_id) stay pending until complete —
      // there is no center-owner confirm step for those rows.
      const isInstructorTripHold =
        !String(booking.dive_center_id ?? '').trim() &&
        String(booking.instructor_id ?? '').trim() === actorId;
      const completable = isInstructorTripHold
        ? ['pending', 'confirmed', 'quoted']
        : ['confirmed', 'quoted'];
      if (!completable.includes(expectedStatus)) {
        throw new BadRequestException(
          `Cannot complete booking from status "${expectedStatus}"`,
        );
      }

      const currentPayment =
        booking.payment && typeof booking.payment === 'object'
          ? { ...(booking.payment as Record<string, unknown>) }
          : {};
      // Same guard as admin status PATCH — no completing unpaid card bookings.
      this.assertCardBookingPaidIfRequired(currentPayment, 'completed');
      // Same on-site live-catalog honesty as updateBookingStatus — optional
      // finalPriceAmount / manualVerificationNote for underquoted holds.
      await this.assertOnSiteConfirmPaymentHonest(booking, currentPayment, {
        finalPriceAmount: shouldApplyManualPrice
          ? Number(opts!.finalPriceAmount)
          : undefined,
        finalPriceCurrency: shouldApplyManualPrice
          ? opts?.finalPriceCurrency
          : undefined,
        manualVerificationNote: opts?.manualVerificationNote,
      });

      const nextPayment: Record<string, unknown> = shouldApplyManualPrice
        ? {
            ...currentPayment,
            amount: Number(opts!.finalPriceAmount),
            currency:
              opts?.finalPriceCurrency?.trim().toUpperCase() ||
              String(currentPayment.currency ?? 'USD'),
          }
        : { ...currentPayment };

      const manualLines: string[] = [];
      if (shouldApplyManualPrice) {
        manualLines.push(
          `manual_verified_price=${Number(opts!.finalPriceAmount).toFixed(2)} ${
            opts?.finalPriceCurrency?.trim().toUpperCase() ||
            String(currentPayment.currency ?? 'USD')
          }`,
        );
      }
      if (opts?.manualVerificationNote?.trim()) {
        manualLines.push(
          `manual_note=${opts.manualVerificationNote.trim()}`,
        );
      }
      const existingNotes = String(booking.notes ?? '').trim();
      const mergedNotes = manualLines.length
        ? [existingNotes, ...manualLines].filter(Boolean).join('\n')
        : existingNotes || null;

      const updated = await manager.query(
        `
        UPDATE bookings
        SET status = 'completed', payment = $3::jsonb, notes = $4, updated_at = NOW()
        WHERE id = $1 AND status = $2
        RETURNING *
        `,
        [
          bookingId,
          expectedStatus,
          JSON.stringify(nextPayment),
          mergedNotes,
        ],
      );
      if (!updated.length) {
        throw new ConflictException(
          'Booking status changed concurrently; refresh and retry',
        );
      }
      return { mapped: this.mapRow(updated[0]), row: updated[0] };
    }).then(async ({ mapped, row }) => {
      const [named] = await this.attachServiceNames([mapped]);
      const bookingOut = named ?? mapped;
      await this.notifyBookingOwnerOfStatusChange(bookingOut, 'completed');
      return this.redactBookingForNonOwnerActor(
        bookingOut,
        row,
        actorId,
        actorRole,
      );
    });
  }

  private async getBookingRowOrThrow(bookingId: string): Promise<any> {
    const rows = await this.dataSource.query(
      `SELECT * FROM bookings WHERE id = $1 LIMIT 1`,
      [bookingId],
    );
    if (!rows.length) {
      throw new NotFoundException('Booking not found');
    }
    return rows[0];
  }

  private async assertCanManageBooking(
    bookingRow: any,
    actorId: string,
    actorRole: string | undefined,
  ) {
    // Global admin status/refunds require MANAGE_BILLING (not SUPPORT/MODERATOR).
    if (isAdminRole(actorRole)) {
      const perms = ROLE_PERMISSIONS[actorRole] ?? [];
      if (!perms.includes(Permission.MANAGE_BILLING)) {
        throw new ForbiddenException(
          'MANAGE_BILLING permission required to manage bookings',
        );
      }
      return;
    }
    // Instructor-organized trip holds (nullable dive_center_id).
    const centerId = String(bookingRow.dive_center_id ?? '').trim();
    if (
      !centerId &&
      String(bookingRow.instructor_id ?? '').trim() === actorId
    ) {
      return;
    }
    const allowedCenters = await this.resolveAllowedDiveCenters(
      actorId,
      actorRole,
    );
    if (!centerId || !allowedCenters.includes(centerId)) {
      throw new ForbiddenException('You cannot manage this booking');
    }
  }

  /** Cancel/refund/price overrides: owner or billing admin — not peer instructors. */
  private async assertCanSettleBookingFinancials(
    bookingRow: any,
    actorId: string,
    actorRole: string | undefined,
  ): Promise<void> {
    if (isAdminRole(actorRole)) {
      const perms = ROLE_PERMISSIONS[actorRole] ?? [];
      if (!perms.includes(Permission.MANAGE_BILLING)) {
        throw new ForbiddenException(
          'MANAGE_BILLING permission required for cancel/refund/price changes',
        );
      }
      return;
    }
    // Instructor trip hold organizer may cancel/refund their own null-center booking.
    const centerId = String(bookingRow.dive_center_id ?? '').trim();
    if (
      !centerId &&
      String(bookingRow.instructor_id ?? '').trim() === actorId
    ) {
      return;
    }
    if (!centerId) {
      throw new ForbiddenException(
        'Only the dive center owner can cancel, refund, or set booking price',
      );
    }
    const rows = await this.dataSource.query(
      `SELECT owner_id FROM dive_centers WHERE id = $1::uuid AND deleted_at IS NULL LIMIT 1`,
      [centerId],
    );
    if (rows.length && String(rows[0].owner_id ?? '') === actorId) {
      return;
    }
    throw new ForbiddenException(
      'Only the dive center owner can cancel, refund, or set booking price',
    );
  }

  private async assertCanAccessAsInstructor(
    bookingRow: any,
    actorId: string,
    actorRole: string | undefined,
  ) {
    // Center owner (or billing admin) may complete any booking at the center.
    // Peer instructors on the roster must not complete others' bookings.
    if (isAdminRole(actorRole)) {
      const perms = ROLE_PERMISSIONS[actorRole] ?? [];
      if (perms.includes(Permission.MANAGE_BILLING)) {
        return;
      }
    }
    const centerId = String(bookingRow.dive_center_id ?? '').trim();
    // Instructor-organized trip holds (nullable dive_center_id): assigned
    // instructor is the organizer — no center roster to check.
    if (!centerId) {
      if (String(bookingRow.instructor_id ?? '').trim() === actorId) {
        return;
      }
      throw new ForbiddenException('You cannot update this booking');
    }
    const rows = await this.dataSource.query(
      `SELECT owner_id, instructor_ids FROM dive_centers WHERE id = $1::uuid AND deleted_at IS NULL LIMIT 1`,
      [centerId],
    );
    if (!rows.length) {
      throw new ForbiddenException('You cannot update this booking');
    }
    const ownerId = String(rows[0].owner_id ?? '');
    if (ownerId === actorId) {
      return;
    }
    // Assigned instructor may complete — but only if they are still on the
    // center roster (client-chosen instructorId must not grant complete to
    // arbitrary users off-roster).
    if (String(bookingRow.instructor_id ?? '') === actorId) {
      const roster = new Set(
        (rows[0].instructor_ids ?? []).map((x: string) => String(x)),
      );
      if (roster.has(actorId) || ownerId === actorId) {
        return;
      }
      throw new ForbiddenException(
        'Assigned instructor is not on this dive center roster',
      );
    }
    throw new ForbiddenException('You cannot update this booking');
  }

  /**
   * Client-supplied instructorId must be the center owner or on instructor_ids.
   * Prevents planting an off-roster UUID that could later complete the booking.
   */
  private async assertInstructorBelongsToCenter(
    diveCenterId: string | null | undefined,
    instructorId: string | null | undefined,
  ): Promise<void> {
    const uid = String(instructorId ?? '').trim();
    if (!uid) return;
    const centerId = String(diveCenterId ?? '').trim();
    // Trip holds without a center: instructorId is the trip organizer, not roster-bound.
    if (!centerId) return;
    const rows = await this.dataSource.query(
      `SELECT owner_id, instructor_ids FROM dive_centers WHERE id = $1::uuid AND deleted_at IS NULL LIMIT 1`,
      [centerId],
    );
    if (!rows.length) {
      throw new BadRequestException('Dive center not found');
    }
    const ownerId = String(rows[0].owner_id ?? '');
    const roster = new Set(
      (rows[0].instructor_ids ?? []).map((x: string) => String(x)),
    );
    if (ownerId === uid || roster.has(uid)) {
      return;
    }
    throw new BadRequestException(
      'instructorId is not listed for this dive center',
    );
  }

  private assertTransitionAllowed(
    currentStatus: BookingStatus,
    nextStatus: BookingStatus,
  ) {
    const transitions: Record<BookingStatus, BookingStatus[]> = {
      pending: ['pending', 'quoted', 'confirmed', 'cancelled'],
      quoted: ['quoted', 'confirmed', 'cancelled'],
      confirmed: ['confirmed', 'completed', 'cancelled', 'refunded'],
      completed: ['completed', 'refunded'],
      cancelled: ['cancelled'],
      refunded: ['refunded'],
      // Dispute / payment freeze — ops settle only; seats stay held until then.
      needs_review: ['needs_review', 'cancelled', 'refunded'],
    };
    const allowed = transitions[currentStatus] ?? [];
    if (!allowed.includes(nextStatus)) {
      throw new BadRequestException(
        `Cannot transition booking status from "${currentStatus}" to "${nextStatus}"`,
      );
    }
  }

  private async resolveAllowedDiveCenters(
    userId: string,
    role?: string,
  ): Promise<string[]> {
    if (isAdminRole(role)) {
      return [];
    }

    const byOwner = await this.dataSource.query(
      `SELECT id FROM dive_centers WHERE owner_id = $1 AND deleted_at IS NULL`,
      [userId],
    );
    const byInstructor = await this.dataSource.query(
      `SELECT id FROM dive_centers WHERE deleted_at IS NULL AND $1 = ANY(instructor_ids)`,
      [userId],
    );

    // Catalog email equality is not ownership (profile email is user-controlled).
    return [
      ...new Set<string>([
        ...byOwner.map((r: any) => String(r.id)),
        ...byInstructor.map((r: any) => String(r.id)),
      ]),
    ];
  }

  private assertCardBookingPaidIfRequired(
    payment: Record<string, unknown>,
    nextStatus: BookingStatus,
  ) {
    const method = String(payment.method ?? '').toLowerCase();
    const cardMethods = new Set(['online', 'apple_pay', 'google_pay']);
    if (!cardMethods.has(method)) return;
    const payStatus = String(payment.status ?? '').toLowerCase();
    if (payStatus === 'paid') return;
    throw new BadRequestException(
      `Card booking cannot be ${nextStatus} until Stripe payment succeeds (payment.status=paid)`,
    );
  }

  /**
   * On-site confirm/complete honesty: re-quote live catalog/trip (+ gear) and
   * compare to the effective amount. Exact match is fine. Divergences require
   * an explicit `finalPriceAmount` (manual_verified_price) — a note alone is
   * not enough (that let peer instructors lock underquotes without settling).
   * A manual price below the live quote always requires a note.
   * On-request / unpriced catalog skips the assert (nothing to re-quote).
   */
  private async assertOnSiteConfirmPaymentHonest(
    booking: any,
    payment: Record<string, unknown>,
    opts?: {
      finalPriceAmount?: number;
      finalPriceCurrency?: string;
      manualVerificationNote?: string;
    },
  ): Promise<void> {
    const method = String(payment.method ?? 'on_site').toLowerCase();
    const onSite =
      method === 'on_site' || method === 'onsite' || method === 'cash';
    if (!onSite) return;

    const live = await this.quoteLiveCatalogForBookingRow(booking);
    if (!live || !(live.amount > 0)) return;

    const hasManualPrice =
      opts?.finalPriceAmount !== undefined &&
      Number.isFinite(opts.finalPriceAmount);
    const hasNote = Boolean(opts?.manualVerificationNote?.trim());
    const effectiveAmount = hasManualPrice
      ? Number(opts!.finalPriceAmount)
      : Number(payment.amount);
    const effectiveCurrency = String(
      (hasManualPrice && opts?.finalPriceCurrency?.trim()
        ? opts.finalPriceCurrency
        : payment.currency) ?? 'USD',
    )
      .trim()
      .toUpperCase();

    const verdict = evaluateOnSiteConfirmHonesty({
      liveAmount: live.amount,
      liveCurrency: live.currency,
      effectiveAmount,
      effectiveCurrency,
      hasManualPrice,
      hasNote,
    });
    if (verdict.ok === false) {
      throw new BadRequestException(verdict.message);
    }
  }

  /**
   * Live catalog/trip (+ priced gear) quote for an existing booking row.
   * Returns null when the catalog is on-request / free-text / unpriced.
   */
  private async quoteLiveCatalogForBookingRow(
    booking: any,
  ): Promise<{ amount: number; currency: string } | null> {
    const serviceId = String(booking.service_id ?? '').trim();
    const tripMatch = serviceId.match(/^trip:([0-9a-f-]{36})$/i);
    const gearIds = this.extractGearItemIds(booking.gear_rental);
    const centerId = String(booking.dive_center_id ?? '').trim();
    const priceOptionId = this.extractPriceOptionIdFromBooking(booking);

    if (tripMatch) {
      const rows = await this.dataSource.query(
        `
        SELECT id, price_details, additional_expenses
        FROM trips WHERE id = $1
        LIMIT 1
        `,
        [tripMatch[1]],
      );
      if (!rows.length) {
        throw new NotFoundException('Trip not found for booking');
      }
      const row = rows[0];
      if (!tripRequiresPayment(row.price_details, row.additional_expenses)) {
        return null;
      }
      const divingFlags =
        deriveParticipantIsDiving(booking.participants) ??
        (() => {
          const n = resolveBookingGuests({
            participantsCount: booking.participants_count,
            participants: booking.participants,
          });
          return Array.from({ length: Math.max(1, n) }, () => true);
        })();
      const quoted = quoteTripBookingTotal(
        row.price_details,
        row.additional_expenses,
        divingFlags,
        priceOptionId,
      );
      if (!(quoted.amount > 0)) return null;
      let amount = quoted.amount;
      let currency = quoted.currency;
      if (centerId && gearIds.length) {
        const gear = await sumPricedGearCatalogTotal(
          this.dataSource,
          centerId,
          gearIds,
        );
        amount += gear.amount;
        if (gear.currency) currency = gear.currency;
      }
      return amount > 0 ? { amount, currency } : null;
    }

    if (!centerId) return null;

    const sid = serviceId;
    const placeholder =
      !sid ||
      sid === 'open_water_request' ||
      sid === 'pool_session_request' ||
      !BookingsService.GEAR_ITEM_UUID.test(sid);

    if (placeholder) {
      if (!gearIds.length) return null;
      const gear = await sumPricedGearCatalogTotal(
        this.dataSource,
        centerId,
        gearIds,
      );
      return gear.amount > 0
        ? { amount: gear.amount, currency: gear.currency || 'USD' }
        : null;
    }

    const participantsCount = resolveBookingGuests({
      participantsCount: booking.participants_count,
      participants: booking.participants,
    });
    const days = bookingDaySpan(
      booking.date,
      booking.date_end ?? booking.date,
    );
    const needsEquipment =
      deriveNeedsEquipmentRental({
        equipmentRental:
          booking.equipment_rental &&
          typeof booking.equipment_rental === 'object'
            ? booking.equipment_rental
            : null,
        gearRental: booking.gear_rental,
        gearItemIds: gearIds,
        notes: booking.notes,
      }) === true;
    const needsPrivate =
      deriveNeedsPrivateInstructor({
        instructorPreferences:
          booking.instructor_preferences &&
          typeof booking.instructor_preferences === 'object'
            ? booking.instructor_preferences
            : null,
        notes: booking.notes,
      }) === true;

    const courseRows = await this.dataSource.query(
      `SELECT id FROM courses WHERE id = $1::uuid LIMIT 1`,
      [sid],
    );
    const input = {
      userId: String(booking.user_id ?? ''),
      diveCenterId: centerId,
      ...(courseRows.length ? { courseId: sid } : { serviceId: sid }),
      participantsCount,
      days,
      bookingDate: booking.date ? String(booking.date) : undefined,
      bookingDateEnd: booking.date_end
        ? String(booking.date_end)
        : undefined,
      needsEquipmentRental: needsEquipment ? true : undefined,
      needsPrivateInstructor: needsPrivate ? true : undefined,
      gearItemIds: gearIds.length ? gearIds : undefined,
    };

    try {
      const resolved = await resolvePaymentIntentPrice(this.dataSource, input);
      return { amount: resolved.amount, currency: resolved.currency };
    } catch (err: unknown) {
      // Soft rental-request / unpriced selected gear: still re-quote service so
      // confirm honesty has a live floor (do not return null → skip assert).
      if (this.isRentalSkuCardRefusalError(err)) {
        try {
          const serviceOnly = await resolvePaymentIntentPrice(this.dataSource, {
            ...input,
            needsEquipmentRental: undefined,
            gearItemIds: undefined,
          });
          if (gearIds.length) {
            const gear = await sumPricedGearCatalogTotal(
              this.dataSource,
              centerId,
              gearIds,
            );
            if (gear.amount > 0) {
              return {
                amount: serviceOnly.amount + gear.amount,
                currency: serviceOnly.currency,
              };
            }
          }
          return {
            amount: serviceOnly.amount,
            currency: serviceOnly.currency,
          };
        } catch (inner: unknown) {
          if (!this.isOnSiteCatalogOptionalError(inner)) throw inner;
          // Service itself on-request — fall through to gear-only / null.
        }
      }
      if (
        this.isOnSiteCatalogOptionalError(err) ||
        this.isRentalSkuCardRefusalError(err)
      ) {
        if (!gearIds.length) return null;
        const gear = await sumPricedGearCatalogTotal(
          this.dataSource,
          centerId,
          gearIds,
        );
        return gear.amount > 0
          ? { amount: gear.amount, currency: gear.currency || 'USD' }
          : null;
      }
      throw err;
    }
  }

  private extractPriceOptionIdFromBooking(booking: any): string | undefined {
    const noteMatch = String(booking.notes ?? '').match(
      /(?:^|\n)price_option_id=([^\s\n]+)/,
    );
    if (noteMatch?.[1]) {
      const fromNote = String(noteMatch[1]).trim();
      if (fromNote) return fromNote;
    }
    const parts = Array.isArray(booking.participants)
      ? booking.participants
      : [];
    for (const p of parts) {
      if (!p || typeof p !== 'object') continue;
      const raw =
        (p as Record<string, unknown>).priceOptionId ??
        (p as Record<string, unknown>).price_option_id;
      const id = String(raw ?? '').trim();
      if (id) return id;
    }
    return undefined;
  }

  /**
   * Refund a succeeded PaymentIntent, or cancel an uncaptured one.
   * No-op when there is no pi_… transactionId.
   * Refuses to cancel/refund a paid card booking when Stripe is unset (would
   * silently leave money captured while the booking shows cancelled/refunded).
   */
  private async settleStripeOnCancelOrRefund(
    payment: Record<string, unknown>,
  ): Promise<Record<string, unknown>> {
    const tx = String(payment.transactionId ?? '').trim();
    if (!tx.startsWith('pi_') || tx.includes('_secret_')) {
      return payment;
    }
    const payStatus = String(payment.status ?? '').toLowerCase();
    if (payStatus === 'refunded') {
      return payment;
    }
    // needs_review may still hold a captured charge — treat like paid for settle.
    const mustSettle =
      payStatus === 'paid' || payStatus === 'needs_review';
    const stripe = this.bookingsStripe.getStripe();
    if (!stripe) {
      if (mustSettle) {
        // Ops/config gap — 503 so Stripe webhooks retry (400 would stop delivery
        // while capture stays live).
        throw new ServiceUnavailableException(
          'Cannot cancel/refund a captured card booking: Stripe is not configured',
        );
      }
      // Unpaid / pending PI: allow local/dev status transitions without Stripe.
      return payment;
    }
    try {
      const intent = await stripe.paymentIntents.retrieve(tx);
      if (intent.status === 'succeeded') {
        // Match markPaid: amount_received can be 0 briefly; fall back to amount.
        const settleAmount =
          intent.amount_received > 0 ? intent.amount_received : intent.amount;
        if (settleAmount > 0) {
          try {
            const refund = await stripe.refunds.create({ payment_intent: tx });
            return {
              ...payment,
              status: 'refunded',
              refundId: refund.id,
              refundedAt: new Date().toISOString(),
            };
          } catch (refundErr: unknown) {
            // Dashboard may have already refunded — treat as settled.
            const code =
              refundErr &&
              typeof refundErr === 'object' &&
              'code' in refundErr
                ? String((refundErr as { code?: string }).code ?? '')
                : '';
            const msg =
              refundErr instanceof Error
                ? refundErr.message
                : String(refundErr);
            if (
              code === 'charge_already_refunded' ||
              /already been refunded|already refunded/i.test(msg)
            ) {
              return {
                ...payment,
                status: 'refunded',
                refundedAt: new Date().toISOString(),
              };
            }
            throw refundErr;
          }
        }
      } else if (
        intent.status === 'requires_payment_method' ||
        intent.status === 'requires_confirmation' ||
        intent.status === 'requires_action' ||
        intent.status === 'requires_capture' ||
        intent.status === 'processing'
      ) {
        await stripe.paymentIntents.cancel(tx);
        return {
          ...payment,
          status: 'cancelled',
          cancelledAt: new Date().toISOString(),
        };
      } else if (intent.status === 'canceled') {
        return {
          ...payment,
          status: mustSettle ? 'refunded' : 'cancelled',
        };
      }
    } catch (err) {
      if (
        err instanceof ServiceUnavailableException ||
        err instanceof BadRequestException
      ) {
        throw err;
      }
      const message =
        err instanceof Error ? err.message : 'Stripe refund/cancel failed';
      // Transient Stripe/network failures must be 503 (webhook retry), not 400.
      throw new ServiceUnavailableException(
        `Could not settle Stripe payment for this booking: ${message}`,
      );
    }
    // Captured card bookings must not flip while money is still held.
    if (mustSettle) {
      throw new ServiceUnavailableException(
        `Could not settle Stripe payment for this booking (PaymentIntent ${tx} not refundable/cancellable)`,
      );
    }
    return payment;
  }

  /**
   * Clients must not mark bookings as paid. Card capture is webhook/admin-only.
   * For card methods, amount/currency come from the Stripe PaymentIntent (server PI),
   * never from the client body. PI metadata must match this booking context.
   */
  private async sanitizeClientPayment(
    payment: CreateBookingDto['payment'] | undefined,
    ctx: BookingPaymentAttachContext,
  ) {
    const p = payment ?? ({} as NonNullable<CreateBookingDto['payment']>);
    const method = String(p.method ?? 'on_site');
    let amount = Number(p.amount);
    let currency = String(p.currency ?? 'USD').slice(0, 8);
    let transactionId =
      typeof p.transactionId === 'string' ? p.transactionId.trim() : null;
    // Stripe client secrets look like "pi_…_secret_…" — never persist as paid proof.
    if (transactionId && transactionId.includes('_secret_')) {
      transactionId = null;
    }

    const cardMethods = new Set(['online', 'apple_pay', 'google_pay']);
    if (cardMethods.has(method)) {
      if (
        !transactionId ||
        !transactionId.startsWith('pi_') ||
        transactionId.includes('_secret_')
      ) {
        throw new BadRequestException(
          'Card payment requires a Stripe PaymentIntent id (pi_…)',
        );
      }
      await this.assertPaymentIntentNotAlreadyAttached(transactionId);
      const verified = await this.bookingsStripe.assertPaymentIntentForBooking(
        transactionId,
        ctx,
      );
      amount = verified.amount;
      currency = verified.currency;
      // Client often creates the booking after PaymentSheet succeeds; do not
      // leave payment.pending (TTL soft-hold would cancel a captured charge).
      // Live catalog TOCTOU: markPaid early-returns when status is already paid,
      // so re-quote here before confirming the booking at the captured amount.
      if (String(verified.status).toLowerCase() === 'succeeded') {
        await this.assertLiveCatalogOrRefundSucceededPi(
          transactionId,
          verified.metadata,
          verified.amountCents,
          currency,
          {
            method,
            amount,
            currency: currency || 'USD',
            status: 'paid',
            transactionId,
          },
        );
        return {
          method,
          amount: Number.isFinite(amount) ? Math.max(0, amount) : 0,
          currency: currency || 'USD',
          status: 'paid',
          transactionId,
          paidAt: new Date().toISOString(),
        };
      }
    }

    return {
      method,
      amount: Number.isFinite(amount) ? Math.max(0, amount) : 0,
      currency: currency || 'USD',
      status: 'pending',
      transactionId,
      paidAt: null,
    };
  }

  /**
   * On-site course/service soft-holds: when the catalog can quote a positive
   * price (incl. priced gear), require the same amount match as card PI create.
   * On-request / free-text services stay allowed; priced gear still has a floor.
   */
  private async assertOnSiteCatalogPaymentHonest(
    userId: string,
    diveCenterId: string | null,
    serviceId: string,
    participantsCount: number,
    dto: CreateBookingDto,
  ): Promise<void> {
    const method = String(dto.payment?.method ?? 'on_site').toLowerCase();
    const onSite =
      method === 'on_site' || method === 'onsite' || method === 'cash';
    if (!onSite) return;
    const centerId = String(diveCenterId ?? '').trim();
    if (!centerId) return;

    const sid = String(serviceId ?? '').trim();
    const gearItemIds = this.extractGearItemIds(dto.gearRental);
    const placeholder =
      !sid ||
      sid === 'open_water_request' ||
      sid === 'pool_session_request' ||
      !BookingsService.GEAR_ITEM_UUID.test(sid);

    if (placeholder) {
      await this.assertOnSiteGearAmountFloor(
        centerId,
        gearItemIds,
        dto.payment,
      );
      return;
    }

    const days = bookingDaySpan(dto.date, dto.dateEnd ?? dto.date);
    const needsEquipment =
      deriveNeedsEquipmentRental({
        equipmentRental:
          dto.equipmentRental && typeof dto.equipmentRental === 'object'
            ? (dto.equipmentRental as Record<string, unknown>)
            : null,
        gearRental: dto.gearRental,
        gearItemIds,
        notes: dto.notes,
      }) === true;
    const needsPrivate =
      deriveNeedsPrivateInstructor({
        instructorPreferences:
          dto.instructorPreferences &&
          typeof dto.instructorPreferences === 'object'
            ? (dto.instructorPreferences as Record<string, unknown>)
            : null,
        notes: dto.notes,
      }) === true;

    const courseRows = await this.dataSource.query(
      `SELECT id FROM courses WHERE id = $1::uuid LIMIT 1`,
      [sid],
    );
    const input = {
      userId,
      diveCenterId: centerId,
      clientAmount: Number(dto.payment?.amount),
      ...(courseRows.length ? { courseId: sid } : { serviceId: sid }),
      participantsCount,
      days,
      bookingDate: dto.date,
      bookingDateEnd: dto.dateEnd,
      needsEquipmentRental: needsEquipment ? true : undefined,
      needsPrivateInstructor: needsPrivate ? true : undefined,
      gearItemIds: gearItemIds.length ? gearItemIds : undefined,
    };

    try {
      await resolvePaymentIntentPrice(this.dataSource, input);
    } catch (err: unknown) {
      // Soft rental-request / unpriced selected gear must still match
      // service + priced-gear total — never skip honesty via "use pay on site".
      if (this.isRentalSkuCardRefusalError(err)) {
        try {
          const serviceOnly = await resolvePaymentIntentPrice(this.dataSource, {
            ...input,
            clientAmount: undefined,
            needsEquipmentRental: undefined,
            gearItemIds: undefined,
          });
          const gear = gearItemIds.length
            ? await sumPricedGearCatalogTotal(
                this.dataSource,
                centerId,
                gearItemIds,
              )
            : { amount: 0, currency: null as string | null };
          const expected = serviceOnly.amount + (gear.amount > 0 ? gear.amount : 0);
          const client = Number(dto.payment?.amount);
          if (
            !Number.isFinite(client) ||
            Math.round(client * 100) !== Math.round(expected * 100)
          ) {
            throw new BadRequestException(
              `Amount mismatch: client=${
                Number.isFinite(client) ? client.toFixed(2) : 'n/a'
              } server=${expected.toFixed(2)} ${serviceOnly.currency}`,
            );
          }
          const clientCur = String(dto.payment?.currency ?? 'USD')
            .trim()
            .toUpperCase();
          if (clientCur && clientCur !== serviceOnly.currency) {
            throw new BadRequestException(
              `Currency mismatch: client=${clientCur} server=${serviceOnly.currency}`,
            );
          }
        } catch (inner: unknown) {
          if (!this.isOnSiteCatalogOptionalError(inner)) throw inner;
          // Service on-request — gear floor only below.
          await this.assertOnSiteGearAmountFloor(
            centerId,
            gearItemIds,
            dto.payment,
          );
        }
        return;
      }
      if (this.isOnSiteCatalogOptionalError(err)) {
        await this.assertOnSiteGearAmountFloor(
          centerId,
          gearItemIds,
          dto.payment,
        );
        return;
      }
      throw err;
    }
  }

  /** Priced rental SKUs cannot be soft-held below their catalog total. */
  private async assertOnSiteGearAmountFloor(
    diveCenterId: string,
    gearItemIds: string[],
    payment: CreateBookingDto['payment'] | undefined,
  ): Promise<void> {
    if (!gearItemIds.length) return;
    const { amount: gearTotal, currency: gearCur } =
      await sumPricedGearCatalogTotal(
        this.dataSource,
        diveCenterId,
        gearItemIds,
      );
    if (!(gearTotal > 0)) return;
    const clientAmount = Number(payment?.amount);
    if (
      !Number.isFinite(clientAmount) ||
      Math.round(clientAmount * 100) < Math.round(gearTotal * 100)
    ) {
      throw new BadRequestException(
        `On-site amount does not cover priced rental gear: client=${
          Number.isFinite(clientAmount) ? clientAmount.toFixed(2) : 'n/a'
        } gear=${gearTotal.toFixed(2)}`,
      );
    }
    if (gearCur) {
      const clientCur = String(payment?.currency ?? 'USD')
        .trim()
        .toUpperCase();
      if (clientCur && clientCur !== gearCur) {
        throw new BadRequestException(
          `Gear currency mismatch: client=${clientCur} gear=${gearCur}`,
        );
      }
    }
  }

  /**
   * Card-path refusals that must not be treated as "catalog optional" for
   * on-site create/confirm — service amount still has to match.
   */
  private isRentalSkuCardRefusalError(err: unknown): boolean {
    if (!(err instanceof BadRequestException)) return false;
    const text = this.badRequestMessageText(err);
    return /Equipment rental selected but no priced gear SKUs|Selected rental gear has no catalog price|Too many rental gear SKUs/i.test(
      text,
    );
  }

  /** True on-request / unpriced catalog only — not rental SKU card refusals. */
  private isOnSiteCatalogOptionalError(err: unknown): boolean {
    if (!(err instanceof BadRequestException)) return false;
    if (this.isRentalSkuCardRefusalError(err)) return false;
    const text = this.badRequestMessageText(err);
    return /on request|no catalog price|Quoted price is on request or zero/i.test(
      text,
    );
  }

  private badRequestMessageText(err: BadRequestException): string {
    const resp = err.getResponse();
    const msg =
      typeof resp === 'string'
        ? resp
        : ((resp as { message?: string | string[] })?.message ?? err.message);
    return Array.isArray(msg) ? msg.join('; ') : String(msg);
  }

  /**
   * Direct POST /bookings trip soft-holds must match bookTrip quote integrity:
   * free trips → join; priced trips → cabin selection + amount match; no $0 hold.
   */
  private async assertTripCreatePaymentHonest(
    tripId: string,
    participants: unknown,
    priceOptionId: string | undefined,
    payment: CreateBookingDto['payment'] | undefined,
    diveCenterId?: string | null,
    gearRental?: unknown,
  ): Promise<void> {
    const rows = await this.dataSource.query(
      `
      SELECT id, price_details, additional_expenses
      FROM trips WHERE id = $1
      LIMIT 1
      `,
      [tripId],
    );
    if (!rows.length) {
      throw new NotFoundException('Trip not found');
    }
    const row = rows[0];
    if (!tripRequiresPayment(row.price_details, row.additional_expenses)) {
      throw new BadRequestException(
        'This trip is free — use join instead of book',
      );
    }
    const divingFlags =
      deriveParticipantIsDiving(participants) ??
      (() => {
        const n = resolveBookingGuests({
          participantsCount: undefined,
          participants,
        });
        return Array.from({ length: Math.max(1, n) }, () => true);
      })();
    const quoted = quoteTripBookingTotal(
      row.price_details,
      row.additional_expenses,
      divingFlags,
      priceOptionId,
    );
    if (!(quoted.amount > 0)) {
      throw new BadRequestException(
        'Trip quote is on request or zero; cannot soft-hold seats',
      );
    }

    const method = String(payment?.method ?? 'on_site').toLowerCase();
    const onSite =
      method === 'on_site' || method === 'onsite' || method === 'cash';
    const cardMethods = new Set(['online', 'apple_pay', 'google_pay']);
    if (!onSite && !cardMethods.has(method)) {
      throw new BadRequestException(
        'Unsupported payment method for trip booking',
      );
    }
    // Card amounts come from the PI (sanitize); on-site must match server quote
    // (+ priced gear when soft-holding rental SKUs on a center trip).
    if (onSite) {
      let expected = quoted.amount;
      const centerId = String(diveCenterId ?? '').trim();
      const gearIds = this.extractGearItemIds(gearRental);
      if (centerId && gearIds.length) {
        const gear = await sumPricedGearCatalogTotal(
          this.dataSource,
          centerId,
          gearIds,
        );
        expected += gear.amount;
      }
      const clientAmount = Number(payment?.amount);
      if (
        !Number.isFinite(clientAmount) ||
        Math.round(clientAmount * 100) !== Math.round(expected * 100)
      ) {
        throw new BadRequestException(
          `Trip amount mismatch: client=${Number.isFinite(clientAmount) ? clientAmount.toFixed(2) : 'n/a'} server=${expected.toFixed(2)}`,
        );
      }
      const clientCur = String(payment?.currency ?? 'USD')
        .trim()
        .toUpperCase();
      if (clientCur && clientCur !== quoted.currency) {
        throw new BadRequestException(
          `Trip currency mismatch: client=${clientCur} server=${quoted.currency}`,
        );
      }
    }
  }

  /**
   * Settle-time live catalog check for an already-succeeded PaymentIntent.
   * On mismatch: refund (and cancel booking when `bookingId` is set), then throw.
   */
  private async assertLiveCatalogOrRefundSucceededPi(
    paymentIntentId: string,
    metadata: Record<string, string>,
    paidAmountCents: number,
    paidCurrency: string,
    paymentForSettle: Record<string, unknown>,
    bookingId?: string,
  ): Promise<void> {
    try {
      await assertLiveCatalogPriceMatchesIntent(
        this.dataSource,
        metadata,
        paidAmountCents,
        paidCurrency,
      );
    } catch (err: unknown) {
      const detail =
        err instanceof BadRequestException || err instanceof NotFoundException
          ? (() => {
              const resp = err.getResponse();
              const msg =
                typeof resp === 'string'
                  ? resp
                  : ((resp as { message?: string | string[] })?.message ??
                    err.message);
              return Array.isArray(msg) ? msg.join('; ') : String(msg);
            })()
          : err instanceof Error
            ? err.message
            : String(err);
      const reason = `live catalog re-quote failed: ${detail}`.slice(0, 500);
      if (bookingId) {
        await this.autoRefundPermanentPaymentMismatch(
          bookingId,
          paymentForSettle,
          reason,
        );
        const payRows = await this.dataSource.query(
          `SELECT payment FROM bookings WHERE id = $1 LIMIT 1`,
          [bookingId],
        );
        const st = String(
          (payRows[0]?.payment && typeof payRows[0].payment === 'object'
            ? payRows[0].payment.status
            : '') ?? '',
        ).toLowerCase();
        // autoRefund throws 503 on settle fail; if status is not terminal,
        // never claim "was refunded" (client would open a second PaymentSheet).
        if (st !== 'refunded' && st !== 'cancelled') {
          throw new ServiceUnavailableException(
            `Payment no longer matches live catalog; refund pending — retry (${detail})`.slice(
              0,
              500,
            ),
          );
        }
      } else {
        let settled: Record<string, unknown>;
        try {
          settled = await this.settleStripeOnCancelOrRefund({
            ...paymentForSettle,
            method: String(paymentForSettle.method ?? 'online'),
            status: 'paid',
            transactionId: paymentIntentId,
          });
        } catch (refundErr: unknown) {
          this.logger.error(
            `live catalog mismatch refund failed for ${paymentIntentId}: ${
              refundErr instanceof Error
                ? refundErr.message
                : String(refundErr)
            }`,
          );
          // Never tell clients "was refunded" when settle did not run.
          throw new ServiceUnavailableException(
            `Payment no longer matches live catalog; refund failed — retry (${detail})`.slice(
              0,
              500,
            ),
          );
        }
        const settledStatus = String(settled.status ?? '').toLowerCase();
        if (
          settledStatus !== 'refunded' &&
          settledStatus !== 'cancelled'
        ) {
          throw new ServiceUnavailableException(
            `Payment no longer matches live catalog; could not settle PaymentIntent (${detail})`.slice(
              0,
              500,
            ),
          );
        }
      }
      throw new BadRequestException(
        `Payment no longer matches live catalog price; payment was refunded (${detail})`.slice(
          0,
          500,
        ),
      );
    }
  }

  /** One PaymentIntent may only fund a single booking row. */
  private async assertPaymentIntentNotAlreadyAttached(
    paymentIntentId: string,
  ): Promise<void> {
    const rows = await this.dataSource.query(
      `
      SELECT id FROM bookings
      WHERE payment->>'transactionId' = $1
      LIMIT 1
      `,
      [paymentIntentId],
    );
    if (rows.length) {
      throw new BadRequestException(
        'PaymentIntent is already attached to another booking',
      );
    }
  }

  private async findBookingByClientRequestId(
    userId: string,
    clientRequestId: string,
  ): Promise<any | null> {
    const rows = await this.dataSource.query(
      `
      SELECT * FROM bookings
      WHERE user_id = $1 AND client_request_id = $2
      LIMIT 1
      `,
      [userId, clientRequestId],
    );
    return rows[0] ?? null;
  }

  /** Normalize PI id from payment jsonb / client body (ignore client secrets). */
  private normalizePaymentTransactionId(raw: unknown): string | null {
    if (typeof raw !== 'string') return null;
    const tx = raw.trim();
    if (!tx || tx.includes('_secret_')) return null;
    return tx;
  }

  private paymentTransactionIdFromRow(payment: unknown): string | null {
    if (!payment || typeof payment !== 'object' || Array.isArray(payment)) {
      return null;
    }
    return this.normalizePaymentTransactionId(
      (payment as { transactionId?: unknown }).transactionId,
    );
  }

  /**
   * Refund/cancel a succeeded PI that never got a booking row (broken metadata,
   * date-span mismatch before insert). Confirms settle before callers claim
   * "was refunded"; transient failures → 503 for webhook retry.
   */
  private async settleSucceededPiWithoutBookingOrRetry(
    paymentIntentId: string,
    amount: number,
    currency: string,
    reason: string,
  ): Promise<void> {
    let settled: Record<string, unknown>;
    try {
      settled = await this.settleStripeOnCancelOrRefund({
        method: 'online',
        status: 'paid',
        transactionId: paymentIntentId,
        amount,
        currency,
      });
    } catch (err: unknown) {
      if (err instanceof ServiceUnavailableException) {
        throw err;
      }
      const detail = err instanceof Error ? err.message : String(err);
      this.logger.error(
        `settleSucceededPiWithoutBooking (${reason}) failed for ${paymentIntentId}: ${detail}`,
      );
      throw new ServiceUnavailableException(
        `Could not settle PaymentIntent (${reason}); retry later`,
      );
    }
    const settledStatus = String(settled.status ?? '').toLowerCase();
    if (settledStatus !== 'refunded' && settledStatus !== 'cancelled') {
      this.logger.error(
        `settleSucceededPiWithoutBooking (${reason}) incomplete for ${paymentIntentId} (status=${settledStatus})`,
      );
      throw new ServiceUnavailableException(
        `Could not settle PaymentIntent (${reason}); retry later`,
      );
    }
  }

  /**
   * Idempotent PI reuse must pin the same booking context (trip/service, center,
   * amount, guest mix). Returning another booking for the same pi_… with a
   * different DTO looks like success while money funded the wrong hold.
   */
  private assertPaymentIntentBookingContextMatches(
    existingRow: {
      id?: unknown;
      user_id?: unknown;
      dive_center_id?: unknown;
      service_id?: unknown;
      payment?: unknown;
      participants?: unknown;
      participants_count?: unknown;
      date?: unknown;
      date_end?: unknown;
    },
    userId: string,
    dto: CreateBookingDto,
  ): void {
    if (String(existingRow.user_id ?? '') !== String(userId)) {
      throw new BadRequestException(
        'PaymentIntent is already attached to another booking',
      );
    }
    const existingService = String(existingRow.service_id ?? '').trim();
    const incomingService = String(dto.serviceId ?? '').trim();
    if (
      existingService &&
      incomingService &&
      existingService !== incomingService
    ) {
      throw new ConflictException(
        'PaymentIntent already used with a different service or trip',
      );
    }
    const existingCenter = String(existingRow.dive_center_id ?? '').trim();
    const incomingCenter = String(dto.diveCenterId ?? '').trim();
    if (
      existingCenter &&
      incomingCenter &&
      existingCenter !== incomingCenter
    ) {
      throw new ConflictException(
        'PaymentIntent already used with a different dive center',
      );
    }
    const existingPay =
      existingRow.payment && typeof existingRow.payment === 'object'
        ? (existingRow.payment as Record<string, unknown>)
        : typeof existingRow.payment === 'string'
          ? (() => {
              try {
                return JSON.parse(existingRow.payment) as Record<
                  string,
                  unknown
                >;
              } catch {
                return {};
              }
            })()
          : {};
    const existingAmount = Number(existingPay.amount);
    const incomingAmount = Number(dto.payment?.amount);
    if (
      Number.isFinite(existingAmount) &&
      Number.isFinite(incomingAmount) &&
      Math.round(existingAmount * 100) !== Math.round(incomingAmount * 100)
    ) {
      throw new ConflictException(
        'PaymentIntent already used with a different amount',
      );
    }
    const existingCurrency = String(existingPay.currency ?? '')
      .trim()
      .toUpperCase();
    const incomingCurrency = String(dto.payment?.currency ?? '')
      .trim()
      .toUpperCase();
    if (
      existingCurrency &&
      incomingCurrency &&
      existingCurrency !== incomingCurrency
    ) {
      throw new ConflictException(
        'PaymentIntent already used with a different currency',
      );
    }
    const existingStart = utcDayKey(
      existingRow.date as string | Date | null | undefined,
    );
    const incomingStart = utcDayKey(dto.date);
    if (existingStart && incomingStart && existingStart !== incomingStart) {
      throw new ConflictException(
        'PaymentIntent already used with a different booking date',
      );
    }
    const existingEnd = utcDayKey(
      (existingRow.date_end as string | Date | null | undefined) ??
        (existingRow.date as string | Date | null | undefined),
    );
    const incomingEnd = utcDayKey(dto.dateEnd ?? dto.date);
    if (existingEnd && incomingEnd && existingEnd !== incomingEnd) {
      throw new ConflictException(
        'PaymentIntent already used with a different booking end date',
      );
    }
    this.assertClientRequestIdGuestMixMatches(existingRow, dto);
  }

  /**
   * Idempotent clientRequestId reuse must not silently attach a different PI
   * (retry after orphan PI would otherwise leave captured money unlinked).
   */
  private assertClientRequestIdPaymentMatches(
    existingRow: { id?: unknown; payment?: unknown },
    incomingTransactionId: unknown,
  ): void {
    const existingTx = this.paymentTransactionIdFromRow(existingRow.payment);
    const incomingTx = this.normalizePaymentTransactionId(
      incomingTransactionId,
    );
    if (!existingTx && !incomingTx) return;
    if (existingTx !== incomingTx) {
      throw new ConflictException(
        'clientRequestId already used with a different payment intent',
      );
    }
  }

  /**
   * Idempotent clientRequestId reuse must pin guest count + diving mix
   * (retry must not silently widen/narrow seats or swap diving/non-diving).
   */
  private assertClientRequestIdGuestMixMatches(
    existingRow: {
      participants?: unknown;
      participants_count?: unknown;
    },
    dto: {
      participants?: unknown;
      participantsCount?: number;
    },
  ): void {
    const existingGuests = resolveBookingGuests({
      participantsCount:
        existingRow.participants_count == null
          ? null
          : Number(existingRow.participants_count),
      participants: existingRow.participants,
    });
    const incomingGuests = resolveBookingGuests({
      participantsCount: dto.participantsCount,
      participants: dto.participants,
    });
    if (existingGuests !== incomingGuests) {
      throw new ConflictException(
        'clientRequestId already used with a different guest count',
      );
    }
    const existingMix = this.divingMixFingerprint(
      existingRow.participants,
      existingGuests,
    );
    const incomingMix = this.divingMixFingerprint(
      dto.participants,
      incomingGuests,
    );
    if (existingMix !== incomingMix) {
      throw new ConflictException(
        'clientRequestId already used with a different diving mix',
      );
    }
  }

  /** Compact "1,0,1" fingerprint; missing slots default diving (same as priceTrip). */
  private divingMixFingerprint(
    participants: unknown,
    guests: number,
  ): string {
    const arr = Array.isArray(participants) ? participants : [];
    const flags: string[] = [];
    for (let i = 0; i < guests; i++) {
      const p = arr[i];
      if (p && typeof p === 'object' && !Array.isArray(p) && 'isDiving' in p) {
        flags.push(
          (p as { isDiving?: boolean }).isDiving !== false ? '1' : '0',
        );
      } else {
        flags.push('1');
      }
    }
    return flags.join(',');
  }

  private isUniqueViolation(err: unknown): boolean {
    const code =
      err && typeof err === 'object' && 'code' in err
        ? String((err as { code?: unknown }).code)
        : '';
    return code === '23505';
  }

  private async attachServiceNames<
    T extends {
      serviceId?: string | null;
      diveCenterId?: string | null;
      diveSiteId?: string | null;
      instructorId?: string | null;
    },
  >(bookings: T[]): Promise<T[]> {
    const [names, centers, sites, instructors] = await Promise.all([
      this.lookupServiceNames(
        bookings.map((booking) => String(booking.serviceId ?? '')),
      ),
      this.lookupDiveCenterNames(
        bookings.map((booking) => String(booking.diveCenterId ?? '')),
      ),
      this.lookupNamedIds(
        bookings.map((booking) => String(booking.diveSiteId ?? '')),
        `SELECT id::text AS id, name FROM dive_sites WHERE id = ANY($1::uuid[])`,
      ),
      this.lookupNamedIds(
        bookings.map((booking) => String(booking.instructorId ?? '')),
        `SELECT id::text AS id,
                trim(both ' ' FROM concat_ws(' ', "firstName", "lastName")) AS name
         FROM users WHERE id = ANY($1::uuid[])`,
      ),
    ]);
    if (!names.size && !centers.size && !sites.size && !instructors.size) {
      return bookings;
    }
    return bookings.map((booking) => {
      const serviceName = names.get(String(booking.serviceId ?? '').trim());
      const diveCenterName = centers.get(String(booking.diveCenterId ?? '').trim());
      const diveSiteName = sites.get(String(booking.diveSiteId ?? '').trim());
      const instructorName = instructors.get(String(booking.instructorId ?? '').trim());
      if (!serviceName && !diveCenterName && !diveSiteName && !instructorName) {
        return booking;
      }
      return {
        ...booking,
        ...(serviceName ? { serviceName } : {}),
        ...(diveCenterName ? { diveCenterName } : {}),
        ...(diveSiteName ? { diveSiteName } : {}),
        ...(instructorName ? { instructorName } : {}),
      };
    });
  }

  private async lookupNamedIds(rawIds: string[], sql: string): Promise<Map<string, string>> {
    const uuidRe =
      /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
    const ids = [
      ...new Set(rawIds.map((id) => id.trim()).filter((id) => uuidRe.test(id))),
    ];
    const out = new Map<string, string>();
    if (!ids.length) return out;
    const rows = await this.dataSource.query(sql, [ids]);
    for (const row of rows as { id?: string; name?: string }[]) {
      const name = String(row.name ?? '').trim();
      const id = String(row.id ?? '').trim();
      if (name && id) out.set(id, name);
    }
    return out;
  }

  private async lookupDiveCenterNames(rawIds: string[]): Promise<Map<string, string>> {
    const uuidRe =
      /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
    const ids = [
      ...new Set(rawIds.map((id) => id.trim()).filter((id) => uuidRe.test(id))),
    ];
    const out = new Map<string, string>();
    if (!ids.length) return out;
    const rows = await this.dataSource.query(
      `SELECT id::text AS id, name FROM dive_centers WHERE id = ANY($1::uuid[]) AND deleted_at IS NULL`,
      [ids],
    );
    for (const row of rows as { id?: string; name?: string }[]) {
      const name = String(row.name ?? '').trim();
      const id = String(row.id ?? '').trim();
      if (name && id) out.set(id, name);
    }
    return out;
  }

  /** Resolve booking service ids to center-service, course, or trip titles. */
  private async lookupServiceNames(rawIds: string[]): Promise<Map<string, string>> {
    const ids = [...new Set(rawIds.map((id) => id.trim()).filter(Boolean))];
    const out = new Map<string, string>();
    if (!ids.length) return out;
    const uuidRe =
      /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
    const tripIds: string[] = [];
    const plain: string[] = [];
    for (const id of ids) {
      if (id.startsWith('trip:')) {
        const tripId = id.slice('trip:'.length);
        if (uuidRe.test(tripId)) tripIds.push(tripId);
      } else if (uuidRe.test(id)) {
        plain.push(id);
      }
    }
    const take = (rows: { id?: string; name?: string }[], prefix = '') => {
      for (const row of rows) {
        const name = String(row.name ?? '').trim();
        const id = String(row.id ?? '').trim();
        if (!name || !id) continue;
        out.set(`${prefix}${id}`, name);
      }
    };
    if (plain.length) {
      const services = await this.dataSource.query(
        `SELECT id::text AS id, name FROM center_services WHERE id = ANY($1::uuid[])`,
        [plain],
      );
      take(services);
      const missing = plain.filter((id) => !out.has(id));
      if (missing.length) {
        const courses = await this.dataSource.query(
          `SELECT id::text AS id, name FROM courses WHERE id = ANY($1::uuid[])`,
          [missing],
        );
        take(courses);
      }
    }
    if (tripIds.length) {
      const trips = await this.dataSource.query(
        `SELECT id::text AS id, name FROM trips WHERE id = ANY($1::uuid[])`,
        [tripIds],
      );
      take(trips, 'trip:');
    }
    return out;
  }

  private mapRow(row: any) {
    return {
      id: row.id,
      userId: row.user_id,
      diveCenterId: row.dive_center_id,
      serviceId: row.service_id,
      diveSiteId: row.dive_site_id,
      instructorId: row.instructor_id,
      date: row.date,
      dateEnd: row.date_end,
      startTime: row.start_time,
      participants: row.participants ?? [],
      gearRental: row.gear_rental ?? null,
      payment: row.payment ?? {},
      status: row.status,
      notes: row.notes,
      bookingType: row.booking_type,
      requestMode: row.request_mode,
      sessionId: row.session_id,
      participantsCount: row.participants_count,
      instructorPreferences: row.instructor_preferences ?? null,
      equipmentRental: row.equipment_rental ?? null,
      clientRequestId: row.client_request_id ?? null,
      createdAt: row.created_at,
      updatedAt: row.updated_at,
    };
  }

  /** Strip guest email/phone from booking participant JSON (roster peers). */
  private stripParticipantContacts(raw: unknown): unknown[] {
    if (!Array.isArray(raw)) return [];
    return raw.map((p) => {
      if (!p || typeof p !== 'object' || Array.isArray(p)) return p;
      const {
        email: _e,
        phoneNumber: _ph,
        phone: _p,
        ...rest
      } = p as Record<string, unknown>;
      return rest;
    });
  }

  /**
   * Roster peers may see amount/method/status for schedule — not Stripe PI ids
   * or client secrets (refund/reclaim surface for owners / billing only).
   */
  private stripPaymentSecretsForRosterPeer(payment: unknown): unknown {
    if (!payment || typeof payment !== 'object' || Array.isArray(payment)) {
      return payment ?? null;
    }
    const {
      transactionId: _tx,
      clientSecret: _cs,
      client_secret: _cs2,
      ...rest
    } = payment as Record<string, unknown>;
    return rest;
  }

  /**
   * After status mutations, redact the same surfaces as GET /admin/bookings for
   * non-owners so assigned instructors cannot learn Stripe PI ids from the response.
   */
  private async redactBookingForNonOwnerActor(
    mapped: any,
    bookingRow: any,
    actorId: string,
    actorRole: string | undefined,
  ): Promise<any> {
    if (isAdminRole(actorRole)) {
      const perms = ROLE_PERMISSIONS[actorRole] ?? [];
      if (perms.includes(Permission.MANAGE_BILLING)) {
        return mapped;
      }
    }
    const centerId = String(
      bookingRow?.dive_center_id ?? mapped?.diveCenterId ?? '',
    ).trim();
    if (!centerId) {
      if (String(bookingRow?.instructor_id ?? '').trim() === actorId) {
        return mapped;
      }
      return {
        ...mapped,
        participants: this.stripParticipantContacts(mapped.participants),
        notes: null,
        payment: this.stripPaymentSecretsForRosterPeer(mapped.payment),
      };
    }
    const rows = await this.dataSource.query(
      `SELECT owner_id FROM dive_centers WHERE id = $1::uuid AND deleted_at IS NULL LIMIT 1`,
      [centerId],
    );
    if (rows.length && String(rows[0].owner_id ?? '') === actorId) {
      return mapped;
    }
    const isAssigned =
      String(bookingRow?.instructor_id ?? '').trim() === actorId;
    return {
      ...mapped,
      participants: this.stripParticipantContacts(mapped.participants),
      notes: isAssigned ? mapped.notes : null,
      payment: this.stripPaymentSecretsForRosterPeer(mapped.payment),
    };
  }
}
