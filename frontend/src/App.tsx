import { useState } from 'react'
import type { Flight } from './api/types'
import { ApiStatusBadge } from './components/ApiStatusBadge'
import { BookingPage } from './pages/BookingPage'
import { ManageBookingPage, type BookingLookup } from './pages/ManageBookingPage'
import { SearchPage } from './pages/SearchPage'
import './App.css'

type View = 'search' | 'manage'

/**
 * The app shell: header with tabs, the current screen, footer.
 *
 * "Lifting state up": the screens are siblings, so what they share lives here
 * in their parent: which tab is open and which flight is selected.
 * (Real page URLs come in Step 5.6.)
 */
function App() {
  const [view, setView] = useState<View>('search')
  const [selectedFlight, setSelectedFlight] = useState<Flight | null>(null)
  const [searchRefresh, setSearchRefresh] = useState(0)
  const [manageLookup, setManageLookup] = useState<BookingLookup | null>(null)

  function selectFlight(flight: Flight) {
    setSelectedFlight(flight)
    window.scrollTo(0, 0)
  }

  function backToSearch() {
    setSelectedFlight(null)
    setSearchRefresh((n) => n + 1) // re-run the search: seat counts may have changed
    window.scrollTo(0, 0)
  }

  function showTab(next: View) {
    if (next === 'manage') setManageLookup(null) // the tab opens an empty lookup form
    setView(next)
  }

  /** From the confirmation screen: open Manage booking with this booking already looked up. */
  function manageBooking(lookup: BookingLookup) {
    backToSearch() // the search tab goes back to the (refreshed) results
    setManageLookup(lookup)
    setView('manage')
  }

  return (
    <div className="app">
      <header className="site-header">
        <div className="brand">
          <span className="brand-logo" aria-hidden="true">✈</span>
          <span className="brand-name">Skyflow</span>
        </div>
        <p className="tagline">Search flights, book seats, manage your trip.</p>

        <nav className="tabs" aria-label="Main">
          <TabButton active={view === 'search'} onClick={() => showTab('search')}>
            Search flights
          </TabButton>
          <TabButton active={view === 'manage'} onClick={() => showTab('manage')}>
            Manage booking
          </TabButton>
        </nav>
      </header>

      <main>
        {/* Hidden, not removed, on the other tab: search results and a half-filled booking form stay */}
        <div hidden={view !== 'search'}>
          <div hidden={selectedFlight !== null}>
            <SearchPage onSelectFlight={selectFlight} refreshKey={searchRefresh} />
          </div>

          {selectedFlight && (
            // key: a different flight gets a fresh, empty booking form
            <BookingPage
              key={selectedFlight.id}
              flight={selectedFlight}
              onBack={backToSearch}
              onManage={manageBooking}
            />
          )}
        </div>

        {view === 'manage' && (
          // key: a new prefilled lookup starts a fresh page
          <ManageBookingPage key={manageLookup?.reference ?? 'empty'} initialLookup={manageLookup} />
        )}
      </main>

      <footer className="site-footer">
        <ApiStatusBadge />
      </footer>
    </div>
  )
}

function TabButton({ active, onClick, children }: { active: boolean; onClick: () => void; children: string }) {
  return (
    <button
      type="button"
      className={`tab${active ? ' tab-active' : ''}`}
      aria-current={active ? 'page' : undefined}
      onClick={onClick}
    >
      {children}
    </button>
  )
}

export default App
