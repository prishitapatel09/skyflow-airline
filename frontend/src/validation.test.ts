import { beforeEach, describe, expect, it, vi } from 'vitest'
import { validateBooking, type PassengerFormValues } from './validation'

const ada: PassengerFormValues = { firstName: 'Ada', lastName: 'Lovelace', dateOfBirth: '1990-12-10' }

describe('validateBooking (browser-side checks)', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-12-24T12:00:00')) // "today" is fixed, so results never change
  })

  it('accepts a complete booking', () => {
    expect(validateBooking('ada@example.com', [ada])).toEqual({})
  })

  it('flags every empty field, using the same names as the backend', () => {
    const errors = validateBooking('', [{ firstName: ' ', lastName: '', dateOfBirth: '' }])
    expect(Object.keys(errors)).toEqual([
      'contactEmail',
      'passengers[0].firstName',
      'passengers[0].lastName',
      'passengers[0].dateOfBirth',
    ])
  })

  it('rejects an email without a proper domain', () => {
    expect(validateBooking('ada@example', [ada]).contactEmail).toBe('That doesn’t look like an email address.')
  })

  it('rejects a date of birth today or in the future', () => {
    const today = { ...ada, dateOfBirth: '2026-12-24' }
    const future = { ...ada, dateOfBirth: '2031-01-01' }
    expect(validateBooking('ada@example.com', [today])['passengers[0].dateOfBirth']).toBe(
      'Date of birth must be in the past.',
    )
    expect(validateBooking('ada@example.com', [future])['passengers[0].dateOfBirth']).toBeDefined()
  })

  it('points at the right passenger', () => {
    const errors = validateBooking('ada@example.com', [ada, { ...ada, lastName: '' }])
    expect(errors).toEqual({ 'passengers[1].lastName': 'Enter a last name.' })
  })

  it('rejects names longer than the database allows', () => {
    const longName = { ...ada, firstName: 'A'.repeat(61) }
    expect(validateBooking('ada@example.com', [longName])['passengers[0].firstName']).toBe(
      'Too long (max 60 letters).',
    )
  })
})
