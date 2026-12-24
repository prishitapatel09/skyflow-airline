import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from './api/client'
import { getAirports, getFlight, getHealth, getMe } from './api/skyflow'
import App from './App'
import { airports } from './test/fixtures'

vi.mock('./api/skyflow')

function renderAppAt(url: string) {
  render(
    <MemoryRouter initialEntries={[url]}>
      <App />
    </MemoryRouter>,
  )
}

beforeEach(() => {
  vi.mocked(getHealth).mockResolvedValue({ status: 'UP', service: 'skyflow-api' })
  vi.mocked(getAirports).mockResolvedValue(airports)
  vi.mocked(getMe).mockRejectedValue(new ApiError(401, 'Please log in to continue')) // a guest
})

describe('app routes', () => {
  it('shows the search page at /', async () => {
    renderAppAt('/')
    expect(await screen.findByLabelText('From')).toBeInTheDocument()
    expect(document.title).toBe('Search flights · Skyflow')
  })

  it('shows "Page not found" for an unknown URL', async () => {
    renderAppAt('/flights/to/the/moon')
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
    expect(document.title).toBe('Page not found · Skyflow')
  })

  it('treats /book/abc as a missing flight without asking the server', async () => {
    renderAppAt('/book/abc')
    expect(await screen.findByRole('heading', { name: 'Flight not found' })).toBeInTheDocument()
    expect(getFlight).not.toHaveBeenCalled()
  })

  it('has real links for the tabs, and marks the current one', async () => {
    renderAppAt('/manage')
    const manageTab = screen.getByRole('link', { name: 'Manage booking' })
    expect(manageTab).toHaveAttribute('href', '/manage')
    expect(manageTab).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('link', { name: 'Search flights' })).not.toHaveAttribute('aria-current')
  })

  it('shows the API status in the footer', async () => {
    renderAppAt('/')
    expect(await screen.findByRole('status')).toHaveTextContent('API status: UP')
  })
})
