-- Tenancy: every business table carries tenant_id; all queries filter by it.

CREATE TABLE tenants (
    id          UUID PRIMARY KEY,
    name        VARCHAR(200) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE users (
    id             UUID PRIMARY KEY,
    tenant_id      UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    email          VARCHAR(320) NOT NULL UNIQUE,
    password_hash  VARCHAR(100) NOT NULL,
    role           VARCHAR(20)  NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_users_tenant ON users (tenant_id);

CREATE TABLE sites (
    id          UUID PRIMARY KEY,
    tenant_id   UUID          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    url         VARCHAR(2048) NOT NULL,
    host        VARCHAR(255)  NOT NULL,
    name        VARCHAR(200),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_sites_tenant_host UNIQUE (tenant_id, host)
);

CREATE TABLE crawl_jobs (
    id             UUID PRIMARY KEY,
    tenant_id      UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    site_id        UUID        NOT NULL REFERENCES sites (id) ON DELETE CASCADE,
    status         VARCHAR(20) NOT NULL,
    max_pages      INT         NOT NULL,
    pages_crawled  INT         NOT NULL DEFAULT 0,
    error          TEXT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_at     TIMESTAMPTZ,
    finished_at    TIMESTAMPTZ
);
CREATE INDEX idx_crawl_jobs_site ON crawl_jobs (tenant_id, site_id, created_at DESC);

CREATE TABLE pages (
    id                UUID PRIMARY KEY,
    tenant_id         UUID          NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    site_id           UUID          NOT NULL REFERENCES sites (id) ON DELETE CASCADE,
    crawl_job_id      UUID          NOT NULL REFERENCES crawl_jobs (id) ON DELETE CASCADE,
    url               VARCHAR(2048) NOT NULL,
    depth             INT           NOT NULL,
    status_code       INT,
    content_type      VARCHAR(200),
    title             TEXT,
    meta_description  TEXT,
    h1                TEXT,
    h1_count          INT,
    canonical         VARCHAR(2048),
    meta_robots       VARCHAR(200),
    indexable         BOOLEAN,
    word_count        INT,
    internal_links    INT,
    external_links    INT,
    has_json_ld       BOOLEAN,
    response_ms       INT,
    fetched_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_pages_crawl_url UNIQUE (crawl_job_id, url)
);
CREATE INDEX idx_pages_crawl ON pages (tenant_id, crawl_job_id);

-- Generic background job queue (Postgres-based, claimed with FOR UPDATE SKIP LOCKED).
CREATE TABLE jobs (
    id            BIGSERIAL PRIMARY KEY,
    type          VARCHAR(50)  NOT NULL,
    tenant_id     UUID         REFERENCES tenants (id) ON DELETE CASCADE,
    payload       JSONB        NOT NULL DEFAULT '{}'::jsonb,
    status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    attempts      INT          NOT NULL DEFAULT 0,
    max_attempts  INT          NOT NULL DEFAULT 3,
    run_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    locked_at     TIMESTAMPTZ,
    locked_by     VARCHAR(100),
    last_error    TEXT,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_jobs_pending ON jobs (run_at) WHERE status = 'PENDING';
CREATE INDEX idx_jobs_running ON jobs (locked_at) WHERE status = 'RUNNING';
