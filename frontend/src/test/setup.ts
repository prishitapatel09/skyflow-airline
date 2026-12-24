// Runs before every test file.
import '@testing-library/jest-dom/vitest' // adds matchers like toBeInTheDocument(), toBeDisabled()
import { cleanup } from '@testing-library/react'
import { afterEach, vi } from 'vitest'

// jsdom (the fake browser) has no scrolling; our pages call window.scrollTo
window.scrollTo = vi.fn() as unknown as typeof window.scrollTo

afterEach(() => {
  cleanup() // remove whatever the test rendered
  sessionStorage.clear()
  vi.useRealTimers()
})
