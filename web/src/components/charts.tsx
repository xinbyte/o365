import type { ReactNode } from 'react'
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  Line,
  LineChart,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import { Card, CardHeader } from './ui'
import { exchangeActivity, licenseSkus, licenseTrend, oneDriveUsage, userGrowth } from '../data/mock'
import type { LicenseSku } from '../types'

export function ChartCard({
  title,
  description,
  action,
  children,
  className,
}: {
  title: string
  description?: string
  action?: ReactNode
  children: ReactNode
  className?: string
}) {
  return (
    <Card className={className}>
      <CardHeader title={title} description={description} action={action} />
      <div className="chart-wrap">{children}</div>
    </Card>
  )
}

function ChartTooltip({ active, payload, label }: { active?: boolean; payload?: Array<{ name: string; value: number; color?: string }>; label?: string }) {
  if (!active || !payload?.length) return null
  return (
    <div className="chart-tooltip">
      {label ? <strong>{label}</strong> : null}
      {payload.map((item) => (
        <div key={item.name} className="chart-tooltip-row">
          <span className="chart-tooltip-dot" style={{ background: item.color }} />
          <span>{item.name}</span>
          <b>{item.value.toLocaleString()}</b>
        </div>
      ))}
    </div>
  )
}

const axis = { stroke: 'var(--text-3)', fontSize: 11 }
const grid = 'var(--border)'

export function LicenseTrendChart({ data = licenseTrend }: { data?: Array<{ month: string; assigned: number; available: number }> }) {
  return (
    <ResponsiveContainer width="100%" height="100%">
      <AreaChart data={data} margin={{ top: 8, right: 8, left: -18, bottom: 0 }}>
        <defs>
          <linearGradient id="assigned" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="var(--brand)" stopOpacity={0.26} />
            <stop offset="100%" stopColor="var(--brand)" stopOpacity={0.02} />
          </linearGradient>
          <linearGradient id="available" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="var(--success)" stopOpacity={0.18} />
            <stop offset="100%" stopColor="var(--success)" stopOpacity={0.02} />
          </linearGradient>
        </defs>
        <CartesianGrid strokeDasharray="3 3" stroke={grid} vertical={false} />
        <XAxis dataKey="month" tick={axis} axisLine={false} tickLine={false} />
        <YAxis tick={axis} axisLine={false} tickLine={false} tickFormatter={(v) => `${Math.round(Number(v) / 1000)}k`} />
        <Tooltip content={<ChartTooltip />} />
        <Legend iconType="circle" wrapperStyle={{ fontSize: 12, color: 'var(--text-secondary)' }} />
        <Area type="monotone" dataKey="assigned" name="Assigned" stroke="var(--brand)" strokeWidth={2} fill="url(#assigned)" isAnimationActive={false} />
        <Area type="monotone" dataKey="available" name="Available" stroke="var(--success)" strokeWidth={2} fill="url(#available)" isAnimationActive={false} />
      </AreaChart>
    </ResponsiveContainer>
  )
}

export function UserGrowthChart({ data = userGrowth }: { data?: Array<{ month: string; active: number; disabled: number }> }) {
  return (
    <ResponsiveContainer width="100%" height="100%">
      <AreaChart data={data} margin={{ top: 8, right: 8, left: -18, bottom: 0 }}>
        <defs>
          <linearGradient id="active" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#8764B8" stopOpacity={0.28} />
            <stop offset="100%" stopColor="#8764B8" stopOpacity={0.02} />
          </linearGradient>
        </defs>
        <CartesianGrid strokeDasharray="3 3" stroke={grid} vertical={false} />
        <XAxis dataKey="month" tick={axis} axisLine={false} tickLine={false} />
        <YAxis tick={axis} axisLine={false} tickLine={false} tickFormatter={(v) => `${Math.round(Number(v) / 1000)}k`} />
        <Tooltip content={<ChartTooltip />} />
        <Legend iconType="circle" wrapperStyle={{ fontSize: 12, color: 'var(--text-secondary)' }} />
        <Area type="monotone" dataKey="active" name="Active" stroke="#8764B8" strokeWidth={2} fill="url(#active)" isAnimationActive={false} />
        <Area type="monotone" dataKey="disabled" name="Disabled" stroke="var(--text-3)" strokeWidth={2} fill="transparent" isAnimationActive={false} />
      </AreaChart>
    </ResponsiveContainer>
  )
}

