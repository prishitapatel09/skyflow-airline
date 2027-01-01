import { Elements, PaymentElement, useElements, useStripe } from '@stripe/react-stripe-js'
import { loadStripe, type Stripe } from '@stripe/stripe-js'
import { type FormEvent, useEffect, useRef, useState } from 'react'
import { ApiError, messageOf } from '../api/client'
import { cancelBooking, getBooking, startPayment } from '../api/skyflow'
import type { Booking } from '../api/types'
import { formatCountdown, formatPrice } from '../format'
import { BookingDetails } from './BookingDetails'

type Props = {
  /** A HELD booking, just created: its seats are ours until the deadline. */
  booking: Booking
  onPaid: (confirmed: Booking) => void
  /** Leave (after the hold expired or was given up): back to the search results. */
  onBack: () => void
}

/** Getting Stripe's card form ready. */
type Checkout =
  | { kind: 'loading' }
  | { kind: 'ready'; stripe: Promise<Stripe | null>; clientSecret: string }
  | { kind: 'unavailable'; message: string }

/**
 * Where the payment is:
 * - entering: the card form is shown
 * - submitting: Stripe is charging the card (maybe asking for 3-D Secure)
 * - confirming: Stripe said yes; waiting for OUR server to hear it from Stripe's webhook
 * - refunded: the money arrived too late (hold gone), so the server refunded it
 * - slow: the webhook is taking unusually long
 */
type Stage = 'entering' | 'submitting' | 'confirming' | 'refunded' | 'slow'

const POLL_EVERY_MS = 1000
const POLL_ATTEMPTS = 20

// loadStripe downloads Stripe's script: do it once per key, not on every render
const stripeByKey = new Map<string, Promise<Stripe | null>>()
function stripeFor(publishableKey: string): Promise<Stripe | null> {
  let stripe = stripeByKey.get(publishableKey)
  if (!stripe) {
    stripe = loadStripe(publishableKey)
    stripeByKey.set(publishableKey, stripe)
  }
  return stripe
}

/**
 * Step 2 of booking: the seats are held, pay before the timer runs out.
 *
 * 1. Ask OUR server to start the payment (it creates a Stripe PaymentIntent for the right price)
 * 2. Stripe's card form (an iframe from Stripe): the card number never touches our code or server
 * 3. stripe.confirmPayment charges the card
 * 4. Wait until our server says CONFIRMED. Only Stripe's signed webhook can make it so;
 *    the browser saying "I paid" proves nothing.
 *
 * The countdown is only a guide. The SERVER decides whether the hold is still valid.
 */
