import { BadRequestException, ConflictException } from '@nestjs/common';

export type NotificationSettingsPayload = {
  pushNotifications: boolean;
  bookingReminders: boolean;
  friendActivity: boolean;
  newMessages: boolean;
};

export function readNotificationSettingsRev(
  diverProfile: Record<string, unknown> | null | undefined,
): number {
  const v = diverProfile?.['notificationSettingsRev'];
  if (typeof v === 'number' && Number.isFinite(v) && v >= 0) {
    return Math.floor(v);
  }
  if (typeof v === 'string' && /^\d+$/.test(v.trim())) {
    return parseInt(v.trim(), 10);
  }
  return 0;
}

export function assertNotificationSettingsConcurrency(
  currentRev: number,
  expectedRaw: unknown,
): number {
  let expected: number | null = null;
  if (expectedRaw === undefined || expectedRaw === null) {
    expected = null;
  } else if (
    typeof expectedRaw === 'number' &&
    Number.isFinite(expectedRaw) &&
    expectedRaw >= 0
  ) {
    expected = Math.floor(expectedRaw);
  } else if (
    typeof expectedRaw === 'string' &&
    /^\d+$/.test(expectedRaw.trim())
  ) {
    expected = parseInt(expectedRaw.trim(), 10);
  } else {
    throw new BadRequestException(
      'expectedNotificationSettingsRev must be a non-negative integer',
    );
  }
  if (expected === null) {
    if (currentRev !== 0) {
      throw new ConflictException({
        statusCode: 409,
        message:
          'notification settings are stale; reload profile and retry with expectedNotificationSettingsRev',
        code: 'NOTIFICATION_SETTINGS_STALE',
        notificationSettingsRev: currentRev,
      });
    }
    expected = 0;
  }
  if (expected !== currentRev) {
    throw new ConflictException({
      statusCode: 409,
      message:
        'notification settings are stale; reload profile and retry with expectedNotificationSettingsRev',
      code: 'NOTIFICATION_SETTINGS_STALE',
      notificationSettingsRev: currentRev,
    });
  }
  return currentRev + 1;
}

export function readNotificationSettings(
  diverProfile: Record<string, unknown> | null | undefined,
): NotificationSettingsPayload {
  const raw = diverProfile?.['notificationSettings'];
  const obj =
    raw && typeof raw === 'object' && !Array.isArray(raw)
      ? (raw as Record<string, unknown>)
      : {};
  return {
    pushNotifications: obj.pushNotifications !== false,
    bookingReminders: obj.bookingReminders !== false,
    friendActivity: obj.friendActivity !== false,
    newMessages: obj.newMessages !== false,
  };
}
