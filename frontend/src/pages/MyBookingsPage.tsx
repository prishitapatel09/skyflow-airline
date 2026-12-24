import { useEffect, useState } from 'react'
import { Link, Navigate } from 'react-router'
import { ApiError, messageOf } from '../api/client'
import { cancelMyBooking, getMyBookings } from '../api/skyflow'
import type { Booking } from '../api/types'
import { useAuth } from '../auth/authContext'
import { StatusBadge } from '../components/BookingDetails'
import { BookingView } from '../components/BookingView'
import { formatDate, formatPrice, formatTime } from '../format'
import { usePageTitle } from '../usePageTitle'

const LOGIN_PATH = '/login?next=%2Fmy-bookings'

/** /my-bookings: only for logged-in users. Guests are sent to the login page. */
export function MyBookingsPage() {
  usePageTitle('My bookings')
  const { state, signedOut } = useAuth()

  if (state.status === 'checking') return <p className="hint">Loading…</p>
  if (state.status === 'guest') {
    // The ONE place that decides where a guest goes from here
    // (two redirects at once would race, and the wrong one could win)
    if (state.reason === 'logged-out') return <Navigate to="/" replace />
    return <Navigate to={LOGIN_PATH} replace state={state.reason === 'expired' ? { expired: true } : undefined} />
  }
  // The server said 401: the key card expired, so forget the user here too
  return <MyBookings key={state.user.id} onLoginExpired={() => signedOut('expired')} />
}

type ListState =
  | { status: 'loading' }
  | { status: 'loaded'; bookings: Booking[] }
  | { status: 'error'; message: string }

function MyBookings({ onLoginExpired }: { onLoginExpired: () => void }) {
  const { user } = useAuth()
  const [list, setList] = useState<ListState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const [openReference, setOpenReference] = useState<string | null>(null)

  useEffect(() => {
    let ignore = false
    getMyBookings()
      .then((bookings) => {
        if (!ignore) setList({ status: 'loaded', bookings })
      })
      .catch((error: unknown) => {
        if (ignore) return
        if (error instanceof ApiError && error.status === 401) onLoginExpired()
        else setList({ status: 'error', message: messageOf(error) })
      })
    return () => {
      ignore = true
    }
  }, [attempt]) // eslint-disable-line react-hooks/exhaustive-deps -- reload only on "Try again"

  if (list.status === 'loading') return <p className="hint">Loading your bookings…</p>

  if (list.status === 'error') {
    return (
      <div className="notice notice-error" role="alert">
        <span>{list.message}</span>{' '}
        <button
          type="button"
          className="secondary-button"
          onClick={() => {
            setList({ status: 'loading' })
            setAttempt((n) => n + 1)
          }}
        >
          Try again
        </button>
      </div>
    )
  }

  const open = list.bookings.find((b) => b.reference === openReference)
  if (open) {
    const replace = (updated: Booking) =>
      setList({ status: 'loaded', bookings: list.bookings.map((b) => (b.reference === updated.reference ? updated : b)) })
    return (
      <BookingView
        key={open.reference}
        booking={open}
        cancel={() => cancelMyBooking(open.reference)}
        reload={async () => {
          const fresh = (await getMyBookings()).find((b) => b.reference === open.reference)
          if (!fresh) throw new Error('Booking not found')
          return fresh
        }}
        onChanged={replace}
        backLabel="← Back to my bookings"
        onBack={() => setOpenReference(null)}
      />
    )
  }

  return (
    <section className="my-bookings" aria-labelledby="my-bookings-title">
      <h2 id="my-bookings-title" className="page-title">
        My bookings
      </h2>
      <p className="hint">Signed in as {user?.email}.</p>

      {list.bookings.length === 0 ? (
        <div className="empty-bookings">
          <p>No bookings yet. Bookings you make while logged in show up here.</p>
          <p className="hint">
            Booked as a guest? Find it under <Link to="/manage">Manage booking</Link>.
          </p>
          <Link to="/" className="primary-button">
            Search flights
          </Link>
        </div>
      ) : (
        <ul className="my-bookings-list">
          {list.bookings.map((booking) => (
            <li key={booking.reference} className="my-booking">
              <div className="my-booking-main">
                <span className="my-booking-reference">{booking.reference}</span>
                <span className="my-booking-route">
                  {booking.flight.origin.city} → {booking.flight.destination.city}
                </span>
                <span className="hint">
                  {booking.flight.flightNumber} · {formatDate(booking.flight.departureTime)} ·{' '}
                  {formatTime(booking.flight.departureTime)} · {booking.passengerCount}{' '}
                  {booking.passengerCount === 1 ? 'passenger' : 'passengers'} · {formatPrice(booking.totalPrice)}
                </span>
              </div>
              <StatusBadge status={booking.status} />
              <button
                type="button"
                className="secondary-button"
                aria-label={`View booking ${booking.reference}`}
                onClick={() => setOpenReference(booking.reference)}
              >
                View
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
