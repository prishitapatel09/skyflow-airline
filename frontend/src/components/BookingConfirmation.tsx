import type { Booking } from '../api/types'
import { isDemo } from '../demo'
import { BookingDetails } from './BookingDetails'

type Props = {
  booking: Booking
  onDone: () => void
  onManage: () => void
}

/** Shown after a successful booking. Everything here comes from the backend's answer. */
export function BookingConfirmation({ booking, onDone, onManage }: Props) {
  return (
    <section className="confirmation" aria-labelledby="confirmation-title">
      <p className="confirmation-badge">✓ Booking confirmed</p>
      <h2 id="confirmation-title" className="confirmation-label">
        Your booking reference
      </h2>
      <p className="confirmation-reference">{booking.reference}</p>
      <p className="hint">
        Keep this reference and a passenger’s last name: you’ll need both to view or cancel your trip.
      </p>
      {isDemo() ? (
        <p className="hint">On a real airline you’d also get an email now. This demo doesn’t send any.</p>
      ) : (
        <p className="hint">
          We’re emailing your confirmation to <strong>{booking.contactEmail}</strong>.
        </p>
      )}

      <div className="confirmation-body">
        <BookingDetails booking={booking} />
      </div>

      <div className="button-row">
        <button type="button" className="secondary-button" onClick={onManage}>
          Manage this booking
        </button>
        <button type="button" className="primary-button" onClick={onDone}>
          Search more flights
        </button>
      </div>
    </section>
  )
}
