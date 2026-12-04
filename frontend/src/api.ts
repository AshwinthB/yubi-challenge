import Papa from 'papaparse'
import type {
  ElasticityOutputRow,
  OutputFile,
  PricingOutputRow,
  RunSummary,
} from './types'

const API_BASE_URL = (import.meta.env['VITE_API_BASE_URL'] ?? '').replace(/\/$/, '')

export class DashboardApiError extends Error {
  readonly kind: 'connection' | 'http' | 'data'

  constructor(
    message: string,
    kind: 'connection' | 'http' | 'data',
  ) {
    super(message)
    this.name = 'DashboardApiError'
    this.kind = kind
  }
}

const pricingHeaders: (keyof PricingOutputRow)[] = [
  'bond_id',
  'status',
  'kernel',
  'settlement_date',
  'yield',
  'clean_price_per_100',
  'accrued_per_100',
  'dirty_price_per_100',
  'macaulay_duration',
  'modified_duration',
  'convexity',
  'dv01_per_100',
  'yield_source',
  'market_snapshot_id',
  'error_code',
  'error_message',
]

const elasticityHeaders: (keyof ElasticityOutputRow)[] = [
  'alpha',
  'beta',
  'n',
  'r_squared',
  'data_type',
  'yield',
  'clean_price',
  'expected_quantity',
  'expected_proceeds',
]

export async function getHealth(): Promise<void> {
  const response = await request('/api/v1/health')
  if (!response.ok) {
    throw new DashboardApiError(`Backend health check returned HTTP ${response.status}.`, 'http')
  }
}

export async function getPricingResults(): Promise<OutputFile<PricingOutputRow[]>> {
  return getCsvOutput('/api/v1/dashboard/outputs/pricing-results', pricingHeaders)
}

export async function getElasticityResults(): Promise<OutputFile<ElasticityOutputRow[]>> {
  return getCsvOutput('/api/v1/dashboard/outputs/elasticity-results', elasticityHeaders)
}

export async function getRunSummary(): Promise<OutputFile<RunSummary>> {
  const output = await getTextOutput('/api/v1/dashboard/outputs/run-summary')
  if (output.data === null) {
    return { data: null, lastModified: output.lastModified }
  }
  try {
    return { data: parseRunSummary(output.data), lastModified: output.lastModified }
  } catch (error) {
    throw new DashboardApiError(
      error instanceof Error ? `Invalid run summary: ${error.message}` : 'Invalid run summary.',
      'data',
    )
  }
}

async function getCsvOutput<Row extends Record<string, string>>(
  path: string,
  expectedHeaders: (keyof Row)[],
): Promise<OutputFile<Row[]>> {
  const output = await getTextOutput(path)
  if (output.data === null) {
    return { data: null, lastModified: output.lastModified }
  }

  const parsed = Papa.parse<Row>(output.data, {
    header: true,
    dynamicTyping: false,
    skipEmptyLines: 'greedy',
  })
  if (parsed.errors.length > 0) {
    const firstError = parsed.errors[0]
    throw new DashboardApiError(
      `Unable to parse generated CSV: ${firstError?.message ?? 'Unknown CSV parser error.'}`,
      'data',
    )
  }
  const actualHeaders = parsed.meta.fields ?? []
  const missingHeaders = expectedHeaders.filter((header) => !actualHeaders.includes(String(header)))
  if (missingHeaders.length > 0) {
    throw new DashboardApiError(
      `Generated CSV is missing required columns: ${missingHeaders.join(', ')}.`,
      'data',
    )
  }
  return { data: parsed.data, lastModified: output.lastModified }
}

async function getTextOutput(path: string): Promise<OutputFile<string>> {
  const response = await request(path)
  if (response.status === 404) {
    return { data: null, lastModified: null }
  }
  if (!response.ok) {
    throw new DashboardApiError(`Output request returned HTTP ${response.status}.`, 'http')
  }
  return {
    data: await response.text(),
    lastModified: response.headers.get('Last-Modified'),
  }
}

async function request(path: string): Promise<Response> {
  try {
    return await fetch(`${API_BASE_URL}${path}`, { cache: 'no-store' })
  } catch (error) {
    const detail = error instanceof Error ? ` ${error.message}` : ''
    throw new DashboardApiError(`Cannot connect to the Bond Engine API.${detail}`, 'connection')
  }
}

function parseRunSummary(value: string): RunSummary {
  const parsed: unknown = JSON.parse(value)
  if (!isRecord(parsed)) {
    throw new Error('Expected a JSON object.')
  }

  const total = parsed['total']
  const succeeded = parsed['succeeded']
  const failed = parsed['failed']
  const elapsedMs = parsed['elapsed_ms']
  const kernel = parsed['kernel']
  const snapshotId = parsed['snapshot_id']
  const engineVersion = parsed['engine_version']
  if (!isFiniteNumber(total)) throw new Error('Expected numeric field "total".')
  if (!isFiniteNumber(succeeded)) throw new Error('Expected numeric field "succeeded".')
  if (!isFiniteNumber(failed)) throw new Error('Expected numeric field "failed".')
  if (!isFiniteNumber(elapsedMs)) throw new Error('Expected numeric field "elapsed_ms".')
  if (typeof kernel !== 'string') throw new Error('Expected text field "kernel".')
  if (typeof snapshotId !== 'string') throw new Error('Expected text field "snapshot_id".')
  if (typeof engineVersion !== 'string') throw new Error('Expected text field "engine_version".')

  const rawFailures = parsed['failures_by_error_code']
  if (!isRecord(rawFailures)) {
    throw new Error('Expected "failures_by_error_code" to be an object.')
  }
  const failureCounts: Record<string, number> = {}
  for (const [code, count] of Object.entries(rawFailures)) {
    if (!isFiniteNumber(count)) {
      throw new Error('Expected numeric error-code counts.')
    }
    failureCounts[code] = count
  }

  return {
    total,
    succeeded,
    failed,
    failures_by_error_code: failureCounts,
    kernel,
    snapshot_id: snapshotId,
    elapsed_ms: elapsedMs,
    engine_version: engineVersion,
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value)
}
