# SEO + GEO Platform

A multi-tenant SaaS backend that helps small businesses get found in Google **and** recommended by AI assistants (ChatGPT, Claude, Gemini, Perplexity).

It crawls a business website, audits it for technical SEO and AI-readiness, builds a brand profile, generates and validates content with LLMs, publishes it to WordPress, and tracks how often AI assistants mention the brand.

> Status: **milestone 1 (skeleton) done.** Auth, multi-tenancy, sites, a working crawler and the job queue are in place and covered by tests.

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

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/auth/register -H 'Content-Type: application/json' \
  -d '{"companyName":"Demo","email":"demo@demo.test","password":"password123"}' | jq -r .accessToken)
curl -s -X POST localhost:8080/api/sites -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"url":"example.com"}'
```

## Roadmap

- [x] **M1. Skeleton:** auth, tenancy, sites, job queue, crawler, tests, Docker
- [ ] **M2. Technical audit:** rule engine over crawled pages (titles, meta, H1, canonicals, duplicates, broken links, schema, llms.txt, sitemap), score + prioritized issues; PageSpeed API
- [ ] **M3. Brand profile:** LLM structured output (tone, services, audiences, USPs, area, competitors), versioned prompts
- [ ] **M4. Content pipeline:** generate → validate (brand fit, SEO checklist, duplication) → review (approve all / spot-check / autopilot) → WordPress publishing with meta + JSON-LD
- [ ] **M5. GEO tracking:** scheduled prompt sets across several LLMs, N runs per prompt, mention rate, citations, share of voice vs competitors
- [ ] **M6. Dashboard + cost tracking:** React UI, LLM/API cost per tenant, deploy, demo video
