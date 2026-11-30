import { useEffect, type ReactNode } from 'react'
import { Info, X } from 'lucide-react'
import { classNames, healthLabel, healthTone } from '../lib/format'

export function PageHeader({
  eyebrow,
  title,
  description,
  actions,
}: {
  eyebrow?: string
  title: string
  description?: string
  actions?: ReactNode
}) {
  return (
    <header className="page-header">
      <div>
        {eyebrow ? <div className="eyebrow">{eyebrow}</div> : null}
        <h1 className="page-title">{title}</h1>
        {description ? <p className="page-description">{description}</p> : null}
      </div>
      {actions ? <div className="page-actions">{actions}</div> : null}
    </header>
  )
}

export function Card({ children, className }: { children: ReactNode; className?: string }) {
  return <section className={classNames('card', className)}>{children}</section>
}

export function PreviewNotice({ children }: { children: ReactNode }) {
  return (
    <div className="banner banner-info" role="note">
      <Info size={16} />
      <div>{children}</div>
    </div>
  )
}

export function CardHeader({
  title,
  description,
  action,
}: {
  title: string
  description?: string
  action?: ReactNode
}) {
  return (
    <div className="card-header">
      <div>
        <h2 className="card-title">{title}</h2>
        {description ? <p className="card-description">{description}</p> : null}
      </div>
      {action}
    </div>
  )
}

export type BadgeTone = 'success' | 'warning' | 'danger' | 'info' | 'neutral' | 'brand'

export function Badge({ tone = 'neutral', children, dot }: { tone?: BadgeTone; children: ReactNode; dot?: boolean }) {
  return (
    <span className={classNames('badge', `badge-${tone}`)}>
      {dot ? <span className="badge-dot" /> : null}
      {children}
    </span>
  )
}

export function Avatar({ initials, color, size = 'md' }: { initials: string; color: string; size?: 'sm' | 'md' | 'lg' }) {
  return (
    <span className={classNames('avatar', `avatar-${size}`)} style={{ background: color }}>
      {initials}
    </span>
  )
}

export function HealthRing({ score, size = 44 }: { score: number; size?: number }) {
  const tone = healthTone(score)
  const stroke = tone === 'healthy' ? 'var(--success)' : tone === 'warning' ? 'var(--warning)' : 'var(--danger)'
  const radius = 16
  const circumference = 2 * Math.PI * radius
  const offset = circumference - (score / 100) * circumference
  return (
    <span className={classNames('health-ring', `health-${tone}`)} style={{ width: size, height: size }} title={`${healthLabel(score)} · ${score}/100`}>
      <svg width={size} height={size} viewBox="0 0 40 40" aria-hidden>
        <circle cx="20" cy="20" r={radius} fill="none" stroke="var(--border-default)" strokeWidth="3" />
        <circle
          cx="20"
          cy="20"
          r={radius}
          fill="none"
          stroke={stroke}
          strokeWidth="3"
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={offset}
          transform="rotate(-90 20 20)"
        />
      </svg>
      <strong>{score}</strong>
    </span>
  )
}

