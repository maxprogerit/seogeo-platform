import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { api, del, post, put, type GeoAnswer, type GeoBrand, type GeoPrompt, type GeoRun } from '../api'
import { HBars, Legend, LineChart } from '../components/charts'
import { Badge, Card, Empty, ErrorText, Spinner, Stat, StatusBadge, date, dateTime, pct, wilson } from '../components/ui'
import { useSite } from './SiteLayout'

export function GeoTab() {
  const { site, refetch } = useSite()
  const qc = useQueryClient()
  const navigate = useNavigate()
  const runs = useQuery({
    queryKey: ['geo-runs', site.id],
    queryFn: () => api<GeoRun[]>(`/api/sites/${site.id}/geo/runs`),
    refetchInterval: q => q.state.data?.some(r => r.status === 'QUEUED' || r.status === 'RUNNING') ? 1500 : false,
  })
  const latestDone = runs.data?.find(r => r.status === 'COMPLETED' || r.status === 'PARTIAL')
  const latest = useQuery({
    queryKey: ['geo-run', latestDone?.id],
    queryFn: () => api<GeoRun>(`/api/geo/runs/${latestDone!.id}`),
    enabled: !!latestDone,
  })
  const start = useMutation({
    mutationFn: () => post<GeoRun>(`/api/sites/${site.id}/geo/runs`),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['geo-runs', site.id] }) },
  })
  const active = runs.data?.find(r => r.status === 'QUEUED' || r.status === 'RUNNING')
  const s = latest.data?.summary
  const trend = [...(runs.data ?? [])].filter(r => r.status === 'COMPLETED' || r.status === 'PARTIAL').reverse()

  // When a run finishes, refresh the site header data (trend on the overview, counts).
  const wasActive = useRef(false)
  useEffect(() => {
    if (wasActive.current && !active) refetch()
    wasActive.current = !!active
  }, [active, refetch])

  return (
    <>
      <div className="spread">
        <p className="muted" style={{ maxWidth: 720 }}>
          We ask AI assistants the questions your customers ask, several times each, and count how often they name you.
          Answers vary between runs, so every rate comes with a 95% range.
        </p>
        <div className="row">
          {active ? <Spinner label={`Asking… ${active.answers}/${active.plannedAnswers}`} /> : null}
          <button className="btn primary" disabled={!!active || start.isPending || site.activePrompts === 0} onClick={() => start.mutate()}>Run check now</button>
        </div>
      </div>
      <ErrorText error={start.error} />
      {active && <div className="progress" aria-label="Run progress"><i style={{ width: `${(active.answers / Math.max(1, active.plannedAnswers)) * 100}%` }} /></div>}

      {s && latest.data && (
        <>
          <div className="grid cols-4">
            <Stat label="Mentioned in answers" value={pct(s.own.mentionRate)}>
              <p className="faint" style={{ marginTop: 4 }}>95% range {pct(s.own.ciLow)}–{pct(s.own.ciHigh)} · {s.answers} answers</p>
            </Stat>
            <Stat label="Share of voice" value={pct(s.shareOfVoice)}>
              <p className="faint" style={{ marginTop: 4 }}>Your mentions among all tracked brands</p>
            </Stat>
            <Stat label="Average position when named" value={s.own.avgPosition?.toFixed(1) ?? '–'}>
              <p className="faint" style={{ marginTop: 4 }}>1 = named first</p>
            </Stat>
            <Stat label="Answers citing your site" value={s.own.citedAnswers}>
              <p className="faint" style={{ marginTop: 4 }}>Run of {dateTime(latest.data.createdAt)}</p>
            </Stat>
          </div>

          <div className="grid cols-3">
            <Card title="Trend" className="span-2" hint="Each point is one run">
              {trend.length < 2 ? <Empty title="One run so far">The trend appears after the second run.</Empty> : (
                <div className="stack">
                  <Legend items={[
                    { label: 'Mentioned in answers', color: 'var(--series-1)' },
                    { label: 'Share of voice', color: 'var(--series-2)' },
                    { label: '95% range', color: 'var(--series-1)', kind: 'band' },
                  ]} />
                  <LineChart x={trend.map(r => r.createdAt)} xFormat={date} format={v => pct(v)}
                    series={[
                      { key: 'm', label: 'mentioned', color: 'var(--series-1)', values: trend.map(r => r.mentionRate),
                        band: trend.map(r => wilson(Math.round((r.mentionRate ?? 0) * r.answers), r.answers)) },
                      { key: 's', label: 'share of voice', color: 'var(--series-2)', values: trend.map(r => r.shareOfVoice) },
                    ]} />
                </div>
              )}
            </Card>
            <Card title="Who gets named" hint="Mentions in the latest run">
              <HBars format={v => String(v)} rows={s.brands.map(b => ({ label: b.name, value: b.mentions, own: b.own,
                title: `${b.mentions} mentions, named first ${b.firstPlace}×` }))} />
            </Card>
          </div>

          <Card title="By question" hint="Weakest first: these are the questions to write content for"
            action={<Link className="btn sm" to={`runs/${latest.data.id}`}>Read the answers</Link>}>
            <table>
              <thead><tr><th>Question</th><th className="num">Mentioned</th><th>Named most</th></tr></thead>
              <tbody>
                {s.prompts.map(p => (
                  <tr key={p.promptId}>
                    <td>{p.prompt}</td>
                    <td className="num">{pct(p.ownMentionRate)} <span className="faint">of {p.answers}</span></td>
                    <td>{p.leader ?? <span className="faint">nobody tracked</span>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </Card>
        </>
      )}

      <div className="grid cols-2">
        <PromptsCard />
        <BrandsCard candidates={s?.otherNames ?? []} />
      </div>

      {!!runs.data?.length && (
        <Card title="Run history">
          <table>
            <thead><tr><th>Date</th><th>Trigger</th><th className="num">Answers</th><th className="num">Mentioned</th><th className="num">Share of voice</th><th>Status</th></tr></thead>
            <tbody>
              {runs.data.map(r => (
                <tr key={r.id} className="click" onClick={() => navigate(`runs/${r.id}`)}>
                  <td>{dateTime(r.createdAt)}</td>
                  <td className="muted">{r.trigger === 'SCHEDULE' ? 'Weekly' : 'Manual'}</td>
                  <td className="num">{r.answers}/{r.plannedAnswers}</td>
                  <td className="num">{pct(r.mentionRate)}</td>
                  <td className="num">{pct(r.shareOfVoice)}</td>
                  <td><StatusBadge status={r.status} />{r.error && <div className="faint">{r.error}</div>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}
    </>
  )
}

function PromptsCard() {
  const { site, refetch } = useSite()
  const qc = useQueryClient()
  const [text, setText] = useState('')
  const key = ['geo-prompts', site.id]
  const prompts = useQuery({ queryKey: key, queryFn: () => api<GeoPrompt[]>(`/api/sites/${site.id}/geo/prompts`) })
  const done = () => { qc.invalidateQueries({ queryKey: key }); refetch() }
  const add = useMutation({ mutationFn: () => post(`/api/sites/${site.id}/geo/prompts`, { text }), onSuccess: () => { setText(''); done() } })
  const suggest = useMutation({ mutationFn: () => post(`/api/sites/${site.id}/geo/prompts/suggest`), onSuccess: done })
  const toggle = useMutation({ mutationFn: (p: GeoPrompt) => put(`/api/geo/prompts/${p.id}`, { text: p.text, active: !p.active }), onSuccess: done })
  const remove = useMutation({ mutationFn: (id: string) => del(`/api/geo/prompts/${id}`), onSuccess: done })
  const submit = (e: FormEvent) => { e.preventDefault(); add.mutate() }
  const activeCount = prompts.data?.filter(p => p.active).length ?? 0
  return (
    <Card title={`Questions (${activeCount} active)`} hint="Asked without your name: we measure whether the assistant brings you up"
      action={<button className="btn sm" disabled={suggest.isPending || site.brandProfileStatus !== 'READY'} onClick={() => suggest.mutate()}>{suggest.isPending ? 'Thinking…' : 'Suggest with AI'}</button>}>
      <div className="stack">
        <form className="row" onSubmit={submit}>
          <input style={{ flex: 1 }} value={text} onChange={e => setText(e.target.value)} placeholder="e.g. best plumber in amsterdam" maxLength={500} required aria-label="New question" />
          <button className="btn" disabled={add.isPending}>Add</button>
        </form>
        <ErrorText error={add.error ?? suggest.error ?? toggle.error} />
        {!prompts.data?.length ? <p className="muted small">No questions yet.</p> : (
          <ul className="stack" style={{ listStyle: 'none', padding: 0, margin: 0, gap: 6 }}>
            {prompts.data.map(p => (
              <li key={p.id} className="spread" style={{ opacity: p.active ? 1 : 0.55 }}>
                <span>{p.text} {p.source === 'AI' && <span className="faint">· suggested{p.intent ? `, ${p.intent.replace('_', ' ')}` : ''}</span>}</span>
                <span className="row" style={{ flexWrap: 'nowrap' }}>
                  <button className="btn sm ghost" onClick={() => toggle.mutate(p)}>{p.active ? 'Pause' : 'Resume'}</button>
                  <button className="btn sm ghost" aria-label={`Delete ${p.text}`} onClick={() => remove.mutate(p.id)}>✕</button>
                </span>
              </li>
            ))}
          </ul>
        )}
      </div>
    </Card>
  )
}

function BrandsCard({ candidates }: { candidates: { name: string; answers: number }[] }) {
  const { site } = useSite()
  const qc = useQueryClient()
  const key = ['geo-brands', site.id]
  const [name, setName] = useState('')
  const [aliases, setAliases] = useState('')
  const brands = useQuery({ queryKey: key, queryFn: () => api<GeoBrand[]>(`/api/sites/${site.id}/geo/brands`) })
  const add = useMutation({
    mutationFn: () => post(`/api/sites/${site.id}/geo/brands`, { name, aliases: aliases.split(',').map(a => a.trim()).filter(Boolean), domain: null }),
    onSuccess: () => { setName(''); setAliases(''); qc.invalidateQueries({ queryKey: key }) },
  })
  const adopt = useMutation({
    mutationFn: (n: string) => post(`/api/sites/${site.id}/geo/brands`, { name: n, aliases: [], domain: null }),
    onSuccess: () => qc.invalidateQueries({ queryKey: key }),
  })
  const tracked = new Set((brands.data ?? []).map(b => b.name.toLowerCase()))
  const fresh = candidates.filter(c => !tracked.has(c.name.toLowerCase()))
  const remove = useMutation({ mutationFn: (id: string) => del(`/api/geo/brands/${id}`), onSuccess: () => qc.invalidateQueries({ queryKey: key }) })
  return (
    <Card title="Tracked brands" hint="Your brand comes from the brand profile; add competitors to compare">
      <div className="stack">
        <form className="row" onSubmit={e => { e.preventDefault(); add.mutate() }}>
          <input style={{ flex: 1, minWidth: 140 }} value={name} onChange={e => setName(e.target.value)} placeholder="Competitor name" required aria-label="Competitor name" />
          <input style={{ flex: 1, minWidth: 140 }} value={aliases} onChange={e => setAliases(e.target.value)} placeholder="Other names, comma separated" aria-label="Aliases" />
          <button className="btn" disabled={add.isPending}>Add</button>
        </form>
        {fresh.length > 0 && (
          <div className="stack" style={{ gap: 6 }}>
            <p className="small muted" style={{ margin: 0 }}>Also named by AI in the latest run. Check that each is a real competitor, not a directory, before adding.</p>
            <div className="row" style={{ flexWrap: 'wrap', gap: 6 }}>
              {fresh.map(c => (
                <button key={c.name} className="btn sm" disabled={adopt.isPending} onClick={() => adopt.mutate(c.name)}
                  title={`Named in ${c.answers} answers`}>+ {c.name} <span className="faint">{c.answers}</span></button>
              ))}
            </div>
          </div>
        )}
        <ErrorText error={add.error ?? remove.error ?? adopt.error} />
        {!brands.data?.length ? <p className="muted small">Your brand is added on the first run.</p> : (
          <ul className="stack" style={{ listStyle: 'none', padding: 0, margin: 0, gap: 6 }}>
            {brands.data.map(b => (
              <li key={b.id} className="spread">
                <span><b>{b.name}</b> {b.own && <Badge tone="info">you</Badge>}
                  {(b.aliases.length > 0 || b.domain) && <span className="faint"> · also matches {[...b.aliases, b.domain].filter(Boolean).join(', ')}</span>}</span>
                {!b.own && <button className="btn sm ghost" aria-label={`Remove ${b.name}`} onClick={() => remove.mutate(b.id)}>✕</button>}
              </li>
            ))}
          </ul>
        )}
      </div>
    </Card>
  )
}

/** Highlights tracked brand names inside an answer; text is split, never injected as HTML. */
function Highlighted({ text, mentions }: { text: string; mentions: GeoAnswer['mentions'] }) {
  if (!mentions.length) return <>{text}</>
  const names = mentions.map(m => ({ n: m.name.replace(/\s+(B\.?V\.?|GmbH|Ltd\.?|Inc\.?|LLC)$/i, ''), own: m.own }))
  const re = new RegExp(`(${names.map(n => n.n.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|')})`, 'gi')
  const parts: ReactNode[] = []
  text.split(re).forEach((part, i) => {
    const hit = names.find(n => n.n.toLowerCase() === part.toLowerCase())
    parts.push(hit ? <mark key={i} className={hit.own ? '' : 'comp'}>{part}</mark> : part)
  })
  return <>{parts}</>
}

export function GeoRunPage() {
  const { runId } = useParams()
  const [onlyMissing, setOnlyMissing] = useState(false)
  const run = useQuery({ queryKey: ['geo-run', runId], queryFn: () => api<GeoRun>(`/api/geo/runs/${runId}`) })
  const answers = useQuery({ queryKey: ['geo-answers', runId], queryFn: () => api<GeoAnswer[]>(`/api/geo/runs/${runId}/answers`) })
  if (run.isLoading || answers.isLoading) return <Spinner label="Loading" />
  if (!run.data) return <ErrorText error={run.error} />
  const byPrompt = new Map<string, GeoAnswer[]>()
  answers.data?.forEach(a => byPrompt.set(a.prompt, [...(byPrompt.get(a.prompt) ?? []), a]))
  return (
    <>
      <div className="spread">
        <div>
          <Link to="../.." relative="path" className="small">← AI visibility</Link>
          <h2 style={{ fontSize: 18, marginTop: 6 }}>Run of {dateTime(run.data.createdAt)}</h2>
          <div className="row faint" style={{ marginTop: 4 }}>
            <StatusBadge status={run.data.status} /> {run.data.answers} answers · {run.data.engines.join(', ')} · {run.data.samples} per question
            · mentioned {pct(run.data.mentionRate)}
          </div>
        </div>
        <label className="check"><input type="checkbox" checked={onlyMissing} onChange={e => setOnlyMissing(e.target.checked)} />Only answers without you</label>
      </div>
      {[...byPrompt.entries()].map(([prompt, list]) => {
        const shown = list.filter(a => !onlyMissing || a.ownPosition == null)
        if (!shown.length) return null
        const hits = list.filter(a => a.ownPosition != null).length
        return (
          <Card key={prompt} title={`“${prompt}”`} hint={`Named in ${hits} of ${list.length} answers`}>
            <div className="grid cols-3">
              {shown.map(a => (
                <div key={a.id} className="stack" style={{ gap: 6 }}>
                  <div className="row small">
                    <span className="faint">#{a.sample} · {a.model}</span>
                    {a.ownPosition != null ? <Badge tone="good">Named #{a.ownPosition}</Badge> : <Badge tone="neutral">Not named</Badge>}
                    {a.ownCited && <Badge tone="info">Cites your site</Badge>}
                  </div>
                  <div className="answer"><Highlighted text={a.answer.replace(/\*\*/g, '')} mentions={a.mentions} /></div>
                </div>
              ))}
            </div>
          </Card>
        )
      })}
      {!byPrompt.size && <div className="card"><Empty title="No answers in this run" /></div>}
    </>
  )
}
