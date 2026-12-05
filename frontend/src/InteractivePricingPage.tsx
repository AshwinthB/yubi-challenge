import { useEffect, useState, type FormEvent } from 'react'
import {
  DashboardApiError,
  FinancialApiError,
  getBondCashFlows,
  getFinancialConventions,
  priceBond,
} from './api'
import type {
  BondContractRequest,
  CashFlowsResponse,
  FinancialConventions,
  PricingKernel,
  PricingResultResponse,
} from './types'

type FormField =
  | 'faceValue'
  | 'couponRate'
  | 'yield'
  | 'issueDate'
  | 'maturityDate'
  | 'settlementDate'
  | 'couponFrequency'
  | 'dayCount'
  | 'couponPolicy'

type FormValues = Record<FormField, string>
type FieldErrors = Partial<Record<FormField, string>>

type RequestOutcome<T> =
  | { status: 'success'; value: T }
  | { status: 'error'; error: unknown }

interface PricingOutcomes {
  reference: RequestOutcome<PricingResultResponse>
  optimized: RequestOutcome<PricingResultResponse>
  cashFlows: RequestOutcome<CashFlowsResponse>
}

const formFields: FormField[] = [
  'faceValue',
  'couponRate',
  'yield',
  'issueDate',
  'maturityDate',
  'settlementDate',
  'couponFrequency',
  'dayCount',
  'couponPolicy',
]

const initialForm: FormValues = {
  faceValue: '100000',
  couponRate: '0.05',
  yield: '0.05',
  issueDate: '2025-01-15',
  maturityDate: '2030-01-15',
  settlementDate: '2026-03-15',
  couponFrequency: '2',
  dayCount: 'ACT_ACT_ICMA',
  couponPolicy: 'FIXED_PER_PERIOD',
}