export function ExchangeChart() {
  return (
    <ResponsiveContainer width="100%" height="100%">
      <BarChart data={exchangeActivity} margin={{ top: 8, right: 8, left: -18, bottom: 0 }}>
        <CartesianGrid strokeDasharray="3 3" stroke={grid} vertical={false} />
        <XAxis dataKey="day" tick={axis} axisLine={false} tickLine={false} interval={1} />
        <YAxis tick={axis} axisLine={false} tickLine={false} tickFormatter={(v) => `${Math.round(Number(v) / 1000)}k`} />
        <Tooltip content={<ChartTooltip />} />
        <Bar dataKey="active" name="Active users" fill="var(--brand)" radius={[4, 4, 0, 0]} maxBarSize={22} isAnimationActive={false} />
      </BarChart>
    </ResponsiveContainer>
  )
}

export function OneDriveDonut() {
  return (
    <ResponsiveContainer width="100%" height="100%">
      <PieChart>
        <Pie data={oneDriveUsage} dataKey="value" nameKey="name" innerRadius="62%" outerRadius="84%" paddingAngle={3} stroke="none" isAnimationActive={false}>
          {oneDriveUsage.map((entry) => (
            <Cell key={entry.name} fill={entry.color} />
          ))}
        </Pie>
        <Tooltip content={<ChartTooltip />} />
        <Legend iconType="circle" wrapperStyle={{ fontSize: 12, color: 'var(--text-secondary)' }} />
      </PieChart>
    </ResponsiveContainer>
  )
}

export function SkuBarChart({ skus = licenseSkus }: { skus?: LicenseSku[] }) {
  const data = skus.map((sku) => ({ name: sku.name.replace('Microsoft 365 ', ''), assigned: sku.assigned, available: Math.max(0, sku.total - sku.assigned) }))
  return (
    <ResponsiveContainer width="100%" height="100%">
      <BarChart data={data} layout="vertical" margin={{ top: 4, right: 12, left: 8, bottom: 0 }}>
        <CartesianGrid strokeDasharray="3 3" stroke={grid} horizontal={false} />
        <XAxis type="number" tick={axis} axisLine={false} tickLine={false} tickFormatter={(v) => `${Math.round(Number(v) / 1000)}k`} />
        <YAxis type="category" dataKey="name" tick={axis} axisLine={false} tickLine={false} width={92} />
        <Tooltip content={<ChartTooltip />} />
        <Legend iconType="circle" wrapperStyle={{ fontSize: 12, color: 'var(--text-secondary)' }} />
        <Bar dataKey="assigned" name="Assigned" stackId="a" fill="var(--brand)" radius={[0, 0, 0, 0]} maxBarSize={18} isAnimationActive={false} />
        <Bar dataKey="available" name="Available" stackId="a" fill="var(--border-strong)" radius={[0, 4, 4, 0]} maxBarSize={18} isAnimationActive={false} />
      </BarChart>
    </ResponsiveContainer>
  )
}

export function LicenseLineChart({ data = licenseTrend }: { data?: Array<{ month: string; assigned: number; available: number }> }) {
  return (
    <ResponsiveContainer width="100%" height="100%">
      <LineChart data={data} margin={{ top: 8, right: 12, left: -18, bottom: 0 }}>
        <CartesianGrid strokeDasharray="3 3" stroke={grid} vertical={false} />
        <XAxis dataKey="month" tick={axis} axisLine={false} tickLine={false} />
        <YAxis tick={axis} axisLine={false} tickLine={false} />
        <Tooltip content={<ChartTooltip />} />
        <Line type="monotone" dataKey="assigned" name="Assigned" stroke="var(--brand)" strokeWidth={2.5} dot={false} isAnimationActive={false} />
        <Line type="monotone" dataKey="available" name="Available" stroke="var(--success)" strokeWidth={2.5} dot={false} isAnimationActive={false} />
      </LineChart>
    </ResponsiveContainer>
  )
}
