import type { Flight } from '../api/types'
import { FlightCard } from './FlightCard'

type Props = {
  flights: Flight[]
  onSelect: (flight: Flight) => void
}

/** The list of result cards (flights come back from the API already sorted by departure). */
export function FlightList({ flights, onSelect }: Props) {
  return (
    <ul className="flight-list">
      {flights.map((flight) => (
        <FlightCard key={flight.id} flight={flight} onSelect={onSelect} />
      ))}
    </ul>
  )
}
