# SEO + GEO Platform

A multi-tenant SaaS backend that helps small businesses get found in Google **and** recommended by AI assistants (ChatGPT, Claude, Gemini, Perplexity).

It crawls a business website, audits it for technical SEO and AI-readiness, builds a brand profile, generates and validates content with LLMs, publishes it to WordPress, and tracks how often AI assistants mention the brand.

> Status: **M1-M4 done.** Crawler, 34-rule SEO / AI-readiness audit, grounded LLM brand profile, and a content pipeline that writes, checks, reviews and publishes pages to WordPress, with per-tenant LLM cost control. 40 unit and integration tests.

## Stack

| Layer | Choice | Why |
|---|---|---|
| Runtime | Java 21, Spring Boot 4.1 | Virtual threads for I/O-heavy crawling and LLM calls |
| DB | PostgreSQL 16, Flyway | One store for data **and** the job queue |
| Auth | Spring Security, JWT (HS256) | Stateless API, tenant id carried in the token |
| Crawling | jsoup | HTML parsing with manual redirect handling |
| LLM | OpenAI Chat Completions, Structured Outputs | Strict JSON schema; provider behind an interface |
| Tests | JUnit 5, Testcontainers | Integration tests run against real Postgres |
| Local env | Docker Compose | Postgres + WordPress as the publishing target |

## Architecture

Modular monolith: one deployable, packages split by feature (`auth`, `site`, `crawl`, `jobs`, later `audit`, `brand`, `content`, `publish`, `geo`). Modules can be extracted later if load requires it. Today it does not.

```
 HTTP API ──► Services ──► Postgres ◄── JobWorker (virtual threads)
                 │            ▲             │
                 └─ enqueue ──┘ jobs table  └─► JobHandler (crawl, generate, track...)
```

### Key decisions

- **Postgres job queue instead of a broker.** Jobs are rows claimed with `FOR UPDATE SKIP LOCKED`, so several app instances can poll safely. A job is enqueued in the same transaction as the business change (no lost or orphaned jobs). Retries use exponential backoff; a reaper returns jobs from crashed workers. No Kafka/RabbitMQ to run for an MVP.
- **Multi-tenancy by `tenant_id` column.** Every business table carries it, every repository finder takes it, the controller reads it from the JWT. Another tenant's id returns 404, never 403, so ids cannot be probed. Covered by a test.
- **SSRF guard in the crawler.** Users submit arbitrary URLs, so private, loopback and link-local addresses are refused and redirects are followed manually so each hop is checked. Known gap: DNS rebinding.
- **Polite crawling.** robots.txt (`User-agent: *` group), delay between requests, page cap per crawl, identifiable User-Agent.
- **Idempotent jobs.** A retried crawl wipes the pages of its previous attempt before starting.
- **Audit engine is a pure function.** `AuditEngine.run(AuditInput)` takes crawl facts plus robots.txt / sitemap / llms.txt and returns findings and scores, with no DB or network inside, so every rule is unit-tested. Issue titles and fixes live in the `IssueType` catalog in code; the DB stores codes and measured facts only.

### LLM pipeline (brand profile)

```
crawl pages ─► PageSelector ─► LLM (strict JSON schema) ─► GroundingValidator ─┬─ ok ─► store v{n}
  (home, about,    (≤12 pages,                               (Bean Validation,  └─ problems ─► 1 repair call
   services...)     60k chars)                                cited URLs exist,       └─ still bad ─► strip
                                                              phone/email in text)       unverified facts + warn
```

