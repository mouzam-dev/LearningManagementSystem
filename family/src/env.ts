export interface Env {
  DB: D1Database;
  RECORDINGS?: R2Bucket;
  EXPORTS?: R2Bucket;
  JOBS?: Queue<Job>;
  EMAIL?: SendEmail;

  ENVIRONMENT: string;
  APPLE_BUNDLE_ID: string;
  GOOGLE_CLIENT_IDS: string;
  EMAIL_FROM: string;
  /** The name shown beside that address. */
  EMAIL_FROM_NAME?: string;
  SIZE_ALERT_BYTES: string;
  EXPORT_KEEP_DAYS: string;

  APNS_KEY?: string;
  APNS_KEY_ID?: string;
  APNS_TEAM_ID?: string;
  /** The whole JSON key of a Firebase service account, for notifications on Android. */
  FCM_SERVICE_ACCOUNT?: string;
  ADMIN_TOKEN?: string;
  ALERT_WEBHOOK?: string;

  /** Tests only: the keys that sign Apple and Google tokens, and hosts standing in for Apple's and Google's push services. */
  TEST_JWKS?: string;
  TEST_APNS_ORIGIN?: string;
  TEST_FCM_ORIGIN?: string;
}

/** Work done after the request that caused it. */
export type Job =
  | { type: "attempt"; familyId: string; childId: string; attemptId: string; actor: string }
  | { type: "comment"; familyId: string; childId: string; commentId: string }
  | { type: "refresh"; familyId: string; childId: string | null; actor: string }
  | { type: "weekly"; familyId: string; at: string }
  | { type: "purge"; prefix: string };
