import type { Bike, Overview } from './api'
import { dayAndTime, foundAgo, money, select, type Filter, type Sort } from './bikes'
import { Photo } from './Photo'

interface Props {
  overview: Overview
  outdated: boolean
  filter: Filter
  onFilter: (filter: Filter) => void
  onReload: () => void
  onOpen: () => void
}

const SORTS: Record<Sort, string> = {
  best: 'По оценке и её надёжности',
  cheap: 'Дешёвые сначала',
  new: 'Новые сначала',
  bargain: 'Выгодные относительно похожих',
}

export function BikeList({ overview, outdated, filter, onFilter, onReload, onOpen }: Props) {
  const { bikes } = overview
  const shown = select(bikes, filter)
  const count = (outcome: Filter['outcome']) => select(bikes, { ...filter, outcome }).length
  const tabs: [Filter['outcome'], string][] = [
    ['SEND', 'Подходит'],
    ['REVIEW', 'Нужно уточнить'],
    ['ALL', 'Все'],
  ]

  return (
    <main>
      <header className="top">
        <div>
          <h1>Велосипеды в продаже</h1>
          <p className="muted">
            До {money(overview.maxPrice)}, рост {overview.riderHeightCm} см.{' '}
            {overview.lastCrawl ? `Сайт проверен ${dayAndTime(overview.lastCrawl)}.` : 'Сайт ещё не проверялся.'}
          </p>
        </div>
        <button onClick={onReload}>Обновить</button>
      </header>
      {outdated && (
        <p className="warning" role="alert">
          Обновить не удалось, показаны прежние данные.
        </p>
      )}

      <div className="filters">
        <div className="tabs" role="group" aria-label="Решение">
          {tabs.map(([outcome, name]) => (
            <button key={outcome} aria-pressed={filter.outcome === outcome} onClick={() => onFilter({ ...filter, outcome })}>
              {name} <span className="count">{count(outcome)}</span>
            </button>
          ))}
        </div>
        <input
          type="search"
          aria-label="Поиск"
          placeholder="Модель, город, GRX…"
          value={filter.text}
          onChange={(e) => onFilter({ ...filter, text: e.target.value })}
        />
        <select aria-label="Порядок" value={filter.sort} onChange={(e) => onFilter({ ...filter, sort: e.target.value as Sort })}>
          {Object.entries(SORTS).map(([value, name]) => (
            <option key={value} value={value}>
              {name}
            </option>
          ))}
        </select>
      </div>

      {shown.length === 0 && <p className="message">Ничего не найдено.</p>}
      <ul className="grid">
        {shown.map((b) => (
          <li key={b.id}>
            <a className="tile" href={`#/bike/${b.id}`} onClick={onOpen}>
              <Tile bike={b} />
            </a>
          </li>
        ))}
      </ul>
    </main>
  )
}

function Tile({ bike: b }: { bike: Bike }) {
  return (
    <>
      <Photo url={b.imageUrl} title={b.title} />
      <div className="tile-text">
        <Badges bike={b} />
        <h2>{b.title}</h2>
        <Price bike={b} />
        {b.severalBikes ? (
          <p>Несколько велосипедов</p>
        ) : (
          <dl className="facts">
            <Fact name="Рама" value={b.size} />
            <Fact name="Тормоза" value={b.brakes} />
            <Fact name="Передачи" value={b.equipment} />
          </dl>
        )}
        {b.unclear.length > 0 && <p className="unclear">Уточнить: {b.unclear.join('; ')}</p>}
        <p className="muted small">{[b.city, foundAgo(b.firstSeen)].filter(Boolean).join(' · ')}</p>
      </div>
    </>
  )
}

function Fact({ name, value }: { name: string; value: string | null }) {
  return (
    <div>
      <dt>{name}</dt>
      <dd className={value ? undefined : 'muted'}>{value ?? 'не указано'}</dd>
    </div>
  )
}

export function Badges({ bike: b }: { bike: Bike }) {
  return (
    <p className="badges">
      <span className={b.outcome === 'SEND' ? 'badge fits' : 'badge review'}>
        {b.outcome === 'SEND' ? '✓ Подходит' : '? Нужно уточнить'}
      </span>
      {b.score !== null && <span className="badge">Оценка {b.score}</span>}
      {b.maybeGone && <span className="badge gone">Возможно, продан</span>}
    </p>
  )
}

/** compare: also tell how the price differs from similar bikes. */
export function Price({ bike: b, compare = true }: { bike: Bike; compare?: boolean }) {
  const cheaper = b.price !== null && b.highestPrice !== null && b.highestPrice > b.price
  const difference = b.priceDifferencePercent
  return (
    <p className="price">
      <strong>{money(b.price, b.currency)}</strong>
      {cheaper && (
        <span className="muted">
          {' '}
          было <s>{money(b.highestPrice, b.currency)}</s>
        </span>
      )}
      {compare && difference !== null && Math.abs(difference) > 5 && (
        <span className={difference < 0 ? 'good' : 'muted'}>
          {' '}
          {Math.abs(difference)}% {difference < 0 ? 'дешевле' : 'дороже'} похожих
        </span>
      )}
    </p>
  )
}
