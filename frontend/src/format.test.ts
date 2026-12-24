import { describe, expect, it } from 'vitest'
import { daysLater, formatCountdown, formatDate, formatDuration, formatPrice, formatTime } from './format'

describe('flight times stay in the airport’s local time', () => {
  it('runs these tests in Los Angeles (see vite.config.ts)', () => {
    expect(Intl.DateTimeFormat().resolvedOptions().timeZone).toBe('America/Los_Angeles')
  })

  it('shows a Boston 8:00 AM departure as 8:00 AM, even to someone in Los Angeles', () => {
    const bostonDeparture = '2027-01-10T08:00:00-05:00'
    // The trap we avoid: letting the browser convert it shows LA time instead
    expect(new Date(bostonDeparture).toLocaleTimeString('en-US', { timeStyle: 'short' })).toBe('5:00 AM')
    expect(formatTime(bostonDeparture)).toBe('8:00 AM')
  })

  it('handles midnight and noon', () => {
    expect(formatTime('2027-01-10T00:05:00-05:00')).toBe('12:05 AM')
    expect(formatTime('2027-01-10T12:30:00-05:00')).toBe('12:30 PM')
    expect(formatTime('2027-01-10T23:59:00Z')).toBe('11:59 PM')
  })

  it('uses the airport’s date, not the UTC date', () => {
    // 10:30 PM in San Francisco is already Jan 16 in UTC
    expect(formatDate('2027-01-15T22:30:00-08:00')).toBe('Fri, Jan 15, 2027')
    expect(formatDate('2027-01-10')).toBe('Sun, Jan 10, 2027')
  })

  it('counts how many days later a flight lands (red-eye = +1)', () => {
    expect(daysLater('2027-01-15T22:30:00-08:00', '2027-01-16T07:05:00-05:00')).toBe(1)
    expect(daysLater('2027-01-10T08:00:00-05:00', '2027-01-10T11:35:00-08:00')).toBe(0)
  })
})

describe('durations and prices', () => {
  it('formats durations', () => {
    expect(formatDuration(395)).toBe('6h 35m')
    expect(formatDuration(60)).toBe('1h')
    expect(formatDuration(45)).toBe('45m')
  })

  it('shows cents only when there are some', () => {
    expect(formatPrice(289)).toBe('$289')
    expect(formatPrice(249.5)).toBe('$249.50')
    expect(formatPrice(1734)).toBe('$1,734')
    expect(formatPrice(0.1 + 0.2)).toBe('$0.30') // floating-point noise is rounded away
  })
})

describe('formatCountdown', () => {
  it('shows minutes and two-digit seconds, rounding up and never below zero', () => {
    expect(formatCountdown(600_000)).toBe('10:00')
    expect(formatCountdown(581_000)).toBe('9:41')
    expect(formatCountdown(59_001)).toBe('1:00') // 59.001 s left still shows a full second
    expect(formatCountdown(5_000)).toBe('0:05')
    expect(formatCountdown(-3_000)).toBe('0:00')
  })
})
