import { useEffect, useRef, useState } from 'react'
import { saveMark, saveNote, type Mark, type MyMark } from './api'
import { MARKS } from './bikes'

export type OnSaved = (id: number, mark: MyMark) => void

interface Props {
  id: number
  mine: MyMark | undefined
  onSaved: OnSaved
}

export function MarkSelect({ id, mine, onSaved }: Props) {
  const [state, setState] = useState<'ready' | 'saving' | 'failed'>('ready')
  const save = (mark: Mark | null) => {
    setState('saving')
    saveMark(id, mark).then(
      (saved) => {
        onSaved(id, saved)
        setState('ready')
      },
      () => setState('failed'),
    )
  }
  return (
    <span className="mark">
      <select
        aria-label="Моя отметка"
        className={mine?.mark ? `mark-${mine.mark.toLowerCase()}` : undefined}
        value={mine?.mark ?? ''}
        disabled={state === 'saving'}
        onChange={(e) => save((e.target.value || null) as Mark | null)}
      >
        <option value="">Без отметки</option>
        {Object.entries(MARKS).map(([value, name]) => (
          <option key={value} value={value}>
            {name}
          </option>
        ))}
      </select>
      {state === 'failed' && (
        <span className="failed" role="alert">
          Не сохранено
        </span>
      )}
    </span>
  )
}

const PAUSE_MS = 1000

/** Saves by itself: after a pause in typing and when the bike is closed. */
export function NoteField({ id, mine, onSaved }: Props) {
  const [text, setText] = useState(mine?.note ?? '')
  const [state, setState] = useState<'ready' | 'saving' | 'saved' | 'failed'>('ready')
  const saved = useRef(text.trim())

  const save = () => {
    const note = text.trim()
    if (note === saved.current) return
    const before = saved.current
    saved.current = note
    setState('saving')
    saveNote(id, note).then(
      (mark) => {
        onSaved(id, mark)
        setState('saved')
      },
      () => {
        saved.current = before
        setState('failed')
      },
    )
  }
  const latestSave = useRef(save)
  useEffect(() => {
    latestSave.current = save
  })
  useEffect(() => {
    const timer = setTimeout(() => latestSave.current(), PAUSE_MS)
    return () => clearTimeout(timer)
  }, [text])
  useEffect(() => () => latestSave.current(), [])

  return (
    <div className="note">
      <textarea
        aria-label="Моя заметка"
        placeholder="Что ответил продавец, когда смотреть, о чём торговаться…"
        rows={3}
        maxLength={5000}
        value={text}
        onChange={(e) => {
          setText(e.target.value)
          setState('ready')
        }}
      />
      {state === 'failed' ? (
        <p className="failed" role="alert">
          Заметка не сохранена. <button onClick={save}>Повторить</button>
        </p>
      ) : (
        <p className="muted small" role="status">
          {state === 'saving' ? 'Сохраняю…' : state === 'saved' ? 'Сохранено' : 'Сохраняется сама'}
        </p>
      )}
    </div>
  )
}
