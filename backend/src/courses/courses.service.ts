import {
  Injectable,
  ForbiddenException,
  BadRequestException,
  NotFoundException,
} from '@nestjs/common';
import { InjectDataSource } from '@nestjs/typeorm';
import { DataSource } from 'typeorm';
import { isAdminRole } from '../auth/rbac/admin-roles';
import { Permission, ROLE_PERMISSIONS } from '../auth/rbac/permissions';
import {
  moneyNumberEqual,
  moneyStringEqual,
} from '../bookings/catalog-pricing-freeze.util';

@Injectable()
export class CoursesService {
  constructor(
    @InjectDataSource()
    private dataSource: DataSource,
  ) {}

  private mapRow(row: any) {
    const rawIds = row.instructor_ids;
    const fromArray = Array.isArray(rawIds)
      ? rawIds.map((x: any) => String(x)).filter(Boolean)
      : [];
    const legacy = row.instructor_id ? String(row.instructor_id) : null;
    const instructorIds =
      fromArray.length > 0 ? fromArray : legacy ? [legacy] : [];
    const instructorId = instructorIds[0] ?? null;
    const rawPrice = row.price_amount;
    const priceAmount =
      rawPrice === null || rawPrice === undefined || rawPrice === ''
        ? null
        : Number(rawPrice);
    const currencyRaw =
      typeof row.currency === 'string' ? row.currency.trim().toUpperCase() : '';
    return {
      id: row.id,
      name: row.name,
      level: row.level,
      description: row.description || '',
      localizedDescription: row.localized_description || null,
      trainingSystems: Array.isArray(row.training_systems)
        ? row.training_systems
        : [],
      modules: row.modules || [],
      duration: row.duration || 0,
      maxParticipants: Math.max(1, Number(row.max_participants) || 8),
      prerequisites: Array.isArray(row.prerequisites) ? row.prerequisites : [],
      diveCenterId: row.dive_center_id || null,
      instructorId,
      instructorIds,
      photos: Array.isArray(row.photo_urls) ? row.photo_urls : [],
      /** null = on request; never invent a fake 0 USD quote */
      priceAmount:
        priceAmount !== null && Number.isFinite(priceAmount) && priceAmount > 0
          ? priceAmount
          : null,
      currency:
        priceAmount !== null && Number.isFinite(priceAmount) && priceAmount > 0
          ? currencyRaw || 'USD'
          : null,
      createdAt: row.created_at,
      updatedAt: row.updated_at,
    };
  }

  /** Parse optional course quote; blank/0/invalid → null (on request). */
  private parseOptionalPrice(body: any): {
    priceAmount: number | null;
    currency: string | null;
  } {
    const raw =
      body?.priceAmount !== undefined
        ? body.priceAmount
        : body?.price?.amount !== undefined
          ? body.price.amount
          : body?.amount;
    if (raw === undefined || raw === null || raw === '') {
      return { priceAmount: null, currency: null };
    }
    const n = Number(raw);
    if (!Number.isFinite(n) || n <= 0) {
      return { priceAmount: null, currency: null };
    }
    const currencyRaw =
      (typeof body?.currency === 'string' && body.currency) ||
      (typeof body?.price?.currency === 'string' && body.price.currency) ||
      'USD';
    const currency = String(currencyRaw).trim().toUpperCase() || 'USD';
    return { priceAmount: n, currency };
  }

  private courseSelectColumns(): string {
    return `
        id,
        name,
        level,
        description,
        localized_description,
        training_systems,
        modules,
        duration,
        max_participants,
        prerequisites,
        dive_center_id,
        instructor_id,
        instructor_ids,
        photo_urls,
        price_amount,
        currency,
        created_at,
        updated_at`;
  }

  private normalizeInstructorIds(body: any): string[] {
    const fromArr = Array.isArray(body.instructorIds) ? body.instructorIds : [];
    const asStrings = fromArr
      .map((x: unknown) => String(x).trim())
      .filter((s) => s.length > 0);
    const uniq: string[] = Array.from(new Set(asStrings));
    if (uniq.length) {
      return uniq;
    }
    if (body.instructorId) {
      return [String(body.instructorId)];
    }
    return [];
  }

