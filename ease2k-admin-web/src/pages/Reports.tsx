import { useCallback, useState } from 'react'
import type { FormEvent } from 'react'
import { Download, Search } from 'lucide-react'
import { api, exportReport } from '../api'
import { Empty, ErrorNotice, Field, Table, money, useOperation, useResource } from '../ui'

type Data = Record<string, string | number | string[] | undefined>
type Range = { begin: string; end: string }
type Series = { key: string; label: string }
type Report = {
  path: string
  title: string
  key: string
  displayKey?: string
  heading: string
  series: Series[]
  currency?: boolean
  totals?: Series[]
}

const reports: Report[] = [
  { path: 'turnoverStatistics', title: '营业额统计', key: 'dateList', heading: '日期', series: [{ key: 'turnoverList', label: '营业额' }], currency: true },
  { path: 'userStatistics', title: '用户统计', key: 'dateList', heading: '日期', series: [{ key: 'totalUserList', label: '总用户' }, { key: 'newUserList', label: '新增用户' }] },
  {
    path: 'ordersStatistics', title: '订单统计', key: 'dateList', heading: '日期',
    series: [{ key: 'orderCountList', label: '全部订单' }, { key: 'validOrderCountList', label: '有效订单' }],
    totals: [{ key: 'totalOrderCount', label: '订单总数' }, { key: 'validOrderCount', label: '有效订单' }, { key: 'orderCompletionRate', label: '完成率' }],
  },
  { path: 'top10', title: '销量前十', key: 'nameList', displayKey: 'itemLabels', heading: '商品', series: [{ key: 'numberList', label: '销量' }] },
]

function localDate(date: Date) {
  return new Intl.DateTimeFormat('sv-SE', { year: 'numeric', month: '2-digit', day: '2-digit' }).format(date)
}

function daysBefore(days: number) {
  const end = new Date()
  const begin = new Date(end)
  begin.setDate(begin.getDate() - days + 1)
  return { begin: localDate(begin), end: localDate(end) }
}

export default function Reports() {
  const [range, setRange] = useState(() => daysBefore(7))
  const [draft, setDraft] = useState(range)
  const [error, setError] = useState('')
  const download = useOperation()

  function applyRange(next: Range) {
    if (next.begin > next.end) {
      setError('结束日期须在开始日期之后。')
      return
    }
    setError('')
    setDraft(next)
    setRange(next)
  }

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    applyRange(draft)
  }

  return (
    <div className="reports">
      <section className="panel">
        <div className="toolbar">
          <form className="filters" onSubmit={search}>
            <Field label="开始日期"><input type="date" value={draft.begin} required onChange={(event) => setDraft({ ...draft, begin: event.target.value })} /></Field>
            <Field label="结束日期"><input type="date" value={draft.end} required onChange={(event) => setDraft({ ...draft, end: event.target.value })} /></Field>
            <button className="button"><Search size={16} />查询</button>
            {[7, 30].map((days) => <button key={days} type="button" className="text-button" onClick={() => applyRange(daysBefore(days))}>近 {days} 天</button>)}
          </form>
          <button className="button primary" onClick={() => { void download.run(() => exportReport(range)) }} disabled={download.busy}><Download size={16} />{download.busy ? '正在导出…' : '导出运营报表'}</button>
        </div>
        <ErrorNotice message={error || download.error} />
      </section>
      <div className="report-grid">
        {reports.map((report) => <ReportPanel key={report.path} report={report} range={range} />)}
      </div>
    </div>
  )
}

function split(value: Data[string]) {
  if (Array.isArray(value)) return value
  return value == null || value === '' ? [] : String(value).split(',')
}

function ReportPanel({ report, range }: { report: Report; range: Range }) {
  const { begin, end } = range
  const load = useCallback((signal: AbortSignal) => api<Data>(`/report/${report.path}`, { query: { begin, end }, signal }), [report.path, begin, end])
  const resource = useResource(load)
  const data = resource.data
  const displayLabels = report.displayKey ? data?.[report.displayKey] : undefined
  const labels = split(displayLabels ?? data?.[report.key])
  const values = report.series.map(({ key }) => split(data?.[key]).map((value) => value.trim() === '' ? NaN : Number(value)))
  const rangeMax = values.reduce((max, series) => series.reduce((current, value) => Number.isFinite(value) ? Math.max(current, value) : current, max), 1)

  function format(value?: number) {
    if (value == null || !Number.isFinite(value)) return '—'
    return report.currency ? money(value) : value.toLocaleString('zh-CN')
  }

  return (
    <section className="panel overview">
      <div className="section-heading"><h2>{report.title}</h2></div>
      {resource.loading && <p className="loading" role="status">正在加载…</p>}
      <ErrorNotice message={resource.error} retry={resource.reload} />
      {data && <>
        {report.totals && <ul className="counts report-totals">
          {report.totals.map(({ key, label }) => <li key={key}>{label}<strong>{data[key] == null ? '—' : key === 'orderCompletionRate' ? (Number(data[key]) * 100).toFixed(1) + '%' : data[key]}</strong></li>)}
        </ul>}
        {labels.length ? <>
          <ul className="legend">{report.series.map(({ key, label }, index) => <li key={key}><i className={`series-${index}`} />{label}</li>)}</ul>
          <div className="chart" aria-hidden="true">
            <div className="chart-inner">
              {labels.map((label, index) => (
                <div className="chart-group" key={index}>
                  <div className="chart-bars">
                    {values.map((series, item) => {
                      const value = series[index]
                      const height = Number.isFinite(value) ? Math.max(0, value / rangeMax) * 100 : 0
                      return <span key={item} className={`series-${item}`} style={{ height: `${height}%` }} title={`${label} ${report.series[item].label} ${format(value)}`} />
                    })}
                  </div>
                  <small title={label}>{report.key === 'dateList' ? label.slice(5) : label}</small>
                </div>
              ))}
            </div>
          </div>
          <details className="chart-table">
            <summary>查看明细</summary>
            <Table headers={[report.heading, ...report.series.map(({ label }) => label)]}>
              {labels.map((label, index) => <tr key={index}><td>{label}</td>{values.map((series, item) => <td key={item}>{format(series[index])}</td>)}</tr>)}
            </Table>
          </details>
        </> : <Empty />}
      </>}
    </section>
  )
}
