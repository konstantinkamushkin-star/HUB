import {
  applyPiiPayload,
  piiPayloadFromUser,
  storesAccountInRussia,
} from './ru-account.policy';
import { User } from '../users/entities/user.entity';

describe('storesAccountInRussia', () => {
  it('stores country RU on the Russian server', () => {
    expect(storesAccountInRussia({ countryCode: 'RU' })).toBe(true);
    expect(storesAccountInRussia({ countryCode: ' ru ' })).toBe(true);
  });

  it('stores a +7 phone only while country is empty', () => {
    expect(storesAccountInRussia({ phone: '+7 999 000-00-00' })).toBe(true);
    expect(storesAccountInRussia({ countryCode: 'TH', phone: '+79990000000' })).toBe(false);
  });

  it('keeps an existing RU account until a non-RU country is set', () => {
    expect(storesAccountInRussia({ dataRegion: 'ru' })).toBe(true);
    expect(storesAccountInRussia({ dataRegion: 'ru', countryCode: 'DE' })).toBe(false);
  });

  it('leaves everyone else on the foreign server', () => {
    expect(storesAccountInRussia({ countryCode: 'EG', phone: '+201234' })).toBe(false);
    expect(storesAccountInRussia({})).toBe(false);
  });
});

describe('pii payload', () => {
  it('round-trips dates and leaves them restorable', () => {
    const user = new User();
    user.email = 'a@b.c';
    user.firstName = 'Анна';
    user.dateOfBirth = new Date('1990-05-01T00:00:00.000Z');
    const payload = piiPayloadFromUser(user);
    const copy = new User();
    applyPiiPayload(copy, payload);
    expect(copy.email).toBe('a@b.c');
    expect(copy.firstName).toBe('Анна');
    expect(copy.dateOfBirth).toBeInstanceOf(Date);
    expect((copy.dateOfBirth as Date).toISOString()).toBe('1990-05-01T00:00:00.000Z');
  });
});
