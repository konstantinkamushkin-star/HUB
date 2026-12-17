-- Prevent mutual A→B / B→A friend-request races from creating two rows for one pair.
-- Prefer keeping an accepted row, else the older pending row.

DELETE FROM friendships a
USING friendships b
WHERE a.id <> b.id
  AND LEAST(a."requesterId", a."addresseeId") = LEAST(b."requesterId", b."addresseeId")
  AND GREATEST(a."requesterId", a."addresseeId") = GREATEST(b."requesterId", b."addresseeId")
  AND (
    (a.status <> 'accepted' AND b.status = 'accepted')
    OR (
      (a.status = 'accepted') = (b.status = 'accepted')
      AND (
        a."createdAt" > b."createdAt"
        OR (a."createdAt" = b."createdAt" AND a.id::text > b.id::text)
      )
    )
  );

CREATE UNIQUE INDEX IF NOT EXISTS friendships_unordered_pair_unique
ON friendships (
  LEAST("requesterId", "addresseeId"),
  GREATEST("requesterId", "addresseeId")
);
