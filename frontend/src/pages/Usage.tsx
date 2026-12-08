import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { api, type DailyUsage, type Usage } from '../api'
import { ColumnChart } from '../components/charts'
import { Card, Empty, Spinner, Stat, compact, date, usd } from '../components/ui'

const PURPOSE: Record<string, string> = {
  brand_profile: 'Brand profile', content_draft: 'Writing pages', content_review: 'AI editor review',
  geo_tracking: 'AI visibility answers', geo_prompt_suggest: 'Question suggestions',
}

export default function UsagePage() {
  const [days, setDays] = useState(30)
  const usage = useQuery({ queryKey: ['usage', days], queryFn: () => api<Usage>(`/api/usage/llm?days=${days}`), placeholderData: p => p })
  const daily = useQuery({ queryKey: ['usage-daily', days], queryFn: () => api<DailyUsage>(`/api/usage/llm/daily?days=${days}`), placeholderData: p => p })
  const calls = usage.data?.lines.reduce((a, l) => a + l.calls, 0) ?? 0
  const failed = usage.data?.lines.reduce((a, l) => a + l.failed, 0) ?? 0
  const tokens = usage.data?.lines.reduce((a, l) => a + l.inputTokens + l.outputTokens, 0) ?? 0
  return (
    <>
      <div className="page-head">
        <div><h1>AI usage and costs</h1><p className="sub">Every AI call is logged with tokens and cost. A daily budget per workspace stops runaway spending.</p></div>
      </div>
      <div className="seg" role="group" aria-label="Period">
        {[7, 30, 90].map(d => <button key={d} className={days === d ? 'on' : ''} onClick={() => setDays(d)}>Last {d} days</button>)}
      </div>
      {!usage.data || !daily.data ? <Spinner label="Loading" /> : (
        <div className="stack" style={{ gap: 20, opacity: usage.isFetching ? 0.6 : 1, transition: 'opacity 150ms' }}>
          <div className="grid cols-4">
            <Stat label={`Cost, last ${days} days`} value={usd(usage.data.totalCostUsd)} />
            <Stat label="AI calls" value={compact(calls)}><p className="faint" style={{ marginTop: 4 }}>{failed} failed</p></Stat>
            <Stat label="Tokens" value={compact(tokens)} />
            <Stat label="Today vs daily budget" value={`${usd(daily.data.todayCostUsd)}`}>
              <div className="meter"><i style={{ width: `${Math.min(100, (daily.data.todayCostUsd / daily.data.dailyBudgetUsd) * 100)}%` }} /></div>
              <p className="faint" style={{ marginTop: 6 }}>of {usd(daily.data.dailyBudgetUsd)}</p>
            </Stat>
          </div>
          <Card title="Cost per day" hint="UTC days">
            <ColumnChart x={daily.data.days.map(d => d.day)} values={daily.data.days.map(d => d.costUsd)} format={usd}
              xFormat={date} tip={i => <div className="faint">{daily.data!.days[i].calls} calls</div>} />
          </Card>
          <Card title="By task and model">
            {!usage.data.lines.length ? <Empty title="No AI calls in this period" /> : (
              <table>
                <thead><tr><th>Task</th><th>Model</th><th className="num">Calls</th><th className="num">Input tokens</th><th className="num">Output tokens</th><th className="num">Cost</th></tr></thead>
                <tbody>
                  {usage.data.lines.map(l => (
                    <tr key={l.purpose + l.model}>
                      <td>{PURPOSE[l.purpose] ?? l.purpose}</td>
                      <td className="muted mono">{l.model}</td>
                      <td className="num">{l.calls}{l.failed > 0 && <span className="faint"> ({l.failed} failed)</span>}</td>
                      <td className="num">{l.inputTokens.toLocaleString()}</td>
                      <td className="num">{l.outputTokens.toLocaleString()}</td>
                      <td className="num">{usd(l.costUsd)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </Card>
        </div>
      )}
    </>
  )
}
