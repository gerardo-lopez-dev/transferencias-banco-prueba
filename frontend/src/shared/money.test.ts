import { describe, expect, it } from 'vitest'
import { formatMoney, formatRate, normalizeAmount } from './money'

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

describe('normalizeAmount', () => {
  it.each([
    ['1500000', 'PYG', '1500000'],
    ['1.500.000', 'PYG', '1500000'],
    ['1.000', 'PYG', '1000'],
    ['150.000', 'PYG', '150000'],
    ['007', 'PYG', '7'],
    ['10', 'USD', '10.00'],
    ['10,5', 'USD', '10.50'],
    ['10.25', 'USD', '10.25'],
    ['0,50', 'USD', '0.50'],
  ] as const)('normalises %s (%s) to %s', (input, currency, expected) => {
    expect(normalizeAmount(input, currency)).toBe(expected)
  })

  it.each([
    ['1500,50', 'PYG'],
    ['', 'PYG'],
    ['0', 'PYG'],
    ['-5', 'PYG'],
    ['1000.50', 'PYG'],
    ['1.0000', 'PYG'],
    ['1.00', 'PYG'],
    ['10.000.0', 'PYG'],
    ['.500', 'PYG'],
    ['1..000', 'PYG'],
    ['1.000.', 'PYG'],
    ['abc', 'USD'],
    ['10,555', 'USD'],
    ['0,00', 'USD'],
    ['1e3', 'USD'],
  ] as const)('rejects %s (%s)', (input, currency) => {
    expect(normalizeAmount(input, currency)).toBeNull()
  })

  it('keeps every digit of a huge amount (never goes through number)', () => {
    expect(normalizeAmount('12345678901234567890', 'PYG')).toBe('12345678901234567890')
  })
})

describe('formatRate', () => {
  it('formats the rate text in es-PY without going through number', () => {
    expect(formatRate('7400')).toBe('7.400')
    expect(formatRate('7300.5')).toBe('7.300,5')
  })
})
