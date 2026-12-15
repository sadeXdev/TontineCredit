import { Navigate, Route, Routes } from 'react-router-dom'
import { useAuth } from './auth/AuthContext'
import GroupDetail from './pages/GroupDetail'
import Home from './pages/Home'
import Login from './pages/Login'
import NewGroup from './pages/NewGroup'
import Register from './pages/Register'
import CycleDetail from './pages/CycleDetail'

function Protected({ children }) {
  const { user, ready } = useAuth()
  if (!ready) return <p className="p-8 text-ink-500">Chargement…</p>
  return user ? children : <Navigate to="/login" replace />
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route path="/register" element={<Register />} />
      <Route path="/" element={<Protected><Home /></Protected>} />
      <Route path="/groups/new" element={<Protected><NewGroup /></Protected>} />
      <Route path="/groups/:id" element={<Protected><GroupDetail /></Protected>} />
      <Route path="/groups/:id/cycles/:n" element={<Protected><CycleDetail /></Protected>} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}