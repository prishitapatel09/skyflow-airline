import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { ApiError } from '../api/client'
import { getAirports, searchFlights } from '../api/skyflow'
import type { Airport, Flight } from '../api/types'
import { FlightList } from '../components/FlightList'
import { SearchForm, type SearchCriteria } from '../components/SearchForm'
import { formatDate } from '../format'
import { rememberSearch } from '../lastSearch'
import { usePageTitle } from '../usePageTitle'

/**
 * What the page shows. Exactly one at a time, and TypeScript makes sure e.g.
 * "flights" only exists when status is 'results' (a "discriminated union").
 */
type SearchState =
  | { status: 'idle' }
  | { status: 'invalid-link' }
  | { status: 'loading' }
  | { status: 'results'; flights: Flight[] }
  | { status: 'empty' }
  | { status: 'error'; message: string }

/** The answer to one search, remembered together with WHICH search it answers. */
type SearchResult = { key: string; flights: Flight[] } | { key: string; error: string }

/**
 * The search page. The search itself lives in the URL (?from=BOS&to=LAX&date=2027-01-10),
 * so it survives refresh, works with Back/Forward, and can be bookmarked or shared.
 */
export function SearchPage() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const [airports, setAirports] = useState<Airport[]>([])
  const [airportsError, setAirportsError] = useState<string | null>(null)
  const [result, setResult] = useState<SearchResult | null>(null)
  const [repeat, setRepeat] = useState(0) // bumped to re-run the exact same search

  const criteria = criteriaFrom(searchParams)
  const hasParams = searchParams.has('from') || searchParams.has('to') || searchParams.has('date')
  const key = criteria ? `${criteria.from}|${criteria.to}|${criteria.date}|${repeat}` : null

  usePageTitle(criteria ? `${criteria.from} → ${criteria.to}, ${formatDate(criteria.date)}` : 'Search flights')

  // Load the airports for the dropdowns once, when the page first appears.
  useEffect(() => {
    getAirports()
      .then(setAirports)
      .catch((error: unknown) => setAirportsError(messageOf(error)))
  }, [])

  // Whenever the search in the URL changes: ask the backend.
  useEffect(() => {
    if (!criteria || !key) return
    rememberSearch(`/?${new URLSearchParams(criteria)}`)
    let ignore = false // set by the cleanup below when a newer search replaces this one
    searchFlights(criteria.from, criteria.to, criteria.date)
      .then((flights) => {
        if (!ignore) setResult({ key, flights })
      })
      .catch((error: unknown) => {
        if (!ignore) setResult({ key, error: messageOf(error) })
      })
    return () => {
      ignore = true // "cleanup": an older, slower answer can no longer overwrite the newer one
    }
  }, [key]) // eslint-disable-line react-hooks/exhaustive-deps -- key already captures the criteria

  // Work out what to show from the URL + the latest answer (no extra state needed)
  const state: SearchState = !criteria
    ? { status: hasParams ? 'invalid-link' : 'idle' }
    : result?.key !== key
      ? { status: 'loading' }
      : 'error' in result
        ? { status: 'error', message: result.error }
        : result.flights.length > 0
          ? { status: 'results', flights: result.flights }
          : { status: 'empty' }

  function handleSearch(next: SearchCriteria) {
    const same = criteria && next.from === criteria.from && next.to === criteria.to && next.date === criteria.date
    if (same) {
      setRepeat((n) => n + 1) // same URL: just search again (fresh seat counts)
    } else {
      setSearchParams(next) // new URL = new history entry, so Back returns to the previous search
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
        <SearchForm
          // key: when the URL's search changes (Back/Forward), start the form from the new values
          key={searchParams.toString()}
          airports={airports}
          searching={state.status === 'loading'}
          onSearch={handleSearch}
          initial={criteria ?? undefined}
        />
      )}

      {/* aria-live: screen readers announce changes here (e.g. "2 flights") */}
      <div className="search-results" aria-live="polite">
        {state.status === 'idle' && !airportsError && (
          <p className="notice">Choose where you're flying and when. (Sample flights run Jan 10–15, 2027.)</p>
        )}

        {state.status === 'invalid-link' && (
          <p className="notice">This search link is incomplete or has a mistake in it. Pick your flight above.</p>
        )}

        {state.status === 'loading' && <p className="notice">Searching flights…</p>}

        {state.status === 'error' && (
          <p className="notice notice-error" role="alert">
            {state.message}
          </p>
        )}

        {state.status === 'empty' && criteria && (
          <p className="notice">
            No flights from {cityOf(criteria.from)} to {cityOf(criteria.to)} on {formatDate(criteria.date)}. Try
            another date.
          </p>
        )}

        {state.status === 'results' && criteria && (
          <>
            <h2 className="results-heading">
              {cityOf(criteria.from)} → {cityOf(criteria.to)}
              <span>
                {formatDate(criteria.date)} · {state.flights.length}{' '}
                {state.flights.length === 1 ? 'flight' : 'flights'}
              </span>
            </h2>
            <FlightList flights={state.flights} onSelect={(flight) => navigate(`/book/${flight.id}`)} />
          </>
        )}
      </div>
    </section>
  )
}

/** Read and check the search from the URL. Anything incomplete or malformed -> null. */
function criteriaFrom(params: URLSearchParams): SearchCriteria | null {
  const from = (params.get('from') ?? '').trim().toUpperCase()
  const to = (params.get('to') ?? '').trim().toUpperCase()
  const date = params.get('date') ?? ''
  const code = /^[A-Z]{3}$/
  if (!code.test(from) || !code.test(to) || from === to) return null
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || Number.isNaN(Date.parse(date))) return null
  return { from, to, date }
}

function messageOf(error: unknown): string {
  return error instanceof ApiError ? error.message : 'Something went wrong. Please try again.'
}
