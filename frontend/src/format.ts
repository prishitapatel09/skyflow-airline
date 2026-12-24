// Small helpers that turn API values into text for the screen.
//
// Time zones: the API sends flight times in the AIRPORT's local time,
// e.g. "2027-01-10T08:00:00-05:00" = 8:00 AM in Boston. Airlines always show
// airport-local times, so we read the date/time straight from the string and
// never let the browser convert it to the user's own time zone
// (new Date(iso).toLocaleTimeString() would show 5:00 AM to someone in California).

/** "2027-01-10T08:00:00-05:00" -> "8:00 AM" (airport-local) */
export function formatTime(iso: string): string {
  const hours = Number(iso.slice(11, 13))
  const minutes = iso.slice(14, 16)
  const suffix = hours < 12 ? 'AM' : 'PM'
  const hours12 = hours % 12 === 0 ? 12 : hours % 12
  return `${hours12}:${minutes} ${suffix}`
}

/** "2027-01-10" (or a full ISO time) -> "Sun, Jan 10, 2027" */
export function formatDate(isoDate: string): string {
  return new Intl.DateTimeFormat('en-US', {
    weekday: 'short',
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    timeZone: 'UTC', // the date is already local; UTC here just means "don't shift it"
  }).format(dateOnly(isoDate))
}

/**
 * "2026-12-24T18:57:51Z" -> "Dec 24, 2026, 1:57 PM" in the USER's own time zone.
 * Unlike flight times, a "booked at" moment isn't tied to an airport,
 * so showing it in the viewer's local time is the right choice here.
 */
export function formatDateTime(isoInstant: string): string {
  return new Intl.DateTimeFormat('en-US', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(isoInstant))
}

/** How many calendar days after departure the flight lands (red-eye -> 1). */
export function daysLater(departureIso: string, arrivalIso: string): number {
  const ms = dateOnly(arrivalIso).getTime() - dateOnly(departureIso).getTime()
  return Math.round(ms / 86_400_000)
}

/** 395 -> "6h 35m" */
export function formatDuration(totalMinutes: number): string {
  const hours = Math.floor(totalMinutes / 60)
  const minutes = totalMinutes % 60
  if (hours === 0) return `${minutes}m`
  return minutes === 0 ? `${hours}h` : `${hours}h ${minutes}m`
}

const wholeDollars = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', maximumFractionDigits: 0 })
const withCents = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', minimumFractionDigits: 2 })

/** 289 -> "$289", 249.5 -> "$249.50", 1734 -> "$1,734" (cents only when there are some) */
export function formatPrice(amount: number): string {
  const cents = Math.round(amount * 100)
  return cents % 100 === 0 ? wholeDollars.format(cents / 100) : withCents.format(cents / 100)
}

/** Today's date in the user's own time zone, as "YYYY-MM-DD" (for the date picker's minimum). */
export function todayIsoDate(): string {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
}

/** The first 10 characters "YYYY-MM-DD" as a Date at midnight UTC. */
function dateOnly(iso: string): Date {
  const [year, month, day] = iso.slice(0, 10).split('-').map(Number)
  return new Date(Date.UTC(year, month - 1, day))
}

/** 581000 ms -> "9:41" (minutes:seconds, for the hold countdown). Never below 0:00. */
export function formatCountdown(ms: number): string {
  const totalSeconds = Math.max(0, Math.ceil(ms / 1000))
  const minutes = Math.floor(totalSeconds / 60)
  const seconds = totalSeconds % 60
  return `${minutes}:${String(seconds).padStart(2, '0')}`
}
