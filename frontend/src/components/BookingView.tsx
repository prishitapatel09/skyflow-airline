import { useRef, useState } from 'react'
import { ApiError, messageOf } from '../api/client'
import type { Booking } from '../api/types'
import { formatDateTime } from '../format'
import { BookingDetails, StatusBadge } from './BookingDetails'

type Props = {
  booking: Booking
  /** Ask the server to cancel this booking (by last name, or through the login). */
  cancel: () => Promise<Booking>
  /** Load this booking again, to show the real state after a 409. */
  reload: () => Promise<Booking>
  onChanged: (booking: Booking) => void
  backLabel: string
  onBack: () => void
}

/**
 * One booking, with the cancel button and its "are you sure?" step.
 * Used by Manage booking (reference + last name) and My bookings (logged in):
 * the page decides HOW to cancel, this component handles the clicking and messages.
 */
export function BookingView({ booking, cancel, reload, onChanged, backLabel, onBack }: Props) {
  const [confirming, setConfirming] = useState(false)
  const [cancelling, setCancelling] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)
  const [justCancelled, setJustCancelled] = useState(false)
  const cancellingNow = useRef(false)
  // Read the clock once, when this booking is shown (not on every re-render)
  const [shownAt] = useState(() => Date.now())

  // The button is only offered when cancelling makes sense. The server checks
  // these rules again (and answers 409), because the client can't be trusted.
  const hasDeparted = new Date(booking.flight.departureTime).getTime() <= shownAt
  const canCancel = (booking.status === 'CONFIRMED' || booking.status === 'HELD') && !hasDeparted

  async function confirmCancel() {
    if (cancellingNow.current) return // double click: only one cancel request
    cancellingNow.current = true
    setCancelling(true)
    setProblem(null)
    try {
      // "Pessimistic" update: wait for the server, then show ITS answer
      // (status + cancel time), instead of flipping the badge ourselves first.
      onChanged(await cancel())
      setJustCancelled(true)
    } catch (error) {
      setProblem(messageOf(error))
      if (error instanceof ApiError && error.status === 409) {
        // The server says it can't be cancelled (e.g. already cancelled elsewhere):
        // reload the booking so the page shows the real, current state.
        try {
          onChanged(await reload())
        } catch {
          // keep showing what we have; the message above already explains
        }
      }
    } finally {
      cancellingNow.current = false
      setCancelling(false)
      setConfirming(false)
    }
  }

  return (
    <section className="manage-page" aria-labelledby="booking-view-title">
      <button type="button" className="link-button" onClick={onBack}>
        {backLabel}
      </button>

      <div className="booking-view">
        <div className="booking-view-header">
          <div>
            <span className="hint">Booking reference</span>
            <h2 id="booking-view-title" className="booking-view-reference">
              {booking.reference}
            </h2>
          </div>
          <StatusBadge status={booking.status} />
        </div>

        <div aria-live="polite">
          {justCancelled && (
            <p className="notice notice-info">
              Your booking is cancelled and the seats have been released.
            </p>
          )}
          {problem && (
            <p className="notice notice-error" role="alert">
              {problem}
            </p>
          )}
        </div>

        {booking.status === 'HELD' && booking.holdExpiresAt && (
          <p className="hint">
            Waiting for payment. If it isn’t paid by {formatDateTime(booking.holdExpiresAt)}, the seats are
            released.
          </p>
        )}
        {booking.status === 'EXPIRED' && (
          <p className="hint">This booking wasn’t paid in time, so its seats were released.</p>
        )}

        <BookingDetails booking={booking} />

        {canCancel && !confirming && (
          <button type="button" className="danger-button" onClick={() => setConfirming(true)}>
            Cancel booking
          </button>
        )}

        {canCancel && confirming && (
          <div className="cancel-confirm" role="alertdialog" aria-labelledby="cancel-confirm-text">
            <p id="cancel-confirm-text">
              <strong>Cancel booking {booking.reference}?</strong> This can’t be undone, and the seats go back on
              sale right away.
            </p>
            <div className="button-row">
              <button type="button" className="secondary-button" onClick={() => setConfirming(false)} disabled={cancelling}>
                Keep booking
              </button>
              <button type="button" className="danger-button" onClick={confirmCancel} disabled={cancelling}>
                {cancelling ? 'Cancelling…' : 'Yes, cancel'}
              </button>
            </div>
          </div>
        )}

        {booking.status === 'CONFIRMED' && hasDeparted && (
          <p className="hint">This flight has already departed, so the booking can’t be cancelled.</p>
        )}
      </div>
    </section>
  )
}
