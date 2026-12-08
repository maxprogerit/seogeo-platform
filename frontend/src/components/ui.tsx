import type { ReactNode } from 'react'

export const pct = (v: number | null | undefined, digits = 0) =>
  v == null ? '–' : `${(v * 100).toFixed(digits)}%`
export const usd = (v: number | null | undefined) =>
  v == null ? '–' : v < 0.01 && v > 0 ? `$${v.toFixed(4)}` : `$${v.toFixed(2)}`
export const date = (iso: string | null | undefined) =>
  iso ? new Date(iso).toLocaleDateString(undefined, { day: 'numeric', month: 'short' }) : '–'
export const dateTime = (iso: string | null | undefined) =>
  iso ? new Date(iso).toLocaleString(undefined, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) : '–'
export const compact = (n: number) => Intl.NumberFormat(undefined, { notation: 'compact' }).format(n)

export function ago(iso: string | null | undefined) {
  if (!iso) return '–'
  const s = (Date.now() - new Date(iso).getTime()) / 1000
  if (s < 60) return 'just now'
  if (s < 3600) return `${Math.round(s / 60)} min ago`
  if (s < 86400) return `${Math.round(s / 3600)} h ago`
  return `${Math.round(s / 86400)} d ago`
}

type Tone = 'good' | 'warn' | 'serious' | 'bad' | 'info' | 'neutral'

export function Badge({ tone = 'neutral', children }: { tone?: Tone; children: ReactNode }) {
  return <span className={`badge ${tone}`}><span className="dot" aria-hidden />{children}</span>
}

const STATUS: Record<string, [Tone, string]> = {
  QUEUED: ['neutral', 'Queued'], RUNNING: ['info', 'Running'], GENERATING: ['info', 'Writing'],
  COMPLETED: ['good', 'Completed'], READY: ['good', 'Ready'], PARTIAL: ['warn', 'Partial'], FAILED: ['bad', 'Failed'],
  NEEDS_REVIEW: ['warn', 'Needs review'], APPROVED: ['info', 'Approved'], REJECTED: ['neutral', 'Rejected'],
  PUBLISHING: ['info', 'Publishing'], PUBLISHED: ['good', 'Published'],
}

export function StatusBadge({ status }: { status: string }) {
  const [tone, label] = STATUS[status] ?? ['neutral', status]
  return <Badge tone={tone}>{label}</Badge>
}

const SEVERITY: Record<string, [Tone, string]> = {
  CRITICAL: ['bad', 'Critical'], HIGH: ['serious', 'High'], MEDIUM: ['warn', 'Medium'], LOW: ['neutral', 'Low'], INFO: ['neutral', 'Info'],
}
export function SeverityBadge({ severity }: { severity: string }) {
  const [tone, label] = SEVERITY[severity] ?? ['neutral', severity]
  return <Badge tone={tone}>{label}</Badge>
}

export function Card({ title, hint, action, children, className = '' }: {
  title?: ReactNode; hint?: ReactNode; action?: ReactNode; children: ReactNode; className?: string
}) {
  return (
    <section className={`card ${className}`}>
      {(title || action) && (
        <div className="card-head">
          <div>{title && <h2>{title}</h2>}{hint && <div className="hint">{hint}</div>}</div>
          {action}
        </div>
      )}
      <div className="card-body">{children}</div>
    </section>
  )
}

export function Stat({ label, value, delta, children }: {
  label: string; value: ReactNode; delta?: { value: number; suffix?: string; goodWhenUp?: boolean } | null; children?: ReactNode
}) {
  let d: ReactNode = null
  if (delta) {
    const up = delta.value > 0
    const flat = Math.abs(delta.value) < 1e-9
    const good = (delta.goodWhenUp ?? true) ? up : !up
    d = (
      <span className={`delta ${flat ? 'flat' : good ? 'up' : 'down'}`}>
        {flat ? '±0' : `${up ? '▲' : '▼'} ${Math.abs(delta.value)}${delta.suffix ?? ''}`}
      </span>
    )
  }
  return (
    <div className="card card-pad">
      <div className="stat-label">{label}</div>
      <div className="row" style={{ alignItems: 'baseline' }}>
        <div className="stat-value">{value}</div>{d}
      </div>
      {children}
    </div>
  )
}

export function Meter({ value }: { value: number | null }) {
  return <div className="meter" aria-hidden><i style={{ width: `${Math.max(0, Math.min(100, value ?? 0))}%` }} /></div>
}

export function Empty({ title, children }: { title: string; children?: ReactNode }) {
  return <div className="empty"><h3>{title}</h3>{children}</div>
}

export function Spinner({ label }: { label?: string }) {
  return <span className="row muted small"><span className="spinner" aria-hidden />{label}</span>
}

export function ErrorText({ error }: { error: unknown }) {
  if (!error) return null
  return <p className="error" role="alert">{error instanceof Error ? error.message : String(error)}</p>
}

/** Score color follows the audit's severity scale; the number always carries the meaning. */
export function scoreTone(score: number | null | undefined): Tone {
  if (score == null) return 'neutral'
  return score >= 80 ? 'good' : score >= 60 ? 'warn' : 'bad'
}

/** 95% Wilson interval, same formula as the backend. */
export function wilson(successes: number, n: number): [number, number] {
  if (n === 0) return [0, 0]
  const z = 1.96, p = successes / n, d = 1 + (z * z) / n
  const c = (p + (z * z) / (2 * n)) / d
  const h = (z * Math.sqrt((p * (1 - p)) / n + (z * z) / (4 * n * n))) / d
  return [Math.max(0, c - h), Math.min(1, c + h)]
}
