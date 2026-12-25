import { request } from './client'
import type {
  Airport,
  Booking,
  CreateBookingRequest,
  Flight,
  Health,
  LoginRequest,
  PaymentStart,
  RegisterRequest,
  User,
} from './types'

// One function per backend endpoint. Pages import these and never
// write URLs or fetch() themselves.

/** GET /api/health: is the backend alive? */
export function getHealth(): Promise<Health> {
  return request<Health>('/api/health')
}

/** GET /api/airports: every airport, sorted by city (for the search dropdowns) */
export function getAirports(): Promise<Airport[]> {
  return request<Airport[]>('/api/airports')
}

/** GET /api/flights: flights from one airport to another on a date ("YYYY-MM-DD") */
export function searchFlights(from: string, to: string, date: string): Promise<Flight[]> {
  const query = new URLSearchParams({ from, to, date })
  return request<Flight[]>(`/api/flights?${query}`)
}

/** GET /api/flights/{id}: one flight (so a shared /book/6 link can load it) */
export function getFlight(id: number): Promise<Flight> {
  return request<Flight>(`/api/flights/${id}`)
}

/** POST /api/bookings: book seats; fails with 409 if not enough seats are left */
export function createBooking(booking: CreateBookingRequest): Promise<Booking> {
  return request<Booking>('/api/bookings', { method: 'POST', body: booking })
}

/** GET /api/bookings/{reference}?lastName=: look up a booking (the last name proves it's yours) */
export function getBooking(reference: string, lastName: string): Promise<Booking> {
  const query = new URLSearchParams({ lastName })
  return request<Booking>(`/api/bookings/${encodeURIComponent(reference)}?${query}`)
}

/**
 * POST /api/bookings/{reference}/payment: get ready to pay a HELD booking with Stripe.
 * Asking again gives the SAME payment back (so a refresh never charges twice).
 * 409 if the hold has expired; 503 if Stripe keys aren't set up on the server.
 * This does NOT confirm the booking: Stripe's webhook to the server does that.
 */
export function startPayment(reference: string, lastName: string): Promise<PaymentStart> {
  return request<PaymentStart>(`/api/bookings/${encodeURIComponent(reference)}/payment`, {
    method: 'POST',
    body: { lastName },
  })
}

/** POST /api/bookings/{reference}/cancel: cancel a booking and give the seats back */
export function cancelBooking(reference: string, lastName: string): Promise<Booking> {
  return request<Booking>(`/api/bookings/${encodeURIComponent(reference)}/cancel`, {
    method: 'POST',
    body: { lastName },
  })
}

// ---- Accounts ----
// The login "key card" (a JWT) travels in an HttpOnly cookie. The browser stores it
// and sends it back by itself; our JavaScript never sees it (that's the point).

/** POST /api/auth/register: make an account and log in (sets the cookie) */
export function register(details: RegisterRequest): Promise<User> {
  return request<User>('/api/auth/register', { method: 'POST', body: details })
}

/** POST /api/auth/login: 401 if the email or password is wrong, 429 after too many tries */
export function login(details: LoginRequest): Promise<User> {
  return request<User>('/api/auth/login', { method: 'POST', body: details })
}

/** POST /api/auth/logout: the server tells the browser to delete the cookie */
export function logout(): Promise<void> {
  return request<void>('/api/auth/logout', { method: 'POST' })
}

/** GET /api/auth/me: who am I? 401 if not logged in (or the login expired) */
export function getMe(): Promise<User> {
  return request<User>('/api/auth/me')
}

/** GET /api/me/bookings: bookings made while logged in, newest first */
export function getMyBookings(): Promise<Booking[]> {
  return request<Booking[]>('/api/me/bookings')
}

/** POST /api/me/bookings/{reference}/cancel: no last name needed, the login proves it's yours */
export function cancelMyBooking(reference: string): Promise<Booking> {
  return request<Booking>(`/api/me/bookings/${encodeURIComponent(reference)}/cancel`, { method: 'POST' })
}
