-- The family database. Plain SQL kept close to what Postgres also accepts, for stage 2 (issue #16):
-- text ids made on the devices, times as UTC text (ISO 8601 with milliseconds), JSON kept as text, no SQLite functions.
-- For Postgres: AUTOINCREMENT becomes GENERATED ALWAYS AS IDENTITY, and the ?N placeholders become $N.

-- Parents ---------------------------------------------------------------------------------------------------------

CREATE TABLE accounts (
  id TEXT PRIMARY KEY,
  email TEXT,                               -- lower case; NULL when Apple hides it
  name TEXT,
  notify_lessons INTEGER NOT NULL DEFAULT 1, -- an alert when a child finishes a lesson
  notify_weekly INTEGER NOT NULL DEFAULT 1,  -- the weekly summary
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
CREATE UNIQUE INDEX accounts_email ON accounts (email);

-- One row for each way an account signs in: apple, google or email.
CREATE TABLE identities (
  provider TEXT NOT NULL,
  subject TEXT NOT NULL,
  account_id TEXT NOT NULL,
  created_at TEXT NOT NULL,
  PRIMARY KEY (provider, subject)
);
CREATE INDEX identities_account ON identities (account_id);

-- A parent signed in on one device. Only a hash of the key is kept.
CREATE TABLE sessions (
  id TEXT PRIMARY KEY,
  account_id TEXT NOT NULL,
  token_hash TEXT NOT NULL,
  device_name TEXT,
  created_at TEXT NOT NULL,
  last_seen_at TEXT NOT NULL,
  expires_at TEXT NOT NULL
);
CREATE UNIQUE INDEX sessions_token ON sessions (token_hash);
CREATE INDEX sessions_account ON sessions (account_id);

-- A sign-in code sent by email, good for a few minutes and a few tries.
CREATE TABLE email_codes (
  email TEXT PRIMARY KEY,
  code_hash TEXT NOT NULL,
  tries INTEGER NOT NULL DEFAULT 0,
  expires_at TEXT NOT NULL,
  created_at TEXT NOT NULL
);

-- Families --------------------------------------------------------------------------------------------------------

CREATE TABLE families (
  id TEXT PRIMARY KEY,
  owner_id TEXT NOT NULL,
  consent_at TEXT,                          -- when a parent agreed to keep the children's results here
  consent_version TEXT,
  recordings INTEGER NOT NULL DEFAULT 0,    -- voice recordings are sent only when a parent turns this on
  time_zone TEXT,                           -- such as Asia/Karachi, for the weekly summary
  weekly_slot INTEGER,                      -- the hour of the week in UTC (0 is Sunday 00:00) the summary goes out
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
CREATE INDEX families_weekly ON families (weekly_slot);

-- An account is in one family, as its owner or as a second parent.
CREATE TABLE members (
  family_id TEXT NOT NULL,
  account_id TEXT NOT NULL,
  role TEXT NOT NULL,                       -- owner | parent
  created_at TEXT NOT NULL,
  PRIMARY KEY (family_id, account_id)
);
CREATE UNIQUE INDEX members_account ON members (account_id);

-- A one-time code that lets a second parent join.
CREATE TABLE invites (
  code_hash TEXT PRIMARY KEY,
  family_id TEXT NOT NULL,
  created_by TEXT NOT NULL,
  expires_at TEXT NOT NULL,
  created_at TEXT NOT NULL
);

CREATE TABLE children (
  id TEXT PRIMARY KEY,
  family_id TEXT NOT NULL,
  name TEXT NOT NULL,
  profile TEXT NOT NULL,                    -- JSON: name, age, relation, and where the child learns
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT
);
CREATE INDEX children_family ON children (family_id);

-- A child's iPhone or iPad. It holds a key for itself only, which a parent can cancel.
CREATE TABLE devices (
  id TEXT PRIMARY KEY,
  family_id TEXT NOT NULL,
  child_id TEXT NOT NULL,
  name TEXT NOT NULL,
  platform TEXT,
  key_hash TEXT NOT NULL,
  created_at TEXT NOT NULL,
  last_seen_at TEXT NOT NULL,
  revoked_at TEXT
);
CREATE UNIQUE INDEX devices_key ON devices (key_hash);
CREATE INDEX devices_family ON devices (family_id);

-- The one-time code behind "Connect a device": the QR code and the short code.
CREATE TABLE pairings (
  code_hash TEXT PRIMARY KEY,
  family_id TEXT NOT NULL,
  child_id TEXT NOT NULL,
  created_by TEXT NOT NULL,
  expires_at TEXT NOT NULL,
  created_at TEXT NOT NULL
);

-- Lessons and results ---------------------------------------------------------------------------------------------

CREATE TABLE lessons (
  id TEXT PRIMARY KEY,
  family_id TEXT NOT NULL,
  child_id TEXT NOT NULL,
  kind TEXT NOT NULL,                       -- qaida | nazra | hifz
  due_at TEXT,
  quick INTEGER NOT NULL DEFAULT 0,         -- a practice the child chose, not one of the parent's lessons
  plan TEXT NOT NULL,                       -- JSON: the lesson as the app keeps it, without its attempts
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT
);
CREATE INDEX lessons_child ON lessons (family_id, child_id);

-- One practice of a lesson. Never changed once written, so sending it twice cannot make two.
CREATE TABLE attempts (
  id TEXT PRIMARY KEY,
  family_id TEXT NOT NULL,
  child_id TEXT NOT NULL,
  lesson_id TEXT NOT NULL,
  kind TEXT NOT NULL,
  part TEXT NOT NULL,                       -- full | missed
  practised_at TEXT NOT NULL,
  day TEXT NOT NULL,                        -- the child's own calendar day, YYYY-MM-DD
  seconds REAL NOT NULL,
  score REAL NOT NULL,                      -- 0 to 1
  passed INTEGER NOT NULL DEFAULT 0,        -- the lesson was passed with this attempt
  right_count INTEGER NOT NULL DEFAULT 0,
  total_count INTEGER NOT NULL DEFAULT 0,
  missed TEXT NOT NULL,                     -- JSON: the letters, words or ayat missed
  result TEXT NOT NULL,                     -- JSON: the attempt as the app keeps it
  actor TEXT NOT NULL,
  created_at TEXT NOT NULL,
  deleted_at TEXT
);
CREATE INDEX attempts_child_day ON attempts (child_id, day);
CREATE INDEX attempts_lesson ON attempts (lesson_id);
CREATE INDEX attempts_family ON attempts (family_id);

-- Where a child is in the Qaida or the Qur'an, and how their lessons were planned last.
CREATE TABLE tracks (
  id TEXT PRIMARY KEY,                      -- the child's id, a colon and the kind
  family_id TEXT NOT NULL,
  child_id TEXT NOT NULL,
  kind TEXT NOT NULL,
  track TEXT NOT NULL,                      -- JSON
  updated_at TEXT NOT NULL
);
CREATE INDEX tracks_child ON tracks (family_id, child_id);

-- A parent's comment on an attempt.
CREATE TABLE comments (
  id TEXT PRIMARY KEY,
  family_id TEXT NOT NULL,
  child_id TEXT NOT NULL,
  attempt_id TEXT NOT NULL,
  author_id TEXT NOT NULL,
  body TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT
);
CREATE INDEX comments_child ON comments (family_id, child_id);

-- A recording kept in R2, under families/<family>/<child>/<attempt>/<name>.
CREATE TABLE recordings (
  attempt_id TEXT NOT NULL,
  name TEXT NOT NULL,
  family_id TEXT NOT NULL,
  child_id TEXT NOT NULL,
  size INTEGER NOT NULL,
  created_at TEXT NOT NULL,
  PRIMARY KEY (attempt_id, name)
);
CREATE INDEX recordings_family ON recordings (family_id);

-- Every change, in order. Devices read it to catch up, and it is what stage 2 sends on to Supabase.
CREATE TABLE changes (
  seq INTEGER PRIMARY KEY AUTOINCREMENT,
  family_id TEXT NOT NULL,
  child_id TEXT NOT NULL,
  kind TEXT NOT NULL,                       -- child | lesson | attempt | track | comment
  record_id TEXT NOT NULL,
  op TEXT NOT NULL,                         -- put | delete
  actor TEXT NOT NULL,                      -- s:<session> or d:<device>, so a device is not sent its own changes
  at TEXT NOT NULL
);
CREATE INDEX changes_family ON changes (family_id, seq);

-- One row for each child, day and kind of practice, so parent screens never read the whole history.
CREATE TABLE daily (
  child_id TEXT NOT NULL,
  day TEXT NOT NULL,
  kind TEXT NOT NULL,
  family_id TEXT NOT NULL,
  attempts INTEGER NOT NULL,
  seconds REAL NOT NULL,
  score_sum REAL NOT NULL,
  passed INTEGER NOT NULL,
  updated_at TEXT NOT NULL,
  PRIMARY KEY (child_id, day, kind)
);
CREATE INDEX daily_family ON daily (family_id, day);

-- Running the service -----------------------------------------------------------------------------------------------

-- Where notifications go: a parent's session or a child's device.
CREATE TABLE push_tokens (
  token TEXT PRIMARY KEY,
  family_id TEXT NOT NULL,
  account_id TEXT,
  session_id TEXT,
  device_id TEXT,
  environment TEXT NOT NULL,                -- production | sandbox
  updated_at TEXT NOT NULL
);
CREATE INDEX push_tokens_family ON push_tokens (family_id);

CREATE TABLE rate_limits (
  name TEXT PRIMARY KEY,
  window_start TEXT NOT NULL,
  hits INTEGER NOT NULL
);

-- Families whose data was deleted, kept so that stage 2 deletes them from Supabase too. Nothing else about them stays.
CREATE TABLE erasures (
  id TEXT PRIMARY KEY,
  family_id TEXT NOT NULL,
  at TEXT NOT NULL
);

CREATE TABLE system_state (
  name TEXT PRIMARY KEY,
  value TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