  /** Only http(s) photo URLs; reject javascript:/data:/relative paths. */
  private normalizePhotoUrls(raw: unknown): string[] {
    if (!Array.isArray(raw)) return [];
    const out: string[] = [];
    for (const item of raw) {
      const s = String(item ?? '').trim();
      if (!s) continue;
      let u: URL;
      try {
        u = new URL(s);
      } catch {
        throw new BadRequestException(`Invalid photo URL: ${s}`);
      }
      if (u.protocol !== 'http:' && u.protocol !== 'https:') {
        throw new BadRequestException(`Photo URL must be http(s): ${s}`);
      }
      out.push(u.href);
      if (out.length >= 20) break;
    }
    return out;
  }

  /**
   * Priced course catalog writes: center owner, or global staff with
   * MANAGE_BILLING. Do not use `getDiveCenterIdForUser` here — that helper
   * also resolves roster `instructor_ids`, which must not authorize priced
   * create/update/delete (owner-only for center-scoped actors).
   */
  private async assertActorCanManageCenter(
    actorUserId: string,
    diveCenterId: string,
  ): Promise<void> {
    const urows = await this.dataSource.query(
      `SELECT role FROM users WHERE id = $1 LIMIT 1`,
      [actorUserId],
    );
    const role = String(urows[0]?.role ?? '').toUpperCase();
    if (isAdminRole(role)) {
      const perms = ROLE_PERMISSIONS[role] ?? [];
      if (!perms.includes(Permission.MANAGE_BILLING)) {
        throw new ForbiddenException(
          'MANAGE_BILLING permission required to manage courses as staff',
        );
      }
      const exists = await this.dataSource.query(
        `SELECT 1 FROM dive_centers WHERE id = $1 AND deleted_at IS NULL LIMIT 1`,
        [diveCenterId],
      );
      if (!exists.length) {
        throw new BadRequestException('Dive center not found');
      }
      return;
    }
    const owned = await this.dataSource.query(
      `SELECT id FROM dive_centers
       WHERE id = $1 AND deleted_at IS NULL AND owner_id = $2
       LIMIT 1`,
      [diveCenterId, actorUserId],
    );
    if (!owned.length) {
      throw new ForbiddenException(
        'No permission to manage courses for this dive center',
      );
    }
  }

  private async assertInstructorsBelongToCenter(
    diveCenterId: string,
    instructorUserIds: string[],
  ): Promise<void> {
    if (!instructorUserIds.length) {
      return;
    }
    const rows = await this.dataSource.query(
      `SELECT owner_id, instructor_ids FROM dive_centers WHERE id = $1 AND deleted_at IS NULL LIMIT 1`,
      [diveCenterId],
    );
    if (!rows.length) {
      throw new BadRequestException('Dive center not found');
    }
    // Owner is a valid course instructor even when not duplicated on instructor_ids
    // (matches bookings.assertInstructorBelongsToCenter).
    const allowed = new Set(
      (rows[0].instructor_ids ?? []).map((x: string) => String(x)),
    );
    const ownerId = String(rows[0].owner_id ?? '').trim();
    if (ownerId) {
      allowed.add(ownerId);
    }
    for (const uid of instructorUserIds) {
      if (!allowed.has(uid)) {
        throw new BadRequestException(
          `User ${uid} is not listed as an instructor for this dive center`,
        );
      }
    }
  }

  private extractModules(body: any): any[] {
    const m = body.modules ?? body.program;
    return Array.isArray(m) ? m : [];
  }

  private parseMaxParticipants(raw: unknown): number {
    if (raw === undefined || raw === null || raw === '') {
      return 8;
    }
    const n = Number(raw);
    if (!Number.isFinite(n) || n < 1 || n > 100) {
      throw new BadRequestException(
        'maxParticipants must be a number between 1 and 100',
      );
    }
    return Math.floor(n);
  }

  async getCourses(diveCenterId?: string): Promise<any[]> {
    let query = `
      SELECT ${this.courseSelectColumns()}
      FROM courses
      WHERE 1=1
    `;

    const params: any[] = [];
    let paramIndex = 1;

    if (diveCenterId) {
      query += ` AND dive_center_id = $${paramIndex}`;
      params.push(diveCenterId);
      paramIndex++;
    }

    query += ` ORDER BY created_at DESC`;

    try {
      const results = await this.dataSource.query(query, params);
      return results.map((row) => this.mapRow(row));
    } catch (error) {
      console.error('Database query error in getCourses:', error);
      console.error('Query:', query);
      console.error('Params:', params);
      throw error;
    }
  }

