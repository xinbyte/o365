export function safeStorageGet(key: string): string | null {
  try {
    return window.localStorage.getItem(key)
  } catch {
    return null
  }
}

export function safeStorageSet(key: string, value: string): void {
  try {
    window.localStorage.setItem(key, value)
  } catch {
    // Ignore storage failures in restricted browsing modes.
  }
}

export function escapeCsvCell(value: unknown): string {
  const raw = value === null || value === undefined ? '' : String(value)
  const trimmed = raw.trimStart()
  const needsPrefix =
    raw.length > 0 &&
    (/^[=+\-@\t\r\n]/.test(raw) || /^[=+\-@]/.test(trimmed))
  const safe = needsPrefix ? `'${raw}` : raw
  return `"${safe.replace(/"/g, '""')}"`
}

export function exportCsv(filename: string, headers: string[], rows: unknown[][]): void {
  const lines = [
    headers.map(escapeCsvCell).join(','),
    ...rows.map((row) => row.map(escapeCsvCell).join(',')),
  ]
  const blob = new Blob([`\uFEFF${lines.join('\n')}`], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}

export function isSafeInternalHref(href: string | undefined | null): href is string {
  return typeof href === 'string' && /^\/(?!\/)/.test(href)
}
