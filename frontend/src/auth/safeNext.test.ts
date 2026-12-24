import { describe, expect, it } from 'vitest'
import { safeNext, withNext } from './safeNext'

describe('safeNext (where to go after logging in)', () => {
  it('allows paths on our own site', () => {
    expect(safeNext('/my-bookings')).toBe('/my-bookings')
    expect(safeNext('/?from=BOS&to=LAX&date=2027-01-10')).toBe('/?from=BOS&to=LAX&date=2027-01-10')
  })

  it('refuses other sites (open redirect)', () => {
    expect(safeNext('https://evil.example')).toBe('/')
    expect(safeNext('//evil.example')).toBe('/')
    expect(safeNext('/\\evil.example')).toBe('/')
    expect(safeNext('javascript:alert(1)')).toBe('/')
  })

  it('falls back when there is no next', () => {
    expect(safeNext(null)).toBe('/')
    expect(safeNext('', '/my-bookings')).toBe('/my-bookings')
  })
})

describe('withNext', () => {
  it('adds ?next= only when it is not the home page', () => {
    expect(withNext('/login', '/')).toBe('/login')
    expect(withNext('/login', '/my-bookings')).toBe('/login?next=%2Fmy-bookings')
  })
})
