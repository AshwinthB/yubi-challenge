import { fireEvent, render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import ResultsTable from './ResultsTable'
import type { PricingOutputRow } from './types'

const rows: PricingOutputRow[] = [
  makeRow('BOND-001', 'SUCCESS', '102.5000000000'),
  makeRow('BOND-002', 'FAILED', ''),
  makeRow('BOND-003', 'SUCCESS', '99.0000000000'),
]

describe('pricing results table', () => {
  it('filters by bond ID and status and shows failure details', () => {
    render(<ResultsTable rows={rows} />)

    fireEvent.change(screen.getByRole('textbox', { name: 'Search bond ID' }), { target: { value: '003' } })
    expect(screen.getByText('BOND-003')).toBeInTheDocument()
    expect(screen.queryByText('BOND-001')).not.toBeInTheDocument()

    fireEvent.change(screen.getByRole('textbox', { name: 'Search bond ID' }), { target: { value: '' } })
    fireEvent.change(screen.getByRole('combobox', { name: 'Filter by status' }), { target: { value: 'FAILED' } })
    expect(screen.getByText('BOND-002')).toBeInTheDocument()
    expect(screen.queryByText('BOND-001')).not.toBeInTheDocument()

    fireEvent.click(screen.getByText('View'))
    expect(screen.getByText('INVALID_COUPON_RATE')).toBeInTheDocument()
    expect(screen.getByText('Coupon rate is invalid')).toBeInTheDocument()
  })

  it('sorts numeric output columns without changing their raw display precision', () => {
    render(<ResultsTable rows={rows} />)
    fireEvent.click(screen.getByRole('button', { name: 'Clean / 100' }))

    const bodyRows = screen.getAllByRole('row').slice(1)
    const firstBodyRow = bodyRows[0]
    expect(firstBodyRow).toBeDefined()
    if (!firstBodyRow) throw new Error('Expected a rendered results row.')
    expect(within(firstBodyRow).getAllByRole('cell')[0]).toHaveTextContent('BOND-003')
    expect(screen.getByText('102.5000000000')).toBeInTheDocument()
  })

  it('shows an explicit empty filter state', () => {
    render(<ResultsTable rows={rows} />)
    fireEvent.change(screen.getByRole('textbox', { name: 'Search bond ID' }), { target: { value: 'not-found' } })
    expect(screen.getByRole('status')).toHaveTextContent('No pricing records match these filters.')
  })
})

function makeRow(bondId: string, status: string, cleanPrice: string): PricingOutputRow {
  return {
    bond_id: bondId,
    status,
    kernel: 'REFERENCE',
    settlement_date: '2026-03-15',
    yield: '0.0650000000',
    clean_price_per_100: cleanPrice,
    accrued_per_100: status === 'SUCCESS' ? '1.1816298343' : '',
    dirty_price_per_100: status === 'SUCCESS' ? '103.6816298343' : '',
    macaulay_duration: status === 'SUCCESS' ? '3.3869703073' : '',
    modified_duration: status === 'SUCCESS' ? '3.2803586512' : '',
    convexity: status === 'SUCCESS' ? '13.2346352129' : '',
    dv01_per_100: status === 'SUCCESS' ? '0.0340108031' : '',
    yield_source: 'INPUT',
    market_snapshot_id: 'SNAP-1',
    error_code: status === 'FAILED' ? 'INVALID_COUPON_RATE' : '',
    error_message: status === 'FAILED' ? 'Coupon rate is invalid' : '',
  }
}
