import type { SearchCriteria } from './components/SearchForm'

/**
 * Read and check a search from the URL (?from=bos&to=lax&date=2027-01-10).
 * Anything incomplete or malformed -> null, so a broken link shows a friendly
 * message instead of sending a bad request to the backend.
 */
export function criteriaFrom(params: URLSearchParams): SearchCriteria | null {
  const from = (params.get('from') ?? '').trim().toUpperCase()
  const to = (params.get('to') ?? '').trim().toUpperCase()
  const date = params.get('date') ?? ''
  const code = /^[A-Z]{3}$/
  if (!code.test(from) || !code.test(to) || from === to) return null
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || Number.isNaN(Date.parse(date))) return null
  return { from, to, date }
}
