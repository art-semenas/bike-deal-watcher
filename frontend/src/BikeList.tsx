import type { Bike, Overview } from './api'
import { dayAndTime, foundAgo, MAX_COMPARED, money, select, type Filter, type Marks, type Sort, type Tab } from './bikes'
import { MarkSelect, type OnSaved } from './MyMarkFields'
import { Photo } from './Photo'

interface Props {
  overview: Overview
  marks: Marks
  onSaved: OnSaved
  chosen: number[]
  onChoose: (id: number) => void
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

export function BikeList({ overview, marks, onSaved, chosen, onChoose, outdated, filter, onFilter, onReload, onOpen }: Props) {
  const { bikes } = overview
  const shown = select(bikes, filter, marks)
  const count = (tab: Tab) => select(bikes, { ...filter, tab }, marks).length
  const tabs: [Tab, string][] = [
    ['SEND', 'Подходит'],
    ['REVIEW', 'Нужно уточнить'],
    ['ALL', 'Все'],
    ['MINE', 'Мои'],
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
          {tabs.map(([tab, name]) => (
            <button key={tab} aria-pressed={filter.tab === tab} onClick={() => onFilter({ ...filter, tab })}>
              {name} <span className="count">{count(tab)}</span>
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

      {shown.length === 0 && (
        <p className="message">
          {filter.tab === 'MINE' && !filter.text ? 'Здесь появятся велосипеды с вашей отметкой или заметкой.' : 'Ничего не найдено.'}
        </p>
      )}
      <ul className="grid">
        {shown.map((b) => (
          <li key={b.id} className="tile">
            <a className="tile-link" href={`#/bike/${b.id}`} onClick={onOpen}>
              <Tile bike={b} note={marks[b.id]?.note} />
            </a>
            <div className="tile-actions">
              <MarkSelect id={b.id} mine={marks[b.id]} onSaved={onSaved} />
              <CompareBox id={b.id} title={b.title} chosen={chosen} onChoose={onChoose} />
            </div>
          </li>
        ))}
      </ul>
    </main>
  )
}

interface CompareBoxProps {
  id: number
  title: string
  chosen: number[]
  onChoose: (id: number) => void
}

export function CompareBox({ id, title, chosen, onChoose }: CompareBoxProps) {
  const checked = chosen.includes(id)
  const full = !checked && chosen.length >= MAX_COMPARED
  return (
    <label className={full ? 'compare-box muted' : 'compare-box'} title={full ? `Не больше ${MAX_COMPARED} велосипедов` : undefined}>
      <input
        type="checkbox"
        aria-label={`Сравнить: ${title}`}
        checked={checked}
        disabled={full}
        onChange={() => onChoose(id)}
      />
      Сравнить
    </label>
  )
}

function Tile({ bike: b, note }: { bike: Bike; note: string | null | undefined }) {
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
        {note && <p className="own-note">Заметка: {note}</p>}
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

const OUTCOMES: Record<Bike['outcome'], [string, string]> = {
  SEND: ['fits', '✓ Подходит'],
  REVIEW: ['review', '? Нужно уточнить'],
  DROP: ['gone', '✕ Больше не подходит'],
}

export function Badges({ bike: b }: { bike: Bike }) {
  return (
    <p className="badges">
      {b.removed && <span className="badge gone">Снят с продажи</span>}
      {!b.removed && <span className={`badge ${OUTCOMES[b.outcome][0]}`}>{OUTCOMES[b.outcome][1]}</span>}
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
