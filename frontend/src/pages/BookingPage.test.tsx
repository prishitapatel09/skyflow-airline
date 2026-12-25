import { act, fireEvent, screen, waitFor } from '@testing-library/react'
import type { UserEvent } from '@testing-library/user-event'
import { Route } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import { createBooking, getBooking, getFlight, startPayment } from '../api/skyflow'
import type { Booking } from '../api/types'
import { confirmPayment, fakeStripeJs } from '../test/fakeStripe'
import { confirmedBooking, deferred, heldBooking, paymentStart, sf101, sf103 } from '../test/fixtures'
import { currentUrl, renderAt } from '../test/render'
import { BookingRoute } from './BookingRoute'

vi.mock('../api/skyflow')
vi.mock('@stripe/stripe-js', () => fakeStripeJs)
vi.mock('@stripe/react-stripe-js', async () => (await import('../test/fakeStripe')).fakeReactStripe)

function renderBooking(url = '/book/6') {
  return renderAt(
    url,
    <>
      <Route path="/book/:flightId" element={<BookingRoute />} />
      <Route path="/manage" element={<p>Manage page</p>} />
    </>,
  )
}

/** Fill in one passenger + the email, like a user would. */
async function fillForm(user: UserEvent, email = 'ada@example.com') {
  await user.type(screen.getByLabelText('First name'), 'Ada')
  await user.type(screen.getByLabelText('Last name'), 'Lovelace')
  fireEvent.change(screen.getByLabelText('Date of birth'), { target: { value: '1990-12-10' } })
  await user.type(screen.getByLabelText('Email (for your confirmation)'), email)
}

const confirmButton = () => screen.getByRole('button', { name: /Continue to payment/ })

beforeEach(() => {
  vi.mocked(getFlight).mockResolvedValue(sf101)
  vi.mocked(startPayment).mockResolvedValue(paymentStart) // the payment step asks for this when it opens
})

