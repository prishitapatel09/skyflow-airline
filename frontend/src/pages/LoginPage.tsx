import { useRef, useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation, useSearchParams } from 'react-router'
import { messageOf } from '../api/client'
import { login } from '../api/skyflow'
import { useAuth } from '../auth/authContext'
import { safeNext, withNext } from '../auth/safeNext'
import { TextField } from '../components/PassengerFields'
import { usePageTitle } from '../usePageTitle'
import type { FieldErrors } from '../validation'

/** /login?next=/my-bookings: log in, then go back to where you were heading. */
export function LoginPage() {
  usePageTitle('Log in')
  const [params] = useSearchParams()
  const next = safeNext(params.get('next'))
  const location = useLocation()
  const expired = isExpiredState(location.state)
  const { state, signedIn } = useAuth()

  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [problem, setProblem] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const submittingNow = useRef(false)

  // Logged in (just now, or already): on to the next page. replace = Back won't return to this form.
  if (state.status === 'signed-in') return <Navigate to={next} replace />

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submittingNow.current) return
    const errors: FieldErrors = {}
    if (!email.trim()) errors.email = 'Enter your email.'
    if (!password) errors.password = 'Enter your password.'
    setFieldErrors(errors)
    setProblem(null)
    if (Object.keys(errors).length > 0) return

    submittingNow.current = true
    setSubmitting(true)
    try {
      signedIn(await login({ email: email.trim(), password }))
    } catch (error) {
      // 401 "Email or password is incorrect" or 429 "Too many failed logins..."
      setProblem(messageOf(error))
      setPassword('')
    } finally {
      submittingNow.current = false
      setSubmitting(false)
    }
  }

  return (
    <section className="auth-page" aria-labelledby="login-title">
      <h2 id="login-title" className="page-title">
        Log in
      </h2>
      <p className="hint">See all your bookings in one place.</p>

      {expired && (
        <p className="notice notice-info" role="status">
          Your login has expired. Please log in again.
        </p>
      )}

      <form className="auth-form" onSubmit={handleSubmit} noValidate>
        <TextField label="Email" type="email" value={email} error={fieldErrors.email} onChange={setEmail} autoComplete="email" />
        <TextField
          label="Password"
          type="password"
          value={password}
          error={fieldErrors.password}
          onChange={setPassword}
          autoComplete="current-password"
        />

        {problem && (
          <p className="notice notice-error" role="alert">
            {problem}
          </p>
        )}

        <button type="submit" className="primary-button" disabled={submitting}>
          {submitting ? 'Logging in…' : 'Log in'}
        </button>
      </form>

      <p className="auth-switch">
        New to Skyflow? <Link to={withNext('/signup', next)}>Create an account</Link>
      </p>
    </section>
  )
}

function isExpiredState(state: unknown): boolean {
  return typeof state === 'object' && state !== null && 'expired' in state && state.expired === true
}
