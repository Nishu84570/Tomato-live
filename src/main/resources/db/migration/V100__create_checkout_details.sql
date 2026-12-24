CREATE TABLE customer_checkout_details (

    order_id UUID PRIMARY KEY
        REFERENCES orders(id),

    address_line VARCHAR(300) NOT NULL,

    postal_code VARCHAR(6) NOT NULL
        CHECK (postal_code ~ '^[1-9][0-9]{5}$'),

    locality VARCHAR(150) NOT NULL,

    city VARCHAR(150) NOT NULL,

    state VARCHAR(150) NOT NULL,

    country VARCHAR(100) NOT NULL,

    payment_method VARCHAR(20) NOT NULL
        CHECK (
            payment_method IN ('UPI', 'CARD', 'WALLET')
        ),

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);