import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import {
  getFinancialConventions,
  getElasticityResults,
  getHealth,
  getPricingResults,
  getRunSummary,
} from './api'
import type {
  ElasticityOutputRow,
  PricingOutputRow,
  RunSummary,
} from './types'

vi.mock('./api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./api')>()
  return {
    ...actual,
    getBondCashFlows: vi.fn(),
    getFinancialConventions: vi.fn(),
    getElasticityResults: vi.fn(),
    getHealth: vi.fn(),
    getPricingResults: vi.fn(),
    priceBond: vi.fn(),
    getRunSummary: vi.fn(),
  }
})

const conventions = {
  dayCounts: ['ACT_ACT_ICMA', 'THIRTY_E_360'],
  couponPolicies: ['FIXED_PER_PERIOD', 'ACCRUAL_BASED'],
  businessDayConventions: ['UNADJUSTED'],
  frequencies: [0, 1, 2, 4],
  unsupportedFeatures: [],
}

const pricingRows: PricingOutputRow[] = [
  makePricingRow('BOND-001', 'SUCCESS', '102.4985060406'),
  makePricingRow('BOND-002', 'FAILED', ''),
]

const elasticityRows: ElasticityOutputRow[] = [
  {
    alpha: '1.833705853473866',
    beta: '-7.963881432464036',
    n: '500',
    r_squared: '0.9943212371066373',
    data_type: 'SYNTHETIC',
    yield: '0.04',
    clean_price: '111.4469536108',
    expected_quantity: '0.0000000000000003117',
    expected_proceeds: '0.0000000000000003473',
  },
]

const summary: RunSummary = {
  total: 2,
  succeeded: 1,
  failed: 1,
  failures_by_error_code: { INVALID_COUPON_RATE: 1 },
  kernel: 'REFERENCE',
  snapshot_id: 'SNAP-1',
  elapsed_ms: 214,
  engine_version: '0.0.1-SNAPSHOT',
}

