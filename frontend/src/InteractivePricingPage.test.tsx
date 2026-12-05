import { act, fireEvent, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  FinancialApiError,
  getBondCashFlows,
  getFinancialConventions,
  priceBond,
} from './api'
import InteractivePricingPage from './InteractivePricingPage'
import type {
  CashFlowsResponse,
  FinancialConventions,
  PricingResultResponse,
} from './types'

vi.mock('./api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./api')>()
  return {
    ...actual,
    getBondCashFlows: vi.fn(),
    getFinancialConventions: vi.fn(),
    priceBond: vi.fn(),
  }
})

const conventions: FinancialConventions = {
  dayCounts: ['ACT_ACT_ICMA', 'THIRTY_E_360'],
  couponPolicies: ['FIXED_PER_PERIOD', 'ACCRUAL_BASED'],
  businessDayConventions: ['UNADJUSTED'],
  frequencies: [0, 1, 2, 4],
  unsupportedFeatures: ['EX_COUPON', 'IRREGULAR_STUBS'],
}

const cashFlows: CashFlowsResponse = {
  futureCashFlows: [{
    unadjustedDate: '2027-01-15',
    paymentDate: '2027-01-15',
    accrualStart: '2026-07-15',
    accrualEnd: '2027-01-15',
    couponAmountPer100: '3.1250000000',
    principalAmountPer100: '100.0000000000',
    totalPer100: '103.1250000000',
  }],
  previousCouponDate: '2026-07-15',
  nextCouponDate: '2027-01-15',
  aDays: '60',
  eDays: '184',
  dscDays: '124',
  accruedInterestPer100: '1.0190217391',
}

const referenceResult = makePricingResult('101.2500000000', 'REFERENCE')
const optimizedResult = makePricingResult('101.2500000001', 'OPTIMIZED')

