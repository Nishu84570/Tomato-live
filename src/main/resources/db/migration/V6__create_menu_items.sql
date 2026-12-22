CREATE TABLE menu_items (

    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    restaurant_id UUID NOT NULL
        REFERENCES restaurant_profiles(user_id),

    food_key VARCHAR(100) NOT NULL,

    name VARCHAR(150) NOT NULL,

    description VARCHAR(1000),

    category VARCHAR(80) NOT NULL,

    price NUMERIC(12, 2) NOT NULL
        CHECK (price > 0),

    preparation_seconds INTEGER NOT NULL DEFAULT 600
        CHECK (preparation_seconds BETWEEN 5 AND 7200),

    vegetarian BOOLEAN NOT NULL DEFAULT FALSE,

    available BOOLEAN NOT NULL DEFAULT TRUE,

    image_url VARCHAR(1000),

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT uk_restaurant_food
        UNIQUE (restaurant_id, food_key)
);


CREATE INDEX idx_menu_restaurant
    ON menu_items(restaurant_id);


CREATE INDEX idx_menu_available_food
    ON menu_items(food_key, restaurant_id)
    WHERE available = TRUE;


CREATE INDEX idx_menu_category
    ON menu_items(category)
    WHERE available = TRUE;


CREATE INDEX idx_orders_kitchen_paid
    ON orders(created_at)
    WHERE auto_managed = TRUE
      AND status = 'PLACED'
      AND payment_status = 'SUCCEEDED';


CREATE INDEX idx_orders_kitchen_due
    ON orders(preparation_due_at)
    WHERE auto_managed = TRUE
      AND status = 'ACCEPTED';


CREATE INDEX idx_orders_kitchen_workload
    ON orders(restaurant_id)
    WHERE status = 'ACCEPTED';