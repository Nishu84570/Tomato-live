-- Preserve legacy quiz history while introducing
-- the new 25-question daily reward system.

ALTER TABLE quiz_sets
    ADD COLUMN quiz_version SMALLINT NOT NULL DEFAULT 1;

ALTER TABLE quiz_sets
    ALTER COLUMN quiz_version SET DEFAULT 2;

ALTER TABLE quiz_sets
    ADD CONSTRAINT chk_quiz_version
    CHECK (quiz_version IN (1, 2));


-- One question set per difficulty per day and version.

ALTER TABLE quiz_sets
    DROP CONSTRAINT uk_daily_quiz_difficulty;

ALTER TABLE quiz_sets
    ADD CONSTRAINT uk_daily_quiz_version_difficulty
    UNIQUE (quiz_day, difficulty, quiz_version);


-- Support the verified local question generator.

ALTER TABLE quiz_sets
    DROP CONSTRAINT quiz_sets_source_check;

ALTER TABLE quiz_sets
    ADD CONSTRAINT quiz_sets_source_check
    CHECK (
        source IN (
            'GEMINI',
            'LOCAL_FALLBACK',
            'LOCAL_VERIFIED'
        )
    );


-- Increase question count from 5 to 25.

ALTER TABLE quiz_questions
    DROP CONSTRAINT quiz_questions_position_check;

ALTER TABLE quiz_questions
    ADD CONSTRAINT quiz_questions_position_check
    CHECK (position BETWEEN 1 AND 25);


-- One attempt per customer per quiz set.
-- Each difficulty has its own daily quiz set.

ALTER TABLE quiz_attempts
    DROP CONSTRAINT uk_customer_daily_attempt;

ALTER TABLE quiz_attempts
    ADD CONSTRAINT uk_customer_quiz_attempt
    UNIQUE (customer_id, quiz_id);


-- Increase the maximum possible score.

ALTER TABLE quiz_attempts
    DROP CONSTRAINT quiz_attempts_score_check;

ALTER TABLE quiz_attempts
    ADD CONSTRAINT quiz_attempts_score_check
    CHECK (score BETWEEN 0 AND 25);


-- The application now calculates expiry based on difficulty.

ALTER TABLE quiz_attempts
    ALTER COLUMN expires_at DROP DEFAULT;


-- Efficient daily quiz and previous-question lookup.

CREATE INDEX idx_quiz_sets_daily_version
    ON quiz_sets (
        quiz_version,
        difficulty,
        quiz_day DESC
    );

CREATE INDEX idx_quiz_attempts_daily_status
    ON quiz_attempts (
        customer_id,
        reward_day DESC,
        status
    );