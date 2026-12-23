import type { Flight } from '../api/types'
import { daysLater, formatDuration, formatPrice, formatTime } from '../format'

type Props = {
  flight: Flight
  onSelect: (flight: Flight) => void
}

const FEW_SEATS = 5 // show "Only N left!" at or below this

/** One flight in the results. It only displays what it's given (props) and reports clicks. */
export function FlightCard({ flight, onSelect }: Props) {
  const soldOut = flight.availableSeats === 0
  const extraDays = daysLater(flight.departureTime, flight.arrivalTime)

  return (
    <li className={`flight-card${soldOut ? ' flight-card-sold-out' : ''}`}>
      <div className="flight-route">
        <div className="flight-end">
          <strong className="flight-time">{formatTime(flight.departureTime)}</strong>
          <span className="flight-code">{flight.origin.code}</span>
        </div>

        <div className="flight-middle">
          <span className="flight-duration">{formatDuration(flight.durationMinutes)}</span>
          <span className="flight-line" aria-hidden="true" />
          <span className="flight-number">{flight.flightNumber} · Nonstop</span>
        </div>

        <div className="flight-end">
          <strong className="flight-time">
            {formatTime(flight.arrivalTime)}
            {extraDays > 0 && (
              <sup className="flight-next-day" title={`Arrives ${extraDays} day(s) later`}>
                +{extraDays}
              </sup>
            )}
          </strong>
          <span className="flight-code">{flight.destination.code}</span>
        </div>
      </div>

      <div className="flight-buy">
        <span className="flight-price">{formatPrice(flight.price)}</span>
        <span className="flight-price-note">per person</span>
        {soldOut ? (
          <span className="seats seats-none">Sold out</span>
        ) : flight.availableSeats <= FEW_SEATS ? (
          <span className="seats seats-few">Only {flight.availableSeats} left!</span>
        ) : null}
        <button
          type="button"
          className="primary-button"
          disabled={soldOut}
          onClick={() => onSelect(flight)}
          aria-label={`Select flight ${flight.flightNumber}`}
        >
          Select
        </button>
      </div>
    </li>
  )
}