- **Grounding over trust.** Each service and USP must cite one of the pages the model was given; phone and email must appear in the page text. One repair round with the exact problems, then anything still unverifiable is removed and listed as a warning. Nothing invented reaches the database.
- **Prompt injection.** Page text is wrapped in `<page>` tags (closing tags inside content are defused) and the prompt treats it as untrusted data.
- **Prompts are code.** `resources/prompts/brand-profile/v1.md`; the version is stored with every call and every profile.
- **Cost control.** Every call, failed ones included, is logged in `llm_calls` with tokens and USD cost. A per-tenant daily budget stops calls before they happen. Non-retryable failures (budget, refusal, invalid answer) fail the job at once instead of paying for retries.
- **Versioned profiles.** AI output and user edits are immutable versions; the latest READY one is current.
- **Tests without spending money.** The integration test runs a fake OpenAI server and asserts on the exact request: model, strict schema, auth header, page framing, the repair message, and the resulting cost.

Set `OPENAI_API_KEY` to run against the real API; `LLM_MODEL` and prices are in `application.yml`.

### Content pipeline

```
request ─► context (brand profile, crawl: link candidates, existing pages) ─► draft (LLM)
        ─► sanitize HTML ─► SEO checklist ─► AI editor review (LLM) ─┬─ clean ─► version
                                                                     └─ problems ─► 1 revision ─► version
version ─► review policy ─┬─ needs human ─► NEEDS_REVIEW ─► approve / reject / revise / edit
                          └─ auto-approved ─► WordPress (draft or live)
```

- **Three independent quality gates.** A deterministic checklist in Java (lengths, keyword placement, word count, headings, FAQ, links), near-duplicate detection against every existing page (5-word shingles, Jaccard), and a second LLM acting as editor that lists unsupported claims and tone problems against the brand profile. Hard failures block automatic approval.
- **No invented URLs or facts.** Internal links must point to pages found in the crawl; claims the editor cannot trace to the brand profile are a hard failure.
- **Bounded cost.** At most 4 LLM calls per version (draft, review, one revision, review). Human edits are re-checked without any LLM call. If the revision scores worse, the better version is kept.
- **Review modes.** `APPROVE_ALL`; `SPOT_CHECK` (a deterministic sample of clean pages still goes to a human); `AUTOPILOT` (only pages that pass every gate). Failing content always waits for a person.
- **Safe publishing.** LLM HTML is sanitized with an allowlist before it reaches a customer's site. JSON-LD (`LocalBusiness`/`Organization`, `WebPage`, `FAQPage`) is generated in code from verified data, not by the model. Optimizations of existing pages always arrive in WordPress as a separate draft: live content is never overwritten automatically.
- **Credentials.** WordPress application passwords are verified before saving, encrypted with AES-256-GCM (`CRYPTO_KEY`), and never returned by the API. The CMS URL goes through the same SSRF guard as the crawler.

**WordPress setup:** create an application password (Users → Profile → Application Passwords) for a user who can publish pages, and copy [`wordpress/seogeo-connector.php`](wordpress/seogeo-connector.php) to `wp-content/mu-plugins/`. Core WordPress has no REST field for the meta description; the plugin registers the SEO title, meta description and JSON-LD fields and prints them in `<head>` (Yoast / Rank Math keep control of title and description if active). For local testing, `docker compose up -d wordpress` runs WordPress at http://localhost:8081.

### Audit

34 rules in three categories, each scored 0-100 (overall = 40% technical, 35% on-page, 25% AI readiness). A page-level issue costs `weight × (0.3 + 0.7 × share of affected pages)`; site-level issues cost the full weight (critical 30, high 15, medium 7, low 3).

- **Technical:** HTTPS, robots.txt (blocks all / missing), XML sitemap (with sitemap indexes), 4xx / 5xx / fetch failures, broken internal links and links to redirects (with source → target), noindex, canonical missing / pointing elsewhere, slow responses, click depth, pages missing from the sitemap, sitemap URLs not linked internally, mobile viewport.
- **On-page:** title missing / length / duplicates, meta description missing / length / duplicates, H1 missing / multiple, thin content, images without alt, missing `lang`.
- **AI readiness (GEO):** GPTBot, OAI-SearchBot, ChatGPT-User, ClaudeBot, Claude-SearchBot, PerplexityBot, Google-Extended blocked in robots.txt; llms.txt; Organization / LocalBusiness schema; FAQPage schema; pages without structured data.

