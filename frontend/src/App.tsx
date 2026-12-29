import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { loadOverview, type MyMark } from './api'
import { BikeCard } from './BikeCard'
import { BikeList } from './BikeList'
import { compareAddress, MAX_COMPARED, newest, NO_FILTER, type Marks } from './bikes'
import { Compare } from './Compare'
import { Problem } from './Problem'
import { useLoad } from './useLoad'

interface Route {
  bike: number | null
  compare: number[]
}

/** #/bike/123 and #/compare/1,2: addresses that can be opened again, without help from the server. */
const route = (): Route => {
  const [, page, ids] = /^#\/(bike|compare)\/(\d+(?:,\d+)*)$/.exec(window.location.hash) ?? []
  const numbers = [...new Set((ids ?? '').split(',').filter(Boolean).map(Number))]
  return { bike: page === 'bike' ? numbers[0] : null, compare: page === 'compare' ? numbers.slice(0, MAX_COMPARED) : [] }
}

export function App() {
  const [{ bike: id, compare }, setRoute] = useState(route)
  const [chosen, setChosen] = useState(compare)
  const [changed, setChanged] = useState<Marks>({})
  const [filter, setFilter] = useState(NO_FILTER)
  const { data, failed, reload } = useLoad(loadOverview)
  const listScroll = useRef(0)

  useEffect(() => {
    const onChange = () => {
      const next = route()
      setRoute(next)
      if (next.compare.length > 0) setChosen(next.compare)
    }
    window.addEventListener('hashchange', onChange)
    return () => window.removeEventListener('hashchange', onChange)
  }, [])

  // a mark could have been changed in another tab
  useEffect(() => {
    const onReturn = () => document.visibilityState === 'visible' && reload()
    document.addEventListener('visibilitychange', onReturn)
    return () => document.removeEventListener('visibilitychange', onReturn)
  }, [reload])

  const inList = id === null && compare.length === 0
  // back from a bike: to the same place in the list
  useLayoutEffect(() => {
    window.scrollTo(0, inList ? listScroll.current : 0)
  }, [inList, id])

  const onSaved = useCallback(
    (bike: number, mark: MyMark) => setChanged((old) => ({ ...old, [bike]: newest(mark, old[bike]) })),
    [],
  )
  const latest = (bike: number, loaded: MyMark | null) => newest(changed[bike], loaded)
  const marks = useMemo(() => {
    const all: Marks = { ...data?.marks }
    for (const bike of Object.keys(changed).map(Number)) all[bike] = newest(changed[bike], all[bike])
    return all
  }, [data, changed])

  const onChoose = (bike: number) =>
    setChosen((old) => (old.includes(bike) ? old.filter((other) => other !== bike) : [...old, bike].slice(0, MAX_COMPARED)))
  const rememberPlace = () => {
    if (inList) listScroll.current = window.scrollY
  }
  const bar = chosen.length > 0 && (
    <aside className="compare-bar" aria-label="Сравнение">
      <span>
        К сравнению: {chosen.length} из {MAX_COMPARED}
      </span>
      {chosen.length > 1 ? (
        <a className="button" href={compareAddress(chosen)} onClick={rememberPlace}>
          Сравнить
        </a>
      ) : (
        <span className="muted">выберите ещё один</span>
      )}
      <button onClick={() => setChosen([])}>Очистить</button>
    </aside>
  )

  if (compare.length > 0) return <Compare ids={compare} latest={latest} onSaved={onSaved} />
  if (id !== null) {
    return (
      <>
        <BikeCard key={id} id={id} latest={latest} onSaved={onSaved} chosen={chosen} onChoose={onChoose} />
        {bar}
      </>
    )
  }
  if (data) {
    return (
      <>
        <BikeList
          overview={data}
          marks={marks}
          onSaved={onSaved}
          chosen={chosen}
          onChoose={onChoose}
          outdated={failed}
          filter={filter}
          onFilter={setFilter}
          onReload={reload}
          onOpen={rememberPlace}
        />
        {bar}
      </>
    )
  }
  return failed ? <Problem onRetry={reload} /> : <p className="message">Загружаю велосипеды…</p>
}
