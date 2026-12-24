import type { Booking } from '../api/types'
import { formatPrice } from '../format'
import { FlightSummary } from './FlightSummary'

type Props = {
  booking: Booking
  onDone: () => void
}

/** Shown after a successful booking. Everything here comes from the backend's answer. */
export function BookingConfirmation({ booking, onDone }: Props) {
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

      <FlightSummary flight={booking.flight} />

      <dl className="confirmation-details">
        <dt>Passengers</dt>
        <dd>
          {/* index as key is fine here: this list never changes (two passengers can share a name) */}
          {booking.passengers.map((p, i) => (
            <span key={i} className="confirmation-passenger">
              {p.firstName} {p.lastName}
            </span>
          ))}
        </dd>
        <dt>Total</dt>
        <dd>{formatPrice(booking.totalPrice)}</dd>
        <dt>Contact email</dt>
        <dd>{booking.contactEmail}</dd>
      </dl>

      <button type="button" className="primary-button" onClick={onDone}>
        Search more flights
      </button>
    </section>
  )
}
