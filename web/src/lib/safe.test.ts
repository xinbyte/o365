import { describe, expect, it } from 'vitest'
import { escapeCsvCell, isSafeInternalHref, safeStorageGet, safeStorageSet } from './safe'

describe('safe utilities', () => {
  it('neutralizes spreadsheet formula injection in CSV cells', () => {
    expect(escapeCsvCell('=CMD()')).toBe(`"'=CMD()"`)
    expect(escapeCsvCell('+1+1')).toBe(`"'+1+1"`)
    expect(escapeCsvCell('-2+3')).toBe(`"'-2+3"`)
    expect(escapeCsvCell('@SUM(A1)')).toBe(`"'@SUM(A1)"`)
    expect(escapeCsvCell('  =1+1')).toBe(`"'  =1+1"`)
    expect(escapeCsvCell('hello "world"')).toBe('"hello ""world"""')
    expect(escapeCsvCell(null)).toBe('""')
  })

  it('validates safe internal hrefs and blocks protocol-relative or external URLs', () => {
    expect(isSafeInternalHref('/tenants')).toBe(true)
    expect(isSafeInternalHref('/app/settings?tab=1')).toBe(true)
    expect(isSafeInternalHref('//evil.example')).toBe(false)
    expect(isSafeInternalHref('https://evil.example')).toBe(false)
    expect(isSafeInternalHref('javascript:alert(1)')).toBe(false)
    expect(isSafeInternalHref(undefined)).toBe(false)
  })

  it('handles missing window.localStorage gracefully', () => {
    expect(safeStorageGet('k')).toBeNull()
    expect(() => safeStorageSet('k', 'v')).not.toThrow()
  })
})
