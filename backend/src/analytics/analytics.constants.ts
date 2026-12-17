export const AUTH_FAILURE_EVENT = 'auth_failure';

/** KPI / security events — must not be forgeable via public POST /analytics/events. */
export const SERVER_ONLY_ANALYTICS_EVENTS = new Set<string>([
  AUTH_FAILURE_EVENT,
  'photo_processing_completed',
  'video_processing_completed',
]);

export function isServerOnlyAnalyticsEvent(name: string): boolean {
  return SERVER_ONLY_ANALYTICS_EVENTS.has(String(name ?? '').trim());
}
