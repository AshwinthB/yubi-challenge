import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  ResponsiveContainer,
  Scatter,
  ScatterChart,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import {
  getElasticityResults,
  getHealth,
  getPricingResults,
  getRunSummary,
} from './api'
import { displayValue, formatDate, formatPercent, average } from './format'
import InteractivePricingPage from './InteractivePricingPage'
import ResultsTable from './ResultsTable'
import type {
  ElasticityOutputRow,
  PricingOutputRow,
  RunSummary,
} from './types'

type PageId = 'overview' | 'pricing' | 'analytics' | 'elasticity' | 'batch' | 'cashflows' | 'interactive'
type HealthStatus = 'checking' | 'connected' | 'disconnected'

const navigation: { id: PageId; label: string; number: string }[] = [
  { id: 'overview', label: 'Overview', number: '01' },
  { id: 'pricing', label: 'Pricing results', number: '02' },
  { id: 'analytics', label: 'Pricing analytics', number: '03' },
  { id: 'elasticity', label: 'Elasticity results', number: '04' },
  { id: 'batch', label: 'Batch summary', number: '05' },
  { id: 'cashflows', label: 'Cash flows', number: '06' },
  { id: 'interactive', label: 'Interactive pricing', number: '07' },
]

const pageText: Record<PageId, { title: string; description: string }> = {
  overview: {
    title: 'Bond engine overview',
    description: 'Read-only view of the latest generated pricing outputs and batch execution.',
  },
  pricing: {
    title: 'Bond pricing results',
    description: 'Generated pricing records, including raw engine precision and any failure details.',
  },
  analytics: {
    title: 'Pricing analytics',
    description: 'Charts are derived only from values in the generated pricing results file.',
  },
  elasticity: {
    title: 'Elasticity results',
    description: 'Candidate yield and demand-response outputs from the configured batch run.',
  },
  batch: {
    title: 'Batch execution summary',
    description: 'Operational metadata reported by the latest generated run summary.',
  },
  cashflows: {
    title: 'Cash flow details',
    description: 'Cash flows are not included in the generated batch output files.',
  },
  interactive: {
    title: 'Interactive bond pricing',
    description: 'Submit bond terms to the Java pricing API and inspect kernel results and generated cash flows.',
  },
}

interface DashboardData {
  pricingRows: PricingOutputRow[] | null
  elasticityRows: ElasticityOutputRow[] | null
  summary: RunSummary | null
  lastUpdated: string | null
}

const emptyData: DashboardData = {
  pricingRows: null,
  elasticityRows: null,
  summary: null,
  lastUpdated: null,
}

