-- ==========================================
-- AI CONVERSATIONS
-- ==========================================

CREATE TABLE ai_chat_conversations (

    id UUID PRIMARY KEY
        DEFAULT gen_random_uuid(),

    customer_id UUID NOT NULL
        REFERENCES users(id)
        ON DELETE CASCADE,

    title VARCHAR(150) NOT NULL
        DEFAULT 'New chat',

    active_turn UUID,

    active_until TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT clock_timestamp(),

    updated_at TIMESTAMPTZ NOT NULL
        DEFAULT clock_timestamp()

);


CREATE INDEX idx_ai_chat_customer_history

ON ai_chat_conversations (

    customer_id,

    updated_at DESC,

    id DESC

);


-- ==========================================
-- AI CHAT MESSAGES
-- ==========================================

CREATE TABLE ai_chat_messages (

    id BIGSERIAL PRIMARY KEY,

    conversation_id UUID NOT NULL

        REFERENCES ai_chat_conversations(id)

        ON DELETE CASCADE,


    role VARCHAR(20) NOT NULL

        CHECK (

            role IN (

                'user',

                'assistant'

            )
        ),


    content TEXT NOT NULL,


    source VARCHAR(40),

    topic VARCHAR(40),


    order_id UUID,

    attempt_id UUID,

    question_number INTEGER,


    created_at TIMESTAMPTZ NOT NULL

        DEFAULT clock_timestamp()

);


CREATE INDEX idx_ai_chat_messages_history

ON ai_chat_messages (

    conversation_id,

    id DESC

);