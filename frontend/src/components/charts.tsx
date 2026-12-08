import { useCallback, useRef, useState, type ReactNode } from 'react'

/* Hand-rolled SVG charts: thin marks, hairline grid, one axis, a crosshair tooltip on lines and a
   per-bar tooltip on columns. Every value shown on hover is also in a table elsewhere on the page. */

function useWidth(): [(el: HTMLDivElement | null) => void, number] {
  const [w, setW] = useState(600)
  const observer = useRef<ResizeObserver | null>(null)
  const ref = useCallback((el: HTMLDivElement | null) => {
    observer.current?.disconnect()
    if (el) {
      observer.current = new ResizeObserver(([e]) => setW(Math.max(240, Math.round(e.contentRect.width))))
      observer.current.observe(el)
    }
  }, [])
  return [ref, w]
}

export type Series = { key: string; label: string; color: string; values: (number | null)[]; band?: [number, number][] }

export function LineChart({ x, series, height = 220, yMax = 1, format, xFormat }: {
  x: string[]; series: Series[]; height?: number; yMax?: number
  format: (v: number) => string; xFormat: (x: string) => string
}) {
  const [ref, width] = useWidth()
  const [hover, setHover] = useState<number | null>(null)
  const m = { top: 12, right: 64, bottom: 26, left: 40 }
  const iw = width - m.left - m.right, ih = height - m.top - m.bottom
  const n = x.length
  const px = (i: number) => m.left + (n <= 1 ? iw / 2 : (i / (n - 1)) * iw)
  const py = (v: number) => m.top + ih - (v / yMax) * ih
  const ticks = [0, 0.25, 0.5, 0.75, 1].map(t => t * yMax)
  const path = (vals: (number | null)[]) =>
    vals.map((v, i) => (v == null ? '' : `${i === 0 || vals[i - 1] == null ? 'M' : 'L'}${px(i)},${py(v)}`)).join('')
  const step = Math.max(1, Math.ceil(n / Math.floor(iw / 70)))

  const onMove = (e: React.PointerEvent<SVGRectElement>) => {
    const r = e.currentTarget.getBoundingClientRect()
    const rel = (e.clientX - r.left) / r.width
    setHover(Math.max(0, Math.min(n - 1, Math.round(rel * (n - 1)))))
  }

  return (
    <div className="chart" ref={ref}>
      <svg width={width} height={height} role="img" aria-label={series.map(s => s.label).join(' and ') + ' over time'}>
        {ticks.map(t => (
          <g key={t}>
            <line x1={m.left} x2={m.left + iw} y1={py(t)} y2={py(t)} stroke={t === 0 ? 'var(--axis)' : 'var(--grid)'} strokeWidth={1} />
            <text x={m.left - 8} y={py(t) + 4} textAnchor="end">{format(t)}</text>
          </g>
        ))}
        {x.map((d, i) => (i % step === 0 || i === n - 1) && (
          <text key={d + i} x={px(i)} y={height - 6} textAnchor="middle">{xFormat(d)}</text>
        ))}
        {series.map(s => s.band && (
          <path key={s.key + 'band'} fill={s.color} opacity={0.1}
            d={s.band.map(([lo], i) => `${i === 0 ? 'M' : 'L'}${px(i)},${py(lo)}`).join('') +
              [...s.band].reverse().map(([, hi], j) => `L${px(n - 1 - j)},${py(hi)}`).join('') + 'Z'} />
        ))}
        {series.map(s => (
          <path key={s.key} d={path(s.values)} fill="none" stroke={s.color} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
        ))}
        {/* end dots + direct end labels */}
        {series.map(s => {
          const i = s.values.length - 1, v = s.values[i]
          return v == null ? null : (
            <g key={s.key + 'end'}>
              <circle cx={px(i)} cy={py(v)} r={4} fill={s.color} stroke="var(--surface)" strokeWidth={2} />
              <text x={px(i) + 9} y={py(v) + 4} style={{ fill: 'var(--ink)', fontWeight: 600 }}>{format(v)}</text>
            </g>
          )
        })}
        {hover != null && (
          <g>
            <line x1={px(hover)} x2={px(hover)} y1={m.top} y2={m.top + ih} stroke="var(--line-strong)" strokeWidth={1} />
            {series.map(s => s.values[hover] != null && (
              <circle key={s.key} cx={px(hover)} cy={py(s.values[hover]!)} r={4} fill={s.color} stroke="var(--surface)" strokeWidth={2} />
            ))}
          </g>
        )}
        <rect x={m.left - 10} y={m.top} width={iw + 20} height={ih} fill="transparent"
          onPointerMove={onMove} onPointerLeave={() => setHover(null)} />
      </svg>
      {hover != null && (
        <div className="tooltip" style={{ left: px(hover), top: Math.min(...series.map(s => s.values[hover] == null ? ih : py(s.values[hover]!))) }}>
          <div className="t-head">{xFormat(x[hover])}</div>
          {series.map(s => (
            <div className="t-row" key={s.key}>
              <i style={{ background: s.color }} /><b>{s.values[hover] == null ? '–' : format(s.values[hover]!)}</b>
              <span className="muted">{s.label}</span>
              {s.band && <span className="faint">({format(s.band[hover][0])}–{format(s.band[hover][1])})</span>}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

export function Legend({ items }: { items: { label: ReactNode; color: string; kind?: 'line' | 'band' }[] }) {
  return (
    <div className="legend">
      {items.map((it, i) => (
        <span key={i}><i className={it.kind === 'band' ? 'rect' : ''} style={{ background: it.color }} />{it.label}</span>
      ))}
    </div>
  )
}

export function ColumnChart({ x, values, height = 180, format, xFormat, tip }: {
  x: string[]; values: number[]; height?: number; format: (v: number) => string; xFormat: (x: string) => string
  tip?: (i: number) => ReactNode
}) {
  const [ref, width] = useWidth()
  const [hover, setHover] = useState<number | null>(null)
  const m = { top: 10, right: 8, bottom: 26, left: 52 }
  const iw = width - m.left - m.right, ih = height - m.top - m.bottom
  const max = niceMax(Math.max(...values, 0))
  const n = x.length, band = iw / Math.max(1, n), bw = Math.min(24, Math.max(3, band - 2))
  const py = (v: number) => m.top + ih - (v / max) * ih
  const ticks = [0, 0.5, 1].map(t => t * max)
  const step = Math.max(1, Math.ceil(n / Math.floor(iw / 60)))
  return (
    <div className="chart" ref={ref}>
      <svg width={width} height={height} role="img" aria-label="Daily values">
        {ticks.map(t => (
          <g key={t}>
            <line x1={m.left} x2={m.left + iw} y1={py(t)} y2={py(t)} stroke={t === 0 ? 'var(--axis)' : 'var(--grid)'} />
            <text x={m.left - 8} y={py(t) + 4} textAnchor="end">{format(t)}</text>
          </g>
        ))}
        {values.map((v, i) => {
          const cx = m.left + band * i + band / 2
          const h = Math.max(0, (v / max) * ih), r = Math.min(4, h)
          const x0 = cx - bw / 2, y0 = m.top + ih
          return (
            <g key={i} onPointerEnter={() => setHover(i)} onPointerLeave={() => setHover(null)}>
              <rect x={cx - band / 2} y={m.top} width={band} height={ih} fill="transparent" />
              {h > 0 && (
                <path fill="var(--series-1)" opacity={hover == null || hover === i ? 1 : 0.55}
                  d={`M${x0},${y0}V${y0 - h + r}Q${x0},${y0 - h} ${x0 + r},${y0 - h}H${x0 + bw - r}Q${x0 + bw},${y0 - h} ${x0 + bw},${y0 - h + r}V${y0}Z`} />
              )}
              {(i % step === 0) && <text x={cx} y={height - 6} textAnchor="middle">{xFormat(x[i])}</text>}
            </g>
          )
        })}
      </svg>
      {hover != null && (
        <div className="tooltip" style={{ left: m.left + band * hover + band / 2, top: py(values[hover]) }}>
          <div className="t-head">{xFormat(x[hover])}</div>
          <div className="t-row"><b>{format(values[hover])}</b></div>
          {tip?.(hover)}
        </div>
      )}
    </div>
  )
}

function niceMax(v: number) {
  if (v <= 0) return 1
  const p = Math.pow(10, Math.floor(Math.log10(v)))
  const f = v / p
  return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * p
}

/** Horizontal bars with the value at the tip; the tracked brand is the only colored bar. */
export function HBars({ rows, format }: {
  rows: { label: string; value: number; own?: boolean; title?: string }[]; format: (v: number) => string
}) {
  const max = Math.max(...rows.map(r => r.value), 0.0001)
  return (
    <div role="list">
      {rows.map(r => (
        <div className="hbar" role="listitem" key={r.label} title={r.title}>
          <span className="truncate" style={{ fontWeight: r.own ? 650 : 400 }}>{r.label}{r.own && <span className="faint"> (you)</span>}</span>
          <div className="track"><div className={`fill ${r.own ? 'own' : ''}`} style={{ width: `${(r.value / max) * 100}%` }} /></div>
          <span className="val">{format(r.value)}</span>
        </div>
      ))}
    </div>
  )
}
