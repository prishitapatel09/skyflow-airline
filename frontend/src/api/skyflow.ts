import { request } from './client'
import type { Airport, Booking, CreateBookingRequest, Flight, Health } from './types'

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

/** POST /api/bookings/{reference}/cancel: cancel a booking and give the seats back */
export function cancelBooking(reference: string, lastName: string): Promise<Booking> {
  return request<Booking>(`/api/bookings/${encodeURIComponent(reference)}/cancel`, {
    method: 'POST',
    body: { lastName },
  })
}
