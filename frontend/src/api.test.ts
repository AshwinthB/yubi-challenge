import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  DashboardApiError,
  getHealth,
  getPricingResults,
  getRunSummary,
} from './api'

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
})