export default function InteractivePricingPage() {
  const [form, setForm] = useState<FormValues>(initialForm)
  const [conventions, setConventions] = useState<FinancialConventions | null>(null)
  const [optionsError, setOptionsError] = useState<string | null>(null)
  const [loadingOptions, setLoadingOptions] = useState(true)
  const [submitting, setSubmitting] = useState(false)
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [requestError, setRequestError] = useState<string | null>(null)
  const [outcomes, setOutcomes] = useState<PricingOutcomes | null>(null)

  useEffect(() => {
    let active = true
    void getFinancialConventions()
      .then((response) => {
        if (active) {
          setConventions(response)
          setLoadingOptions(false)
        }
      })
      .catch((error: unknown) => {
        if (active) {
          setOptionsError(errorMessage(error))
          setLoadingOptions(false)
        }
      })
    return () => {
      active = false
    }
  }, [])

  function updateField(field: FormField, value: string) {
    setForm((current) => ({ ...current, [field]: value }))
    setOutcomes(null)
    setRequestError(null)
    setFieldErrors((current) => {
      const next = { ...current }
      delete next[field]
      return next
    })
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setRequestError(null)
    setOutcomes(null)
    if (conventions === null) {
      setRequestError('Pricing options are unavailable until the API returns its supported conventions.')
      return
    }

    const errors = validateForm(form, conventions)
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) {
      return
    }

    setSubmitting(true)
    const bond = buildBondRequest(form)
    try {
      const [reference, optimized, cashFlows] = await Promise.allSettled([
        priceBond({
          bond,
          settlementDate: form.settlementDate,
          yield: form.yield.trim(),
          marketCleanPrice: null,
          kernel: 'REFERENCE',
        }),
        priceBond({
          bond,
          settlementDate: form.settlementDate,
          yield: form.yield.trim(),
          marketCleanPrice: null,
          kernel: 'OPTIMIZED',
        }),
        getBondCashFlows({ bond, settlementDate: form.settlementDate }),
      ])

      const nextOutcomes: PricingOutcomes = {
        reference: toOutcome(reference),
        optimized: toOutcome(optimized),
        cashFlows: toOutcome(cashFlows),
      }
      setOutcomes(nextOutcomes)

      const rejected: [string, PromiseRejectedResult][] = []
      if (reference.status === 'rejected') rejected.push(['ReferenceKernel', reference])
      if (optimized.status === 'rejected') rejected.push(['OptimizedKernel', optimized])
      if (cashFlows.status === 'rejected') rejected.push(['Cash-flow schedule', cashFlows])
      if (rejected.length > 0) {
        setRequestError(rejected
          .map(([operation, result]) => `${operation}: ${errorMessage(result.reason)}`)
          .join(' · '))
        setFieldErrors(fieldErrorsFrom(rejected.map(([, result]) => result.reason)))
      }
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="interactive-pricing">
      <section className="panel interactive-form-panel">
        <div className="section-heading">
          <div>
            <p className="eyebrow">LIVE JAVA PRICING</p>
            <h2>Bond contract and valuation inputs</h2>
          </div>
        </div>

        {loadingOptions && <p className="form-footnote" role="status">Loading supported conventions…</p>}
        {optionsError && (
          <div className="notice error-notice" role="alert">
            Supported pricing options could not be loaded: {optionsError}
          </div>
        )}

        <form onSubmit={(event) => void submit(event)} noValidate>
          <div className="interactive-form-grid">
            <FormInput
              error={fieldErrors.faceValue}
              id="interactive-face-value"
              label="Face value (USD)"
              min="0.01"
              onChange={(value) => updateField('faceValue', value)}
              step="any"
              type="number"
              disabled={submitting}
              value={form.faceValue}
            />
            <FormInput
              error={fieldErrors.couponRate}
              id="interactive-coupon-rate"
              label="Coupon rate (decimal)"
              max="1"
              min="0"
              onChange={(value) => updateField('couponRate', value)}
              step="any"
              type="number"
              disabled={submitting}
              value={form.couponRate}
            />
            <FormInput
              error={fieldErrors.yield}
              id="interactive-yield"
              label="Annual yield (decimal)"
              max="1"
              min="-0.5"
              onChange={(value) => updateField('yield', value)}
              step="any"
              type="number"
              disabled={submitting}
              value={form.yield}
            />
            <FormInput
              error={fieldErrors.issueDate}
              id="interactive-issue-date"
              label="Issue date"
              onChange={(value) => updateField('issueDate', value)}
              disabled={submitting}
              type="date"
              value={form.issueDate}
            />
            <FormInput
              error={fieldErrors.maturityDate}
              id="interactive-maturity-date"
              label="Maturity date"
              onChange={(value) => updateField('maturityDate', value)}
              disabled={submitting}
              type="date"
              value={form.maturityDate}
            />
            <FormInput
              error={fieldErrors.settlementDate}
              id="interactive-settlement-date"
              label="Settlement date"
              onChange={(value) => updateField('settlementDate', value)}
              disabled={submitting}
              type="date"
              value={form.settlementDate}
            />
            <div className="interactive-field">
              <label htmlFor="interactive-frequency">Coupon frequency</label>
              <select
                aria-describedby={fieldErrors.couponFrequency ? 'interactive-frequency-error' : undefined}
                aria-invalid={Boolean(fieldErrors.couponFrequency)}
                disabled={conventions === null || submitting}
                id="interactive-frequency"
                onChange={(event) => updateField('couponFrequency', event.target.value)}
                value={form.couponFrequency}
              >
                {(conventions?.frequencies ?? []).map((frequency) => (
                  <option key={frequency} value={frequency}>
                    {frequency === 0 ? 'Zero coupon (0)' : `${frequency} per year`}
                  </option>
                ))}
              </select>
              <FieldError field="interactive-frequency" message={fieldErrors.couponFrequency} />
            </div>
            <div className="interactive-field">
              <label htmlFor="interactive-day-count">Day-count convention</label>
              <select
                aria-describedby={fieldErrors.dayCount ? 'interactive-day-count-error' : undefined}
                aria-invalid={Boolean(fieldErrors.dayCount)}
                disabled={conventions === null || submitting}
                id="interactive-day-count"
                onChange={(event) => updateField('dayCount', event.target.value)}
                value={form.dayCount}
              >
                {(conventions?.dayCounts ?? []).map((basis) => (
                  <option key={basis} value={basis}>{formatEnum(basis)}</option>
                ))}
              </select>
              <FieldError field="interactive-day-count" message={fieldErrors.dayCount} />
            </div>
            <div className="interactive-field">
              <label htmlFor="interactive-coupon-policy">Coupon amount policy</label>
              <select
                aria-describedby={fieldErrors.couponPolicy ? 'interactive-coupon-policy-error' : undefined}
                aria-invalid={Boolean(fieldErrors.couponPolicy)}
                disabled={conventions === null || submitting}
                id="interactive-coupon-policy"
                onChange={(event) => updateField('couponPolicy', event.target.value)}
                value={form.couponPolicy}
              >
                {(conventions?.couponPolicies ?? []).map((policy) => (
                  <option key={policy} value={policy}>{formatEnum(policy)}</option>
                ))}
              </select>
              <FieldError field="interactive-coupon-policy" message={fieldErrors.couponPolicy} />
            </div>
          </div>
          <p className="form-footnote">
            Enter rates as decimals (0.05 = 5%). The API returns prices, accrued interest, cash flows and DV01 per 100 face value.
          </p>
          {requestError && (
            <div className="notice error-notice action-error" role="alert">
              <strong>Pricing request was not fully successful.</strong> {requestError}
            </div>
          )}
          <div className="interactive-actions">
            <button
              className="primary-button"
              disabled={submitting || conventions === null}
              type="submit"
            >
              {submitting ? 'Pricing…' : 'Price bond'}
            </button>
            {submitting && <span role="status">Submitting to both Java pricing kernels…</span>}
          </div>
        </form>
      </section>

      {outcomes && (
        <>
          <div className="interactive-results-grid">
            <PricingResultPanel kernel="REFERENCE" outcome={outcomes.reference} />
            <PricingResultPanel kernel="OPTIMIZED" outcome={outcomes.optimized} />
          </div>
          <CashFlowsPanel outcome={outcomes.cashFlows} />
        </>
      )}
    </div>
  )
}

