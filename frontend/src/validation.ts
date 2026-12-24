import { todayIsoDate } from './format'

// Browser-side checks for the booking form. They give instant feedback,
// but they are NOT the real guard: the backend checks everything again,
// because anyone can skip this page and send requests directly.
//
// Error keys use the same names as the backend's validation errors
// ("contactEmail", "passengers[1].lastName"), so both kinds of error
// can be shown in the same place under the same input.

export const MAX_PASSENGERS = 9 // same limit as the backend
const MAX_NAME_LENGTH = 60

export type PassengerFormValues = {
  firstName: string
  lastName: string
  dateOfBirth: string // "YYYY-MM-DD" from <input type="date">, or "" if empty
}

export type FieldErrors = Record<string, string>

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

/** A light "looks like an email" check. The backend has the final say. */
export function isEmail(value: string): boolean {
  return EMAIL_PATTERN.test(value.trim())
}

export function validateBooking(contactEmail: string, passengers: PassengerFormValues[]): FieldErrors {
  const errors: FieldErrors = {}

  if (!contactEmail.trim()) {
    errors.contactEmail = 'Enter an email address.'
  } else if (!EMAIL_PATTERN.test(contactEmail.trim())) {
    errors.contactEmail = 'That doesn’t look like an email address.'
  }

  const today = todayIsoDate()
  passengers.forEach((passenger, i) => {
    const key = `passengers[${i}]`
    const firstName = passenger.firstName.trim()
    const lastName = passenger.lastName.trim()

    if (!firstName) errors[`${key}.firstName`] = 'Enter a first name.'
    else if (firstName.length > MAX_NAME_LENGTH) errors[`${key}.firstName`] = 'Too long (max 60 letters).'

    if (!lastName) errors[`${key}.lastName`] = 'Enter a last name.'
    else if (lastName.length > MAX_NAME_LENGTH) errors[`${key}.lastName`] = 'Too long (max 60 letters).'

    // "YYYY-MM-DD" strings compare correctly as text
    if (!passenger.dateOfBirth) errors[`${key}.dateOfBirth`] = 'Enter a date of birth.'
    else if (passenger.dateOfBirth >= today) errors[`${key}.dateOfBirth`] = 'Date of birth must be in the past.'
    else if (passenger.dateOfBirth < '1900-01-01') errors[`${key}.dateOfBirth`] = 'Check the year.'
  })

  return errors
}
