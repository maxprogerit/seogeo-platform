// Thin typed client for the Spring Boot API. Types mirror the Java DTO records.

const TOKEN_KEY = 'seogeo.token'

export const auth = {
  token: () => localStorage.getItem(TOKEN_KEY),
  set: (t: string) => localStorage.setItem(TOKEN_KEY, t),
  clear: () => localStorage.removeItem(TOKEN_KEY),
}

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message)
  }
}

export async function api<T>(path: string, init: { method?: string; body?: unknown } = {}): Promise<T> {
  const headers: Record<string, string> = {}
  const token = auth.token()
  if (token) headers.Authorization = `Bearer ${token}`
  if (init.body !== undefined) headers['Content-Type'] = 'application/json'
  const res = await fetch(path, {
    method: init.method ?? 'GET',
    headers,
    body: init.body === undefined ? undefined : JSON.stringify(init.body),
  })
  if (res.status === 401 && token) {
    auth.clear()
    window.location.assign('/login')
  }
  const text = await res.text()
  const data = text ? JSON.parse(text) : null
  if (!res.ok) {
    const msg = data?.detail ?? data?.message ?? data?.title ?? `Request failed (${res.status})`
    throw new ApiError(res.status, msg)
  }
  return data as T
}

export const post = <T,>(path: string, body?: unknown) => api<T>(path, { method: 'POST', body })
export const put = <T,>(path: string, body?: unknown) => api<T>(path, { method: 'PUT', body })
export const del = (path: string) => api<void>(path, { method: 'DELETE' })

// ------------------------------------------------------------------ types

export type Meta = { llmProvider: string; simulatedAi: boolean; model: string; demo: boolean; registrationEnabled: boolean }

export type Site = {
  id: string; url: string; host: string; name: string | null
  reviewMode: ReviewMode; spotCheckPercent: number; publishStatus: 'DRAFT' | 'LIVE'; createdAt: string
}
export type ReviewMode = 'APPROVE_ALL' | 'SPOT_CHECK' | 'AUTOPILOT'

export type AuditScores = {
  id: string; score: number | null; technicalScore: number | null; onPageScore: number | null
  aiScore: number | null; pagesAnalyzed: number | null; completedAt: string
}
export type GeoPoint = {
  runId: string; status: string; createdAt: string; answers: number
  mentionRate: number | null; shareOfVoice: number | null; avgPosition: number | null
}
export type ContentStatus = 'QUEUED' | 'GENERATING' | 'NEEDS_REVIEW' | 'APPROVED' | 'REJECTED' | 'PUBLISHING' | 'PUBLISHED' | 'FAILED'
export type SiteOverview = {
  id: string; url: string; host: string; name: string | null; geoEnabled: boolean; geoSamples: number
  lastCrawl: { id: string; status: string; pagesCrawled: number; maxPages: number; createdAt: string } | null
  audit: AuditScores | null; previousAudit: AuditScores | null
  brandProfileStatus: string | null; brandProfileVersion: number | null
  content: Partial<Record<ContentStatus, number>>; activePrompts: number; geoTrend: GeoPoint[]
}

export type Crawl = {
  id: string; siteId: string; status: 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'FAILED'; maxPages: number
  pagesCrawled: number; error: string | null; createdAt: string; startedAt: string | null; finishedAt: string | null
}
export type CrawlPage = {
  id: string; url: string; depth: number; statusCode: number | null; title: string | null
  metaDescription: string | null; h1: string | null; h1Count: number | null; indexable: boolean | null
  wordCount: number | null; internalLinks: number | null; hasJsonLd: boolean | null; responseMs: number | null
}
export type Severity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW' | 'INFO'
export type Issue = {
  code: string; category: 'TECHNICAL' | 'ON_PAGE' | 'AI_READINESS' | string; severity: Severity; title: string
  recommendation: string; affectedCount: number; sampleUrls: string[]; detail: string | null
}
export type AuditReport = { audit: AuditScores & { status: string; error: string | null }; issues: Issue[] }

