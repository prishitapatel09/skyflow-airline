/**
 * Is this the online demo? Only the build for the internet sets VITE_DEMO=true (see .github/workflows/ci.yml).
 * There the server sleeps when nobody visits, strangers can drop by, and no emails are sent.
 */
export function isDemo(): boolean {
  return import.meta.env.VITE_DEMO === 'true'
}
