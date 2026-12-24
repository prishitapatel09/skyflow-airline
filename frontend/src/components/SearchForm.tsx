import { useState, type FormEvent } from 'react'
import type { Airport } from '../api/types'
import { todayIsoDate } from '../format'

export type SearchCriteria = {
  from: string // airport code, e.g. "BOS"
  to: string
  date: string // "YYYY-MM-DD"
}

type Props = {
  airports: Airport[]
  searching: boolean
  onSearch: (criteria: SearchCriteria) => void
  /** Starting values (from the URL), e.g. after Back or opening a shared link */
  initial?: Partial<SearchCriteria>
}

/**
 * The From / To / Date form. "Controlled inputs": each field's value lives in
 * React state, so we always know what's picked and can check it before searching.
 * It doesn't call the API itself: it hands the criteria up to the page (onSearch).
 */
export function SearchForm({ airports, searching, onSearch, initial = {} }: Props) {
  const [from, setFrom] = useState(initial.from ?? '')
  const [to, setTo] = useState(initial.to ?? '')
  const [date, setDate] = useState(initial.date ?? '')
  const [problem, setProblem] = useState<string | null>(null)

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault() // stop the browser's default "reload the page" on submit
    if (!from || !to || !date) {
      setProblem('Pick where you are flying from, where to, and a date.')
      return
    }
    if (from === to) {
      setProblem('From and To must be different airports.')
      return
    }
    setProblem(null)
    onSearch({ from, to, date })
  }

  function swap() {
    setFrom(to)
    setTo(from)
  }

  return (
    <form className="search-form" onSubmit={handleSubmit} noValidate>
      <div className="search-fields">
        <label className="field">
          <span>From</span>
          <AirportSelect airports={airports} value={from} onChange={setFrom} placeholder="Departure airport" />
        </label>

        <button
          type="button"
          className="swap-button"
          onClick={swap}
          aria-label="Swap from and to"
          title="Swap from and to"
        >
          ⇄
        </button>

        <label className="field">
          <span>To</span>
          <AirportSelect airports={airports} value={to} onChange={setTo} placeholder="Arrival airport" />
        </label>

        <label className="field field-date">
          <span>Date</span>
          <input type="date" value={date} min={todayIsoDate()} onChange={(e) => setDate(e.target.value)} />
        </label>

        <button type="submit" className="primary-button search-button" disabled={searching}>
          {searching ? 'Searching…' : 'Search'}
        </button>
      </div>

      {problem && (
        <p className="form-problem" role="alert">
          {problem}
        </p>
      )}
    </form>
  )
}

type AirportSelectProps = {
  airports: Airport[]
  value: string
  onChange: (code: string) => void
  placeholder: string
}

function AirportSelect({ airports, value, onChange, placeholder }: AirportSelectProps) {
  return (
    <select value={value} onChange={(e) => onChange(e.target.value)}>
      <option value="">{placeholder}</option>
      {airports.map((airport) => (
        // key: lets React tell list items apart when the list changes
        <option key={airport.code} value={airport.code}>
          {airport.city} ({airport.code})
        </option>
      ))}
    </select>
  )
}
