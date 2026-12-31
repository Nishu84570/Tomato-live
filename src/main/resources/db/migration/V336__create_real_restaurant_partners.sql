CREATE TABLE real_restaurant_applications (

    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    applicant_id UUID NOT NULL REFERENCES users(id),

    name VARCHAR(150) NOT NULL,
    city VARCHAR(100) NOT NULL,
    description VARCHAR(500) NOT NULL DEFAULT '',

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),

    restaurant_id UUID UNIQUE REFERENCES real_restaurants(id),
    reviewed_by UUID REFERENCES users(id),
    review_reason VARCHAR(300) NOT NULL DEFAULT '',

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_at TIMESTAMPTZ,

    CHECK (
        (
            status = 'PENDING'
            AND restaurant_id IS NULL
            AND reviewed_by IS NULL
            AND reviewed_at IS NULL
        )
        OR
        (
            status = 'APPROVED'
            AND restaurant_id IS NOT NULL
            AND reviewed_by IS NOT NULL
            AND reviewed_at IS NOT NULL
        )
        OR
        (
            status = 'REJECTED'
            AND restaurant_id IS NULL
            AND reviewed_by IS NOT NULL
            AND reviewed_at IS NOT NULL
            AND char_length(btrim(review_reason)) >= 3
        )
    )
);

CREATE UNIQUE INDEX idx_real_partner_active_application
ON real_restaurant_applications(applicant_id)
WHERE status IN ('PENDING', 'APPROVED');

CREATE INDEX idx_real_partner_review_queue
ON real_restaurant_applications(status, created_at, id);


CREATE TABLE real_restaurant_members (

    restaurant_id UUID NOT NULL REFERENCES real_restaurants(id),

    user_id UUID NOT NULL REFERENCES users(id),

    member_role VARCHAR(20) NOT NULL
        CHECK (member_role IN ('OWNER', 'STAFF')),

    active BOOLEAN NOT NULL DEFAULT TRUE,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (restaurant_id, user_id)
);

CREATE INDEX idx_real_partner_membership
ON real_restaurant_members(user_id, restaurant_id)
WHERE active = TRUE;
