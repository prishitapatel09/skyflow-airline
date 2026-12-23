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

/** The search page: owns the state and the API calls; the components just display. */
export function SearchPage() {
  const [airports, setAirports] = useState<Airport[]>([])
  const [airportsError, setAirportsError] = useState<string | null>(null)
  const [state, setState] = useState<SearchState>({ status: 'idle' })
  const [selected, setSelected] = useState<Flight | null>(null)

  // Counts searches, so an older, slower answer can't overwrite a newer one.
  const latestSearch = useRef(0)

  // Load the airports for the dropdowns once, when the page first appears.
  useEffect(() => {
    getAirports()
      .then(setAirports)
      .catch((error: unknown) => setAirportsError(messageOf(error)))
  }, [])

  async function handleSearch(criteria: SearchCriteria) {
    const searchId = ++latestSearch.current
    setSelected(null)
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

            {selected && (
              <p className="notice notice-info">
                You picked {selected.flightNumber}. Booking it arrives in Step 5.4.
              </p>
            )}

            <FlightList flights={state.flights} onSelect={setSelected} />
          </>
        )}
      </div>
    </section>
  )
}

function messageOf(error: unknown): string {
  return error instanceof ApiError ? error.message : 'Something went wrong. Please try again.'
}
