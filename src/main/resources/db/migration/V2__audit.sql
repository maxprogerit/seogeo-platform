-- Extra on-page facts collected by the crawler for the audit engine.
ALTER TABLE pages
    ADD COLUMN html_lang           VARCHAR(35),
    ADD COLUMN has_viewport        BOOLEAN,
    ADD COLUMN h2_count            INT,
    ADD COLUMN image_count         INT,
    ADD COLUMN images_missing_alt  INT,
    ADD COLUMN schema_types        TEXT[],
    ADD COLUMN outlinks            TEXT[];   -- normalized internal URLs this page links to

CREATE TABLE audits (
    id              UUID PRIMARY KEY,
    tenant_id       UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    site_id         UUID        NOT NULL REFERENCES sites (id) ON DELETE CASCADE,
    crawl_job_id    UUID        NOT NULL REFERENCES crawl_jobs (id) ON DELETE CASCADE,
    status          VARCHAR(20) NOT NULL,
    score           INT,
    technical_score INT,
    on_page_score   INT,
    ai_score        INT,
    pages_analyzed  INT,
    error           TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at    TIMESTAMPTZ
);
CREATE INDEX idx_audits_site ON audits (tenant_id, site_id, created_at DESC);

CREATE TABLE audit_issues (
    id              UUID PRIMARY KEY,
    audit_id        UUID        NOT NULL REFERENCES audits (id) ON DELETE CASCADE,
    tenant_id       UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    code            VARCHAR(60) NOT NULL,
    category        VARCHAR(20) NOT NULL,
    severity        VARCHAR(20) NOT NULL,
    affected_count  INT         NOT NULL,
    sample_urls     TEXT[]      NOT NULL DEFAULT '{}',
    detail          TEXT
);
CREATE INDEX idx_audit_issues_audit ON audit_issues (audit_id);
