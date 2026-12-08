import { useQuery } from '@tanstack/react-query'
import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { api, auth, type Meta, type Site } from '../api'

export function useMeta() {
  return useQuery({ queryKey: ['meta'], queryFn: () => api<Meta>('/api/meta'), staleTime: Infinity })
}

export function SimulatedBanner() {
  const { data } = useMeta()
  if (!data?.simulatedAi) return null
  return (
    <div className="banner" role="note">
      <b>Demo mode.</b> AI output is simulated by an offline mock (no OpenAI key configured). Crawling, checks,
      scoring, mention detection and costs run for real; generated texts and assistant answers are templates.
    </div>
  )
}

export default function Layout() {
  const navigate = useNavigate()
  const sites = useQuery({ queryKey: ['sites'], queryFn: () => api<Site[]>('/api/sites') })
  return (
    <div className="app">
      <aside className="sidebar">
        <NavLink to="/" className="brand"><img src="/favicon.svg" width={24} height={24} alt="" />SeoGeo</NavLink>
        <nav className="nav" aria-label="Main">
          <NavLink to="/" end>Sites</NavLink>
          <NavLink to="/usage">AI usage &amp; costs</NavLink>
          {!!sites.data?.length && <div className="nav-label">Your sites</div>}
          {sites.data?.map(s => (
            <NavLink key={s.id} to={`/sites/${s.id}`}>{s.name || s.host}</NavLink>
          ))}
        </nav>
        <div className="sidebar-foot">
          <button className="btn sm" onClick={() => { auth.clear(); navigate('/login') }}>Log out</button>
        </div>
      </aside>
      <div className="main">
        <SimulatedBanner />
        <div className="content"><Outlet /></div>
      </div>
    </div>
  )
}
