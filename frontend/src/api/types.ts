// The shapes of the JSON our Spring Boot API sends and receives.
// Each type mirrors a Java DTO record in the backend (named in the comments).
// If a backend DTO changes, update the matching type here too.

// ---- Airports & flights ----

/** AirportResponse.java: GET /api/airports */
export type Airport = {
  code: string // "BOS"
  name: string
  city: string
  country: string
  timeZone: string // "America/New_York"
}

/** FlightResponse.AirportSummary: the short airport info inside a flight */
export type AirportSummary = {
  code: string
  city: string
}

/** FlightResponse.java: GET /api/flights?from=&to=&date= */
export type Flight = {
  id: number
  flightNumber: string // "SF101"
  origin: AirportSummary
  destination: AirportSummary
  departureTime: string // ISO time in the origin's local zone, e.g. "2027-01-10T08:00:00-05:00"
  arrivalTime: string // ISO time in the destination's local zone
  durationMinutes: number
  price: number // per passenger, in USD
  availableSeats: number
}

// ---- Bookings ----

/**
 * BookingStatus.java
 * HELD: seats taken, waiting for payment until holdExpiresAt
 * EXPIRED: not paid in time, seats given back
 */
export type BookingStatus = 'HELD' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED'

/** PassengerRequest.java: one passenger when creating a booking */
export type PassengerRequest = {
  firstName: string
  lastName: string
  dateOfBirth: string // "YYYY-MM-DD"
}

/** CreateBookingRequest.java: body of POST /api/bookings */
export type CreateBookingRequest = {
  flightId: number
  contactEmail: string
  passengers: PassengerRequest[]
}

/** BookingResponse.FlightSummary */
export type BookingFlight = {
  flightNumber: string
  origin: AirportSummary
  destination: AirportSummary
  departureTime: string
  arrivalTime: string
}

/** BookingResponse.java: what create / view / cancel return */
export type Booking = {
  reference: string // 6 characters, e.g. "K7Q2MX"
  status: BookingStatus
  flight: BookingFlight
  passengers: { firstName: string; lastName: string }[] // no dates of birth (privacy)
  passengerCount: number
  totalPrice: number
  contactEmail: string // masked, e.g. "p***@example.com"
  createdAt: string // ISO instant (UTC)
  cancelledAt: string | null // null unless cancelled
  holdExpiresAt: string | null // only while HELD: the payment deadline (ISO instant, UTC)
  paidAt: string | null // when Stripe told us the payment succeeded
  refundedAt: string | null // when we refunded it (cancelled after paying, or paid too late)
}

/** PaymentStartResponse.java: what Stripe's card form needs to take this booking's payment */
export type PaymentStart = {
  clientSecret: string // lets the browser pay THIS PaymentIntent, and nothing else
  publishableKey: string // Stripe's public key (safe to show; the secret key stays on the server)
  amountInCents: number
  currency: string
}

// ---- Accounts ----

/** UserResponse.java: who is logged in (never the password or its hash) */
export type User = {
  id: number
  name: string
  email: string
}

/** RegisterRequest.java: body of POST /api/auth/register */
export type RegisterRequest = {
  name: string
  email: string
  password: string
}

/** LoginRequest.java: body of POST /api/auth/login */
export type LoginRequest = {
  email: string
  password: string
}

// ---- Health & errors ----

/** HealthController.HealthResponse: GET /api/health */
export type Health = {
  status: string // "UP"
  service: string
}

/**
 * The error body the backend sends for every failure (Problem Details, RFC 9457).
 * "errors" only appears on 400s from validation: field name -> message.
 */
export type ProblemDetail = {
  title?: string
  status?: number
  detail?: string
  errors?: Record<string, string>
}
