/**
 * Applies all SQL migrations in dependency-safe order (PostGIS + DiveHub schema).
 * Reads backend/.env for DB_HOST, DB_PORT, DB_USERNAME, DB_PASSWORD, DB_DATABASE.
 *
 * Usage (from backend/):
 *   node scripts/apply-all-migrations.cjs
 */
const fs = require('fs');
const path = require('path');
const { Client } = require('pg');

function loadEnv(filePath) {
  const env = {};
  if (!fs.existsSync(filePath)) return env;
  for (const line of fs.readFileSync(filePath, 'utf8').split('\n')) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const eq = trimmed.indexOf('=');
    if (eq === -1) continue;
    const key = trimmed.slice(0, eq).trim();
    let val = trimmed.slice(eq + 1).trim();
    if (
      (val.startsWith('"') && val.endsWith('"')) ||
      (val.startsWith("'") && val.endsWith("'"))
    ) {
      val = val.slice(1, -1);
    }
    env[key] = val;
  }
  return env;
}

/** Порядок важен: два файла `006_*`, два `008_*`, два `013_*`. */
const MIGRATION_FILES = [
  '001_create_dive_sites.sql',
  '002_create_dive_centers.sql',
  '003_create_users.sql',
  '008_fix_users_updated_at_trigger.sql',
  '004_create_courses.sql',
  '005_create_trips.sql',
  '006_trip_hotel_yacht_labels.sql',
  '006_create_shops.sql',
  '007_create_friendships.sql',
  '008_drop_friendships_updated_at_trigger.sql',
  '009_create_feed.sql',
  '010_create_chat.sql',
  '011_chat_attachments_push_devices.sql',
  '012_drop_chat_conversations_updated_at_trigger.sql',
  '013_create_dive_logs.sql',
  '013_users_add_bio.sql',
  '014_create_reviews.sql',
  '015_admin_foundation.sql',
  '016_reports_and_moderation.sql',
  '017_settings_flags_notifications.sql',
  '018_compliance_search_data_jobs.sql',
  '019_merge_and_verification_workflow.sql',
  '020_admin_tz_extensions.sql',
  '021_admin_totp_analytics_webhooks.sql',
  '022_shops_verification_status.sql',
  '023_user_must_change_password_dive_center_owner.sql',
  '024_user_inbox_notifications.sql',
  '025_users_oauth_subs.sql',
  '026_users_diver_profile.sql',
  '027_courses_instructor_ids.sql',
  '028_create_bookings.sql',
  '029_create_center_services.sql',
  '030_dive_site_contributions.sql',
  '031_commerce_gear_inventory.sql',
  '032_support_tickets_category_metadata.sql',
  '033_users_username.sql',
  '034_add_dive_log_location_name.sql',
  '035_create_user_certifications.sql',
  '036_add_certificate_number.sql',
  '037_user_locations_and_privacy.sql',
  '038_group_trips_and_chat_trip.sql',
  '039_feed_post_videos.sql',
  '040_transliterate_dive_site_names.sql',
  '041_transliterate_hebrew_dive_site_names.sql',
  '042_trip_name.sql',
  '043_catalog_listing_only.sql',
  '044_dive_log_title.sql',
  '045_fix_trips_courses_updated_at_trigger.sql',
  '046_group_trips_itinerary.sql',
  '047_user_achievements.sql',
  '048_reviews_one_per_user.sql',
  '049_create_buddy_searches.sql',
  '049a_trip_buddy_profiles.sql',
  '050_buddy_search_profiles.sql',
  '051_processed_media.sql',
  '052_courses_max_participants.sql',
  '053_dive_log_coordinates.sql',
  '054_refresh_tokens.sql',
  '055_courses_price.sql',
  '056_bookings_payment_transaction_unique.sql',
  '057_dive_log_client_request_id.sql',
  '058_payment_webhook_external_event_id.sql',
  '059_bookings_client_request_id.sql',
  '060_privacy_settings_rev.sql',
  '061_bookings_reminder_state.sql',
  '062_friendships_unordered_pair_unique.sql',
  '063_users_email_change_oauth_link.sql',
  '064_courses_price_per_person.sql',
  '065_user_push_devices_token_unique.sql',
  '066_access_token_denylist.sql',
  '067_bookings_status_needs_review.sql',
  '068_bookings_trip_nullable_center.sql',
  '069_group_trip_member_invite_status.sql',
  '070_refresh_tokens_access_jti.sql',
  '071_ru_account_data_region.sql',
  '072_dive_site_provenance_and_map.sql',
  '073_dive_sites_updated_at_trigger.sql',
];

function pick(envFile, key, fallback) {
  if (process.env[key] != null && String(process.env[key]).length > 0) {
    return process.env[key];
  }
  if (envFile[key] != null && String(envFile[key]).length > 0) {
    return envFile[key];
  }
  return fallback;
}

async function main() {
  const root = path.join(__dirname, '..');
  const env = loadEnv(path.join(root, '.env'));
  const client = new Client({
    host: String(pick(env, 'DB_HOST', 'localhost') ?? 'localhost'),
    port: parseInt(String(pick(env, 'DB_PORT', '5432') ?? '5432'), 10),
    user: String(pick(env, 'DB_USERNAME', 'postgres') ?? 'postgres'),
    // pg требует строку для SCRAM; пустой пароль — допустимая строка "".
    password: String(pick(env, 'DB_PASSWORD', '') ?? ''),
    database: String(pick(env, 'DB_DATABASE', 'divehub') ?? 'divehub'),
  });

  await client.connect();
  try {
    for (const name of MIGRATION_FILES) {
      const sqlPath = path.join(root, 'migrations', name);
      if (!fs.existsSync(sqlPath)) {
        throw new Error(`Missing migration file: ${sqlPath}`);
      }
      const sql = fs.readFileSync(sqlPath, 'utf8');
      await client.query(sql);
      console.log(`OK: ${name}`);
    }
    console.log('\nAll migrations applied successfully.');
  } finally {
    await client.end();
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
