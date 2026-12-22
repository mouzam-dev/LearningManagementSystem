-- Camera clips of lessons are sent only when a parent turns this on. They are kept beside the voice recordings,
-- as NNN.mp4, for VIDEO_DAYS (src/recordings.ts).
ALTER TABLE families ADD COLUMN videos INTEGER NOT NULL DEFAULT 0;
CREATE INDEX recordings_created ON recordings (created_at);
