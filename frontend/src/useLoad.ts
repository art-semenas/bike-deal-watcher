import { useCallback, useEffect, useState } from 'react'

interface State<T> {
  data: T | null | undefined
  failed: boolean
}

/** data is undefined while loading and null when the server does not have it. load must be stable (useCallback). */
export function useLoad<T>(load: (signal: AbortSignal) => Promise<T | null>) {
  const [state, setState] = useState<State<T>>({ data: undefined, failed: false })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const abort = new AbortController()
    load(abort.signal).then(
      (data) => !abort.signal.aborted && setState({ data, failed: false }),
      () => !abort.signal.aborted && setState((old) => ({ ...old, failed: true })),
    )
    return () => abort.abort()
  }, [load, attempt])

  return { ...state, reload: useCallback(() => setAttempt((n) => n + 1), []) }
}
