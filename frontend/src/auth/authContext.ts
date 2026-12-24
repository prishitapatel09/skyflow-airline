import { createContext, useContext } from 'react'
import type { User } from '../api/types'

/**
 * Who is using the app right now. Every page can read it with useAuth().
 *
 * The app can't look inside the login cookie (HttpOnly), so on startup it asks
 * the server "who am I?" (GET /api/auth/me). Until the answer arrives: 'checking'.
 */
export type AuthState =
  | { status: 'checking' }
  | { status: 'guest'; reason?: SignOutReason }
  | { status: 'signed-in'; user: User }

/** Why someone stopped being logged in, so pages can react the right way. */
export type SignOutReason = 'logged-out' | 'expired'

export type Auth = {
  state: AuthState
  /** Shortcut: the logged-in user, or null. */
  user: User | null
  /** Call after a successful log in / sign up. */
  signedIn: (user: User) => void
  /** Call after logging out, or when the server says the login has expired (401). */
  signedOut: (reason: SignOutReason) => void
}

// Without an <AuthProvider> around it (e.g. in a page's own tests), everyone is a guest.
const guest: Auth = { state: { status: 'guest' }, user: null, signedIn: () => {}, signedOut: () => {} }

export const AuthContext = createContext<Auth>(guest)

export function useAuth(): Auth {
  return useContext(AuthContext)
}
