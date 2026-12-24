import { useEffect } from 'react'
import { Link, Route, Routes, useLocation } from 'react-router'
import { ApiStatusBadge } from './components/ApiStatusBadge'
import { BookingRoute } from './pages/BookingRoute'
import { ManageRoute } from './pages/ManageBookingPage'
import { NotFoundPage } from './pages/NotFoundPage'
import { lastSearchPath } from './lastSearch'
import { SearchPage } from './pages/SearchPage'
import './App.css'

/**
 * The app shell: header with tabs, the page for the current URL, footer.
 *
 *   /?from=BOS&to=LAX&date=2027-01-10   search (the search lives in the URL)
 *   /book/6                             book flight 6
 *   /manage                             look up / cancel a booking
 *   anything else                       "page not found"
 */
function App() {
  const { pathname, search } = useLocation()
  const onSearchSide = pathname === '/' || pathname.startsWith('/book/')
  // The Search tab goes back to your latest search (not an empty form)
  const searchTabPath = pathname === '/' ? `/${search}` : lastSearchPath()

  // A new page starts at the top (React swaps the content, so the browser won't do it for us)
  useEffect(() => {
    window.scrollTo(0, 0)
  }, [pathname])

  return (
    <div className="app">
      <header className="site-header">
        <Link to="/" className="brand">
          <span className="brand-logo" aria-hidden="true">✈</span>
          <span className="brand-name">Skyflow</span>
        </Link>
        <p className="tagline">Search flights, book seats, manage your trip.</p>

        {/* Real links: middle-click / "open in new tab" work, and Back/Forward move between them */}
        <nav className="tabs" aria-label="Main">
          <TabLink to={searchTabPath} active={onSearchSide}>
            Search flights
          </TabLink>
          <TabLink to="/manage" active={pathname === '/manage'}>
            Manage booking
          </TabLink>
        </nav>
      </header>

      <main>
        <Routes>
          <Route path="/" element={<SearchPage />} />
          <Route path="/book/:flightId" element={<BookingRoute />} />
          <Route path="/manage" element={<ManageRoute />} />
          <Route path="*" element={<NotFoundPage />} />
        </Routes>
      </main>

      <footer className="site-footer">
        <ApiStatusBadge />
      </footer>
    </div>
  )
}

function TabLink({ to, active, children }: { to: string; active: boolean; children: string }) {
  return (
    <Link to={to} className={`tab${active ? ' tab-active' : ''}`} aria-current={active ? 'page' : undefined}>
      {children}
    </Link>
  )
}

export default App
