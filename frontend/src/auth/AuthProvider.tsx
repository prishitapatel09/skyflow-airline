import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { getMe } from '../api/skyflow'
import type { User } from '../api/types'
import { AuthContext, type Auth, type AuthState, type SignOutReason } from './authContext'

/**
 * Holds "who is logged in" for the whole app (React context = data any
 * component below can read, without passing it through every prop).
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: 'checking' })
  // Set once someone logs in or out, so a slow "who am I?" answer can't undo it
  const decided = useRef(false)

  useEffect(() => {
    let ignore = false
    getMe()
      .then((user) => {
        if (!ignore && !decided.current) setState({ status: 'signed-in', user })
      })
      .catch(() => {
        // 401 (no cookie, or it expired) or the server is down: carry on as a guest
        if (!ignore && !decided.current) setState({ status: 'guest' })
      })
    return () => {
      ignore = true
    }
  }, [])

  const auth = useMemo<Auth>(
    () => ({
      state,
      user: state.status === 'signed-in' ? state.user : null,
      signedIn: (user: User) => {
        decided.current = true
        setState({ status: 'signed-in', user })
      },
      signedOut: (reason: SignOutReason) => {
        decided.current = true
        setState({ status: 'guest', reason })
      },
    }),
    [state],
  )

  return <AuthContext value={auth}>{children}</AuthContext>
}
