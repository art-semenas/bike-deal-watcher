import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { loadOverview } from './api'
import { BikeCard } from './BikeCard'
import { BikeList } from './BikeList'
import { NO_FILTER } from './bikes'
import { Problem } from './Problem'
import { useLoad } from './useLoad'

/** #/bike/123: an address that can be opened again, without help from the server. */
const openBike = () => {
  const id = /^#\/bike\/(\d+)$/.exec(window.location.hash)?.[1]
  return id ? Number(id) : null
}

export function App() {
  const [id, setId] = useState(openBike)
  const [filter, setFilter] = useState(NO_FILTER)
  const { data, failed, reload } = useLoad(loadOverview)
  const listScroll = useRef(0)

  useEffect(() => {
    const onChange = () => setId(openBike())
    window.addEventListener('hashchange', onChange)
    return () => window.removeEventListener('hashchange', onChange)
  }, [])

  // back from a bike: to the same place in the list
  useLayoutEffect(() => window.scrollTo(0, id === null ? listScroll.current : 0), [id])

  if (id !== null) return <BikeCard key={id} id={id} />
  if (data) {
    return (
      <BikeList
        overview={data}
        outdated={failed}
        filter={filter}
        onFilter={setFilter}
        onReload={reload}
        onOpen={() => (listScroll.current = window.scrollY)}
      />
    )
  }
  return failed ? <Problem onRetry={reload} /> : <p className="message">Загружаю велосипеды…</p>
}
