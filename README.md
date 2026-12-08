# SEO + GEO Platform

A multi-tenant SaaS (Spring Boot API + React dashboard) that helps small businesses get found in Google **and** recommended by AI assistants (ChatGPT, Claude, Gemini, Perplexity).

It crawls a business website, audits it for technical SEO and AI-readiness, builds a brand profile, generates and validates content with LLMs, publishes it to WordPress, and tracks how often AI assistants mention the brand.

> Status: **M1-M6 done.** Crawler, 34-rule SEO / AI-readiness audit, grounded LLM brand profile, a content pipeline that writes, checks, reviews and publishes pages to WordPress, AI visibility tracking with confidence intervals, per-tenant LLM cost control, and a React dashboard. 56 unit and integration tests.

![Overview](docs/screenshots/overview.png)

**Try it in one command, no API key needed:**

```bash
docker compose --profile app up -d --build
```

Open http://localhost:3000 and click **Open the demo workspace**. The demo crawls a bundled fictional plumber site, audits it,
builds the brand profile, writes three pages for review and backfills eight weekly AI visibility runs. In demo mode the AI
is an offline mock (`LLM_PROVIDER=mock`): crawling, audit rules, quality checks, mention detection, statistics and cost
accounting are the real code paths; generated texts and assistant answers are templates, and the UI says so in a banner.
To use OpenAI instead: `LLM_PROVIDER=openai OPENAI_API_KEY=sk-... docker compose --profile app up -d --build`.

A 40-second walkthrough: [docs/demo.mp4](docs/demo.mp4).

| AI visibility | Content review |
|---|---|
| ![AI visibility](docs/screenshots/ai-visibility.png) | ![Content review](docs/screenshots/content-review.png) |
| **Audit** | **AI usage and costs** |
| ![Audit](docs/screenshots/audit.png) | ![Usage](docs/screenshots/usage.png) |

## Stack

| Layer | Choice | Why |
|---|---|---|
| Runtime | Java 21, Spring Boot 4.1 | Virtual threads for I/O-heavy crawling and LLM calls |
| DB | PostgreSQL 16, Flyway | One store for data **and** the job queue |
| Auth | Spring Security, JWT (HS256) | Stateless API, tenant id carried in the token |
| Crawling | jsoup | HTML parsing with manual redirect handling |
| LLM | OpenAI Chat Completions, Structured Outputs | Strict JSON schema; provider behind an interface |
| Tests | JUnit 5, Testcontainers | Integration tests run against real Postgres |
| Frontend | React 19, TypeScript, Vite, TanStack Query | Typed client mirrors the Java DTOs; charts are hand-written SVG |
| Local env | Docker Compose | Postgres, app, dashboard (nginx), demo site, WordPress |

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

### Dashboard (M6)

- **One read model per screen.** `/api/dashboard` and `/api/sites/{id}/overview` aggregate crawl, audit, brand profile,
  content counts and the AI visibility trend, so the UI does not fan out into six calls.
- **Statistics shown honestly.** Mention rates always come with their 95% Wilson range (shaded band on the trend, range in
  the tooltip), and the overview says "within noise" when a week-to-week change is smaller than that range.
- **Charts.** Small SVG components instead of a chart library: 2px lines, hairline grid, one axis, crosshair tooltip,
  direct end labels, a legend for two series. The two series colors were checked with a colorblind-safety validator;
  status badges always pair color with a word.
- **Safety.** Generated HTML is previewed in a sandboxed iframe; assistant answers are highlighted by splitting text, never
  injected as HTML.
- **Polling, not websockets.** Screens poll every 1.5 s only while something is queued or running.
- **Offline mock provider.** `MockLlmProvider` answers every schema with output built from the request (pages, keyword,
  link candidates), passes the same validators as real output (covered by a test) and logs estimated tokens, so
  the cost screens show realistic numbers.

## Run locally

Requirements: JDK 21, Node 22, Docker.

```bash
docker compose up -d postgres wordpress
SPRING_PROFILES_ACTIVE=demo DEMO_SITE_URL=http://localhost:8090 ./mvnw spring-boot:run   # or without the demo profile
cd frontend && npm install && npm run dev                                                  # http://localhost:5173
```

