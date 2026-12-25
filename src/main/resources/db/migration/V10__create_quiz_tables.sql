CREATE TABLE quiz_sets (

    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    quiz_day DATE NOT NULL,

    difficulty VARCHAR(20) NOT NULL
        CHECK (
            difficulty IN ('EASY', 'MEDIUM', 'HARD')
        ),

    source VARCHAR(30) NOT NULL
        CHECK (
            source IN ('GEMINI', 'LOCAL_FALLBACK')
        ),

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT uk_daily_quiz_difficulty
        UNIQUE (quiz_day, difficulty),

    CONSTRAINT uk_quiz_set_day
        UNIQUE (id, quiz_day)

);


CREATE TABLE quiz_questions (

    id UUID PRIMARY KEY,

    quiz_id UUID NOT NULL
        REFERENCES quiz_sets(id),

    position INTEGER NOT NULL
        CHECK (position BETWEEN 1 AND 5),

    question VARCHAR(1000) NOT NULL,

    option_a VARCHAR(500) NOT NULL,

    option_b VARCHAR(500) NOT NULL,

    option_c VARCHAR(500) NOT NULL,

    option_d VARCHAR(500) NOT NULL,

    correct_index INTEGER NOT NULL
        CHECK (correct_index BETWEEN 0 AND 3),

    CONSTRAINT uk_quiz_question_position
        UNIQUE (quiz_id, position)

);


CREATE TABLE quiz_attempts (

    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    customer_id UUID NOT NULL
        REFERENCES users(id),

    quiz_id UUID NOT NULL,

    reward_day DATE NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'OPEN'
        CHECK (
            status IN ('OPEN', 'SUBMITTED')
        ),

    started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    expires_at TIMESTAMPTZ NOT NULL
        DEFAULT (NOW() + INTERVAL '10 minutes'),

    submitted_at TIMESTAMPTZ,

    score INTEGER
        CHECK (score BETWEEN 0 AND 5),

    reward_amount NUMERIC(12, 2)
        CHECK (reward_amount >= 0),

    CONSTRAINT fk_attempt_quiz_day

        FOREIGN KEY (quiz_id, reward_day)

        REFERENCES quiz_sets(id, quiz_day),

    CONSTRAINT uk_customer_daily_attempt

        UNIQUE (customer_id, reward_day),

    CONSTRAINT chk_attempt_result

        CHECK (

            (
                status = 'OPEN'
                AND submitted_at IS NULL
                AND score IS NULL
                AND reward_amount IS NULL
            )

            OR

            (
                status = 'SUBMITTED'
                AND submitted_at IS NOT NULL
                AND score IS NOT NULL
                AND reward_amount IS NOT NULL
            )
        )

);


CREATE INDEX idx_quiz_attempt_customer

    ON quiz_attempts(customer_id, reward_day DESC);