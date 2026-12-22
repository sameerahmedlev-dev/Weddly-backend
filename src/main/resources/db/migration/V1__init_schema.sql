-- Weddly PostgreSQL Normalized Schema (Flyway V1)

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Users & Roles
CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name VARCHAR(120) NOT NULL,
    email VARCHAR(180) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    phone VARCHAR(30),
    city VARCHAR(100),
    bio TEXT,
    avatar_url TEXT,
    email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    push_notifications_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    email_updates_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE user_roles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL CHECK (role IN ('COUPLE', 'ORGANIZER', 'GUEST', 'ADMIN')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_user_role UNIQUE (user_id, role)
);

CREATE TABLE refresh_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    replaced_by_token_hash VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE verification_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    token_type VARCHAR(32) NOT NULL CHECK (token_type IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET')),
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 2. Wedding Events & Members
CREATE TABLE wedding_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_user_id UUID NOT NULL REFERENCES users(id),
    title VARCHAR(180) NOT NULL,
    partner_one VARCHAR(80) NOT NULL,
    partner_two VARCHAR(80) NOT NULL,
    event_date TIMESTAMPTZ NOT NULL,
    venue VARCHAR(200) NOT NULL,
    city VARCHAR(120) NOT NULL,
    welcome_note TEXT,
    cover_image_url TEXT,
    invite_code VARCHAR(40) NOT NULL UNIQUE,
    registry_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    reservation_expiry_hours INT NOT NULL DEFAULT 48 CHECK (reservation_expiry_hours IN (24, 48)),
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE event_members (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id UUID NOT NULL REFERENCES wedding_events(id) ON DELETE CASCADE,
    user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    guest_name VARCHAR(120) NOT NULL,
    guest_email VARCHAR(180) NOT NULL,
    guest_phone VARCHAR(30),
    member_role VARCHAR(32) NOT NULL CHECK (member_role IN ('COUPLE_HOST', 'ORGANIZER', 'GUEST')),
    side VARCHAR(24) NOT NULL DEFAULT 'FRIENDS' CHECK (side IN ('BRIDE', 'GROOM', 'FRIENDS')),
    rsvp_status VARCHAR(24) NOT NULL DEFAULT 'PENDING' CHECK (rsvp_status IN ('CONFIRMED', 'PENDING', 'DECLINED')),
    group_label VARCHAR(80),
    plus_ones INT NOT NULL DEFAULT 0 CHECK (plus_ones >= 0),
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_event_member_email UNIQUE (event_id, guest_email)
);

CREATE TABLE guest_invitations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id UUID NOT NULL REFERENCES wedding_events(id) ON DELETE CASCADE,
    created_by_user_id UUID NOT NULL REFERENCES users(id),
    invitee_email VARCHAR(180),
    invitee_name VARCHAR(120),
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ACCEPTED', 'REVOKED', 'EXPIRED')),
    expires_at TIMESTAMPTZ NOT NULL,
    accepted_by_user_id UUID REFERENCES users(id),
    accepted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 3. Gifts (with optimistic locking version & state machine)
CREATE TABLE gifts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id UUID NOT NULL REFERENCES wedding_events(id) ON DELETE CASCADE,
    created_by_user_id UUID NOT NULL REFERENCES users(id),
    title VARCHAR(200) NOT NULL,
    description TEXT,
    price NUMERIC(12, 2) NOT NULL CHECK (price > 0),
    category VARCHAR(40) NOT NULL,
    priority VARCHAR(32) NOT NULL DEFAULT 'PREFERRED',
    status VARCHAR(32) NOT NULL DEFAULT 'AVAILABLE'
        CHECK (status IN ('AVAILABLE', 'RESERVED', 'POOL_OPEN', 'FULLY_FUNDED', 'PURCHASED', 'UNAVAILABLE')),
    gifting_method VARCHAR(32) NOT NULL DEFAULT 'NONE'
        CHECK (gifting_method IN ('NONE', 'INDIVIDUAL_RESERVATION', 'GROUP_POOL')),
    store_name VARCHAR(120),
    product_url TEXT,
    image_urls TEXT[] NOT NULL DEFAULT '{}',
    quantity_needed INT NOT NULL DEFAULT 1 CHECK (quantity_needed >= 1),
    is_url_imported BOOLEAN NOT NULL DEFAULT FALSE,
    notes TEXT,
    version BIGINT NOT NULL DEFAULT 0,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 4. Gift Reservations (at most ONE active reservation per gift)
CREATE TABLE gift_reservations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    gift_id UUID NOT NULL REFERENCES gifts(id) ON DELETE CASCADE,
    event_id UUID NOT NULL REFERENCES wedding_events(id) ON DELETE CASCADE,
    guest_user_id UUID NOT NULL REFERENCES users(id),
    guest_name VARCHAR(120) NOT NULL,
    guest_email VARCHAR(180) NOT NULL,
    quantity INT NOT NULL DEFAULT 1 CHECK (quantity >= 1),
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'PURCHASED', 'EXPIRED', 'CANCELLED')),
    expiry_hours INT NOT NULL DEFAULT 48 CHECK (expiry_hours IN (24, 48)),
    expires_at TIMESTAMPTZ NOT NULL,
    purchased_at TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ,
    note TEXT,
    idempotency_key VARCHAR(100) UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_active_reservation_per_gift
    ON gift_reservations (gift_id)
    WHERE status = 'ACTIVE';