function FormInput({
  error,
  id,
  label,
  max,
  min,
  onChange,
  disabled,
  step,
  type,
  value,
}: {
  error: string | undefined
  id: string
  label: string
  max?: string
  min?: string
  onChange: (value: string) => void
  disabled: boolean
  step?: string
  type: 'date' | 'number'
  value: string
}) {
  return (
    <div className="interactive-field">
      <label htmlFor={id}>{label}</label>
      <input
        aria-describedby={error ? `${id}-error` : undefined}
        aria-invalid={Boolean(error)}
        disabled={disabled}
        id={id}
        max={max}
        min={min}
        onChange={(event) => onChange(event.target.value)}
        required
        step={step}
        type={type}
        value={value}
      />
      <FieldError field={id} message={error} />
    </div>
  )
}

function FieldError({ field, message }: { field: string; message: string | undefined }) {
  if (!message) return null
  return <span className="field-error" id={`${field}-error`}>{message}</span>
}

function PricingResultPanel({
  kernel,
  outcome,
}: {
  kernel: PricingKernel
  outcome: RequestOutcome<PricingResultResponse>
}) {
  return (
    <section className="panel interactive-result-panel" data-testid={`kernel-result-${kernel.toLowerCase()}`}>
      <div className="section-heading">
        <div>
          <p className="eyebrow">{kernel} KERNEL</p>
          <h2>Pricing and risk results</h2>
        </div>
      </div>
      {outcome.status === 'error' ? (
        <div className="notice error-notice" role="alert">{errorMessage(outcome.error)}</div>
      ) : (
        <div className="metric-grid interactive-metrics">
          <Metric label="Clean price / 100" value={outcome.value.cleanPricePer100} />
          <Metric label="Dirty price / 100" value={outcome.value.dirtyPricePer100} />
          <Metric label="Accrued / 100" value={outcome.value.accruedPer100} />
          <Metric label="Macaulay duration (years)" value={outcome.value.macaulayDuration} />
          <Metric label="Modified duration (years)" value={outcome.value.modifiedDuration} />
          <Metric label="DV01 / 100" value={outcome.value.dv01Per100} />
        </div>
      )}
    </section>
  )
}

