import type { Bike, Mark, MyMark } from './api'

export type Sort = 'best' | 'cheap' | 'new' | 'bargain'

/** MINE: bikes with an own mark or note, also those that are not on sale any more. */
export type Tab = 'SEND' | 'REVIEW' | 'ALL' | 'MINE'

export interface Filter {
  tab: Tab
  text: string
  sort: Sort
}

export const NO_FILTER: Filter = { tab: 'SEND', text: '', sort: 'best' }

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

export type Marks = Record<number, MyMark | undefined>

export const MARKS: Record<Mark, string> = {
  INTERESTING: 'Интересно',
  CONTACTED: 'Написал',
  VIEWED: 'Посмотрел',
  REJECTED: 'Не подходит',
}

/** The page can hold an older copy than the one just saved, or saved in another tab. */
export function newest(a: MyMark | null | undefined, b: MyMark | null | undefined): MyMark | undefined {
  if (!a || !b) return a ?? b ?? undefined
  return Date.parse(a.updatedAt) >= Date.parse(b.updatedAt) ? a : b
}

const finished = (b: Bike, marks: Marks) => b.removed || b.outcome === 'DROP' || marks[b.id]?.mark === 'REJECTED'

function inTab(b: Bike, tab: Tab, marks: Marks): boolean {
  const mine = marks[b.id]
  switch (tab) {
    case 'MINE':
      return !!(mine?.mark || mine?.note)
    case 'ALL':
      return !b.removed && b.outcome !== 'DROP'
    default:
      return b.outcome === tab && !finished(b, marks)
  }
}

/** The server already sends the best bikes first. */
export function select(bikes: Bike[], filter: Filter, marks: Marks = {}): Bike[] {
  const words = plain(filter.text).split(/\s+/).filter(Boolean)
  const found = bikes.filter((b) => {
    const text = plain([b.title, b.city, b.size, b.brakes, b.equipment, marks[b.id]?.note].filter(Boolean).join(' '))
    return inTab(b, filter.tab, marks) && words.every((w) => text.includes(w))
  })
  if (filter.sort !== 'best') return found.sort(ORDER[filter.sort])
  // among the own bikes, those that still can be bought come first
  return filter.tab === 'MINE' ? found.sort((a, b) => Number(finished(a, marks)) - Number(finished(b, marks))) : found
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

export const MAX_COMPARED = 4

export const compareAddress = (ids: number[]) => `#/compare/${ids.join(',')}`
