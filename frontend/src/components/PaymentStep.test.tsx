import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import { cancelBooking, getBooking, startPayment } from '../api/skyflow'
import type { Booking } from '../api/types'
import { confirmPayment, fakeStripeJs } from '../test/fakeStripe'
import { confirmedBooking, deferred, heldBooking, paymentStart } from '../test/fixtures'
import { PaymentStep } from './PaymentStep'

vi.mock('../api/skyflow')
vi.mock('@stripe/stripe-js', () => fakeStripeJs)
vi.mock('@stripe/react-stripe-js', async () => (await import('../test/fakeStripe')).fakeReactStripe)

// Fake timers: the test moves the clock by hand instead of waiting 10 real minutes
beforeEach(() => {
  vi.useFakeTimers()
  vi.setSystemTime(new Date('2026-12-24T09:00:00Z')) // NOT the server's time: the countdown must not care
  vi.mocked(startPayment).mockResolvedValue(paymentStart)
  confirmPayment.mockResolvedValue({}) // Stripe: "card charged"
})
afterEach(() => {
  vi.useRealTimers()
})

function renderPayment() {
  const onPaid = vi.fn()
  const onBack = vi.fn()
  render(<PaymentStep booking={heldBooking} onPaid={onPaid} onBack={onBack} />)
  return { onPaid, onBack }
}

const timer = () => screen.getByRole('timer')
const payButton = () => screen.queryByRole('button', { name: 'Pay $289' })

/** Move the clock forward and let the timers that fall due run. */
function wait(ms: number) {
  act(() => {
    vi.advanceTimersByTime(ms)
  })
}

/** Let resolved promises' .then run (a few hops deep). */
async function settle() {
  for (let i = 0; i < 3; i++) await act(async () => {})
}

/** Open the step and wait for Stripe's card form. */
async function renderCardForm() {
  const callbacks = renderPayment()
  await settle()
  return callbacks
}

