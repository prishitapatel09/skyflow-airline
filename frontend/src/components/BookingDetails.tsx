import type { Booking } from '../api/types'
import { formatDateTime, formatPrice } from '../format'
import { FlightSummary } from './FlightSummary'

/** Flight + passengers + total + contact + dates. Used on the confirmation and manage-booking screens. */
export function BookingDetails({ booking }: { booking: Booking }) {
  return (
    <>
      <FlightSummary flight={booking.flight} />

      <dl className="booking-details">
        <dt>Passengers</dt>
        <dd>
          {/* index as key is fine here: this list never changes (two passengers can share a name) */}
          {booking.passengers.map((p, i) => (
            <span key={i} className="booking-passenger">
              {p.firstName} {p.lastName}
            </span>
          ))}
        </dd>
        <dt>Total</dt>
        <dd>{formatPrice(booking.totalPrice)}</dd>
        <dt>Contact email</dt>
        <dd>{booking.contactEmail}</dd>
        <dt>Booked</dt>
        <dd>{formatDateTime(booking.createdAt)}</dd>
        {booking.cancelledAt && (
          <>
            <dt>Cancelled</dt>
            <dd>{formatDateTime(booking.cancelledAt)}</dd>
          </>
        )}
      </dl>
    </>
  )
}

const STATUS_TEXT: Record<Booking['status'], string> = {
  HELD: '◷ Awaiting payment',
  CONFIRMED: '✓ Confirmed',
  CANCELLED: '✕ Cancelled',
  EXPIRED: '✕ Expired',
}

/** Coloured pill for the booking status. */
export function StatusBadge({ status }: { status: Booking['status'] }) {
  return <span className={`status-badge status-${status.toLowerCase()}`}>{STATUS_TEXT[status]}</span>
}
