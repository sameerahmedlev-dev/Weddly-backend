-- Weddly V3: Incomplete Group Gift Handling, Alternative Gift Consent, & Refunds

ALTER TABLE gift_pools
    DROP CONSTRAINT IF EXISTS gift_pools_status_check;

ALTER TABLE gift_pools
    ADD CONSTRAINT gift_pools_status_check
        CHECK (status IN (
            'OPEN',
            'FULLY_FUNDED',
            'FUNDING_INCOMPLETE',
            'DEADLINE_EXTENDED',
            'ALTERNATIVE_GIFT_PENDING',
            'REFUND_PROCESSING',
            'CANCELLED',
            'COMPLETED'
        ));

ALTER TABLE gift_pools
    ADD COLUMN alternative_gift_id UUID REFERENCES gifts(id),
    ADD COLUMN organizer_top_up_amount NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (organizer_top_up_amount >= 0);

DROP INDEX IF EXISTS uq_active_pool_per_gift;
CREATE UNIQUE INDEX uq_active_pool_per_gift
    ON gift_pools (gift_id)
    WHERE status IN (
        'OPEN',
        'FULLY_FUNDED',
        'FUNDING_INCOMPLETE',
        'DEADLINE_EXTENDED',
        'ALTERNATIVE_GIFT_PENDING',
        'REFUND_PROCESSING'
    );

ALTER TABLE gift_contributions
    ADD COLUMN reallocation_consent_status VARCHAR(24) NOT NULL DEFAULT 'NONE'
        CHECK (reallocation_consent_status IN ('NONE', 'PENDING', 'CONSENTED', 'DECLINED'));

CREATE TABLE pool_refunds (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    pool_id UUID NOT NULL REFERENCES gift_pools(id) ON DELETE CASCADE,
    contribution_id UUID NOT NULL UNIQUE REFERENCES gift_contributions(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id),
    refundable_amount NUMERIC(12, 2) NOT NULL CHECK (refundable_amount > 0),
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED')),
    provider_refund_id VARCHAR(120),
    failure_reason TEXT,
    idempotency_key VARCHAR(100) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_pool_refunds_pool_status ON pool_refunds (pool_id, status);
