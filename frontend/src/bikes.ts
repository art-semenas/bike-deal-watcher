import type { Bike, Outcome } from './api'

export type Sort = 'best' | 'cheap' | 'new' | 'bargain'

export interface Filter {
  outcome: Outcome | 'ALL'
  text: string
  sort: Sort
}

export const NO_FILTER: Filter = { outcome: 'SEND', text: '', sort: 'best' }

/** Lets "siauliai" find "Šiauliai". */
const plain = (text: string) => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase()

/** Unknown values go last. */
const ascending = (a: number | null, b: number | null) =>
  a === b ? 0 : a === null ? 1 : b === null ? -1 : a - b

const ORDER: Record<Exclude<Sort, 'best'>, (a: Bike, b: Bike) => number> = {
  cheap: (a, b) => ascending(a.price, b.price),
  new: (a, b) => Date.parse(b.firstSeen) - Date.parse(a.firstSeen),
  bargain: (a, b) => ascending(a.priceDifferencePercent, b.priceDifferencePercent),
}

/** The server already sends the best bikes first. */
export function select(bikes: Bike[], filter: Filter): Bike[] {
  const words = plain(filter.text).split(/\s+/).filter(Boolean)
  const found = bikes.filter((b) => {
    const text = plain([b.title, b.city, b.size, b.brakes, b.equipment].filter(Boolean).join(' '))
    return (filter.outcome === 'ALL' || b.outcome === filter.outcome) && words.every((w) => text.includes(w))
  })
  return filter.sort === 'best' ? found : found.sort(ORDER[filter.sort])
}

export function money(value: number | null, currency: string | null = 'EUR'): string {
  if (value === null) return 'цена не указана'
  return `${value.toLocaleString('ru-RU')} ${currency === 'EUR' ? '€' : (currency ?? '')}`.trim()
}

export const day = (iso: string) => new Date(iso).toLocaleDateString('ru-RU')

export const dayAndTime = (iso: string) =>
  new Date(iso).toLocaleString('ru-RU', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' })

/** The age of the ad is not known, only when the app first saw it. */
export function foundAgo(iso: string, now = new Date()): string {
  const midnight = (d: Date) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime()
  const days = Math.round((midnight(now) - midnight(new Date(iso))) / 86_400_000)
  return days <= 0 ? 'найден сегодня' : days === 1 ? 'найден вчера' : `найден ${days} дн. назад`
}
