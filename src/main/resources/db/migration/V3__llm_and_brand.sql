-- Main text of each page (boilerplate removed, truncated) for LLM pipelines.
ALTER TABLE pages ADD COLUMN content_text TEXT;

-- Every LLM call, successful or not: the basis for cost tracking and budgets.
CREATE TABLE llm_calls (
    id              UUID PRIMARY KEY,
    tenant_id       UUID          REFERENCES tenants (id) ON DELETE CASCADE,
    purpose         VARCHAR(50)   NOT NULL,
    provider        VARCHAR(30)   NOT NULL,
    model           VARCHAR(100)  NOT NULL,
    prompt_version  VARCHAR(50),
    input_tokens    INT,
    output_tokens   INT,
    cost_usd        NUMERIC(12, 6),
    latency_ms      INT,
    status          VARCHAR(20)   NOT NULL,
    error           TEXT,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_llm_calls_tenant_time ON llm_calls (tenant_id, created_at);

CREATE TABLE brand_profiles (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    site_id         UUID         NOT NULL REFERENCES sites (id) ON DELETE CASCADE,
    version         INT          NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    source          VARCHAR(10)  NOT NULL,          -- AI or USER
    crawl_job_id    UUID         REFERENCES crawl_jobs (id) ON DELETE SET NULL,
    profile         JSONB,
    warnings        TEXT[]       NOT NULL DEFAULT '{}',
    prompt_version  VARCHAR(50),
    model           VARCHAR(100),
    error           TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_brand_profiles_version UNIQUE (site_id, version)
);
CREATE INDEX idx_brand_profiles_site ON brand_profiles (tenant_id, site_id, version DESC);
