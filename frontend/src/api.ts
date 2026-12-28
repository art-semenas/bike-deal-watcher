/** The same fields as in BikePageService.java. */

export type Outcome = 'SEND' | 'REVIEW'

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
  checks: Check[]
  strengths: string[]
  weaknesses: string[]
  damage: string[]
  toCheck: string[]
  question: string | null
  prices: { price: number; since: string }[]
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
