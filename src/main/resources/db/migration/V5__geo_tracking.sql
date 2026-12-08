ALTER TABLE sites
    ADD COLUMN geo_enabled BOOLEAN NOT NULL DEFAULT false,   -- weekly automatic runs
    ADD COLUMN geo_samples INT     NOT NULL DEFAULT 3;       -- answers per prompt per engine

-- Questions real customers ask AI assistants.
CREATE TABLE geo_prompts (
    id          UUID PRIMARY KEY,
    tenant_id   UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    site_id     UUID         NOT NULL REFERENCES sites (id) ON DELETE CASCADE,
    text        VARCHAR(500) NOT NULL,
    intent      VARCHAR(100),
    source      VARCHAR(10)  NOT NULL,                       -- USER | AI
    active      BOOLEAN      NOT NULL DEFAULT true,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_geo_prompts_site ON geo_prompts (tenant_id, site_id);

-- The customer's own brand and its competitors, with the names an answer may use.
CREATE TABLE geo_brands (
    id          UUID PRIMARY KEY,
    tenant_id   UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    site_id     UUID         NOT NULL REFERENCES sites (id) ON DELETE CASCADE,
    name        VARCHAR(200) NOT NULL,
    aliases     TEXT[]       NOT NULL DEFAULT '{}',
    domain      VARCHAR(255),
    is_own      BOOLEAN      NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_geo_brands_own ON geo_brands (site_id) WHERE is_own;

CREATE TABLE geo_runs (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    site_id         UUID         NOT NULL REFERENCES sites (id) ON DELETE CASCADE,
    status          VARCHAR(20)  NOT NULL,                   -- QUEUED | RUNNING | COMPLETED | PARTIAL | FAILED
    trigger         VARCHAR(20)  NOT NULL,                   -- MANUAL | SCHEDULE
    engines         TEXT[]       NOT NULL,
    samples         INT          NOT NULL,
    planned_answers INT          NOT NULL,
    answers         INT          NOT NULL DEFAULT 0,
    failed_answers  INT          NOT NULL DEFAULT 0,
    mention_rate    NUMERIC(5, 4),
    share_of_voice  NUMERIC(5, 4),
    avg_position    NUMERIC(6, 2),
    summary         JSONB,
    error           TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    finished_at     TIMESTAMPTZ
);
CREATE INDEX idx_geo_runs_site ON geo_runs (tenant_id, site_id, created_at DESC);

-- One answer of one engine to one prompt; raw text kept so results can be re-analyzed later.
CREATE TABLE geo_answers (
    id            UUID PRIMARY KEY,
    run_id        UUID         NOT NULL REFERENCES geo_runs (id) ON DELETE CASCADE,
    tenant_id     UUID         NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    prompt_id     UUID         REFERENCES geo_prompts (id) ON DELETE SET NULL,
    prompt_text   VARCHAR(500) NOT NULL,
    engine        VARCHAR(30)  NOT NULL,
    model         VARCHAR(100),
    sample_no     INT          NOT NULL,
    answer_text   TEXT         NOT NULL,
    mentions      JSONB        NOT NULL,                     -- [{brandId, name, own, position}]
    own_position  INT,                                       -- null when not mentioned
    cited_urls    TEXT[]       NOT NULL DEFAULT '{}',
    own_cited     BOOLEAN      NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_geo_answer_slot UNIQUE (run_id, prompt_id, engine, sample_no)
);
CREATE INDEX idx_geo_answers_run ON geo_answers (run_id);
