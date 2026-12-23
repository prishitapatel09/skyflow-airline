import { ApiStatusBadge } from './components/ApiStatusBadge'
import { SearchPage } from './pages/SearchPage'
import './App.css'

/** The app shell: header, the current page, footer. (Navigation between pages comes in Step 5.6.) */
function App() {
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
        <SearchPage />
      </main>

      <footer className="site-footer">
        <ApiStatusBadge />
      </footer>
    </div>
  )
}

export default App
