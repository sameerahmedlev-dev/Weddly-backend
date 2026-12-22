-- Weddly V4: Invitation-Link-Based Guest Self-Registration & Mobile OTP Verification

ALTER TABLE users
    ALTER COLUMN email DROP NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_users_phone_active
    ON users (phone)
    WHERE phone IS NOT NULL AND deleted_at IS NULL;

ALTER TABLE wedding_events
    ADD COLUMN invitation_access_mode VARCHAR(32) NOT NULL DEFAULT 'OPEN'
        CHECK (invitation_access_mode IN ('OPEN', 'APPROVAL_REQUIRED', 'INVITATION_CODE')),
    ADD COLUMN registration_status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE'
        CHECK (registration_status IN ('ACTIVE', 'PAUSED', 'DISABLED')),
    ADD COLUMN public_invite_token VARCHAR(128) UNIQUE,
    ADD COLUMN public_invite_token_hash VARCHAR(128) UNIQUE,
    ADD COLUMN public_invite_expires_at TIMESTAMPTZ;

ALTER TABLE event_members
    ALTER COLUMN guest_email DROP NOT NULL;

ALTER TABLE event_members
    ADD COLUMN approval_status VARCHAR(24) NOT NULL DEFAULT 'APPROVED'
        CHECK (approval_status IN ('PENDING_APPROVAL', 'APPROVED', 'REJECTED')),
    ADD COLUMN mobile_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN registered_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

CREATE UNIQUE INDEX IF NOT EXISTS uq_event_member_phone
    ON event_members (event_id, guest_phone)
    WHERE guest_phone IS NOT NULL AND revoked_at IS NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_event_member_user
    ON event_members (event_id, user_id)
    WHERE user_id IS NOT NULL AND revoked_at IS NULL;

CREATE TABLE otp_verifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id UUID NOT NULL REFERENCES wedding_events(id) ON DELETE CASCADE,
    phone VARCHAR(30) NOT NULL,
    otp_hash VARCHAR(128) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 5,
    expires_at TIMESTAMPTZ NOT NULL,
    verified_at TIMESTAMPTZ,
    idempotency_key VARCHAR(100) UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_otp_phone_event_created ON otp_verifications (phone, event_id, created_at DESC);
