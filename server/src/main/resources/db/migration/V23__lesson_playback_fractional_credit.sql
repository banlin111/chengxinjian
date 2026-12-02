-- A quarter microsecond of media time represents every supported speed exactly.
-- Only the last writer for this user's lesson may reuse its unfinished interval.
ALTER TABLE lesson_progress ADD COLUMN credit_playback_id VARCHAR(36);
ALTER TABLE lesson_progress ADD COLUMN credit_remainder_units INT NOT NULL DEFAULT 0;
ALTER TABLE lesson_playback ADD COLUMN credit_paused BOOLEAN NOT NULL DEFAULT FALSE;
