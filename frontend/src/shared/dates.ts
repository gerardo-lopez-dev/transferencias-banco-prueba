const PARAGUAY_TZ = 'America/Asuncion'

/** A calendar day as `YYYY-MM-DD`. */
export type IsoDate = string

/** Today's calendar day in Paraguay, whatever the machine's time zone is. */
export function todayInParaguay(now: Date = new Date()): IsoDate {
  // The `en-CA` locale formats dates as YYYY-MM-DD.
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: PARAGUAY_TZ,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(now)
}

/** Calendar arithmetic on `YYYY-MM-DD` (done in UTC, so no daylight-saving surprises). */
export function addDays(date: IsoDate, days: number): IsoDate {
  const [y, m, d] = date.split('-').map(Number) as [number, number, number]
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10)
}

export function startOfMonth(date: IsoDate): IsoDate {
  return `${date.slice(0, 8)}01`
}

/** `YYYY-MM-DD` -> a local-midnight `Date`, which is what the calendar widget works with. */
export function toLocalDate(date: IsoDate): Date {
  const [y, m, d] = date.split('-').map(Number) as [number, number, number]
  return new Date(y, m - 1, d)
}

/** A calendar widget day (local midnight) -> `YYYY-MM-DD`. */
export function fromLocalDate(date: Date): IsoDate {
  const mm = String(date.getMonth() + 1).padStart(2, '0')
  const dd = String(date.getDate()).padStart(2, '0')
  return `${date.getFullYear()}-${mm}-${dd}`
}

/** `YYYY-MM-DD` -> `dd/MM/yyyy`. */
export function formatDay(date: IsoDate): string {
  const [y, m, d] = date.split('-')
  return `${d}/${m}/${y}`
}

const dateTimeFormat = new Intl.DateTimeFormat('es-PY', {
  timeZone: PARAGUAY_TZ,
  dateStyle: 'short',
  timeStyle: 'short',
})

/** A UTC instant shown in Paraguay time. */
export function formatDateTime(instant: string): string {
  return dateTimeFormat.format(new Date(instant))
}
