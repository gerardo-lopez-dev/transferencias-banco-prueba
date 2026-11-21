export type Currency = 'PYG' | 'USD'

/** Same API as Intl.NumberFormat, but typed to accept decimal text (the runtime supports it; lib.d.ts does not). */
interface TextNumberFormat {
  format(amount: string): string
}

/**
 * Formats an amount received as text (CONSTITUTION VI-bis.2). The string goes straight to
 * Intl.NumberFormat, never through `number`, so large values keep every digit.
 */
export function formatMoney(amount: string, currency: Currency): string {
  const digits = currency === 'PYG' ? 0 : 2
  const formatter = new Intl.NumberFormat('es-PY', {
    style: 'currency',
    currency,
    currencyDisplay: 'code',
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  }) as unknown as TextNumberFormat
  return formatter.format(amount)
}

/** Formats an exchange rate received as text (`"7400"`, `"7300.5"`) the same way: es-PY, no `number` involved. */
export function formatRate(rate: string): string {
  const formatter = new Intl.NumberFormat('es-PY', {
    minimumFractionDigits: 0,
    maximumFractionDigits: 6,
  }) as unknown as TextNumberFormat
  return formatter.format(rate)
}

/**
 * Validates and normalises an amount typed by the user, always as text (CONSTITUTION VI-bis.2):
 * it never goes through `number`. Returns the API format (`1500000`, `10.50`) or `null` if invalid.
 *  - PYG: no decimals. Either digits only ("1500000") or es-PY thousands grouping: 1 to 3 digits
 *    followed by groups of "." + exactly 3 digits ("1.500.000"). Any other "." ("1000.50", "1.0000", ".500") is rejected.
 *  - USD: up to 2 decimals, "," or "." as the decimal separator; padded to 2 decimals.
 * The amount must be greater than zero.
 */
export function normalizeAmount(input: string, currency: Currency): string | null {
  const text = input.trim()
  let normalized: string
  if (currency === 'PYG') {
    if (!/^(?:\d+|\d{1,3}(?:\.\d{3})+)$/.test(text)) return null
    normalized = text.replace(/\./g, '')
  } else {
    const dotted = text.replace(',', '.')
    // Group 1 = integer part, group 2 = 1 or 2 optional decimals ("10", "10.5", "10.50"; not "10." or "1.000,50").
    const match = /^(\d+)(?:\.(\d{1,2}))?$/.exec(dotted)
    if (!match) return null
    normalized = `${match[1]}.${(match[2] ?? '').padEnd(2, '0')}`
  }
  // No non-zero digit means the amount is zero ("0", "0.00").
  if (!/[1-9]/.test(normalized)) return null
  // Leading zeros go, but the one before the dot stays: "007" → "7", "00.50" → "0.50".
  return normalized.replace(/^0+(?=\d)/, '')
}

/** Daily transfer limit per customer and currency (mirrors the backend default, ADR-032). */
export const DAILY_LIMIT: Record<Currency, string> = { PYG: '20000000', USD: '3000.00' }
