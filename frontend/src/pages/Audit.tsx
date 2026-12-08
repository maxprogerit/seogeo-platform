import { useMutation, useQuery } from '@tanstack/react-query'
import { Fragment, useState } from 'react'
import { api, post, type AuditReport, type Crawl, type CrawlPage } from '../api'
import { Card, Empty, ErrorText, Meter, SeverityBadge, Spinner, Stat, dateTime } from '../components/ui'
import { useSite } from './SiteLayout'

const CATEGORY: Record<string, string> = { TECHNICAL: 'Technical', ON_PAGE: 'On-page', AI_READINESS: 'AI readiness' }

export default function AuditTab() {
  const { site, refetch } = useSite()
  const [filter, setFilter] = useState<string>('ALL')
  const [open, setOpen] = useState<string | null>(null)
  const crawlBusy = site.lastCrawl?.status === 'QUEUED' || site.lastCrawl?.status === 'RUNNING'
  const report = useQuery({
    queryKey: ['audit-latest', site.id, site.audit?.id],
    queryFn: () => api<AuditReport>(`/api/sites/${site.id}/audits/latest`),
    enabled: !!site.audit,
  })
  const pages = useQuery({
    queryKey: ['pages', site.lastCrawl?.id],
    queryFn: () => api<{ items: CrawlPage[]; totalItems: number }>(`/api/crawls/${site.lastCrawl!.id}/pages?size=200`),
    enabled: site.lastCrawl?.status === 'COMPLETED',
  })
  const crawl = useMutation({ mutationFn: () => post<Crawl>(`/api/sites/${site.id}/crawls`, { maxPages: 100 }), onSuccess: () => refetch() })

  const a = report.data?.audit
  const issues = (report.data?.issues ?? []).filter(i => filter === 'ALL' || i.category === filter)

  return (
    <>
      <div className="spread">
        <div className="muted">
          {crawlBusy ? <Spinner label={`Crawling… ${site.lastCrawl!.pagesCrawled} pages so far`} />
            : site.lastCrawl ? `Last crawl ${dateTime(site.lastCrawl.createdAt)}: ${site.lastCrawl.pagesCrawled} pages` : 'Not crawled yet'}
        </div>
        <div className="row">
          <ErrorText error={crawl.error} />
          <button className="btn primary" disabled={crawlBusy || crawl.isPending} onClick={() => crawl.mutate()}>Crawl again</button>
        </div>
      </div>

      {!a ? <div className="card"><Empty title="No audit yet">The audit runs automatically after each crawl.</Empty></div> : (
        <>
          <div className="grid cols-4">
            <Stat label="Overall" value={a.score ?? '–'}><Meter value={a.score} /></Stat>
            <Stat label="Technical" value={a.technicalScore ?? '–'}><Meter value={a.technicalScore} /></Stat>
            <Stat label="On-page" value={a.onPageScore ?? '–'}><Meter value={a.onPageScore} /></Stat>
            <Stat label="AI readiness" value={a.aiScore ?? '–'}><Meter value={a.aiScore} /></Stat>
          </div>
          <Card title={`Issues (${report.data!.issues.length})`} hint="Sorted by impact: severity first, then how many pages are affected"
            action={
              <div className="seg" role="group" aria-label="Filter by category">
                {['ALL', 'TECHNICAL', 'ON_PAGE', 'AI_READINESS'].map(c => (
                  <button key={c} className={filter === c ? 'on' : ''} onClick={() => setFilter(c)}>{c === 'ALL' ? 'All' : CATEGORY[c]}</button>
                ))}
              </div>
            }>
            <table>
              <thead><tr><th>Issue</th><th>Category</th><th className="num">Affected</th><th>Severity</th></tr></thead>
              <tbody>
                {issues.map(i => (
                  <Fragment key={i.code}>
                    <tr className="click" onClick={() => setOpen(open === i.code ? null : i.code)} aria-expanded={open === i.code}>
                      <td><b>{i.title}</b></td>
                      <td className="muted">{CATEGORY[i.category] ?? i.category}</td>
                      <td className="num">{i.affectedCount}</td>
                      <td><SeverityBadge severity={i.severity} /></td>
                    </tr>
                    {open === i.code && (
                      <tr>
                        <td colSpan={4} style={{ background: 'var(--surface-2)' }}>
                          <div className="stack" style={{ gap: 8 }}>
                            <div><b>How to fix: </b>{i.recommendation}</div>
                            {i.detail && <div className="muted">{i.detail}</div>}
                            {i.sampleUrls.length > 0 && (
                              <ul className="small" style={{ margin: 0, paddingLeft: 18 }}>
                                {i.sampleUrls.map(u => <li key={u}><a href={u} target="_blank" rel="noreferrer">{u}</a></li>)}
                              </ul>
                            )}
                          </div>
                        </td>
                      </tr>
                    )}
                  </Fragment>
                ))}
              </tbody>
            </table>
          </Card>
        </>
      )}

      {pages.data && (
        <Card title={`Crawled pages (${pages.data.totalItems})`}>
          <div style={{ overflowX: 'auto' }}>
            <table>
              <thead><tr><th>URL</th><th className="num">Status</th><th>Title</th><th className="num">Words</th><th className="num">Links</th><th>Indexable</th></tr></thead>
              <tbody>
                {pages.data.items.map(p => (
                  <tr key={p.id}>
                    <td className="truncate"><a href={p.url} target="_blank" rel="noreferrer">{p.url.replace(/^https?:\/\/[^/]+/, '') || '/'}</a></td>
                    <td className="num">{p.statusCode ?? '–'}</td>
                    <td className="truncate" style={{ maxWidth: 280 }}>{p.title ?? <span className="faint">missing</span>}</td>
                    <td className="num">{p.wordCount ?? '–'}</td>
                    <td className="num">{p.internalLinks ?? '–'}</td>
                    <td>{p.indexable === false ? <span className="icon-bad">No</span> : 'Yes'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Card>
      )}
    </>
  )
}
