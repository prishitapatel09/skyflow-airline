import { useEffect } from 'react'

/** Sets the browser tab's title, e.g. usePageTitle('Book SF101') -> "Book SF101 · Skyflow". */
export function usePageTitle(title: string) {
  useEffect(() => {
    document.title = title ? `${title} · Skyflow` : 'Skyflow'
  }, [title])
}
