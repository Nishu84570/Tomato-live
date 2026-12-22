ALTER TABLE orders

ADD COLUMN planned_preparation_seconds INTEGER

CHECK (
    planned_preparation_seconds BETWEEN 5 AND 8100
);


CREATE TABLE order_items (

    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    order_id UUID NOT NULL
        REFERENCES orders(id),

    menu_item_id UUID NOT NULL
        REFERENCES menu_items(id),

    food_key VARCHAR(100) NOT NULL,

    item_name VARCHAR(150) NOT NULL,

    quantity INTEGER NOT NULL
        CHECK (quantity BETWEEN 1 AND 50),

    unit_price NUMERIC(12, 2) NOT NULL
        CHECK (unit_price > 0),

    subtotal NUMERIC(14, 2) NOT NULL
        CHECK (subtotal = unit_price * quantity),

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT uk_order_menu_item
        UNIQUE (order_id, menu_item_id)
);


CREATE INDEX idx_order_items_order
    ON order_items(order_id);