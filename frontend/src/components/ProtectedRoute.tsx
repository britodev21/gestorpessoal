import { Navigate, Outlet } from 'react-router'
import { useAuth } from '../contexts/useAuth'
import { ConnectionProblem } from './ConnectionProblem'
import { LoadingScreen } from './LoadingScreen'

export function ProtectedRoute() {
  const { status, retry } = useAuth()
  if (status === 'loading') {
    return <LoadingScreen />
  }
  if (status === 'unavailable') {
    return <ConnectionProblem onRetry={() => void retry()} />
  }
  if (status === 'anonymous') {
    return <Navigate to="/entrar" replace />
  }
  return <Outlet />
}