export function Sparkline({ data, tone = 'brand' }: { data: number[]; tone?: 'brand' | 'success' | 'danger' }) {
  if (data.length < 2) return null
  const max = Math.max(...data)
  const min = Math.min(...data)
  const points = data
    .map((value, index) => {
      const x = (index / (data.length - 1)) * 100
      const y = 30 - ((value - min) / Math.max(1, max - min)) * 24
      return `${x},${y}`
    })
    .join(' ')
  return (
    <svg className={classNames('sparkline', `spark-${tone}`)} viewBox="0 0 100 32" preserveAspectRatio="none" aria-hidden>
      <polyline points={points} fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

export function KpiCard({
  label,
  value,
  delta,
  tone = 'neutral',
  icon,
  data,
  footnote,
}: {
  label: string
  value: string
  delta?: string
  tone?: 'positive' | 'negative' | 'neutral' | 'warning'
  icon: ReactNode
  data?: number[]
  footnote?: string
}) {
  return (
    <div className="kpi-card">
      <div className="kpi-top">
        <span className="kpi-label">{label}</span>
        <span className="kpi-icon">{icon}</span>
      </div>
      <div className="kpi-value">{value}</div>
      <div className="kpi-bottom">
        {delta ? <span className={classNames('kpi-delta', `kpi-${tone}`)}>{delta}</span> : <span className="kpi-delta kpi-neutral">—</span>}
        {footnote ? <span className="kpi-footnote">{footnote}</span> : null}
      </div>
      {data ? <Sparkline data={data} tone={tone === 'negative' ? 'danger' : tone === 'positive' ? 'success' : 'brand'} /> : null}
    </div>
  )
}

export function ProgressBar({ value, tone }: { value: number; tone?: 'brand' | 'warning' | 'danger' | 'success' }) {
  return (
    <span className={classNames('progress', tone ? `progress-${tone}` : '')}>
      <span style={{ width: `${Math.max(0, Math.min(100, value))}%` }} />
    </span>
  )
}

export function LicenseChip({ name }: { name: string }) {
  return <span className="license-chip">{name}</span>
}

export function Tabs<T extends string>({
  tabs,
  active,
  onChange,
}: {
  tabs: Array<{ id: T; label: string }>
  active: T
  onChange: (id: T) => void
}) {
  return (
    <div className="tabs" role="tablist">
      {tabs.map((tab) => (
        <button
          key={tab.id}
          role="tab"
          aria-selected={active === tab.id}
          className={classNames('tab', active === tab.id && 'tab-active')}
          onClick={() => onChange(tab.id)}
        >
          {tab.label}
        </button>
      ))}
    </div>
  )
}

export function Drawer({
  open,
  title,
  subtitle,
  onClose,
  children,
  footer,
  width = 440,
}: {
  open: boolean
  title: string
  subtitle?: string
  onClose: () => void
  children: ReactNode
  footer?: ReactNode
  width?: number
}) {
  useEffect(() => {
    if (!open) return
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    const prevOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    window.addEventListener('keydown', onKeyDown)
    return () => {
      document.body.style.overflow = prevOverflow
      window.removeEventListener('keydown', onKeyDown)
    }
  }, [open, onClose])
  if (!open) return null
  return (
    <div className="drawer-overlay" onMouseDown={(event) => event.target === event.currentTarget && onClose()}>
      <aside className="drawer" style={{ width }} role="dialog" aria-modal="true" aria-label={title}>
        <header className="drawer-header">
          <div>
            <h2>{title}</h2>
            {subtitle ? <p>{subtitle}</p> : null}
          </div>
          <button className="icon-btn" onClick={onClose} aria-label="Close panel">
            <X size={18} />
          </button>
        </header>
        <div className="drawer-body">{children}</div>
        {footer ? <footer className="drawer-footer">{footer}</footer> : null}
      </aside>
    </div>
  )
}

export function Modal({
  open,
  title,
  children,
  onClose,
  footer,
}: {
  open: boolean
  title: string
  children: ReactNode
  onClose: () => void
  footer?: ReactNode
}) {
  useEffect(() => {
    if (!open) return
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    const prevOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    window.addEventListener('keydown', onKeyDown)
    return () => {
      document.body.style.overflow = prevOverflow
      window.removeEventListener('keydown', onKeyDown)
    }
  }, [open, onClose])
  if (!open) return null
  return (
    <div className="modal-overlay" onMouseDown={(event) => event.target === event.currentTarget && onClose()}>
      <div className="modal" role="dialog" aria-modal="true" aria-label={title}>
        <header className="modal-header">
          <h2>{title}</h2>
          <button className="icon-btn" onClick={onClose} aria-label="Close dialog">
            <X size={18} />
          </button>
        </header>
        <div className="modal-body">{children}</div>
        {footer ? <footer className="modal-footer">{footer}</footer> : null}
      </div>
    </div>
  )
}

export function EmptyState({
  icon,
  title,
  description,
  action,
}: {
  icon: ReactNode
  title: string
  description: string
  action?: ReactNode
}) {
  return (
    <div className="empty-state">
      <div className="empty-icon">{icon}</div>
      <h3>{title}</h3>
      <p>{description}</p>
      {action}
    </div>
  )
}

export function Skeleton({ width = '100%', height = 16, className }: { width?: string | number; height?: string | number; className?: string }) {
  return <span className={classNames('skeleton', className)} style={{ width, height }} aria-hidden="true" />
}
