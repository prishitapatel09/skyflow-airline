import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import { cancelBooking, confirmBooking } from '../api/skyflow'
import type { Booking } from '../api/types'
import { confirmedBooking, deferred, heldBooking } from '../test/fixtures'
import { PaymentStep } from './PaymentStep'

vi.mock('../api/skyflow')

// Fake timers: the test moves the clock by hand instead of waiting 10 real minutes
beforeEach(() => {
  vi.useFakeTimers()
  vi.setSystemTime(new Date('2026-12-24T09:00:00Z')) // NOT the server's time: the countdown must not care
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

/** Move the clock forward and let the 1-second ticks run. */
function wait(ms: number) {
  act(() => {
    vi.advanceTimersByTime(ms)
  })
}

/** Let a resolved promise's .then run. */
async function settle() {
  await act(async () => {})
}

describe('payment step', () => {
  it('counts down the 10 minutes the server gave, whatever this computer’s clock says', () => {
    renderPayment()
    expect(timer()).toHaveTextContent('10:00')

    wait(61_000)
    expect(timer()).toHaveTextContent('8:59')
  })

  it('shows "time’s up" when the hold runs out, and offers no Pay button', () => {
    const { onBack } = renderPayment()
    wait(10 * 60_000)

    expect(screen.getByRole('alert')).toHaveTextContent('Time’s up: your hold expired and the seats were released.')
    expect(payButton()).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Back to results' }))
    expect(onBack).toHaveBeenCalled()
  })

  it('pays and hands the confirmed booking to the page', async () => {
    vi.mocked(confirmBooking).mockResolvedValue(confirmedBooking)
    const { onPaid } = renderPayment()

    fireEvent.click(payButton()!)
    await settle()

    expect(confirmBooking).toHaveBeenCalledWith('XS66RJ', 'Lovelace')
    expect(onPaid).toHaveBeenCalledWith(confirmedBooking)
  })

  it('believes the server over the timer: a 409 means the hold is gone', async () => {
    vi.mocked(confirmBooking).mockRejectedValue(
      new ApiError(409, 'Your hold on booking XS66RJ expired before payment, so the seats were released.'),
    )
    renderPayment()

    fireEvent.click(payButton()!)
    await settle()

    expect(screen.getByRole('alert')).toHaveTextContent('Your hold on booking XS66RJ expired before payment')
    expect(payButton()).not.toBeInTheDocument()
  })

  it('sends only ONE payment when Pay is double-clicked', async () => {
    const answer = deferred<Booking>()
    vi.mocked(confirmBooking).mockReturnValue(answer.promise)
    renderPayment()

    const button = payButton()!
    act(() => {
      button.click()
      button.click()
    })
    expect(confirmBooking).toHaveBeenCalledTimes(1)
    expect(button).toHaveTextContent('Paying…')

    answer.resolve(confirmedBooking)
    await settle()
  })

  it('can give the seats back straight away', async () => {
    vi.mocked(cancelBooking).mockResolvedValue({ ...heldBooking, status: 'CANCELLED' })
    const { onBack } = renderPayment()

    fireEvent.click(screen.getByRole('button', { name: 'Cancel and release seats' }))
    await settle()

    expect(cancelBooking).toHaveBeenCalledWith('XS66RJ', 'Lovelace')
    expect(onBack).toHaveBeenCalled()
  })

  it('turns red in the last minute', () => {
    renderPayment()
    expect(timer().closest('.hold-banner')).not.toHaveClass('hold-banner-urgent')
    wait(9 * 60_000 + 1_000)
    expect(timer().closest('.hold-banner')).toHaveClass('hold-banner-urgent')
  })
})
