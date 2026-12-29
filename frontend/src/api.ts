/** The same fields as in BikePageService.java. */

/** DROP and removed: only a bike with an own mark or note is still shown then. */
export type Outcome = 'SEND' | 'REVIEW' | 'DROP'

export type Mark = 'INTERESTING' | 'CONTACTED' | 'VIEWED' | 'REJECTED'

/** BikeMark in BikeMarkRepository.java. */
export interface MyMark {
  mark: Mark | null
  note: string | null
  updatedAt: string
}

export interface Bike {
  id: number
  url: string
  title: string
  outcome: Outcome
  price: number | null
  highestPrice: number | null
  currency: string | null
  city: string | null
  imageUrl: string | null
  firstSeen: string
  lastSeen: string | null
  maybeGone: boolean
  removed: boolean
  score: number | null
  scoreText: string | null
  rank: number
  priceDifferencePercent: number | null
  priceText: string | null
  size: string | null
  brakes: string | null
  equipment: string | null
  severalBikes: boolean
  unclear: string[]
}

export interface Overview {
  lastCrawl: string | null
  maxPrice: number
  riderHeightCm: number
  bikes: Bike[]
  marks: Record<number, MyMark>
}

export interface Check {
  name: string
  status: 'PASS' | 'FAIL' | 'UNKNOWN'
  text: string | null
}

export interface Card {
  bike: Bike
  description: string | null
  details: Record<string, string>
  facts: Record<string, string | null>
  checks: Check[]
  strengths: string[]
  weaknesses: string[]
  damage: string[]
  toCheck: string[]
  question: string | null
  prices: { price: number; since: string }[]
  mark: MyMark | null
}

async function get<T>(path: string, signal: AbortSignal): Promise<T | null> {
  const response = await fetch(path, { signal })
  if (response.status === 404) return null
  if (!response.ok) throw new Error(`HTTP ${response.status}`)
  return response.json()
}

export const loadOverview = (signal: AbortSignal) => get<Overview>('/api/bikes', signal)

/** null: not on sale any more, or it no longer fits. */
export const loadCard = (id: number, signal: AbortSignal) => get<Card>(`/api/bikes/${id}`, signal)

async function put(path: string, body: object): Promise<MyMark> {
  const response = await fetch(path, { method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) })
  if (!response.ok) throw new Error(`HTTP ${response.status}`)
  return response.json()
}

export const saveMark = (id: number, mark: Mark | null) => put(`/api/bikes/${id}/mark`, { mark })

export const saveNote = (id: number, note: string) => put(`/api/bikes/${id}/note`, { note })
