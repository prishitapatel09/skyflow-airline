import { useEffect, useState } from 'react'
import { getHealth } from '../api/skyflow'

// The three states the API check can be in. TypeScript won't let us
// set anything else (e.g. a typo like 'upp' is a compile error).
type ApiStatus = 'checking' | 'up' | 'down'

const STATUS_LABEL: Record<ApiStatus, string> = {
  checking: 'checking…',
  up: 'UP',
  down: 'DOWN (is the backend running?)',
}

/** Small "API status: UP" pill: asks GET /api/health once when it appears. */
export function ApiStatusBadge() {
  const [apiStatus, setApiStatus] = useState<ApiStatus>('checking')

  useEffect(() => {
    getHealth()
      .then((health) => setApiStatus(health.status === 'UP' ? 'up' : 'down'))
      .catch(() => setApiStatus('down'))
  }, []) // [] = run once, not on every re-render

  return (
    <p className={`api-status api-status-${apiStatus}`} role="status">
      <span className="dot" aria-hidden="true" />
      API status: <strong>{STATUS_LABEL[apiStatus]}</strong>
    </p>
  )
}
