/**
 * Where to go after logging in: the ?next= part of /login?next=/my-bookings.
 *
 * Only paths on OUR site are allowed. Otherwise a link like
 * skyflow.com/login?next=https://evil.com would send people to a fake site
 * right after they logged in ("open redirect"). "//evil.com" is a full
 * address too (same protocol, other site), so it's refused as well.
 */
export function safeNext(next: string | null, fallback = '/'): string {
  if (!next || !next.startsWith('/') || next.startsWith('//') || next.startsWith('/\\')) return fallback
  return next
}

/** "/signup" + "?next=..." (left out when it's just the home page). */
export function withNext(path: string, next: string): string {
  return next === '/' ? path : `${path}?${new URLSearchParams({ next })}`
}
