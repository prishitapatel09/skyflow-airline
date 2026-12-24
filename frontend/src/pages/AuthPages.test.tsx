import { screen, waitFor, within } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import {
  cancelMyBooking,
  getAirports,
  getFlight,
  getHealth,
  getMe,
  getMyBookings,
  login,
  logout,
  register,
} from '../api/skyflow'
import { ada, airports, cancelledBooking, confirmedBooking, sf101 } from '../test/fixtures'
import { currentUrl, renderApp } from '../test/render'

vi.mock('../api/skyflow')

const notLoggedIn = () => new ApiError(401, 'Please log in to continue')

beforeEach(() => {
  vi.mocked(getHealth).mockResolvedValue({ status: 'UP', service: 'skyflow-api' })
  vi.mocked(getAirports).mockResolvedValue(airports)
  vi.mocked(getMe).mockRejectedValue(notLoggedIn()) // a guest, unless a test says otherwise
})

function loggedInAsAda() {
  vi.mocked(getMe).mockResolvedValue(ada)
}

describe('header', () => {
  it('offers Log in and Sign up to guests', async () => {
    renderApp('/manage')
    expect(await screen.findByRole('link', { name: 'Log in' })).toHaveAttribute('href', '/login?next=%2Fmanage')
    expect(screen.getByRole('link', { name: 'Sign up' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'My bookings' })).not.toBeInTheDocument()
  })

  it('greets a logged-in user and shows My bookings', async () => {
    loggedInAsAda()
    renderApp('/')
    expect(await screen.findByText('Hi, Ada')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'My bookings' })).toHaveAttribute('href', '/my-bookings')
    expect(screen.queryByRole('link', { name: 'Log in' })).not.toBeInTheDocument()
  })

  it.each(['/manage', '/my-bookings'])('logs out on %s: tells the server, then goes home', async (page) => {
    loggedInAsAda()
    vi.mocked(getMyBookings).mockResolvedValue([])
    vi.mocked(logout).mockResolvedValue(undefined)
    const { user } = renderApp(page)

    await user.click(await screen.findByRole('button', { name: 'Log out' }))

    expect(logout).toHaveBeenCalledTimes(1)
    expect(await screen.findByRole('link', { name: 'Log in' })).toBeInTheDocument()
    await waitFor(() => expect(currentUrl()).toBe('/'))
  })
})

