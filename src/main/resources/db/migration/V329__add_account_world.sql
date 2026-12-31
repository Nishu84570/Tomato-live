ALTER TABLE users
    ADD COLUMN account_world VARCHAR(16)
    NOT NULL DEFAULT 'VIRTUAL';

ALTER TABLE users
    ADD CONSTRAINT chk_users_account_world
    CHECK (account_world IN ('VIRTUAL', 'REAL'));
