import { useEffect, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router'
import { ApiError } from '../api/client'
import { getFlight } from '../api/skyflow'
import type { Flight } from '../api/types'
import { BookingPage } from './BookingPage'
import type { BookingLookup } from './ManageBookingPage'
import { NotFoundPage } from './NotFoundPage'

// The answer, remembered with WHICH request it answers (flight id + retry count)
type Loaded = { key: string; flight: Flight } | { key: string; notFound: true } | { key: string; error: string }

/**
 * /book/:flightId. The URL only has the flight's id, so this loads the flight
 * itself (GET /api/flights/{id}). That makes shared links and refresh work,
 * and the seat count is always fresh.
 */
export function BookingRoute() {
  const params = useParams()
  const navigate = useNavigate()
  const location = useLocation()
  const [loaded, setLoaded] = useState<Loaded | null>(null)
  const [retry, setRetry] = useState(0)

  // Only plain positive numbers are flight ids ("/book/abc" -> not found, no request)
  const id = /^\d+$/.test(params.flightId ?? '') ? Number(params.flightId) : null
  const key = id === null ? null : `${id}|${retry}`

  useEffect(() => {
    if (id === null || key === null) return
    let ignore = false
    getFlight(id)
      .then((flight) => {
        if (!ignore) setLoaded({ key, flight })
      })
      .catch((error: unknown) => {
        if (ignore) return
        if (error instanceof ApiError && error.status === 404) setLoaded({ key, notFound: true })
        else setLoaded({ key, error: error instanceof ApiError ? error.message : 'Something went wrong.' })
      })
    return () => {
      ignore = true
    }
  }, [key]) // eslint-disable-line react-hooks/exhaustive-deps -- key already captures id + retry

  // Back to the search results: use the browser's history if we came from the search,
  // otherwise (opened from a shared link) go to the search page.
  function backToSearch() {
    if (location.key !== 'default') navigate(-1)
    else navigate('/')
  }

  function manage(lookup: BookingLookup) {
    // Passed in memory (router state), NOT in the URL: a last name is personal data,
    // and URLs end up in history, logs and shared links.
    navigate('/manage', { state: { lookup } })
  }

  const notFound = <NotFoundPage title="Flight not found" message="That flight doesn’t exist. Try a new search." />
  if (id === null) return notFound
  if (loaded?.key !== key) return <p className="notice">Loading flight…</p>
  if ('notFound' in loaded) return notFound
  if ('error' in loaded) {
    return (
      <div className="notice notice-error booking-problem" role="alert">
        <span>{loaded.error}</span>
        <button type="button" className="secondary-button" onClick={() => setRetry((n) => n + 1)}>
          Try again
        </button>
      </div>
    )
  }

  // key: a different flight gets a fresh, empty booking form
  return <BookingPage key={loaded.flight.id} flight={loaded.flight} onBack={backToSearch} onManage={manage} />
}
