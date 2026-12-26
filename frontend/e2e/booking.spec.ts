import { expect, test, type Page } from '@playwright/test'

// Only the most important customer journeys: these tests are slower than the others.
// They stop before the card is charged, so CI needs no Stripe keys. Payments are
// covered by the backend tests, with a fake Stripe.

/** Two weeks from now, "YYYY-MM-DD". There are demo flights every day until March 31, 2027. */
function twoWeeksFromNow(): string {
  const date = new Date()
  date.setDate(date.getDate() + 14)
  return date.toISOString().slice(0, 10)
}

/** Search Boston -> Chicago, pick the first flight, fill in one passenger. Returns the booking reference. */
async function holdASeat(page: Page, lastName: string): Promise<string> {
  await page.goto('/')
  await page.getByRole('combobox', { name: 'From' }).selectOption('BOS')
  await page.getByRole('combobox', { name: 'To' }).selectOption('ORD')
  await page.getByLabel('Date').fill(twoWeeksFromNow())
  await page.getByRole('button', { name: 'Search', exact: true }).click()
  await page.getByRole('button', { name: /^Select flight/ }).first().click()

  await page.getByLabel('First name').fill('Maya')
  await page.getByLabel('Last name').fill(lastName)
  await page.getByLabel('Date of birth').fill('1998-04-12')
  await page.getByLabel(/^Email/).fill('traveler@example.com')
  await page.getByRole('button', { name: /^Continue to payment/ }).click()

  await expect(page.getByRole('heading', { name: 'Complete your payment' })).toBeVisible()
  await expect(page.getByRole('timer')).toBeVisible() // the 10-minute countdown
  const reference = await page.locator('.booking-view-reference').innerText()
  expect(reference).toMatch(/^[A-Z0-9]{6}$/)
  return reference
}

test('a guest holds a seat, finds the booking again and cancels it', async ({ page }) => {
  const reference = await holdASeat(page, 'Shah')

  await page.goto('/manage')
  await page.getByLabel('Booking reference').fill(reference)
  await page.getByLabel('Last name').fill('Shah')
  await page.getByRole('button', { name: 'Find booking' }).click()
  await expect(page.getByText('Awaiting payment')).toBeVisible()

  await page.getByRole('button', { name: 'Cancel booking' }).click()
  await page.getByRole('button', { name: 'Yes, cancel' }).click()
  await expect(page.getByText('Your booking is cancelled and the seats have been released.')).toBeVisible()
})

test('a new customer signs up, books, and stays logged in after a refresh', async ({ page }) => {
  // A new email every run, so the test also works on a database that already has data
  const email = `e2e-${Date.now()}@example.com`
  await page.goto('/signup')
  await page.getByLabel('Name', { exact: true }).fill('Maya Shah')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel(/^Password/).fill('e2e-test-password')
  await page.getByRole('button', { name: 'Create account' }).click()
  await expect(page.getByRole('link', { name: 'My bookings' })).toBeVisible()

  const reference = await holdASeat(page, 'Shah')

  await page.goto('/my-bookings')
  await page.reload() // needs the login cookie AND nginx sending index.html for this address
  await expect(page.getByText(reference)).toBeVisible()
})
