import { Navigate, Route, Routes } from 'react-router-dom'
import { useAuth } from './auth/AuthContext'
import { AdminAuthProvider, useAdminAuth } from './auth/AdminAuthContext'
import { LenderAuthProvider, useLenderAuth } from './auth/LenderAuthContext'
import CycleDetail from './pages/CycleDetail'
import ForgotPassword from './pages/ForgotPassword'
import GroupDetail from './pages/GroupDetail'
import Home from './pages/Home'
import LenderConsent from './pages/LenderConsent'
import Login from './pages/Login'
import NewGroup from './pages/NewGroup'
import Register from './pages/Register'
import ScoreReports from './pages/ScoreReports'
import AdminLogin from './pages/AdminLogin'
import AdminDashboard from './pages/AdminDashboard'
import AdminGroups from './pages/AdminGroups'
import AdminDisputes from './pages/AdminDisputes'
import AdminFlags from './pages/AdminFlags'
import AdminAdmins from './pages/AdminAdmins'
import AdminSettings from './pages/AdminSettings'
import AdminMfis from './pages/AdminMfis'
import AdminAuditLog from './pages/AdminAuditLog'
import LenderLogin from './pages/LenderLogin'
import LenderRegister from './pages/LenderRegister'
import LenderDashboard from './pages/LenderDashboard'

function Protected({ children }) {
  const { user, ready } = useAuth()
  if (!ready) return <p className="p-8 text-ink-500">Chargement…</p>
  return user ? children : <Navigate to="/login" replace />
}

function AdminProtected({ children }) {
  const { admin, ready } = useAdminAuth()
  if (!ready) return <p className="p-8 text-ink-500">Chargement…</p>
  return admin ? children : <Navigate to="/admin/login" replace />
}

function LenderProtected({ children }) {
  const { lender, ready } = useLenderAuth()
  if (!ready) return <p className="p-8 text-ink-500">Chargement…</p>
  return lender ? children : <Navigate to="/lender/login" replace />
}

function AdminRoutes() {
  return (
    <AdminAuthProvider>
      <Routes>
        <Route path="login" element={<AdminLogin />} />
        <Route path="" element={<AdminProtected><AdminDashboard /></AdminProtected>} />
        <Route path="groups" element={<AdminProtected><AdminGroups /></AdminProtected>} />
        <Route path="disputes" element={<AdminProtected><AdminDisputes /></AdminProtected>} />
        <Route path="flags" element={<AdminProtected><AdminFlags /></AdminProtected>} />
        <Route path="admins" element={<AdminProtected><AdminAdmins /></AdminProtected>} />
        <Route path="settings" element={<AdminProtected><AdminSettings /></AdminProtected>} />
        <Route path="mfis" element={<AdminProtected><AdminMfis /></AdminProtected>} />
        <Route path="audit-log" element={<AdminProtected><AdminAuditLog /></AdminProtected>} />
        <Route path="*" element={<Navigate to="/admin" replace />} />
      </Routes>
    </AdminAuthProvider>
  )
}

function LenderRoutes() {
  return (
    <LenderAuthProvider>
      <Routes>
        <Route path="login" element={<LenderLogin />} />
        <Route path="register" element={<LenderRegister />} />
        <Route path="" element={<LenderProtected><LenderDashboard /></LenderProtected>} />
        <Route path="*" element={<Navigate to="/lender" replace />} />
      </Routes>
    </LenderAuthProvider>
  )
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route path="/register" element={<Register />} />
      <Route path="/forgot-password" element={<ForgotPassword />} />
      <Route path="/" element={<Protected><Home /></Protected>} />
      <Route path="/groups/new" element={<Protected><NewGroup /></Protected>} />
      <Route path="/groups/:id" element={<Protected><GroupDetail /></Protected>} />
      <Route path="/groups/:id/cycles/:n" element={<Protected><CycleDetail /></Protected>} />
      <Route path="/score-reports" element={<Protected><ScoreReports /></Protected>} />
      <Route path="/lender-consent" element={<Protected><LenderConsent /></Protected>} />
      <Route path="/admin/*" element={<AdminRoutes />} />
      <Route path="/lender/*" element={<LenderRoutes />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