describe('read-only dashboard', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(getPricingResults).mockResolvedValue({ data: pricingRows, lastModified: '2026-12-04T10:00:00Z' })
    vi.mocked(getElasticityResults).mockResolvedValue({ data: elasticityRows, lastModified: '2026-12-04T10:00:00Z' })
    vi.mocked(getRunSummary).mockResolvedValue({ data: summary, lastModified: '2026-12-04T10:00:00Z' })
    vi.mocked(getHealth).mockResolvedValue()
    vi.mocked(getFinancialConventions).mockResolvedValue(conventions)
  })

  it('loads generated results and displays actual summary values', async () => {
    render(<App />)

    expect(await screen.findByText('Bond engine overview')).toBeInTheDocument()
    expect(screen.getByText('Bonds processed').closest('.metric-card')).toHaveTextContent('2')
    expect(screen.getByText('REFERENCE')).toBeInTheDocument()
    expect(screen.getByText('214 ms')).toBeInTheDocument()
    expect(screen.getByText('Last updated from output files: Dec 4, 2026, 10:00 AM')).toBeInTheDocument()
  })

  it('shows actual pricing rows, raw precision, and failed-record messaging', async () => {
    render(<App />)
    await screen.findByText('Bond engine overview')
    fireEvent.click(screen.getByRole('button', { name: /Pricing results/ }))

    expect(await screen.findByText('102.4985060406')).toBeInTheDocument()
    expect(screen.getByText('INVALID_COUPON_RATE')).toBeInTheDocument()
    expect(screen.getByText('FAILED')).toBeInTheDocument()
  })

  it('builds analytics from the successful generated rows', async () => {
    render(<App />)
    await screen.findByText('Bond engine overview')
    fireEvent.click(screen.getByRole('button', { name: /Pricing analytics/ }))

    const cleanYieldChart = await screen.findByTestId('analytics-clean-yield')
    expect(cleanYieldChart).toHaveAttribute('data-point-count', '1')
    expect(screen.getByTestId('analytics-status')).toHaveAttribute('data-point-count', '2')
  })

  it('labels generated elasticity observations as synthetic', async () => {
    render(<App />)
    await screen.findByText('Bond engine overview')
    fireEvent.click(screen.getByRole('button', { name: /Elasticity results/ }))

    expect(await screen.findByText(/do not represent real market demand/)).toBeInTheDocument()
    expect(screen.getByText('0.0000000000000003117')).toBeInTheDocument()
  })

  it('shows a clear message when generated output files are missing', async () => {
    vi.mocked(getPricingResults).mockResolvedValue({ data: null, lastModified: null })
    vi.mocked(getElasticityResults).mockResolvedValue({ data: null, lastModified: null })
    vi.mocked(getRunSummary).mockResolvedValue({ data: null, lastModified: null })
    render(<App />)

    expect(await screen.findByText('No pricing results available. Run the Bond Pricing Engine to generate results.')).toBeInTheDocument()
    expect(screen.getAllByText('N/A').length).toBeGreaterThan(0)
  })

  it('reloads generated outputs without submitting financial input', async () => {
    vi.mocked(getPricingResults)
      .mockResolvedValueOnce({ data: pricingRows, lastModified: null })
      .mockResolvedValueOnce({ data: [makePricingRow('BOND-003', 'SUCCESS', '99.0000000000')], lastModified: null })
    render(<App />)
    await screen.findByText('Bond engine overview')
    expect(screen.getByText('Bonds processed').closest('.metric-card')).toHaveTextContent('2')

    fireEvent.click(screen.getByRole('button', { name: /Refresh results/ }))
    await waitFor(() => expect(screen.getByText('Bonds processed').closest('.metric-card')).toHaveTextContent('1'))
    expect(getPricingResults).toHaveBeenCalledTimes(2)
    expect(screen.queryByRole('button', { name: /Calculate|Upload|Solve yield/i })).not.toBeInTheDocument()
  })

  it('shows API connection failures distinctly', async () => {
    vi.mocked(getPricingResults).mockRejectedValue(new Error('Cannot connect to the Bond Engine API.'))
    vi.mocked(getHealth).mockRejectedValue(new Error('offline'))
    render(<App />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Cannot connect to the Bond Engine API.')
    await waitFor(() => expect(screen.getAllByText('API unavailable')).toHaveLength(2))
  })

  it('adds interactive pricing while retaining the existing dashboard sections', async () => {
    render(<App />)
    await screen.findByText('Bond engine overview')
    fireEvent.click(screen.getByRole('button', { name: /Interactive pricing/ }))

    expect(await screen.findByRole('heading', { name: 'Bond contract and valuation inputs' })).toBeInTheDocument()
    expect(getFinancialConventions).toHaveBeenCalledOnce()

    fireEvent.click(screen.getByRole('button', { name: /Pricing results/ }))
    expect(await screen.findByText('102.4985060406')).toBeInTheDocument()
  })
})

function makePricingRow(bondId: string, status: string, cleanPrice: string): PricingOutputRow {
  return {
    bond_id: bondId,
    status,
    kernel: 'REFERENCE',
    settlement_date: '2026-03-15',
    yield: status === 'SUCCESS' ? '0.0650000000' : '',
    clean_price_per_100: cleanPrice,
    accrued_per_100: status === 'SUCCESS' ? '1.1816298343' : '',
    dirty_price_per_100: status === 'SUCCESS' ? '103.6801358749' : '',
    macaulay_duration: status === 'SUCCESS' ? '3.3869703073' : '',
    modified_duration: status === 'SUCCESS' ? '3.2803586512' : '',
    convexity: status === 'SUCCESS' ? '13.2346352129' : '',
    dv01_per_100: status === 'SUCCESS' ? '0.0340108031' : '',
    yield_source: status === 'SUCCESS' ? 'INPUT' : '',
    market_snapshot_id: 'SNAP-1',
    error_code: status === 'FAILED' ? 'INVALID_COUPON_RATE' : '',
    error_message: status === 'FAILED' ? 'Coupon rate is invalid' : '',
  }
}