export type BrandProfileData = {
  businessName: string; summary: string; language: string
  toneOfVoice: { description: string; formality: string; addressesReaderAs: string; traits: string[] }
  services: { name: string; description: string; sourceUrl: string }[]
  targetAudiences: { name: string; needs: string[] }[]
  usps: { claim: string; sourceUrl: string }[]
  serviceArea: { isLocalBusiness: boolean; primaryLocation: string | null; areas: string[] }
  contact: { phone: string | null; email: string | null; address: string | null }
  competitorsMentioned: string[]; missingInformation: string[]
}
export type BrandProfile = {
  id: string; version: number; status: 'QUEUED' | 'RUNNING' | 'READY' | 'FAILED'; source: 'AI' | 'USER'
  profile: BrandProfileData | null; warnings: string[]; model: string | null; promptVersion: string | null
  error: string | null; createdAt: string
}

export type Check = { code: string; level: 'HARD' | 'SOFT'; passed: boolean; message: string }
export type Draft = {
  title: string; metaDescription: string; slug: string; h1: string; bodyHtml: string
  faq: { question: string; answer: string }[]
}
export type ContentReview = {
  brandFitScore: number; toneIssues: string[]; unsupportedClaims: { claim: string; reason: string }[]
  otherIssues: string[]; verdict: 'PASS' | 'REVISE'; revisionInstructions: string
}
export type Version = {
  version: number; source: string; qualityScore: number; hardChecksPassed: boolean; draft: Draft
  quality: { checks: Check[]; review: ContentReview | null; score: number; [k: string]: unknown }
  model: string | null; promptVersion: string | null; llmCalls: number; createdAt: string
}
export type ContentItem = {
  id: string; siteId: string; type: 'NEW_PAGE' | 'OPTIMIZE_PAGE'; targetKeyword: string; secondaryKeywords: string[]
  targetUrl: string | null; status: ContentStatus; reviewNote: string | null; publishedUrl: string | null
  error: string | null; createdAt: string; updatedAt: string; current: Version | null
}

export type GeoPrompt = { id: string; text: string; intent: string | null; source: string; active: boolean; createdAt: string }
export type GeoBrand = { id: string; name: string; aliases: string[]; domain: string | null; own: boolean }
export type Mention = { brandId: string; name: string; own: boolean; position: number }
export type GeoSummary = {
  answers: number
  own: { mentionRate: number; ciLow: number; ciHigh: number; avgPosition: number | null; citedAnswers: number }
  shareOfVoice: number
  brands: { brandId: string; name: string; own: boolean; mentions: number; mentionRate: number; avgPosition: number | null; firstPlace: number }[]
  prompts: { promptId: string; prompt: string; answers: number; ownMentionRate: number; leader: string | null }[]
  ownMentionRateByEngine: Record<string, number>
  /** Firms the assistants named that are not tracked: candidates, may include directories. Missing on old runs. */
  otherNames?: { name: string; answers: number }[]
}
export type GeoRun = {
  id: string; status: 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'PARTIAL' | 'FAILED'; trigger: string; engines: string[]
  samples: number; plannedAnswers: number; answers: number; failedAnswers: number; mentionRate: number | null
  shareOfVoice: number | null; avgPosition: number | null; error: string | null; createdAt: string
  finishedAt: string | null; summary: GeoSummary | null
}
export type GeoAnswer = {
  id: string; promptId: string; prompt: string; engine: string; model: string; sample: number; answer: string
  mentions: Mention[]; ownPosition: number | null; citedUrls: string[]; ownCited: boolean
}

export type UsageLine = { purpose: string; model: string; calls: number; failed: number; inputTokens: number; outputTokens: number; costUsd: number }
export type Usage = { days: number; totalCostUsd: number; lines: UsageLine[] }
export type DailyUsage = { days: { day: string; calls: number; costUsd: number }[]; dailyBudgetUsd: number; todayCostUsd: number }
export type CmsConnection = { id: string; type: string; baseUrl: string; username: string; verifiedAt: string | null }
