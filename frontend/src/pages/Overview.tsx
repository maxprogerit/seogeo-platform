import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { api, type AuditReport, type ContentItem } from '../api'
import { Legend, LineChart } from '../components/charts'
import { Card, Empty, Meter, SeverityBadge, Stat, StatusBadge, date, pct, wilson } from '../components/ui'
import { useSite } from './SiteLayout'

export default function OverviewTab() {
  const { site } = useSite()
  const report = useQuery({
    queryKey: ['audit-latest', site.id, site.audit?.id],
    queryFn: () => api<AuditReport>(`/api/sites/${site.id}/audits/latest`),
    enabled: !!site.audit,
  })
  const review = useQuery({
    queryKey: ['content', site.id, 'NEEDS_REVIEW'],
    queryFn: () => api<ContentItem[]>(`/api/sites/${site.id}/content?status=NEEDS_REVIEW`),
  })

  const trend = site.geoTrend
  const last = trend.at(-1), prev = trend.at(-2)
  const ci = last ? wilson(Math.round((last.mentionRate ?? 0) * last.answers), last.answers) : null
  const scoreDelta = site.audit?.score != null && site.previousAudit?.score != null
    ? { value: site.audit.score - site.previousAudit.score, suffix: ' pts' } : null

  const steps = [
    { done: site.lastCrawl?.status === 'COMPLETED', label: 'Crawl the site', to: 'audit' },
    { done: site.brandProfileStatus === 'READY', label: 'Generate the brand profile', to: 'brand' },
    { done: site.activePrompts > 0, label: 'Add questions to track in AI assistants', to: 'visibility' },
    { done: trend.length > 0, label: 'Run the first AI visibility check', to: 'visibility' },
  ]
  const todo = steps.filter(s => !s.done)

  return (
    <>
      {todo.length > 0 && (
        <Card title="Get started" hint={`${steps.length - todo.length} of ${steps.length} done`}>
          <ol className="stack" style={{ margin: 0, paddingLeft: 18, gap: 6 }}>
            {steps.map(s => (
              <li key={s.label} className={s.done ? 'faint' : ''}>
                {s.done ? <s>{s.label}</s> : <Link to={s.to}>{s.label}</Link>}
              </li>
            ))}
          </ol>
        </Card>
      )}

      <div className="grid cols-4">
        <div className="card card-pad span-2">
          <div className="hero-label">AI visibility: share of AI answers that mention you</div>
          <div className="hero-value">{pct(last?.mentionRate)}</div>
          {last && ci ? (
            <p className="muted small">
              95% range {pct(ci[0])}–{pct(ci[1])} from {last.answers} answers, {date(last.createdAt)}
              {prev?.mentionRate != null && last.mentionRate != null && (
                <> · {last.mentionRate >= prev.mentionRate ? '+' : ''}{((last.mentionRate - prev.mentionRate) * 100).toFixed(0)} pts vs previous run{Math.abs(last.mentionRate - prev.mentionRate) < (ci[1] - ci[0]) / 2 ? ' (within noise)' : ''}</>
              )}
            </p>
          ) : <p className="muted small">No tracking run yet.</p>}
        </div>
        <Stat label="SEO health score" value={site.audit?.score ?? '–'} delta={scoreDelta}>
          <Meter value={site.audit?.score ?? 0} />
        </Stat>
        <Stat label="Pages waiting for your review" value={site.content.NEEDS_REVIEW ?? 0}>
          <p className="faint" style={{ marginTop: 6 }}>{site.content.PUBLISHED ?? 0} published</p>
        </Stat>
      </div>

      <Card title="AI visibility over time" hint="Weekly runs · shaded area is the 95% range of the mention rate"
        action={<Link className="btn sm" to="visibility">Details</Link>}>
        {trend.length === 0 ? <Empty title="No runs yet">Add questions on the AI visibility tab and run a check.</Empty> : (
          <div className="stack">
            <Legend items={[
              { label: 'Mentioned in answers', color: 'var(--series-1)' },
              { label: 'Share of voice vs competitors', color: 'var(--series-2)' },
              { label: '95% range', color: 'var(--series-1)', kind: 'band' },
            ]} />
            <LineChart
              x={trend.map(t => t.createdAt)} xFormat={date} format={v => pct(v)}
              series={[
                {
                  key: 'm', label: 'mentioned', color: 'var(--series-1)', values: trend.map(t => t.mentionRate),
                  band: trend.map(t => wilson(Math.round((t.mentionRate ?? 0) * t.answers), t.answers)),
                },
                { key: 's', label: 'share of voice', color: 'var(--series-2)', values: trend.map(t => t.shareOfVoice) },
              ]} />
          </div>
        )}
      </Card>

      <div className="grid cols-2">
        <Card title="Top issues" hint={site.audit ? `From the audit of ${date(site.audit.completedAt)}` : undefined}
          action={<Link className="btn sm" to="audit">All issues</Link>}>
          {!report.data ? <Empty title="No audit yet">Crawl the site to get an audit.</Empty> : (
            <ul className="stack" style={{ listStyle: 'none', padding: 0, margin: 0 }}>
              {report.data.issues.slice(0, 5).map(i => (
                <li key={i.code} className="spread">
                  <span>{i.title}<span className="faint"> · {i.affectedCount} {i.affectedCount === 1 ? 'item' : 'items'}</span></span>
                  <SeverityBadge severity={i.severity} />
                </li>
              ))}
            </ul>
          )}
        </Card>
        <Card title="Review queue" action={<Link className="btn sm" to="content">All content</Link>}>
          {!review.data?.length ? <Empty title="Nothing to review" /> : (
            <ul className="stack" style={{ listStyle: 'none', padding: 0, margin: 0 }}>
              {review.data.slice(0, 5).map(c => (
                <li key={c.id} className="spread">
                  <Link to={`content/${c.id}`}>{c.targetKeyword}</Link>
                  <span className="row">{c.current && <span className="faint">quality {c.current.qualityScore}</span>}<StatusBadge status={c.status} /></span>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>
    </>
  )
}
