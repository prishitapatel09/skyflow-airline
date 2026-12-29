import { fireEvent, screen, within } from '@testing-library/react'
import { Route } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import { getAirports, searchFlights } from '../api/skyflow'
import { airports, sf101, sf103, sf601SoldOut } from '../test/fixtures'
import { currentUrl, renderAt } from '../test/render'
import { SearchPage } from './SearchPage'

// The fake backend: every function in skyflow.ts becomes a fake the test controls
vi.mock('../api/skyflow')

function renderSearch(url: string) {
  return renderAt(url, <Route path="/" element={<SearchPage />} />)
}

/** The dropdowns appear before the airport list arrives, so wait for the options themselves. */
async function airportsLoaded() {
  await within(await screen.findByLabelText('From')).findByRole('option', { name: /BOS/ })
}

beforeEach(() => {
  vi.mocked(getAirports).mockResolvedValue(airports)
})

describe('search page', () => {
  it('runs the search that is in the URL and shows the flights', async () => {
    vi.mocked(searchFlights).mockResolvedValue([sf101, sf103])
    renderSearch('/?from=BOS&to=LAX&date=2027-01-10')

    expect(await screen.findByRole('heading', { name: /Boston → Los Angeles/ })).toHaveTextContent('2 flights')
    expect(searchFlights).toHaveBeenCalledWith('BOS', 'LAX', '2027-01-10')

    const cards = screen.getAllByRole('listitem')
    expect(within(cards[0]).getByText('8:00 AM')).toBeInTheDocument() // Boston time
    expect(within(cards[0]).getByText('11:35 AM')).toBeInTheDocument() // LA time
    expect(within(cards[1]).getByText('Only 3 left!')).toBeInTheDocument()
  })

  it('puts a new search in the URL', async () => {
    vi.mocked(searchFlights).mockResolvedValue([sf101])
    const { user } = renderSearch('/')

    await airportsLoaded()
    await user.selectOptions(screen.getByLabelText('From'), 'BOS')
    await user.selectOptions(screen.getByLabelText('To'), 'LAX')
    fireEvent.change(screen.getByLabelText('Date'), { target: { value: '2027-01-10' } })
    await user.click(screen.getByRole('button', { name: 'Search' }))

    expect(await screen.findByText('SF101 · Nonstop')).toBeInTheDocument()
    expect(currentUrl()).toBe('/?from=BOS&to=LAX&date=2027-01-10')
  })

  it('stops a search from and to the same airport without asking the server', async () => {
    const { user } = renderSearch('/')
    await airportsLoaded()
    await user.selectOptions(screen.getByLabelText('From'), 'BOS')
    await user.selectOptions(screen.getByLabelText('To'), 'BOS')
    fireEvent.change(screen.getByLabelText('Date'), { target: { value: '2027-01-10' } })
    await user.click(screen.getByRole('button', { name: 'Search' }))

    expect(screen.getByRole('alert')).toHaveTextContent('From and To must be different airports.')
    expect(searchFlights).not.toHaveBeenCalled()
  })

  it('swaps From and To', async () => {
    const { user } = renderSearch('/')
    await airportsLoaded()
    await user.selectOptions(screen.getByLabelText('From'), 'BOS')
    await user.selectOptions(screen.getByLabelText('To'), 'LAX')
    await user.click(screen.getByRole('button', { name: 'Swap from and to' }))

    expect(screen.getByLabelText('From')).toHaveValue('LAX')
    expect(screen.getByLabelText('To')).toHaveValue('BOS')
  })

  it('disables Select on a sold-out flight', async () => {
    vi.mocked(searchFlights).mockResolvedValue([sf601SoldOut])
    renderSearch('/?from=BOS&to=JFK&date=2027-01-10')

    expect(await screen.findByText('Sold out')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Select flight SF601' })).toBeDisabled()
  })

  it('says so when there are no flights that day', async () => {
    vi.mocked(searchFlights).mockResolvedValue([])
    renderSearch('/?from=BOS&to=LAX&date=2027-02-01')

    expect(await screen.findByText(/No flights from Boston to Los Angeles on Mon, Feb 1, 2027/)).toBeInTheDocument()
  })

  it('shows the backend’s error message', async () => {
    vi.mocked(searchFlights).mockRejectedValue(new ApiError(502, 'Could not reach the Skyflow server. Please try again in a moment.'))
    renderSearch('/?from=BOS&to=LAX&date=2027-01-10')

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not reach the Skyflow server')
  })

  it('explains a broken search link instead of calling the server', async () => {
    renderSearch('/?from=BOS&to=LAX&date=banana')

    expect(await screen.findByText(/This search link is incomplete or has a mistake/)).toBeInTheDocument()
    expect(searchFlights).not.toHaveBeenCalled()
  })

  it('opens the booking page when a flight is selected', async () => {
    vi.mocked(searchFlights).mockResolvedValue([sf101])
    const { user } = renderSearch('/?from=BOS&to=LAX&date=2027-01-10')

    await user.click(await screen.findByRole('button', { name: 'Select flight SF101' }))
    expect(currentUrl()).toBe('/book/6')
  })
})