describe('booking page', () => {
  it('loads the flight from the id in the URL', async () => {
    renderBooking('/book/6')

    expect(await screen.findByRole('heading', { name: 'Book your flight' })).toBeInTheDocument()
    expect(getFlight).toHaveBeenCalledWith(6)
    expect(screen.getByText('SF101 · Sun, Jan 10, 2027')).toBeInTheDocument()
  })

  it('shows "Flight not found" for an unknown flight', async () => {
    vi.mocked(getFlight).mockRejectedValue(new ApiError(404, 'No flight with id 99999'))
    renderBooking('/book/99999')

    expect(await screen.findByRole('heading', { name: 'Flight not found' })).toBeInTheDocument()
  })

  it('checks the form in the browser before sending anything', async () => {
    const { user } = renderBooking()
    await user.click(await screen.findByRole('button', { name: /Continue to payment/ }))

    expect(screen.getByLabelText('First name')).toHaveAccessibleDescription('Enter a first name.')
    expect(screen.getByLabelText('Email (for your confirmation)')).toHaveAccessibleDescription(
      'Enter an email address.',
    )
    expect(createBooking).not.toHaveBeenCalled()
  })

  it('updates the total as passengers are added, up to the seats left', async () => {
    vi.mocked(getFlight).mockResolvedValue(sf103) // 3 seats left, $249
    const { user } = renderBooking('/book/7')
    const add = await screen.findByRole('button', { name: '+ Add passenger' })

    expect(screen.getByText('Total $249')).toBeInTheDocument()
    await user.click(add)
    await user.click(add)
    expect(screen.getByText('Total $747')).toBeInTheDocument()
    expect(add).toBeDisabled()
    expect(screen.getByText('Only 3 seats left on this flight.')).toBeInTheDocument()
  })

  it('sends the booking and shows the reference from the server', async () => {
    vi.mocked(createBooking).mockResolvedValue(heldBooking)
    const { user } = renderBooking()
    await screen.findByRole('heading', { name: 'Book your flight' })
    await fillForm(user, '  ada@example.com ')
    await user.click(confirmButton())

    // Seats held: on to the payment step
    expect(await screen.findByRole('heading', { name: 'Complete your payment' })).toBeInTheDocument()
    expect(screen.getByText('XS66RJ')).toBeInTheDocument()
    expect(document.title).toBe('Complete your payment · Skyflow')
    expect(createBooking).toHaveBeenCalledWith({
      flightId: 6,
      contactEmail: 'ada@example.com', // trimmed
      passengers: [{ firstName: 'Ada', lastName: 'Lovelace', dateOfBirth: '1990-12-10' }],
    })
  })

  it('shows the server’s field errors under the matching input', async () => {
    vi.mocked(createBooking).mockRejectedValue(
      new ApiError(400, 'Some fields are invalid', { contactEmail: 'must be a well-formed email address' }),
    )
    const { user } = renderBooking()
    await screen.findByRole('heading', { name: 'Book your flight' })
    await fillForm(user, 'ada@example..com') // passes the browser check, the server rejects it
    await user.click(confirmButton())

    expect(await screen.findByLabelText('Email (for your confirmation)')).toHaveAccessibleDescription(
      'must be a well-formed email address',
    )
  })

  it('explains when someone else got the seats first (409)', async () => {
    vi.mocked(createBooking).mockRejectedValue(
      new ApiError(409, 'Not enough seats left on flight SF101 for 1 passenger(s)'),
    )
    const { user } = renderBooking()
    await screen.findByRole('heading', { name: 'Book your flight' })
    await fillForm(user)
    await user.click(confirmButton())

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Not enough seats left on flight SF101 for 1 passenger(s). Someone may have just booked them.',
    )
    expect(screen.getByRole('button', { name: 'Back to results' })).toBeInTheDocument()
  })

  it('sends only ONE booking when Confirm is double-clicked', async () => {
    const answer = deferred<Booking>()
    vi.mocked(createBooking).mockReturnValue(answer.promise) // the server "takes a while"
    const { user } = renderBooking()
    await screen.findByRole('heading', { name: 'Book your flight' })
    await fillForm(user)

    const button = confirmButton()
    // Both clicks inside ONE act(): React only re-draws at the end, so the second
    // click arrives while the button still looks enabled, like a real fast double click.
    // (Two separate fireEvent.click calls would re-draw in between, and the disabled
    // button alone would hide a missing guard.)
    act(() => {
      button.click()
      button.click()
    })

    expect(createBooking).toHaveBeenCalledTimes(1)
    await waitFor(() => expect(button).toHaveTextContent('Holding seats…'))
    expect(button).toBeDisabled()

    answer.resolve(heldBooking)
    expect(await screen.findByText('XS66RJ')).toBeInTheDocument()
  })

  it('pays for the held seats, then shows the confirmation', async () => {
    vi.mocked(createBooking).mockResolvedValue(heldBooking)
    confirmPayment.mockResolvedValue({}) // Stripe charged the card
    vi.mocked(getBooking).mockResolvedValue(confirmedBooking) // and the webhook confirmed it
    const { user } = renderBooking()
    await screen.findByRole('heading', { name: 'Book your flight' })
    await fillForm(user)
    await user.click(confirmButton())
    await user.click(await screen.findByRole('button', { name: 'Pay $289' }))

    expect(await screen.findByText('✓ Booking confirmed')).toBeInTheDocument()
    expect(startPayment).toHaveBeenCalledWith('XS66RJ', 'Lovelace')
    // The email address is shown masked, exactly as the server sent it
    expect(screen.getByText(/We’re emailing your confirmation to/)).toHaveTextContent('a***@example.com')
    expect(document.title).toBe('Booking XS66RJ confirmed · Skyflow')
  })

  it('opens Manage booking without putting the last name in the URL', async () => {
    vi.mocked(createBooking).mockResolvedValue(heldBooking)
    confirmPayment.mockResolvedValue({}) // Stripe charged the card
    vi.mocked(getBooking).mockResolvedValue(confirmedBooking) // and the webhook confirmed it
    const { user } = renderBooking()
    await screen.findByRole('heading', { name: 'Book your flight' })
    await fillForm(user)
    await user.click(confirmButton())
    await user.click(await screen.findByRole('button', { name: 'Pay $289' }))
    await user.click(await screen.findByRole('button', { name: 'Manage this booking' }))

    expect(screen.getByText('Manage page')).toBeInTheDocument()
    expect(currentUrl()).toBe('/manage')
  })
})
