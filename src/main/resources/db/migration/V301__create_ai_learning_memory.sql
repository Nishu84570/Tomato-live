CREATE TABLE IF NOT EXISTS ai_learning_memory (

    customer_id UUID PRIMARY KEY

        REFERENCES users(id)

        ON DELETE CASCADE,


    preferred_language VARCHAR(20)

        NOT NULL DEFAULT 'AUTO',


    explanation_style VARCHAR(30)

        NOT NULL DEFAULT 'AUTO',


    feedback_count INTEGER

        NOT NULL DEFAULT 0

        CHECK (feedback_count >= 0),


    created_at TIMESTAMPTZ

        NOT NULL DEFAULT clock_timestamp(),


    updated_at TIMESTAMPTZ

        NOT NULL DEFAULT clock_timestamp(),


    CONSTRAINT chk_ai_memory_language

        CHECK (

            preferred_language IN (

                'AUTO',

                'ENGLISH',

                'HINDI',

                'HINGLISH'

            )
        ),


    CONSTRAINT chk_ai_memory_style

        CHECK (

            explanation_style IN (

                'AUTO',

                'SIMPLE',

                'DETAILED',

                'SHORT',

                'ALTERNATIVE'

            )
        )
);