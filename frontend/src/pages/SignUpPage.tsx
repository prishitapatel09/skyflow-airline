import { useRef, useState, type FormEvent } from 'react'
import { Link, Navigate, useSearchParams } from 'react-router'
import { ApiError, messageOf } from '../api/client'
import { register } from '../api/skyflow'
import { useAuth } from '../auth/authContext'
import { safeNext, withNext } from '../auth/safeNext'
import { TextField } from '../components/PassengerFields'
import { usePageTitle } from '../usePageTitle'
import { isEmail, type FieldErrors } from '../validation'

const MIN_PASSWORD = 8
const MAX_PASSWORD = 72 // BCrypt only looks at the first 72 bytes, so the backend refuses longer ones

/** /signup: make an account. You're logged in straight away. */
export function SignUpPage() {
  usePageTitle('Create an account')
  const [params] = useSearchParams()
  const next = safeNext(params.get('next'))
  const { state, signedIn } = useAuth()

  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({})
  const [problem, setProblem] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const submittingNow = useRef(false)

  if (state.status === 'signed-in') return <Navigate to={next} replace />

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submittingNow.current) return
    const errors: FieldErrors = {}
    if (!name.trim()) errors.name = 'Enter your name.'
    else if (name.trim().length > 100) errors.name = 'Use at most 100 characters.'
    if (!isEmail(email)) errors.email = 'Enter an email like name@example.com.'
    if (password.length < MIN_PASSWORD) errors.password = `Use at least ${MIN_PASSWORD} characters.`
    else if (password.length > MAX_PASSWORD) errors.password = `Use at most ${MAX_PASSWORD} characters.`
    setFieldErrors(errors)
    setProblem(null)
    if (Object.keys(errors).length > 0) return

    submittingNow.current = true
    setSubmitting(true)
    try {
      signedIn(await register({ name: name.trim(), email: email.trim(), password }))
    } catch (error) {
      if (error instanceof ApiError && error.status === 409) {
        setFieldErrors({ email: error.message }) // "An account with this email already exists"
      } else if (error instanceof ApiError && Object.keys(error.fieldErrors).length > 0) {
        setFieldErrors(error.fieldErrors) // the server's checks, under the matching fields
      } else {
        setProblem(messageOf(error))
      }
    } finally {
      submittingNow.current = false
      setSubmitting(false)
    }
  }

  return (
    <section className="auth-page" aria-labelledby="signup-title">
      <h2 id="signup-title" className="page-title">
        Create an account
      </h2>
      <p className="hint">Bookings you make while logged in are saved to your account.</p>

      <form className="auth-form" onSubmit={handleSubmit} noValidate>
        <TextField label="Name" value={name} error={fieldErrors.name} onChange={setName} autoComplete="name" />
        <TextField label="Email" type="email" value={email} error={fieldErrors.email} onChange={setEmail} autoComplete="email" />
        <TextField
          label={`Password (at least ${MIN_PASSWORD} characters)`}
          type="password"
          value={password}
          error={fieldErrors.password}
          onChange={setPassword}
          autoComplete="new-password"
        />

        {problem && (
          <p className="notice notice-error" role="alert">
            {problem}
          </p>
        )}

        <button type="submit" className="primary-button" disabled={submitting}>
          {submitting ? 'Creating account…' : 'Create account'}
        </button>
      </form>

      <p className="auth-switch">
        Already have an account? <Link to={withNext('/login', next)}>Log in</Link>
      </p>
    </section>
  )
}
