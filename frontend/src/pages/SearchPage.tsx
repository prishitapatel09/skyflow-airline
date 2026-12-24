import { useEffect, useRef, useState } from 'react'
import { ApiError } from '../api/client'
import { getAirports, searchFlights } from '../api/skyflow'
import type { Airport, Flight } from '../api/types'
import { FlightList } from '../components/FlightList'
import { SearchForm, type SearchCriteria } from '../components/SearchForm'
import { formatDate } from '../format'

/**
 * Everything the page can be showing. Exactly one at a time, and TypeScript
 * makes sure e.g. "flights" only exists when status is 'results'.
 * (This pattern is called a "discriminated union".)
 */
type SearchState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'results'; criteria: SearchCriteria; flights: Flight[] }
  | { status: 'empty'; criteria: SearchCriteria }
  | { status: 'error'; message: string }

type Props = {
  /** Called when the user clicks Select on a flight (App then shows the booking page). */
  onSelectFlight: (flight: Flight) => void
  /** App bumps this number to ask for the last search to run again (fresh seat counts). */
  refreshKey: number
}

/** The search page: owns the state and the API calls; the components just display. */
export function SearchPage({ onSelectFlight, refreshKey }: Props) {
  const [airports, setAirports] = useState<Airport[]>([])
  const [airportsError, setAirportsError] = useState<string | null>(null)
  const [state, setState] = useState<SearchState>({ status: 'idle' })

  // Counts searches, so an older, slower answer can't overwrite a newer one.
  const latestSearch = useRef(0)
  // The last search, so it can be repeated when the user comes back from booking.
  const lastCriteria = useRef<SearchCriteria | null>(null)

  // Load the airports for the dropdowns once, when the page first appears.
  useEffect(() => {
    getAirports()
      .then(setAirports)
      .catch((error: unknown) => setAirportsError(messageOf(error)))
  }, [])

  // Coming back from the booking page: search again so seat counts are up to date.
  useEffect(() => {
    if (refreshKey > 0 && lastCriteria.current) {
      void handleSearch(lastCriteria.current)
    }
  }, [refreshKey]) // eslint-disable-line react-hooks/exhaustive-deps -- only re-run when App asks

  async function handleSearch(criteria: SearchCriteria) {
    const searchId = ++latestSearch.current
    lastCriteria.current = criteria
    setState({ status: 'loading' })
    try {
      const flights = await searchFlights(criteria.from, criteria.to, criteria.date)
      if (searchId !== latestSearch.current) return // a newer search started: ignore this answer
      setState(flights.length > 0 ? { status: 'results', criteria, flights } : { status: 'empty', criteria })
    } catch (error) {
      if (searchId !== latestSearch.current) return
      setState({ status: 'error', message: messageOf(error) })
    }
  }

  function cityOf(code: string): string {
    return airports.find((airport) => airport.code === code)?.city ?? code
  }

  return (
    <section className="search-page" aria-label="Flight search">
      {airportsError ? (
        <p className="notice notice-error" role="alert">
          Couldn't load airports: {airportsError}
        </p>
      ) : (
        <SearchForm airports={airports} searching={state.status === 'loading'} onSearch={handleSearch} />
      )}

      {/* aria-live: screen readers announce changes here (e.g. "2 flights") */}
      <div className="search-results" aria-live="polite">
        {state.status === 'idle' && !airportsError && (
          <p className="notice">Choose where you're flying and when. (Sample flights run Jan 10–15, 2027.)</p>
        )}

        {state.status === 'loading' && <p className="notice">Searching flights…</p>}

        {state.status === 'error' && (
          <p className="notice notice-error" role="alert">
            {state.message}
          </p>
        )}

        {state.status === 'empty' && (
          <p className="notice">
            No flights from {cityOf(state.criteria.from)} to {cityOf(state.criteria.to)} on{' '}
            {formatDate(state.criteria.date)}. Try another date.
          </p>
        )}

        {state.status === 'results' && (
          <>
            <h2 className="results-heading">
              {cityOf(state.criteria.from)} → {cityOf(state.criteria.to)}
              <span>
                {formatDate(state.criteria.date)} · {state.flights.length}{' '}
                {state.flights.length === 1 ? 'flight' : 'flights'}
              </span>
            </h2>

            <FlightList flights={state.flights} onSelect={onSelectFlight} />
          </>
        )}
      </div>
    </section>
  )
}

function messageOf(error: unknown): string {
  return error instanceof ApiError ? error.message : 'Something went wrong. Please try again.'
}
