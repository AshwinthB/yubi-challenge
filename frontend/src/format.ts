export function displayValue(value: string | number | null | undefined): string {
  if (value === null || value === undefined || String(value).trim() === '') {
    return 'N/A'
  }
  return String(value)
}

export function formatPercent(value: string | null | undefined): string {
  if (!value || !/^[+-]?\d+(?:\.\d+)?$/.test(value)) {
    return 'N/A'
  }

  const negative = value.startsWith('-')
  const unsigned = value.replace(/^[+-]/, '')
  const parts = unsigned.split('.')
  const whole = parts[0] ?? '0'
  const fraction = parts[1] ?? ''
  const digits = `${whole}${fraction}`
  const decimalPosition = whole.length + 2
  const padded = digits.padEnd(decimalPosition, '0')
  const integerPart = padded.slice(0, decimalPosition).replace(/^0+(?=\d)/, '') || '0'
  const outputScale = Math.max(2, fraction.length)
  const decimalPart = padded.slice(decimalPosition).padEnd(outputScale, '0').slice(0, outputScale)
  return `${negative ? '-' : ''}${integerPart}.${decimalPart}%`
}

export function average(values: string[]): string {
  const numbers = values
    .filter((value) => value.trim() !== '')
    .map(Number)
    .filter(Number.isFinite)
  if (numbers.length === 0) {
    return 'N/A'
  }
  return (numbers.reduce((sum, value) => sum + value, 0) / numbers.length).toFixed(4)
}

export function formatDate(value: string | null | undefined): string {
  if (!value) {
    return 'N/A'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? value
    : new Intl.DateTimeFormat('en-US', {
        dateStyle: 'medium',
        timeStyle: 'short',
        timeZone: 'UTC',
      }).format(date)
}
