import { useState } from 'react'

/** The browser takes the photo from the server of the site. It can disappear together with the ad. */
export function Photo({ url, title }: { url: string | null; title: string }) {
  const [broken, setBroken] = useState(false)
  return (
    <div className="photo">
      {url && !broken ? (
        <img src={url} alt={title} loading="lazy" referrerPolicy="no-referrer" onError={() => setBroken(true)} />
      ) : (
        <span>Нет фото</span>
      )}
    </div>
  )
}
