import { ConflictException, HttpException, HttpStatus } from '@nestjs/common';
import { PushService } from './push.service';

describe('PushService.registerToken cross-user reclaim', () => {
  const victimId = '11111111-1111-4111-8111-111111111111';
  const actorId = '22222222-2222-4222-8222-222222222222';
  const token =
    'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa';

  function makeService(existing: {
    id: string;
    userId: string;
    token: string;
    platform: string;
    updatedAt: Date;
  } | null) {
    const deviceRepository = {
      findOne: jest.fn().mockResolvedValue(existing),
      delete: jest.fn().mockResolvedValue(undefined),
      upsert: jest.fn().mockResolvedValue(undefined),
    };
    const svc = new PushService(
      deviceRepository as any,
      {} as any,
      {} as any,
    );
    return { svc, deviceRepository };
  }

  it('refuses silent reclaim of a recently-active token without confirmReplace', async () => {
    const { svc, deviceRepository } = makeService({
      id: 'dev-1',
      userId: victimId,
      token,
      platform: 'android',
      updatedAt: new Date(),
    });

    await expect(
      svc.registerToken(actorId, token, 'android'),
    ).rejects.toBeInstanceOf(ConflictException);

    expect(deviceRepository.delete).not.toHaveBeenCalled();
    expect(deviceRepository.upsert).not.toHaveBeenCalled();
  });

  it('allows reclaim with confirmReplace=true (rate-limited handoff)', async () => {
    const { svc, deviceRepository } = makeService({
      id: 'dev-1',
      userId: victimId,
      token,
      platform: 'android',
      updatedAt: new Date(),
    });

    await svc.registerToken(actorId, token, 'android', {
      confirmReplace: true,
    });

    expect(deviceRepository.delete).toHaveBeenCalledWith({ id: 'dev-1' });
    expect(deviceRepository.upsert).toHaveBeenCalled();
  });

  it('allows reclaim of stale tokens without confirmReplace', async () => {
    const stale = new Date(Date.now() - 48 * 60 * 60 * 1000);
    const { svc, deviceRepository } = makeService({
      id: 'dev-1',
      userId: victimId,
      token,
      platform: 'android',
      updatedAt: stale,
    });

    await svc.registerToken(actorId, token, 'android');

    expect(deviceRepository.delete).toHaveBeenCalled();
    expect(deviceRepository.upsert).toHaveBeenCalled();
  });

  it('refuses platform mismatch without confirmReplace even if stale', async () => {
    const stale = new Date(Date.now() - 48 * 60 * 60 * 1000);
    const { svc } = makeService({
      id: 'dev-1',
      userId: victimId,
      token,
      platform: 'ios',
      updatedAt: stale,
    });

    await expect(
      svc.registerToken(actorId, token, 'android'),
    ).rejects.toMatchObject({
      response: expect.objectContaining({ code: 'push_token_in_use' }),
    });
  });

  it('rate-limits repeated reclaims against the same victim', async () => {
    const makeExisting = () => ({
      id: 'dev-1',
      userId: victimId,
      token,
      platform: 'android',
      updatedAt: new Date(),
    });

    const { svc, deviceRepository } = makeService(makeExisting());
    deviceRepository.findOne.mockImplementation(async () => makeExisting());

    for (let i = 0; i < 3; i++) {
      await svc.registerToken(`actor-${i}`, token, 'android', {
        confirmReplace: true,
      });
    }

    try {
      await svc.registerToken('actor-overflow', token, 'android', {
        confirmReplace: true,
      });
      fail('expected rate limit');
    } catch (e) {
      expect(e).toBeInstanceOf(HttpException);
      expect((e as HttpException).getStatus()).toBe(HttpStatus.TOO_MANY_REQUESTS);
    }
  });
});
