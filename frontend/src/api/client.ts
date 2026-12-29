import { watchIfSlow } from './slowRequests'
import type { ProblemDetail } from './types'

const UNREACHABLE = 'Could not reach the Skyflow server. Please try again in a moment.'

/**
 * Thrown for every failed API call, so pages handle errors one way:
 *   catch (e) { if (e instanceof ApiError) show(e.message) }
 * status 0 means we never got an answer (backend down, no network).
 */
export class ApiError extends Error {
  readonly status: number
  readonly fieldErrors: Record<string, string>

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

/**
 * The one place that talks HTTP. Every API function goes through here.
 * <T> = the type of JSON we expect back, chosen by the caller
 * (e.g. request<Flight[]>(...) returns Flight[]).
 *
 * Paths start with /api, which the Vite dev server forwards to Spring Boot.
 */
export async function request<T>(path: string, options: { method?: string; body?: unknown } = {}): Promise<T> {
  let response: Response
  try {
    response = await watchIfSlow(fetch(path, {
      method: options.method ?? 'GET',
      headers: options.body === undefined ? undefined : { 'Content-Type': 'application/json' },
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
    }))
  } catch {
    // fetch only throws when there was no response at all
    throw new ApiError(0, UNREACHABLE)
  }

  if (!response.ok) {
    throw await toApiError(response)
  }

  // 204 No Content (e.g. logout) has no body to read
  if (response.status === 204) return undefined as T
  return (await response.json()) as T
}

/** Turn an error response (Problem Details JSON, or anything else) into an ApiError. */
async function toApiError(response: Response): Promise<ApiError> {
  let problem: ProblemDetail = {}
  try {
    problem = (await response.json()) as ProblemDetail
  } catch {
    // not JSON (e.g. the proxy's own 502/504 when the backend is down): keep the defaults
  }

  // 502/503/504 with no explanation = a gateway (in dev, the Vite proxy) couldn't reach Spring Boot.
  // A 503 WITH a Problem Details message came from our own server (e.g. "Payments are not set up").
  if ([502, 503, 504].includes(response.status) && !problem.detail) {
    return new ApiError(response.status, UNREACHABLE)
  }
  if (response.status >= 500 && !problem.detail) {
    return new ApiError(response.status, 'Something went wrong on the server. Please try again.')
  }
  const message = problem.detail ?? problem.title ?? `Request failed (${response.status})`
  return new ApiError(response.status, message, problem.errors ?? {})
}

/** The text to show for any error: the server's message, or a general one. */
export function messageOf(error: unknown): string {
  return error instanceof ApiError ? error.message : 'Something went wrong. Please try again.'
}
