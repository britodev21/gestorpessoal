import { Navigate, Outlet } from 'react-router'
import { useAuth } from '../contexts/useAuth'
import { LoadingScreen } from './LoadingScreen'

export function ProtectedRoute() {
  const { status } = useAuth()
  if (status === 'loading') {
    return <LoadingScreen />
  }
  if (status === 'anonymous') {
    return <Navigate to="/entrar" replace />
  }
  return <Outlet />
}
