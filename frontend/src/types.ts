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

export interface FinancialConventions {
  dayCounts: string[]
  couponPolicies: string[]
  businessDayConventions: string[]
  frequencies: number[]
  unsupportedFeatures: string[]
}

export type PricingKernel = 'REFERENCE' | 'OPTIMIZED'

export interface BondContractRequest {
  bondId: string
  currency: string
  faceValue: string
  couponRate: string
  couponFrequency: number
  issueDate: string
  firstCouponDate: string | null
  maturityDate: string
  dayCount: string
  couponPolicy: string
  yieldConvention: string
  businessDayConvention: string
  calendarId: string
  endOfMonth: boolean
  redemptionPer100: string
}

export interface PriceRequest {
  bond: BondContractRequest
  settlementDate: string
  yield: string
  marketCleanPrice: null
  kernel: PricingKernel
}

export interface CashFlowsRequest {
  bond: BondContractRequest
  settlementDate: string
}

export interface PricingResultResponse {
  bondId: string
  status: string
  cleanPricePer100: string | null
  dirtyPricePer100: string | null
  accruedPer100: string | null
  yield: string | null
  macaulayDuration: string | null
  modifiedDuration: string | null
  convexity: string | null
  dv01Per100: string | null
  errorCode: string | null
  errorMessage: string | null
}

export interface CashFlowResponseRow {
  unadjustedDate: string
  paymentDate: string
  accrualStart: string
  accrualEnd: string
  couponAmountPer100: string
  principalAmountPer100: string
  totalPer100: string
}

export interface CashFlowsResponse {
  futureCashFlows: CashFlowResponseRow[]
  previousCouponDate: string
  nextCouponDate: string
  aDays: string
  eDays: string
  dscDays: string
  accruedInterestPer100: string
}

export interface ApiFieldError {
  field: string
  code: string
  message: string
}

