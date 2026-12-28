import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import type { Bike, Card, Overview } from './api'
import { App } from './App'
import { foundAgo, money, NO_FILTER, select } from './bikes'

const bike = (over: Partial<Bike>): Bike => ({
  id: 1, url: 'https://www.skelbiu.lt/x-1.html', title: 'Cube Nuroad Race FE', outcome: 'SEND', price: 620, highestPrice: 620,
  currency: 'EUR', city: 'Vilnius', imageUrl: null, firstSeen: '2026-12-20T10:00:00Z', lastSeen: '2026-12-28T10:00:00Z',
  maybeGone: false, score: 74, scoreText: 'хороший вариант (74 из 100), надёжность высокая', rank: 70, priceDifferencePercent: -20,
  priceText: null, size: '56 cm, L', brakes: 'гидравлические дисковые', equipment: 'Shimano GRX 400 2x10', severalBikes: false,
  unclear: [], ...over,
})

const cube = bike({})
const scott = bike({ id: 2, title: 'Scott Speedster Gravel 10', price: 500, highestPrice: 650, city: 'Šiauliai', priceDifferencePercent: null,
  firstSeen: '2026-12-27T10:00:00Z' })
const trek = bike({ id: 3, title: 'Trek Checkpoint', outcome: 'REVIEW', price: null, highestPrice: null, brakes: null, maybeGone: true,
  unclear: ['тип тормозов не указан'] })
const bikes = [cube, scott, trek]
const ids = (found: Bike[]) => found.map((b) => b.id)

describe('select', () => {
  const all = { ...NO_FILTER, outcome: 'ALL' as const }

  it('keeps the order of the server and shows only matches at first', () => {
    expect(ids(select(bikes, NO_FILTER))).toEqual([1, 2])
  })
  it('finds a city without Lithuanian letters and every word of the search', () => {
    expect(ids(select(bikes, { ...all, text: 'siauliai' }))).toEqual([2])
    expect(ids(select(bikes, { ...all, text: 'grx cube' }))).toEqual([1])
    expect(select(bikes, { ...all, text: 'cube scott' })).toEqual([])
  })
  it('puts unknown prices last and does not change the original list', () => {
    expect(ids(select(bikes, { ...all, sort: 'cheap' }))).toEqual([2, 1, 3])
    expect(ids(select(bikes, { ...all, sort: 'bargain' })).at(-1)).toBe(2)
    expect(ids(select(bikes, { ...all, sort: 'new' }))[0]).toBe(2)
    expect(ids(bikes)).toEqual([1, 2, 3])
  })
})

it('writes prices and dates in words', () => {
  expect(money(null)).toBe('цена не указана')
  expect(money(649.5)).toBe('649,5 €')
  const now = new Date(2026, 11, 28, 1)
  expect(foundAgo(new Date(2026, 11, 27, 23).toISOString(), now)).toBe('найден вчера')
  expect(foundAgo(new Date(2026, 11, 28, 0).toISOString(), now)).toBe('найден сегодня')
})

describe('App', () => {
  const overview: Overview = { lastCrawl: '2026-12-28T12:21:30Z', maxPrice: 800, riderHeightCm: 180, bikes }
  const card: Card = {
    bike: trek, description: 'Parduodu <img src=x onerror=alert(1)>', details: { Gamintojas: 'Trek' },
    checks: [{ name: 'Тормоза', status: 'UNKNOWN', text: 'тип тормозов не указан' }], strengths: ['сквозные оси'], weaknesses: [],
    damage: [], toCheck: [], question: 'Sveiki! Kokie stabdžiai?', prices: [{ price: 700, since: '2026-12-20T10:00:00Z' }],
  }
  const server = (answer: (path: string) => Response) =>
    vi.stubGlobal('fetch', vi.fn(async (path: string) => answer(path)))

  beforeEach(() => {
    window.location.hash = ''
    window.scrollTo = vi.fn() as typeof window.scrollTo
  })
  afterEach(() => {
    cleanup()
    vi.unstubAllGlobals()
  })

  it('shows the matches, then the unclear bikes', async () => {
    server(() => Response.json(overview))
    render(<App />)
    expect(await screen.findByText('Cube Nuroad Race FE')).toBeTruthy()
    expect(screen.queryByText('Trek Checkpoint')).toBeNull()

    fireEvent.click(screen.getByRole('button', { name: /Нужно уточнить 1/ }))
    expect(screen.getByText('Уточнить: тип тормозов не указан')).toBeTruthy()
    expect(screen.getByText('Возможно, продан')).toBeTruthy()
    expect(screen.queryByText('Cube Nuroad Race FE')).toBeNull()
  })

  it('opens a bike by its address and shows the ad as plain text', async () => {
    server((path) => Response.json(path.endsWith('/3') ? card : overview))
    window.location.hash = '#/bike/3'
    const { container } = render(<App />)
    expect(await screen.findByText('Sveiki! Kokie stabdžiai?')).toBeTruthy()
    expect(screen.getByText(card.description!)).toBeTruthy()
    expect(container.querySelector('img')).toBeNull()
  })

  it('tells when the bike is not there any more', async () => {
    server(() => new Response(null, { status: 404 }))
    window.location.hash = '#/bike/9'
    render(<App />)
    expect(await screen.findByText(/больше нет в списке/)).toBeTruthy()
  })

  it('tells when the app is not running and tries again', async () => {
    server(() => new Response(null, { status: 502 }))
    render(<App />)
    const retry = await screen.findByRole('button', { name: 'Повторить' })
    server(() => Response.json(overview))
    fireEvent.click(retry)
    expect(await screen.findByText('Cube Nuroad Race FE')).toBeTruthy()
  })
})
