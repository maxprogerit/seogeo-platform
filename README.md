# SEO + GEO Platform

A multi-tenant SaaS backend that helps small businesses get found in Google **and** recommended by AI assistants (ChatGPT, Claude, Gemini, Perplexity).

It crawls a business website, audits it for technical SEO and AI-readiness, builds a brand profile, generates and validates content with LLMs, publishes it to WordPress, and tracks how often AI assistants mention the brand.

> Status: **M1 and M2 done.** Auth, multi-tenancy, job queue, crawler and a 34-rule technical / on-page / AI-readiness audit with scoring, covered by unit and integration tests.

## Stack

| Layer | Choice | Why |
|---|---|---|
| Runtime | Java 21, Spring Boot 4.1 | Virtual threads for I/O-heavy crawling and LLM calls |
| DB | PostgreSQL 16, Flyway | One store for data **and** the job queue |
| Auth | Spring Security, JWT (HS256) | Stateless API, tenant id carried in the token |
| Crawling | jsoup | HTML parsing with manual redirect handling |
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
- [ ] **M3. Brand profile:** LLM structured output (tone, services, audiences, USPs, area, competitors), versioned prompts
- [ ] **M4. Content pipeline:** generate → validate (brand fit, SEO checklist, duplication) → review (approve all / spot-check / autopilot) → WordPress publishing with meta + JSON-LD
- [ ] **M5. GEO tracking:** scheduled prompt sets across several LLMs, N runs per prompt, mention rate, citations, share of voice vs competitors
- [ ] **M6. Dashboard + cost tracking:** React UI, LLM/API cost per tenant, deploy, demo video
