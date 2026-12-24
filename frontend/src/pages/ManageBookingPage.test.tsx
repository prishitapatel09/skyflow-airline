import { screen, within } from '@testing-library/react'
import type { UserEvent } from '@testing-library/user-event'
import { Route } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import { cancelBooking, getBooking } from '../api/skyflow'
import { cancelledBooking, confirmedBooking } from '../test/fixtures'
import { currentUrl, renderAt } from '../test/render'
import { ManageRoute } from './ManageBookingPage'

vi.mock('../api/skyflow')

const route = <Route path="/manage" element={<ManageRoute />} />

async function lookUp(user: UserEvent, reference: string, lastName: string) {
  await user.type(screen.getByLabelText('Booking reference'), reference)
  await user.type(screen.getByLabelText('Last name'), lastName)
  await user.click(screen.getByRole('button', { name: 'Find booking' }))
}

describe('manage booking page', () => {
  it('tidies up the reference before looking it up', async () => {
    vi.mocked(getBooking).mockResolvedValue(confirmedBooking)
    const { user } = renderAt('/manage', route)
    await lookUp(user, '  xs66rj ', ' Lovelace ')

    expect(await screen.findByRole('heading', { name: 'XS66RJ' })).toBeInTheDocument()
    expect(getBooking).toHaveBeenCalledWith('XS66RJ', 'Lovelace')
    expect(screen.getByText('✓ Confirmed')).toBeInTheDocument()
  })

  it('checks the reference format without asking the server', async () => {
    const { user } = renderAt('/manage', route)
    await lookUp(user, 'ABC', 'Lovelace')

    expect(screen.getByLabelText('Booking reference')).toHaveAccessibleDescription(
      'A booking reference is 6 letters and numbers, like XS66RJ.',
    )
    expect(getBooking).not.toHaveBeenCalled()
  })

  it('shows "not found" for a wrong last name', async () => {
    vi.mocked(getBooking).mockRejectedValue(
      new ApiError(404, 'No booking found with reference XS66RJ and that last name'),
    )
    const { user } = renderAt('/manage', route)
    await lookUp(user, 'XS66RJ', 'Smith')

    expect(await screen.findByRole('alert')).toHaveTextContent('No booking found with reference XS66RJ')
  })

  it('opens straight away with details passed from the confirmation (not in the URL)', async () => {
    vi.mocked(getBooking).mockResolvedValue(confirmedBooking)
    renderAt({ pathname: '/manage', state: { lookup: { reference: 'XS66RJ', lastName: 'Lovelace' } } }, route)

    expect(await screen.findByRole('heading', { name: 'XS66RJ' })).toBeInTheDocument()
    expect(currentUrl()).toBe('/manage')
  })

  it('asks "are you sure?" before cancelling, and "Keep booking" changes nothing', async () => {
    vi.mocked(getBooking).mockResolvedValue(confirmedBooking)
    const { user } = renderAt('/manage', route)
    await lookUp(user, 'XS66RJ', 'Lovelace')

    await user.click(await screen.findByRole('button', { name: 'Cancel booking' }))
    const dialog = screen.getByRole('alertdialog')
    expect(dialog).toHaveTextContent('Cancel booking XS66RJ? This can’t be undone')

    await user.click(within(dialog).getByRole('button', { name: 'Keep booking' }))
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
    expect(cancelBooking).not.toHaveBeenCalled()
  })

  it('cancels and shows the server’s answer', async () => {
    vi.mocked(getBooking).mockResolvedValue(confirmedBooking)
    vi.mocked(cancelBooking).mockResolvedValue(cancelledBooking)
    const { user } = renderAt('/manage', route)
    await lookUp(user, 'XS66RJ', 'Lovelace')

    await user.click(await screen.findByRole('button', { name: 'Cancel booking' }))
    await user.click(screen.getByRole('button', { name: 'Yes, cancel' }))

    expect(await screen.findByText('✕ Cancelled')).toBeInTheDocument()
    expect(cancelBooking).toHaveBeenCalledExactlyOnceWith('XS66RJ', 'Lovelace')
    expect(screen.getByText('Your booking is cancelled and the seats have been released.')).toBeInTheDocument()
    expect(screen.getByText('Cancelled')).toBeInTheDocument() // the cancel time row, from the server
    expect(screen.queryByRole('button', { name: 'Cancel booking' })).not.toBeInTheDocument()
  })

  it('reloads the real state when the server refuses (cancelled elsewhere)', async () => {
    vi.mocked(getBooking).mockResolvedValueOnce(confirmedBooking).mockResolvedValueOnce(cancelledBooking)
    vi.mocked(cancelBooking).mockRejectedValue(new ApiError(409, 'Booking XS66RJ is already cancelled'))
    const { user } = renderAt('/manage', route)
    await lookUp(user, 'XS66RJ', 'Lovelace')

    await user.click(await screen.findByRole('button', { name: 'Cancel booking' }))
    await user.click(screen.getByRole('button', { name: 'Yes, cancel' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Booking XS66RJ is already cancelled')
    expect(await screen.findByText('✕ Cancelled')).toBeInTheDocument()
    expect(getBooking).toHaveBeenCalledTimes(2)
  })

  it('offers no Cancel button for a flight that has already left', async () => {
    const departed = {
      ...confirmedBooking,
      flight: { ...confirmedBooking.flight, departureTime: '2020-01-10T08:00:00-05:00', arrivalTime: '2020-01-10T11:35:00-08:00' },
    }
    vi.mocked(getBooking).mockResolvedValue(departed)
    const { user } = renderAt('/manage', route)
    await lookUp(user, 'XS66RJ', 'Lovelace')

    expect(await screen.findByText(/already departed, so the booking can’t be cancelled/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Cancel booking' })).not.toBeInTheDocument()
  })
})
