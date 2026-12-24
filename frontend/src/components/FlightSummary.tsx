import type { BookingFlight } from '../api/types'
import { daysLater, formatDate, formatTime } from '../format'

type Props = {
  // A search result (Flight) has all these fields too, so it can be passed in directly:
  // TypeScript checks the shape, not the name of the type ("structural typing").
  flight: BookingFlight
}

/** Compact "which flight is this" box, used on the booking and confirmation screens. */
export function FlightSummary({ flight }: Props) {
  const extraDays = daysLater(flight.departureTime, flight.arrivalTime)
  return (
    <div className="flight-summary">
      <div className="flight-summary-top">
        <strong>
          {flight.origin.city} → {flight.destination.city}
        </strong>
        <span>
          {flight.flightNumber} · {formatDate(flight.departureTime)}
        </span>
      </div>
      <div className="flight-summary-times">
        {formatTime(flight.departureTime)} {flight.origin.code} → {formatTime(flight.arrivalTime)}{' '}
        {flight.destination.code}
        {extraDays > 0 && <span className="flight-next-day"> (+{extraDays} day)</span>}
      </div>
    </div>
  )
}
