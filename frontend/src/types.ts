export interface PricingOutputRow extends Record<string, string> {
  bond_id: string
  status: string
  kernel: string
  settlement_date: string
  yield: string
  clean_price_per_100: string
  accrued_per_100: string
  dirty_price_per_100: string
  macaulay_duration: string
  modified_duration: string
  convexity: string
  dv01_per_100: string
  yield_source: string
  market_snapshot_id: string
  error_code: string
  error_message: string
}

export interface ElasticityOutputRow extends Record<string, string> {
  alpha: string
  beta: string
  n: string
  r_squared: string
  data_type: string
  yield: string
  clean_price: string
  expected_quantity: string
  expected_proceeds: string
}

export interface RunSummary {
  total: number
  succeeded: number
  failed: number
  failures_by_error_code: Record<string, number>
  kernel: string
  snapshot_id: string
  elapsed_ms: number
  engine_version: string
}

export interface OutputFile<T> {
  data: T | null
  lastModified: string | null
}

