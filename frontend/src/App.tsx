import { useEffect, useState } from 'react'
import './App.css'

// The three states the API check can be in. TypeScript won't let us
// set anything else (e.g. a typo like 'upp' is a compile error).
type ApiStatus = 'checking' | 'up' | 'down'

const STATUS_LABEL: Record<ApiStatus, string> = {
  checking: 'checking…',
  up: 'UP',
  down: 'DOWN (is the backend running?)',
}

function App() {
  // State: when it changes, React re-renders the page automatically
  const [apiStatus, setApiStatus] = useState<ApiStatus>('checking')

  // Runs after the page first appears: ask the backend if it's alive.
  // "/api/health" goes to Vite (5173), which forwards it to Spring Boot (8080).
  useEffect(() => {
    fetch('/api/health')
      .then((response) => (response.ok ? response.json() : Promise.reject(response.status)))
      .then((body: { status: string }) => setApiStatus(body.status === 'UP' ? 'up' : 'down'))
      .catch(() => setApiStatus('down'))
  }, []) // [] = run once, not on every re-render

  return (
    <main className="home">
      <header className="brand">
        <span className="brand-logo" aria-hidden="true">✈</span>
        <h1>Skyflow</h1>
      </header>

      <p className="tagline">Search flights, book seats, manage your trip.</p>

      <p className={`api-status api-status-${apiStatus}`} role="status">
        <span className="dot" aria-hidden="true" />
        API status: <strong>{STATUS_LABEL[apiStatus]}</strong>
      </p>

      <p className="coming-soon">Flight search arrives in Step 5.3.</p>
    </main>
  )
}

export default App