  async getCourse(id: string): Promise<any> {
    const query = `
      SELECT ${this.courseSelectColumns()}
      FROM courses
      WHERE id = $1
    `;

    try {
      const results = await this.dataSource.query(query, [id]);
      if (results.length === 0) {
        throw new NotFoundException('Course not found');
      }
      return this.mapRow(results[0]);
    } catch (error) {
      if (error instanceof NotFoundException) {
        throw error;
      }
      console.error('Database query error in getCourse:', error);
      throw error;
    }
  }

  async createCourse(actorUserId: string, body: any): Promise<any> {
    const diveCenterId = body.diveCenterId ? String(body.diveCenterId) : null;
    if (!diveCenterId) {
      throw new BadRequestException('diveCenterId is required');
    }
    await this.assertActorCanManageCenter(actorUserId, diveCenterId);

    const instructorIds = this.normalizeInstructorIds(body);
    await this.assertInstructorsBelongToCenter(diveCenterId, instructorIds);
    const primaryInstructor = instructorIds[0] ?? null;

    const modules = this.extractModules(body);
    const name = String(body.name ?? '').trim();
    if (!name) {
      throw new BadRequestException('name is required');
    }
    const level = String(body.level ?? 'basic');
    const description = String(body.description ?? '');
    const trainingSystems = Array.isArray(body.trainingSystems)
      ? body.trainingSystems
      : [];
    const duration = Number(body.duration);
    if (!Number.isFinite(duration) || duration < 1) {
      throw new BadRequestException('duration must be a positive number');
    }
    const maxParticipants = this.parseMaxParticipants(body.maxParticipants);
    const prerequisites = Array.isArray(body.prerequisites)
      ? body.prerequisites
      : [];
    const photos = this.normalizePhotoUrls(body.photos);
    const localizedDescription = body.localizedDescription ?? null;
    const { priceAmount, currency } = this.parseOptionalPrice(body);

    // Always allocate server-side UUIDs — never accept client-supplied ids.
    const rows = await this.dataSource.query(
      `INSERT INTO courses (
        id,
        name, level, description, localized_description,
        training_systems, modules, duration, max_participants, prerequisites,
        dive_center_id, instructor_id, instructor_ids, photo_urls,
        price_amount, currency
      ) VALUES (
        gen_random_uuid(),
        $1, $2, $3, $4::jsonb,
        $5::text[], $6::jsonb, $7, $8, $9::text[],
        $10::uuid, $11::uuid, $12::uuid[], $13::text[],
        $14, $15
      )
      RETURNING ${this.courseSelectColumns()}`,
      [
        name,
        level,
        description,
        localizedDescription,
        trainingSystems,
        JSON.stringify(modules),
        duration,
        maxParticipants,
        prerequisites,
        diveCenterId,
        primaryInstructor,
        instructorIds,
        photos,
        priceAmount,
        currency,
      ],
    );
    return this.mapRow(rows[0]);
  }

