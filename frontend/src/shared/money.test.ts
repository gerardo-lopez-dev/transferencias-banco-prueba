import { describe, expect, it } from 'vitest'
import { formatMoney } from './money'

// Intl uses a non-breaking space between the code and the number: normalise it for the asserts.
const plain = (text: string) => text.replace(/\s/g, ' ')

describe('formatMoney', () => {
  it('formats PYG with the code and no decimals', () => {
    expect(plain(formatMoney('1500000', 'PYG'))).toBe('PYG 1.500.000')
  })

  it('formats USD with the code and two decimals', () => {
    expect(plain(formatMoney('1234.5', 'USD'))).toBe('USD 1.234,50')
  })

  it('keeps every digit of a value a double cannot represent (no float)', () => {
    expect(plain(formatMoney('12345678901234567.89', 'USD'))).toBe('USD 12.345.678.901.234.567,89')
  })
})