export default function App() {
  const [page, setPage] = useState<PageId>('overview')
  const [data, setData] = useState<DashboardData>(emptyData)
  const [health, setHealth] = useState<HealthStatus>('checking')
  const [loading, setLoading] = useState(true)
  const [hasLoaded, setHasLoaded] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const refreshOutputs = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      const [pricing, elasticity, summary] = await Promise.all([
        getPricingResults(),
        getElasticityResults(),
        getRunSummary(),
      ])
      const lastModified = [pricing.lastModified, elasticity.lastModified, summary.lastModified]
        .filter((value): value is string => value !== null && Number.isFinite(Date.parse(value)))
        .map(Date.parse)
        .sort((left, right) => right - left)[0]
      setData({
        pricingRows: pricing.data,
        elasticityRows: elasticity.data,
        summary: summary.data,
        lastUpdated: lastModified === undefined ? null : new Date(lastModified).toISOString(),
      })
      setHasLoaded(true)
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : 'Unable to load generated outputs.')
      setHasLoaded(true)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void refreshOutputs()
    let active = true
    void getHealth()
      .then(() => {
        if (active) setHealth('connected')
      })
      .catch(() => {
        if (active) setHealth('disconnected')
      })
    return () => {
      active = false
    }
  }, [refreshOutputs])

  const title = pageText[page]
  const pricingRows = data.pricingRows

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <a className="brand" href="#overview" onClick={(event) => { event.preventDefault(); setPage('overview') }}>
          <span className="brand-mark">Y</span>
          <span><strong>YUBI</strong><small>Bond Engine</small></span>
        </a>
        <p className="sidebar-label">WORKSPACE</p>
        <nav aria-label="Dashboard sections">
          {navigation.map((item) => (
            <button
              aria-current={page === item.id ? 'page' : undefined}
              className={`nav-item ${page === item.id ? 'selected' : ''}`}
              key={item.id}
              onClick={() => setPage(item.id)}
              type="button"
            >
              <span className="nav-number">{item.number}</span>{item.label}
              {item.id === 'pricing' && pricingRows !== null && (
                <span className="nav-count">{pricingRows.length}</span>
              )}
            </button>
          ))}
        </nav>
        <div className="sidebar-footer">
          <span className={`connection-dot ${healthDotClass(health)}`} />
          <span>{healthLabel(health)}</span>
          <span className="api-version">API v1</span>
        </div>
      </aside>

      <div className="main-content">
        <header className="topbar">
          <div className="breadcrumb">Bond Engine <span>/</span> {title.title}</div>
          <div className="topbar-actions">
            <div className="topbar-status" role="status">
              <span className={`status-dot ${healthDotClass(health)}`} />
              {healthLabel(health)}
            </div>
            {page !== 'interactive' && (
              <button className="secondary-button refresh-button" disabled={loading} onClick={() => void refreshOutputs()} type="button">
                {loading ? 'Refreshing…' : '↻ Refresh results'}
              </button>
            )}
          </div>
        </header>

        <main className="page-content">
          <div className="page-title">
            <p className="eyebrow">
              YUBI BOND ENGINE{' '}
              <span className="read-only-label">
                {page === 'interactive' ? 'LIVE JAVA API' : 'READ ONLY'}
              </span>
            </p>
            <h1>{title.title}</h1>
            <p className="page-description">{title.description}</p>
          </div>

          {error && (
            <div className="notice error-notice" role="alert">
              <strong>Generated outputs could not be loaded.</strong> {error}
            </div>
          )}
          {loading && !hasLoaded ? (
            <div className="empty-state loading-state" role="status">Loading generated output files…</div>
          ) : (
            <PageContent
              data={data}
              onNavigate={setPage}
              page={page}
            />
          )}
          <footer className="page-footer">
            <span>Last updated from output files: {formatDate(data.lastUpdated)}</span>
            <span>Prices per 100 face value · raw result precision preserved</span>
          </footer>
        </main>
      </div>
    </div>
  )
}

function PageContent({
  data,
  onNavigate,
  page,
}: {
  data: DashboardData
  onNavigate: (page: PageId) => void
  page: PageId
}) {
  switch (page) {
    case 'overview':
      return <Overview data={data} onNavigate={onNavigate} />
    case 'pricing':
      return <PricingPage rows={data.pricingRows} />
    case 'analytics':
      return <AnalyticsPage rows={data.pricingRows} />
    case 'elasticity':
      return <ElasticityPage rows={data.elasticityRows} />
    case 'batch':
      return <BatchPage summary={data.summary} />
    case 'cashflows':
      return <CashFlowsPage />
    case 'interactive':
      return <InteractivePricingPage />
  }
}

function Overview({ data, onNavigate }: { data: DashboardData; onNavigate: (page: PageId) => void }) {
  const rows = data.pricingRows
  const successfulRows = (rows ?? []).filter((row) => row.status.toUpperCase() === 'SUCCESS')
  const successfulCount = rows?.filter((row) => row.status.toUpperCase() === 'SUCCESS').length
  const failedCount = rows?.filter((row) => row.status.toUpperCase() === 'FAILED').length
  const hasResults = rows !== null

  return (
    <>
      {!hasResults && (
        <div className="notice empty-output-notice" role="status">
          No pricing results available. Run the Bond Pricing Engine to generate results.
        </div>
      )}
      <div className="metric-grid overview-metrics">
        <Metric label="Bonds processed" value={hasResults ? String(rows.length) : 'N/A'} detail="Generated pricing records" />
        <Metric label="Successful" value={successfulCount === undefined ? 'N/A' : String(successfulCount)} detail="Status: SUCCESS" tone="positive" />
        <Metric label="Failed" value={failedCount === undefined ? 'N/A' : String(failedCount)} detail="Status: FAILED" tone="negative" />
        <Metric label="Average clean price" value={hasResults ? average(successfulRows.map((row) => row.clean_price_per_100)) : 'N/A'} detail="Per 100 face value" />
        <Metric label="Average accrued interest" value={hasResults ? average(successfulRows.map((row) => row.accrued_per_100)) : 'N/A'} detail="Per 100 face value" />
        <Metric label="Average dirty price" value={hasResults ? average(successfulRows.map((row) => row.dirty_price_per_100)) : 'N/A'} detail="Per 100 face value" />
      </div>

      <section className="panel overview-summary">
        <div className="section-heading">
          <div><p className="eyebrow">LATEST RUN</p><h2>Batch execution</h2></div>
          <button className="text-button" onClick={() => onNavigate('batch')} type="button">View run details →</button>
        </div>
        {data.summary ? (
          <div className="summary-strip">
            <SummaryItem label="Kernel" value={data.summary.kernel} />
            <SummaryItem label="Execution time" value={`${data.summary.elapsed_ms} ms`} />
            <SummaryItem label="Engine version" value={data.summary.engine_version} />
            <SummaryItem label="Market snapshot" value={data.summary.snapshot_id} />
          </div>
        ) : (
          <div className="empty-state compact-empty">Run summary is not available in the generated output directory.</div>
        )}
      </section>

      <div className="section-heading overview-chart-heading">
        <div><p className="eyebrow">PORTFOLIO VIEW</p><h2>Pricing snapshot</h2></div>
        <button className="text-button" onClick={() => onNavigate('analytics')} type="button">Open analytics →</button>
      </div>
      <OverviewCharts rows={rows ?? []} />
    </>
  )
}

