import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { api, del, put, type CmsConnection, type ReviewMode, type Site } from '../api'
import { Badge, Card, ErrorText, dateTime } from '../components/ui'
import { useSite } from './SiteLayout'

const MODES: { value: ReviewMode; title: string; text: string }[] = [
  { value: 'APPROVE_ALL', title: 'Approve everything', text: 'Every page waits for you. Safest start.' },
  { value: 'SPOT_CHECK', title: 'Spot check', text: 'A share of pages waits for you; the rest goes out when all checks pass.' },
  { value: 'AUTOPILOT', title: 'Autopilot', text: 'Pages that pass every check and the AI editor are published without you.' },
]

export default function SettingsTab() {
  const { site: overview, refetch } = useSite()
  const qc = useQueryClient()
  const navigate = useNavigate()
  const site = useQuery({ queryKey: ['site', overview.id], queryFn: () => api<Site>(`/api/sites/${overview.id}`) })
  return (
    <div className="grid cols-2">
      {site.data && <ReviewSettings site={site.data} onSaved={() => qc.invalidateQueries({ queryKey: ['site', overview.id] })} />}
      <GeoSettings enabled={overview.geoEnabled} samples={overview.geoSamples} siteId={overview.id} onSaved={refetch} />
      <WordPress siteId={overview.id} />
      <Card title="Delete site" hint="Removes crawls, audits, content and tracking data for this site">
        <button className="btn danger" onClick={async () => {
          if (!confirm(`Delete ${overview.host} and all its data?`)) return
          await del(`/api/sites/${overview.id}`)
          qc.invalidateQueries()
          navigate('/')
        }}>Delete {overview.host}</button>
      </Card>
    </div>
  )
}

function ReviewSettings({ site, onSaved }: { site: Site; onSaved: () => void }) {
  const [mode, setMode] = useState(site.reviewMode)
  const [percent, setPercent] = useState(site.spotCheckPercent)
  const [publish, setPublish] = useState(site.publishStatus)
  const save = useMutation({ mutationFn: () => put(`/api/sites/${site.id}/settings`, { reviewMode: mode, spotCheckPercent: percent, publishStatus: publish }), onSuccess: onSaved })
  return (
    <Card title="Review and publishing">
      <div className="stack">
        {MODES.map(m => (
          <label key={m.value} className="check" style={{ alignItems: 'flex-start' }}>
            <input type="radio" name="mode" checked={mode === m.value} onChange={() => setMode(m.value)} style={{ minHeight: 0, marginTop: 4 }} />
            <span><b>{m.title}</b><br /><span className="muted small">{m.text}</span></span>
          </label>
        ))}
        {mode === 'SPOT_CHECK' && (
          <label className="field">Share of pages you review: {percent}%
            <input type="range" min={0} max={100} step={5} value={percent} onChange={e => setPercent(+e.target.value)} />
          </label>
        )}
        <label className="field">New pages go to WordPress as
          <select value={publish} onChange={e => setPublish(e.target.value as Site['publishStatus'])}>
            <option value="DRAFT">Draft (you press publish in WordPress)</option>
            <option value="LIVE">Live page</option>
          </select>
        </label>
        <p className="faint">Improvements to existing pages are always sent as a draft.</p>
        <ErrorText error={save.error} />
        <div className="row"><button className="btn primary" disabled={save.isPending} onClick={() => save.mutate()}>Save</button>{save.isSuccess && <span className="muted small">Saved</span>}</div>
      </div>
    </Card>
  )
}

function GeoSettings({ enabled, samples, siteId, onSaved }: { enabled: boolean; samples: number; siteId: string; onSaved: () => void }) {
  const [on, setOn] = useState(enabled)
  const [n, setN] = useState(samples)
  const save = useMutation({ mutationFn: () => put(`/api/sites/${siteId}/geo/settings`, { enabled: on, samplesPerPrompt: n }), onSuccess: onSaved })
  return (
    <Card title="AI visibility tracking">
      <div className="stack">
        <label className="check"><input type="checkbox" checked={on} onChange={e => setOn(e.target.checked)} style={{ minHeight: 0 }} />Run every week (Monday morning)</label>
        <label className="field">Times each question is asked: {n}
          <input type="range" min={1} max={5} value={n} onChange={e => setN(+e.target.value)} />
        </label>
        <p className="faint">More samples give a narrower range but cost more: about $0.003 per answer with the default model.</p>
        <ErrorText error={save.error} />
        <div className="row"><button className="btn primary" disabled={save.isPending} onClick={() => save.mutate()}>Save</button>{save.isSuccess && <span className="muted small">Saved</span>}</div>
      </div>
    </Card>
  )
}

function WordPress({ siteId }: { siteId: string }) {
  const qc = useQueryClient()
  const key = ['cms', siteId]
  const cms = useQuery({ queryKey: key, queryFn: () => api<CmsConnection>(`/api/sites/${siteId}/cms`).catch(() => null) })
  const [form, setForm] = useState({ baseUrl: '', username: '', applicationPassword: '' })
  const connect = useMutation({ mutationFn: () => put(`/api/sites/${siteId}/cms`, form), onSuccess: () => qc.invalidateQueries({ queryKey: key }) })
  const disconnect = useMutation({ mutationFn: () => del(`/api/sites/${siteId}/cms`), onSuccess: () => qc.setQueryData(key, null) })
  const set = (k: keyof typeof form) => (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [k]: e.target.value })
  if (cms.data) return (
    <Card title="WordPress">
      <div className="stack">
        <div className="row"><Badge tone="good">Connected</Badge><span className="muted">{cms.data.username} at {cms.data.baseUrl}</span></div>
        <p className="faint">Verified {dateTime(cms.data.verifiedAt)}. The password is stored encrypted and never shown again.</p>
        <div><button className="btn" onClick={() => disconnect.mutate()}>Disconnect</button></div>
      </div>
    </Card>
  )
  return (
    <Card title="WordPress" hint="Use an application password (Users → Profile), not your login password">
      <form className="stack" onSubmit={(e: FormEvent) => { e.preventDefault(); connect.mutate() }}>
        <label className="field">Site address<input required value={form.baseUrl} onChange={set('baseUrl')} placeholder="https://example.nl" /></label>
        <label className="field">Username<input required value={form.username} onChange={set('username')} autoComplete="off" /></label>
        <label className="field">Application password<input required type="password" value={form.applicationPassword} onChange={set('applicationPassword')} autoComplete="new-password" /></label>
        <ErrorText error={connect.error} />
        <div><button className="btn primary" disabled={connect.isPending}>{connect.isPending ? 'Checking…' : 'Connect'}</button></div>
      </form>
    </Card>
  )
}
