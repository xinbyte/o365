export const nf = new Intl.NumberFormat('en-US')

export function pct(value: number, total: number) {
  if (!total) return 0
  return Math.round((value / total) * 100)
}

export function healthTone(score: number) {
  if (score >= 85) return 'healthy' as const
  if (score >= 60) return 'warning' as const
  return 'critical' as const
}

export function healthLabel(score: number) {
  const tone = healthTone(score)
  return tone === 'healthy' ? 'Healthy' : tone === 'warning' ? 'Warning' : 'Critical'
}

export function classNames(...values: Array<string | false | null | undefined>) {
  return values.filter(Boolean).join(' ')
}

export function bytes(value: number | undefined) {
  if (value === undefined || value === null) return '—'
  if (value < 1024) return `${value} B`
  const units = ['KB', 'MB', 'GB', 'TB', 'PB']
  let size = value / 1024
  let unit = 0
  while (size >= 1024 && unit < units.length - 1) {
    size /= 1024
    unit++
  }
  return `${size >= 10 ? size.toFixed(1) : size.toFixed(2)} ${units[unit]}`
}
