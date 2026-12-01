import { describe, expect, it } from 'vitest'
import { bytes, classNames, healthLabel, healthTone, pct } from './format'

describe('format helpers', () => {
  it('computes rounded percentages and guards division by zero', () => {
    expect(pct(0, 0)).toBe(0)
    expect(pct(1, 3)).toBe(33)
    expect(pct(2, 3)).toBe(67)
  })

  it('maps health scores to expected tones and labels', () => {
    expect(healthTone(90)).toBe('healthy')
    expect(healthLabel(85)).toBe('Healthy')
    expect(healthTone(70)).toBe('warning')
    expect(healthLabel(60)).toBe('Warning')
    expect(healthTone(40)).toBe('critical')
    expect(healthLabel(0)).toBe('Critical')
  })

  it('joins truthy class names only', () => {
    expect(classNames('btn', false, null, undefined, 'primary')).toBe('btn primary')
  })

  it('formats byte sizes across units', () => {
    expect(bytes(undefined)).toBe('—')
    expect(bytes(512)).toBe('512 B')
    expect(bytes(2048)).toBe('2.00 KB')
    expect(bytes(15 * 1024 * 1024)).toBe('15.0 MB')
  })
})
