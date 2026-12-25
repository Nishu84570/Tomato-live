-- ==================================================
-- ADMIN MANAGEMENT
-- ==================================================

ALTER TABLE restaurant_profiles
ADD COLUMN IF NOT EXISTS admin_removed
BOOLEAN NOT NULL DEFAULT FALSE;


ALTER TABLE rider_profiles
ADD COLUMN IF NOT EXISTS admin_removed
BOOLEAN NOT NULL DEFAULT FALSE;


-- Support compressed, database-persisted food photos.

ALTER TABLE menu_items
ALTER COLUMN image_url TYPE TEXT;


-- ==================================================
-- PRESERVE RESTAURANT REMOVAL
-- ==================================================

CREATE FUNCTION enforce_removed_restaurant()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN

    IF NEW.admin_removed THEN

        NEW.accepting_orders := FALSE;

    END IF;

    RETURN NEW;

END;
$$;


CREATE TRIGGER trg_enforce_removed_restaurant

BEFORE INSERT OR UPDATE

ON restaurant_profiles

FOR EACH ROW

EXECUTE FUNCTION enforce_removed_restaurant();


-- ==================================================
-- PRESERVE RIDER REMOVAL
-- ==================================================

CREATE FUNCTION enforce_removed_rider()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN

    IF NEW.admin_removed THEN

        NEW.available := FALSE;

    END IF;

    RETURN NEW;

END;
$$;


CREATE TRIGGER trg_enforce_removed_rider

BEFORE INSERT OR UPDATE

ON rider_profiles

FOR EACH ROW

EXECUTE FUNCTION enforce_removed_rider();


-- ==================================================
-- PREVENT REMOVED RIDERS FROM RESTARTING SIMULATION
-- ==================================================

CREATE FUNCTION enforce_removed_rider_simulation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN

    IF EXISTS (

        SELECT 1

        FROM rider_profiles

        WHERE user_id = NEW.rider_id

          AND admin_removed = TRUE

    ) THEN

        NEW.enabled := FALSE;

    END IF;

    RETURN NEW;

END;
$$;


CREATE TRIGGER trg_enforce_removed_rider_simulation

BEFORE INSERT OR UPDATE

ON simulated_riders

FOR EACH ROW

EXECUTE FUNCTION enforce_removed_rider_simulation();


-- ==================================================
-- PREVENT ORDER CREATION DURING RESTAURANT REMOVAL
-- ==================================================

CREATE FUNCTION validate_managed_restaurant_order()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$

DECLARE

    restaurant_removed BOOLEAN;

BEGIN

    SELECT admin_removed

    INTO restaurant_removed

    FROM restaurant_profiles

    WHERE user_id = NEW.restaurant_id

    FOR SHARE;


    IF restaurant_removed IS TRUE THEN

        RAISE EXCEPTION

            'Restaurant is no longer available'

            USING ERRCODE = '23514';

    END IF;

    RETURN NEW;

END;
$$;


CREATE TRIGGER trg_validate_managed_restaurant_order

BEFORE INSERT

ON orders

FOR EACH ROW

EXECUTE FUNCTION validate_managed_restaurant_order();