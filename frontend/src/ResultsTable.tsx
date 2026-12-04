import { useMemo, useState } from 'react'
import { displayValue, formatPercent } from './format'
import type { PricingOutputRow } from './types'

type StatusFilter = 'ALL' | 'SUCCESS' | 'FAILED'
type SortKey =
  | 'bond_id'
  | 'status'
  | 'kernel'
  | 'settlement_date'
  | 'yield'
  | 'clean_price_per_100'
  | 'accrued_per_100'
  | 'dirty_price_per_100'
  | 'macaulay_duration'
  | 'modified_duration'
  | 'convexity'
  | 'dv01_per_100'
  | 'error_code'

const columns: { key: SortKey; label: string; percent?: boolean }[] = [
  { key: 'bond_id', label: 'Bond ID' },
  { key: 'status', label: 'Status' },
  { key: 'kernel', label: 'Kernel' },
  { key: 'settlement_date', label: 'Settlement' },
  { key: 'yield', label: 'Yield', percent: true },
  { key: 'clean_price_per_100', label: 'Clean / 100' },
  { key: 'accrued_per_100', label: 'Accrued / 100' },
  { key: 'dirty_price_per_100', label: 'Dirty / 100' },
  { key: 'macaulay_duration', label: 'Macaulay (years)' },
  { key: 'modified_duration', label: 'Modified (years)' },
  { key: 'convexity', label: 'Convexity (years²)' },
  { key: 'dv01_per_100', label: 'DV01 / 100' },
  { key: 'error_code', label: 'Error code' },
]

export default function ResultsTable({ rows }: { rows: PricingOutputRow[] }) {
  const [query, setQuery] = useState('')
  const [status, setStatus] = useState<StatusFilter>('ALL')
  const [sortKey, setSortKey] = useState<SortKey>('bond_id')
  const [sortDirection, setSortDirection] = useState<'asc' | 'desc'>('asc')

  const visibleRows = useMemo(() => {
    const filtered = rows.filter((row) => {
      const matchesQuery = row.bond_id.toLowerCase().includes(query.trim().toLowerCase())
      const matchesStatus = status === 'ALL' || row.status.toUpperCase() === status
      return matchesQuery && matchesStatus
    })
    return filtered.sort((left, right) => {
      const comparison = compareValues(left[sortKey], right[sortKey])
      return sortDirection === 'asc' ? comparison : -comparison
    })
  }, [query, rows, sortDirection, sortKey, status])

  function chooseSort(key: SortKey) {
    if (sortKey === key) {
      setSortDirection((direction) => (direction === 'asc' ? 'desc' : 'asc'))
      return
    }
    setSortKey(key)
    setSortDirection('asc')
  }

  return (
    <section className="panel results-panel" aria-label="Bond pricing results">
      <div className="table-controls">
        <label>
          Search bond ID
          <input
            aria-label="Search bond ID"
            onChange={(event) => setQuery(event.target.value)}
            placeholder="e.g. BOND-001"
            value={query}
          />
        </label>
        <label>
          Status
          <select
            aria-label="Filter by status"
            onChange={(event) => setStatus(event.target.value as StatusFilter)}
            value={status}
          >
            <option value="ALL">All statuses</option>
            <option value="SUCCESS">Success</option>
            <option value="FAILED">Failed</option>
          </select>
        </label>
      </div>
      {visibleRows.length === 0 ? (
        <div className="empty-state" role="status">No pricing records match these filters.</div>
      ) : (
        <>
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  {columns.map((column) => (
                    <th aria-sort={sortKey === column.key ? (sortDirection === 'asc' ? 'ascending' : 'descending') : 'none'} key={column.key}>
                      <button className="table-sort" onClick={() => chooseSort(column.key)} type="button">
                        {column.label}
                        {sortKey === column.key ? (sortDirection === 'asc' ? ' ↑' : ' ↓') : ''}
                      </button>
                    </th>
                  ))}
                  <th>Details</th>
                </tr>
              </thead>
              <tbody>
                {visibleRows.map((row) => (
                  <tr className={row.status.toUpperCase() === 'FAILED' ? 'failed-row' : ''} key={row.bond_id}>
                    {columns.map((column) => (
                      <td key={column.key}>
                        {column.key === 'status' ? (
                          <span className={`status-pill ${row.status.toLowerCase()}`}>
                            {displayValue(row.status)}
                          </span>
                        ) : column.percent ? (
                          formatPercent(row[column.key])
                        ) : (
                          displayValue(row[column.key])
                        )}
                      </td>
                    ))}
                    <td>
                      <details className="row-details">
                        <summary>View</summary>
                        <dl>
                          <dt>Error message</dt><dd>{displayValue(row.error_message)}</dd>
                          <dt>Yield source</dt><dd>{displayValue(row.yield_source)}</dd>
                          <dt>Market snapshot</dt><dd>{displayValue(row.market_snapshot_id)}</dd>
                        </dl>
                      </details>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="table-caption">
            Showing {visibleRows.length} of {rows.length} records. Prices and DV01 are per 100 face value; durations are in years; convexity is in years squared.
          </p>
        </>
      )}
    </section>
  )
}

function compareValues(leftValue: string, rightValue: string): number {
  const left = leftValue.trim()
  const right = rightValue.trim()
  if (!left && right) return 1
  if (left && !right) return -1

  const numericPattern = /^[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:e[+-]?\d+)?$/i
  if (numericPattern.test(left) && numericPattern.test(right)) {
    return Number(left) - Number(right)
  }
  return left.localeCompare(right, undefined, { numeric: true, sensitivity: 'base' })
}
