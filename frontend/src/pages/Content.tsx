import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { api, post, type CmsConnection, type ContentItem, type CrawlPage } from '../api'
import { Badge, Card, Empty, ErrorText, Spinner, StatusBadge, ago, dateTime } from '../components/ui'
import { useSite } from './SiteLayout'

const FILTERS = [['ALL', 'All'], ['NEEDS_REVIEW', 'Needs review'], ['APPROVED', 'Approved'], ['PUBLISHED', 'Published'], ['FAILED', 'Failed']] as const

export function ContentTab() {
  const { site, refetch } = useSite()
  const navigate = useNavigate()
  const [filter, setFilter] = useState<string>('ALL')
  const [creating, setCreating] = useState(false)
  const busy = (site.content.QUEUED ?? 0) + (site.content.GENERATING ?? 0) + (site.content.PUBLISHING ?? 0) > 0
  const list = useQuery({
    queryKey: ['content', site.id, filter],
    queryFn: () => api<ContentItem[]>(`/api/sites/${site.id}/content${filter === 'ALL' ? '' : `?status=${filter}`}`),
    refetchInterval: busy ? 1500 : false,
  })
  return (
    <>
      <div className="spread">
        <div className="seg" role="group" aria-label="Filter by status">
          {FILTERS.map(([k, l]) => <button key={k} className={filter === k ? 'on' : ''} onClick={() => setFilter(k)}>{l}</button>)}
        </div>
        <button className="btn primary" onClick={() => setCreating(true)} disabled={site.brandProfileStatus !== 'READY'}
          title={site.brandProfileStatus !== 'READY' ? 'Generate the brand profile first' : undefined}>New page</button>
      </div>
      {creating && <CreateForm onDone={id => { setCreating(false); refetch(); if (id) navigate(id) }} />}
      <div className="card">
        {list.isLoading ? <div className="card-body"><Spinner /></div> : !list.data?.length ? (
          <Empty title="No pages here">Request a page for a keyword: it is written, checked and reviewed by an AI editor before it reaches you.</Empty>
        ) : (
          <table>
            <thead><tr><th>Keyword</th><th>Type</th><th className="num">Quality</th><th>Status</th><th>Updated</th></tr></thead>
            <tbody>
              {list.data.map(c => (
                <tr key={c.id} className="click" onClick={() => navigate(c.id)}>
                  <td><Link to={c.id} onClick={e => e.stopPropagation()}><b>{c.targetKeyword}</b></Link>{c.current && <div className="faint truncate">{c.current.draft.title}</div>}</td>
                  <td className="muted">{c.type === 'NEW_PAGE' ? 'New page' : 'Optimize page'}</td>
                  <td className="num">{c.current ? c.current.qualityScore : '–'}</td>
                  <td><StatusBadge status={c.status} /></td>
                  <td className="muted">{ago(c.updatedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </>
  )
}

function CreateForm({ onDone }: { onDone: (id?: string) => void }) {
  const { site } = useSite()
  const [type, setType] = useState<'NEW_PAGE' | 'OPTIMIZE_PAGE'>('NEW_PAGE')
  const [keyword, setKeyword] = useState('')
  const [secondary, setSecondary] = useState('')
  const [targetUrl, setTargetUrl] = useState('')
  const [brief, setBrief] = useState('')
  const pages = useQuery({
    queryKey: ['pages', site.lastCrawl?.id],
    queryFn: () => api<{ items: CrawlPage[] }>(`/api/crawls/${site.lastCrawl!.id}/pages?size=200`),
    enabled: type === 'OPTIMIZE_PAGE' && !!site.lastCrawl,
  })
  const create = useMutation({
    mutationFn: () => post<ContentItem>(`/api/sites/${site.id}/content`, {
      type, targetKeyword: keyword,
      secondaryKeywords: secondary.split(',').map(s => s.trim()).filter(Boolean),
      targetUrl: type === 'OPTIMIZE_PAGE' ? targetUrl : null, brief: brief || null,
    }),
    onSuccess: c => onDone(c.id),
  })
  const submit = (e: FormEvent) => { e.preventDefault(); create.mutate() }
  return (
    <form className="card card-pad stack" onSubmit={submit}>
      <div className="spread"><h2>Request a page</h2>
        <div className="seg">
          <button type="button" className={type === 'NEW_PAGE' ? 'on' : ''} onClick={() => setType('NEW_PAGE')}>New page</button>
          <button type="button" className={type === 'OPTIMIZE_PAGE' ? 'on' : ''} onClick={() => setType('OPTIMIZE_PAGE')}>Improve existing page</button>
        </div>
      </div>
      <div className="grid cols-2">
        <label className="field">Target keyword<input required maxLength={200} value={keyword} onChange={e => setKeyword(e.target.value)} placeholder="e.g. emergency plumber amsterdam" /></label>
        <label className="field">Secondary keywords (comma separated)<input value={secondary} onChange={e => setSecondary(e.target.value)} /></label>
      </div>
      {type === 'OPTIMIZE_PAGE' && (
        <label className="field">Page to improve
          <select required value={targetUrl} onChange={e => setTargetUrl(e.target.value)}>
            <option value="">Choose a crawled page…</option>
            {pages.data?.items.filter(p => p.statusCode === 200).map(p => <option key={p.id} value={p.url}>{p.url}</option>)}
          </select>
        </label>
      )}
      <label className="field">Brief (optional)<textarea maxLength={4000} value={brief} onChange={e => setBrief(e.target.value)} placeholder="Anything the writer should know: offers, angle, what to avoid" /></label>
      <ErrorText error={create.error} />
      <div className="row">
        <button className="btn primary" disabled={create.isPending}>Write page</button>
        <button type="button" className="btn" onClick={() => onDone()}>Cancel</button>
        <span className="faint">At most 4 AI calls: draft, editor review, one revision, second review.</span>
      </div>
    </form>
  )
}

export function ContentDetail() {
  const { contentId } = useParams()
  const { site, refetch } = useSite()
  const qc = useQueryClient()
  const [revise, setRevise] = useState('')
  const [note, setNote] = useState('')
  const q = useQuery({
    queryKey: ['content-item', contentId],
    queryFn: () => api<ContentItem>(`/api/content/${contentId}`),
    refetchInterval: q => ['QUEUED', 'GENERATING', 'PUBLISHING'].includes(q.state.data?.status ?? '') ? 1500 : false,
  })
  const cms = useQuery({ queryKey: ['cms', site.id], queryFn: () => api<CmsConnection | null>(`/api/sites/${site.id}/cms`).catch(() => null) })
  const action = useMutation({
    mutationFn: ({ path, body }: { path: string; body?: unknown }) => post<ContentItem>(`/api/content/${contentId}/${path}`, body),
    onSuccess: c => { qc.setQueryData(['content-item', contentId], c); setRevise(''); setNote(''); refetch(); qc.invalidateQueries({ queryKey: ['content', site.id] }) },
  })

  if (q.isLoading) return <Spinner label="Loading" />
  const c = q.data
  if (!c) return <ErrorText error={q.error} />
  const v = c.current
  const working = ['QUEUED', 'GENERATING', 'PUBLISHING'].includes(c.status)
  const hard = v?.quality.checks.filter(k => k.level === 'HARD') ?? []
  const soft = v?.quality.checks.filter(k => k.level === 'SOFT') ?? []
  const review = v?.quality.review

  return (
    <>
      <div className="spread">
        <div>
          <Link to=".." relative="path" className="small">← All content</Link>
          <h2 style={{ fontSize: 18, marginTop: 6 }}>{c.targetKeyword}</h2>
          <div className="row faint" style={{ marginTop: 4 }}>
            <StatusBadge status={c.status} />
            {c.type === 'NEW_PAGE' ? 'New page' : <>Improves <a href={c.targetUrl!} target="_blank" rel="noreferrer">{c.targetUrl}</a></>}
            {v && <> · version {v.version} by {v.source === 'AI' ? `AI (${v.llmCalls} calls)` : 'you'} · {dateTime(v.createdAt)}</>}
          </div>
        </div>
        {c.publishedUrl && <a className="btn" href={c.publishedUrl} target="_blank" rel="noreferrer">View on site</a>}
      </div>
      {working && <div className="card card-pad"><Spinner label={c.status === 'PUBLISHING' ? 'Publishing to WordPress…' : 'Writing, checking and reviewing…'} /></div>}
      {c.error && <div className="card card-pad"><p className="error">{c.error}</p></div>}
      {c.reviewNote && <div className="card card-pad small"><b>Review note: </b>{c.reviewNote}</div>}

      {v && (
        <div className="grid cols-3">
          <div className="span-2 stack">
            <Card title="Search result preview">
              <div className="serp">
                <div className="u">{site.host} › {v.draft.slug}</div>
                <div className="t">{v.draft.title}</div>
                <div className="d">{v.draft.metaDescription}</div>
              </div>
            </Card>
            <Card title="Page" hint="Sanitized HTML as it will be published">
              <iframe title="Page preview" sandbox="" style={{ width: '100%', height: 620, border: '1px solid var(--line)', borderRadius: 8, background: '#fff' }}
                srcDoc={`<style>body{font:16px/1.65 Georgia,serif;color:#1c1c1c;padding:8px 22px;max-width:720px}h1,h2{font-family:system-ui,sans-serif}h1{font-size:26px}h2{font-size:19px;margin-top:26px}a{color:#1a5fb4}</style><h1>${escapeHtml(v.draft.h1)}</h1>${v.draft.bodyHtml}<h2>FAQ</h2>${v.draft.faq.map(f => `<p><b>${escapeHtml(f.question)}</b><br>${escapeHtml(f.answer)}</p>`).join('')}`} />
            </Card>
          </div>
          <div className="stack">
            <Card title="Decision">
              <div className="stack">
                {c.status === 'NEEDS_REVIEW' && (
                  <>
                    <label className="field">Note (optional)<input value={note} onChange={e => setNote(e.target.value)} /></label>
                    <div className="row">
                      <button className="btn primary" disabled={action.isPending} onClick={() => action.mutate({ path: 'approve', body: { note: note || null } })}>Approve</button>
                      <button className="btn danger" disabled={action.isPending} onClick={() => action.mutate({ path: 'reject', body: { note: note || null } })}>Reject</button>
                    </div>
                  </>
                )}
                {c.status === 'APPROVED' && (
                  cms.data ? (
                    <button className="btn primary" disabled={action.isPending} onClick={() => action.mutate({ path: 'publish' })}>
                      {c.type === 'OPTIMIZE_PAGE' ? 'Send to WordPress as draft' : 'Publish to WordPress'}
                    </button>
                  ) : <p className="muted small">Approved. <Link to="../../settings" relative="path">Connect WordPress</Link> to publish.</p>
                )}
                {['NEEDS_REVIEW', 'APPROVED', 'REJECTED'].includes(c.status) && (
                  <div className="stack divider" style={{ paddingTop: 12 }}>
                    <label className="field">Ask the AI for changes<textarea value={revise} onChange={e => setRevise(e.target.value)} placeholder="e.g. Mention that we also work in Diemen. Shorter intro." /></label>
                    <button className="btn" disabled={!revise.trim() || action.isPending} onClick={() => action.mutate({ path: 'revise', body: { instructions: revise } })}>Request revision</button>
                  </div>
                )}
                {c.status === 'PUBLISHED' && <p className="muted small">Published {dateTime(c.updatedAt)}.</p>}
                <ErrorText error={action.error} />
              </div>
            </Card>
            <Card title={`Quality ${v.qualityScore}/100`} hint={v.hardChecksPassed ? 'All required checks pass' : 'Some required checks fail'}>
              <ul className="check-list">
                {[...hard, ...soft].map(k => (
                  <li key={k.code}>
                    <span className={k.passed ? 'icon-ok' : k.level === 'HARD' ? 'icon-bad' : 'icon-warn'} aria-label={k.passed ? 'passed' : 'failed'}>{k.passed ? '✓' : k.level === 'HARD' ? '✕' : '!'}</span>
                    <span>{k.passed ? checkLabel(k.code) : k.message}{k.level === 'HARD' && <span className="faint"> · required</span>}</span>
                  </li>
                ))}
              </ul>
            </Card>
            {review && (
              <Card title="AI editor" hint={`Brand fit ${review.brandFitScore}/10`}>
                <div className="stack small">
                  <div><Badge tone={review.verdict === 'PASS' ? 'good' : 'warn'}>{review.verdict === 'PASS' ? 'Pass' : 'Needs revision'}</Badge></div>
                  {[...review.toneIssues, ...review.otherIssues].map(i => <p key={i}>• {i}</p>)}
                  {review.unsupportedClaims.map(u => <p key={u.claim}>• Unsupported: “{u.claim}” <span className="muted">({u.reason})</span></p>)}
                  {review.toneIssues.length + review.otherIssues.length + review.unsupportedClaims.length === 0 && <p className="muted">No issues found.</p>}
                </div>
              </Card>
            )}
          </div>
        </div>
      )}
    </>
  )
}

function escapeHtml(s: string) {
  return s.replace(/[&<>"']/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[ch]!)
}

/** Check messages describe the failure; a passed check shows its name instead. */
function checkLabel(code: string) {
  const t = code.toLowerCase().replace(/_/g, ' ').replace(/\bh1\b/, 'H1').replace(/\bh2\b/, 'H2')
  return t.charAt(0).toUpperCase() + t.slice(1)
}
