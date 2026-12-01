import { describe, expect, it } from 'vitest'
import { zh } from './i18n-zh'

describe('i18n zh dictionary', () => {
  it('contains core navigation and domain translations', () => {
    expect(zh['Overview']).toBe('概览')
    expect(zh['Tenants']).toBe('租户')
    expect(zh['Users']).toBe('用户')
    expect(zh['Applications']).toBeTruthy()
  })

  it('has no empty translation values', () => {
    for (const [key, value] of Object.entries(zh)) {
      expect(value.trim().length, `empty zh translation for "${key}"`).toBeGreaterThan(0)
    }
  })
})
