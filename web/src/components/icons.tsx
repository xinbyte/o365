import type { SVGProps } from 'react'

type GlyphProps = Omit<SVGProps<SVGSVGElement>, 'viewBox'> & { size?: number }

/**
 * O365 Admin icon language.
 *
 * 24px grid, 1.75px stroke, round caps/joins, 2px optical padding.
 * Utility actions use Lucide; the glyphs below give domain objects a single
 * visual family so tenants, users, licenses and domains do not look like
 * unrelated product icons.
 */
function Glyph({ size = 18, children, ...props }: GlyphProps) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.75}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      className="glyph"
      {...props}
    >
      {children}
    </svg>
  )
}

export function BrandGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <circle cx="12" cy="12" r="7.25" />
      <path d="M5.5 14.5c3.4 2.2 7.1 1.9 10.2-1.1 2.1-2 3-4.6 1.8-6.4" />
    </Glyph>
  )
}

export function PortfolioGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <rect x="3.5" y="3.5" width="7" height="7" rx="2" />
      <rect x="13.5" y="3.5" width="7" height="4" rx="2" />
      <rect x="13.5" y="10" width="7" height="10.5" rx="2" />
      <rect x="3.5" y="13.5" width="7" height="7" rx="2" />
    </Glyph>
  )
}

export function TenantGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <path d="M4.5 20V7L12 3.5 19.5 7v13" />
      <path d="M8.5 9h2M13.5 9h2M8.5 12.5h2M13.5 12.5h2M10 20v-4.5h4V20" />
    </Glyph>
  )
}

export function UsersGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <circle cx="9" cy="8" r="2.5" />
      <path d="M4.5 19c.5-3.1 2.2-5 4.5-5s4 1.9 4.5 5" />
      <circle cx="16.5" cy="9" r="2" />
      <path d="M15 14.5c2.1.2 3.6 1.9 4 4.5" />
    </Glyph>
  )
}

export function LicenseGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <circle cx="8" cy="11.5" r="3.5" />
      <path d="m10.5 14 7 7M15 17.5l1.5-1.5M17 19.5l1.5-1.5" />
    </Glyph>
  )
}

export function DomainGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <circle cx="12" cy="12" r="8" />
      <path d="M4.5 12h15" />
      <path d="M12 4c2.2 2.2 3.2 5 3.2 8s-1 5.8-3.2 8c-2.2-2.2-3.2-5-3.2-8s1-5.8 3.2-8Z" />
      <path d="m15.5 15.5 1.5 1.5 3-3" />
    </Glyph>
  )
}

export function ApplicationGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <rect x="4" y="4" width="16" height="16" rx="3" />
      <path d="M4 9h16M9 20V9M9 13h4M13 13h4" />
    </Glyph>
  )
}

export function InvitationGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <rect x="3.5" y="5.5" width="17" height="13" rx="2.5" />
      <path d="m4.5 7 7.5 6 7.5-6" />
      <path d="M16 13h4M18 11v4" />
    </Glyph>
  )
}

export function AuditGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <rect x="4" y="4" width="16" height="16" rx="3" />
      <path d="M4 12h3l2-4 3 8 2-4h6" />
    </Glyph>
  )
}

export function GraphGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <circle cx="6" cy="12" r="2" />
      <circle cx="18" cy="6.5" r="2" />
      <circle cx="18" cy="17.5" r="2" />
      <path d="m8 11 8-3.5M8 13l8 3.5M18 8.5v7" />
    </Glyph>
  )
}

export function UsageGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <path d="M4 20V10M10 20V5M16 20v-7M22 20H2" />
    </Glyph>
  )
}

export function SecretGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <rect x="5" y="10" width="14" height="10" rx="2" />
      <path d="M8 10V7a4 4 0 0 1 8 0v3M12 14v2" />
    </Glyph>
  )
}

export function SyncGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <path d="M20 11a8 8 0 0 0-14-4L4 9" />
      <path d="M4 4v5h5" />
      <path d="M4 13a8 8 0 0 0 14 4l2-2" />
      <path d="M20 20v-5h-5" />
    </Glyph>
  )
}

export function ReportGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <path d="M6 3.5h8l4 4V20.5H6z" />
      <path d="M14 3.5v4h4M9 16v-3M12 16v-5M15 16v-2" />
    </Glyph>
  )
}

export function AlertGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <path d="M12 3 3.5 19.5h17L12 3Z" />
      <path d="M12 9v4M12 16h.01" />
    </Glyph>
  )
}

export function SettingsGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <path d="M4 7h16M4 12h16M4 17h16" />
      <circle cx="9" cy="7" r="2" />
      <circle cx="15" cy="12" r="2" />
      <circle cx="8" cy="17" r="2" />
    </Glyph>
  )
}

export function ShieldGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <path d="M12 3 5 6v5.5c0 4.2 2.9 7.5 7 9.5 4.1-2 7-5.3 7-9.5V6l-7-3Z" />
      <path d="m9 12 2 2 4-4" />
    </Glyph>
  )
}

export function HealthGlyph(props: GlyphProps) {
  return (
    <Glyph {...props}>
      <path d="M12 20.5s-7.5-4.2-7.5-10A4.5 4.5 0 0 1 12 7a4.5 4.5 0 0 1 7.5 3.5c0 5.8-7.5 10-7.5 10Z" />
      <path d="M8.5 12h2l1-2.5 1.8 5 1-2.5h1.7" />
    </Glyph>
  )
}
