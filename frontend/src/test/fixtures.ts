// Sample data shaped exactly like the backend's JSON (same values as the seed data).
import type { Airport, Booking, Flight, PaymentStart, User } from '../api/types'

export const airports: Airport[] = [
  { code: 'BOS', name: 'Boston Logan International', city: 'Boston', country: 'USA', timeZone: 'America/New_York' },
  { code: 'LAX', name: 'Los Angeles International', city: 'Los Angeles', country: 'USA', timeZone: 'America/Los_Angeles' },
  { code: 'JFK', name: 'John F. Kennedy International', city: 'New York', country: 'USA', timeZone: 'America/New_York' },
]

export const sf101: Flight = {
  id: 6,
  flightNumber: 'SF101',
  origin: { code: 'BOS', city: 'Boston' },
  destination: { code: 'LAX', city: 'Los Angeles' },
  departureTime: '2027-01-10T08:00:00-05:00',
  arrivalTime: '2027-01-10T11:35:00-08:00',
  durationMinutes: 395,
  price: 289,
  availableSeats: 42,
}

export const sf103: Flight = {
  ...sf101,
  id: 7,
  flightNumber: 'SF103',
  departureTime: '2027-01-10T17:30:00-05:00',
  arrivalTime: '2027-01-10T21:05:00-08:00',
  price: 249,
  availableSeats: 3,
}

export const sf601SoldOut: Flight = {
  ...sf101,
  id: 1,
  flightNumber: 'SF601',
  destination: { code: 'JFK', city: 'New York' },
  departureTime: '2027-01-10T06:00:00-05:00',
  arrivalTime: '2027-01-10T07:20:00-05:00',
  durationMinutes: 80,
  price: 99,
  availableSeats: 0,
}

export const confirmedBooking: Booking = {
  reference: 'XS66RJ',
  status: 'CONFIRMED',
  flight: {
    flightNumber: 'SF101',
    origin: sf101.origin,
    destination: sf101.destination,
    departureTime: sf101.departureTime,
    arrivalTime: sf101.arrivalTime,
  },
  passengers: [{ firstName: 'Ada', lastName: 'Lovelace' }],
  passengerCount: 1,
  totalPrice: 289,
  contactEmail: 'a***@example.com',
  createdAt: '2026-12-23T18:00:00Z',
  cancelledAt: null,
  holdExpiresAt: null,
  paidAt: '2026-12-23T18:03:00Z',
  refundedAt: null,
}

/** What POST /api/bookings returns now: seats held for 10 minutes, waiting for payment. */
export const heldBooking: Booking = {
  ...confirmedBooking,
  status: 'HELD',
  holdExpiresAt: '2026-12-23T18:10:00Z',
  paidAt: null,
}

/** What POST /api/bookings/{ref}/payment returns: what Stripe's card form needs. */
export const paymentStart: PaymentStart = {
  clientSecret: 'pi_test_XS66RJ_secret_abc',
  publishableKey: 'pk_test_fake',
  amountInCents: 28900,
  currency: 'usd',
}

export const cancelledBooking: Booking = {
  ...confirmedBooking,
  status: 'CANCELLED',
  cancelledAt: '2026-12-23T19:00:00Z',
  paidAt: null,
}

/** A logged-in user (what GET /api/auth/me returns). */
export const ada: User = { id: 1, name: 'Ada Lovelace', email: 'ada@example.com' }

/** A promise the test resolves when it wants: lets us look at the page "while waiting". */
export function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}
