import { useSearchParams } from 'react-router'
import { z } from 'zod'
import type { IsoDate } from '../../shared/dates'

const day = z.iso.date()

const filterSchema = z
  .object({
    from: day.optional(),
    to: day.optional(),
    page: z.coerce.number().int().min(0).default(0),
  })
  // `from` after `to` is meaningless: the whole range is ignored.
  .refine((v) => !v.from || !v.to || v.from <= v.to)

export interface EntriesFilter {
  from?: IsoDate | undefined
  to?: IsoDate | undefined
  page: number
}

/** Reads one param; anything that does not validate counts as absent. */
function parse(params: URLSearchParams): EntriesFilter {
  const raw = {
    from: params.get('from') ?? undefined,
    to: params.get('to') ?? undefined,
    page: params.get('page') ?? undefined,
  }
  const whole = filterSchema.safeParse(raw)
  if (whole.success) return whole.data
  // Validate each param on its own, so one bad value does not drop the others.
  const from = day.safeParse(raw.from)
  const to = day.safeParse(raw.to)
  const page = z.coerce.number().int().min(0).safeParse(raw.page)
  const fromOk = from.success ? from.data : undefined
  const toOk = to.success ? to.data : undefined
  const consistent = !fromOk || !toOk || fromOk <= toOk
  return {
    from: consistent ? fromOk : undefined,
    to: consistent ? toOk : undefined,
    page: page.success ? page.data : 0,
  }
}

/** The date range and the page live in the URL (`?from&to&page`), so reload and share keep them. */
export function useEntriesFilter() {
  const [params, setParams] = useSearchParams()
  const filter = parse(params)

  function write(next: EntriesFilter) {
    const out = new URLSearchParams()
    if (next.from) out.set('from', next.from)
    if (next.to) out.set('to', next.to)
    out.set('page', String(next.page))
    setParams(out)
  }

  return {
    filter,
    /** Changing the range always goes back to the first page. */
    setRange: (from: IsoDate | undefined, to: IsoDate | undefined) => write({ from, to, page: 0 }),
    setPage: (page: number) => write({ ...filter, page }),
  }
}
