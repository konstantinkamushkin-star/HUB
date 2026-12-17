import { ForbiddenException, NotFoundException } from '@nestjs/common';
import { DataSource } from 'typeorm';
import { TripsWriteService } from './trips-write.service';

describe('TripsWriteService.assertUserCanImportTripsForDiveCenter', () => {
  const centerId = '11111111-1111-4111-8111-111111111111';
  const ownerId = '22222222-2222-4222-8222-222222222222';
  const instructorId = '33333333-3333-4333-8333-333333333333';

  function serviceWithQuery(
    query: jest.Mock,
  ): TripsWriteService {
    const ds = { query } as unknown as DataSource;
    return new TripsWriteService(ds);
  }

  it('allows center owner', async () => {
    const query = jest.fn(async (sql: string) => {
      if (sql.includes('owner_id = $2')) {
        return [{ id: centerId }];
      }
      return [];
    });
    const svc = serviceWithQuery(query);
    await expect(
      svc.assertUserCanImportTripsForDiveCenter(centerId, ownerId, 'DIVER'),
    ).resolves.toBeUndefined();
  });

  it('rejects roster instructor_ids alone (priced trip writes)', async () => {
    const query = jest.fn(async (sql: string) => {
      if (sql.includes('owner_id = $2')) {
        return [];
      }
      if (sql.includes('WHERE id = $1 AND deleted_at IS NULL LIMIT 1')) {
        return [{ id: centerId }];
      }
      return [];
    });
    const svc = serviceWithQuery(query);
    await expect(
      svc.assertUserCanImportTripsForDiveCenter(
        centerId,
        instructorId,
        'INSTRUCTOR',
      ),
    ).rejects.toBeInstanceOf(ForbiddenException);
  });

  it('throws NotFound when center missing', async () => {
    const query = jest.fn(async () => []);
    const svc = serviceWithQuery(query);
    await expect(
      svc.assertUserCanImportTripsForDiveCenter(centerId, ownerId, 'DIVER'),
    ).rejects.toBeInstanceOf(NotFoundException);
  });

  it('allows SUPER_ADMIN without ownership', async () => {
    const query = jest.fn(async () => [{ '?column?': 1 }]);
    const svc = serviceWithQuery(query);
    await expect(
      svc.assertUserCanImportTripsForDiveCenter(
        centerId,
        instructorId,
        'SUPER_ADMIN',
      ),
    ).resolves.toBeUndefined();
  });
});
