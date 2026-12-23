CREATE TABLE notifications (

    id UUID PRIMARY KEY
        DEFAULT gen_random_uuid(),

    recipient_id UUID NOT NULL
        REFERENCES users(id),

    notification_type VARCHAR(50) NOT NULL,

    title VARCHAR(150) NOT NULL,

    message VARCHAR(1000) NOT NULL,

    order_id UUID
        REFERENCES orders(id),

    event_key VARCHAR(200) NOT NULL,

    read_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT clock_timestamp(),

    CONSTRAINT uk_notification_event

        UNIQUE (
            recipient_id,
            event_key
        )
);


CREATE INDEX idx_notification_recipient_history

    ON notifications (

        recipient_id,

        created_at DESC,

        id DESC
    );


CREATE INDEX idx_notification_unread

    ON notifications (

        recipient_id,

        created_at DESC
    )

    WHERE read_at IS NULL;


CREATE INDEX idx_notification_order

    ON notifications(order_id)

    WHERE order_id IS NOT NULL;