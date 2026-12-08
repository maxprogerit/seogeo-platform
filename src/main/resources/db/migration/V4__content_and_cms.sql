-- How generated content is reviewed and published, per site.
ALTER TABLE sites
    ADD COLUMN review_mode        VARCHAR(20) NOT NULL DEFAULT 'APPROVE_ALL', -- APPROVE_ALL | SPOT_CHECK | AUTOPILOT
    ADD COLUMN spot_check_percent INT         NOT NULL DEFAULT 20,
    ADD COLUMN publish_status     VARCHAR(10) NOT NULL DEFAULT 'DRAFT';       -- DRAFT | LIVE

CREATE TABLE content_items (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    site_id             UUID          NOT NULL REFERENCES sites (id) ON DELETE CASCADE,
    type                VARCHAR(20)   NOT NULL,            -- NEW_PAGE | OPTIMIZE_PAGE
    target_keyword      VARCHAR(200)  NOT NULL,
    secondary_keywords  TEXT[]        NOT NULL DEFAULT '{}',
    target_url          VARCHAR(2048),                     -- existing page for OPTIMIZE_PAGE
    brief               TEXT,
    status              VARCHAR(20)   NOT NULL,
    current_version     INT           NOT NULL DEFAULT 0,
    brand_profile_id    UUID          REFERENCES brand_profiles (id) ON DELETE SET NULL,
    pending_feedback    TEXT,                              -- reviewer instructions for the next AI version
    review_note         TEXT,
    remote_post_id      BIGINT,
    published_url       VARCHAR(2048),
    published_at        TIMESTAMPTZ,
    error               TEXT,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_content_items_site ON content_items (tenant_id, site_id, created_at DESC);

CREATE TABLE content_versions (
    id                  UUID PRIMARY KEY,
    content_item_id     UUID         NOT NULL REFERENCES content_items (id) ON DELETE CASCADE,
    tenant_id           UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    version             INT          NOT NULL,
    source              VARCHAR(10)  NOT NULL,             -- AI | USER
    draft               JSONB        NOT NULL,
    quality             JSONB        NOT NULL,             -- checks, review, score
    quality_score       INT          NOT NULL,
    hard_checks_passed  BOOLEAN      NOT NULL,
    model               VARCHAR(100),
    prompt_version      VARCHAR(50),
    llm_calls           INT          NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_content_versions UNIQUE (content_item_id, version)
);

CREATE TABLE cms_connections (
    id                UUID PRIMARY KEY,
    tenant_id         UUID          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    site_id           UUID          NOT NULL UNIQUE REFERENCES sites (id) ON DELETE CASCADE,
    type              VARCHAR(20)   NOT NULL,              -- WORDPRESS
    base_url          VARCHAR(2048) NOT NULL,
    username          VARCHAR(200)  NOT NULL,
    secret_encrypted  TEXT          NOT NULL,              -- AES-GCM, never returned by the API
    verified_at       TIMESTAMPTZ,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now()
);
