import { useSyncExternalStore } from 'react'

const SLOW_AFTER_MS = 2000

let slowCount = 0
const listeners = new Set<() => void>()

function change(by: number) {
  slowCount += by
  listeners.forEach((listener) => listener())
}

/** Watch one request: it counts as slow from 2 seconds after it started until it's finished. */
export async function watchIfSlow<T>(work: Promise<T>): Promise<T> {
  let slow = false
  const timer = setTimeout(() => {
    slow = true
    change(+1)
  }, SLOW_AFTER_MS)
  try {
    return await work
  } finally {
    clearTimeout(timer)
    if (slow) change(-1)
  }
}

/** True while at least one request is taking unusually long. */
export function useSomethingIsSlow(): boolean {
  return useSyncExternalStore(
    (listener) => {
      listeners.add(listener)
      return () => listeners.delete(listener)
    },
    () => slowCount > 0,
  )
}