  async updateCourse(actorUserId: string, courseId: string, body: any): Promise<any> {
    const existingRows = await this.dataSource.query(
      `SELECT ${this.courseSelectColumns()} FROM courses WHERE id = $1 LIMIT 1`,
      [courseId],
    );
    if (!existingRows.length) {
      throw new NotFoundException('Course not found');
    }
    const existing = existingRows[0];
    const diveCenterId = String(existing.dive_center_id);
    await this.assertActorCanManageCenter(actorUserId, diveCenterId);

    // Merge with existing row so partial PATCH/PUT bodies cannot wipe instructors,
    // modules, photos, or price (HIGH data-loss).
    const prevMapped = this.mapRow(existing);
    const instructorIds =
      body.instructorIds !== undefined || body.instructorId !== undefined
        ? this.normalizeInstructorIds(body)
        : prevMapped.instructorIds;
    await this.assertInstructorsBelongToCenter(diveCenterId, instructorIds);
    const primaryInstructor = instructorIds[0] ?? null;

    const modules =
      body.modules !== undefined || body.program !== undefined
        ? this.extractModules(body)
        : prevMapped.modules;
    const nameRaw =
      body.name !== undefined ? String(body.name ?? '').trim() : prevMapped.name;
    if (!nameRaw) {
      throw new BadRequestException('name is required');
    }
    const level =
      body.level !== undefined
        ? String(body.level ?? 'basic')
        : prevMapped.level;
    const description =
      body.description !== undefined
        ? String(body.description ?? '')
        : prevMapped.description;
    const trainingSystems = Array.isArray(body.trainingSystems)
      ? body.trainingSystems
      : prevMapped.trainingSystems;
    const duration =
      body.duration !== undefined
        ? Number(body.duration)
        : Number(prevMapped.duration);
    if (!Number.isFinite(duration) || duration < 1) {
      throw new BadRequestException('duration must be a positive number');
    }
    const maxParticipants =
      body.maxParticipants !== undefined
        ? this.parseMaxParticipants(body.maxParticipants)
        : prevMapped.maxParticipants;
    const prerequisites = Array.isArray(body.prerequisites)
      ? body.prerequisites
      : prevMapped.prerequisites;
    const photos =
      body.photos !== undefined
        ? this.normalizePhotoUrls(body.photos)
        : prevMapped.photos;
    const localizedDescription =
      body.localizedDescription !== undefined
        ? body.localizedDescription
        : prevMapped.localizedDescription;
    const priceTouched =
      body.priceAmount !== undefined ||
      body.price !== undefined ||
      body.amount !== undefined ||
      body.currency !== undefined;
    const { priceAmount, currency } = priceTouched
      ? this.parseOptionalPrice(body)
      : {
          priceAmount: prevMapped.priceAmount,
          currency: prevMapped.currency,
        };

    if (priceTouched) {
      await this.assertCoursePriceNotFrozen(
        courseId,
        prevMapped.priceAmount,
        prevMapped.currency,
        priceAmount,
        currency,
      );
    }

    const rows = await this.dataSource.query(
      `UPDATE courses SET
        name = $2,
        level = $3,
        description = $4,
        localized_description = $5::jsonb,
        training_systems = $6::text[],
        modules = $7::jsonb,
        duration = $8,
        max_participants = $9,
        prerequisites = $10::text[],
        instructor_id = $11::uuid,
        instructor_ids = $12::uuid[],
        photo_urls = $13::text[],
        price_amount = $14,
        currency = $15,
        updated_at = NOW()
      WHERE id = $1::uuid
      RETURNING ${this.courseSelectColumns()}`,
      [
        courseId,
        nameRaw,
        level,
        description,
        localizedDescription,
        trainingSystems,
        JSON.stringify(modules),
        duration,
        maxParticipants,
        prerequisites,
        primaryInstructor,
        instructorIds,
        photos,
        priceAmount,
        currency,
      ],
    );
    return this.mapRow(rows[0]);
  }

  async deleteCourse(actorUserId: string, courseId: string): Promise<void> {
    const existing = await this.dataSource.query(
      `SELECT dive_center_id FROM courses WHERE id = $1 LIMIT 1`,
      [courseId],
    );
    if (!existing.length) {
      throw new NotFoundException('Course not found');
    }
    const diveCenterId = String(existing[0].dive_center_id);
    await this.assertActorCanManageCenter(actorUserId, diveCenterId);
    await this.assertNoActiveBookingsForService(
      courseId,
      'Cannot delete a course that still has active bookings',
    );
    await this.dataSource.query(`DELETE FROM courses WHERE id = $1::uuid`, [
      courseId,
    ]);
  }

  /**
   * On-site confirm re-quotes live course price — block catalog re-price while
   * non-terminal bookings still reference this course as service_id.
   */
  private async assertCoursePriceNotFrozen(
    courseId: string,
    prevAmount: number | null,
    prevCurrency: string | null,
    nextAmount: number | null,
    nextCurrency: string | null,
  ): Promise<void> {
    const amountSame = moneyNumberEqual(prevAmount, nextAmount);
    const currencySame = moneyStringEqual(prevCurrency, nextCurrency);
    if (amountSame && currencySame) return;

    await this.assertNoActiveBookingsForService(
      courseId,
      'Cannot change course price or currency while the course has active bookings',
    );
  }

  private async assertNoActiveBookingsForService(
    serviceId: string,
    message: string,
  ): Promise<void> {
    const active = await this.dataSource.query(
      `
      SELECT 1
      FROM bookings
      WHERE service_id = $1
        AND LOWER(COALESCE(status, '')) NOT IN ('cancelled', 'refunded')
      LIMIT 1
      `,
      [serviceId],
    );
    if (active.length) {
      throw new BadRequestException(message);
    }
  }
}
