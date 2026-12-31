CREATE TABLE real_delivery_partners (
    id UUID PRIMARY KEY,

    applicant_id UUID NOT NULL
        REFERENCES users(id),

    name VARCHAR(100) NOT NULL,
    city VARCHAR(100) NOT NULL,

    vehicle_type VARCHAR(20) NOT NULL
        CHECK (vehicle_type IN (
            'BICYCLE', 'MOTORCYCLE', 'SCOOTER'
        )),

    environment VARCHAR(10) NOT NULL DEFAULT 'TEST'
        CHECK (environment = 'TEST'),

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN (
            'PENDING', 'APPROVED', 'REJECTED'
        )),

    available_until TIMESTAMPTZ,

    reviewed_by UUID REFERENCES users(id),
    review_reason VARCHAR(300) NOT NULL DEFAULT '',
    reviewed_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),

    CONSTRAINT chk_real_rider_application_name
        CHECK (length(trim(name)) BETWEEN 2 AND 100),

    CONSTRAINT chk_real_rider_application_city
        CHECK (length(trim(city)) BETWEEN 2 AND 100),

    CONSTRAINT chk_real_rider_review_state
        CHECK (
            (status = 'PENDING'
                AND reviewed_by IS NULL
                AND reviewed_at IS NULL
                AND review_reason = '')
            OR
            (status IN ('APPROVED', 'REJECTED')
                AND reviewed_by IS NOT NULL
                AND reviewed_at IS NOT NULL)
        ),

    CONSTRAINT chk_real_rider_rejection_reason
        CHECK (
            status <> 'REJECTED'
            OR length(trim(review_reason)) >= 3
        ),

    CONSTRAINT chk_real_rider_availability
        CHECK (
            status = 'APPROVED'
            OR available_until IS NULL
        )
);

CREATE UNIQUE INDEX uq_real_rider_active_application
    ON real_delivery_partners(applicant_id)
    WHERE status IN ('PENDING', 'APPROVED');

CREATE INDEX idx_real_rider_review_queue
    ON real_delivery_partners(status, created_at, id);

CREATE INDEX idx_real_rider_applicant
    ON real_delivery_partners(applicant_id, created_at DESC);

CREATE INDEX idx_real_rider_dispatch_candidates
    ON real_delivery_partners(lower(city), available_until)
    WHERE status = 'APPROVED';