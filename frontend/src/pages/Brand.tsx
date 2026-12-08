import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { ApiError, api, post, put, type BrandProfile, type BrandProfileData } from '../api'
import { Badge, Card, Empty, ErrorText, Spinner, StatusBadge, dateTime } from '../components/ui'
import { useSite } from './SiteLayout'

export default function BrandTab() {
  const { site, refetch } = useSite()
  const qc = useQueryClient()
  const [editing, setEditing] = useState<string | null>(null)
  const q = useQuery({
    queryKey: ['brand', site.id, site.brandProfileVersion, site.brandProfileStatus],
    queryFn: async () => {
      try {
        return await api<BrandProfile>(`/api/sites/${site.id}/brand-profile`)
      } catch (e) {
        if (e instanceof ApiError && e.status === 404) return null
        throw e
      }
    },
  })
  const generate = useMutation({ mutationFn: () => post(`/api/sites/${site.id}/brand-profile`), onSuccess: () => refetch() })
  const save = useMutation({
    mutationFn: (data: BrandProfileData) => put(`/api/sites/${site.id}/brand-profile`, data),
    onSuccess: () => { setEditing(null); refetch(); qc.invalidateQueries({ queryKey: ['brand', site.id] }) },
  })
  const busy = site.brandProfileStatus === 'QUEUED' || site.brandProfileStatus === 'RUNNING'
  const p = q.data?.profile

  const header = (
    <div className="spread">
      <p className="muted">
        The brand profile is what every generated page and AI check is based on. Each fact links to the page it came from;
        claims that cannot be traced to the site are removed before saving.
      </p>
      <div className="row">
        {p && !editing && <button className="btn" onClick={() => setEditing(JSON.stringify(p, null, 2))}>Edit</button>}
        <button className="btn primary" disabled={busy || generate.isPending || site.lastCrawl?.status !== 'COMPLETED'}
          onClick={() => generate.mutate()}>{q.data ? 'Regenerate' : 'Generate'}</button>
      </div>
    </div>
  )

  if (q.isLoading) return <Spinner label="Loading" />
  if (busy) return <>{header}<div className="card"><Empty title="Reading the site…"><Spinner /></Empty></div></>
  if (!q.data || !p) return (
    <>{header}<ErrorText error={generate.error} />
      <div className="card"><Empty title={q.data?.status === 'FAILED' ? 'Generation failed' : 'No brand profile yet'}>
        {q.data?.error ?? (site.lastCrawl?.status === 'COMPLETED' ? 'Generate it from the crawled pages.' : 'Crawl the site first.')}
      </Empty></div></>
  )

  if (editing != null) {
    let parsed: BrandProfileData | null = null
    let parseError: string | null = null
    try { parsed = JSON.parse(editing) } catch (e) { parseError = (e as Error).message }
    return (
      <>{header}
        <Card title="Edit brand profile" hint="Saved as a new version; the AI version stays in the history">
          <div className="stack">
            <textarea className="mono" style={{ minHeight: 420 }} value={editing} onChange={e => setEditing(e.target.value)} aria-label="Brand profile JSON" />
            {parseError && <p className="error">Invalid JSON: {parseError}</p>}
            <ErrorText error={save.error} />
            <div className="row">
              <button className="btn primary" disabled={!parsed || save.isPending} onClick={() => parsed && save.mutate(parsed)}>Save as new version</button>
              <button className="btn" onClick={() => setEditing(null)}>Cancel</button>
            </div>
          </div>
        </Card>
      </>
    )
  }

  return (
    <>
      {header}
      <div className="row faint">
        <StatusBadge status={q.data.status} /> Version {q.data.version} · {q.data.source === 'AI' ? `AI (${q.data.model}, ${q.data.promptVersion})` : 'edited by you'} · {dateTime(q.data.createdAt)}
      </div>
      {q.data.warnings.length > 0 && (
        <Card title="Removed during validation">
          <ul className="small" style={{ margin: 0, paddingLeft: 18 }}>{q.data.warnings.map(w => <li key={w}>{w}</li>)}</ul>
        </Card>
      )}
      <div className="grid cols-3">
        <Card title={p.businessName} className="span-2">
          <div className="stack">
            <p>{p.summary}</p>
            <div className="row small muted">
              <span>Language: <b>{p.language}</b></span>
              <span>Area: <b>{p.serviceArea.isLocalBusiness ? [p.serviceArea.primaryLocation, ...p.serviceArea.areas.filter(a => a !== p.serviceArea.primaryLocation)].filter(Boolean).join(', ') : 'Not local'}</b></span>
            </div>
          </div>
        </Card>
        <Card title="Contact">
          <div className="stack small">
            <span>{p.contact.phone ?? <span className="faint">No phone found</span>}</span>
            <span>{p.contact.email ?? <span className="faint">No email found</span>}</span>
            <span>{p.contact.address ?? <span className="faint">No address found</span>}</span>
          </div>
        </Card>
      </div>
      <div className="grid cols-2">
        <Card title={`Services (${p.services.length})`}>
          <ul className="stack" style={{ listStyle: 'none', padding: 0, margin: 0 }}>
            {p.services.map(s => (
              <li key={s.name}><b>{s.name}</b> <a className="faint" href={s.sourceUrl} target="_blank" rel="noreferrer">source</a><div className="muted small">{s.description}</div></li>
            ))}
          </ul>
        </Card>
        <Card title={`Selling points (${p.usps.length})`}>
          <ul className="stack" style={{ listStyle: 'none', padding: 0, margin: 0 }}>
            {p.usps.map(u => (
              <li key={u.claim}>{u.claim} <a className="faint" href={u.sourceUrl} target="_blank" rel="noreferrer">source</a></li>
            ))}
          </ul>
        </Card>
        <Card title="Tone of voice">
          <div className="stack small">
            <p>{p.toneOfVoice.description}</p>
            <div className="row">{p.toneOfVoice.traits.map(t => <Badge key={t} tone="info">{t}</Badge>)}</div>
            <span className="muted">Formality: {p.toneOfVoice.formality} · addresses reader as: {p.toneOfVoice.addressesReaderAs.replace('_', ' ')}</span>
          </div>
        </Card>
        <Card title="Audiences and gaps">
          <div className="stack small">
            {p.targetAudiences.map(a => <div key={a.name}><b>{a.name}</b>: <span className="muted">{a.needs.join(', ')}</span></div>)}
            {p.missingInformation.length > 0 && (
              <div><b>Missing on the site: </b><span className="muted">{p.missingInformation.join(', ')}</span></div>
            )}
          </div>
        </Card>
      </div>
    </>
  )
}