function PricingPage({ rows }: { rows: PricingOutputRow[] | null }) {
  if (rows === null || rows.length === 0) {
    return <EmptyOutput message="No pricing results available. Run the Bond Pricing Engine to generate results." />
  }
  return (
    <>
      <div className="results-intro">
        <span className="result-count">{rows.length} records</span>
        <span className="unit-note">Original decimal strings are shown for pricing and risk outputs.</span>
      </div>
      <ResultsTable rows={rows} />
    </>
  )
}

function AnalyticsPage({ rows }: { rows: PricingOutputRow[] | null }) {
  if (rows === null || rows.length === 0) {
    return <EmptyOutput message="Pricing analytics are unavailable until generated pricing results exist." />
  }
  return <AnalyticsCharts rows={rows} />
}

function ElasticityPage({ rows }: { rows: ElasticityOutputRow[] | null }) {
  if (rows === null || rows.length === 0) {
    return <EmptyOutput message="No elasticity results available. Run the Bond Pricing Engine to generate results." />
  }
  const model = rows[0]
  if (!model) {
    return <EmptyOutput message="No elasticity results available." />
  }
  const synthetic = rows.some((row) => row.data_type.toUpperCase() === 'SYNTHETIC')

  return (
    <>
      {synthetic && (
        <div className="synthetic-banner">
          <span className="synthetic-tag">SYNTHETIC</span>
          <span>These demand observations are synthetic and do not represent real market demand.</span>
        </div>
      )}
      <div className="metric-grid elasticity-metrics">
        <Metric label="Alpha" value={displayValue(model.alpha)} detail="Fitted demand model" />
        <Metric label="Beta" value={displayValue(model.beta)} detail="Fitted demand model" />
        <Metric label="R-squared" value={displayValue(model.r_squared)} detail="Model fit" />
        <Metric label="Observations" value={displayValue(model.n)} detail={`${displayValue(model.data_type)} data`} />
      </div>
      <section className="panel">
        <div className="section-heading">
          <div><p className="eyebrow">CANDIDATE SCENARIOS</p><h2>Yield and proceeds output</h2></div>
          {synthetic && <span className="synthetic-tag">SYNTHETIC INPUT</span>}
        </div>
        <div className="table-scroll">
          <table className="elasticity-table">
            <thead>
              <tr><th>Data type</th><th>Candidate yield</th><th>Clean price / 100</th><th>Expected quantity</th><th>Expected proceeds (reported units)</th></tr>
            </thead>
            <tbody>
              {rows.map((row, index) => (
                <tr key={`${row.yield}-${index}`}>
                  <td>{displayValue(row.data_type)}</td>
                  <td>{formatPercent(row.yield)}</td>
                  <td>{displayValue(row.clean_price)}</td>
                  <td>{displayValue(row.expected_quantity)}</td>
                  <td>{displayValue(row.expected_proceeds)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <p className="table-caption">Values are displayed from the generated elasticity_results.csv without recalculation. The file does not specify a currency code for proceeds.</p>
      </section>
    </>
  )
}

function BatchPage({ summary }: { summary: RunSummary | null }) {
  if (!summary) {
    return <EmptyOutput message="Run summary is not available. Run the Bond Pricing Engine to generate batch output." />
  }
  const failureRows = Object.entries(summary.failures_by_error_code)

  return (
    <>
      <div className="metric-grid batch-metrics">
        <Metric label="Records processed" value={String(summary.total)} detail="From run_summary.json" />
        <Metric label="Succeeded" value={String(summary.succeeded)} detail="Pricing records" tone="positive" />
        <Metric label="Failed" value={String(summary.failed)} detail="Pricing records" tone="negative" />
        <Metric label="Execution time" value={`${summary.elapsed_ms} ms`} detail="Batch-reported elapsed time" />
      </div>
      <section className="panel">
        <div className="section-heading"><div><p className="eyebrow">RUN METADATA</p><h2>Engine and market inputs</h2></div></div>
        <div className="detail-grid">
          <DetailItem label="Kernel" value={summary.kernel} />
          <DetailItem label="Engine version" value={summary.engine_version} />
          <DetailItem label="Market snapshot" value={summary.snapshot_id} />
          <DetailItem label="Run summary source" value="output/run_summary.json" />
        </div>
      </section>
      <section className="panel">
        <div className="section-heading"><div><p className="eyebrow">FAILURE BREAKDOWN</p><h2>Reported error codes</h2></div></div>
        {failureRows.length === 0 ? (
          <div className="empty-state">No failure codes were reported for this run.</div>
        ) : (
          <div className="failure-list">
            {failureRows.map(([code, count]) => (
              <div className="failure-row" key={code}><code>{code}</code><span>{count}</span></div>
            ))}
          </div>
        )}
      </section>
    </>
  )
}

function CashFlowsPage() {
  return (
    <section className="panel cashflow-limitation">
      <div className="cashflow-mark">i</div>
      <p className="eyebrow">READ-ONLY LIMITATION</p>
      <h2>Cash flow schedule is not in the generated outputs</h2>
      <p>
        The cash-flow API requires a complete bond definition and settlement date. The generated pricing results do not contain the terms needed to request that schedule, and this dashboard does not collect or submit bond inputs.
      </p>
      <p className="unit-note">No cash flows are inferred from the pricing results.</p>
    </section>
  )
}

function OverviewCharts({ rows }: { rows: PricingOutputRow[] }) {
  const chartRows = useMemo(() => makeChartRows(rows), [rows])
  const statusData = useMemo(() => statusCounts(rows), [rows])
  const scatterData = chartRows.filter((row) => row.yield !== null && row.clean !== null)
  return (
    <div className="chart-grid overview-charts">
      <ChartPanel id="overview-clean-yield" pointCount={scatterData.length} title="Clean price vs. yield" subtitle="Successful records · prices per 100 face value">
        {scatterData.length === 0 ? <ChartEmpty /> : (
          <ResponsiveContainer width="100%" height="100%">
            <ScatterChart margin={{ top: 8, right: 12, bottom: 10, left: 0 }}>
              <CartesianGrid stroke="#2b3c47" strokeDasharray="3 3" />
              <XAxis dataKey="yield" name="Yield (%)" tickFormatter={(value: number) => `${(value * 100).toFixed(1)}%`} stroke="#8495a0" fontSize={10} />
              <YAxis dataKey="clean" name="Clean price" stroke="#8495a0" fontSize={10} />
              <Tooltip cursor={{ strokeDasharray: '3 3' }} />
              <Scatter data={scatterData} fill="#70d7b4" />
            </ScatterChart>
          </ResponsiveContainer>
        )}
      </ChartPanel>
      <ChartPanel id="overview-status" pointCount={rows.length} title="Processing status" subtitle="Record counts from pricing_results.csv">
        {statusData.length === 0 ? <ChartEmpty /> : (
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={statusData} margin={{ top: 12, right: 12, bottom: 2, left: -12 }}>
              <CartesianGrid stroke="#2b3c47" strokeDasharray="3 3" vertical={false} />
              <XAxis dataKey="status" stroke="#8495a0" fontSize={10} />
              <YAxis allowDecimals={false} stroke="#8495a0" fontSize={10} />
              <Tooltip />
              <Bar dataKey="count" name="Records" radius={[4, 4, 0, 0]}>
                {statusData.map((item) => <Cell fill={item.status === 'SUCCESS' ? '#70d7b4' : '#f28b7a'} key={item.status} />)}
              </Bar>
            </BarChart>
          </ResponsiveContainer>
        )}
      </ChartPanel>
    </div>
  )
}

function AnalyticsCharts({ rows }: { rows: PricingOutputRow[] }) {
  const chartRows = useMemo(() => makeChartRows(rows), [rows])
  const priceDistribution = useMemo(() => makePriceDistribution(chartRows), [chartRows])
  const scatterData = chartRows.filter((row) => row.yield !== null && row.clean !== null)
  const priceComparison = chartRows.filter((row) => row.clean !== null && row.dirty !== null)
  const durationData = chartRows.filter((row) => row.macaulay !== null && row.modified !== null)
  const statusData = useMemo(() => statusCounts(rows), [rows])

  return (
    <div className="chart-grid analytics-grid">
      <ChartPanel id="analytics-distribution" pointCount={priceDistribution.reduce((count, item) => count + item.count, 0)} title="Clean price distribution" subtitle="Successful records · clean price per 100">
        {priceDistribution.length === 0 ? <ChartEmpty /> : (
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={priceDistribution} margin={{ top: 8, right: 12, bottom: 2, left: -12 }}>
              <CartesianGrid stroke="#2b3c47" strokeDasharray="3 3" vertical={false} />
              <XAxis dataKey="range" stroke="#8495a0" fontSize={9} />
              <YAxis allowDecimals={false} stroke="#8495a0" fontSize={10} />
              <Tooltip />
              <Bar dataKey="count" name="Records" fill="#70d7b4" radius={[4, 4, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        )}
      </ChartPanel>

      <ChartPanel id="analytics-clean-yield" pointCount={scatterData.length} title="Clean price vs. yield" subtitle="Successful records · price per 100 face value">
        {scatterData.length === 0 ? <ChartEmpty /> : (
          <ResponsiveContainer width="100%" height="100%">
            <ScatterChart margin={{ top: 8, right: 12, bottom: 10, left: 0 }}>
              <CartesianGrid stroke="#2b3c47" strokeDasharray="3 3" />
              <XAxis dataKey="yield" name="Yield" tickFormatter={(value: number) => `${(value * 100).toFixed(1)}%`} stroke="#8495a0" fontSize={10} />
              <YAxis dataKey="clean" name="Clean price" stroke="#8495a0" fontSize={10} />
              <Tooltip cursor={{ strokeDasharray: '3 3' }} />
              <Scatter data={scatterData} fill="#70d7b4" />
            </ScatterChart>
          </ResponsiveContainer>
        )}
      </ChartPanel>

      <ChartPanel id="analytics-clean-dirty" pointCount={priceComparison.length} title="Clean vs. dirty price" subtitle="Prices per 100 face value, by bond">
        {priceComparison.length === 0 ? <ChartEmpty /> : (
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={priceComparison} margin={{ top: 8, right: 12, bottom: 22, left: -12 }}>
              <CartesianGrid stroke="#2b3c47" strokeDasharray="3 3" vertical={false} />
              <XAxis dataKey="id" stroke="#8495a0" fontSize={9} angle={-30} textAnchor="end" />
              <YAxis stroke="#8495a0" fontSize={10} />
              <Tooltip />
              <Legend wrapperStyle={{ fontSize: 10, color: '#aab7bf' }} />
              <Bar dataKey="clean" name="Clean" fill="#70d7b4" radius={[3, 3, 0, 0]} />
              <Bar dataKey="dirty" name="Dirty" fill="#5b8de0" radius={[3, 3, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        )}
      </ChartPanel>

      <ChartPanel id="analytics-duration" pointCount={durationData.length} title="Duration comparison" subtitle="Macaulay and modified duration · years">
        {durationData.length === 0 ? <ChartEmpty /> : (
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={durationData} margin={{ top: 8, right: 12, bottom: 22, left: -12 }}>
              <CartesianGrid stroke="#2b3c47" strokeDasharray="3 3" vertical={false} />
              <XAxis dataKey="id" stroke="#8495a0" fontSize={9} angle={-30} textAnchor="end" />
              <YAxis stroke="#8495a0" fontSize={10} />
              <Tooltip />
              <Legend wrapperStyle={{ fontSize: 10, color: '#aab7bf' }} />
              <Bar dataKey="macaulay" name="Macaulay" fill="#70d7b4" radius={[3, 3, 0, 0]} />
              <Bar dataKey="modified" name="Modified" fill="#5b8de0" radius={[3, 3, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        )}
      </ChartPanel>

      <ChartPanel id="analytics-status" pointCount={rows.length} title="Successful vs. failed" subtitle="All pricing output records">
        {statusData.length === 0 ? <ChartEmpty /> : (
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={statusData} margin={{ top: 12, right: 12, bottom: 2, left: -12 }}>
              <CartesianGrid stroke="#2b3c47" strokeDasharray="3 3" vertical={false} />
              <XAxis dataKey="status" stroke="#8495a0" fontSize={10} />
              <YAxis allowDecimals={false} stroke="#8495a0" fontSize={10} />
              <Tooltip />
              <Bar dataKey="count" name="Records" radius={[4, 4, 0, 0]}>
                {statusData.map((item) => <Cell fill={item.status === 'SUCCESS' ? '#70d7b4' : '#f28b7a'} key={item.status} />)}
              </Bar>
            </BarChart>
          </ResponsiveContainer>
        )}
      </ChartPanel>
    </div>
  )
}

function Metric({ label, value, detail, tone }: { label: string; value: string; detail: string; tone?: 'positive' | 'negative' }) {
  return (
    <div className="metric-card">
      <span className="metric-label">{label}</span>
      <strong className={`metric-value ${tone ?? ''}`}>{value}</strong>
      <span className="metric-detail">{detail}</span>
    </div>
  )
}

function SummaryItem({ label, value }: { label: string; value: string }) {
  return <div className="summary-item"><span>{label}</span><strong>{displayValue(value)}</strong></div>
}

function DetailItem({ label, value }: { label: string; value: string }) {
  return <div className="detail-item"><span>{label}</span><strong>{displayValue(value)}</strong></div>
}

function ChartPanel({ id, pointCount, title, subtitle, children }: { id: string; pointCount: number; title: string; subtitle: string; children: ReactNode }) {
  return (
    <section className="panel chart-card" data-point-count={pointCount} data-testid={id}>
      <div className="chart-heading"><h2>{title}</h2><p>{subtitle}</p></div>
      <div className="chart-canvas">{children}</div>
    </section>
  )
}

function ChartEmpty() {
  return <div className="chart-empty">Insufficient generated data for this chart.</div>
}

function EmptyOutput({ message }: { message: string }) {
  return <div className="empty-state output-empty" role="status">{message}</div>
}

function makeChartRows(rows: PricingOutputRow[]) {
  return rows
    .filter((row) => row.status.toUpperCase() === 'SUCCESS')
    .map((row) => ({
      id: row.bond_id,
      yield: toNumber(row.yield),
      clean: toNumber(row.clean_price_per_100),
      dirty: toNumber(row.dirty_price_per_100),
      macaulay: toNumber(row.macaulay_duration),
      modified: toNumber(row.modified_duration),
    }))
}

function makePriceDistribution(rows: ReturnType<typeof makeChartRows>) {
  const prices = rows.map((row) => row.clean).filter((value): value is number => value !== null)
  if (prices.length === 0) return []
  const minimum = Math.min(...prices)
  const maximum = Math.max(...prices)
  if (minimum === maximum) {
    return [{ range: minimum.toFixed(2), count: prices.length }]
  }
  const width = (maximum - minimum) / 5
  const bins = Array.from({ length: 5 }, (_, index) => {
    const lower = minimum + index * width
    const upper = index === 4 ? maximum : lower + width
    const count = prices.filter((price) => price >= lower && (index === 4 ? price <= upper : price < upper)).length
    return { range: `${lower.toFixed(1)}–${upper.toFixed(1)}`, count }
  })
  return bins
}

function statusCounts(rows: PricingOutputRow[]) {
  if (rows.length === 0) return []
  const succeeded = rows.filter((row) => row.status.toUpperCase() === 'SUCCESS').length
  const failed = rows.filter((row) => row.status.toUpperCase() === 'FAILED').length
  return [
    { status: 'SUCCESS', count: succeeded },
    { status: 'FAILED', count: failed },
  ].filter((item) => item.count > 0)
}

function toNumber(value: string): number | null {
  if (value.trim() === '') return null
  const number = Number(value)
  return Number.isFinite(number) ? number : null
}

function healthLabel(status: HealthStatus): string {
  switch (status) {
    case 'connected': return 'API connected'
    case 'disconnected': return 'API unavailable'
    case 'checking': return 'Checking API'
  }
}

function healthDotClass(status: HealthStatus): string {
  if (status === 'connected') return 'online'
  if (status === 'disconnected') return 'offline'
  return ''
}
