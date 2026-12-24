// Remembers the latest search URL, so the "Search flights" tab can bring
// you back to your results after visiting Manage booking.
//
// Kept in sessionStorage: per browser tab, survives a page refresh, cleared when
// the tab closes. Fine for a search (not personal data); a last name would NOT go here.
const KEY = 'skyflow.lastSearch'

export function rememberSearch(path: string) {
  try {
    sessionStorage.setItem(KEY, path)
  } catch {
    // storage can be blocked (e.g. some private modes): then the tab just opens an empty search
  }
}

export function lastSearchPath(): string {
  try {
    const path = sessionStorage.getItem(KEY)
    return path?.startsWith('/?') ? path : '/'
  } catch {
    return '/'
  }
}