function CashFlowsPanel({ outcome }: { outcome: RequestOutcome<CashFlowsResponse> }) {
  return (
    <section className="panel interactive-cashflows-panel">
      <div className="section-heading">
        <div>
          <p className="eyebrow">JAVA-GENERATED SCHEDULE</p>
          <h2>Future coupon periods and cash flows</h2>
        </div>
      </div>
      {outcome.status === 'error' ? (
        <div className="notice error-notice" role="alert">{errorMessage(outcome.error)}</div>
      ) : (
        <>
          <div className="detail-grid interactive-period-details">
            <DetailItem label="Previous coupon date" value={outcome.value.previousCouponDate} />
            <DetailItem label="Next coupon date" value={outcome.value.nextCouponDate} />
            <DetailItem label="Accrued interest / 100" value={outcome.value.accruedInterestPer100} />
            <DetailItem label="A / E / DSC days" value={`${outcome.value.aDays} / ${outcome.value.eDays} / ${outcome.value.dscDays}`} />
          </div>
          {outcome.value.futureCashFlows.length === 0 ? (
            <div className="empty-state" role="status">The backend returned no future cash flows for this settlement date.</div>
          ) : (
            <div className="table-scroll">
              <table className="interactive-cashflow-table">
                <caption>Future schedule and cash flows returned by the Java API, per 100 face value</caption>
                <thead>
                  <tr>
                    <th scope="col">Accrual start</th>
                    <th scope="col">Accrual end</th>
                    <th scope="col">Unadjusted date</th>
                    <th scope="col">Payment date</th>
                    <th scope="col">Coupon</th>
                    <th scope="col">Principal</th>
                    <th scope="col">Total</th>
                  </tr>
                </thead>
                <tbody>
                  {outcome.value.futureCashFlows.map((flow, index) => (
                    <tr key={`${flow.unadjustedDate}-${index}`}>
                      <td>{flow.accrualStart}</td>
                      <td>{flow.accrualEnd}</td>
                      <td>{flow.unadjustedDate}</td>
                      <td>{flow.paymentDate}</td>
                      <td>{flow.couponAmountPer100}</td>
                      <td>{flow.principalAmountPer100}</td>
                      <td>{flow.totalPer100}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </>
      )}
    </section>
  )
}

function Metric({ label, value }: { label: string; value: string | null }) {
  return (
    <div className="metric-card">
      <span className="metric-label">{label}</span>
      <strong className="metric-value">{value ?? 'N/A'}</strong>
      <span className="metric-detail">Actual backend response</span>
    </div>
  )
}

function DetailItem({ label, value }: { label: string; value: string }) {
  return <div className="detail-item"><span>{label}</span><strong>{value}</strong></div>
}

function validateForm(form: FormValues, conventions: FinancialConventions): FieldErrors {
  const errors: FieldErrors = {}
  const faceValue = parseDecimal(form.faceValue)
  const couponRate = parseDecimal(form.couponRate)
  const yieldValue = parseDecimal(form.yield)
  const frequency = Number(form.couponFrequency)

  if (faceValue === null || faceValue <= 0) {
    errors.faceValue = 'Face value must be a positive decimal amount.'
  }
  if (couponRate === null || couponRate < 0 || couponRate > 1) {
    errors.couponRate = 'Coupon rate must be a decimal between 0 and 1 inclusive.'
  }
  if (yieldValue === null || yieldValue < -0.5 || yieldValue > 1) {
    errors.yield = 'Annual yield must be a decimal in the supported range [-0.5, 1.0].'
  }

  if (!isValidDate(form.issueDate)) {
    errors.issueDate = 'Enter a valid issue date.'
  }
  if (!isValidDate(form.maturityDate)) {
    errors.maturityDate = 'Enter a valid maturity date.'
  } else if (isValidDate(form.issueDate) && form.maturityDate <= form.issueDate) {
    errors.maturityDate = 'Maturity date must be after issue date.'
  }
  if (!isValidDate(form.settlementDate)) {
    errors.settlementDate = 'Enter a valid settlement date.'
  } else if (isValidDate(form.issueDate) && form.settlementDate < form.issueDate) {
    errors.settlementDate = 'Settlement date must not be before issue date.'
  } else if (isValidDate(form.maturityDate) && form.settlementDate >= form.maturityDate) {
    errors.settlementDate = 'Settlement date must be before maturity date.'
  }

  if (!conventions.frequencies.includes(frequency)) {
    errors.couponFrequency = 'Choose a supported coupon frequency.'
  } else if (frequency === 0 && couponRate !== null && couponRate !== 0) {
    errors.couponRate = 'A zero-coupon bond must have a coupon rate of zero.'
  }
  if (!conventions.dayCounts.includes(form.dayCount)) {
    errors.dayCount = 'Choose a supported day-count convention.'
  }
  if (!conventions.couponPolicies.includes(form.couponPolicy)) {
    errors.couponPolicy = 'Choose a supported coupon amount policy.'
  }
  return errors
}

function parseDecimal(value: string): number | null {
  if (!/^[+-]?(?:\d+(?:\.\d*)?|\.\d+)$/.test(value.trim())) {
    return null
  }
  const parsed = Number(value)
  return Number.isFinite(parsed) ? parsed : null
}

function isValidDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) {
    return false
  }
  const parsed = new Date(`${value}T00:00:00Z`)
  return !Number.isNaN(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value
}

function buildBondRequest(form: FormValues): BondContractRequest {
  return {
    bondId: 'INTERACTIVE-PRICING',
    currency: 'USD',
    faceValue: form.faceValue.trim(),
    couponRate: form.couponRate.trim(),
    couponFrequency: Number(form.couponFrequency),
    issueDate: form.issueDate,
    firstCouponDate: null,
    maturityDate: form.maturityDate,
    dayCount: form.dayCount,
    couponPolicy: form.couponPolicy,
    yieldConvention: 'PERIODIC_COUPON_YIELD_STREET',
    businessDayConvention: 'UNADJUSTED',
    calendarId: 'TEST',
    endOfMonth: false,
    redemptionPer100: '100',
  }
}

function toOutcome<T>(result: PromiseSettledResult<T>): RequestOutcome<T> {
  return result.status === 'fulfilled'
    ? { status: 'success', value: result.value }
    : { status: 'error', error: result.reason }
}

function errorMessage(error: unknown): string {
  if (error instanceof FinancialApiError) {
    return error.code === null ? error.message : `${error.code}: ${error.message}`
  }
  if (error instanceof DashboardApiError) {
    return error.message
  }
  if (error instanceof Error) {
    return error.message
  }
  return 'The pricing request failed for an unknown reason.'
}

function fieldErrorsFrom(errors: unknown[]): FieldErrors {
  const fieldErrors: FieldErrors = {}
  for (const error of errors) {
    if (error instanceof FinancialApiError) {
      for (const detail of error.fieldErrors) {
        const field = formFieldFor(detail.field)
        if (field !== null) {
          fieldErrors[field] = detail.message
        }
      }
    }
  }
  return fieldErrors
}

function formFieldFor(field: string): FormField | null {
  const name = field.replace(/^bond\./, '').split(',')[0]
  return formFields.find((formField) => formField === name) ?? null
}

function formatEnum(value: string): string {
  return value.replaceAll('_', ' ')
}
