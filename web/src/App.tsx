import { BrowserRouter, Link, Outlet, Route, Routes } from 'react-router-dom'
import AppShell from './components/AppShell'
import DashboardPage from './pages/DashboardPage'
import TenantsPage from './pages/TenantsPage'
import TenantOverviewPage from './pages/TenantOverviewPage'
import UsersPage from './pages/UsersPage'
import { ApplicationsPage, DomainsPage, InvitationsPage, LicensingPage } from './pages/ResourcePages'
import ReportsPage from './pages/ReportsPage'
import OperationsPage from './pages/OperationsPage'
import AlertsPage from './pages/AlertsPage'
import SettingsPage from './pages/SettingsPage'
import InviteRedeemPage from './pages/InviteRedeemPage'
import { ThemeProvider } from './lib/theme'
import { TenantProvider } from './lib/tenant'
import { ToastProvider } from './lib/toast'
import { StepUpProvider } from './lib/stepup'
import { LanguageProvider } from './lib/i18n'
import { AuthGate, AuthProvider } from './lib/auth'
import { DataProvider } from './lib/data'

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
                <Outlet />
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
        <BrowserRouter basename={basename}>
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
        </BrowserRouter>
      </ThemeProvider>
    </LanguageProvider>
  )
}
