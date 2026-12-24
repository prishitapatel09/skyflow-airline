import { useEffect, useRef, useState } from 'react'
import { ApiError, messageOf } from '../api/client'
import { cancelBooking, confirmBooking } from '../api/skyflow'
import type { Booking } from '../api/types'
import { formatCountdown, formatPrice } from '../format'
import { BookingDetails } from './BookingDetails'

type Props = {
  /** A HELD booking, just created: its seats are ours until the deadline. */
  booking: Booking
  onPaid: (confirmed: Booking) => void
  /** Leave (after the hold expired or was given up): back to the search results. */
  onBack: () => void
}

/**
 * Step 2 of booking: the seats are held, pay before the timer runs out.
 * Payment is a test-mode stand-in for now; Stripe replaces it in Phase 7B.
 *
 * The countdown is only a guide for the user. The SERVER decides: if the hold
 * has expired, confirm answers 409, whatever this timer shows.
 */
export function PaymentStep({ booking, onPaid, onBack }: Props) {
  // Count down from how long the SERVER gave us (deadline - creation time, both server clock),
  // starting now. Comparing the server's deadline with this computer's clock would be off
  // if the user's clock is wrong.
  const [deadline] = useState(() => Date.now() + holdLengthMs(booking))
  const [now, setNow] = useState(() => Date.now())
  const [paying, setPaying] = useState(false)
  const [releasing, setReleasing] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)
  const [expired, setExpired] = useState(false) // the server said so (409)
  const busy = useRef(false)

  const remaining = deadline - now
  const timeUp = expired || remaining <= 0
  const lastName = booking.passengers[0].lastName

  // Tick once a second until time is up
  useEffect(() => {
    if (timeUp) return
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [timeUp])

  async function pay() {
    if (busy.current) return // double click: one payment request only
    busy.current = true
    setPaying(true)
    setProblem(null)
    try {
      onPaid(await confirmBooking(booking.reference, lastName))
    } catch (error) {
      setProblem(messageOf(error))
      if (error instanceof ApiError && error.status === 409) setExpired(true)
    } finally {
      busy.current = false
      setPaying(false)
    }
  }

  async function release() {
    if (busy.current) return
    busy.current = true
    setReleasing(true)
    setProblem(null)
    try {
      await cancelBooking(booking.reference, lastName) // the seats go back on sale right away
      onBack()
    } catch (error) {
      setProblem(messageOf(error))
      busy.current = false
      setReleasing(false)
    }
  }

  return (
    <section className="payment-step" aria-labelledby="payment-title">
      <h2 id="payment-title" className="page-title">
        Complete your payment
      </h2>

      {timeUp ? (
        <div className="notice notice-error hold-expired" role="alert">
          <span>{problem ?? 'Time’s up: your hold expired and the seats were released.'}</span>
          <button type="button" className="secondary-button" onClick={onBack}>
            Back to results
          </button>
        </div>
      ) : (
        <div className={`hold-banner${remaining <= 60_000 ? ' hold-banner-urgent' : ''}`}>
          <span>
            Your seats are held for{' '}
            <strong role="timer" aria-label={`${formatCountdown(remaining)} left`}>
              {formatCountdown(remaining)}
            </strong>
          </span>
          <span className="hint">Pay before the timer runs out, or the seats go back on sale.</span>
        </div>
      )}

      <div className="booking-view">
        <div className="booking-view-header">
          <div>
            <span className="hint">Booking reference</span>
            <p className="booking-view-reference">{booking.reference}</p>
          </div>
        </div>
        <BookingDetails booking={booking} />

        {!timeUp && (
          <>
            {problem && (
              <p className="notice notice-error" role="alert">
                {problem}
              </p>
            )}
            <p className="hint">Test mode: no card is needed and no real payment is taken.</p>
            <div className="button-row payment-buttons">
              <button type="button" className="link-button" onClick={release} disabled={paying || releasing}>
                {releasing ? 'Releasing…' : 'Cancel and release seats'}
              </button>
              <button type="button" className="primary-button" onClick={pay} disabled={paying || releasing}>
                {paying ? 'Paying…' : `Pay ${formatPrice(booking.totalPrice)}`}
              </button>
            </div>
          </>
        )}
      </div>
    </section>
  )
}

function holdLengthMs(booking: Booking): number {
  if (!booking.holdExpiresAt) return 0
  return Date.parse(booking.holdExpiresAt) - Date.parse(booking.createdAt)
}
