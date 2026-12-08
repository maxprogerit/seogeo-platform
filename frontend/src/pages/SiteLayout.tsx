import { useQuery } from '@tanstack/react-query'
import { NavLink, Outlet, useOutletContext, useParams } from 'react-router-dom'
import { api, type SiteOverview } from '../api'
import { ErrorText, Spinner } from '../components/ui'

export type SiteCtx = { site: SiteOverview; refetch: () => void }
export const useSite = () => useOutletContext<SiteCtx>()

export default function SiteLayout() {
  const { siteId } = useParams()
  const q = useQuery({
    queryKey: ['overview', siteId],
    queryFn: () => api<SiteOverview>(`/api/sites/${siteId}/overview`),
    refetchInterval: q => {
      const s = q.state.data
      const busy = s && (s.lastCrawl?.status === 'QUEUED' || s.lastCrawl?.status === 'RUNNING'
        || s.brandProfileStatus === 'QUEUED' || s.brandProfileStatus === 'RUNNING'
        || (s.content.QUEUED ?? 0) + (s.content.GENERATING ?? 0) + (s.content.PUBLISHING ?? 0) > 0)
      return busy ? 1500 : false
    },
  })
  if (q.isLoading) return <Spinner label="Loading site" />
  if (!q.data) return <ErrorText error={q.error ?? 'Site not found'} />
  const s = q.data
  const review = s.content.NEEDS_REVIEW ?? 0
  return (
    <>
      <div className="page-head">
        <div>
          <h1>{s.name || s.host}</h1>
          <p className="sub"><a href={s.url} target="_blank" rel="noreferrer">{s.url}</a></p>
        </div>
      </div>
      <nav className="tabs" aria-label="Site sections">
        <NavLink to="" end>Overview</NavLink>
        <NavLink to="audit">Audit</NavLink>
        <NavLink to="brand">Brand profile</NavLink>
        <NavLink to="content">Content{review > 0 && <span className="count">{review}</span>}</NavLink>
        <NavLink to="visibility">AI visibility</NavLink>
        <NavLink to="settings">Settings</NavLink>
      </nav>
      <Outlet context={{ site: s, refetch: q.refetch } satisfies SiteCtx} />
    </>
  )
}