describe('payment step', () => {
  it('counts down the 10 minutes the server gave, whatever this computer’s clock says', async () => {
    await renderCardForm()
    expect(timer()).toHaveTextContent('10:00')

    wait(61_000)
    expect(timer()).toHaveTextContent('8:59')
  })

  it('starts this booking’s payment and shows Stripe’s card form', async () => {
    await renderCardForm()

    expect(startPayment).toHaveBeenCalledWith('XS66RJ', 'Lovelace')
    expect(screen.getByTestId('stripe-card-form')).toBeInTheDocument()
    expect(payButton()).toBeEnabled()
  })

  it('shows "time’s up" when the hold runs out, and offers no Pay button', async () => {
    const { onBack } = await renderCardForm()
    wait(10 * 60_000)

    expect(screen.getByRole('alert')).toHaveTextContent('Time’s up: your hold expired and the seats were released.')
    expect(payButton()).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Back to results' }))
    expect(onBack).toHaveBeenCalled()
  })

  it('after the card is charged, waits for the SERVER to confirm, then hands over the booking', async () => {
    vi.mocked(getBooking).mockResolvedValueOnce(heldBooking).mockResolvedValueOnce(confirmedBooking)
    const { onPaid } = await renderCardForm()

    fireEvent.click(payButton()!)
    await settle()

    expect(confirmPayment).toHaveBeenCalledWith(expect.objectContaining({ redirect: 'if_required' }))
    // Stripe said yes, but the webhook hasn't reached our server yet: not confirmed until it has
    expect(screen.getByRole('status')).toHaveTextContent('Payment received. Confirming your booking…')
    expect(onPaid).not.toHaveBeenCalled()

    wait(1000) // ask again a second later
    await settle()
    expect(getBooking).toHaveBeenCalledTimes(2)
    expect(getBooking).toHaveBeenCalledWith('XS66RJ', 'Lovelace')
    expect(onPaid).toHaveBeenCalledWith(confirmedBooking)
  })

  it('shows Stripe’s message when the card is declined, and lets you try again', async () => {
    confirmPayment.mockResolvedValue({ error: { type: 'card_error', message: 'Your card was declined.' } })
    await renderCardForm()

    fireEvent.click(payButton()!)
    await settle()

    expect(screen.getByRole('alert')).toHaveTextContent('Your card was declined.')
    expect(payButton()).toBeEnabled()
    expect(getBooking).not.toHaveBeenCalled()
  })

  it('tells people to use the test card, before the card fields and again after a real card', async () => {
    confirmPayment.mockResolvedValue({
      error: {
        type: 'card_error',
        decline_code: 'test_mode_live_card',
        message: 'Your card was declined. Your request was in test mode, but used a non test card.',
      },
    })
    await renderCardForm()
    expect(screen.getByRole('note', { name: 'Test card' })).toHaveTextContent('4242 4242 4242 4242')

    fireEvent.click(payButton()!)
    await settle()

    expect(screen.getByRole('alert')).toHaveTextContent('That’s not the test card. Please use 4242 4242 4242 4242.')
  })

  it('charges only ONCE when Pay is double-clicked', async () => {
    const answer = deferred<object>()
    confirmPayment.mockReturnValue(answer.promise)
    await renderCardForm()

    const button = payButton()!
    act(() => {
      button.click()
      button.click()
    })
    expect(confirmPayment).toHaveBeenCalledTimes(1)
    expect(button).toHaveTextContent('Paying…')

    vi.mocked(getBooking).mockResolvedValue(confirmedBooking)
    answer.resolve({})
    await settle()
  })

  it('believes the server over the timer: a 409 means the hold is gone', async () => {
    vi.mocked(startPayment).mockRejectedValue(
      new ApiError(409, 'Your hold on booking XS66RJ expired before payment, so the seats were released.'),
    )
    await renderCardForm()

    expect(screen.getByRole('alert')).toHaveTextContent('Your hold on booking XS66RJ expired before payment')
    expect(payButton()).not.toBeInTheDocument()
  })

  it('says so when payments aren’t set up, but still lets you release the seats', async () => {
    vi.mocked(startPayment).mockRejectedValue(new ApiError(503, 'Payments are not set up yet.'))
    await renderCardForm()

    expect(screen.getByRole('alert')).toHaveTextContent('Payments are not set up yet.')
    expect(payButton()).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Cancel and release seats' })).toBeEnabled()
  })

  it('explains the refund when the payment arrived after the hold ended', async () => {
    vi.mocked(getBooking).mockResolvedValue({
      ...heldBooking,
      status: 'EXPIRED',
      refundedAt: '2026-12-23T18:11:00Z',
    } satisfies Booking)
    const { onPaid } = await renderCardForm()

    fireEvent.click(payButton()!)
    await settle()

    expect(screen.getByRole('alert')).toHaveTextContent('we refunded it in full')
    expect(onPaid).not.toHaveBeenCalled()
  })

  it('stops asking after 20 seconds and says where to check', async () => {
    vi.mocked(getBooking).mockResolvedValue(heldBooking) // the webhook never arrives
    await renderCardForm()

    fireEvent.click(payButton()!)
    await settle()
    for (let i = 0; i < 25; i++) {
      wait(1000)
      await settle()
    }

    expect(getBooking).toHaveBeenCalledTimes(20)
    expect(screen.getByRole('status')).toHaveTextContent('taking longer than usual')
  })

  it('can give the seats back straight away', async () => {
    vi.mocked(cancelBooking).mockResolvedValue({ ...heldBooking, status: 'CANCELLED' })
    const { onBack } = await renderCardForm()

    fireEvent.click(screen.getByRole('button', { name: 'Cancel and release seats' }))
    await settle()

    expect(cancelBooking).toHaveBeenCalledWith('XS66RJ', 'Lovelace')
    expect(onBack).toHaveBeenCalled()
  })

  it('turns red in the last minute', async () => {
    await renderCardForm()
    expect(timer().closest('.hold-banner')).not.toHaveClass('hold-banner-urgent')
    wait(9 * 60_000 + 1_000)
    expect(timer().closest('.hold-banner')).toHaveClass('hold-banner-urgent')
  })
})
