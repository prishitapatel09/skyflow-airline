import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, request } from './client'

/** Replace the browser's fetch with a fake that answers `status` + `body`. */
function fakeFetch(status: number, body?: unknown) {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(body === undefined ? null : JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  )
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

/** Run the request and return the ApiError it throws. */
async function errorFrom(promise: Promise<unknown>): Promise<ApiError> {
  try {
    await promise
  } catch (error) {
    if (error instanceof ApiError) return error
    throw error
  }
  throw new Error('expected the request to fail')
}

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('request()', () => {
  it('returns the JSON body on success', async () => {
    fakeFetch(200, { status: 'UP', service: 'skyflow-api' })
    await expect(request('/api/health')).resolves.toEqual({ status: 'UP', service: 'skyflow-api' })
  })

  it('sends a body as JSON with the right header', async () => {
    const fetchMock = fakeFetch(201, { reference: 'XS66RJ' })
    await request('/api/bookings', { method: 'POST', body: { flightId: 6 } })
    expect(fetchMock).toHaveBeenCalledWith('/api/bookings', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: '{"flightId":6}',
    })
  })

  it('turns a 409 Problem Details answer into an ApiError with its message', async () => {
    fakeFetch(409, { title: 'Conflict', status: 409, detail: 'Not enough seats left on flight SF103 for 2 passenger(s)' })
    const error = await errorFrom(request('/api/bookings', { method: 'POST', body: {} }))
    expect(error.status).toBe(409)
    expect(error.message).toBe('Not enough seats left on flight SF103 for 2 passenger(s)')
  })

  it('passes field errors from a 400 through, keyed like the form', async () => {
    fakeFetch(400, {
      status: 400,
      detail: 'Some fields are invalid',
      errors: { contactEmail: 'must be a well-formed email address' },
    })
    const error = await errorFrom(request('/api/bookings', { method: 'POST', body: {} }))
    expect(error.fieldErrors).toEqual({ contactEmail: 'must be a well-formed email address' })
  })

  it('says the server is unreachable when the proxy answers 502', async () => {
    fakeFetch(502) // what Vite's proxy sends when Spring Boot is down
    const error = await errorFrom(request('/api/flights'))
    expect(error.status).toBe(502)
    expect(error.message).toBe('Could not reach the Skyflow server. Please try again in a moment.')
  })

  it('shows our own server’s 503 message instead of "unreachable"', async () => {
    fakeFetch(503, { status: 503, detail: 'Payments are not set up yet.' })
    const error = await errorFrom(request('/api/bookings/XS66RJ/payment', { method: 'POST', body: {} }))
    expect(error.status).toBe(503)
    expect(error.message).toBe('Payments are not set up yet.')
  })

  it('says the server is unreachable when there is no answer at all', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))
    const error = await errorFrom(request('/api/flights'))
    expect(error.status).toBe(0)
    expect(error.message).toContain('Could not reach the Skyflow server')
  })

  it('gives a friendly message for a 500 without details', async () => {
    fakeFetch(500)
    const error = await errorFrom(request('/api/flights'))
    expect(error.message).toBe('Something went wrong on the server. Please try again.')
  })
})