describe('interactive pricing page', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(getFinancialConventions).mockResolvedValue(conventions)
    vi.mocked(getBondCashFlows).mockResolvedValue(cashFlows)
    vi.mocked(priceBond).mockImplementation(async (request) =>
      request.kernel === 'REFERENCE' ? referenceResult : optimizedResult)
  })

  it('submits the same bond to both kernels and displays their API results and generated schedule', async () => {
    const user = userEvent.setup()
    render(<InteractivePricingPage />)

    await screen.findByRole('combobox', { name: 'Day-count convention' })
    await user.clear(screen.getByLabelText('Face value (USD)'))
    await user.type(screen.getByLabelText('Face value (USD)'), '250000')
    await user.clear(screen.getByLabelText('Coupon rate (decimal)'))
    await user.type(screen.getByLabelText('Coupon rate (decimal)'), '0.0625')
    await user.selectOptions(screen.getByLabelText('Coupon frequency'), '4')
    await user.selectOptions(screen.getByLabelText('Day-count convention'), 'THIRTY_E_360')
    await user.selectOptions(screen.getByLabelText('Coupon amount policy'), 'ACCRUAL_BASED')
    await user.click(screen.getByRole('button', { name: 'Price bond' }))

    const referencePanel = await screen.findByTestId('kernel-result-reference')
    const optimizedPanel = screen.getByTestId('kernel-result-optimized')
    expect(within(referencePanel).getByText('101.2500000000')).toBeInTheDocument()
    expect(within(optimizedPanel).getByText('101.2500000001')).toBeInTheDocument()
    expect(within(referencePanel).getByText('0.0125000000')).toBeInTheDocument()
    expect(screen.getByText('103.1250000000')).toBeInTheDocument()
    expect(screen.getAllByText('2026-07-15').length).toBeGreaterThan(1)

    const firstRequest = vi.mocked(priceBond).mock.calls[0]?.[0]
    const secondRequest = vi.mocked(priceBond).mock.calls[1]?.[0]
    expect(firstRequest).toMatchObject({
      bond: {
        faceValue: '250000',
        couponRate: '0.0625',
        couponFrequency: 4,
        dayCount: 'THIRTY_E_360',
        couponPolicy: 'ACCRUAL_BASED',
      },
      yield: '0.05',
      kernel: 'REFERENCE',
    })
    expect(secondRequest).toMatchObject({
      bond: firstRequest?.bond,
      kernel: 'OPTIMIZED',
    })
    expect(getBondCashFlows).toHaveBeenCalledWith({
      bond: firstRequest?.bond,
      settlementDate: '2026-03-15',
    })
  })

  it('clears submitted results and cash flows when a pricing input changes', async () => {
    const user = userEvent.setup()
    render(<InteractivePricingPage />)

    await screen.findByRole('combobox', { name: 'Day-count convention' })
    await user.click(screen.getByRole('button', { name: 'Price bond' }))

    expect(await screen.findByTestId('kernel-result-reference')).toBeInTheDocument()
    expect(screen.getByTestId('kernel-result-optimized')).toBeInTheDocument()
    expect(screen.getByRole('table', {
      name: 'Future schedule and cash flows returned by the Java API, per 100 face value',
    })).toBeInTheDocument()

    const yieldInput = screen.getByLabelText('Annual yield (decimal)')
    await user.clear(yieldInput)
    await user.type(yieldInput, '0.04')

    expect(yieldInput).toHaveValue(0.04)
    expect(screen.queryByTestId('kernel-result-reference')).not.toBeInTheDocument()
    expect(screen.queryByTestId('kernel-result-optimized')).not.toBeInTheDocument()
    expect(screen.queryByRole('table', {
      name: 'Future schedule and cash flows returned by the Java API, per 100 face value',
    })).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Price bond' }))

    expect(await screen.findByTestId('kernel-result-reference')).toBeInTheDocument()
    expect(screen.getByTestId('kernel-result-optimized')).toBeInTheDocument()
    expect(priceBond).toHaveBeenCalledTimes(4)
    expect(vi.mocked(priceBond).mock.calls[2]?.[0].yield).toBe('0.04')
    expect(vi.mocked(priceBond).mock.calls[3]?.[0].yield).toBe('0.04')
    expect(getBondCashFlows).toHaveBeenCalledTimes(2)
  })

  it('prevents edits while pricing requests are in flight', async () => {
    let resolveReference!: (value: PricingResultResponse) => void
    let resolveOptimized!: (value: PricingResultResponse) => void
    vi.mocked(priceBond).mockImplementation((request) => new Promise((resolve) => {
      if (request.kernel === 'REFERENCE') {
        resolveReference = resolve
      } else {
        resolveOptimized = resolve
      }
    }))

    const user = userEvent.setup()
    render(<InteractivePricingPage />)

    await screen.findByRole('combobox', { name: 'Day-count convention' })
    await user.click(screen.getByRole('button', { name: 'Price bond' }))

    expect(screen.getByLabelText('Annual yield (decimal)')).toBeDisabled()
    expect(screen.getByLabelText('Coupon frequency')).toBeDisabled()

    await act(async () => {
      resolveReference(referenceResult)
      resolveOptimized(optimizedResult)
    })

    expect(await screen.findByTestId('kernel-result-reference')).toBeInTheDocument()
    expect(screen.getByLabelText('Annual yield (decimal)')).toBeEnabled()
  })

  it('rejects invalid date order before making financial API calls', async () => {
    render(<InteractivePricingPage />)
    await screen.findByRole('combobox', { name: 'Day-count convention' })
    fireEvent.change(screen.getByLabelText('Settlement date'), {
      target: { value: '2024-12-31' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Price bond' }))

    expect(await screen.findByText('Settlement date must not be before issue date.')).toBeInTheDocument()
    expect(priceBond).not.toHaveBeenCalled()
    expect(getBondCashFlows).not.toHaveBeenCalled()
  })

  it('shows backend unsupported-schedule errors without hiding successful schedule data', async () => {
    vi.mocked(priceBond).mockRejectedValue(new FinancialApiError(
      'Irregular coupon schedule is unsupported',
      422,
      'UNSUPPORTED_STUB',
    ))
    render(<InteractivePricingPage />)
    await screen.findByRole('combobox', { name: 'Day-count convention' })
    fireEvent.click(screen.getByRole('button', { name: 'Price bond' }))

    const alerts = await screen.findAllByRole('alert')
    expect(alerts.some((alert) => alert.textContent?.includes('UNSUPPORTED_STUB'))).toBe(true)
    expect(screen.getByTestId('kernel-result-reference')).toHaveTextContent(
      'Irregular coupon schedule is unsupported',
    )
    expect(screen.getByText('103.1250000000')).toBeInTheDocument()
  })

  it('maps backend field validation errors onto the affected input', async () => {
    vi.mocked(priceBond).mockRejectedValue(new FinancialApiError(
      'couponRate: Coupon rate must be between 0 and 1 inclusive as a decimal',
      400,
      null,
      [{
        field: 'couponRate',
        code: 'INVALID_COUPON_RATE',
        message: 'Coupon rate must be between 0 and 1 inclusive as a decimal',
      }],
    ))
    render(<InteractivePricingPage />)
    await screen.findByRole('combobox', { name: 'Day-count convention' })
    fireEvent.click(screen.getByRole('button', { name: 'Price bond' }))

    await screen.findAllByRole('alert')
    const couponRate = screen.getByLabelText('Coupon rate (decimal)')
    expect(couponRate).toHaveAttribute('aria-invalid', 'true')
    expect(screen.getByText('Coupon rate must be between 0 and 1 inclusive as a decimal')).toBeInTheDocument()
  })
})

function makePricingResult(
  cleanPrice: string,
  kernel: 'REFERENCE' | 'OPTIMIZED',
): PricingResultResponse {
  return {
    bondId: 'INTERACTIVE-PRICING',
    status: 'SUCCESS',
    cleanPricePer100: cleanPrice,
    dirtyPricePer100: '102.2500000000',
    accruedPer100: '1.0000000000',
    yield: '0.0500000000',
    macaulayDuration: '4.1000000000',
    modifiedDuration: '4.0000000000',
    convexity: '18.5000000000',
    dv01Per100: kernel === 'REFERENCE' ? '0.0125000000' : '0.0125000001',
    errorCode: null,
    errorMessage: null,
  }
}
