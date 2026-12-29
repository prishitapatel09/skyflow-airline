import { act, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { request } from '../api/client'
import { DemoNotices } from './DemoNotices'

const WAKING = /Waking up the server/

/** A server that answers after `ms` milliseconds. */
function serverThatTakes(ms: number, status = 200) {
  vi.stubGlobal(
    'fetch',
    vi.fn(() => new Promise((resolve) => setTimeout(() => resolve(new Response('{}', { status })), ms))),
  )
}

beforeEach(() => {
  vi.useFakeTimers()
  vi.stubEnv('VITE_DEMO', 'true')
})

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

describe('DemoNotices', () => {
  it('says it is not a real airline', () => {
    render(<DemoNotices />)
    expect(screen.getByText(/not a real airline/)).toBeInTheDocument()
  })

  it('explains the wait while the server wakes up, until it answers', async () => {
    serverThatTakes(10_000)
    render(<DemoNotices />)
    const answer = request('/api/airports')

    await act(() => vi.advanceTimersByTimeAsync(1_900))
    expect(screen.queryByText(WAKING)).not.toBeInTheDocument()

    await act(() => vi.advanceTimersByTimeAsync(200))
    expect(screen.getByText(WAKING)).toBeInTheDocument()

    await act(() => vi.advanceTimersByTimeAsync(8_000))
    await answer
    expect(screen.queryByText(WAKING)).not.toBeInTheDocument()
  })

  it('also stops when the slow answer is an error', async () => {
    serverThatTakes(5_000, 500)
    render(<DemoNotices />)
    const failed = expect(request('/api/airports')).rejects.toThrow()

    await act(() => vi.advanceTimersByTimeAsync(3_000))
    expect(screen.getByText(WAKING)).toBeInTheDocument()
    await act(() => vi.advanceTimersByTimeAsync(3_000))
    await failed
    expect(screen.queryByText(WAKING)).not.toBeInTheDocument()
  })

  it('shows nothing when it is not the online demo', () => {
    vi.stubEnv('VITE_DEMO', '')
    const { container } = render(<DemoNotices />)
    expect(container).toBeEmptyDOMElement()
  })
})