-- 5. Group Gift Pools (at most ONE active/funded pool per gift)
CREATE TABLE gift_pools (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    gift_id UUID NOT NULL REFERENCES gifts(id) ON DELETE CASCADE,
    event_id UUID NOT NULL REFERENCES wedding_events(id) ON DELETE CASCADE,
    organizer_user_id UUID NOT NULL REFERENCES users(id),
    organizer_name VARCHAR(120) NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    target_amount NUMERIC(12, 2) NOT NULL CHECK (target_amount > 0),
    collected_amount NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (collected_amount >= 0),
    split_mode VARCHAR(24) NOT NULL DEFAULT 'CUSTOM'
        CHECK (split_mode IN ('EQUAL', 'CUSTOM', 'ANY_AMOUNT')),
    planned_participants INT NOT NULL DEFAULT 4 CHECK (planned_participants >= 1),
    status VARCHAR(24) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'FULLY_FUNDED', 'PURCHASED', 'CANCELLED', 'UNAVAILABLE')),
    deadline TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    idempotency_key VARCHAR(100) UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_active_pool_per_gift
    ON gift_pools (gift_id)
    WHERE status IN ('OPEN', 'FULLY_FUNDED');

-- 6. Gift Contributions & Payment Transactions
CREATE TABLE gift_contributions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    pool_id UUID NOT NULL REFERENCES gift_pools(id) ON DELETE CASCADE,
    event_id UUID NOT NULL REFERENCES wedding_events(id) ON DELETE CASCADE,
    contributor_user_id UUID NOT NULL REFERENCES users(id),
    contributor_name VARCHAR(120) NOT NULL,
    contributor_email VARCHAR(180) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    split_type VARCHAR(24) NOT NULL CHECK (split_type IN ('EQUAL', 'CUSTOM', 'ANY_AMOUNT')),
    is_anonymous BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING_VERIFICATION'
        CHECK (status IN ('PENDING_VERIFICATION', 'VERIFIED', 'FAILED', 'CANCELLED', 'REFUND_PENDING', 'REFUNDED')),
    message TEXT,
    idempotency_key VARCHAR(100) UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE payment_transactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    contribution_id UUID NOT NULL REFERENCES gift_contributions(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id),
    provider VARCHAR(32) NOT NULL CHECK (provider IN ('UPI_MANUAL', 'RAZORPAY')),
    provider_order_id VARCHAR(120),
    provider_payment_id VARCHAR(120),
    provider_signature VARCHAR(255),
    webhook_event_id VARCHAR(120) UNIQUE,
    amount NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(8) NOT NULL DEFAULT 'INR',
    status VARCHAR(32) NOT NULL DEFAULT 'CREATED'
        CHECK (status IN ('CREATED', 'PENDING', 'VERIFIED', 'FAILED', 'REFUND_PENDING', 'REFUNDED')),
    upi_reference VARCHAR(120),
    idempotency_key VARCHAR(100) UNIQUE,
    verified_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 7. Notifications & Device Tokens
CREATE TABLE device_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    fcm_token VARCHAR(255) NOT NULL UNIQUE,
    platform VARCHAR(20) NOT NULL CHECK (platform IN ('ANDROID', 'IOS', 'WEB')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    event_id UUID REFERENCES wedding_events(id) ON DELETE CASCADE,
    title VARCHAR(180) NOT NULL,
    body TEXT NOT NULL,
    type VARCHAR(32) NOT NULL,
    target_route VARCHAR(200),
    dedup_key VARCHAR(140) UNIQUE,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 8. Audit Logs
CREATE TABLE audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    event_id UUID REFERENCES wedding_events(id) ON DELETE SET NULL,
    action VARCHAR(64) NOT NULL,
    entity_type VARCHAR(64) NOT NULL,
    entity_id UUID,
    details JSONB,
    ip_address VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Performance Indexes
CREATE INDEX idx_gifts_event_status ON gifts (event_id, status) WHERE deleted_at IS NULL;
CREATE INDEX idx_reservations_expires_active ON gift_reservations (expires_at) WHERE status = 'ACTIVE';
CREATE INDEX idx_contributions_pool_status ON gift_contributions (pool_id, status);
CREATE INDEX idx_notifications_user_unread ON notifications (user_id, is_read, created_at DESC);
CREATE INDEX idx_audit_logs_event_time ON audit_logs (event_id, created_at DESC);
