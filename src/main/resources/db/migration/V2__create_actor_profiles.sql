-- Customer Profile

CREATE TABLE customer_profiles (

    user_id UUID PRIMARY KEY,

    default_lat DOUBLE PRECISION,

    default_lng DOUBLE PRECISION,

    CONSTRAINT fk_customer_user
        FOREIGN KEY (user_id)
        REFERENCES users(id),

    CONSTRAINT chk_customer_lat
        CHECK (default_lat BETWEEN -90 AND 90),

    CONSTRAINT chk_customer_lng
        CHECK (default_lng BETWEEN -180 AND 180),

    CONSTRAINT chk_customer_coordinates
        CHECK (
            (default_lat IS NULL AND default_lng IS NULL)
            OR
            (default_lat IS NOT NULL AND default_lng IS NOT NULL)
        )
);


-- Restaurant Profile

CREATE TABLE restaurant_profiles (

    user_id UUID PRIMARY KEY,

    lat DOUBLE PRECISION NOT NULL,

    lng DOUBLE PRECISION NOT NULL,

    default_prep_seconds INTEGER NOT NULL DEFAULT 600,

    accepting_orders BOOLEAN NOT NULL DEFAULT TRUE,

    auto_managed BOOLEAN NOT NULL DEFAULT FALSE,

    CONSTRAINT fk_restaurant_user
        FOREIGN KEY (user_id)
        REFERENCES users(id),

    CONSTRAINT chk_restaurant_lat
        CHECK (lat BETWEEN -90 AND 90),

    CONSTRAINT chk_restaurant_lng
        CHECK (lng BETWEEN -180 AND 180),

    CONSTRAINT chk_preparation_time
        CHECK (default_prep_seconds > 0)
);


-- Rider Profile

CREATE TABLE rider_profiles (

    user_id UUID PRIMARY KEY,

    capacity INTEGER NOT NULL DEFAULT 2,

    occupied_slots INTEGER NOT NULL DEFAULT 0,

    available BOOLEAN NOT NULL DEFAULT TRUE,

    CONSTRAINT fk_rider_user
        FOREIGN KEY (user_id)
        REFERENCES users(id),

    CONSTRAINT chk_rider_capacity
        CHECK (capacity > 0),

    CONSTRAINT chk_rider_occupied_slots
        CHECK (
            occupied_slots >= 0
            AND occupied_slots <= capacity
        )
);

CREATE INDEX idx_riders_available
    ON rider_profiles(available);