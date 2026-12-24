import { useState } from 'react'
import type { Flight } from './api/types'
import { ApiStatusBadge } from './components/ApiStatusBadge'
import { BookingPage } from './pages/BookingPage'
import { SearchPage } from './pages/SearchPage'
import './App.css'

/**
 * The app shell: header, the current screen, footer.
 *
 * "Lifting state up": the search page and the booking page are siblings, so the
 * selected flight lives here in their parent. No flight selected -> search;
 * a flight selected -> booking. (Real page URLs come in Step 5.6.)
 */
function App() {
  const [selectedFlight, setSelectedFlight] = useState<Flight | null>(null)
  const [searchRefresh, setSearchRefresh] = useState(0)

  function selectFlight(flight: Flight) {
    setSelectedFlight(flight)
    window.scrollTo(0, 0)
  }

  function backToSearch() {
    setSelectedFlight(null)
    setSearchRefresh((n) => n + 1) // re-run the search: seat counts may have changed
    window.scrollTo(0, 0)
  }

  return (
    <div className="app">
      <header className="site-header">
        <div className="brand">
          <span className="brand-logo" aria-hidden="true">✈</span>
          <span className="brand-name">Skyflow</span>
        </div>
        <p className="tagline">Search flights, book seats, manage your trip.</p>
      </header>

      <main>
        {/* Hidden, not removed, while booking: the search form and results stay as they were */}
        <div hidden={selectedFlight !== null}>
          <SearchPage onSelectFlight={selectFlight} refreshKey={searchRefresh} />
        </div>

        {selectedFlight && (
          // key: a different flight gets a fresh, empty booking form
          <BookingPage key={selectedFlight.id} flight={selectedFlight} onBack={backToSearch} />
        )}
      </main>

      <footer className="site-footer">
        <ApiStatusBadge />
      </footer>
    </div>
  )
}

export default App