## Run locally

Requirements: JDK 21, Docker.

```bash
docker compose up -d postgres wordpress
./mvnw spring-boot:run
```

Or everything in containers:

```bash
docker compose --profile app up -d --build
```

Tests (Docker must be running for Testcontainers):

```bash
./mvnw test
```

## API (current)

| Method | Path | Description |
|---|---|---|
| POST | `/api/auth/register` | Create workspace + owner, returns JWT |
| POST | `/api/auth/login` | Returns JWT |
| POST / GET | `/api/sites` | Add / list sites |
| GET / DELETE | `/api/sites/{id}` | Get / delete site |
| POST | `/api/sites/{id}/crawls` | Start crawl (`{"maxPages": 100}`), returns 202 |
| GET | `/api/sites/{id}/crawls` | Crawl history |
| GET | `/api/crawls/{id}` | Crawl status and progress |
| GET | `/api/crawls/{id}/pages?page=0&size=50` | Crawled pages with on-page facts |
| POST | `/api/crawls/{id}/audits` | Re-run the audit on a finished crawl (runs automatically after each crawl) |
| GET | `/api/sites/{id}/audits` | Audit history |
| GET | `/api/sites/{id}/audits/latest` | Latest report: scores + prioritized issues with fixes |
| GET | `/api/audits/{id}` | Report by id |
| POST | `/api/sites/{id}/brand-profile` | Generate a brand profile from the latest crawl (async) |
| GET / PUT | `/api/sites/{id}/brand-profile` | Current profile / save a user correction as a new version |
| GET | `/api/sites/{id}/brand-profile/versions` | Version history (AI and user) |
| GET | `/api/usage/llm?days=30` | LLM calls, tokens and cost per purpose and model |
| PUT | `/api/sites/{id}/settings` | Review mode (`APPROVE_ALL`, `SPOT_CHECK`, `AUTOPILOT`), spot-check %, publish as `DRAFT` or `LIVE` |
| PUT / GET / DELETE | `/api/sites/{id}/cms` | Connect WordPress (verified before saving; password write-only) |
| POST / GET | `/api/sites/{id}/content` | Request a page (`NEW_PAGE` or `OPTIMIZE_PAGE` + keyword) / list, filter by `?status=` |
| GET / PUT | `/api/content/{id}` | Page with current version, checks and editor review / save a human edit as a new version |
| GET | `/api/content/{id}/versions` | Version history |
| POST | `/api/content/{id}/approve`, `/reject`, `/revise`, `/publish` | Review actions; `revise` takes instructions for the AI |

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/auth/register -H 'Content-Type: application/json' \
  -d '{"companyName":"Demo","email":"demo@demo.test","password":"password123"}' | jq -r .accessToken)
curl -s -X POST localhost:8080/api/sites -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"url":"example.com"}'
```

## Roadmap

- [x] **M1. Skeleton:** auth, tenancy, sites, job queue, crawler, tests, Docker
- [x] **M2. Technical audit:** 34 rules, category scores, prioritized issues with fixes, runs automatically after each crawl
- [ ] **M2.1** Core Web Vitals via PageSpeed Insights API
- [x] **M3. Brand profile:** structured output, grounding validation with repair, versioned prompts and profiles, cost tracking and daily budget
- [ ] **M3.1** Live tuning of the prompt on real sites (needs API key)
- [x] **M4. Content pipeline:** generate → checklist + duplicate check + AI editor → one revision → review modes → WordPress publishing with SEO meta and JSON-LD
- [ ] **M4.1** Keyword research (DataForSEO) to suggest which pages to create or optimize
- [ ] **M5. GEO tracking:** scheduled prompt sets across several LLMs, N runs per prompt, mention rate, citations, share of voice vs competitors
- [ ] **M6. Dashboard + cost tracking:** React UI, LLM/API cost per tenant, deploy, demo video
