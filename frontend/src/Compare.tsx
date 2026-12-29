import { useCallback, type ReactNode } from 'react'
import { loadCard, type Card, type MyMark } from './api'
import { Badges, Price } from './BikeList'
import { compareAddress, foundAgo } from './bikes'
import { MarkSelect, type OnSaved } from './MyMarkFields'
import { Photo } from './Photo'
import { Problem } from './Problem'
import { useLoad } from './useLoad'

interface Props {
  ids: number[]
  latest: (id: number, loaded: MyMark | null) => MyMark | undefined
  onSaved: OnSaved
}

export function Compare({ ids, latest, onSaved }: Props) {
  const key = ids.join(',')
  const { data, failed, reload } = useLoad(
    useCallback((signal: AbortSignal) => Promise.all(key.split(',').map((id) => loadCard(Number(id), signal))), [key]),
  )
  // after one bike is taken away, the others are already here
  const cards = ids.map((id) => data?.find((c) => c?.bike.id === id)).filter((c): c is Card => !!c)
  const missing = data ? ids.length - cards.length : 0
  return (
    <main>
      <p>
        <a href="#/">← К списку</a>
      </p>
      <h1>Сравнение</h1>
      {!data && (failed ? <Problem onRetry={reload} /> : <p className="message">Загружаю…</p>)}
      {missing > 0 && <p className="warning">Велосипедов больше нет в списке: {missing}.</p>}
      {cards.length > 0 && <Table cards={cards} latest={latest} onSaved={onSaved} />}
    </main>
  )
}

function Table({ cards, latest, onSaved }: { cards: Card[] } & Omit<Props, 'ids'>) {
  // an ad with several bikes has no facts at all
  const facts = [...new Set(cards.flatMap((c) => Object.keys(c.facts)))].filter((name) => cards.some((c) => c.facts[name]))
  const without = (id: number) => {
    const rest = cards.map((c) => c.bike.id).filter((other) => other !== id)
    return rest.length > 0 ? compareAddress(rest) : '#/'
  }
  const row = (name: string, value: (c: Card) => ReactNode) => (
    <tr key={name}>
      <th scope="row">{name}</th>
      {cards.map((c) => (
        <td key={c.bike.id}>{value(c) || <span className="muted">не указано</span>}</td>
      ))}
    </tr>
  )
  const list = (name: string, items: (c: Card) => string[]) =>
    cards.some((c) => items(c).length > 0) &&
    row(name, (c) =>
      items(c).length > 0 ? (
        <ul>
          {items(c).map((text) => (
            <li key={text}>{text}</li>
          ))}
        </ul>
      ) : (
        '—'
      ),
    )

  return (
    <div className="compare" tabIndex={0} role="region" aria-label="Таблица сравнения">
      <table style={{ minWidth: 130 + cards.length * 210 }}>
        <thead>
          <tr>
            <td />
            {cards.map(({ bike: b }) => (
              <th key={b.id} scope="col">
                <Photo url={b.imageUrl} title={b.title} />
                <a href={`#/bike/${b.id}`}>{b.title}</a>
                <Badges bike={b} />
                <a className="small" href={without(b.id)} aria-label={`Убрать из сравнения: ${b.title}`}>
                  Убрать
                </a>
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {row('Цена', (c) => <Price bike={c.bike} />)}
          {row('Оценка', (c) => c.bike.scoreText ?? 'нет')}
          {row('Рама', (c) => c.bike.size)}
          {row('Тормоза', (c) => c.bike.brakes)}
          {row('Передачи', (c) => c.bike.equipment)}
          {facts.map((name) => row(name, (c) => c.facts[name]))}
          {row('Город', (c) => c.bike.city)}
          {row('Объявление', (c) => foundAgo(c.bike.firstSeen))}
          {list('Плюсы', (c) => c.strengths)}
          {list('Минусы', (c) => c.weaknesses)}
          {list('Уточнить', (c) => c.bike.unclear)}
          {list('Проверить', (c) => [...c.damage, ...c.toCheck])}
          {row('Моя отметка', (c) => (
            <MarkSelect id={c.bike.id} mine={latest(c.bike.id, c.mark)} onSaved={onSaved} />
          ))}
          {row('Моя заметка', (c) => <span className="own-text">{latest(c.bike.id, c.mark)?.note ?? '—'}</span>)}
        </tbody>
      </table>
    </div>
  )
}