export function PaymentStep({ booking, onPaid, onBack }: Props) {
  // Count down from how long the SERVER gave us (deadline - creation time, both server clock),
  // starting now. Comparing the server's deadline with this computer's clock would be off
  // if the user's clock is wrong.
  const [deadline] = useState(() => Date.now() + holdLengthMs(booking))
  const [now, setNow] = useState(() => Date.now())
  const [checkout, setCheckout] = useState<Checkout>({ kind: 'loading' })
  const [stage, setStage] = useState<Stage>('entering')
  const [releasing, setReleasing] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)
  const [expired, setExpired] = useState(false) // the server said so (409)
  const busy = useRef(false)
  // The latest onPaid, without restarting the polling whenever the page re-renders
  const onPaidRef = useRef(onPaid)
  useEffect(() => {
    onPaidRef.current = onPaid
  })

  const remaining = deadline - now
  // Once the card is being charged, the timer no longer decides anything: the server does
  const timeUp = stage === 'entering' && (expired || remaining <= 0)
  const lastName = booking.passengers[0].lastName
  const reference = booking.reference

  // Tick once a second until time is up
  useEffect(() => {
    if (timeUp) return
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [timeUp])

  // 1. Start the payment as soon as the step opens
  useEffect(() => {
    let ignore = false
    startPayment(reference, lastName).then(
      (payment) => {
        if (!ignore) {
          setCheckout({ kind: 'ready', stripe: stripeFor(payment.publishableKey), clientSecret: payment.clientSecret })
        }
      },
      (error: unknown) => {
        if (ignore) return
        if (error instanceof ApiError && error.status === 409) {
          setProblem(error.message)
          setExpired(true)
        } else {
          setCheckout({ kind: 'unavailable', message: messageOf(error) })
        }
      },
    )
    return () => {
      ignore = true
    }
  }, [reference, lastName])

  // 4. Card charged: ask our server every second until the webhook has confirmed the booking
  useEffect(() => {
    if (stage !== 'confirming') return
    let ignore = false
    let timer: ReturnType<typeof setTimeout> | undefined

    async function check(attempt: number) {
      try {
        const latest = await getBooking(reference, lastName)
        if (ignore) return
        if (latest.status === 'CONFIRMED') return onPaidRef.current(latest)
        if (latest.refundedAt) return setStage('refunded')
      } catch {
        // a blip (network, server restart): just try again
      }
      if (ignore) return
      if (attempt + 1 >= POLL_ATTEMPTS) return setStage('slow')
      timer = setTimeout(() => void check(attempt + 1), POLL_EVERY_MS)
    }

    void check(0) // the webhook is often there already
    return () => {
      ignore = true
      clearTimeout(timer)
    }
  }, [stage, reference, lastName])

  async function release() {
    if (busy.current) return
    busy.current = true
    setReleasing(true)
    setProblem(null)
    try {
      await cancelBooking(reference, lastName) // the seats go back on sale right away
      onBack()
    } catch (error) {
      setProblem(messageOf(error))
      busy.current = false
      setReleasing(false)
    }
  }

  const paying = stage !== 'entering'

  return (
    <section className="payment-step" aria-labelledby="payment-title">
      <h2 id="payment-title" className="page-title">
        Complete your payment
      </h2>

      {timeUp ? (
        <div className="notice notice-error hold-expired" role="alert">
          <span>{problem ?? 'Time’s up: your hold expired and the seats were released.'}</span>
          <button type="button" className="secondary-button" onClick={onBack}>
            Back to results
          </button>
        </div>
      ) : stage === 'entering' || stage === 'submitting' ? (
        <div className={`hold-banner${remaining <= 60_000 ? ' hold-banner-urgent' : ''}`}>
          <span>
            Your seats are held for{' '}
            <strong role="timer" aria-label={`${formatCountdown(Math.max(remaining, 0))} left`}>
              {formatCountdown(Math.max(remaining, 0))}
            </strong>
          </span>
          <span className="hint">Pay before the timer runs out, or the seats go back on sale.</span>
        </div>
      ) : null}

      <div className="booking-view">
        <div className="booking-view-header">
          <div>
            <span className="hint">Booking reference</span>
            <p className="booking-view-reference">{reference}</p>
          </div>
        </div>
        <BookingDetails booking={booking} />

        {!timeUp && stage === 'confirming' && (
          <p className="notice notice-info payment-waiting" role="status">
            Payment received. Confirming your booking…
          </p>
        )}
        {stage === 'refunded' && (
          <div className="notice notice-error hold-expired" role="alert">
            <span>
              Your payment arrived after the hold ended and the seats were released, so we refunded it in full.
              Please book again.
            </span>
            <button type="button" className="secondary-button" onClick={onBack}>
              Back to results
            </button>
          </div>
        )}
        {stage === 'slow' && (
          <p className="notice notice-info" role="status">
            Your payment went through, but confirming booking {reference} is taking longer than usual. Look it up in
            Manage booking in a minute; if it can’t be confirmed, you’ll be refunded automatically.
          </p>
        )}

        {!timeUp && !paying && problem && (
          <p className="notice notice-error" role="alert">
            {problem}
          </p>
        )}

        {!timeUp && (stage === 'entering' || stage === 'submitting') && (
          <>
            {checkout.kind === 'loading' && <p className="hint">Loading the secure card form…</p>}
            {checkout.kind === 'unavailable' && (
              <p className="notice notice-error" role="alert">
                {checkout.message}
              </p>
            )}
            {checkout.kind === 'ready' && (
              <Elements stripe={checkout.stripe} options={{ clientSecret: checkout.clientSecret, appearance }}>
                <CardForm
                  amount={booking.totalPrice}
                  releasing={releasing}
                  onRelease={release}
                  onSubmitting={() => {
                    setProblem(null)
                    setStage('submitting')
                  }}
                  onDeclined={(message) => {
                    setProblem(message)
                    setStage('entering')
                  }}
                  onCharged={() => setStage('confirming')}
                />
              </Elements>
            )}
            {checkout.kind !== 'ready' && (
              <div className="button-row payment-buttons">
                <button type="button" className="link-button" onClick={release} disabled={releasing}>
                  {releasing ? 'Releasing…' : 'Cancel and release seats'}
                </button>
              </div>
            )}
          </>
        )}
      </div>
    </section>
  )
}

