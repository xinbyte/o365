import { Component, lazy, Suspense, type ErrorInfo, type ReactNode } from 'react'
import { BrowserRouter, Link, Outlet, Route, Routes } from 'react-router-dom'
import AppShell from './components/AppShell'
import { ThemeProvider } from './lib/theme'
import { TenantProvider } from './lib/tenant'
import { ToastProvider } from './lib/toast'
import { StepUpProvider } from './lib/stepup'
import { LanguageProvider } from './lib/i18n'
import { AuthGate, AuthProvider } from './lib/auth'
import { DataProvider } from './lib/data'

const DashboardPage = lazy(() => import('./pages/DashboardPage'))
const TenantsPage = lazy(() => import('./pages/TenantsPage'))
const TenantOverviewPage = lazy(() => import('./pages/TenantOverviewPage'))
const UsersPage = lazy(() => import('./pages/UsersPage'))
const LicensingPage = lazy(() => import('./pages/LicensingPage').then((m) => ({ default: m.LicensingPage })))
const DomainsPage = lazy(() => import('./pages/DomainsPage').then((m) => ({ default: m.DomainsPage })))
const ApplicationsPage = lazy(() => import('./pages/ApplicationsPage').then((m) => ({ default: m.ApplicationsPage })))
const InvitationsPage = lazy(() => import('./pages/InvitationsPage').then((m) => ({ default: m.InvitationsPage })))
const ReportsPage = lazy(() => import('./pages/ReportsPage'))
const OperationsPage = lazy(() => import('./pages/OperationsPage'))
const AlertsPage = lazy(() => import('./pages/AlertsPage'))
const SettingsPage = lazy(() => import('./pages/SettingsPage'))
const InviteRedeemPage = lazy(() => import('./pages/InviteRedeemPage'))

class ErrorBoundary extends Component<{ children: ReactNode }, { hasError: boolean; message: string }> {
  state = { hasError: false, message: '' }

  static getDerivedStateFromError(error: Error) {
    return { hasError: true, message: error.message || 'Unexpected rendering error' }
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('UI ErrorBoundary caught error:', error, info)
  }

  render() {
    if (this.state.hasError) {
      return (
        <div className="empty-state">
          <h3>Something went wrong</h3>
          <p>{this.state.message}</p>
          <button type="button" className="btn btn-primary btn-sm" onClick={() => this.setState({ hasError: false, message: '' })}>
            Try again
          </button>
        </div>
      )
    }
    return this.props.children
  }
}

function RouteFallback() {
  return <div className="empty-state"><p>Loading…</p></div>
}

function NotFoundPage() {
  return (
    <div className="empty-state">
      <h3>Page not found</h3>
      <p>The page you requested does not exist or has moved.</p>
      <Link to="/" className="btn btn-primary btn-sm">Back to overview</Link>
    </div>
  )
}

function ProtectedLayout() {
  return (
    <AuthProvider>
      <AuthGate>
        <DataProvider>
          <TenantProvider>
            <ToastProvider>
              <StepUpProvider>
                <ErrorBoundary>
                  <Outlet />
                </ErrorBoundary>
              </StepUpProvider>
            </ToastProvider>
          </TenantProvider>
        </DataProvider>
      </AuthGate>
    </AuthProvider>
  )
}

export default function App() {
  const basename = import.meta.env.BASE_URL.replace(/\/$/, '') || '/'
  return (
    <LanguageProvider>
      <ThemeProvider>
        <ErrorBoundary>
          <BrowserRouter basename={basename}>
            <Suspense fallback={<RouteFallback />}>
              <Routes>
                <Route path="refer" element={<InviteRedeemPage />} />
                <Route element={<ProtectedLayout />}>
                  <Route element={<AppShell />}>
                    <Route index element={<DashboardPage />} />
                    <Route path="tenants" element={<TenantsPage />} />
                    <Route path="tenants/:tenantId" element={<TenantOverviewPage />} />
                    <Route path="t/:tenantId/users" element={<UsersPage />} />
                    <Route path="t/:tenantId/licenses" element={<LicensingPage />} />
                    <Route path="t/:tenantId/domains" element={<DomainsPage />} />
                    <Route path="t/:tenantId/apps" element={<ApplicationsPage />} />
                    <Route path="t/:tenantId/invitations" element={<InvitationsPage />} />
                    <Route path="reports" element={<ReportsPage />} />
                    <Route path="alerts" element={<AlertsPage />} />
                    <Route path="operations" element={<OperationsPage />} />
                    <Route path="settings" element={<SettingsPage />} />
                    <Route path="*" element={<NotFoundPage />} />
                  </Route>
                </Route>
              </Routes>
            </Suspense>
          </BrowserRouter>
        </ErrorBoundary>
      </ThemeProvider>
    </LanguageProvider>
  )
}
