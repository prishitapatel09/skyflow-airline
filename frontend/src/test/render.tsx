// Test helper, never loaded by the dev server, so Vite's "fast refresh" rule doesn't apply here.
/* oxlint-disable react/only-export-components */
import { render } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { ReactNode } from 'react'
import { MemoryRouter, Routes, useLocation } from 'react-router'
import App from '../App'

type Entry = string | { pathname: string; search?: string; state?: unknown }

/**
 * Render a page at a URL, inside an in-memory router (no real address bar in tests).
 * Shows the current URL in a hidden element so tests can check where we are.
 */
export function renderAt(entry: Entry, routes: ReactNode) {
  const user = userEvent.setup()
  const result = render(
    <MemoryRouter initialEntries={[entry]}>
      <Routes>{routes}</Routes>
      <CurrentUrl />
    </MemoryRouter>,
  )
  return { user, ...result }
}

/** Render the WHOLE app (header, login state, every route) at a URL. */
export function renderApp(entry: Entry) {
  const user = userEvent.setup()
  const result = render(
    <MemoryRouter initialEntries={[entry]}>
      <App />
      <CurrentUrl />
    </MemoryRouter>,
  )
  return { user, ...result }
}

/** The URL the test's router is on, e.g. "/?from=BOS&to=LAX&date=2027-01-10". */
export function currentUrl(): string {
  return document.querySelector('[data-testid="current-url"]')?.textContent ?? ''
}

function CurrentUrl() {
  const location = useLocation()
  return (
    <output data-testid="current-url" hidden>
      {location.pathname + location.search}
    </output>
  )
}
