import { DiveLogModerationStatus } from '../common/statuses';

/**
 * Mirrors UserProfileSummaryService.applyFriendVisibleLogFilters SQL intent:
 * friends with showLogbook must only aggregate published + moderation-public logs.
 */
function friendVisibleLog(row: {
  isPublished: boolean | null;
  moderationStatus?: string | null;
}): boolean {
  if (row.isPublished !== true) return false;
  const s = String(row.moderationStatus ?? DiveLogModerationStatus.PUBLISHED)
    .trim()
    .toLowerCase();
  return (
    s === DiveLogModerationStatus.PUBLISHED ||
    s === DiveLogModerationStatus.RESTORED
  );
}

describe('friend logbook summary published filter', () => {
  it('excludes unpublished and hidden/removed logs from friend aggregates', () => {
    const rows = [
      { isPublished: true, moderationStatus: 'published', maxDepth: 40 },
      { isPublished: false, moderationStatus: 'published', maxDepth: 99 },
      { isPublished: true, moderationStatus: 'hidden', maxDepth: 88 },
      { isPublished: true, moderationStatus: 'removed', maxDepth: 77 },
      { isPublished: true, moderationStatus: 'restored', maxDepth: 30 },
      { isPublished: null, moderationStatus: 'published', maxDepth: 50 },
    ];
    const visible = rows.filter(friendVisibleLog);
    expect(visible.map((r) => r.maxDepth).sort()).toEqual([30, 40]);
    expect(Math.max(...visible.map((r) => r.maxDepth))).toBe(40);
  });
});
