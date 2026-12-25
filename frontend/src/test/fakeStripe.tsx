import type { ReactNode } from 'react'
import { vi } from 'vitest'

/**
 * Stand-ins for Stripe's browser libraries, so tests never download Stripe's script
 * or draw its iframe. Use in a test file with:
 *
 *   vi.mock('@stripe/stripe-js', () => fakeStripeJs)
 *   vi.mock('@stripe/react-stripe-js', async () => (await import('../test/fakeStripe')).fakeReactStripe)
 *
 * and decide what "Stripe" answers: confirmPayment.mockResolvedValue({}) = the card was charged.
 */
export const confirmPayment = vi.fn()

const fakeStripe = { confirmPayment }

export const fakeStripeJs = {
  loadStripe: () => Promise.resolve(fakeStripe),
}

export const fakeReactStripe = {
  Elements: ({ children }: { children: ReactNode }) => children,
  PaymentElement: () => <div data-testid="stripe-card-form">Card number</div>,
  useStripe: () => fakeStripe,
  useElements: () => ({}),
}
