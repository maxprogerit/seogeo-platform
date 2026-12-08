import type { FullConfig } from '@playwright/test'
import { DEMO } from './helpers'

type Site = { geoTrend: unknown[]; content: Record<string, number> }

/** The demo workspace is seeded in the background after start-up; wait until all of it is there. */
export default async function globalSetup(config: FullConfig) {
  const base = config.projects[0].use.baseURL!
  const deadline = Date.now() + 180_000
  let last = 'not started'
  while (Date.now() < deadline) {
    try {
      const login = await fetch(`${base}/api/auth/login`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(DEMO),
      })
      if (login.ok) {
        const { accessToken } = await login.json()
        const sites: Site[] = await (await fetch(`${base}/api/dashboard`, { headers: { Authorization: `Bearer ${accessToken}` } })).json()
        const s = sites[0]
        const content = s ? Object.entries(s.content).reduce((n, [k, v]) => k === 'QUEUED' || k === 'GENERATING' ? n : n + v, 0) : 0
        last = `${sites.length} sites, ${s?.geoTrend.length ?? 0} runs, ${content} finished pages`
        if (s && s.geoTrend.length >= 8 && content >= 3) return
      } else {
        last = `login HTTP ${login.status}`
      }
    } catch (e) {
      last = String(e)
    }
    await new Promise(r => setTimeout(r, 2000))
  }
  throw new Error(`Demo workspace not ready after 3 minutes (${last})`)
}
