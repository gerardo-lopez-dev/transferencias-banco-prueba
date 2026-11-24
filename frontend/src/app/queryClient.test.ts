import { describe, expect, it } from 'vitest'
import { createQueryClient } from './queryClient'

describe('createQueryClient', () => {
  it('never pauses nor retries money mutations by itself', () => {
    const mutations = createQueryClient().getDefaultOptions().mutations
    expect(mutations?.networkMode).toBe('always')
    expect(mutations?.retry).toBe(false)
  })
})
