import { useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../api/client'
import { createBooking } from '../api/skyflow'
import { useAuth } from '../auth/authContext'
import type { Booking, Flight } from '../api/types'
import { BookingConfirmation } from '../components/BookingConfirmation'
import { FlightSummary } from '../components/FlightSummary'
import { PaymentStep } from '../components/PaymentStep'
import { PassengerFields, TextField } from '../components/PassengerFields'
import { formatPrice } from '../format'
import { usePageTitle } from '../usePageTitle'
import { MAX_PASSENGERS, validateBooking, type FieldErrors, type PassengerFormValues } from '../validation'
import type { BookingLookup } from './ManageBookingPage'

type Props = {
  flight: Flight
  onBack: () => void
  /** From the confirmation: open Manage booking for the new booking. */
  onManage: (lookup: BookingLookup) => void
}

// Each passenger row gets its own id, used as the React key. (Using the position
// as the key would mix up rows when one in the middle is removed.)
type PassengerRow = PassengerFormValues & { id: number }

type FormProblem = { message: string; seatsGone?: boolean }

/**
 * 1. Passenger details -> createBooking(): the seats are HELD for 10 minutes
 * 2. Payment step (countdown + Stripe card form) -> CONFIRMED once Stripe tells the server
 * 3. Confirmation screen
 */
export function BookingPage({ flight, onBack, onManage }: Props) {
  const nextRowId = useRef(1)
  const [passengers, setPassengers] = useState<PassengerRow[]>([emptyPassenger(0)])
  const { user } = useAuth()
  // Logged in: start with the account's email (it can still be changed)
  const [contactEmail, setContactEmail] = useState(user?.email ?? '')
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [problem, setProblem] = useState<FormProblem | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [booking, setBooking] = useState<Booking | null>(null)
  usePageTitle(
    booking?.status === 'CONFIRMED'
      ? `Booking ${booking.reference} confirmed`
      : booking
        ? 'Complete your payment'
        : `Book ${flight.flightNumber}`,
  )

  // A ref changes instantly (state only changes on the next render), so it blocks
  // a fast double click from sending the booking twice.
  const submittingNow = useRef(false)

  const maxPassengers = Math.min(MAX_PASSENGERS, flight.availableSeats)
  const total = flight.price * passengers.length

  // ---- Immutable updates: always build a NEW array/object, never change the old one ----

  function addPassenger() {
    setPassengers((rows) => [...rows, emptyPassenger(nextRowId.current++)])
    setFieldErrors({}) // positions changed, so old "passengers[i]" errors no longer line up
  }

  function removePassenger(index: number) {
    setPassengers((rows) => rows.filter((_, i) => i !== index))
    setFieldErrors({})
  }

  function updatePassenger(index: number, field: keyof PassengerFormValues, value: string) {
    setPassengers((rows) => rows.map((row, i) => (i === index ? { ...row, [field]: value } : row)))
    clearError(`passengers[${index}].${field}`)
  }

  function clearError(key: string) {
    setFieldErrors((errors) => {
      if (!(key in errors)) return errors
      const { [key]: _removed, ...rest } = errors
      return rest
    })
  }

  // ---- Submit ----

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submittingNow.current) return // already sending: ignore the second click

    // 1. Browser checks (instant feedback)
    const errors = validateBooking(contactEmail, passengers)
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) {
      setProblem({ message: 'Please fix the highlighted fields.' })
      return
    }

    // 2. Send it. The backend checks everything again and reserves the seats.
    submittingNow.current = true
    setSubmitting(true)
    setProblem(null)
    try {
      const created = await createBooking({
        flightId: flight.id,
        contactEmail: contactEmail.trim(),
        passengers: passengers.map((p) => ({
          firstName: p.firstName.trim(),
          lastName: p.lastName.trim(),
          dateOfBirth: p.dateOfBirth,
        })),
      })
      setBooking(created)
      window.scrollTo(0, 0)
    } catch (error) {
      setProblem(problemFrom(error, setFieldErrors))
    } finally {
      submittingNow.current = false
      setSubmitting(false)
    }
  }

  if (booking && booking.status !== 'CONFIRMED') {
    return (
      <PaymentStep
        booking={booking}
        onPaid={(confirmed) => {
          setBooking(confirmed)
          window.scrollTo(0, 0)
        }}
        onBack={onBack}
      />
    )
  }

  if (booking) {
    return (
      <BookingConfirmation
        booking={booking}
        onDone={onBack}
        onManage={() => onManage({ reference: booking.reference, lastName: booking.passengers[0].lastName })}
      />
    )
  }

  return (
    <section className="booking-page" aria-labelledby="booking-title">
      <button type="button" className="link-button" onClick={onBack}>
        ← Back to results
      </button>

      <h2 id="booking-title" className="page-title">
        Book your flight
      </h2>
      <FlightSummary flight={flight} />

      <form className="booking-form" onSubmit={handleSubmit} noValidate>
        <h3>Passengers</h3>
        {passengers.map((passenger, index) => (
          <PassengerFields
            key={passenger.id}
            index={index}
            values={passenger}
            errors={fieldErrors}
            onChange={(field, value) => updatePassenger(index, field, value)}
            onRemove={passengers.length > 1 ? () => removePassenger(index) : undefined}
          />
        ))}

        <div className="add-passenger">
          <button
            type="button"
            className="secondary-button"
            onClick={addPassenger}
            disabled={passengers.length >= maxPassengers}
          >
            + Add passenger
          </button>
          {passengers.length >= maxPassengers && (
            <span className="hint">
              {maxPassengers < MAX_PASSENGERS
                ? `Only ${maxPassengers} ${maxPassengers === 1 ? 'seat' : 'seats'} left on this flight.`
                : `Up to ${MAX_PASSENGERS} passengers per booking.`}
            </span>
          )}
        </div>

        <h3>Contact</h3>
        <div className="contact-field">
          <TextField
            label="Email (for your confirmation)"
            type="email"
            value={contactEmail}
            error={fieldErrors.contactEmail}
            onChange={(value) => {
              setContactEmail(value)
              clearError('contactEmail')
            }}
            autoComplete="email"
          />
        </div>
        {user ? (
          <p className="hint account-note">This booking will be saved to your account (My bookings).</p>
        ) : (
          <p className="hint account-note">
            Booking as a guest. <Link to={`/login?next=${encodeURIComponent(`/book/${flight.id}`)}`}>Log in</Link>{' '}
            to keep your bookings in one place.
          </p>
        )}

        <div className="booking-total" aria-live="polite">
          <span>
            {passengers.length} {passengers.length === 1 ? 'passenger' : 'passengers'} ×{' '}
            {formatPrice(flight.price)}
          </span>
          <strong>Total {formatPrice(total)}</strong>
        </div>

        {problem && (
          <div className="notice notice-error booking-problem" role="alert">
            <span>{problem.message}</span>
            {problem.seatsGone && (
              <button type="button" className="secondary-button" onClick={onBack}>
                Back to results
              </button>
            )}
          </div>
        )}

        <button type="submit" className="primary-button confirm-button" disabled={submitting}>
          {submitting ? 'Holding seats…' : `Continue to payment · ${formatPrice(total)}`}
        </button>
      </form>
    </section>
  )
}

function emptyPassenger(id: number): PassengerRow {
  return { id, firstName: '', lastName: '', dateOfBirth: '' }
}

/** Turn a failed createBooking() into what the page should show. */
function problemFrom(error: unknown, showFieldErrors: (errors: FieldErrors) => void): FormProblem {
  if (!(error instanceof ApiError)) {
    return { message: 'Something went wrong. Please try again.' }
  }
  if (error.status === 409) {
    // The atomic seat update in the backend said no: not enough seats (anymore)
    return { message: `${error.message}. Someone may have just booked them.`, seatsGone: true }
  }
  if (error.status === 400 && Object.keys(error.fieldErrors).length > 0) {
    showFieldErrors(error.fieldErrors) // the server's checks: shown under the same inputs
    return { message: 'Please fix the highlighted fields.' }
  }
  return { message: error.message }
}
