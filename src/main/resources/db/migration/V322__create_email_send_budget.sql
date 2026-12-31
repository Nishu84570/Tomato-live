CREATE TABLE email_send_budget (
    id SMALLINT PRIMARY KEY CHECK (id = 1),

    reservations TIMESTAMPTZ[] NOT NULL
        DEFAULT ARRAY[]::TIMESTAMPTZ[]
);

INSERT INTO email_send_budget (id)
VALUES (1)
ON CONFLICT (id) DO NOTHING;