The demo profile needs the demo site on the given URL, e.g. `python3 -m http.server 8090 -d demo-site` (links are
extensionless, so nginx as in `docker-compose.yml` is closer to reality). Or run everything in containers:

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
| GET / POST | `/api/sites/{id}/geo/prompts` | Customer questions to track (max 30 active per site) |
| POST | `/api/sites/{id}/geo/prompts/suggest` | AI proposes questions from the brand profile (deduplicated, never naming the business) |
| PUT / DELETE | `/api/geo/prompts/{id}` | Edit, pause or remove a question |
| GET / POST | `/api/sites/{id}/geo/brands` | Own brand (created from the brand profile) and competitors with aliases and domains |
| PUT / DELETE | `/api/geo/brands/{id}` | Edit a brand; the own brand cannot be deleted |
| PUT | `/api/sites/{id}/geo/settings` | Weekly tracking on/off, samples per prompt (1-5) |
| POST / GET | `/api/sites/{id}/geo/runs` | Start a run (202) / run history = visibility trend |
| GET | `/api/geo/runs/{id}` | Run with summary: mention rate + 95% interval, position, share of voice, per prompt and engine |
| GET | `/api/geo/runs/{id}/answers` | Raw answers with detected mentions and cited URLs |
| GET | `/api/dashboard` | All sites with latest scores, AI visibility and review counts |
| GET | `/api/sites/{id}/overview` | Everything the site overview screen needs in one call |
| GET | `/api/usage/llm/daily?days=30` | Cost per UTC day (zero-filled) and today vs the daily budget |
| GET | `/api/meta` | Public: LLM provider and whether AI output is simulated |

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/auth/register -H 'Content-Type: application/json' \
  -d '{"companyName":"Demo","email":"demo@demo.test","password":"password123"}' | jq -r .accessToken)
curl -s -X POST localhost:8080/api/sites -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"url":"example.com"}'
```

## GEO tracking: how it measures

- The question is sent as a bare user message: no system prompt, no JSON schema, so the answer resembles what a customer gets.
- AI answers vary, so each prompt is asked N times and the mention rate is reported with a 95% Wilson interval.
  With 10 prompts × 3 samples a 50% rate has an interval of roughly 32-68%: small changes between weeks are noise.
- Mentions are found in code, not by an LLM: brand name, the name without B.V./GmbH etc., aliases and domain,
  accent- and case-insensitive, on word boundaries. Order of first appearance gives the position.
- Each answer is stored as it arrives. A crashed run resumes and skips answered slots; a heartbeat keeps long runs
  from being reclaimed. At the daily LLM budget the run stops and is marked `PARTIAL`.
- Honest limit: the API model without browsing is not the same as the ChatGPT app with web search. It measures what the
  model knows about the brand, which is the slow-moving part GEO work tries to change. Cost: about $0.003 per answer
  with gpt-5.4-mini at ~600 output tokens, so 30 prompts × 3 samples weekly ≈ $1.2/month per site.

## Roadmap

- [x] **M1. Skeleton:** auth, tenancy, sites, job queue, crawler, tests, Docker
- [x] **M2. Technical audit:** 34 rules, category scores, prioritized issues with fixes, runs automatically after each crawl
- [ ] **M2.1** Core Web Vitals via PageSpeed Insights API
- [x] **M3. Brand profile:** structured output, grounding validation with repair, versioned prompts and profiles, cost tracking and daily budget
- [ ] **M3.1** Live tuning of the prompt on real sites (needs API key)
- [x] **M4. Content pipeline:** generate → checklist + duplicate check + AI editor → one revision → review modes → WordPress publishing with SEO meta and JSON-LD
- [ ] **M4.1** Keyword research (DataForSEO) to suggest which pages to create or optimize
- [x] **M5. GEO tracking:** prompt sets (manual + AI-suggested), N samples per prompt, deterministic mention detection, Wilson interval, share of voice vs competitors, citations, weekly scheduler, resumable runs that stop at the budget
- [ ] **M5.1** More engines (Gemini, Perplexity, Claude) behind the same `AnswerEngine` interface; web-search variants
- [x] **M6. Dashboard + cost tracking:** React UI for every module, cost per day / task / model, offline demo mode with seeded workspace, Docker Compose stack, demo video
- [ ] **M6.1** Hosted demo (needs a server and a domain), CI pipeline, end-to-end UI tests in CI
