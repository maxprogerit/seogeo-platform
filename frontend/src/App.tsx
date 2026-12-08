import { Navigate, Route, Routes } from 'react-router-dom'
import { auth } from './api'
import Layout from './components/Layout'
import { LoginPage, RegisterPage } from './pages/Auth'
import SitesPage from './pages/Sites'
import SiteLayout from './pages/SiteLayout'
import OverviewTab from './pages/Overview'
import AuditTab from './pages/Audit'
import BrandTab from './pages/Brand'
import { ContentDetail, ContentTab } from './pages/Content'
import { GeoRunPage, GeoTab } from './pages/Geo'
import SettingsTab from './pages/Settings'
import UsagePage from './pages/Usage'

function RequireAuth({ children }: { children: React.ReactNode }) {
  return auth.token() ? <>{children}</> : <Navigate to="/login" replace />
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />
      <Route element={<RequireAuth><Layout /></RequireAuth>}>
        <Route index element={<SitesPage />} />
        <Route path="usage" element={<UsagePage />} />
        <Route path="sites/:siteId" element={<SiteLayout />}>
          <Route index element={<OverviewTab />} />
          <Route path="audit" element={<AuditTab />} />
          <Route path="brand" element={<BrandTab />} />
          <Route path="content" element={<ContentTab />} />
          <Route path="content/:contentId" element={<ContentDetail />} />
          <Route path="visibility" element={<GeoTab />} />
          <Route path="visibility/runs/:runId" element={<GeoRunPage />} />
          <Route path="settings" element={<SettingsTab />} />
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
