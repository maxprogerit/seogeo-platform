import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api, post, type Site, type SiteOverview } from '../api'
import { Badge, Empty, ErrorText, Spinner, pct, scoreTone } from '../components/ui'

export default function SitesPage() {
  const qc = useQueryClient()
  const navigate = useNavigate()
  const { data, isLoading } = useQuery({ queryKey: ['dashboard'], queryFn: () => api<SiteOverview[]>('/api/dashboard') })
  const [url, setUrl] = useState('')
  const add = useMutation({
    mutationFn: async () => {
      const site = await post<Site>('/api/sites', { url })
      await post(`/api/sites/${site.id}/crawls`, { maxPages: 100 })
      return site
    },
    onSuccess: site => {
      qc.invalidateQueries({ queryKey: ['sites'] })
      qc.invalidateQueries({ queryKey: ['dashboard'] })
      navigate(`/sites/${site.id}`)
    },
  })
  const submit = (e: FormEvent) => { e.preventDefault(); add.mutate() }

  return (
    <>
      <div className="page-head">
        <div><h1>Sites</h1><p className="sub">Search health and AI visibility for every site in this workspace.</p></div>
      </div>
      <form className="card card-pad row" onSubmit={submit}>
        <input style={{ flex: 1, minWidth: 220 }} placeholder="Website address, e.g. example.nl" value={url}
          onChange={e => setUrl(e.target.value)} required aria-label="Website address" />
        <button className="btn primary" disabled={add.isPending}>{add.isPending ? 'Adding…' : 'Add site and crawl'}</button>
        <ErrorText error={add.error} />
      </form>
      {isLoading ? <Spinner label="Loading" /> : !data?.length ? (
        <div className="card"><Empty title="No sites yet">Add a website above. We crawl it, audit it and build a brand profile.</Empty></div>
      ) : (
        <div className="card">
          <table>
            <thead><tr>
              <th>Site</th><th className="num">SEO score</th><th className="num">AI visibility</th>
              <th className="num">Share of voice</th><th className="num">To review</th><th>Last crawl</th>
            </tr></thead>
            <tbody>
              {data.map(s => {
                const last = s.geoTrend.at(-1)
                const review = s.content.NEEDS_REVIEW ?? 0
                return (
                  <tr key={s.id} className="click" onClick={() => navigate(`/sites/${s.id}`)}>
                    <td><Link to={`/sites/${s.id}`} onClick={e => e.stopPropagation()}><b>{s.name || s.host}</b></Link><div className="faint">{s.url}</div></td>
                    <td className="num">{s.audit?.score != null ? <Badge tone={scoreTone(s.audit.score)}>{s.audit.score}</Badge> : '–'}</td>
                    <td className="num">{pct(last?.mentionRate)}</td>
                    <td className="num">{pct(last?.shareOfVoice)}</td>
                    <td className="num">{review ? <Badge tone="warn">{review}</Badge> : '0'}</td>
                    <td>{s.lastCrawl ? <span className="muted">{s.lastCrawl.status === 'COMPLETED' ? `${s.lastCrawl.pagesCrawled} pages` : s.lastCrawl.status.toLowerCase()}</span> : '–'}</td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}
