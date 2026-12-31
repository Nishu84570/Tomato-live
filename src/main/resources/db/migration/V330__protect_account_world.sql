CREATE FUNCTION tomato_prevent_account_world_change()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN

    IF NEW.account_world IS DISTINCT FROM OLD.account_world THEN

        RAISE EXCEPTION 'Account world cannot be changed'
            USING ERRCODE = '23514';

    END IF;

    RETURN NEW;

END;
$$;

CREATE TRIGGER trg_users_account_world_immutable
BEFORE UPDATE OF account_world
ON users
FOR EACH ROW
EXECUTE FUNCTION tomato_prevent_account_world_change();
