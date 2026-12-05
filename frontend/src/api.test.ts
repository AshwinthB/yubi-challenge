import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  DashboardApiError,
  FinancialApiError,
  getBondCashFlows,
  getFinancialConventions,
  getHealth,
  getPricingResults,
  getRunSummary,
  priceBond,
} from './api'
import type { BondContractRequest, PriceRequest } from './types'

describe('dashboard output API', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', vi.fn())
  })

  it('parses CSV columns as strings and preserves exact output decimals', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response(
      'bond_id,status,kernel,settlement_date,yield,clean_price_per_100,accrued_per_100,dirty_price_per_100,macaulay_duration,modified_duration,convexity,dv01_per_100,yield_source,market_snapshot_id,error_code,error_message\nBOND-001,SUCCESS,REFERENCE,2026-03-15,0.0650000000,102.4985060406,1.1816298343,103.6801358749,3.3869703073,3.2803586512,13.2346352129,0.0340108031,INPUT,SNAP-1,,\n',
      { headers: { 'Last-Modified': 'Fri, 04 Dec 2026 10:00:00 GMT' } },
    ))

    const output = await getPricingResults()

    expect(output.lastModified).toBe('Fri, 04 Dec 2026 10:00:00 GMT')
    expect(output.data?.[0]?.clean_price_per_100).toBe('102.4985060406')
    expect(typeof output.data?.[0]?.clean_price_per_100).toBe('string')
  })

  it('treats a missing output file as unavailable data', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response(null, { status: 404 }))

    await expect(getPricingResults()).resolves.toEqual({ data: null, lastModified: null })
  })

  it('validates summary fields and reports malformed generated data', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response('{"total":"12"}'))

    await expect(getRunSummary()).rejects.toMatchObject({ kind: 'data' })
  })

  it('surfaces backend health failures instead of hiding them', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response('unavailable', { status: 503 }))

    await expect(getHealth()).rejects.toBeInstanceOf(DashboardApiError)
  })

  it('loads pricing options from the backend conventions endpoint', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response(JSON.stringify({
      dayCounts: ['ACT_ACT_ICMA', 'THIRTY_E_360'],
      couponPolicies: ['FIXED_PER_PERIOD', 'ACCRUAL_BASED'],
      businessDayConventions: ['UNADJUSTED'],
      frequencies: [0, 1, 2, 4],
      unsupportedFeatures: ['EX_COUPON'],
    })))

    await expect(getFinancialConventions()).resolves.toMatchObject({
      dayCounts: ['ACT_ACT_ICMA', 'THIRTY_E_360'],
      frequencies: [0, 1, 2, 4],
    })
    expect(vi.mocked(fetch).mock.calls[0]?.[0]).toBe('/api/v1/conventions')
  })

  it('submits the selected kernel and preserves decimal request strings', async () => {
    const request = makePriceRequest()
    vi.mocked(fetch).mockResolvedValue(new Response(JSON.stringify(pricingResponse)))

    await expect(priceBond(request)).resolves.toMatchObject({
      cleanPricePer100: '101.2500000000',
      dv01Per100: '0.0125000000',
    })

    const [url, init] = vi.mocked(fetch).mock.calls[0] ?? []
    expect(url).toBe('/api/v1/price')
    expect(init?.method).toBe('POST')
    expect(JSON.parse(String(init?.body))).toMatchObject({
      yield: '0.045',
      bond: { faceValue: '250000', couponRate: '0.0625' },
      kernel: 'OPTIMIZED',
    })
  })

  it('parses backend-generated coupon periods without deriving cash flows', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response(JSON.stringify({
      futureCashFlows: [{
        unadjustedDate: '2027-01-15',
        paymentDate: '2027-01-15',
        accrualStart: '2026-07-15',
        accrualEnd: '2027-01-15',
        couponAmountPer100: '3.1250000000',
        principalAmountPer100: '0',
        totalPer100: '3.1250000000',
      }],
      previousCouponDate: '2026-07-15',
      nextCouponDate: '2027-01-15',
      aDays: '60',
      eDays: '184',
      dscDays: '124',
      accruedInterestPer100: '1.0190217391',
    })))

    const response = await getBondCashFlows({
      bond: makeBondRequest(),
      settlementDate: '2026-09-13',
    })
    expect(response.futureCashFlows[0]?.totalPer100).toBe('3.1250000000')
    expect(response.futureCashFlows[0]?.accrualStart).toBe('2026-07-15')
  })

  it('surfaces field validation and unsupported-feature errors from the API', async () => {
    vi.mocked(fetch)
      .mockResolvedValueOnce(new Response(JSON.stringify({
        errors: [{
          field: 'couponRate',
          code: 'INVALID_COUPON_RATE',
          message: 'Coupon rate must be between 0 and 1 inclusive as a decimal',
        }],
      }), { status: 400 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({
        code: 'UNSUPPORTED_STUB',
        message: 'Irregular coupon schedule is unsupported',
      }), { status: 422 }))

    await expect(priceBond(makePriceRequest())).rejects.toMatchObject({
      name: 'FinancialApiError',
      status: 400,
      fieldErrors: [{
        field: 'couponRate',
        code: 'INVALID_COUPON_RATE',
        message: 'Coupon rate must be between 0 and 1 inclusive as a decimal',
      }],
    } satisfies Partial<FinancialApiError>)
    await expect(priceBond(makePriceRequest())).rejects.toMatchObject({
      status: 422,
      code: 'UNSUPPORTED_STUB',
      message: 'Irregular coupon schedule is unsupported',
    })
  })
})

const pricingResponse = {
  bondId: 'INTERACTIVE-PRICING',
  status: 'SUCCESS',
  cleanPricePer100: '101.2500000000',
  dirtyPricePer100: '102.2500000000',
  accruedPer100: '1.0000000000',
  yield: '0.0450000000',
  macaulayDuration: '4.1000000000',
  modifiedDuration: '4.0000000000',
  convexity: '18.5000000000',
  dv01Per100: '0.0125000000',
  errorCode: null,
  errorMessage: null,
}

function makeBondRequest(): BondContractRequest {
  return {
    bondId: 'INTERACTIVE-PRICING',
    currency: 'USD',
    faceValue: '250000',
    couponRate: '0.0625',
    couponFrequency: 2,
    issueDate: '2025-01-15',
    firstCouponDate: null,
    maturityDate: '2030-01-15',
    dayCount: 'ACT_ACT_ICMA',
    couponPolicy: 'FIXED_PER_PERIOD',
    yieldConvention: 'PERIODIC_COUPON_YIELD_STREET',
    businessDayConvention: 'UNADJUSTED',
    calendarId: 'TEST',
    endOfMonth: false,
    redemptionPer100: '100',
  }
}

function makePriceRequest(): PriceRequest {
  return {
    bond: makeBondRequest(),
    settlementDate: '2026-09-13',
    yield: '0.045',
    marketCleanPrice: null,
    kernel: 'OPTIMIZED',
  }
}