describe('log in', () => {
  it('logs in and goes on to the ?next= page', async () => {
    vi.mocked(login).mockResolvedValue(ada)
    vi.mocked(getMyBookings).mockResolvedValue([confirmedBooking])
    const { user } = renderApp('/login?next=%2Fmy-bookings')

    await user.type(await screen.findByLabelText('Email'), '  ada@example.com ')
    await user.type(screen.getByLabelText('Password'), 'correct-horse')
    await user.click(screen.getByRole('button', { name: 'Log in' }))

    expect(login).toHaveBeenCalledWith({ email: 'ada@example.com', password: 'correct-horse' })
    expect(await screen.findByRole('heading', { name: 'My bookings' })).toBeInTheDocument()
    expect(currentUrl()).toBe('/my-bookings')
    expect(screen.getByText('Hi, Ada')).toBeInTheDocument()
  })

  it('shows the server message and clears the password when the login is wrong', async () => {
    vi.mocked(login).mockRejectedValue(new ApiError(401, 'Email or password is incorrect'))
    const { user } = renderApp('/login')

    await user.type(await screen.findByLabelText('Email'), 'ada@example.com')
    await user.type(screen.getByLabelText('Password'), 'wrong-one')
    await user.click(screen.getByRole('button', { name: 'Log in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect')
    expect(screen.getByLabelText('Password')).toHaveValue('')
    expect(currentUrl()).toBe('/login')
  })

  it('never follows ?next= to another site', async () => {
    vi.mocked(login).mockResolvedValue(ada)
    const { user } = renderApp('/login?next=%2F%2Fevil.example')

    await user.type(await screen.findByLabelText('Email'), 'ada@example.com')
    await user.type(screen.getByLabelText('Password'), 'correct-horse')
    await user.click(screen.getByRole('button', { name: 'Log in' }))

    await waitFor(() => expect(currentUrl()).toBe('/'))
  })

  it('checks for empty fields without asking the server', async () => {
    const { user } = renderApp('/login')
    await user.click(await screen.findByRole('button', { name: 'Log in' }))

    expect(screen.getByLabelText('Email')).toHaveAccessibleDescription('Enter your email.')
    expect(screen.getByLabelText('Password')).toHaveAccessibleDescription('Enter your password.')
    expect(login).not.toHaveBeenCalled()
  })
})

describe('sign up', () => {
  it('checks the fields before sending', async () => {
    const { user } = renderApp('/signup')
    await user.type(await screen.findByLabelText('Name'), 'Ada')
    await user.type(screen.getByLabelText('Email'), 'not-an-email')
    await user.type(screen.getByLabelText(/^Password/), 'short')
    await user.click(screen.getByRole('button', { name: 'Create account' }))

    expect(screen.getByLabelText('Email')).toHaveAccessibleDescription('Enter an email like name@example.com.')
    expect(screen.getByLabelText(/^Password/)).toHaveAccessibleDescription('Use at least 8 characters.')
    expect(register).not.toHaveBeenCalled()
  })

  it('shows "already exists" under the email field', async () => {
    vi.mocked(register).mockRejectedValue(new ApiError(409, 'An account with this email already exists'))
    const { user } = renderApp('/signup')
    await user.type(await screen.findByLabelText('Name'), 'Ada Lovelace')
    await user.type(screen.getByLabelText('Email'), 'ada@example.com')
    await user.type(screen.getByLabelText(/^Password/), 'long-enough')
    await user.click(screen.getByRole('button', { name: 'Create account' }))

    expect(await screen.findByLabelText('Email')).toHaveAccessibleDescription(
      'An account with this email already exists',
    )
  })

  it('creates the account and logs in straight away', async () => {
    vi.mocked(register).mockResolvedValue(ada)
    const { user } = renderApp('/signup')
    await user.type(await screen.findByLabelText('Name'), ' Ada Lovelace ')
    await user.type(screen.getByLabelText('Email'), 'ada@example.com')
    await user.type(screen.getByLabelText(/^Password/), 'long-enough')
    await user.click(screen.getByRole('button', { name: 'Create account' }))

    expect(register).toHaveBeenCalledWith({ name: 'Ada Lovelace', email: 'ada@example.com', password: 'long-enough' })
    expect(await screen.findByText('Hi, Ada')).toBeInTheDocument()
    expect(currentUrl()).toBe('/')
  })
})

describe('my bookings', () => {
  it('sends guests to the login page', async () => {
    renderApp('/my-bookings')
    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument()
    expect(currentUrl()).toBe('/login?next=%2Fmy-bookings')
    expect(getMyBookings).not.toHaveBeenCalled()
  })

  it('explains the empty list', async () => {
    loggedInAsAda()
    vi.mocked(getMyBookings).mockResolvedValue([])
    renderApp('/my-bookings')
    const empty = (await screen.findByText(/No bookings yet/)).parentElement!
    expect(within(empty).getByRole('link', { name: 'Manage booking' })).toHaveAttribute('href', '/manage')
  })

  it('opens a booking and cancels it without asking for a last name', async () => {
    loggedInAsAda()
    vi.mocked(getMyBookings).mockResolvedValue([confirmedBooking])
    vi.mocked(cancelMyBooking).mockResolvedValue(cancelledBooking)
    const { user } = renderApp('/my-bookings')

    await user.click(await screen.findByRole('button', { name: 'View booking XS66RJ' }))
    await user.click(screen.getByRole('button', { name: 'Cancel booking' }))
    await user.click(screen.getByRole('button', { name: 'Yes, cancel' }))

    expect(cancelMyBooking).toHaveBeenCalledWith('XS66RJ')
    expect(await screen.findByText(/Your booking is cancelled/)).toBeInTheDocument()

    // Back in the list, the row shows the new status too
    await user.click(screen.getByRole('button', { name: '← Back to my bookings' }))
    const row = screen.getByRole('listitem')
    expect(within(row).getByText(/Cancelled/)).toBeInTheDocument()
  })

  it('asks to log in again when the login has expired', async () => {
    loggedInAsAda()
    vi.mocked(getMyBookings).mockRejectedValue(notLoggedIn())
    renderApp('/my-bookings')

    expect(await screen.findByText('Your login has expired. Please log in again.')).toBeInTheDocument()
    expect(currentUrl()).toBe('/login?next=%2Fmy-bookings')
    expect(screen.getByRole('link', { name: 'Log in' })).toBeInTheDocument() // header shows a guest again
  })
})

describe('booking while logged in', () => {
  it('fills in the account email and says the booking is saved to the account', async () => {
    loggedInAsAda()
    vi.mocked(getFlight).mockResolvedValue(sf101)
    renderApp('/book/6')

    // Wait for "who am I?" first: the booking form reads the email when it opens
    await screen.findByText('Hi, Ada')
    expect(await screen.findByLabelText('Email (for your confirmation)')).toHaveValue('ada@example.com')
    expect(screen.getByText(/saved to your account/)).toBeInTheDocument()
  })
})
