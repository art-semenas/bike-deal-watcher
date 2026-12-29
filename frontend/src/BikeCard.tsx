import { useCallback, useState, type ReactNode } from 'react'
import { loadCard, type Card, type Check, type MyMark } from './api'
import { Badges, CompareBox, Price } from './BikeList'
import { day, foundAgo, money } from './bikes'
import { MarkSelect, NoteField, type OnSaved } from './MyMarkFields'
import { Photo } from './Photo'
import { Problem } from './Problem'
import { useLoad } from './useLoad'

interface Props {
  id: number
  latest: (id: number, loaded: MyMark | null) => MyMark | undefined
  onSaved: OnSaved
  chosen: number[]
  onChoose: (id: number) => void
}

export function BikeCard({ id, latest, onSaved, chosen, onChoose }: Props) {
  const { data, failed, reload } = useLoad(useCallback((signal: AbortSignal) => loadCard(id, signal), [id]))
  return (
    <main className="card-page">
      <p>
        <a href="#/">← К списку</a>
      </p>
      {data ? (
        <Content card={data}>
          <Section title="Мои пометки">
            <div className="own">
              <MarkSelect id={id} mine={latest(id, data.mark)} onSaved={onSaved} />
              <CompareBox id={id} title={data.bike.title} chosen={chosen} onChoose={onChoose} />
            </div>
            <NoteField id={id} mine={latest(id, data.mark)} onSaved={onSaved} />
          </Section>
        </Content>
      ) : failed ? (
        <Problem onRetry={reload} />
      ) : data === null ? (
        <p className="message">Этого велосипеда больше нет в списке: объявление снято или он больше не подходит.</p>
      ) : (
        <p className="message">Загружаю…</p>
      )}
    </main>
  )
}

function Content({ card, children }: { card: Card; children: ReactNode }) {
  const { bike: b } = card
  const details = Object.entries(card.details)
  return (
    <>
      <section className="intro">
        <Photo url={b.imageUrl} title={b.title} />
        <div>
          <Badges bike={b} />
          <h1>{b.title}</h1>
          <Price bike={b} compare={false} />
          {b.priceText && <p>{upperFirst(b.priceText)}.</p>}
          {b.equipment && <p>Передачи: {b.equipment}</p>}
          <p className="muted">{[b.city, foundAgo(b.firstSeen)].filter(Boolean).join(' · ')}</p>
          {b.maybeGone && b.lastSeen && (
            <p className="warning">Последняя полная проверка сайта это объявление не увидела. Последний раз видели {day(b.lastSeen)}.</p>
          )}
          <p>
            <a className="button" href={b.url} target="_blank" rel="noreferrer">
              Открыть на Skelbiu.lt
            </a>
          </p>
        </div>
      </section>

      {children}

      <div className="columns">
        <Section title="Почему такое решение">
          <ul className="checks">
            {card.checks.map((c) => (
              <CheckRow key={c.name} check={c} />
            ))}
          </ul>
        </Section>

        <Section title="Оценка">
          <p>{b.scoreText ? upperFirst(b.scoreText) : 'Оценки нет'}.</p>
          <Items className="plus" items={card.strengths} />
          <Items className="minus" items={card.weaknesses} />
        </Section>

        {(card.toCheck.length > 0 || card.damage.length > 0) && (
          <Section title="Проверить">
            <Items className="attention" items={card.damage} />
            <Items items={card.toCheck} />
          </Section>
        )}

        {card.question && <Question text={card.question} />}

        <Section title="История цены">
          <ul className="history">
            {card.prices.map((p, i) => (
              <li key={i}>
                <span className="muted">{day(p.since)}</span> {money(p.price, b.currency)}
              </li>
            ))}
          </ul>
          {card.prices.length <= 1 && <p className="muted small">Цена не менялась с тех пор, как объявление найдено.</p>}
        </Section>

        {details.length > 0 && (
          <Section title="Из формы объявления">
            <dl className="facts" lang="lt">
              {details.map(([name, value]) => (
                <div key={name}>
                  <dt>{name}</dt>
                  <dd>{value}</dd>
                </div>
              ))}
            </dl>
          </Section>
        )}
      </div>

      <Section title="Описание">
        {card.description ? (
          <p className="description" lang="lt">
            {card.description}
          </p>
        ) : (
          <p className="muted">Описания нет.</p>
        )}
      </Section>
    </>
  )
}

const SIGNS: Record<Check['status'], [string, string]> = {
  PASS: ['✓', 'подходит'],
  UNKNOWN: ['?', 'неясно'],
  FAIL: ['✕', 'не подходит'],
}

function CheckRow({ check }: { check: Check }) {
  const [sign, meaning] = SIGNS[check.status]
  return (
    <li className={check.status.toLowerCase()}>
      <span className="sign" role="img" aria-label={meaning}>
        {sign}
      </span>
      <span>
        <b>{check.name}</b>
        {check.text && `: ${check.text}`}
      </span>
    </li>
  )
}

function Question({ text }: { text: string }) {
  const [copied, setCopied] = useState(false)
  const copy = () => navigator.clipboard.writeText(text).then(() => setCopied(true), () => setCopied(false))
  return (
    <Section title="Вопрос продавцу">
      <p lang="lt">{text}</p>
      <button onClick={copy}>{copied ? 'Скопировано' : 'Скопировать'}</button>
    </Section>
  )
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="block">
      <h2>{title}</h2>
      {children}
    </section>
  )
}

function Items({ items, className }: { items: string[]; className?: string }) {
  if (items.length === 0) return null
  return (
    <ul className={className}>
      {items.map((text) => (
        <li key={text}>{text}</li>
      ))}
    </ul>
  )
}

const upperFirst = (text: string) => text.charAt(0).toUpperCase() + text.slice(1)
