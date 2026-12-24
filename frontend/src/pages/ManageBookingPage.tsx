import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useLocation } from 'react-router'
import { ApiError } from '../api/client'
import { cancelBooking, getBooking } from '../api/skyflow'
import type { Booking } from '../api/types'
import { BookingDetails, StatusBadge } from '../components/BookingDetails'
import { TextField } from '../components/PassengerFields'
import { usePageTitle } from '../usePageTitle'
import type { FieldErrors } from '../validation'

/** What it takes to find a booking: its reference and a passenger's last name. */
export type BookingLookup = { reference: string; lastName: string }

type LookupState =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'found'; booking: Booking; lastName: string }
  | { status: 'error'; message: string }

type Props = {
  /** Set when coming from the confirmation screen: look this booking up straight away. */
  initialLookup: BookingLookup | null
}

/** Find a booking by reference + last name, see it, and cancel it. */
/**
 * /manage. Coming from the confirmation screen, the reference + last name arrive
 * as router "state": kept in memory for this tab, never shown in the address bar.
 */
export function ManageRoute() {
  const location = useLocation()
  const lookup = lookupFrom(location.state)
  // key: every visit (e.g. clicking the tab again) starts a fresh page
  return <ManageBookingPage key={location.key} initialLookup={lookup} />
}

/** Router state can be anything (it survives refresh), so check its shape before trusting it. */
function lookupFrom(state: unknown): BookingLookup | null {
  if (typeof state !== 'object' || state === null || !('lookup' in state)) return null
  const lookup = state.lookup
  if (typeof lookup !== 'object' || lookup === null) return null
  if (!('reference' in lookup) || !('lastName' in lookup)) return null
  const { reference, lastName } = lookup
  return typeof reference === 'string' && typeof lastName === 'string' ? { reference, lastName } : null
}

export function ManageBookingPage({ initialLookup }: Props) {
  usePageTitle('Manage booking')
  const [reference, setReference] = useState(initialLookup?.reference ?? '')
  const [lastName, setLastName] = useState(initialLookup?.lastName ?? '')
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [state, setState] = useState<LookupState>(initialLookup ? { status: 'loading' } : { status: 'idle' })

  // Only the newest lookup may update the page (same idea as the search page).
  const latestLookup = useRef(0)

  function lookUp(lookup: BookingLookup) {
    setState({ status: 'loading' })
    void fetchBooking(lookup)
  }

  /** Ask the server, then show the answer (unless a newer lookup has started since). */
  async function fetchBooking(lookup: BookingLookup) {
    const lookupId = ++latestLookup.current
    try {
      const booking = await getBooking(lookup.reference, lookup.lastName)
      if (lookupId === latestLookup.current) setState({ status: 'found', booking, lastName: lookup.lastName })
    } catch (error) {
      if (lookupId === latestLookup.current) setState({ status: 'error', message: messageOf(error) })
    }
  }

  // Coming from the confirmation screen: the page already starts in 'loading',
  // so the effect only has to fetch.
  useEffect(() => {
    if (initialLookup) void fetchBooking(initialLookup)
  }, []) // eslint-disable-line react-hooks/exhaustive-deps -- run once, when the page opens

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    // Forgive small slips: " xs66rj " -> "XS66RJ"
    const cleanReference = reference.replace(/\s+/g, '').toUpperCase()
    const cleanLastName = lastName.trim()
    setReference(cleanReference)

    const errors: FieldErrors = {}
    if (!/^[A-Z0-9]{6}$/.test(cleanReference)) {
      errors.reference = 'A booking reference is 6 letters and numbers, like XS66RJ.'
    }
    if (!cleanLastName) errors.lastName = 'Enter the last name of any passenger on the booking.'
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) return

    lookUp({ reference: cleanReference, lastName: cleanLastName })
  }

  function startOver() {
    latestLookup.current++ // ignore anything still on its way
    setState({ status: 'idle' })
    setReference('')
    setLastName('')
  }

  if (state.status === 'found') {
    return (
      <BookingView
        booking={state.booking}
        lastName={state.lastName}
        onChanged={(booking) => setState({ ...state, booking })}
        onStartOver={startOver}
      />
    )
  }

  return (
    <section className="manage-page" aria-labelledby="manage-title">
      <h2 id="manage-title" className="page-title">
        Manage your booking
      </h2>
      <p className="hint">Enter your booking reference and the last name of any passenger on the booking.</p>

      <form className="lookup-form" onSubmit={handleSubmit} noValidate>
        <TextField
          label="Booking reference"
          value={reference}
          error={fieldErrors.reference}
          onChange={setReference}
          autoComplete="off"
        />
        <TextField
          label="Last name"
          value={lastName}
          error={fieldErrors.lastName}
          onChange={setLastName}
          autoComplete="family-name"
        />
        <button type="submit" className="primary-button lookup-button" disabled={state.status === 'loading'}>
          {state.status === 'loading' ? 'Finding…' : 'Find booking'}
        </button>
      </form>

      {state.status === 'error' && (
        <p className="notice notice-error lookup-problem" role="alert">
          {state.message}
        </p>
      )}
    </section>
  )
}

type BookingViewProps = {
  booking: Booking
  lastName: string
  onChanged: (booking: Booking) => void
  onStartOver: () => void
}

/** A found booking, with the cancel button and its "are you sure?" step. */
function BookingView({ booking, lastName, onChanged, onStartOver }: BookingViewProps) {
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
  const canCancel = booking.status === 'CONFIRMED' && !hasDeparted

  async function cancel() {
    if (cancellingNow.current) return // double click: only one cancel request
    cancellingNow.current = true
    setCancelling(true)
    setProblem(null)
    try {
      // "Pessimistic" update: wait for the server, then show ITS answer
      // (status + cancel time), instead of flipping the badge ourselves first.
      const updated = await cancelBooking(booking.reference, lastName)
      onChanged(updated)
      setJustCancelled(true)
    } catch (error) {
      setProblem(messageOf(error))
      if (error instanceof ApiError && error.status === 409) {
        // The server says it can't be cancelled (e.g. already cancelled elsewhere):
        // reload the booking so the page shows the real, current state.
        try {
          onChanged(await getBooking(booking.reference, lastName))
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
      <button type="button" className="link-button" onClick={onStartOver}>
        ← Find another booking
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
              <button type="button" className="danger-button" onClick={cancel} disabled={cancelling}>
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

function messageOf(error: unknown): string {
  return error instanceof ApiError ? error.message : 'Something went wrong. Please try again.'
}
