CREATE TABLE quiz_review_answers (

    attempt_id UUID NOT NULL
        REFERENCES quiz_attempts(id)
        ON DELETE CASCADE,

    question_id UUID NOT NULL
        REFERENCES quiz_questions(id),

    selected_index INTEGER,

    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_quiz_review_answers
        PRIMARY KEY (attempt_id, question_id),

    CONSTRAINT chk_quiz_review_selected_index
        CHECK (
            selected_index IS NULL
            OR selected_index BETWEEN 0 AND 3
        )

);