type CardFormProps = {
  amount: number
  releasing: boolean
  onRelease: () => void
  onSubmitting: () => void
  onDeclined: (message: string) => void
  onCharged: () => void
}

/** Stripe's card form + Pay. Must sit inside <Elements>, which is what gives it useStripe(). */
function CardForm({ amount, releasing, onRelease, onSubmitting, onDeclined, onCharged }: CardFormProps) {
  const stripe = useStripe() // null until Stripe's script has loaded
  const elements = useElements()
  const [submitting, setSubmitting] = useState(false)
  const busy = useRef(false)

  async function pay(event: FormEvent) {
    event.preventDefault()
    if (!stripe || !elements || busy.current) return // double click: one charge only
    busy.current = true
    setSubmitting(true)
    onSubmitting()

    const { error } = await stripe.confirmPayment({
      elements,
      // Cards finish here (3-D Secure opens as a pop-up); we only leave the page if a
      // payment method truly needs a redirect, which a card never does.
      redirect: 'if_required',
      confirmParams: { return_url: window.location.href },
    })

    busy.current = false
    setSubmitting(false)
    if (error) {
      // card_error / validation_error messages are written for customers ("Your card was declined."),
      // except this one: Stripe explains a real card in test mode to developers
      onDeclined(
        error.decline_code === 'test_mode_live_card' || error.message?.includes('test mode')
          ? `That’s not the test card. Please use ${TEST_CARD}. You weren’t charged.`
          : (error.message ?? 'The payment did not go through. Please try again.'),
      )
    } else {
      onCharged()
    }
  }

  return (
    <form className="card-form" onSubmit={pay}>
      {/* Above the card fields: below them, people had typed in their own card before they saw it */}
      <div className="test-card" role="note" aria-label="Test card">
        <p>
          <strong>Don’t use a real card. This is a demo, and no real money moves.</strong>
        </p>
        <p>
          Use this test card: <strong className="test-card-number">{TEST_CARD}</strong> · Expiry <strong>12/30</strong> ·
          CVC <strong>123</strong> · ZIP <strong>02115</strong>
        </p>
      </div>
      {/* No "Link": it offers people their own saved cards */}
      <PaymentElement options={{ wallets: { link: 'never' } }} />
      <div className="button-row payment-buttons">
        <button type="button" className="link-button" onClick={onRelease} disabled={submitting || releasing}>
          {releasing ? 'Releasing…' : 'Cancel and release seats'}
        </button>
        <button type="submit" className="primary-button" disabled={!stripe || !elements || submitting || releasing}>
          {submitting ? 'Paying…' : `Pay ${formatPrice(amount)}`}
        </button>
      </div>
    </form>
  )
}

/** Stripe's own card for testing. It works like a real one, but no money moves. */
const TEST_CARD = '4242 4242 4242 4242'

/** Make Stripe's iframe look like the rest of Skyflow. */
const appearance = {
  theme: 'stripe' as const,
  variables: { colorPrimary: '#1f7ae0', colorText: '#0b3a66', borderRadius: '10px' },
}

function holdLengthMs(booking: Booking): number {
  if (!booking.holdExpiresAt) return 0
  return Date.parse(booking.holdExpiresAt) - Date.parse(booking.createdAt)
}
