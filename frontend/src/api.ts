import Papa from 'papaparse'
import type {
  ApiFieldError,
  CashFlowsRequest,
  CashFlowsResponse,
  ElasticityOutputRow,
  FinancialConventions,
  OutputFile,
  PriceRequest,
  PricingResultResponse,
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

export class FinancialApiError extends Error {
  readonly status: number
  readonly code: string | null
  readonly fieldErrors: ApiFieldError[]

  constructor(
    message: string,
    status: number,
    code: string | null = null,
    fieldErrors: ApiFieldError[] = [],
  ) {
    super(message)
    this.name = 'FinancialApiError'
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors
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

export async function getFinancialConventions(): Promise<FinancialConventions> {
  return parseFinancialConventions(await financialJson('/api/v1/conventions'))
}

export async function priceBond(requestBody: PriceRequest): Promise<PricingResultResponse> {
  return parsePricingResult(await financialJson('/api/v1/price', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(requestBody),
  }))
}

export async function getBondCashFlows(requestBody: CashFlowsRequest): Promise<CashFlowsResponse> {
  return parseCashFlows(await financialJson('/api/v1/cashflows', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(requestBody),
  }))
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

async function request(path: string, init?: RequestInit): Promise<Response> {
  try {
    return await fetch(`${API_BASE_URL}${path}`, { ...init, cache: 'no-store' })
  } catch (error) {
    const detail = error instanceof Error ? ` ${error.message}` : ''
    throw new DashboardApiError(`Cannot connect to the Bond Engine API.${detail}`, 'connection')
  }
}

async function financialJson(path: string, init?: RequestInit): Promise<unknown> {
  const response = await request(path, init)
  let payload: unknown
  try {
    const body = await response.text()
    payload = body.length === 0 ? null : JSON.parse(body) as unknown
  } catch {
    throw new FinancialApiError(
      `The Bond Engine API returned invalid JSON (HTTP ${response.status}).`,
      response.status,
    )
  }

  if (!response.ok) {
    throw apiError(response.status, payload)
  }
  return payload
}

function apiError(status: number, payload: unknown): FinancialApiError {
  if (isRecord(payload)) {
    const code = typeof payload['code'] === 'string' ? payload['code'] : null
    const message = typeof payload['message'] === 'string' ? payload['message'] : null
    const fieldErrors = parseApiFieldErrors(payload['errors'])
    if (fieldErrors.length > 0) {
      return new FinancialApiError(
        fieldErrors.map((error) => `${error.field}: ${error.message}`).join(' '),
        status,
        code,
        fieldErrors,
      )
    }
    if (message !== null) {
      return new FinancialApiError(message, status, code)
    }
  }
  return new FinancialApiError(`Pricing request failed with HTTP ${status}.`, status)
}

function parseApiFieldErrors(value: unknown): ApiFieldError[] {
  if (!Array.isArray(value)) {
    return []
  }
  return value.map((item, index) => {
    if (!isRecord(item)
      || typeof item['field'] !== 'string'
      || typeof item['code'] !== 'string'
      || typeof item['message'] !== 'string') {
      throw new FinancialApiError(
        `The Bond Engine API returned an invalid validation error at index ${index}.`,
        0,
      )
    }
    return {
      field: item['field'],
      code: item['code'],
      message: item['message'],
    }
  })
}

function parseFinancialConventions(value: unknown): FinancialConventions {
  if (!isRecord(value)) {
    throw invalidFinancialResponse('conventions')
  }
  return {
    dayCounts: stringArray(value['dayCounts'], 'dayCounts'),
    couponPolicies: stringArray(value['couponPolicies'], 'couponPolicies'),
    businessDayConventions: stringArray(value['businessDayConventions'], 'businessDayConventions'),
    frequencies: numberArray(value['frequencies'], 'frequencies'),
    unsupportedFeatures: stringArray(value['unsupportedFeatures'], 'unsupportedFeatures'),
  }
}

function parsePricingResult(value: unknown): PricingResultResponse {
  if (!isRecord(value)) {
    throw invalidFinancialResponse('pricing result')
  }
  return {
    bondId: requiredString(value['bondId'], 'bondId'),
    status: requiredString(value['status'], 'status'),
    cleanPricePer100: nullableString(value['cleanPricePer100'], 'cleanPricePer100'),
    dirtyPricePer100: nullableString(value['dirtyPricePer100'], 'dirtyPricePer100'),
    accruedPer100: nullableString(value['accruedPer100'], 'accruedPer100'),
    yield: nullableString(value['yield'], 'yield'),
    macaulayDuration: nullableString(value['macaulayDuration'], 'macaulayDuration'),
    modifiedDuration: nullableString(value['modifiedDuration'], 'modifiedDuration'),
    convexity: nullableString(value['convexity'], 'convexity'),
    dv01Per100: nullableString(value['dv01Per100'], 'dv01Per100'),
    errorCode: nullableString(value['errorCode'], 'errorCode'),
    errorMessage: nullableString(value['errorMessage'], 'errorMessage'),
  }
}

function parseCashFlows(value: unknown): CashFlowsResponse {
  if (!isRecord(value) || !Array.isArray(value['futureCashFlows'])) {
    throw invalidFinancialResponse('cash-flow response')
  }
  return {
    futureCashFlows: value['futureCashFlows'].map((flow, index) =>
      parseCashFlow(flow, index)),
    previousCouponDate: requiredString(value['previousCouponDate'], 'previousCouponDate'),
    nextCouponDate: requiredString(value['nextCouponDate'], 'nextCouponDate'),
    aDays: requiredString(value['aDays'], 'aDays'),
    eDays: requiredString(value['eDays'], 'eDays'),
    dscDays: requiredString(value['dscDays'], 'dscDays'),
    accruedInterestPer100: requiredString(value['accruedInterestPer100'], 'accruedInterestPer100'),
  }
}

function parseCashFlow(value: unknown, index: number): CashFlowsResponse['futureCashFlows'][number] {
  if (!isRecord(value)) {
    throw invalidFinancialResponse(`cash-flow row ${index}`)
  }
  return {
    unadjustedDate: requiredString(value['unadjustedDate'], 'unadjustedDate'),
    paymentDate: requiredString(value['paymentDate'], 'paymentDate'),
    accrualStart: requiredString(value['accrualStart'], 'accrualStart'),
    accrualEnd: requiredString(value['accrualEnd'], 'accrualEnd'),
    couponAmountPer100: requiredString(value['couponAmountPer100'], 'couponAmountPer100'),
    principalAmountPer100: requiredString(value['principalAmountPer100'], 'principalAmountPer100'),
    totalPer100: requiredString(value['totalPer100'], 'totalPer100'),
  }
}

function stringArray(value: unknown, field: string): string[] {
  if (!Array.isArray(value) || !value.every((item) => typeof item === 'string')) {
    throw invalidFinancialResponse(field)
  }
  return value
}

function numberArray(value: unknown, field: string): number[] {
  if (!Array.isArray(value)
    || !value.every((item) => typeof item === 'number' && Number.isInteger(item))) {
    throw invalidFinancialResponse(field)
  }
  return value
}

function requiredString(value: unknown, field: string): string {
  if (typeof value !== 'string') {
    throw invalidFinancialResponse(field)
  }
  return value
}

function nullableString(value: unknown, field: string): string | null {
  if (value !== null && typeof value !== 'string') {
    throw invalidFinancialResponse(field)
  }
  return value
}

function invalidFinancialResponse(field: string): FinancialApiError {
  return new FinancialApiError(`The Bond Engine API returned an invalid ${field} response.`, 200)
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
