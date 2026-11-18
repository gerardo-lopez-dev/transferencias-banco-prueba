import { CalendarIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { DateRange } from 'react-day-picker'
import { es } from 'date-fns/locale'
import { Button } from '@/components/ui/button'
import { Calendar } from '@/components/ui/calendar'
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/popover'
import {
  addDays,
  formatDay,
  fromLocalDate,
  startOfMonth,
  todayInParaguay,
  toLocalDate,
  type IsoDate,
} from '../../shared/dates'

interface Props {
  from: IsoDate | undefined
  to: IsoDate | undefined
  onChange: (from: IsoDate | undefined, to: IsoDate | undefined) => void
}

const PRESETS = [
  { label: 'Últimos 7 días', range: (today: IsoDate) => [addDays(today, -6), today] as const },
  { label: 'Últimos 30 días', range: (today: IsoDate) => [addDays(today, -29), today] as const },
  { label: 'Este mes', range: (today: IsoDate) => [startOfMonth(today), today] as const },
]

function triggerLabel(from: IsoDate | undefined, to: IsoDate | undefined): string {
  if (from && to) return `${formatDay(from)} – ${formatDay(to)}`
  if (from) return `${formatDay(from)} – …`
  if (to) return `… – ${formatDay(to)}`
  return 'Elegí un período'
}

/** True on screens at least 640px wide (two months fit); false when the query is unavailable. */
function useWideScreen(): boolean {
  const query = '(min-width: 640px)'
  const [wide, setWide] = useState(() => window.matchMedia(query).matches)
  useEffect(() => {
    const media = window.matchMedia(query)
    const update = () => setWide(media.matches)
    media.addEventListener('change', update)
    return () => media.removeEventListener('change', update)
  }, [])
  return wide
}

/** Date range filter: shadcn Popover + Calendar (range mode), Spanish, weeks starting on Monday. */
export function DateRangePicker({ from, to, onChange }: Props) {
  const [open, setOpen] = useState(false)
  const wide = useWideScreen()
  const selected: DateRange | undefined =
    from || to
      ? {
          from: from ? toLocalDate(from) : undefined,
          to: to ? toLocalDate(to) : undefined,
        }
      : undefined

  function handleSelect(range: DateRange | undefined) {
    if (!range?.from) {
      onChange(undefined, undefined)
      return
    }
    const start = fromLocalDate(range.from)
    const end = range.to ? fromLocalDate(range.to) : undefined
    onChange(start, end ?? start)
    if (end && end !== start) setOpen(false)
  }

  function applyPreset(range: readonly [IsoDate, IsoDate]) {
    onChange(range[0], range[1])
    setOpen(false)
  }

  return (
    <div className="flex flex-wrap items-center gap-2">
      <Popover open={open} onOpenChange={setOpen}>
        <PopoverTrigger asChild>
          <Button variant="outline" className="justify-start font-normal" aria-label="Período">
            <CalendarIcon aria-hidden="true" />
            {triggerLabel(from, to)}
          </Button>
        </PopoverTrigger>
        <PopoverContent className="w-auto p-0" align="start">
          <div className="flex flex-col sm:flex-row">
            <div className="flex flex-row flex-wrap gap-1 border-b p-2 sm:flex-col sm:border-r sm:border-b-0">
              {PRESETS.map((preset) => (
                <Button
                  key={preset.label}
                  variant="ghost"
                  size="sm"
                  className="justify-start"
                  onClick={() => applyPreset(preset.range(todayInParaguay()))}
                >
                  {preset.label}
                </Button>
              ))}
            </div>
            <Calendar
              mode="range"
              locale={es}
              weekStartsOn={1}
              numberOfMonths={wide ? 2 : 1}
              defaultMonth={toLocalDate(to ?? from ?? todayInParaguay())}
              selected={selected}
              onSelect={handleSelect}
              disabled={{ after: toLocalDate(todayInParaguay()) }}
            />
          </div>
        </PopoverContent>
      </Popover>
      {(from || to) && (
        <Button variant="ghost" onClick={() => onChange(undefined, undefined)}>
          Limpiar
        </Button>
      )}
    </div>
  )
}
