import { describe, expect, it } from 'vitest'
import { criteriaFrom } from './searchCriteria'

const read = (query: string) => criteriaFrom(new URLSearchParams(query))

describe('reading a search from the URL', () => {
  it('reads a complete search and tidies the airport codes', () => {
    expect(read('from=bos&to=%20lax&date=2027-01-10')).toEqual({ from: 'BOS', to: 'LAX', date: '2027-01-10' })
  })

  it.each([
    ['nothing at all', ''],
    ['a missing date', 'from=BOS&to=LAX'],
    ['the same airport twice', 'from=BOS&to=bos&date=2027-01-10'],
    ['a made-up date', 'from=BOS&to=LAX&date=banana'],
    ['an impossible date', 'from=BOS&to=LAX&date=2027-13-45'],
    ['a code that isn’t 3 letters', 'from=BOST&to=LAX&date=2027-01-10'],
  ])('treats %s as no search', (_, query) => {
    expect(read(query)).toBeNull()
  })
})
