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
