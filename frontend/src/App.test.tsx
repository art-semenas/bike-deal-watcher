import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import type { Bike, Card, MyMark, Overview } from './api'
import { App } from './App'
import { foundAgo, money, newest, NO_FILTER, select } from './bikes'

const bike = (over: Partial<Bike>): Bike => ({
  id: 1, url: 'https://www.skelbiu.lt/x-1.html', title: 'Cube Nuroad Race FE', outcome: 'SEND', price: 620, highestPrice: 620,
  currency: 'EUR', city: 'Vilnius', imageUrl: null, firstSeen: '2026-12-20T10:00:00Z', lastSeen: '2026-12-28T10:00:00Z',
  maybeGone: false, removed: false, score: 74, scoreText: 'хороший вариант (74 из 100), надёжность высокая', rank: 70, priceDifferencePercent: -20,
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
const mine = (over: Partial<MyMark>): MyMark => ({ mark: null, note: null, updatedAt: '2026-12-29T10:00:00Z', ...over })

describe('select', () => {
  const all = { ...NO_FILTER, tab: 'ALL' as const }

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
  it('keeps own bikes that were sold, but not among the bikes on sale', () => {
    const sold = bike({ id: 4, removed: true })
    const dropped = bike({ id: 5, outcome: 'DROP' })
    const some = [sold, dropped, ...bikes]
    const marks = {
      1: mine({ mark: 'REJECTED' }), 2: mine({ note: 'atsakė šeštadienį' }), 3: mine({}),
      4: mine({ mark: 'VIEWED' }), 5: mine({ mark: 'CONTACTED' }),
    }
    expect(ids(select(some, NO_FILTER, marks))).toEqual([2])
    expect(ids(select(some, all, marks))).toEqual([1, 2, 3])
    expect(ids(select(some, { ...all, tab: 'MINE' }, marks))).toEqual([2, 4, 5, 1])
    expect(ids(select(some, { ...all, tab: 'MINE', text: 'sestadieni' }, marks))).toEqual([2])
  })
})

it('uses the mark that was saved last', () => {
  const old = mine({ mark: 'VIEWED' })
  const cleared = mine({ updatedAt: '2026-12-29T10:00:01Z' })
  expect(newest(old, cleared)).toBe(cleared)
  expect(newest(cleared, old)).toBe(cleared)
  expect(newest(undefined, old)).toBe(old)
  expect(newest(undefined, null)).toBeUndefined()
})

it('writes prices and dates in words', () => {
  expect(money(null)).toBe('цена не указана')
  expect(money(649.5)).toBe('649,5 €')
  const now = new Date(2026, 11, 28, 1)
  expect(foundAgo(new Date(2026, 11, 27, 23).toISOString(), now)).toBe('найден вчера')
  expect(foundAgo(new Date(2026, 11, 28, 0).toISOString(), now)).toBe('найден сегодня')
})

describe('App', () => {
  const overview: Overview = { lastCrawl: '2026-12-28T12:21:30Z', maxPrice: 800, riderHeightCm: 180, bikes, marks: {} }
  const card: Card = {
    bike: trek, description: 'Parduodu <img src=x onerror=alert(1)>', details: { Gamintojas: 'Trek' }, facts: { Год: '2021' }, mark: null,
    checks: [{ name: 'Тормоза', status: 'UNKNOWN', text: 'тип тормозов не указан' }], strengths: ['сквозные оси'], weaknesses: [],
    damage: [], toCheck: [], question: 'Sveiki! Kokie stabdžiai?', prices: [{ price: 700, since: '2026-12-20T10:00:00Z' }],
  }
  const server = (answer: (path: string, options?: RequestInit) => Response) => {
    const fetch = vi.fn(async (path: string, options?: RequestInit) => answer(path, options))
    vi.stubGlobal('fetch', fetch)
    return fetch
  }
  const written = (fetch: ReturnType<typeof server>) =>
    fetch.mock.calls.filter(([, options]) => options?.method === 'PUT').map(([path, options]) => [path, JSON.parse(String(options?.body))])

  beforeEach(() => {
    window.location.hash = ''
    // new browsers return a promise, which React must not get as the clean-up of an effect
    window.scrollTo = vi.fn(async () => {}) as unknown as typeof window.scrollTo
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

  it('marks a bike in the list and shows it among the own bikes', async () => {
    const fetch = server((_, options) =>
      Response.json(options?.method === 'PUT' ? mine({ mark: 'REJECTED' }) : overview))
    render(<App />)
    await screen.findByText('Cube Nuroad Race FE')
    fireEvent.change(screen.getAllByLabelText('Моя отметка')[0], { target: { value: 'REJECTED' } })

    await waitFor(() => expect(screen.queryByText('Cube Nuroad Race FE')).toBeNull())
    expect(written(fetch)).toEqual([['/api/bikes/1/mark', { mark: 'REJECTED' }]])
    fireEvent.click(screen.getByRole('button', { name: /Мои 1/ }))
    expect(screen.getByText('Cube Nuroad Race FE')).toBeTruthy()
  })

  it('does not pretend that a mark was saved', async () => {
    server((_, options) => (options?.method === 'PUT' ? new Response(null, { status: 500 }) : Response.json(overview)))
    render(<App />)
    await screen.findByText('Cube Nuroad Race FE')
    fireEvent.change(screen.getAllByLabelText('Моя отметка')[0], { target: { value: 'VIEWED' } })
    expect(await screen.findByText('Не сохранено')).toBeTruthy()
    expect(screen.getAllByLabelText<HTMLSelectElement>('Моя отметка')[0].value).toBe('')
  })

  it('saves a note when the bike is closed right after typing', async () => {
    const fetch = server((path, options) =>
      Response.json(options?.method === 'PUT' ? mine({ note: 'Kaina 650' }) : path.endsWith('/3') ? card : overview))
    window.location.hash = '#/bike/3'
    render(<App />)
    fireEvent.change(await screen.findByLabelText('Моя заметка'), { target: { value: 'Kaina 650 ' } })
    expect(written(fetch)).toEqual([])
    window.location.hash = '#/'

    fireEvent.click(await screen.findByRole('button', { name: /Мои 1/ }))
    expect(screen.getByText('Заметка: Kaina 650')).toBeTruthy()
    expect(written(fetch)).toEqual([['/api/bikes/3/note', { note: 'Kaina 650' }]])
  })

  it('keeps the text of a note that could not be saved', async () => {
    let broken = true
    const fetch = server((path, options) =>
      options?.method === 'PUT'
        ? broken ? new Response(null, { status: 502 }) : Response.json(mine({ note: 'Kaina 650' }))
        : Response.json(path.endsWith('/3') ? card : overview))
    window.location.hash = '#/bike/3'
    render(<App />)
    fireEvent.change(await screen.findByLabelText('Моя заметка'), { target: { value: 'Kaina 650' } })
    const retry = await screen.findByRole('button', { name: 'Повторить' }, { timeout: 3000 })
    broken = false
    fireEvent.click(retry)
    expect(await screen.findByText('Сохранено')).toBeTruthy()
    expect(screen.getByLabelText<HTMLTextAreaElement>('Моя заметка').value).toBe('Kaina 650')
    expect(written(fetch)).toHaveLength(2)
  })

  it('compares the chosen bikes, not more than four', async () => {
    const many = [1, 2, 3, 4, 5].map((id) => bike({ id, title: `Bike ${id}` }))
    server((path) => {
      const id = Number(path.split('/')[3])
      return id ? Response.json({ ...card, bike: many[id - 1], facts: { Год: id === 1 ? '2021' : null, Вес: null } }) : Response.json({ ...overview, bikes: many })
    })
    render(<App />)
    fireEvent.click(await screen.findByLabelText('Сравнить: Bike 1'))
    expect(screen.queryByRole('link', { name: 'Сравнить' })).toBeNull()
    for (const id of [2, 3, 4]) fireEvent.click(screen.getByLabelText(`Сравнить: Bike ${id}`))
    expect(screen.getByLabelText<HTMLInputElement>('Сравнить: Bike 5').disabled).toBe(true)
    fireEvent.click(screen.getByLabelText('Сравнить: Bike 3'))
    expect(screen.getByRole('link', { name: 'Сравнить' }).getAttribute('href')).toBe('#/compare/1,2,4')

    window.location.hash = '#/compare/1,2'
    const year = await screen.findByRole('row', { name: /^Год/ })
    expect(year.textContent).toBe('Год2021не указано')
    expect(screen.queryByRole('row', { name: /^Вес/ })).toBeNull()
    expect(screen.getByRole('link', { name: 'Убрать из сравнения: Bike 1' }).getAttribute('href')).toBe('#/compare/2')
  })
})
